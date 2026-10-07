package com.xiaoxiong.weather.data

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.mockito.Mockito

/** gridKey 必须按 floor 分格：截断（向零取整）会让负纬度/负经度整体偏移半格。 */
class LocationHelperGridKeyTest {
    private val helper = LocationHelper(Mockito.mock(Context::class.java))

    @Test
    fun gridKey_negativeCoordinates_floorsLikePositiveAxis() {
        // 悉尼（南半球负纬度）：-33.865° 落在 [-33.87, -33.86) 格子 → -3387；
        // 截断实现会得到 -3386（向零取整），与正半轴分格不一致
        assertEquals("-3387,15120", helper.gridKey(-33.865, 151.209))
    }

    @Test
    fun gridKey_nearZeroNegative_floorsToMinusOneCell() {
        assertEquals("-1,-1", helper.gridKey(-0.001, -0.001))
        assertEquals("0,0", helper.gridKey(0.0, 0.0))
    }

    @Test
    fun gridKey_sameCellGroupsTogether_adjacentCellDiffers() {
        assertEquals(helper.gridKey(-33.8651, 151.2091), helper.gridKey(-33.8659, 151.2099))
        assertNotEquals(helper.gridKey(-33.865, 151.209), helper.gridKey(-33.874, 151.209))
    }
}
