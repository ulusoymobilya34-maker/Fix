package com.rtl66.player

enum class ContentType(val tag: String, val label: String) {
    LIVE("TV", "Canlı TV"),
    VOD("FİLM", "Filmler"),
    SERIES("DİZİ", "Diziler"),
    RADIO("RADYO", "Radyo")
}

data class ChannelItem(
    val id: String,
    val name: String,
    val group: String,
    val logo: String,
    val url: String,
    val type: ContentType,
    val seriesId: String = ""
)

data class SavedSource(
    val id: String,
    val kind: String,
    val title: String,
    val url: String = "",
    val host: String = "",
    val user: String = "",
    val pass: String = ""
)

data class XtreamConfig(
    val base: String,
    val user: String,
    val pass: String
)

data class EpgSlot(
    val timeRange: String,
    val title: String,
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val desc: String = ""
)

data class ChannelEpg(
    val prev: EpgSlot,
    val now: EpgSlot,
    val next: EpgSlot,
    val allRows: List<EpgSlot> = emptyList()
)

data class SubInfo(
    val status: String = "Bilinmiyor",
    val startDate: String = "--.--.----",
    val endDate: String = "--.--.----",
    val maxConnections: String = "--",
    val activeConnections: String = "--"
)
