package com.xiaoxiong.weather.data

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/**
 * 卫星云图负缓存：上游持续 404/失败时，一次失败后短时间内不再重打十几张瓦片。
 *
 * 不依赖 MockWebServer：URL 是写死的常量，这里用一个"任何请求都立刻失败"的
 * 拦截器替代网络，只关心上游调用次数。
 */
class SatelliteFailureCacheTest {
    private fun failingRepository(calls: AtomicInteger): RadarMapRepository {
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor { _ ->
                    calls.incrementAndGet()
                    throw IOException("offline")
                }.build()
        return RadarMapRepository(client, versionName = "test")
    }

    @Test
    fun failureIsCachedUntilExpiryAndForceRefreshBypassesIt() =
        runBlocking {
            val calls = AtomicInteger()
            val repository = failingRepository(calls)

            assertNull(repository.loadSatelliteCloudMap(latitude = 39.9, longitude = 116.4))
            val afterFirst = calls.get()
            assertTrue("首次加载应真的打上游", afterFirst > 0)

            assertNull(repository.loadSatelliteCloudMap(latitude = 39.9, longitude = 116.4))
            assertEquals("负缓存命中时不应再打上游", afterFirst, calls.get())

            assertNull(
                repository.loadSatelliteCloudMap(
                    latitude = 39.9,
                    longitude = 116.4,
                    forceRefresh = true,
                ),
            )
            assertTrue("forceRefresh 必须绕过负缓存", calls.get() > afterFirst)
        }

    @Test
    fun failureCacheIsPerCoordinate() =
        runBlocking {
            val calls = AtomicInteger()
            val repository = failingRepository(calls)

            assertNull(repository.loadSatelliteCloudMap(latitude = 39.9, longitude = 116.4))
            val afterFirst = calls.get()

            // 换城市必须重新尝试，不能被上一个坐标的失败挡住
            assertNull(repository.loadSatelliteCloudMap(latitude = 31.2, longitude = 121.5))
            assertTrue("不同坐标不应复用负缓存", calls.get() > afterFirst)
        }
}
