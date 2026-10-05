package com.xiaoxiong.weather.util

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 月亮升落（低精度月球星历，Schlyter 近似 + 主要摄动项）。
 *
 * 精度约 ±数分钟，仅用于展示（月亮卡），非航海/授时用途。纯本地计算，无网络。
 *
 * 注意：月出/月落**不是**日出日落的翻转——月亮每天在星空东移约 13°、故每天晚出约 50 分钟，
 * 且与纬度/日期/月相耦合（满月时才近似「日落而升、日出而落」；高纬度可能整天无月出或无月落）。
 */
object MoonAstronomy {
    private const val RAD = PI / 180.0
    private const val DEG = 180.0 / PI

    /** 月亮中心升落的参考地平高度：视差(+0.95°) − 蒙气差(0.57°) − 视半径(0.27°) + 中心(+0.125°)。 */
    const val MOON_RISE_SUN_ALT_DEG = 0.125

    /** 太阳上缘升落的标准地平高度 −0.833°（蒙气差 + 视半径）。 */
    const val SUN_RISE_SET_ALT_DEG = -0.833

    data class MoonRiseSet(
        val rise: LocalTime?,
        val set: LocalTime?,
    )

    /**
     * [date]（[zone] 本地日）当天的月出/月落；当天月亮全在地平上/下时对应项为 null。
     */
    fun riseSet(
        date: LocalDate,
        zone: ZoneId,
        latitude: Double,
        longitude: Double,
    ): MoonRiseSet {
        val start = date.atStartOfDay(zone).toInstant()
        val stepSec = 300L
        val steps = 24 * 3600 / stepSec
        var prevT = start
        var prevH = moonAltitudeDeg(prevT, latitude, longitude) - MOON_RISE_SUN_ALT_DEG
        var rise: Instant? = null
        var set: Instant? = null
        for (k in 1..steps) {
            val t = start.plusSeconds(k * stepSec)
            val h = moonAltitudeDeg(t, latitude, longitude) - MOON_RISE_SUN_ALT_DEG
            if (prevH < 0.0 && h >= 0.0 && rise == null) {
                rise = refineCrossing(prevT, t, latitude, longitude, MOON_RISE_SUN_ALT_DEG)
            }
            if (prevH >= 0.0 && h < 0.0 && set == null) {
                set = refineCrossing(prevT, t, latitude, longitude, MOON_RISE_SUN_ALT_DEG)
            }
            prevT = t
            prevH = h
            if (rise != null && set != null) break
        }
        return MoonRiseSet(
            rise?.let { LocalTime.ofInstant(it, zone) },
            set?.let { LocalTime.ofInstant(it, zone) },
        )
    }

    /** [instant] 时刻、给定经纬度（东经为正）的月亮高度角（度）。 */
    fun moonAltitudeDeg(
        instant: Instant,
        latitude: Double,
        longitudeEast: Double,
    ): Double {
        val d = daysSinceJ2000(instant)
        val (ra, dec) = moonEquatorial(d)
        return altitudeDeg(ra, dec, latitude, longitudeEast, d)
    }

    /** 太阳高度角（度），用于黄金时刻/日落对照等。 */
    fun sunAltitudeDeg(
        instant: Instant,
        latitude: Double,
        longitudeEast: Double,
    ): Double {
        val d = daysSinceJ2000(instant)
        val (ra, dec) = sunEquatorial(d)
        return altitudeDeg(ra, dec, latitude, longitudeEast, d)
    }

    private fun refineCrossing(
        lo: Instant,
        hi: Instant,
        latitude: Double,
        longitudeEast: Double,
        threshold: Double,
    ): Instant {
        var a = lo
        var b = hi
        var fa = moonAltitudeDeg(a, latitude, longitudeEast) - threshold
        repeat(24) {
            val mid = a.plusSeconds((b.epochSecond - a.epochSecond) / 2)
            val fm = moonAltitudeDeg(mid, latitude, longitudeEast) - threshold
            if ((fa < 0.0) == (fm < 0.0)) {
                a = mid
                fa = fm
            } else {
                b = mid
            }
        }
        return a.plusSeconds((b.epochSecond - a.epochSecond) / 2)
    }

    private fun altitudeDeg(
        raDeg: Double,
        decDeg: Double,
        latitude: Double,
        longitudeEast: Double,
        d: Double,
    ): Double {
        val lst = norm360(gmstDeg(d) + longitudeEast)
        val h = norm360(lst - raDeg)
        return asin(
            sin(latitude * RAD) * sin(decDeg * RAD) +
                cos(latitude * RAD) * cos(decDeg * RAD) * cos(h * RAD),
        ) * DEG
    }

