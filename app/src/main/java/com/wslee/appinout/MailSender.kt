package com.wslee.appinout

import android.content.Context
import java.util.Properties
import javax.mail.AuthenticationFailedException
import javax.mail.Authenticator
import javax.mail.Message
import javax.mail.PasswordAuthentication
import javax.mail.Session
import javax.mail.Transport
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage

/** 개인 Gmail(앱 비밀번호)로 회사 메일에 기록을 보낸다. 설정값은 휴대폰 안 앱 저장소에만 저장. */
object MailSender {

    private const val PREFS = "mail_settings"
    private const val KEY_FROM = "from"
    private const val KEY_PW = "app_password"
    private const val KEY_TO = "to"

    data class Settings(val from: String, val appPassword: String, val to: String) {
        val complete get() = from.isNotBlank() && appPassword.isNotBlank() && to.isNotBlank()
    }

    fun load(context: Context): Settings {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return Settings(
            p.getString(KEY_FROM, "") ?: "",
            p.getString(KEY_PW, "") ?: "",
            p.getString(KEY_TO, "") ?: ""
        )
    }

    fun save(context: Context, s: Settings) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_FROM, s.from.trim())
            .putString(KEY_PW, s.appPassword.replace(" ", "")) // Google이 띄어쓰기 넣어 보여줌
            .putString(KEY_TO, s.to.trim())
            .apply()
    }

    /** 네트워크 작업이므로 반드시 백그라운드 스레드에서 호출 */
    fun send(s: Settings, subject: String, body: String): AttendanceLog.Result {
        return try {
            val props = Properties().apply {
                put("mail.smtp.host", "smtp.gmail.com")
                put("mail.smtp.port", "587")
                put("mail.smtp.auth", "true")
                put("mail.smtp.starttls.enable", "true")
                put("mail.smtp.starttls.required", "true")
                put("mail.smtp.connectiontimeout", "15000")
                put("mail.smtp.timeout", "15000")
                put("mail.smtp.writetimeout", "15000")
            }
            val session = Session.getInstance(props, object : Authenticator() {
                override fun getPasswordAuthentication() = PasswordAuthentication(s.from, s.appPassword)
            })
            val msg = MimeMessage(session).apply {
                setFrom(InternetAddress(s.from))
                setRecipients(Message.RecipientType.TO, InternetAddress.parse(s.to))
                setSubject(subject, "UTF-8")
                setText(body, "UTF-8")
            }
            Transport.send(msg)
            AttendanceLog.Result(true, "메일을 보냈습니다.\n받는 사람 : ${s.to}")
        } catch (e: AuthenticationFailedException) {
            AttendanceLog.Result(false, "Gmail 로그인에 실패했습니다.\nGmail 주소와 앱 비밀번호(16자리)를 확인해 주세요.")
        } catch (e: Exception) {
            AttendanceLog.Result(false, "메일 발송에 실패했습니다.\n인터넷 연결이나 메일 주소를 확인해 주세요.\n\n(${e.javaClass.simpleName}: ${e.message})")
        }
    }
}
