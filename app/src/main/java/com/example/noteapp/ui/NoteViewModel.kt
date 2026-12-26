package com.example.noteapp.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.noteapp.data.ALL_CATEGORIES
import com.example.noteapp.data.Category
import com.example.noteapp.data.Note
import com.example.noteapp.data.NoteRepository
import com.example.noteapp.data.SortOption
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Số ghi chú mỗi trang trên màn hình danh sách. */
const val PAGE_SIZE = 20

// Vòng xoay "đang tải thêm" luôn hiện tối thiểu chừng này mili-giây. Đọc từ database máy
// chỉ mất vài mili-giây, nếu không giữ lại thì vòng xoay chớp tắt không kịp nhìn thấy.
private const val LOAD_MORE_MIN_SPINNER_MS = 500L

class NoteViewModel(private val repository: NoteRepository) : ViewModel() {

    init {
        // Dọn tự động các ghi chú đã nằm trong thùng rác quá 30 ngày, chạy
        // một lần mỗi khi app khởi động ViewModel (không cần WorkManager
        // cho một tác vụ nhẹ và không bắt buộc chạy nền khi app đóng).
        viewModelScope.launch {
            repository.purgeOldTrash(retentionDays = 30)
        }

        // Ghi chú tự huỷ: đặt lại báo thức (mất khi "Buộc dừng" app), rồi cứ 15 giây quét
        // 1 lần để ghi chú hết hạn biến mất ngay cả khi người dùng đang mở app. Danh sách tự
        // cập nhật vì Room phát tín hiệu thay đổi sau khi xoá.
        viewModelScope.launch {
            repository.rescheduleExpiryAlarms()
            while (isActive) {
                repository.purgeExpiredNotes()
                delay(15_000)
            }
        }
    }

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    private val _selectedCategory = MutableStateFlow(ALL_CATEGORIES)
    val selectedCategory: StateFlow<String> = _selectedCategory

    private val _sortOption = MutableStateFlow(SortOption.UPDATED_DESC)
    val sortOption: StateFlow<SortOption> = _sortOption

    val categories: StateFlow<List<Category>> = repository.categories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** "Tên category" -> "số ghi chú", đã kèm sẵn tổng cho ALL_CATEGORIES. */
    val categoryCounts: StateFlow<Map<String, Int>> = repository.categoryCounts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val noteCount: StateFlow<Int> = repository.noteCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val trashCount: StateFlow<Int> = repository.trashCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    // ── Phân trang kiểu "Tải thêm" ─────────────────────────────────────────────────────
    // _pageCount = số trang đang hiển thị (mỗi trang PAGE_SIZE ghi chú). Đổi tìm kiếm /
    // category / sắp xếp thì quay về trang 1 (xem các hàm onXxxChange bên dưới).
    private val _pageCount = MutableStateFlow(1)
    private val _isLoadingMore = MutableStateFlow(false)

    /** true trong lúc đang "tải thêm" — màn hình hiện vòng xoay thay cho nút. */
    val isLoadingMore: StateFlow<Boolean> = _isLoadingMore

    private val filters = combine(_searchQuery, _selectedCategory, _sortOption) { q, c, s -> Triple(q, c, s) }

    /** Các ghi chú đang hiển thị (trang 1..N). null = lần tải đầu tiên chưa xong. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val notes: StateFlow<List<Note>?> = filters
        .flatMapLatest { (q, c, s) ->
            _pageCount.flatMapLatest { pages -> repository.getNotes(q, c, s, pages * PAGE_SIZE) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Tổng số ghi chú khớp bộ lọc hiện tại, kể cả phần chưa tải. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val totalMatching: StateFlow<Int> = filters
        .flatMapLatest { (q, c, _) -> repository.countMatching(q, c) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    /**
     * Tải thêm 1 trang. Vòng xoay hiện ngay, các ghi chú mới chỉ hiện ra SAU KHI đã tải xong
     * (cả trang xuất hiện cùng lúc), không rải rác từng cái.
     */
    fun loadMore() {
        if (_isLoadingMore.value) return
        val shown = notes.value?.size ?: return
        if (shown >= totalMatching.value) return

        _isLoadingMore.value = true
        viewModelScope.launch {
            try {
                delay(LOAD_MORE_MIN_SPINNER_MS)
                val target = minOf((_pageCount.value + 1) * PAGE_SIZE, totalMatching.value)
                _pageCount.value += 1
                // Chờ danh sách mới về đủ số lượng rồi mới tắt vòng xoay (tối đa 5 giây).
                withTimeoutOrNull(5_000) { notes.first { (it?.size ?: 0) >= target } }
            } finally {
                _isLoadingMore.value = false
            }
        }
    }


