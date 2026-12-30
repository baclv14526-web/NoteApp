package com.example.noteapp.data

import android.content.Context
import com.example.noteapp.util.ExpiryScheduler
import com.example.noteapp.util.ReminderScheduler
import com.example.noteapp.widget.WidgetUpdater
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * [applicationContext] chỉ dùng để gọi WidgetUpdater.refresh() sau các thao
 * tác ghi có thể ảnh hưởng tới ghi chú ghim hiển thị trên Home Screen widget.
 * Đây là Application Context nên không có rủi ro leak (sống suốt vòng đời app).
 */
class NoteRepository(private val dao: NoteDao, private val applicationContext: Context) {

    /** [limit] ghi chú đầu tiên khớp bộ lọc, theo kiểu sắp xếp đã chọn. */
    fun getNotes(query: String, category: String, sortOption: SortOption, limit: Int): Flow<List<Note>> =
        dao.getNotesLimited(query.trim(), category, sortOption.name, limit)

    /** Tổng số ghi chú khớp bộ lọc (không phụ thuộc số trang đã tải). */
    fun countMatching(query: String, category: String): Flow<Int> =
        dao.countMatching(query.trim(), category)

    val noteCount: Flow<Int> = dao.countAll()
    val categories: Flow<List<Category>> = dao.getCategories()

    /**
     * Map "tên category" -> "số ghi chú", kèm sẵn key ALL_CATEGORIES ("Tất cả")
     * là tổng toàn bộ ghi chú chưa xoá — dùng để hiện "Công việc (5)" trên chip.
     * Category chưa có ghi chú nào sẽ không xuất hiện trong map (UI tự hiểu
     * là 0 khi không tìm thấy key, xem NoteListScreen/NoteEditScreen).
     */
    val categoryCounts: Flow<Map<String, Int>> = dao.getCategoryCounts().map { list ->
        val byCategory = list.associate { it.name to it.count }
        val total = byCategory.values.sum()
        byCategory + (ALL_CATEGORIES to total)
    }

    suspend fun getById(id: Long) = dao.getById(id)

    /**
     * Lưu ghi chú rồi làm mới widget — vì thao tác này có thể vừa mới ghim/bỏ
     * ghim note, hoặc sửa nội dung của một note đang được ghim và hiển thị
     * trên Home Screen.
     *
     * editCount được tự tính lại ở đây (không tin giá trị UI truyền vào):
     * nếu note.id == 0 (tạo mới lần đầu) thì editCount giữ 0; nếu note đã tồn
     * tại trong DB thì lấy editCount hiện có + 1. Cách này tránh bug nếu màn
     * hình sửa quên đồng bộ editCount khi copy dữ liệu từ note gốc.
     */
    suspend fun save(note: Note): Long {
        val effectiveEditCount = if (note.id == 0L) {
            0
        } else {
            val existing = dao.getById(note.id)
            (existing?.editCount ?: 0) + 1
        }
        val id = dao.upsert(note.copy(editCount = effectiveEditCount, updatedAt = System.currentTimeMillis()))
        WidgetUpdater.refresh(applicationContext)
        return id
    }

    suspend fun addCategory(name: String, colorHex: String) =
        dao.insertCategory(Category(name = name, colorHex = colorHex))
    suspend fun deleteCategory(category: Category) = dao.deleteCategory(category)

    suspend fun getAllTags(): List<String> =
        dao.getAllTagStrings()
            .flatMap { it.split(",") }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()

    // ── Thùng rác ───────────────────────────────────────────────────────────

    /** Xoá "mềm": chuyển ghi chú vào thùng rác, có thể khôi phục sau đó. */
    suspend fun moveToTrash(note: Note) {
        dao.moveToTrash(note.id, System.currentTimeMillis())
        WidgetUpdater.refresh(applicationContext)
    }

    suspend fun restoreFromTrash(note: Note) {
        dao.restoreFromTrash(note.id)
        WidgetUpdater.refresh(applicationContext)
    }

    val trashedNotes: Flow<List<Note>> = dao.getTrashedNotes()
    val trashCount: Flow<Int> = dao.countTrashed()

    /** Xoá vĩnh viễn một ghi chú (dùng trong màn Thùng rác). */
    suspend fun deletePermanently(note: Note) {
        dao.delete(note)
        // Ghi chú không còn thì báo thức nhắc nhở / tự huỷ của nó cũng phải huỷ theo.
        ReminderScheduler.cancel(applicationContext, note.id)
        ExpiryScheduler.cancel(applicationContext, note.id)
        WidgetUpdater.refresh(applicationContext)
    }

