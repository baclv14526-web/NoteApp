package com.example.noteapp.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.AlarmOff
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.noteapp.data.Note
import com.example.noteapp.util.ExpiryOptions
import com.example.noteapp.util.ExpiryScheduler
import com.example.noteapp.util.PinManager
import com.example.noteapp.util.ReminderScheduler
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private val bgColorPalette = listOf(
    "#FFF9C4", "#FFCCBC", "#C8E6C9", "#B3E5FC", "#D1C4E9", "#F8BBD0", "#FFFFFF", "#212121"
)
private val textColorPalette = listOf("#000000", "#FFFFFF", "#5D4037", "#1A237E", "#B71C1C", "#1B5E20")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun NoteEditScreen(
    viewModel: NoteViewModel,
    noteId: Long?,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val categories by viewModel.categories.collectAsState()
    val categoryCounts by viewModel.categoryCounts.collectAsState()

    var title by remember { mutableStateOf("") }
    // Nội dung lưu dạng TextFieldValue (chữ + vị trí con trỏ + vùng chọn) thay vì String thuần
    // để biết con trỏ đang ở đâu mà cuộn tới đó. Truyền NGUYÊN giá trị này trả lại ô nhập
    // (không dựng lại mỗi lần vẽ) nên bộ gõ tiếng Việt Telex/VNI vẫn giữ nguyên vùng đang gõ dở.
    var contentValue by remember { mutableStateOf(TextFieldValue("")) }
    val content = contentValue.text

    // Cuộn theo con trỏ: requester + bố cục chữ + trạng thái focus + chiều cao vùng cuộn.
    val contentBringIntoView = remember { BringIntoViewRequester() }
    var contentLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var contentFocused by remember { mutableStateOf(false) }
    var viewportHeight by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    var bgColorHex by remember { mutableStateOf(bgColorPalette[0]) }
    var textColorHex by remember { mutableStateOf(textColorPalette[0]) }
    var bgImageUri by remember { mutableStateOf<String?>(null) }
    var category by remember { mutableStateOf("Chung") }
    var tagsText by remember { mutableStateOf("") }
    var isPinned by remember { mutableStateOf(false) }
    var reminderAt by remember { mutableStateOf<Long?>(null) }
    // Thời điểm ghi chú TỰ HUỶ (null = không tự huỷ) và hộp thoại chọn mốc thời gian.
    var expireAt by remember { mutableStateOf<Long?>(null) }
    var showExpiryDialog by remember { mutableStateOf(false) }
    var isLocked by remember { mutableStateOf(false) }
    var existingNote by remember { mutableStateOf<Note?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var pendingDateMillis by remember { mutableStateOf<Long?>(null) }

    // ── Gate bảo vệ ghi chú bí mật ──────────────────────────────────────────
    // Nếu ghi chú đang mở đã bị khoá (isLocked = true trong DB), người dùng
    // phải nhập đúng PIN trước khi thấy được nội dung thật. isUnlocked chỉ
    // sống trong phiên hiện tại của Composable này — rời màn hình rồi quay
    // lại sẽ phải nhập PIN lại từ đầu (không cache trạng thái mở khoá).
    var noteRequiresPinCheck by remember { mutableStateOf<Boolean?>(null) }
    var isUnlockedThisSession by remember { mutableStateOf(false) }
    var showSetupPinScreen by remember { mutableStateOf(false) }
    var showVerifyPinScreen by remember { mutableStateOf(false) }
    var showForgotPinScreen by remember { mutableStateOf(false) }
    // Khi bấm khoá 1 note mà app chưa từng đặt PIN, cần đặt PIN xong rồi mới
    // thực sự khoá note — cờ này đánh dấu "đang chờ đặt PIN xong để khoá".
    var pendingLockAfterPinSetup by remember { mutableStateOf(false) }

    LaunchedEffect(noteId) {
        if (noteId != null) {
            val note = viewModel.getNoteById(noteId)
            if (note != null) {
                existingNote = note
                title = note.title
                contentValue = TextFieldValue(note.content, TextRange(note.content.length))
                bgColorHex = note.bgColorHex
                textColorHex = note.textColorHex
                bgImageUri = note.bgImageUri
                category = note.category
                tagsText = note.tags
                isPinned = note.isPinned
                reminderAt = note.reminderAt
                expireAt = note.expireAt
                isLocked = note.isLocked
                // Ghi chú đã khoá thì phải xác thực PIN trước khi hiển thị nội
                // dung thật — đặt cờ để UI render màn VerifyPinScreen thay vì
                // form sửa ghi chú bình thường.
                noteRequiresPinCheck = note.isLocked
                if (note.isLocked) showVerifyPinScreen = true
            }
        } else {
            // Ghi chú mới tạo, không cần qua bước xác thực PIN nào cả.
            noteRequiresPinCheck = false
        }
    }

    // ── Màn hình đặt PIN lần đầu (khi bấm khoá note nhưng chưa từng có PIN) ──
    if (showSetupPinScreen) {
        SetupPinScreen(
            onBack = {
                showSetupPinScreen = false
                pendingLockAfterPinSetup = false
            },
            onPinSet = {
                showSetupPinScreen = false
                if (pendingLockAfterPinSetup) {
                    isLocked = true
                    pendingLockAfterPinSetup = false
                    Toast.makeText(context, "Ghi chú sẽ được khoá sau khi lưu", Toast.LENGTH_SHORT).show()
                }
            }
        )
        return
    }

    // ── Màn hình xác thực PIN (khi mở 1 ghi chú đã bị khoá) ──────────────────
    if (showVerifyPinScreen) {
        VerifyPinScreen(
            allowBiometric = true,
            onBack = onBack,
            onSuccess = {
                showVerifyPinScreen = false
                isUnlockedThisSession = true
            },
            onForgotPin = {
                showVerifyPinScreen = false
                showForgotPinScreen = true
            }
        )
        return
    }

    // ── Màn hình quên PIN (đặt lại PIN qua câu hỏi bảo mật) ──────────────────
    if (showForgotPinScreen) {
        ForgotPinScreen(
            onBack = {
                showForgotPinScreen = false
                showVerifyPinScreen = true
            },
            onPinReset = {
                showForgotPinScreen = false
                isUnlockedThisSession = true
            }
        )
        return
    }

    // Ghi chú đã khoá nhưng chưa xác thực xong trong phiên này — không render
    // form sửa ghi chú (chặn nội dung bí mật khỏi bị hiện ra dù chỉ 1 khung
    // hình trước khi VerifyPinScreen kịp hiển thị).
    if (noteRequiresPinCheck == true && !isUnlockedThisSession) {
        return
    }

    // ── Lưu ghi chú + tự động lưu khi bấm Back ─────────────────────────────
    // isSaving chặn lưu 2 lần khi người dùng bấm back/Lưu liên tiếp trong lúc
    // đang ghi vào DB.
    var isSaving by remember { mutableStateOf(false) }

    // Có thay đổi so với bản đã mở hay chưa:
    //  - Ghi chú đã tồn tại: so từng trường với bản gốc trong DB.
    //  - Ghi chú mới: chỉ coi là "có gì để lưu" khi đã gõ tiêu đề hoặc nội dung,
    //    tránh tạo ra ghi chú rỗng khi người dùng mở rồi thoát ngay.
    // ── Luôn đưa con trỏ vào vùng nhìn thấy ─────────────────────────────────────────────
    // Vì sao cần: ô nội dung nằm trong Column có verticalScroll và cao ra theo độ dài chữ.
    // Với ghi chú cũ (dài), chạm vào giữa/cuối rồi bàn phím bật lên làm vùng cuộn bị co lại,
    // còn vị trí cuộn giữ nguyên → con trỏ nằm dưới bàn phím. Cơ chế tự cuộn có sẵn của
    // Compose không đáng tin trong tình huống này, nên ta chủ động cuộn tới con trỏ khi:
    //   - con trỏ đổi chỗ (gõ chữ, chạm vị trí khác, kéo vùng chọn),
    //   - ô nội dung vừa nhận focus,
    //   - bố cục chữ đổi (xuống dòng, dán văn bản dài),
    //   - vùng cuộn đổi kích thước (bàn phím bật/tắt) — lúc này mới biết chỗ trống thật.
    LaunchedEffect(contentValue.selection, contentLayout, viewportHeight, contentFocused) {
        if (!contentFocused) return@LaunchedEffect
        val layout = contentLayout ?: return@LaunchedEffect
        val offset = contentValue.selection.end.coerceIn(0, layout.layoutInput.text.length)
        val cursor = layout.getCursorRect(offset)
        // Cộng phần đệm của khung chữ (16dp ngang, 12dp dọc) để toạ độ khớp với ô nhập.
        val padX = with(density) { 16.dp.toPx() }
        val padY = with(density) { 12.dp.toPx() }
        val marginAbove = with(density) { 8.dp.toPx() }
        // Chừa thêm chỗ phía dưới con trỏ để nó không dính sát mép bàn phím / thanh dưới.
        val marginBelow = with(density) { 56.dp.toPx() }
        contentBringIntoView.bringIntoView(
            Rect(
                left = cursor.left + padX,
                top = cursor.top + padY - marginAbove,
                right = cursor.right + padX,
                bottom = cursor.bottom + padY + marginBelow
            )
        )
    }

    val hasChanges = existingNote.let { orig ->
        if (orig == null) {
            title.isNotBlank() || content.isNotBlank()
        } else {
            title != orig.title ||
                content != orig.content ||
                bgColorHex != orig.bgColorHex ||
                textColorHex != orig.textColorHex ||
                bgImageUri != orig.bgImageUri ||
                category != orig.category ||
                tagsText != orig.tags ||
                isPinned != orig.isPinned ||
                reminderAt != orig.reminderAt ||
                expireAt != orig.expireAt ||
                isLocked != orig.isLocked
        }
    }

    fun saveNoteAndThen(autoSaved: Boolean) {
        if (isSaving) return
        isSaving = true

        // Đang mở ghi chú thì đã quá giờ tự huỷ: KHÔNG lưu lại (lưu sẽ "hồi sinh" ghi chú
        // đã đến hạn xoá) mà xoá luôn đúng quy tắc tự huỷ rồi thoát.
        val expireTime = expireAt
        if (expireTime != null && expireTime <= System.currentTimeMillis()) {
            existingNote?.let { viewModel.deletePermanently(it) }
            Toast.makeText(context, "Ghi chú đã hết hạn nên đã bị xoá", Toast.LENGTH_SHORT).show()
            onBack()
            return
        }

        // Phòng thủ: ghi chú bí mật không được ghim và không đặt nhắc nhở
        // (nội dung sẽ lộ ra Widget / notification).
        val effectivePinned = if (isLocked) false else isPinned
        val effectiveReminder = if (isLocked) null else reminderAt

        val note = (existingNote ?: Note(title = "", content = "")).copy(
            title = title,
            content = contentValue.text,
            bgColorHex = bgColorHex,
            textColorHex = textColorHex,
            bgImageUri = bgImageUri,
            category = category,
            tags = tagsText,
            isPinned = effectivePinned,
            reminderAt = effectiveReminder,
            expireAt = expireTime,
            isLocked = isLocked
        )
        viewModel.saveNote(note) { savedId ->
            // Đặt / huỷ báo thức tự huỷ SAU KHI lưu (ghi chú mới cần id thật làm requestCode).
            if (expireTime != null) {
                ExpiryScheduler.schedule(context, savedId, expireTime)
            } else {
                ExpiryScheduler.cancel(context, savedId)
            }
            // Đặt/huỷ alarm SAU KHI lưu xong vì ghi chú mới cần id thật làm requestCode.
            if (effectiveReminder != null) {
                val ok = ReminderScheduler.schedule(
                    context = context,
                    noteId = savedId,
                    title = title.ifBlank { "Nhắc nhở ghi chú" },
                    content = contentValue.text,
                    triggerAtMillis = effectiveReminder
                )
                if (!ok) {
                    Toast.makeText(
                        context,
                        "Không thể đặt nhắc nhở — vui lòng cấp quyền báo thức chính xác trong Cài đặt",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } else {
                ReminderScheduler.cancel(context, savedId)
            }
            if (autoSaved) {
                Toast.makeText(context, "Đã tự động lưu", Toast.LENGTH_SHORT).show()
            }
            onBack()
        }
    }

    // Back (nút trên thanh hoặc nút/cử chỉ back của hệ thống): có sửa đổi thì
    // tự lưu rồi mới thoát, không có gì thay đổi thì thoát luôn.
    fun handleBack() {
        if (hasChanges) saveNoteAndThen(autoSaved = true) else onBack()
    }

    BackHandler(enabled = true) { handleBack() }

    // Chọn ảnh .png / .jpg / .jpeg từ thư viện để làm nền ghi chú
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            bgImageUri = uri.toString()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (noteId == null) "Ghi chú mới" else "Sửa ghi chú",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { handleBack() }) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                actions = {
                    // Chỉ 1 action chính: Lưu — rõ ràng, không bị chật
                    TextButton(
                        onClick = { saveNoteAndThen(autoSaved = false) }
                    ) {
                        Text(
                            "Lưu",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            )
        },
        bottomBar = {
            // ── Bottom Action Bar — Lock / Pin / Delete ─────────────────────
            // Tách các action phụ xuống đây: thoáng hơn, dễ bấm trên điện thoại,
            // không bị chen nhau với tiêu đề ghi chú trên TopAppBar.
            Surface(
                shadowElevation = 8.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Lock / Unlock
                    IconButton(onClick = {
                        if (!isLocked) {
                            if (!PinManager.isPinSet(context)) {
                                pendingLockAfterPinSetup = true
                                showSetupPinScreen = true
                            } else {
                                isLocked = true
                                Toast.makeText(context, "Ghi chú sẽ được khoá sau khi lưu", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            isLocked = false
                        }
                    }) {
                        Icon(
                            if (isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = if (isLocked) "Đang khoá" else "Khoá ghi chú",
                            tint = if (isLocked) MaterialTheme.colorScheme.error
                                   else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Pin / Unpin
                    IconButton(onClick = { isPinned = !isPinned }) {
                        Icon(
                            Icons.Default.PushPin,
                            contentDescription = if (isPinned) "Đang ghim" else "Ghim ghi chú",
                            tint = if (isPinned) MaterialTheme.colorScheme.primary
                                   else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(Modifier.weight(1f))

                    // Label trạng thái nếu có
                    if (isLocked || isPinned) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isPinned) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        "Đã ghim",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            if (isLocked) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.errorContainer
                                ) {
                                    Text(
                                        "Đã khoá",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                    }

                    // Delete — chỉ hiện khi đang sửa note đã tồn tại
                    if (existingNote != null) {
                        IconButton(onClick = {
                            existingNote?.let {
                                if (expireAt != null) {
                                    // Ghi chú tự huỷ: xoá vĩnh viễn ngay, không vào thùng rác,
                                    // không hỏi lại (deletePermanently tự huỷ luôn các báo thức).
                                    viewModel.deletePermanently(it)
                                    Toast.makeText(context, "Đã xoá vĩnh viễn ghi chú tự huỷ", Toast.LENGTH_SHORT).show()
                                } else {
                                    viewModel.moveToTrash(it)
                                    ReminderScheduler.cancel(context, it.id)
                                }
                            }
                            onBack()
                        }) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Chuyển vào thùng rác",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        val previewBg = runCatching { Color(android.graphics.Color.parseColor(bgColorHex)) }.getOrDefault(Color.White)
        val previewText = runCatching { Color(android.graphics.Color.parseColor(textColorHex)) }.getOrDefault(Color.Black)
        val onImage = bgImageUri != null
        val inputTextColor = if (onImage) Color.White else previewText
        val placeholderColor = inputTextColor.copy(alpha = 0.5f)

        Column(
            modifier = Modifier
                .padding(padding)
                .onSizeChanged { viewportHeight = it.height }   // đổi khi bàn phím bật/tắt
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            // ── Vùng tiêu đề + nội dung dùng chung 1 nền màu/ảnh ───────────
            // Toàn bộ Box co giãn theo nội dung người dùng nhập — không cố định
            // chiều cao — để ảnh/màu nền bao phủ cả tiêu đề lẫn nội dung.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(if (!onImage) previewBg else Color.DarkGray)
                    .border(1.dp, inputTextColor.copy(alpha = 0.10f), RoundedCornerShape(24.dp))
            ) {
                // Ảnh nền (nếu có) trải full, ContentScale.Crop giữ tỉ lệ
                if (onImage) {
                    AsyncImage(
                        model = bgImageUri,
                        contentDescription = null,
                        modifier = Modifier.matchParentSize(),
                        contentScale = ContentScale.Crop
                    )
                    // Gradient overlay tối nhẹ từ trên xuống để chữ dễ đọc
                    Box(
                        Modifier.matchParentSize().background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                colors = listOf(Color.Black.copy(0.15f), Color.Black.copy(0.40f))
                            )
                        )
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    // ── Tiêu đề ─────────────────────────────────────────────
                    TextField(
                        value = title,
                        onValueChange = { title = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = {
                            Text(
                                "Tiêu đề",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = placeholderColor
                            )
                        },
                        textStyle = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = inputTextColor
                        ),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Next
                        ),
                        colors = TextFieldDefaults.colors(
                            unfocusedContainerColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            cursorColor = inputTextColor,
                            focusedTextColor = inputTextColor,
                            unfocusedTextColor = inputTextColor
                        )
                    )

                    // Đường kẻ phân cách mảnh giữa tiêu đề và nội dung
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                            .height(1.dp)
                            .background(inputTextColor.copy(alpha = 0.18f))
                    )

                    // ── Nội dung ─────────────────────────────────────────────
                    BasicTextField(
                        value = contentValue,
                        onValueChange = { contentValue = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 240.dp)
                            .bringIntoViewRequester(contentBringIntoView)
                            .onFocusChanged { contentFocused = it.isFocused },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = inputTextColor,
                            lineHeight = 26.sp
                        ),
                        cursorBrush = SolidColor(inputTextColor),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences
                        ),
                        onTextLayout = { contentLayout = it },
                        decorationBox = { innerTextField ->
                            Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                                if (contentValue.text.isEmpty()) {
                                    Text(
                                        "Nội dung ghi chú...",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = placeholderColor
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )

                    // Bộ đếm từ / ký tự, nhỏ và mờ để không làm rối vùng viết
                    val stats = remember(content) {
                        val words = content.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
                        "$words từ · ${content.length} ký tự"
                    }
                    Text(
                        stats,
                        style = MaterialTheme.typography.labelSmall,
                        color = inputTextColor.copy(alpha = 0.55f),
                        modifier = Modifier
                            .align(Alignment.End)
                            .padding(top = 4.dp, end = 8.dp, bottom = 4.dp)
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Text("Màu nền", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            ColorRow(bgColorPalette, bgColorHex) { bgColorHex = it; bgImageUri = null }

            Spacer(Modifier.height(12.dp))
            Text("Màu chữ", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            ColorRow(textColorPalette, textColorHex) { textColorHex = it }

            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { imagePicker.launch(arrayOf("image/png", "image/jpeg")) }) {
                    Icon(Icons.Default.Image, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Đặt ảnh nền (.png/.jpg/.jpeg)")
                }
                if (bgImageUri != null) {
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { bgImageUri = null }) { Text("Bỏ ảnh") }
                }
            }

            Spacer(Modifier.height(16.dp))
            Text("Category", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(categories) { cat ->
                    FilterChip(
                        selected = category == cat.name,
                        onClick = { category = cat.name },
                        label = { Text("${cat.name} (${categoryCounts[cat.name] ?: 0})") }
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            ModernTextField(
                value = tagsText,
                onValueChange = { tagsText = it },
                label = "Tag",
                placeholder = "urgent, idea, học tập",
                leading = { Text("#", style = MaterialTheme.typography.titleMedium) },
                showClear = true,
                supportingText = "Ngăn cách các tag bằng dấu phẩy",
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
            )

            Spacer(Modifier.height(16.dp))
            Text("Nhắc nhở", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            ReminderCard(
                reminderAt = reminderAt,
                onSetReminder = { showDatePicker = true },
                onClearReminder = { reminderAt = null }
            )

            Spacer(Modifier.height(16.dp))
            Text("Tự huỷ", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            SelfDestructCard(
                expireAt = expireAt,
                onClick = { showExpiryDialog = true },
                onClear = { expireAt = null }
            )

            // Ghi chú mới tạo (chưa lưu lần nào) thì chưa có ngày tạo/sửa thật
            // để hiển thị, nên chỉ hiện khối này khi đang sửa note đã tồn tại.
            existingNote?.let { note ->
                Spacer(Modifier.height(16.dp))
                NoteMetadataCard(note = note)
            }

            Spacer(Modifier.height(40.dp))
        }
    }

    if (showExpiryDialog) {
        AlertDialog(
            onDismissRequest = { showExpiryDialog = false },
            title = { Text("Ghi chú tự huỷ") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "Hết thời gian đã chọn, ghi chú sẽ bị xoá vĩnh viễn ngay: " +
                            "không vào thùng rác và không hỏi lại.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.height(8.dp))
                    ExpiryOptions.all.forEach { option ->
                        TextButton(
                            onClick = {
                                expireAt = System.currentTimeMillis() + option.millis
                                showExpiryDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(option.label, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showExpiryDialog = false }) { Text("Đóng") } }
        )
    }

    // ── Bước 1: chọn ngày ────────────────────────────────────────────────────
    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = reminderAt ?: System.currentTimeMillis()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pendingDateMillis = datePickerState.selectedDateMillis
                    showDatePicker = false
                    showTimePicker = true
                }) { Text("Tiếp tục") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Huỷ") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    // ── Bước 2: chọn giờ, sau đó ghép ngày + giờ thành 1 timestamp ──────────
    if (showTimePicker) {
        val calendar = remember { Calendar.getInstance() }
        val timePickerState = rememberTimePickerState(
            initialHour = calendar.get(Calendar.HOUR_OF_DAY),
            initialMinute = calendar.get(Calendar.MINUTE),
            is24Hour = true
        )
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Chọn giờ nhắc") },
            text = { TimePicker(state = timePickerState) },
            confirmButton = {
                TextButton(onClick = {
                    val dateMillis = pendingDateMillis ?: System.currentTimeMillis()
                    val combined = Calendar.getInstance().apply {
                        timeInMillis = dateMillis
                        set(Calendar.HOUR_OF_DAY, timePickerState.hour)
                        set(Calendar.MINUTE, timePickerState.minute)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }.timeInMillis

                    if (combined <= System.currentTimeMillis()) {
                        Toast.makeText(context, "Vui lòng chọn thời điểm trong tương lai", Toast.LENGTH_SHORT).show()
                    } else {
                        reminderAt = combined
                    }
                    showTimePicker = false
                }) { Text("Xác nhận") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Huỷ") }
            }
        )
    }
}

@Composable
private fun NoteMetadataCard(note: Note) {
    val dayFormat = remember { SimpleDateFormat("dd/MM/yy", Locale("vi")) }
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale("vi")) }
    val created = java.util.Date(note.createdAt)
    val updated = java.util.Date(note.updatedAt)

    // 3 ô nhỏ cạnh nhau: ngày giờ tách 2 dòng có chủ đích nên không bao giờ
    // bị xuống dòng ngẫu nhiên như khi để cả "dd/MM/yyyy lúc HH:mm" trong 1 hàng.
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MetaStat(
            label = "Ngày tạo",
            primary = dayFormat.format(created),
            secondary = timeFormat.format(created),
            modifier = Modifier.weight(1f)
        )
        MetaStat(
            label = "Sửa gần nhất",
            primary = dayFormat.format(updated),
            secondary = timeFormat.format(updated),
            modifier = Modifier.weight(1f)
        )
        MetaStat(
            label = "Số lần sửa",
            primary = note.editCount.toString(),
            secondary = if (note.editCount == 0) "chưa sửa" else "lần",
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun MetaStat(label: String, primary: String, secondary: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                primary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                secondary,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SelfDestructCard(
    expireAt: Long?,
    onClick: () -> Unit,
    onClear: () -> Unit
) {
    val dayFormat = remember { SimpleDateFormat("dd/MM/yyyy", Locale("vi")) }
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale("vi")) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (expireAt != null) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.Timer,
                contentDescription = null,
                tint = if (expireAt != null) MaterialTheme.colorScheme.error else Color.Gray
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                if (expireAt != null) {
                    val date = java.util.Date(expireAt)
                    Text(
                        "${timeFormat.format(date)} · ${dayFormat.format(date)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "Còn ${ExpiryOptions.formatRemaining(expireAt - System.currentTimeMillis())} · xoá vĩnh viễn, không qua thùng rác",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                } else {
                    Text(
                        "Không tự huỷ",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "Chạm để chọn thời gian tự huỷ",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
            if (expireAt != null) {
                IconButton(onClick = onClear) {
                    Icon(Icons.Default.Close, contentDescription = "Bỏ tự huỷ")
                }
            }
        }
    }
}

@Composable
private fun ReminderCard(
    reminderAt: Long?,
    onSetReminder: () -> Unit,
    onClearReminder: () -> Unit
) {
    val dayFormat = remember { SimpleDateFormat("dd/MM/yyyy", Locale("vi")) }
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale("vi")) }

    // Cả thẻ chạm được để đặt/đổi giờ — bỏ nút "Đổi giờ" chữ dài chen vào hàng,
    // chỉ còn 1 nút ✕ nhỏ để xoá nhắc nhở.
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSetReminder),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (reminderAt != null) Icons.Default.Alarm else Icons.Default.AlarmOff,
                contentDescription = null,
                tint = if (reminderAt != null) MaterialTheme.colorScheme.primary else Color.Gray
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                if (reminderAt != null) {
                    val date = java.util.Date(reminderAt)
                    Text(
                        "${dayFormat.format(date)} · ${timeFormat.format(date)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "Chạm để đổi giờ",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                } else {
                    Text(
                        "Chưa đặt nhắc nhở",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "Chạm để đặt ngày giờ",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
            if (reminderAt != null) {
                IconButton(onClick = onClearReminder) {
                    Icon(Icons.Default.Close, contentDescription = "Bỏ nhắc nhở")
                }
            }
        }
    }
}

@Composable
private fun ColorRow(palette: List<String>, selected: String, onSelect: (String) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(palette) { hex ->
            val color = runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color.Gray)
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(color)
                    .border(
                        width = if (hex == selected) 3.dp else 1.dp,
                        color = if (hex == selected) MaterialTheme.colorScheme.primary else Color.Gray,
                        shape = CircleShape
                    )
                    .clickable { onSelect(hex) }
            )
        }
    }
}
