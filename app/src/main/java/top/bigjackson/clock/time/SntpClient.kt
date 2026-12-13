package top.bigjackson.clock.time

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import kotlin.math.abs

/**
 * Provides wall-clock and monotonic elapsed time so network round-trip math can be tested on JVM.
 */
interface TimeSource {
    fun currentTimeMillis(): Long
    fun elapsedRealtimeMillis(): Long
}

data class NetworkTimeResult(
    val networkTimeMillis: Long,
    val elapsedRealtimeMillis: Long,
    val clockOffsetMillis: Long,
    val roundTripDelayMillis: Long,
    val serverHost: String
)

interface NetworkTimeClient {
    suspend fun fetchNetworkTime(): Result<NetworkTimeResult>
}

/**
 * Lightweight RFC 4330 SNTP client with multi-server fallback and HTTPS fallback when UDP/123 is blocked.
 */
class SntpClient(
    private val timeSource: TimeSource,
    private val ntpHosts: List<String> = DEFAULT_NTP_HOSTS,
    private val timeoutMs: Int = 3000
) : NetworkTimeClient {

    override suspend fun fetchNetworkTime(): Result<NetworkTimeResult> = withContext(Dispatchers.IO) {
        var lastError: Throwable? = null

        for (host in ntpHosts) {
            val attempt = runCatching { queryBestSample(host) }
            if (attempt.isSuccess) {
                return@withContext attempt
            }
            lastError = attempt.exceptionOrNull()
        }

        // Fallback to HTTPS trace/Date if UDP port 123 is blocked on restricted networks.
        val httpsFallback = runCatching { queryCloudflareHttps() }
        if (httpsFallback.isSuccess) {
            return@withContext httpsFallback
        }

        Result.failure(lastError ?: httpsFallback.exceptionOrNull() ?: IllegalStateException("Network time sync failed"))
    }

    private fun queryBestSample(host: String): NetworkTimeResult {
        var bestResult: NetworkTimeResult? = null
        var lastFailure: Throwable? = null

        repeat(2) {
            val sample = runCatching { querySntpHost(host) }
            val result = sample.getOrNull()
            if (result != null) {
                val currentBest = bestResult
                if (currentBest == null || result.roundTripDelayMillis < currentBest.roundTripDelayMillis) {
                    bestResult = result
                }
            } else {
                lastFailure = sample.exceptionOrNull()
            }
        }

        return bestResult ?: throw (lastFailure ?: IllegalStateException("Failed to query $host"))
    }

    private fun querySntpHost(host: String): NetworkTimeResult {
        val address = InetAddress.getByName(host)
        val buffer = ByteArray(NTP_PACKET_SIZE)
        buffer[0] = (NTP_MODE_CLIENT or (NTP_VERSION shl 3)).toByte()

        return DatagramSocket().use { socket ->
            socket.soTimeout = timeoutMs

            val requestTime = timeSource.currentTimeMillis()
            val requestTicks = timeSource.elapsedRealtimeMillis()
            writeTimeStamp(buffer, TRANSMIT_TIME_OFFSET, requestTime)

            val requestPacket = DatagramPacket(buffer, buffer.size, address, NTP_PORT)
            socket.send(requestPacket)

            val responsePacket = DatagramPacket(buffer, buffer.size)
            socket.receive(responsePacket)

            val responseTicks = timeSource.elapsedRealtimeMillis()
            val elapsedSinceRequest = (responseTicks - requestTicks).coerceAtLeast(0L)
            val responseTime = requestTime + elapsedSinceRequest

            val header = parseHeader(buffer)
            val originateTime = readTimeStamp(buffer, ORIGINATE_TIME_OFFSET)
            val receiveTime = readTimeStamp(buffer, RECEIVE_TIME_OFFSET)
            val transmitTime = readTimeStamp(buffer, TRANSMIT_TIME_OFFSET)

            validateReply(header.leapIndicator, header.mode, header.stratum, transmitTime)

            val effectiveOriginate = if (originateTime > 0L) originateTime else requestTime
            val serverProcessingDelay = if (transmitTime >= receiveTime && receiveTime > 0L) {
                transmitTime - receiveTime
            } else {
                0L
            }
            val roundTripTime = (elapsedSinceRequest - serverProcessingDelay).coerceAtLeast(0L)
            val clockOffset = ((receiveTime - effectiveOriginate) + (transmitTime - responseTime)) / 2L

            NetworkTimeResult(
                networkTimeMillis = responseTime + clockOffset,
                elapsedRealtimeMillis = responseTicks,
                clockOffsetMillis = clockOffset,
                roundTripDelayMillis = roundTripTime,
                serverHost = host
            )
        }
    }

    private fun queryCloudflareHttps(): NetworkTimeResult {
        val url = URL("https://www.cloudflare.com/cdn-cgi/trace")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            requestMethod = "GET"
            useCaches = false
        }
        try {
            val requestTime = timeSource.currentTimeMillis()
            val requestTicks = timeSource.elapsedRealtimeMillis()
            connection.connect()
            val code = connection.responseCode
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val responseTicks = timeSource.elapsedRealtimeMillis()
            val rtt = (responseTicks - requestTicks).coerceAtLeast(0L)
            val responseTime = requestTime + rtt

            if (code !in 200..299) {
                throw IllegalStateException("HTTPS time fallback returned HTTP $code")
            }

            val tsLine = body.lineSequence().firstOrNull { it.startsWith("ts=") }
                ?.removePrefix("ts=")
                ?.trim()
                ?.toDoubleOrNull()
                ?: throw IllegalStateException("Missing ts field in HTTPS time response")

            val serverTimeMs = (tsLine * 1000.0).toLong() + (rtt / 2L)
            val offset = serverTimeMs - responseTime
            return NetworkTimeResult(
                networkTimeMillis = serverTimeMs,
                elapsedRealtimeMillis = responseTicks,
                clockOffsetMillis = offset,
                roundTripDelayMillis = rtt,
                serverHost = "cloudflare (HTTPS)"
            )
        } finally {
            connection.disconnect()
        }
    }

    internal data class NtpHeader(
        val leapIndicator: Int,
        val mode: Int,
        val stratum: Int
    )

    companion object {
        private const val NTP_PORT = 123
        private const val NTP_PACKET_SIZE = 48
        private const val NTP_MODE_CLIENT = 3
        private const val NTP_MODE_SERVER = 4
        private const val NTP_MODE_BROADCAST = 5
        private const val NTP_VERSION = 3
        private const val NTP_LEAP_NOSYNC = 3

        private const val ORIGINATE_TIME_OFFSET = 24
        private const val RECEIVE_TIME_OFFSET = 32
        private const val TRANSMIT_TIME_OFFSET = 40

        internal const val OFFSET_1900_TO_1970 = ((365L * 70L) + 17L) * 24L * 60L * 60L

        val DEFAULT_NTP_HOSTS = listOf(
            "ntp.aliyun.com",
            "time.google.com",
            "time.cloudflare.com",
            "pool.ntp.org"
        )

        internal fun parseHeader(buffer: ByteArray): NtpHeader {
            val firstByte = buffer[0].toInt() and 0xFF
            val leap = (firstByte shr 6) and 0x03
            val mode = firstByte and 0x07
            val stratum = buffer[1].toInt() and 0xFF
            return NtpHeader(leapIndicator = leap, mode = mode, stratum = stratum)
        }

        internal fun validateReply(leap: Int, mode: Int, stratum: Int, transmitTime: Long) {
            if (leap == NTP_LEAP_NOSYNC) {
                throw IllegalStateException("Untrusted NTP server: leap=NOSYNC")
            }
            if (mode != NTP_MODE_SERVER && mode != NTP_MODE_BROADCAST) {
                throw IllegalStateException("Untrusted NTP mode: $mode")
            }
            if (stratum == 0 || stratum > 15) {
                throw IllegalStateException("Untrusted NTP stratum: $stratum")
            }
            if (transmitTime <= 0L) {
                throw IllegalStateException("Invalid NTP transmit timestamp")
            }
        }

        internal fun readTimeStamp(buffer: ByteArray, offset: Int): Long {
            val seconds = read32(buffer, offset)
            val fraction = read32(buffer, offset + 4)
            if (seconds == 0L && fraction == 0L) return 0L
            return ((seconds - OFFSET_1900_TO_1970) * 1000L) + ((fraction * 1000L) / 0x100000000L)
        }

        internal fun writeTimeStamp(buffer: ByteArray, offset: Int, timeMs: Long) {
            if (timeMs == 0L) {
                for (i in 0 until 8) {
                    buffer[offset + i] = 0
                }
                return
            }
            val seconds = timeMs / 1000L
            val milliseconds = abs(timeMs - seconds * 1000L)
            val ntpSeconds = seconds + OFFSET_1900_TO_1970

            write32(buffer, offset, ntpSeconds)
            val fraction = (milliseconds * 0x100000000L) / 1000L
            write32(buffer, offset + 4, fraction)
        }

        private fun read32(buffer: ByteArray, offset: Int): Long {
            val b0 = buffer[offset].toLong() and 0xFFL
            val b1 = buffer[offset + 1].toLong() and 0xFFL
            val b2 = buffer[offset + 2].toLong() and 0xFFL
            val b3 = buffer[offset + 3].toLong() and 0xFFL
            return (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
        }

        private fun write32(buffer: ByteArray, offset: Int, value: Long) {
            buffer[offset] = ((value shr 24) and 0xFFL).toByte()
            buffer[offset + 1] = ((value shr 16) and 0xFFL).toByte()
            buffer[offset + 2] = ((value shr 8) and 0xFFL).toByte()
            buffer[offset + 3] = (value and 0xFFL).toByte()
        }
    }
}
