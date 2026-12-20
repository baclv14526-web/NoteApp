package com.example.noteapp.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * Đặt / huỷ báo thức "tự huỷ" cho từng ghi chú. Khi đến giờ, ExpiryReceiver sẽ xoá vĩnh
 * viễn các ghi chú đã hết hạn kể cả lúc app đang đóng.
 *
 * Khác với nhắc nhở, việc xoá không cần chính xác từng giây nên KHÔNG đòi quyền báo thức
 * chính xác: có quyền thì dùng báo thức chính xác, không có thì dùng báo thức gần đúng
 * (hệ thống có thể trễ vài phút ở chế độ tiết kiệm pin). Dù trễ, ghi chú hết hạn vẫn
 * bị xoá ngay lần tới mở app (xem vòng dọn trong NoteViewModel).
 */
object ExpiryScheduler {

    private fun pendingIntent(context: Context, noteId: Long): PendingIntent {
        val intent = Intent(context, ExpiryReceiver::class.java)
            .putExtra(ExpiryReceiver.EXTRA_NOTE_ID, noteId)
        return PendingIntent.getBroadcast(
            context,
            noteId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun schedule(context: Context, noteId: Long, triggerAtMillis: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = pendingIntent(context, noteId)
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        try {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
        } catch (e: SecurityException) {
            // Quyền bị thu hồi giữa chừng: lùi về báo thức gần đúng.
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        }
    }

    fun cancel(context: Context, noteId: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = pendingIntent(context, noteId)
        alarmManager.cancel(pi)
        pi.cancel()
    }
}
