package com.chenghuang.util

import com.chenghuang.data.model.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickTemplatesTest {
    private val categories = listOf(
        Category(id = "c1", name = "生日"),
        Category(id = "c2", name = "证件"),
        Category(id = "c3", name = "车辆保养"),
        Category(id = "c4", name = "纪念日"),
        Category(id = "c5", name = "其他"),
        Category(id = "c6", name = "药品"),
        Category(id = "c7", name = "家电数码"),
        Category(id = "c8", name = "健康医疗"),
        Category(id = "c9", name = "居家生活"),
        Category(id = "c10", name = "工作学习"),
    )

    @Test
    fun resolvesAllPresetTemplates() {
        val templates = quickTemplatesFor(categories)

        assertEquals(
            listOf(
                "id-card",
                "passport",
                "driver-license",
                "vehicle-check",
                "car-insurance",
                "medicine",
                "checkup",
                "report",
                "warranty",
                "filter",
                "subscription",
                "property-fee",
                "insurance",
                "broadband",
                "contract",
            ),
            templates.map { it.key },
        )
        assertEquals(ResolvedQuickTemplate("id-card", "身份证到期", "身份证到期", "c2", 60), templates[0])
        assertEquals(ResolvedQuickTemplate("vehicle-check", "车辆年检", "车辆年检", "c3", 30, "year"), templates[3])
        assertEquals(ResolvedQuickTemplate("checkup", "年度体检", "年度体检", "c8", 14, "year"), templates[6])
        assertEquals(ResolvedQuickTemplate("warranty", "家电/数码质保", "家电/数码质保", "c7", 30), templates[8])
        assertEquals(ResolvedQuickTemplate("insurance", "保险续费", "保险续费", "c9", 30, "year"), templates[12])
        assertEquals(ResolvedQuickTemplate("contract", "合同/证书续期", "合同/证书续期", "c10", 30), templates[14])
    }

    @Test
    fun hidesTemplatesForMissingCategories() {
        val oldServerCategories = categories.take(5)
        val templates = quickTemplatesFor(oldServerCategories)

        assertEquals(
            listOf("id-card", "passport", "driver-license", "vehicle-check", "car-insurance"),
            templates.map { it.key },
        )
        assertTrue(quickTemplatesFor(emptyList()).isEmpty())

        val onlyIdCard = quickTemplatesFor(listOf(Category(id = "x", name = "证件")))
        assertEquals(3, onlyIdCard.size)
        assertTrue(onlyIdCard.all { it.categoryId == "x" })
    }

    @Test
    fun matchesCategoryNameExactly() {
        val renamed = listOf(Category(id = "x", name = "药品 "))
        assertTrue(quickTemplatesFor(renamed).none { it.key == "medicine" })
    }
}