    suspend fun emptyTrash() {
        dao.emptyTrash()
        WidgetUpdater.refresh(applicationContext)
    }

    // ── Ghi chú tự huỷ ──────────────────────────────────────────────────────

    /**
     * Xoá vĩnh viễn NGAY mọi ghi chú đã quá hạn tự huỷ: không vào thùng rác, không hỏi
     * xác nhận. Trả về số ghi chú đã xoá. An toàn khi gọi nhiều lần (không có gì hết hạn
     * thì chỉ là 1 câu SELECT rất nhẹ).
     */
    suspend fun purgeExpiredNotes(): Int {
        val now = System.currentTimeMillis()
        val ids = dao.getExpiredIds(now)
        if (ids.isEmpty()) return 0
        dao.deleteExpired(now)
        ids.forEach {
            ReminderScheduler.cancel(applicationContext, it)
            ExpiryScheduler.cancel(applicationContext, it)
        }
        WidgetUpdater.refresh(applicationContext)
        return ids.size
    }

    /**
     * Đặt lại báo thức tự huỷ cho mọi ghi chú còn hạn. Báo thức bị mất khi khởi động lại
     * máy hoặc khi người dùng "Buộc dừng" app, nên gọi ở BootReceiver và mỗi lần mở app.
     */
    suspend fun rescheduleExpiryAlarms() {
        dao.getPendingExpiryNotes(System.currentTimeMillis()).forEach { note ->
            note.expireAt?.let { ExpiryScheduler.schedule(applicationContext, note.id, it) }
        }
    }

    /** Tự động dọn các ghi chú đã nằm trong thùng rác quá [retentionDays] ngày. */
    suspend fun purgeOldTrash(retentionDays: Int = 30) {
        val cutoff = System.currentTimeMillis() - retentionDays * 24L * 60 * 60 * 1000
        dao.purgeOldTrash(cutoff)
    }

    // ── Export / Import ────────────────────────────────────────────────────
    /**
     * [excludeLocked] mặc định true: ghi chú bí mật (isLocked) sẽ KHÔNG được
     * đưa vào file export .txt/.pdf/.json — vì các file này không mã hoá,
     * xuất note bí mật ra sẽ vô hiệu hoá hoàn toàn mục đích của tính năng khoá.
     * Người dùng có thể chủ động chọn bao gồm nếu thực sự muốn (UI sẽ cảnh báo).
     */
    suspend fun getAllNotesForExport(excludeLocked: Boolean = true): List<Note> {
        val all = dao.getAllNotesForExport()
        return if (excludeLocked) all.filterNot { it.isLocked } else all
    }

    /** Import danh sách ghi chú, trả về số lượng ghi chú mới được thêm thành công.
     *
     *  Tự động tạo category chưa tồn tại trong bảng categories — đảm bảo chip
     *  lọc xuất hiện đúng sau khi import, không cần người dùng tạo tay.
     *  Tags không cần xử lý thêm vì được lưu thẳng trong cột tags của note.
     */
    suspend fun importNotes(notes: List<Note>): Int {
        // 1. Lấy danh sách category đang có trong DB
        val existingCategories = dao.getCategoryNames().toMutableSet()

        // 2. Tìm các category trong file import chưa tồn tại → tạo mới
        notes.map { it.category }
            .filter { it.isNotBlank() }
            .distinct()
            .filter { it !in existingCategories }
            .forEach { newCat ->
                dao.insertCategory(Category(name = newCat, colorHex = "#90CAF9"))
                existingCategories.add(newCat)
            }

        // 3. Insert các ghi chú, id = 0 để Room tự sinh id mới
        val toInsert = notes.map { it.copy(id = 0) }
        val result = dao.insertAll(toInsert).count { it != -1L }
        if (result > 0) WidgetUpdater.refresh(applicationContext)
        return result
    }

    // ── Sao lưu .zip đầy đủ ─────────────────────────────────────────────────
    // (Tách riêng khỏi Export/Import .txt/.pdf/.json ở trên, không dùng chung hàm nào.)

    suspend fun getAllNotesForBackup(): List<Note> = dao.getAllNotesIncludingTrash()

    suspend fun getAllCategories(): List<Category> = dao.getCategoriesOnce()

