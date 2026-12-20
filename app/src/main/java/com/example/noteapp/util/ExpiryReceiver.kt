package com.example.noteapp.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.noteapp.NoteApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Nhận báo thức khi có ghi chú đến hạn tự huỷ và xoá vĩnh viễn ngay (không thùng rác,
 * không xác nhận). Xoá theo "mọi ghi chú đã quá hạn" chứ không chỉ riêng ghi chú đã báo,
 * nên dù có nhiều ghi chú hết hạn gần nhau hay báo thức bị trễ vẫn dọn sạch.
 */
class ExpiryReceiver : BroadcastReceiver() {

    companion object {
        const val EXTRA_NOTE_ID = "extra_expiry_note_id"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? NoteApplication ?: return
        // goAsync(): cho phép làm việc với DB sau khi onReceive trả về mà process không bị thu hồi.
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.repository.purgeExpiredNotes()
            } finally {
                pending.finish()
            }
        }
    }
}
