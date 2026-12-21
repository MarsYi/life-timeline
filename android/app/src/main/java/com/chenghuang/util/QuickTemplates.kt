package com.chenghuang.util

import com.chenghuang.data.model.Category

data class QuickTemplate(
    val key: String,
    val label: String,
    val title: String,
    val categoryName: String,
    val leadDays: Int,
    val repeatUnit: String = "none",
)

data class ResolvedQuickTemplate(
    val key: String,
    val label: String,
    val title: String,
    val categoryId: String,
    val leadDays: Int,
    val repeatUnit: String = "none",
)

private val QUICK_TEMPLATES = listOf(
    QuickTemplate("id-card", "身份证到期", "身份证到期", "证件", 60),
    QuickTemplate("passport", "护照/签证到期", "护照/签证到期", "证件", 60),
    QuickTemplate("driver-license", "驾驶证换证", "驾驶证换证", "证件", 60),
    QuickTemplate("vehicle-check", "车辆年检", "车辆年检", "车辆保养", 30, "year"),
    QuickTemplate("car-insurance", "车险续保", "车险续保", "车辆保养", 30, "year"),
    QuickTemplate("medicine", "药品有效期", "药品有效期", "药品", 30),
    QuickTemplate("checkup", "年度体检", "年度体检", "健康医疗", 14, "year"),
    QuickTemplate("report", "复查/接种提醒", "复查/接种提醒", "健康医疗", 7),
    QuickTemplate("warranty", "家电/数码质保", "家电/数码质保", "家电数码", 30),
    QuickTemplate("filter", "滤芯/耗材更换", "滤芯/耗材更换", "家电数码", 7),
    QuickTemplate("subscription", "会员/订阅续费", "会员/订阅续费", "家电数码", 14),
    QuickTemplate("property-fee", "物业费缴纳", "物业费缴纳", "居家生活", 14),
    QuickTemplate("insurance", "保险续费", "保险续费", "居家生活", 30, "year"),
    QuickTemplate("broadband", "宽带/套餐到期", "宽带/套餐到期", "居家生活", 14),
    QuickTemplate("contract", "合同/证书续期", "合同/证书续期", "工作学习", 30),
)

fun quickTemplatesFor(categories: List<Category>): List<ResolvedQuickTemplate> =
    QUICK_TEMPLATES.mapNotNull { template ->
        val category = categories.firstOrNull { it.name == template.categoryName } ?: return@mapNotNull null
        ResolvedQuickTemplate(
            key = template.key,
            label = template.label,
            title = template.title,
            categoryId = category.id,
            leadDays = template.leadDays,
            repeatUnit = template.repeatUnit,
        )
    }
