package com.xiaoxiong.weather.ui.weather

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.xiaoxiong.weather.R
import com.xiaoxiong.weather.data.City
import com.xiaoxiong.weather.data.todayInSnapshotZone
import com.xiaoxiong.weather.ui.rememberTodayEpochDay
import com.xiaoxiong.weather.util.MoonAstronomy
import com.xiaoxiong.weather.util.MoonPhaseCalculator
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 七日页「月亮」卡：今日月相 + 月出/月落 + 下次满月/新月 + 未来七夜月相轨道。
 * 全部本地计算（见 [MoonPhaseCalculator] / [MoonAstronomy]），无网络。
 * 「今天」取自 [rememberTodayEpochDay]，过夜回前台会刷新（与物候卡一致）。
 */
@Composable
internal fun MoonSection(
    city: City,
    timezoneId: String? = city.timezone,
) {
    val todayTick = rememberTodayEpochDay().value
    val today = remember(todayTick, timezoneId) { todayInSnapshotZone(timezoneId) }
    val zone =
        remember(timezoneId) {
            runCatching { ZoneId.of(timezoneId ?: "UTC") }.getOrDefault(ZoneOffset.UTC)
        }
    val moon = remember(today) { MoonPhaseCalculator.of(today) }
    val nextFull = remember(today) { MoonPhaseCalculator.nextFullMoon(today) }
    val nextNew = remember(today) { MoonPhaseCalculator.nextNewMoon(today) }
    val riseSet =
        remember(today, city.latitude, city.longitude, timezoneId) {
            runCatching { MoonAstronomy.riseSet(today, zone, city.latitude, city.longitude) }.getOrNull()
        }
    val dateFmt = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    val unknown = stringResource(R.string.moon_time_unknown)

    SoftCard(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(
            title = stringResource(R.string.moon_section_title),
            subtitle = stringResource(R.string.moon_section_sub),
            icon = Icons.Filled.DarkMode,
        )
        Spacer(Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            MoonPhaseGlyph(
                cycleFraction = moon.cycleFraction.toFloat(),
                size = 56.dp,
                litColor = Color(0xFFFFF1C2),
                darkColor = Color(0xFF2C3144),
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = stringResource(moon.labelRes),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text =
                        stringResource(
                            R.string.moon_illumination_age,
                            (moon.illumination * 100.0).roundToInt().coerceIn(0, 100),
                            moon.ageDays.roundToInt().coerceIn(0, 30),
                        ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MoonChip(
                label = stringResource(R.string.moon_rise, formatTime(riseSet?.rise, unknown)),
                modifier = Modifier.weight(1f),
            )
            MoonChip(
                label = stringResource(R.string.moon_set, formatTime(riseSet?.set, unknown)),
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.moon_next_full, nextFull.format(dateFmt.withLocale(Locale.getDefault()))),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.moon_next_new, nextNew.format(dateFmt.withLocale(Locale.getDefault()))),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.moon_upcoming),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            for (offset in 0 until 7) {
                val date = today.plusDays(offset.toLong())
                val phase = remember(date) { MoonPhaseCalculator.of(date) }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    MoonPhaseGlyph(
                        cycleFraction = phase.cycleFraction.toFloat(),
                        size = 24.dp,
                        litColor = Color(0xFFFFF1C2),
                        darkColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = date.dayOfMonth.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun MoonChip(
    label: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
                .padding(horizontal = 8.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

private fun formatTime(
    time: LocalTime?,
    unknown: String,
): String = time?.let { String.format(Locale.US, "%02d:%02d", it.hour, it.minute) } ?: unknown
