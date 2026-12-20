package com.example.noteapp.util

/** Các mốc thời gian tự huỷ có sẵn và hàm định dạng "còn bao lâu". */
object ExpiryOptions {

    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE
    private const val DAY = 24 * HOUR

    data class Option(val label: String, val millis: Long)

    val all: List<Option> = listOf(
        Option("30 phút", 30 * MINUTE),
        Option("1 giờ", HOUR),
        Option("6 giờ", 6 * HOUR),
        Option("1 ngày", DAY),
        Option("3 ngày", 3 * DAY),
        Option("1 tuần", 7 * DAY),
        Option("2 tuần", 14 * DAY),
        Option("1 tháng", 30 * DAY),
        Option("3 tháng", 90 * DAY)
    )

    /** Ví dụ: "25 phút", "3 giờ", "2 ngày", "1 tuần", "2 tháng". Làm tròn LÊN. */
    fun formatRemaining(remainingMillis: Long): String {
        if (remainingMillis <= 0) return "sắp xoá"
        val minutes = (remainingMillis + MINUTE - 1) / MINUTE
        if (minutes < 60) return "$minutes phút"
        val hours = (minutes + 59) / 60
        if (hours < 24) return "$hours giờ"
        val days = (hours + 23) / 24
        if (days < 7) return "$days ngày"
        if (days < 30) return "${(days + 6) / 7} tuần"
        return "${(days + 29) / 30} tháng"
    }
}
