package com.xiaoxiong.weather.ui.game

import com.xiaoxiong.weather.ui.weather.weatherSceneStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * 天空静态层缓存键（[PlaneSkyKey]）的尺寸桶化单测：
 * 宽 / 高向上取整到 [PLANE_SKY_BUCKET_PX] 倍数后作键，旋转 / 分屏拖动的小幅尺寸变化
 * 命中同一键不再整屏重烘焙；跨桶、昼夜、场景样式变化仍正确失效。
 */
class PlaneSkyCacheTest {
    @Test
    fun planeSkyBucketPx_roundsUpToBucketMultiple() {
        assertEquals("非正尺寸按无缓存降级", 0, planeSkyBucketPx(0f))
        assertEquals(0, planeSkyBucketPx(-5f))
        assertEquals("非有限值按无缓存降级", 0, planeSkyBucketPx(Float.NaN))
        assertEquals(0, planeSkyBucketPx(Float.POSITIVE_INFINITY))
        assertEquals(PLANE_SKY_BUCKET_PX, planeSkyBucketPx(1f))
        assertEquals("恰好对齐不膨胀", PLANE_SKY_BUCKET_PX, planeSkyBucketPx(64f))
        assertEquals(128, planeSkyBucketPx(65f))
        assertEquals(1024, planeSkyBucketPx(1024f))
        assertEquals(1088, planeSkyBucketPx(1025f))
        // 非整数像素先 ceil 再入桶
        assertEquals(1088, planeSkyBucketPx(1024.2f))
        assertEquals(1152, planeSkyBucketPx(1088.2f))
    }

    @Test
    fun skyKey_nearbySizesWithinBucket_hitSameKey() {
        val style = weatherSceneStyle(0, true)
        // 同桶内的小幅尺寸变化（宽差 55px、高差 20px，均 < 64px）：桶化后同键，不重烘焙
        val a = PlaneSkyKey(planeSkyBucketPx(1025f), planeSkyBucketPx(2400f), style, true)
        val b = PlaneSkyKey(planeSkyBucketPx(1080f), planeSkyBucketPx(2420f), style, true)
        assertEquals(a, b)
    }

    @Test
    fun skyKey_crossBucket_orDifferentStyleOrDayNight_miss() {
        val style = weatherSceneStyle(0, true)
        val base = PlaneSkyKey(planeSkyBucketPx(1080f), planeSkyBucketPx(2400f), style, true)
        // 跨桶（1080 → 1088 桶，1160 → 1216 桶）不命中
        assertNotEquals(base, PlaneSkyKey(planeSkyBucketPx(1160f), planeSkyBucketPx(2400f), style, true))
        // 昼夜 / 场景样式仍参与键
        assertNotEquals(base, base.copy(isDay = false))
        assertNotEquals(base, base.copy(style = weatherSceneStyle(3, true)))
    }
}
