package top.bigjackson.clock.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin
import kotlin.time.Duration.Companion.seconds
import top.bigjackson.clock.time.ClockTimeCalculator
import top.bigjackson.clock.time.ClockUiState
import top.bigjackson.clock.time.SyncStatus
import top.bigjackson.clock.ui.theme.ClockTheme

private const val YOUTUBE_URL = "https://www.youtube.com/@CNBigJackson"
private const val BILIBILI_URL = "https://space.bilibili.com/1549550569"

@Composable
fun ClockScreen(
    uiState: ClockUiState,
    onToggleControls: () -> Unit,
    onHideControls: () -> Unit,
    onToggle24Hour: () -> Unit,
    onManualSync: () -> Unit,
    onOpenAbout: () -> Unit,
    onCloseAbout: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(uiState.showControls) {
        if (uiState.showControls) {
            delay(5.seconds)
            onHideControls()
        }
    }

    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .displayCutoutPadding()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onToggleControls
            )
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            val density = LocalDensity.current
            val textMeasurer = rememberTextMeasurer()

            val maxWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            val maxHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

            val baseClockStyle = remember {
                TextStyle(
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                    letterSpacing = 0.02.em,
                    color = Color.White
                )
            }

            // Compute clock font size in exact pixels from screen dimensions so it adapts
            // proportionally across phones, foldables, and tablets without wrapping or clipping.
            val clockFontSizePx = remember(maxWidthPx, maxHeightPx, uiState.amPmText.isNotEmpty()) {
                val referencePx = 100f
                val referenceSp = with(density) { referencePx.toSp() }
                val sampleText = "88:88:88"
                val widthBudgetRatio = if (uiState.amPmText.isNotEmpty()) 0.80f else 0.90f
                val heightBudgetRatio = 0.64f

                val measured = textMeasurer.measure(
                    text = sampleText,
                    style = baseClockStyle.copy(fontSize = referenceSp),
                    maxLines = 1,
                    softWrap = false
                )

                val measuredWidth = measured.size.width.toFloat().coerceAtLeast(1f)
                val measuredHeight = measured.size.height.toFloat().coerceAtLeast(1f)

                val scaleX = (maxWidthPx * widthBudgetRatio) / measuredWidth
                val scaleY = (maxHeightPx * heightBudgetRatio) / measuredHeight
                val initialPx = (referencePx * minOf(scaleX, scaleY)).coerceIn(24f, 1200f)

                // Second-pass refinement to guard against font hinting variance at large sizes.
                val refinedSp = with(density) { initialPx.toSp() }
                val refinedMeasure = textMeasurer.measure(
                    text = sampleText,
                    style = baseClockStyle.copy(fontSize = refinedSp),
                    maxLines = 1,
                    softWrap = false
                )
                val refinedW = refinedMeasure.size.width.toFloat().coerceAtLeast(1f)
                val refinedH = refinedMeasure.size.height.toFloat().coerceAtLeast(1f)
                val adjust = minOf(
                    (maxWidthPx * widthBudgetRatio) / refinedW,
                    (maxHeightPx * heightBudgetRatio) / refinedH,
                    1f
                )
                (initialPx * adjust * 0.98f).coerceAtLeast(24f)
            }

            val clockFontSize = with(density) { clockFontSizePx.toSp() }
            val amPmFontSize = with(density) { (clockFontSizePx * 0.16f).coerceIn(14f * density.density, 52f * density.density).toSp() }
            val metaFontSize = with(density) { (clockFontSizePx * 0.11f).coerceIn(12f * density.density, 28f * density.density).toSp() }
            val verticalGap = with(density) { (maxHeightPx * 0.04f).toDp().coerceIn(8.dp, 28.dp) }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = uiState.timeText,
                        style = baseClockStyle.copy(
                            fontSize = clockFontSize,
                            lineHeight = clockFontSize
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                    if (uiState.amPmText.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = uiState.amPmText,
                            style = TextStyle(
                                color = Color(0xFFD0D0D0),
                                fontSize = amPmFontSize,
                                fontWeight = FontWeight.Medium,
                                fontFeatureSettings = "tnum"
                            ),
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(bottom = with(density) { (clockFontSizePx * 0.12f).toDp() })
                        )
                    }
                }

                Spacer(modifier = Modifier.height(verticalGap))

                StatusLine(
                    dateText = uiState.dateText,
                    syncStatus = uiState.syncStatus,
                    fontSize = metaFontSize
                )
            }
        }

        // Top-left About button (shows and hides together with top-right controls)
        AnimatedVisibility(
            visible = uiState.showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 18.dp, start = 24.dp)
        ) {
            AboutButton(onClick = onOpenAbout)
        }

        AnimatedVisibility(
            visible = uiState.showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 18.dp, end = 24.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ControlPill(
                    label = if (uiState.use24Hour) "24小时制" else "12小时制",
                    onClick = onToggle24Hour
                )
                ControlPill(
                    label = if (uiState.syncStatus is SyncStatus.Syncing) "校时中..." else "立即校时",
                    enabled = (uiState.isNetworkConnected && uiState.syncStatus !is SyncStatus.Syncing),
                    onClick = onManualSync
                )
            }
        }

        if (uiState.showAboutDialog) {
            AboutDialog(onDismiss = onCloseAbout)
        }
    }
}

