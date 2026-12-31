package com.chenghuang.data.model

data class AiEventDraft(
    val title: String = "",
    val categoryId: String? = null,
    val mode: String = "record",
    val calendarType: String = "solar",
    val lunarMonth: Int? = null,
    val lunarDay: Int? = null,
    val lunarIsLeap: Boolean = false,
    val date: String = "",
    val leadDays: Int = 7,
    val repeatUnit: String = "none",
    val repeatInterval: Int = 1,
    val repeatMode: String = "fixed_schedule",
    val note: String = "",
)
