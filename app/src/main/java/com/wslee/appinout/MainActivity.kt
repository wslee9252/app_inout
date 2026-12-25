package com.wslee.appinout

import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar

class MainActivity : Activity() {

    private lateinit var logText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        logText = findViewById(R.id.log_text)
        applySystemBarPadding(findViewById(R.id.root))

        findViewById<Button>(R.id.btn_edit_in).setOnClickListener {
            val target = AttendanceLog.clockInEditTarget(this)
            val title = target?.first ?: "${AttendanceLog.todayLabel()} 출근 기록 (깜빡했을 때)"
            val c = Calendar.getInstance()
            val init = target?.second ?: (c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE))
            pickTime(title, init) { h, m -> AttendanceLog.editClockIn(this, h, m) }
        }

        findViewById<Button>(R.id.btn_edit_out).setOnClickListener {
            val target = AttendanceLog.clockOutEditTarget(this)
            if (target == null) {
                Toast.makeText(this, "수정할 퇴근 기록이 없습니다.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            pickTime(target.first, target.second) { h, m -> AttendanceLog.editClockOut(this, h, m) }
        }

        findViewById<Button>(R.id.btn_delete_in).setOnClickListener {
            val target = AttendanceLog.lastOpenClockIn(this)
            if (target == null) {
                Toast.makeText(this, "삭제할 출근 기록이 없습니다.\n(퇴근까지 기록된 출근은 삭제할 수 없습니다)", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val time = String.format("%02d:%02d", target.second / 60, target.second % 60)
            AlertDialog.Builder(this)
                .setTitle("마지막 출근 삭제")
                .setMessage("${target.first}\n출근 : $time\n\n이 출근 기록을 삭제할까요?")
                .setPositiveButton("삭제") { _, _ ->
                    val r = AttendanceLog.deleteLastClockIn(this)
                    Toast.makeText(this, r.message, Toast.LENGTH_LONG).show()
                    refresh()
                }
                .setNegativeButton("취소", null)
                .show()
        }

        bindLeave(R.id.btn_leave_full, AttendanceLog.LEAVE_FULL)
        bindLeave(R.id.btn_leave_am, AttendanceLog.LEAVE_AM)
        bindLeave(R.id.btn_leave_pm, AttendanceLog.LEAVE_PM)

        findViewById<Button>(R.id.btn_share).setOnClickListener {
            val content = AttendanceLog.read(this)
            if (content.isBlank()) {
                Toast.makeText(this, "아직 기록이 없습니다.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, content)
            }
            startActivity(Intent.createChooser(send, "기록 공유"))
        }

        findViewById<Button>(R.id.btn_mail).setOnClickListener { confirmAndSendMail() }
        findViewById<Button>(R.id.btn_mail_settings).setOnClickListener { showMailSettings(null) }

        findViewById<Button>(R.id.btn_open).setOnClickListener {
            val uri = AttendanceLog.findOwnFile(this)
            if (uri == null) {
                Toast.makeText(this, "아직 기록 파일이 없습니다.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val view = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "text/plain")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            try {
                startActivity(view)
            } catch (e: Exception) {
                Toast.makeText(this, "파일을 열 앱이 없습니다.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun pickTime(title: String, initMin: Int, action: (Int, Int) -> AttendanceLog.Result) {
        val dlg = TimePickerDialog(this, { _, h, m ->
            val r = action(h, m)
            Toast.makeText(this, r.message, Toast.LENGTH_LONG).show()
            refresh()
        }, initMin / 60, initMin % 60, true)
        dlg.setTitle(title)
        dlg.show()
    }

    private fun bindLeave(buttonId: Int, label: String) {
        findViewById<Button>(buttonId).setOnClickListener {
            AlertDialog.Builder(this)
                .setMessage("오늘(${AttendanceLog.todayLabel()})을\n${label}로 기록할까요?")
                .setPositiveButton("기록") { _, _ ->
                    val r = AttendanceLog.markLeave(this, label)
                    Toast.makeText(this, r.message, Toast.LENGTH_LONG).show()
                    refresh()
                }
                .setNegativeButton("취소", null)
                .show()
        }
    }

    // ---------- 메일 발송 ----------

    private fun confirmAndSendMail() {
        val settings = MailSender.load(this)
        if (!settings.complete) {
            showMailSettings { confirmAndSendMail() }
            return
        }
        val data = AttendanceLog.lastDays(this, 6)
        if (data == null) {
            Toast.makeText(this, "보낼 기록이 없습니다.", Toast.LENGTH_SHORT).show()
            return
        }
        val (body, start, end) = data
        val md = { d: String -> d.substring(5).replace("-", "/") } // yyyy-MM-dd -> MM/dd
        val subject = "출퇴근 기록 (${md(start)} ~ ${md(end)})"
        AlertDialog.Builder(this)
            .setTitle("메일 발송")
            .setMessage("받는 사람 : ${settings.to}\n제목 : $subject\n\n보낼까요?")
            .setPositiveButton("보내기") { _, _ -> sendMail(settings, subject, body) }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun sendMail(settings: MailSender.Settings, subject: String, body: String) {
        val button = findViewById<Button>(R.id.btn_mail)
        button.isEnabled = false
        button.text = "보내는 중..."
        val main = Handler(Looper.getMainLooper())
        Thread {
            val r = MailSender.send(settings, subject, body)
            main.post {
                button.isEnabled = true
                button.text = "메일 발송 (최근 6일)"
                if (isFinishing) return@post
                AlertDialog.Builder(this)
                    .setTitle(if (r.ok) "✅ 발송 완료" else "발송 실패")
                    .setMessage(r.message)
                    .setPositiveButton("확인", null)
                    .show()
            }
        }.start()
    }

    private fun showMailSettings(onSaved: (() -> Unit)?) {
        val cur = MailSender.load(this)
        val pad = (16 * resources.displayMetrics.density).toInt()
        fun field(hint: String, value: String, type: Int) = EditText(this).apply {
            this.hint = hint
            setText(value)
            inputType = type
            setSingleLine()
        }
        val from = field("보내는 Gmail 주소", cur.from,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        val pw = field("Gmail 앱 비밀번호 (16자리)", cur.appPassword,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val to = field("받는 회사 메일 주소", cur.to,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(from); addView(pw); addView(to)
        }
        AlertDialog.Builder(this)
            .setTitle("메일 설정")
            .setMessage("앱 비밀번호는 Google 계정 > 보안 > 2단계 인증 > 앱 비밀번호에서 만들 수 있습니다. 입력값은 이 휴대폰에만 저장됩니다.")
            .setView(box)
            .setPositiveButton("저장") { _, _ ->
                val s = MailSender.Settings(from.text.toString(), pw.text.toString(), to.text.toString())
                MailSender.save(this, s)
                if (MailSender.load(this).complete) {
                    Toast.makeText(this, "메일 설정을 저장했습니다.", Toast.LENGTH_SHORT).show()
                    onSaved?.invoke()
                } else {
                    Toast.makeText(this, "세 항목을 모두 입력해 주세요.", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("취소", null)
            .show()
    }

    /** 상태바/내비게이션바에 내용이 가려지지 않도록 여백 추가 (Android 15 전체화면 대응) */
    private fun applySystemBarPadding(root: View) {
        val base = root.paddingTop
        root.setOnApplyWindowInsetsListener { v, insets ->
            val top: Int
            val bottom: Int
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                top = bars.top; bottom = bars.bottom
            } else {
                @Suppress("DEPRECATION")
                top = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                bottom = insets.systemWindowInsetBottom
            }
            v.setPadding(v.paddingLeft, base + top, v.paddingRight, base + bottom)
            insets
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val content = AttendanceLog.read(this)
        logText.text = content.ifBlank { "아직 기록이 없습니다." }
    }
}