    /** 月亮的地心赤经/赤纬（度）。 */
    private fun moonEquatorial(d: Double): Pair<Double, Double> {
        val n = 125.1228 - 0.0529538083 * d
        val inc = 5.1454
        val w = 318.0634 + 0.1643573223 * d
        val a = 60.2666
        val e = 0.054900
        val m = 115.3654 + 13.0649929509 * d
        var ea = m
        repeat(8) { ea = m + e * DEG * sin(ea * RAD) }
        val x = a * (cos(ea * RAD) - e)
        val y = a * sqrt(1.0 - e * e) * sin(ea * RAD)
        val v = atan2(y, x) * DEG
        val r = sqrt(x * x + y * y)
        val vw = (v + w) * RAD
        val xe = r * (cos(n * RAD) * cos(vw) - sin(n * RAD) * sin(vw) * cos(inc * RAD))
        val ye = r * (sin(n * RAD) * cos(vw) + cos(n * RAD) * sin(vw) * cos(inc * RAD))
        val ze = r * (sin(vw) * sin(inc * RAD))
        var lon = atan2(ye, xe) * DEG
        var lat = atan2(ze, sqrt(xe * xe + ye * ye)) * DEG

        // 太阳平近点角/平黄经，用于月亮的主要摄动项
        val ms = 356.0470 + 0.9856002585 * d
        val ws = 282.9404 + 4.70935e-5 * d
        val ls = ms + ws
        val lm = n + w + m
        val dAng = lm - ls
        val f = lm - n
        lon +=
            -1.274 * sin((m - 2 * dAng) * RAD) +
            0.658 * sin(2 * dAng * RAD) -
            0.186 * sin(ms * RAD) -
            0.059 * sin((2 * m - 2 * dAng) * RAD) -
            0.057 * sin((m - 2 * dAng + ms) * RAD) +
            0.053 * sin((m + 2 * dAng) * RAD) +
            0.046 * sin((2 * dAng - ms) * RAD) +
            0.041 * sin((m - ms) * RAD) -
            0.035 * sin(dAng * RAD) -
            0.031 * sin((m + ms) * RAD) -
            0.015 * sin((2 * f - 2 * dAng) * RAD) +
            0.011 * sin((m - 4 * dAng) * RAD)
        lat +=
            -0.173 * sin((f - 2 * dAng) * RAD) -
            0.055 * sin((m - f - 2 * dAng) * RAD) -
            0.046 * sin((m + f - 2 * dAng) * RAD) +
            0.033 * sin((f + 2 * dAng) * RAD) +
            0.017 * sin((2 * m + f) * RAD)

        return eclipticToEquatorial(lon, lat, d)
    }

    /** 太阳的地心赤经/赤纬（度）。 */
    private fun sunEquatorial(d: Double): Pair<Double, Double> {
        val e = 0.016709
        val ms = 356.0470 + 0.9856002585 * d
        val ws = 282.9404 + 4.70935e-5 * d
        val ea = ms + e * DEG * sin(ms * RAD) * (1.0 + e * cos(ms * RAD))
        val xv = cos(ea * RAD) - e
        val yv = sqrt(1.0 - e * e) * sin(ea * RAD)
        val v = atan2(yv, xv) * DEG
        val lon = v + ws
        return eclipticToEquatorial(lon, 0.0, d)
    }

    private fun eclipticToEquatorial(
        lonDeg: Double,
        latDeg: Double,
        d: Double,
    ): Pair<Double, Double> {
        val eps = (23.4393 - 3.563e-7 * d) * RAD
        val x = cos(latDeg * RAD) * cos(lonDeg * RAD)
        val y = cos(latDeg * RAD) * sin(lonDeg * RAD)
        val z = sin(latDeg * RAD)
        val yq = y * cos(eps) - z * sin(eps)
        val zq = y * sin(eps) + z * cos(eps)
        val ra = norm360(atan2(yq, x) * DEG)
        val dec = atan2(zq, sqrt(x * x + yq * yq)) * DEG
        return ra to dec
    }

    private fun gmstDeg(d: Double): Double {
        val jd = d + 2451543.5
        return norm360(280.46061837 + 360.98564736629 * (jd - 2451545.0))
    }

    private fun daysSinceJ2000(instant: Instant): Double {
        val jd = instant.epochSecond / 86400.0 + 2440587.5
        return jd - 2451543.5
    }

    private fun norm360(x: Double): Double {
        val r = x % 360.0
        return if (r < 0.0) r + 360.0 else r
    }
}
