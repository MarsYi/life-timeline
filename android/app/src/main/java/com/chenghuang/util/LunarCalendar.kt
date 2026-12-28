package com.chenghuang.util

import java.time.LocalDate

/** 本地农历换算（1900–2100），用于离线创建/完成农历事件与月历投影。 */
object LunarCalendar {
    data class LunarDate(val year: Int, val month: Int, val day: Int, val isLeap: Boolean)

    private const val MIN_YEAR = 1900
    private const val MAX_YEAR = 2100

    // 每年农历正月初一对应的 epoch day（1970-01-01 = 0）
    private val YEAR_STARTS = intArrayOf(
        -25537,-25153,-24799,-24444,-24061,-23707,-23352,-22968,-22614,-22259,-21875,-21521,-21137,-20783,-20429,-20045,-19691,-19336,-18952,-18597,
        -18213,-17859,-17505,-17121,-16767,-16413,-16028,-15674,-15319,-14935,-14581,-14198,-13844,-13489,-13105,-12750,-12396,-12012,-11658,-11274,
        -10920,-10566,-10182,-9827,-9473,-9088,-8734,-8380,-7996,-7642,-7258,-6904,-6549,-6165,-5811,-5456,-5072,-4718,-4335,-3980,
        -3626,-3242,-2887,-2533,-2149,-1794,-1441,-1057,-702,-318,36,391,775,1129,1483,1867,2221,2605,2959,3314,
        3698,4053,4407,4791,5145,5529,5883,6237,6621,6976,7331,7715,8069,8423,8806,9161,9545,9899,10254,10638,
        10992,11346,11730,12084,12439,12823,13177,13562,13916,14270,14654,15008,15362,15746,16101,16485,16839,17194,17578,17932,
        18286,18670,19024,19379,19763,20117,20501,20855,21209,21593,21948,22302,22686,23041,23425,23779,24133,24517,24871,25225,
        25609,25964,26319,26703,27057,27441,27795,28149,28533,28887,29242,29626,29981,30365,30719,31073,31456,31811,32165,32549,
        32904,33258,33642,33996,34380,34734,35089,35473,35827,36182,36566,36920,37304,37658,38012,38396,38751,39105,39489,39844,
        40198,40582,40936,41320,41674,42029,42413,42767,43122,43505,43859,44243,44597,44952,45336,45691,46045,46429,46783,47137,47521,
    )
    private val LEAP_MONTHS = intArrayOf(
        8,0,0,5,0,0,4,0,0,2,0,6,0,0,5,0,0,2,0,7,0,0,5,0,0,4,0,0,2,0,6,0,0,5,0,0,3,0,7,0,0,6,0,0,4,0,0,2,0,7,
        0,0,5,0,0,3,0,8,0,0,6,0,0,4,0,0,3,0,7,0,0,5,0,0,4,0,8,0,0,6,0,0,4,0,10,0,0,6,0,0,5,0,0,3,0,8,0,0,5,0,
        0,4,0,0,2,0,7,0,0,5,0,0,4,0,9,0,0,6,0,0,4,0,0,2,0,6,0,0,5,0,0,3,0,11,0,0,6,0,0,5,0,0,2,0,7,0,0,5,0,0,
        3,0,8,0,0,6,0,0,4,0,0,3,0,7,0,0,5,0,0,4,0,8,0,0,6,0,0,4,0,0,3,0,7,0,0,5,0,0,4,0,8,0,0,6,0,0,4,0,0,2,0,
    )
    // 低 12 位为 1–12 月每月天数（0=29,1=30），第 12 位为闰月天数
    private val MONTH_BITS = intArrayOf(
        3026,1874,3749,2858,1611,2715,6822,1386,2905,2986,1874,3493,2853,2635,6731,685,1387,1461,3497,7826,
        3730,3365,3373,2646,694,6869,1748,3753,3914,3730,1702,1323,2647,6486,2906,1748,5985,1865,6931,2707,
        1323,5403,2733,1386,7589,2980,2889,3403,2709,2733,1334,2733,6858,1458,3493,7842,3402,1429,2711,1366,
        1397,2773,1746,1877,3749,1610,1615,2715,2778,1386,2921,2994,2898,2853,2859,2635,2731,685,1389,5545,
        3497,3474,3733,3365,3661,2646,694,757,1749,3753,3922,3730,3366,1326,2647,2774,858,1749,2921,1865,
        1683,2715,1323,2651,2734,1386,3541,2980,2889,3411,2709,1325,1373,2741,2986,1490,3493,7818,3402,3221,
        2718,1366,2741,2778,1746,1893,1829,1611,1623,3243,1370,1390,2921,3922,2898,2853,7435,2635,1195,699,
        1453,2922,3498,3474,3749,3365,2645,6733,1206,1461,5842,3785,3986,3730,3366,5398,2647,1238,4965,1877,
        1865,1867,1683,2731,1323,2651,2746,1386,2917,2986,2890,3477,2709,1325,1389,2741,1450,1493,3493,3402,
        3661,3222,3278,1366,2741,6866,1746,3749,1834,1675,1687,1195,1371,5462,2922,1874,2965,2885,2699,2639,1195,
    )