    /**
     * Khôi phục từ file sao lưu .zip. Chỉ THÊM, không ghi đè dữ liệu đang có:
     *  - Tự tạo category còn thiếu (giữ màu trong file).
     *  - Bỏ qua ghi chú đã có sẵn (trùng ngày tạo + tiêu đề + nội dung) nên nhập cùng 1 file
     *    nhiều lần không sinh bản sao.
     *  - Bỏ qua ghi chú đã quá hạn tự huỷ (nhập xong cũng bị xoá ngay).
     *  - Đặt lại báo thức nhắc nhở / tự huỷ cho ghi chú vừa nhập.
     */
    suspend fun restoreFromBackup(notes: List<Note>, categories: List<Category>): RestoreStats {
        val now = System.currentTimeMillis()

        // 1. Category còn thiếu
        val existingNames = dao.getCategoryNames().toMutableSet()
        var newCategories = 0
        for (c in categories + notes.map { Category(name = it.category) }) {
            if (c.name.isBlank() || c.name == ALL_CATEGORIES) continue
            if (!existingNames.add(c.name)) continue
            dao.insertCategory(Category(name = c.name, colorHex = c.colorHex))
            newCategories++
        }

        // 2. Lọc ghi chú trùng / hết hạn
        val seen = dao.getAllNotesIncludingTrash()
            .map { Triple(it.createdAt, it.title, it.content) }
            .toHashSet()
        var duplicates = 0
        var expired = 0
        val toInsert = ArrayList<Note>()
        for (n in notes) {
            val exp = n.expireAt
            if (exp != null && exp <= now) { expired++; continue }
            if (!seen.add(Triple(n.createdAt, n.title, n.content))) { duplicates++; continue }
            toInsert += n.copy(id = 0)          // id = 0: Room tự cấp id mới
        }

        // 3. Ghi vào DB rồi đặt lại báo thức
        val ids = if (toInsert.isEmpty()) emptyList() else dao.insertAll(toInsert)
        toInsert.forEachIndexed { i, n ->
            val id = ids.getOrNull(i) ?: return@forEachIndexed
            if (id <= 0) return@forEachIndexed
            val reminder = n.reminderAt
            if (reminder != null && reminder > now && !n.isDeleted && !n.isLocked) {
                ReminderScheduler.schedule(
                    applicationContext, id, n.title.ifBlank { "Nhắc nhở ghi chú" }, n.content, reminder
                )
            }
            n.expireAt?.let { ExpiryScheduler.schedule(applicationContext, id, it) }
        }
        if (toInsert.isNotEmpty()) WidgetUpdater.refresh(applicationContext)

        return RestoreStats(
            imported = toInsert.size,
            skippedDuplicates = duplicates,
            skippedExpired = expired,
            newCategories = newCategories,
            lockedImported = toInsert.count { it.isLocked },
            usedImageUris = toInsert.mapNotNull { it.bgImageUri }.toSet()
        )
    }

    // ── Nhắc nhở (Reminder) ─────────────────────────────────────────────────
    suspend fun setReminder(noteId: Long, reminderAt: Long?) = dao.setReminder(noteId, reminderAt)
    suspend fun getActiveReminders(): List<Note> = dao.getActiveReminders(System.currentTimeMillis())

    // ── Widget ──────────────────────────────────────────────────────────────
    val pinnedNotesFlow: Flow<List<Note>> = dao.getPinnedNotesFlow()
    suspend fun getPinnedNotesOnce(): List<Note> = dao.getPinnedNotesOnce()

    // ── Ghi chú bí mật (khoá PIN) ────────────────────────────────────────────
    /** Khoá/mở khoá một ghi chú. Làm mới widget vì note bị khoá sẽ tự động
     *  biến mất khỏi widget dù đang ghim (xem NoteDao.getPinnedNotesFlow). */
    suspend fun setLocked(noteId: Long, isLocked: Boolean) {
        dao.setLocked(noteId, isLocked)
        WidgetUpdater.refresh(applicationContext)
    }
}

/** Kết quả khôi phục từ file sao lưu .zip (xem NoteRepository.restoreFromBackup). */
data class RestoreStats(
    val imported: Int,
    val skippedDuplicates: Int,
    val skippedExpired: Int,
    val newCategories: Int,
    val lockedImported: Int,
    /** Các ảnh nền thực sự được ghi chú mới dùng — ảnh còn lại sẽ bị dọn khỏi bộ nhớ. */
    val usedImageUris: Set<String>
)
