package com.xiaoxiong.weather.util

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs

class MoonAstronomyTest {
    private val beijing = ZoneId.of("Asia/Shanghai")
    private val bjLat = 39.9042
    private val bjLon = 116.4074

    @Test
    fun riseInstant_altitudeIsNearHorizonThreshold() {
        var checked = 0
        var day = LocalDate.of(2026, 10, 1)
        repeat(20) {
            val rs = MoonAstronomy.riseSet(day, beijing, bjLat, bjLon)
            rs.rise?.let { rt ->
                val instant = rt.atDate(day).atZone(beijing).toInstant()
                val alt = MoonAstronomy.moonAltitudeDeg(instant, bjLat, bjLon)
                assertTrue(
                    "月出时刻高度应≈${MoonAstronomy.MOON_RISE_SUN_ALT_DEG}°，实际 $alt（$day）",
                    abs(alt - MoonAstronomy.MOON_RISE_SUN_ALT_DEG) < 0.4,
                )
                checked++
            }
            day = day.plusDays(1)
        }
        assertTrue("应至少有若干天存在月出", checked >= 5)
    }

    @Test
    fun moonrise_retardsAboutFiftyMinutesPerDay() {
        val days = (0..7).map { LocalDate.of(2026, 10, 1).plusDays(it.toLong()) }
        val minutes =
            days.mapNotNull { day ->
                MoonAstronomy.riseSet(day, beijing, bjLat, bjLon).rise?.let { minutesOfDay(it) }
            }
        val diffs =
            minutes.zipWithNext { a, b ->
                val diff = b - a
                if (diff < -60.0) diff + 24 * 60 else diff
            }
        val avg = diffs.average()
        assertTrue("月出应逐日推迟（平均≈50 分钟），实际 $avg", avg in 30.0..70.0)
    }

    @Test
    fun fullMoon_risesNearSunset() {
        // 找一个月相接近满月的日期
        var day = LocalDate.of(2026, 1, 1)
        val deadline = day.plusDays(60)
        while (day < deadline && abs(MoonPhaseCalculator.of(day).cycleFraction - 0.5) >= 0.02) {
            day = day.plusDays(1)
        }
        assertTrue("应能找到一个满月日", day < deadline)
        val rise = MoonAstronomy.riseSet(day, beijing, bjLat, bjLon).rise
        val sunset = sunset(day)
        assertNotNull("满月日应有月出", rise)
        assertNotNull("满月日应有日落", sunset)
        val diff = abs(minutesOfDay(rise!!) - minutesOfDay(sunset!!))
        assertTrue("满月月出应接近日落（差 $diff 分钟）", diff < 120.0)
    }

    @Test
    fun highLatitude_doesNotThrow() {
        // 北极圈内：可能整天无月出/无月落，必须安全返回（不作内容断言，仅要求不抛异常）
        MoonAstronomy.riseSet(LocalDate.of(2026, 1, 15), ZoneId.of("UTC"), 78.0, 15.0)
    }

    private fun minutesOfDay(t: LocalTime): Double = t.hour * 60.0 + t.minute + t.second / 60.0

    /** 用同一套太阳高度角求日落（本地日），仅测试用。 */
    private fun sunset(date: LocalDate): LocalTime? {
        val start = date.atStartOfDay(beijing).toInstant()
        var prevH = MoonAstronomy.sunAltitudeDeg(start, bjLat, bjLon) - MoonAstronomy.SUN_RISE_SET_ALT_DEG
        for (k in 1..288) {
            val t: Instant = start.plusSeconds(k * 300L)
            val h = MoonAstronomy.sunAltitudeDeg(t, bjLat, bjLon) - MoonAstronomy.SUN_RISE_SET_ALT_DEG
            if (prevH >= 0.0 && h < 0.0) return LocalTime.ofInstant(t, beijing)
            prevH = h
        }
        return null
    }
}