    private fun hasYear(year: Int) = year in MIN_YEAR..MAX_YEAR

    private fun leapMonth(year: Int): Int =
        if (hasYear(year)) LEAP_MONTHS[year - MIN_YEAR] else 0

    private fun monthLength(year: Int, month: Int, leap: Boolean): Int {
        if (!hasYear(year) || month !in 1..12) return 29
        val bits = MONTH_BITS[year - MIN_YEAR]
        return if (leap) 29 + ((bits shr 12) and 1) else 29 + ((bits shr (month - 1)) and 1)
    }

    /** 农历年月日 → 公历日期；闰月不存在回退到同月非闰月，三十不存在回退到廿九。 */
    fun lunarToSolar(lunarYear: Int, month: Int, day: Int, isLeap: Boolean = false): LocalDate? {
        if (!hasYear(lunarYear) || month !in 1..12 || day !in 1..30) return null
        val orders = buildList {
            if (isLeap && leapMonth(lunarYear) == month) add(true)
            add(false)
        }
        val days = if (day == 30) listOf(30, 29) else listOf(day)
        for (leap in orders) {
            for (d in days) {
                if (d > monthLength(lunarYear, month, leap)) continue
                var offset = 0
                for (m in 1 until month) {
                    offset += monthLength(lunarYear, m, false)
                    if (leapMonth(lunarYear) == m) offset += monthLength(lunarYear, m, true)
                }
                if (leap) offset += monthLength(lunarYear, month, false)
                return LocalDate.ofEpochDay(YEAR_STARTS[lunarYear - MIN_YEAR].toLong() + offset + (d - 1))
            }
        }
        return null
    }

    fun solarToLunar(date: LocalDate): LunarDate? {
        val epoch = date.toEpochDay()
        var lo = 0
        var hi = YEAR_STARTS.size - 1
        var idx = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (YEAR_STARTS[mid].toLong() <= epoch) {
                idx = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        if (idx < 0) return null
        val year = MIN_YEAR + idx
        var remaining = epoch - YEAR_STARTS[idx]
        val leap = leapMonth(year)
        for (m in 1..12) {
            val len = monthLength(year, m, false)
            if (remaining < len) return LunarDate(year, m, remaining.toInt() + 1, false)
            remaining -= len
            if (leap == m) {
                val leapLen = monthLength(year, m, true)
                if (remaining < leapLen) return LunarDate(year, m, remaining.toInt() + 1, true)
                remaining -= leapLen
            }
        }
        return LunarDate(year, 12, 29, false)
    }

    fun nextLunarOccurrence(month: Int, day: Int, isLeap: Boolean, onOrAfter: LocalDate): LocalDate? {
        val lunarYear = solarToLunar(onOrAfter)?.year ?: return null
        for (y in lunarYear..(lunarYear + 11)) {
            val cand = lunarToSolar(y, month, day, isLeap)
            if (cand != null && !cand.isBefore(onOrAfter)) return cand
        }
        return null
    }

    fun lunarOccurrencesBetween(
        month: Int,
        day: Int,
        isLeap: Boolean,
        start: LocalDate,
        end: LocalDate,
    ): List<LocalDate> {
        if (start.isAfter(end)) return emptyList()
        val lyStart = solarToLunar(start)?.year ?: return emptyList()
        val lyEnd = solarToLunar(end)?.year ?: return emptyList()
        val out = sortedSetOf<LocalDate>()
        for (y in (lyStart - 1)..(lyEnd + 1)) {
            val cand = lunarToSolar(y, month, day, isLeap) ?: continue
            if (!cand.isBefore(start) && !cand.isAfter(end)) out += cand
        }
        return out.toList()
    }

    fun lunarLabel(month: Int, day: Int, isLeap: Boolean = false): String {
        val months = listOf("正", "二", "三", "四", "五", "六", "七", "八", "九", "十", "冬", "腊")
        val m = months.getOrElse(month - 1) { month.toString() }
        return "农历${if (isLeap) "闰" else ""}${m}月${lunarDayLabel(day)}"
    }
}
