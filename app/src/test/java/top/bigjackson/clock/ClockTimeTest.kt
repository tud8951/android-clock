package top.bigjackson.clock

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import top.bigjackson.clock.time.ClockController
import top.bigjackson.clock.time.ClockTimeCalculator
import top.bigjackson.clock.time.NetworkTimeClient
import top.bigjackson.clock.time.NetworkTimeResult
import top.bigjackson.clock.time.SntpClient
import top.bigjackson.clock.time.SyncAnchor
import top.bigjackson.clock.time.SyncStatus
import top.bigjackson.clock.time.TimeSource
import java.util.Locale
import java.util.TimeZone

class ClockTimeTest {

    private class FakeTimeSource(
        var wallMs: Long,
        var elapsedMs: Long
    ) : TimeSource {
        override fun currentTimeMillis(): Long = wallMs
        override fun elapsedRealtimeMillis(): Long = elapsedMs
    }

    @Test
    fun sntpTimestampRoundTripPreservesMilliseconds() {
        val buffer = ByteArray(48)
        val originalMs = 1_797_134_125_456L

        SntpClient.writeTimeStamp(buffer, 40, originalMs)
        val decodedMs = SntpClient.readTimeStamp(buffer, 40)

        // 32-bit fraction has sub-millisecond precision (~0.23 ns); integer truncation can differ by <= 1 ms.
        assertTrue(kotlin.math.abs(originalMs - decodedMs) <= 1L)
    }

    @Test(expected = IllegalStateException::class)
    fun sntpRejectsKissOfDeathStratumZero() {
        SntpClient.validateReply(leap = 0, mode = 4, stratum = 0, transmitTime = 1_700_000_000_000L)
    }

    @Test
    fun calculatorFormats24HourAnd12HourAccurately() {
        val utc = TimeZone.getTimeZone("UTC")
        // 2026-12-13T00:05:09Z -> 1797120309000? Let's compute via Calendar to avoid hardcoded epoch mistakes.
        val cal = java.util.Calendar.getInstance(utc, Locale.US).apply {
            clear()
            set(2026, java.util.Calendar.DECEMBER, 13, 0, 5, 9)
        }
        val midnightMs = cal.timeInMillis

        val display24 = ClockTimeCalculator.computeDisplayTime(
            epochMillis = midnightMs,
            timeZone = utc,
            locale = Locale.US,
            use24Hour = true
        )
        assertEquals("00:05:09", display24.timeText)
        assertEquals("", display24.amPmText)

        val display12 = ClockTimeCalculator.computeDisplayTime(
            epochMillis = midnightMs,
            timeZone = utc,
            locale = Locale.US,
            use24Hour = false
        )
        assertEquals("12:05:09", display12.timeText)
        assertEquals("AM", display12.amPmText)
    }

    @Test
    fun millisUntilNextSecondAlignsToSecondBoundary() {
        assertEquals(1000L, ClockTimeCalculator.millisUntilNextSecond(1_700_000_000_000L))
        assertEquals(750L, ClockTimeCalculator.millisUntilNextSecond(1_700_000_000_250L))
        assertEquals(1L, ClockTimeCalculator.millisUntilNextSecond(1_700_000_000_999L))
    }

    @Test
    fun syncAnchorAdvancesWithMonotonicElapsedTime() {
        val anchor = SyncAnchor(
            networkTimeMillis = 1_700_000_010_000L,
            elapsedRealtimeMillis = 50_000L,
            offsetFromSystemMillis = 2_000L,
            roundTripDelayMillis = 25L,
            serverHost = "ntp.aliyun.com"
        )
        assertEquals(1_700_000_015_500L, anchor.currentTimeMillis(55_500L))
    }

    @Test
    fun controllerMatchesSystemTimeOfflineAndCalibratesWhenOnline() = runBlocking {
        val utc = TimeZone.getTimeZone("UTC")
        val cal = java.util.Calendar.getInstance(utc, Locale.US).apply {
            clear()
            set(2026, java.util.Calendar.DECEMBER, 13, 14, 30, 10)
        }
        val systemTimeMs = cal.timeInMillis
        val timeSource = FakeTimeSource(wallMs = systemTimeMs, elapsedMs = 1_000L)

        // Network time is +5 seconds ahead of system clock.
        val fakeClient = object : NetworkTimeClient {
            override suspend fun fetchNetworkTime(): Result<NetworkTimeResult> {
                return Result.success(
                    NetworkTimeResult(
                        networkTimeMillis = systemTimeMs + 5_000L,
                        elapsedRealtimeMillis = timeSource.elapsedMs,
                        clockOffsetMillis = 5_000L,
                        roundTripDelayMillis = 20L,
                        serverHost = "time.google.com"
                    )
                )
            }
        }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val controller = ClockController(
                scope = scope,
                timeSource = timeSource,
                networkTimeClient = fakeClient,
                timeZoneProvider = { utc },
                localeProvider = { Locale.US }
            )

            controller.start()
            assertEquals("14:30:10", controller.uiState.value.timeText)
            assertEquals(SyncStatus.Offline, controller.uiState.value.syncStatus)

            // Connecting to internet triggers automatic network verification.
            controller.onNetworkConnectivityChanged(true)
            delay(50)

            assertEquals("14:30:15", controller.uiState.value.timeText)
            val syncStatus = controller.uiState.value.syncStatus
            assertTrue(syncStatus is SyncStatus.Synced)
            assertEquals(5_000L, (syncStatus as SyncStatus.Synced).offsetMillis)

            // Disconnecting reverts to matching system time directly.
            controller.onNetworkConnectivityChanged(false)
            assertEquals("14:30:10", controller.uiState.value.timeText)
            assertEquals(SyncStatus.Offline, controller.uiState.value.syncStatus)
        } finally {
            scope.cancel()
        }
    }
}
