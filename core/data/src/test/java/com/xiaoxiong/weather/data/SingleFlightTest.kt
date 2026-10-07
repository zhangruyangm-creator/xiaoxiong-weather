package com.xiaoxiong.weather.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class SingleFlightTest {
    /**
     * 回归：owner 协程被取消时，finally 清理若恰逢内部锁被他人持有就必须挂起；
     * 可取消上下文下已取消协程挂起即抛 CancellationException，清理被跳过，
     * in-flight 条目永久残留，之后同 key 调用会一直 await 已取消的 deferred。
     * 修复后清理在 NonCancellable 中执行，条目一定被移除。
     */
    @Test
    fun run_ownerCancelledWhileLockHeld_inFlightEntryStillRemoved() =
        runTest {
            repeat(100) { round ->
                val flight = SingleFlight<String, String>()
                val lock = internalLockOf(flight)

                val started = CompletableDeferred<Unit>()
                val owner =
                    async {
                        flight.run("k") {
                            started.complete(Unit)
                            awaitCancellation()
                        }
                    }
                started.await()

                // 先占住内部锁再取消 owner：finally 里的 withLock 必然需要挂起，
                // 确定性复现「已取消协程在清理时挂起」的窗口
                lock.lock()
                owner.cancel()
                delay(50) // 让 owner 走到 finally 的 withLock 挂起点
                lock.unlock()
                owner.join()

                val executions = AtomicInteger(0)
                val result =
                    runCatching {
                        withTimeout(5_000) {
                            flight.run("k") {
                                executions.incrementAndGet()
                                "fresh-$round"
                            }
                        }
                    }
                assertTrue(
                    "round=$round: 取消后同 key 必须重新执行 block，而不是 await 已取消的 deferred",
                    result.isSuccess,
                )
                assertEquals("fresh-$round", result.getOrNull())
                assertEquals("round=$round", 1, executions.get())
            }
        }

    @Test
    fun run_concurrentSameKey_sharesSingleExecution() =
        runTest {
            val flight = SingleFlight<String, Int>()
            val gate = CompletableDeferred<Unit>()
            val executions = AtomicInteger(0)

            val first =
                async {
                    flight.run("k") {
                        executions.incrementAndGet()
                        gate.await()
                        1
                    }
                }
            while (executions.get() == 0) yield()
            val second = async { flight.run("k") { 2 } }
            gate.complete(Unit)

            assertEquals(1, first.await())
            assertEquals(1, second.await())
            assertEquals(1, executions.get())
        }

    @Suppress("UNCHECKED_CAST")
    private fun internalLockOf(flight: SingleFlight<*, *>): Mutex =
        SingleFlight::class.java
            .getDeclaredField("lock")
            .apply { isAccessible = true }
            .get(flight) as Mutex
}
