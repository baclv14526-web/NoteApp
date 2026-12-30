package com.example.noteapp.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.noteapp.NoteApplication
import com.example.noteapp.util.BackupZipManager
import com.example.noteapp.util.PinManager
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Sao lưu / khôi phục ĐẦY ĐỦ bằng file .zip (ghi chú + thùng rác + danh mục + ảnh nền thật).
 * Màn hình này độc lập với Export/Import .txt/.pdf/.json — màn đó vẫn giữ nguyên.
 * Người dùng tự chọn nơi lưu/đọc file qua trình chọn file của hệ thống (bộ nhớ trong,
 * thẻ nhớ microSD, Google Drive...).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupZipScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { (context.applicationContext as NoteApplication).repository }
    val stamp = remember { SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date()) }

    // Đang làm việc gì (null = rảnh). Trong lúc bận khoá nút và chặn quay lại để không làm
    // hỏng file zip đang ghi dở.
    var busyText by remember { mutableStateOf<String?>(null) }
    var showExportOptions by remember { mutableStateOf(false) }
    var includeLocked by remember { mutableStateOf(true) }
    var exportIncludesLocked by remember { mutableStateOf(true) }
    var result by remember { mutableStateOf<Pair<String, String>?>(null) }

    val busy = busyText != null
    BackHandler(enabled = busy) { /* đang bận: bỏ qua nút back */ }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                busyText = "Đang sao lưu..."
                result = try {
                    val r = BackupZipManager.export(context, repository, uri, exportIncludesLocked)
                    "Sao lưu hoàn tất" to exportMessage(r, exportIncludesLocked)
                } catch (e: Exception) {
                    "Sao lưu thất bại" to (e.message ?: "Lỗi không xác định")
                } finally {
                    busyText = null
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                busyText = "Đang khôi phục..."
                result = try {
                    val r = BackupZipManager.import(context, repository, uri)
                    "Khôi phục hoàn tất" to importMessage(r, PinManager.isPinSet(context))
                } catch (e: Exception) {
                    "Khôi phục thất bại" to (e.message ?: "Lỗi không xác định")
                } finally {
                    busyText = null
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sao lưu / Khôi phục (.zip)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !busy) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Quay lại")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            // ── Giới thiệu nội dung file sao lưu ───────────────────────────
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("File .zip sao lưu gồm", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "• Toàn bộ ghi chú, kể cả ghi chú trong thùng rác\n" +
                            "• Danh mục và màu của danh mục\n" +
                            "• Ảnh nền thật của ghi chú (không chỉ đường dẫn)\n" +
                            "• Thời gian nhắc nhở, tự huỷ, ghim, số lần sửa...",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Không gồm mật khẩu PIN và vân tay: chúng gắn với từng điện thoại nên không mang sang máy khác được.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            // ── Sao lưu ────────────────────────────────────────────────────
            Text("Sao lưu", style = MaterialTheme.typography.titleMedium)
            Text(
                "Hệ thống sẽ mở cửa sổ chọn nơi lưu: bộ nhớ trong, thẻ nhớ microSD hoặc Google Drive.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { showExportOptions = true },
                enabled = !busy,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.SaveAlt, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Sao lưu ra file .zip")
            }

            Spacer(Modifier.height(24.dp))
            HorizontalDivider()
            Spacer(Modifier.height(24.dp))

            // ── Khôi phục ──────────────────────────────────────────────────
            Text("Khôi phục", style = MaterialTheme.typography.titleMedium)
            Text(
                "Chọn file .zip đã sao lưu. Dữ liệu chỉ được THÊM vào, không ghi đè dữ liệu hiện có; " +
                    "ghi chú đã có sẵn sẽ được bỏ qua nên nhập lại cùng một file không bị trùng.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = {
                    importLauncher.launch(
                        arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")
                    )
                },
                enabled = !busy,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.FileUpload, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Khôi phục từ file .zip")
            }

            if (busyText != null) {
                Spacer(Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(busyText ?: "", style = MaterialTheme.typography.bodyMedium)
                }
            }

            Spacer(Modifier.height(24.dp))
            Text(
                "Export / Import .txt, .pdf, .json ở menu ⋮ → \"Export / Import\" vẫn dùng như cũ.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    // ── Tuỳ chọn trước khi sao lưu ───────────────────────────────────────────
    if (showExportOptions) {
        AlertDialog(
            onDismissRequest = { showExportOptions = false },
            title = { Text("Sao lưu đầy đủ") },
            text = {
                Column {
                    Text(
                        "File .zip KHÔNG được mã hoá: ai có file đều đọc được nội dung bên trong.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { includeLocked = !includeLocked },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = includeLocked, onCheckedChange = { includeLocked = it })
                        Column(Modifier.weight(1f)) {
                            Text("Bao gồm ghi chú bí mật", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Nội dung ghi chú bí mật sẽ nằm nguyên văn trong file. " +
                                    "Bỏ chọn nếu bạn định chia sẻ file này.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showExportOptions = false
                    exportIncludesLocked = includeLocked
                    exportLauncher.launch("NoteApp_full_backup_$stamp.zip")
                }) { Text("Tiếp tục") }
            },
            dismissButton = {
                TextButton(onClick = { showExportOptions = false }) { Text("Huỷ") }
            }
        )
    }

    // ── Kết quả ──────────────────────────────────────────────────────────────
    result?.let { (title, message) ->
        AlertDialog(
            onDismissRequest = { result = null },
            title = { Text(title) },
            text = { Text(message, modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = { result = null }) { Text("Đóng") } }
        )
    }
}

private fun exportMessage(r: BackupZipManager.ExportResult, includedLocked: Boolean): String = buildString {
    append("Đã lưu ${r.notes} ghi chú, ${r.categories} danh mục, ${r.images} ảnh nền (${formatBytes(r.zipBytes)}).")
    if (r.skippedLocked > 0) {
        append("\n\nĐã bỏ qua ${r.skippedLocked} ghi chú bí mật theo lựa chọn của bạn.")
    }
    if (r.missingImages > 0) {
        append("\n\n⚠ ${r.missingImages} ảnh nền không đọc được (đã bị xoá hoặc mất quyền truy cập) nên không có trong file.")
    }
    if (includedLocked) {
        append("\n\nLưu ý: file không mã hoá và có thể chứa ghi chú bí mật. Hãy cất ở nơi an toàn.")
    }
}

private fun importMessage(r: BackupZipManager.ImportResult, pinSet: Boolean): String = buildString {
    val st = r.stats
    append("Đã nhập ${st.imported} ghi chú")
    if (st.newCategories > 0) append(", thêm ${st.newCategories} danh mục")
    if (r.imagesRestored > 0) append(", khôi phục ${r.imagesRestored} ảnh nền")
    append(".")
    if (st.skippedDuplicates > 0) {
        append("\n\nBỏ qua ${st.skippedDuplicates} ghi chú đã có sẵn trên máy.")
    }
    if (st.skippedExpired > 0) {
        append("\n\nBỏ qua ${st.skippedExpired} ghi chú đã quá hạn tự huỷ.")
    }
    if (st.lockedImported > 0) {
        if (pinSet) {
            append("\n\n${st.lockedImported} ghi chú bí mật mở bằng mật khẩu hiện tại của máy này (mật khẩu không nằm trong file sao lưu).")
        } else {
            append("\n\n${st.lockedImported} ghi chú bí mật đã được nhập nhưng máy này CHƯA đặt mật khẩu. " +
                "Vào menu ⋮ → Bảo mật ghi chú để đặt mật khẩu, sau đó mới mở được chúng.")
        }
    }
    if (r.notesInFile == 0) append("\n\nFile sao lưu không có ghi chú nào.")
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