    @OptIn(ExperimentalCoroutinesApi::class)
    val trashedNotesPaged: Flow<List<Note>> = repository.trashedNotes

    fun onSearchQueryChange(value: String) {
        _pageCount.value = 1
        _searchQuery.value = value
    }

    fun onCategorySelected(category: String) {
        _pageCount.value = 1
        _selectedCategory.value = category
    }

    fun onSortOptionSelected(option: SortOption) {
        _pageCount.value = 1
        _sortOption.value = option
    }

    fun saveNote(note: Note, onDone: (Long) -> Unit = {}) = viewModelScope.launch {
        val id = repository.save(note)
        onDone(id)
    }

    /** Xoá "mềm": chuyển ghi chú vào thùng rác, có thể khôi phục sau. */
    fun moveToTrash(note: Note) = viewModelScope.launch {
        repository.moveToTrash(note)
    }

    fun restoreFromTrash(note: Note) = viewModelScope.launch {
        repository.restoreFromTrash(note)
    }

    /** Xoá vĩnh viễn — chỉ dùng trong màn hình Thùng rác. */
    fun deletePermanently(note: Note) = viewModelScope.launch {
        repository.deletePermanently(note)
    }

    fun emptyTrash() = viewModelScope.launch {
        repository.emptyTrash()
    }

    fun addCategory(name: String, colorHex: String) = viewModelScope.launch {
        if (name.isNotBlank()) repository.addCategory(name.trim(), colorHex)
    }

    fun deleteCategory(category: Category) = viewModelScope.launch {
        repository.deleteCategory(category)
    }

    suspend fun getNoteById(id: Long): Note? = repository.getById(id)
    suspend fun getAllTags(): List<String> = repository.getAllTags()

    // ── Nhắc nhở (Reminder) ─────────────────────────────────────────────────
    // Lưu ý: chỉ lưu reminderAt vào DB ở đây. Việc gọi AlarmManager (schedule/
    // cancel) cần Context nên được thực hiện trực tiếp ở NoteEditScreen —
    // ViewModel không nên giữ Context để tránh leak vòng đời.
    fun setReminder(noteId: Long, reminderAt: Long?) = viewModelScope.launch {
        repository.setReminder(noteId, reminderAt)
    }

    // ── Export / Import ────────────────────────────────────────────────────

    /** Lấy toàn bộ ghi chú để export. Mặc định loại trừ ghi chú bí mật. */
    suspend fun getAllNotesForExport(excludeLocked: Boolean = true): List<Note> =
        repository.getAllNotesForExport(excludeLocked)

    /** Import danh sách note đã parse từ file JSON, trả kết quả qua callback. */
    fun importNotes(notes: List<Note>, onResult: (Int) -> Unit) = viewModelScope.launch {
        val count = repository.importNotes(notes)
        onResult(count)
    }

    // ── Ghi chú bí mật (khoá PIN) ────────────────────────────────────────────
    fun setLocked(noteId: Long, isLocked: Boolean) = viewModelScope.launch {
        repository.setLocked(noteId, isLocked)
    }
}

class NoteViewModelFactory(private val repository: NoteRepository) :
    androidx.lifecycle.ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return NoteViewModel(repository) as T
    }
}
