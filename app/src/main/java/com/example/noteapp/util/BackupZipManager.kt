package com.example.noteapp.util

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.noteapp.data.Category
import com.example.noteapp.data.Note
import com.example.noteapp.data.NoteRepository
import com.example.noteapp.data.RestoreStats
import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Sao lưu / khôi phục ĐẦY ĐỦ bằng 1 file .zip. Tách hoàn toàn khỏi Export/Import
 * .txt/.pdf/.json cũ (NoteExporter) — không dùng chung hàm nào.
 *
 * Cấu trúc file:
 *   manifest.json     thông tin phiên bản + số lượng (dùng để nhận diện & kiểm tra file)
 *   notes.json        toàn bộ ghi chú (kể cả thùng rác; ghi chú bí mật tuỳ chọn)
 *   categories.json   danh sách category + màu
 *   images/bg_NNNN.*  file ảnh nền thật của các ghi chú (không chỉ đường dẫn)
 *
 * KHÔNG nằm trong file: mật khẩu PIN, câu hỏi bảo mật, cài đặt vân tay — chúng được mã hoá
 * bằng khoá phần cứng của từng thiết bị nên không thể (và không nên) mang sang máy khác.
 *
 * File zip KHÔNG được mã hoá. Nếu sao lưu cả ghi chú bí mật thì nội dung của chúng nằm
 * nguyên văn trong file — màn hình sao lưu có cảnh báo và cho phép bỏ qua.
 */
object BackupZipManager {

    private const val FORMAT = "noteapp-backup"
    private const val VERSION = 1

    private const val ENTRY_MANIFEST = "manifest.json"
    private const val ENTRY_NOTES = "notes.json"
    private const val ENTRY_CATEGORIES = "categories.json"
    private const val IMAGES_DIR = "images/"

    // Giới hạn khi ĐỌC file zip để chống file nén độc hại (zip bomb) làm đầy bộ nhớ / ổ đĩa.
    private const val MAX_ENTRIES = 20_000
    private const val MAX_JSON_BYTES = 64L * 1024 * 1024
    private const val MAX_IMAGE_BYTES = 40L * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 1024L * 1024 * 1024

    private val gson = Gson()

    class BackupException(message: String) : Exception(message)

    // ── Mô hình dữ liệu trong file (mọi trường đều có mặc định để Gson đọc được cả file
    //    thiếu trường, ví dụ file từ phiên bản cũ) ─────────────────────────────────────────

    private data class BackupManifest(
        val format: String = "",
        val version: Int = 0,
        val exportedAt: Long = 0,
        val noteCount: Int = 0,
        val categoryCount: Int = 0,
        val imageCount: Int = 0,
        val includesLocked: Boolean = true
    )

    private data class BackupNote(
        val title: String? = null,
        val content: String? = null,
        val bgColorHex: String? = null,
        val textColorHex: String? = null,
        /** Đường dẫn ảnh nền TRONG file zip (images/...), không phải đường dẫn trên máy. */
        val bgImage: String? = null,
        val category: String? = null,
        val tags: String? = null,
        val isPinned: Boolean = false,
        val isDeleted: Boolean = false,
        val deletedAt: Long? = null,
        val reminderAt: Long? = null,
        val isLocked: Boolean = false,
        val editCount: Int = 0,
        val expireAt: Long? = null,
        val createdAt: Long = 0,
        val updatedAt: Long = 0
    )

    private data class BackupCategory(
        val name: String? = null,
        val colorHex: String? = null
    )

    data class ExportResult(
        val notes: Int,
        val categories: Int,
        val images: Int,
        val missingImages: Int,
        val skippedLocked: Int,
        val zipBytes: Long
    )

    data class ImportResult(
        val stats: RestoreStats,
        val imagesRestored: Int,
        val notesInFile: Int
    )

    // ── Xuất ────────────────────────────────────────────────────────────────