@Composable
private fun AboutButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val contentColor = Color.White

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF141414),
        border = BorderStroke(1.dp, Color(0xFF333333)),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
            Canvas(modifier = Modifier.size(14.dp)) {
                val radius = size.minDimension / 2f - 1.dp.toPx()
                drawCircle(
                    color = contentColor,
                    radius = radius,
                    style = Stroke(width = 1.4.dp.toPx())
                )
                drawCircle(
                    color = contentColor,
                    radius = 1.dp.toPx(),
                    center = Offset(size.width / 2f, size.height * 0.32f)
                )
                drawLine(
                    color = contentColor,
                    start = Offset(size.width / 2f, size.height * 0.48f),
                    end = Offset(size.width / 2f, size.height * 0.72f),
                    strokeWidth = 1.4.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "关于",
                color = contentColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun AboutDialog(
    onDismiss: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    val scrollState = rememberScrollState()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF101010),
            border = BorderStroke(1.dp, Color(0xFF2C2C2C)),
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = 16.dp)
                .fillMaxWidth()
                .widthIn(max = 480.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(scrollState)
                    .padding(22.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    WatchLogoBadge(modifier = Modifier.size(40.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "桌面时钟",
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "版本号 1.0",
                            color = Color(0xFF9E9E9E),
                            fontSize = 13.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = Color(0xFF222222))
                Spacer(modifier = Modifier.height(14.dp))

                AboutInfoRow(label = "开发者", value = "BigJackson")
                Spacer(modifier = Modifier.height(8.dp))
                AboutInfoRow(label = "版本号", value = "1.0")
                Spacer(modifier = Modifier.height(8.dp))
                AboutInfoRow(
                    label = "技术架构",
                    value = "基于 Kotlin、Jetpack Compose (Material 3) 与 RFC 4330 SNTP 网络校时开发"
                )

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = Color(0xFF222222))
                Spacer(modifier = Modifier.height(12.dp))

                AboutLinkRow(
                    platform = "YouTube",
                    url = YOUTUBE_URL,
                    onClick = { runCatching { uriHandler.openUri(YOUTUBE_URL) } }
                )
                Spacer(modifier = Modifier.height(8.dp))
                AboutLinkRow(
                    platform = "Bilibili",
                    url = BILIBILI_URL,
                    onClick = { runCatching { uriHandler.openUri(BILIBILI_URL) } }
                )

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Surface(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF1E1E1E),
                        border = BorderStroke(1.dp, Color(0xFF3A3A3A))
                    ) {
                        Text(
                            text = "关闭",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchLogoBadge(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val radius = size.minDimension / 2f - 2.dp.toPx()
        val cx = size.width / 2f
        val cy = size.height / 2f
        drawCircle(
            color = Color(0xFF141414),
            radius = radius
        )
        drawCircle(
            color = Color.White,
            radius = radius,
            style = Stroke(width = 2.dp.toPx())
        )
        for (i in 0 until 12) {
            val angle = Math.toRadians(i * 30.0 - 90.0)
            val isMajor = i % 3 == 0
            val rInner = radius * (if (isMajor) 0.72f else 0.80f)
            val rOuter = radius * 0.88f
            drawLine(
                color = if (isMajor) Color.White else Color(0xFFAAAAAA),
                start = Offset(cx + cos(angle).toFloat() * rInner, cy + sin(angle).toFloat() * rInner),
                end = Offset(cx + cos(angle).toFloat() * rOuter, cy + sin(angle).toFloat() * rOuter),
                strokeWidth = (if (isMajor) 1.8 else 1.0).dp.toPx(),
                cap = StrokeCap.Round
            )
        }
        drawLine(
            color = Color.White,
            start = Offset(cx, cy),
            end = Offset(cx - radius * 0.42f, cy - radius * 0.24f),
            strokeWidth = 2.2.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color.White,
            start = Offset(cx, cy),
            end = Offset(cx + radius * 0.58f, cy - radius * 0.34f),
            strokeWidth = 1.6.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawCircle(
            color = Color.White,
            radius = 2.2.dp.toPx(),
            center = Offset(cx, cy)
        )
    }
}

@Composable
private fun AboutInfoRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            color = Color(0xFF8C8C8C),
            fontSize = 13.sp,
            modifier = Modifier.width(72.dp)
        )
        Text(
            text = value,
            color = Color(0xFFEAEAEA),
            fontSize = 13.sp,
            lineHeight = 19.sp,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun AboutLinkRow(
    platform: String,
    url: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = platform,
            color = Color(0xFF8C8C8C),
            fontSize = 13.sp,
            modifier = Modifier.width(72.dp)
        )
        Text(
            text = url,
            color = Color(0xFF90CAF9),
            fontSize = 13.sp,
            textDecoration = TextDecoration.Underline,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun StatusLine(
    dateText: String,
    syncStatus: SyncStatus,
    fontSize: androidx.compose.ui.unit.TextUnit
) {
    val (indicatorColor, statusText) = when (syncStatus) {
        SyncStatus.Offline -> Color(0xFF666666) to "系统时间 · 未联网"
        SyncStatus.Syncing -> Color(0xFFFFC107) to "正在校对网络时间..."
        is SyncStatus.Synced -> {
            val offsetLabel = ClockTimeCalculator.formatOffsetLabel(syncStatus.offsetMillis)
            Color(0xFF4CAF50) to "已网络校时 ($offsetLabel · ${syncStatus.serverHost})"
        }
        is SyncStatus.Failed -> Color(0xFF888888) to "系统时间 · 校时失败"
    }

    val combinedText = if (dateText.isNotEmpty()) {
        "$dateText   ·   $statusText"
    } else {
        statusText
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(color = indicatorColor, shape = CircleShape)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = combinedText,
            style = TextStyle(
                color = Color(0xFF8C8C8C),
                fontSize = fontSize,
                fontWeight = FontWeight.Normal
            ),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ControlPill(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF141414),
        border = BorderStroke(1.dp, Color(0xFF333333))
    ) {
        Text(
            text = label,
            color = if (enabled) Color.White else Color(0xFF666666),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
        )
    }
}

@Preview(name = "Phone Landscape", device = "spec:width=891dp,height=411dp,dpi=420")
@Preview(name = "Compact Phone Landscape", device = "spec:width=640dp,height=360dp,dpi=320")
@Preview(name = "Tablet Landscape", device = "spec:width=1280dp,height=800dp,dpi=240")
@Composable
private fun ClockScreenSyncedPreview() {
    ClockTheme {
        ClockScreen(
            uiState = ClockUiState(
                timeText = "11:55:25",
                dateText = "2026年12月13日 星期日",
                isNetworkConnected = true,
                syncStatus = SyncStatus.Synced(
                    offsetMillis = -12L,
                    roundTripMillis = 28L,
                    serverHost = "ntp.aliyun.com",
                    syncedAtSystemMillis = 0L
                ),
                use24Hour = true,
                showControls = false
            ),
            onToggleControls = {},
            onHideControls = {},
            onToggle24Hour = {},
            onManualSync = {},
            onOpenAbout = {},
            onCloseAbout = {}
        )
    }
}

@Preview(name = "Controls Visible 12H", device = "spec:width=891dp,height=411dp,dpi=420")
@Composable
private fun ClockScreen12HourControlsPreview() {
    ClockTheme {
        ClockScreen(
            uiState = ClockUiState(
                timeText = "11:55:25",
                amPmText = "AM",
                dateText = "2026年12月13日 星期日",
                isNetworkConnected = true,
                syncStatus = SyncStatus.Offline,
                use24Hour = false,
                showControls = true
            ),
            onToggleControls = {},
            onHideControls = {},
            onToggle24Hour = {},
            onManualSync = {},
            onOpenAbout = {},
            onCloseAbout = {}
        )
    }
}

@Preview(name = "About Dialog", device = "spec:width=891dp,height=411dp,dpi=420")
@Composable
private fun ClockScreenAboutDialogPreview() {
    ClockTheme {
        ClockScreen(
            uiState = ClockUiState(
                timeText = "12:09:43",
                dateText = "2026年12月13日 星期日",
                isNetworkConnected = true,
                syncStatus = SyncStatus.Synced(
                    offsetMillis = 5L,
                    roundTripMillis = 22L,
                    serverHost = "ntp.aliyun.com",
                    syncedAtSystemMillis = 0L
                ),
                use24Hour = true,
                showControls = false,
                showAboutDialog = true
            ),
            onToggleControls = {},
            onHideControls = {},
            onToggle24Hour = {},
            onManualSync = {},
            onOpenAbout = {},
            onCloseAbout = {}
        )
    }
}
