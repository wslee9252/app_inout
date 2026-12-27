package com.wslee.appinout

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews

/**
 * 위젯 버튼 → 이 리시버가 먼저 기록을 남긴다 (화면 실행 제한과 무관하게 동작).
 * 결과는 위젯 아래 글자로 항상 표시하고, 가능하면 화면 중앙 팝업도 띄운다.
 */
class InOutWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val status = prefs.getString(KEY_STATUS, "") ?: ""
        val ok = prefs.getBoolean(KEY_OK, true)
        for (id in ids) {
            val views = RemoteViews(context.packageName, R.layout.widget_inout)
            views.setOnClickPendingIntent(R.id.btn_in, pending(context, ACTION_IN, 1))
            views.setOnClickPendingIntent(R.id.btn_out, pending(context, ACTION_OUT, 2))
            views.setTextViewText(R.id.widget_status, status)
            views.setTextColor(R.id.widget_status, if (ok) Color.parseColor("#424242") else Color.parseColor("#C62828"))
            manager.updateAppWidget(id, views)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val result = try {
            when (intent.action) {
                ACTION_IN -> AttendanceLog.clockIn(context)
                ACTION_OUT -> AttendanceLog.clockOut(context)
                else -> return
            }
        } catch (e: Exception) {
            AttendanceLog.Result(false, "오류: ${e.javaClass.simpleName} ${e.message ?: ""}")
        }

        // 1) 위젯에 결과 표시 (항상 보임)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_STATUS, result.message.replace("✅ ", "").replace("\n", " · "))
            .putBoolean(KEY_OK, result.ok)
            .apply()
        val manager = AppWidgetManager.getInstance(context)
        onUpdate(context, manager, manager.getAppWidgetIds(ComponentName(context, InOutWidget::class.java)))

        // 2) 화면 중앙 팝업 (기기가 허용할 때만 뜸, 기록과는 무관)
        try {
            context.startActivity(
                Intent(context, FeedbackActivity::class.java)
                    .putExtra(FeedbackActivity.EXTRA_MSG, result.message)
                    .putExtra(FeedbackActivity.EXTRA_OK, result.ok)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            )
        } catch (e: Exception) {
            // 팝업이 막혀도 기록과 위젯 표시는 이미 끝남
        }
    }

    private fun pending(context: Context, action: String, code: Int): PendingIntent {
        val intent = Intent(context, InOutWidget::class.java).setAction(action)
        return PendingIntent.getBroadcast(
            context, code, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val ACTION_IN = "com.wslee.appinout.ACTION_IN"
        const val ACTION_OUT = "com.wslee.appinout.ACTION_OUT"
        private const val PREFS = "widget"
        private const val KEY_STATUS = "status"
        private const val KEY_OK = "ok"
    }
}