    suspend fun export(
        context: Context,
        repository: NoteRepository,
        destUri: Uri,
        includeLocked: Boolean
    ): ExportResult = withContext(Dispatchers.IO) {
        val allNotes = repository.getAllNotesForBackup()
        val notes = if (includeLocked) allNotes else allNotes.filterNot { it.isLocked }
        val skippedLocked = allNotes.size - notes.size
        val categories = repository.getAllCategories()

        val raw = context.contentResolver.openOutputStream(destUri, "w")
            ?: throw BackupException("Không mở được file để ghi")
        val counting = CountingOutputStream(raw)

        var imageCount = 0
        var missingImages = 0

        try {
            ZipOutputStream(BufferedOutputStream(counting)).use { zip ->
                // 1) Ảnh nền: mỗi ảnh (theo Uri) chỉ lưu 1 lần dù nhiều ghi chú dùng chung.
                val entryByUri = HashMap<String, String?>()
                val backupNotes = notes.map { n ->
                    val uri = n.bgImageUri
                    var entryName: String? = null
                    if (uri != null) {
                        if (entryByUri.containsKey(uri)) {
                            entryName = entryByUri[uri]
                        } else {
                            entryName = writeImage(context, zip, uri, imageCount + 1)
                            entryByUri[uri] = entryName
                            if (entryName != null) imageCount++ else missingImages++
                        }
                    }
                    BackupNote(
                        title = n.title,
                        content = n.content,
                        bgColorHex = n.bgColorHex,
                        textColorHex = n.textColorHex,
                        bgImage = entryName,
                        category = n.category,
                        tags = n.tags,
                        isPinned = n.isPinned,
                        isDeleted = n.isDeleted,
                        deletedAt = n.deletedAt,
                        reminderAt = n.reminderAt,
                        isLocked = n.isLocked,
                        editCount = n.editCount,
                        expireAt = n.expireAt,
                        createdAt = n.createdAt,
                        updatedAt = n.updatedAt
                    )
                }

                // 2) Dữ liệu + manifest
                zip.putJson(ENTRY_NOTES, gson.toJson(backupNotes))
                zip.putJson(
                    ENTRY_CATEGORIES,
                    gson.toJson(categories.map { BackupCategory(it.name, it.colorHex) })
                )
                zip.putJson(
                    ENTRY_MANIFEST,
                    gson.toJson(
                        BackupManifest(
                            format = FORMAT,
                            version = VERSION,
                            exportedAt = System.currentTimeMillis(),
                            noteCount = backupNotes.size,
                            categoryCount = categories.size,
                            imageCount = imageCount,
                            includesLocked = includeLocked
                        )
                    )
                )
            }
        } catch (e: Exception) {
            // Đừng để lại file zip dở dang người dùng tưởng là bản sao lưu tốt.
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, destUri) }
            throw if (e is BackupException) e else BackupException("Sao lưu thất bại: ${e.message}")
        }

        ExportResult(
            notes = notes.size,
            categories = categories.size,
            images = imageCount,
            missingImages = missingImages,
            skippedLocked = skippedLocked,
            zipBytes = counting.count
        )
    }

    /** Ghi 1 ảnh nền vào zip, trả về tên mục trong zip; null nếu không đọc được ảnh. */
    private fun writeImage(context: Context, zip: ZipOutputStream, uriString: String, index: Int): String? {
        return try {
            val uri = Uri.parse(uriString)
            val ext = when (context.contentResolver.getType(uri)) {
                "image/png" -> "png"
                "image/webp" -> "webp"
                "image/gif" -> "gif"
                else -> "jpg"
            }
            // Đọc hết vào bộ nhớ trước rồi mới mở mục zip: nếu đọc lỗi giữa chừng thì zip
            // không bị dính 1 mục viết dở.
            val bytes = context.contentResolver.openInputStream(uri)?.use { readLimited(it, MAX_IMAGE_BYTES) }
                ?: return null
            val name = String.format(Locale.ROOT, "%sbg_%04d.%s", IMAGES_DIR, index, ext)
            zip.putNextEntry(ZipEntry(name))
            zip.write(bytes)
            zip.closeEntry()
            name
        } catch (e: Exception) {
            null   // ảnh đã bị xoá hoặc mất quyền truy cập: bỏ qua, báo ở kết quả
        }
    }

    // ── Nhập ────────────────────────────────────────────────────────────────

    suspend fun import(
        context: Context,
        repository: NoteRepository,
        srcUri: Uri
    ): ImportResult = withContext(Dispatchers.IO) {
        val imagesDir = File(context.filesDir, "note_images").apply { mkdirs() }
        val createdFiles = mutableListOf<File>()
        val imageUriByEntry = HashMap<String, String>()

        var manifestJson: String? = null
        var notesJson: String? = null
        var categoriesJson: String? = null

        try {
            var totalBytes = 0L
            var entryCount = 0

            val input = context.contentResolver.openInputStream(srcUri)
                ?: throw BackupException("Không đọc được file")
            ZipInputStream(BufferedInputStream(input)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (++entryCount > MAX_ENTRIES) throw BackupException("File zip có quá nhiều mục")
                    if (entry.isDirectory) continue
                    val name = entry.name

                    when {
                        name == ENTRY_MANIFEST || name == ENTRY_NOTES || name == ENTRY_CATEGORIES -> {
                            val bytes = readLimited(zip, MAX_JSON_BYTES)
                            totalBytes += bytes.size
                            val text = bytes.toString(Charsets.UTF_8)
                            when (name) {
                                ENTRY_MANIFEST -> manifestJson = text
                                ENTRY_NOTES -> notesJson = text
                                else -> categoriesJson = text
                            }
                        }
                        name.startsWith(IMAGES_DIR) -> {
                            // Tên file trong máy do app TỰ đặt (uuid), chỉ lấy phần đuôi đã lọc
                            // ký tự lạ từ tên trong zip → không thể ghi ra ngoài thư mục ảnh
                            // (chống tấn công đường dẫn kiểu "../../").
                            val ext = name.substringAfterLast('.', "jpg").lowercase(Locale.ROOT)
                                .filter { it.isLetterOrDigit() }.take(5).ifEmpty { "jpg" }
                            val file = File(imagesDir, "${UUID.randomUUID()}.$ext")
                            createdFiles += file
                            totalBytes += copyToFileLimited(zip, file, MAX_IMAGE_BYTES)
                            imageUriByEntry[name] = Uri.fromFile(file).toString()
                        }
                        else -> { /* mục lạ: bỏ qua */ }
                    }
                    if (totalBytes > MAX_TOTAL_BYTES) throw BackupException("File sao lưu quá lớn")
                }
            }

            // ── Kiểm tra file có đúng là bản sao lưu NoteApp không ──
            val manifest = try {
                gson.fromJson(manifestJson, BackupManifest::class.java)
            } catch (e: JsonParseException) {
                null
            }
            if (manifest == null || manifest.format != FORMAT) {
                throw BackupException("Đây không phải file sao lưu của NoteApp")
            }
            if (manifest.version > VERSION) {
                throw BackupException("File sao lưu được tạo bằng phiên bản NoteApp mới hơn. Hãy cập nhật ứng dụng.")
            }

            val parsed: Pair<List<BackupNote>, List<BackupCategory>> = try {
                val notesText = notesJson ?: throw BackupException("File sao lưu thiếu danh sách ghi chú")
                val noteList = gson.fromJson<List<BackupNote>>(
                    notesText, object : TypeToken<List<BackupNote>>() {}.type
                ) ?: emptyList()
                val categoryList = categoriesJson?.let {
                    gson.fromJson<List<BackupCategory>>(it, object : TypeToken<List<BackupCategory>>() {}.type)
                } ?: emptyList()
                Pair(noteList, categoryList)
            } catch (e: JsonParseException) {
                throw BackupException("File sao lưu bị hỏng, không đọc được dữ liệu")
            }
            val backupNotes = parsed.first
            val backupCategories = parsed.second

            // ── Đổi sang đối tượng của app (điền mặc định cho trường thiếu) ──
            val now = System.currentTimeMillis()
            val notes = backupNotes.map { b ->
                Note(
                    title = b.title ?: "",
                    content = b.content ?: "",
                    bgColorHex = b.bgColorHex ?: "#FFF9C4",
                    textColorHex = b.textColorHex ?: "#000000",
                    bgImageUri = b.bgImage?.let { imageUriByEntry[it] },
                    category = b.category?.takeIf { it.isNotBlank() } ?: "Chung",
                    tags = b.tags ?: "",
                    isPinned = b.isPinned,
                    isDeleted = b.isDeleted,
                    deletedAt = b.deletedAt ?: if (b.isDeleted) now else null,
                    reminderAt = b.reminderAt,
                    isLocked = b.isLocked,
                    editCount = b.editCount,
                    expireAt = b.expireAt,
                    createdAt = if (b.createdAt > 0) b.createdAt else now,
                    updatedAt = if (b.updatedAt > 0) b.updatedAt else now
                )
            }
            val categories = backupCategories.mapNotNull { c ->
                val name = c.name
                if (name.isNullOrBlank()) null
                else Category(name = name, colorHex = c.colorHex ?: "#90CAF9")
            }

            val stats = repository.restoreFromBackup(notes, categories)

            // Dọn ảnh đã giải nén nhưng không ghi chú nào dùng (ghi chú trùng bị bỏ qua).
            createdFiles.forEach { f ->
                if (Uri.fromFile(f).toString() !in stats.usedImageUris) f.delete()
            }

            ImportResult(
                stats = stats,
                imagesRestored = stats.usedImageUris.size,
                notesInFile = notes.size
            )
        } catch (e: Exception) {
            createdFiles.forEach { it.delete() }
            throw if (e is BackupException) e else BackupException("Khôi phục thất bại: ${e.message}")
        }
    }

    // ── Tiện ích ────────────────────────────────────────────────────────────

    private fun ZipOutputStream.putJson(name: String, json: String) {
        putNextEntry(ZipEntry(name))
        write(json.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    /** Đọc hết [input] vào mảng byte; quá [max] byte thì báo lỗi thay vì ngốn bộ nhớ. */
    private fun readLimited(input: InputStream, max: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > max) throw BackupException("Có mục dữ liệu quá lớn trong file")
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    private fun copyToFileLimited(input: InputStream, file: File, max: Long): Long {
        var total = 0L
        FileOutputStream(file).use { out ->
            val buffer = ByteArray(8192)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                if (total > max) {
                    out.close()
                    file.delete()
                    throw BackupException("Có ảnh nền quá lớn (trên ${max / (1024 * 1024)} MB) trong file")
                }
                out.write(buffer, 0, n)
            }
        }
        return total
    }

    /** Đếm số byte đã ghi để báo dung lượng file zip. */
    private class CountingOutputStream(out: OutputStream) : FilterOutputStream(out) {
        var count = 0L
            private set

        override fun write(b: Int) {
            out.write(b)
            count++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
            count += len
        }
    }
}
