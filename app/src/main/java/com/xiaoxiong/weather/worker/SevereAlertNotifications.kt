package com.xiaoxiong.weather.worker

import android.app.NotificationManager
import com.xiaoxiong.weather.data.AlertKind
import com.xiaoxiong.weather.data.AlertSeverity
import com.xiaoxiong.weather.data.WeatherAlertGenerator
import com.xiaoxiong.weather.data.WeatherSnapshot

/**
 * 除临近雨雪外，即使证据只到 WATCH 也值得后台提醒的严重天气类型。
 * 这些预警（高温/寒潮/雾/沙尘/大风/UV/积水等）此前被 Worker 只挑
 * [AlertKind.RAIN_SOON]/[AlertKind.SNOW_SOON] 的逻辑整类漏掉。
 */
internal val SEVERE_NOTIFY_KINDS: Set<AlertKind> =
    setOf(
        AlertKind.STORM,
        AlertKind.HAIL,
        AlertKind.HEAVY_RAIN,
        AlertKind.PONDING,
        AlertKind.SNOW,
        AlertKind.SNOWY_ROAD,
        AlertKind.FREEZING_RAIN,
        AlertKind.FOG,
        AlertKind.LOW_VISIBILITY,
        AlertKind.WIND,
        AlertKind.HEAT,
        AlertKind.HEAT_WAVE,
        AlertKind.COLD,
        AlertKind.COLD_WAVE,
        AlertKind.COOLDOWN,
        AlertKind.UV,
        AlertKind.AIR_QUALITY,
        AlertKind.DUST,
    )

/**
 * 后台通知候选：所有 WARNING 级预警 + [SEVERE_NOTIFY_KINDS] 的 WATCH/INFO 提醒，
 * 并保留历史行为中会推送的临近降雨/降雪。普通「正在下雨/下雪」与 CLEAR 不在此列。
 */
internal fun selectSevereNotificationSpecs(specs: List<WeatherAlertGenerator.Spec>): List<WeatherAlertGenerator.Spec> =
    specs
        .filter { spec ->
            spec.severity == AlertSeverity.WARNING ||
                spec.kind in SEVERE_NOTIFY_KINDS ||
                spec.kind == AlertKind.RAIN_SOON ||
                spec.kind == AlertKind.SNOW_SOON
        }.distinctBy { it.kind to it.titleRes }

/**
 * 推送去重签名：城市 + 类型 + 文案 + 级别；不同预警互不误伤，同签名 6 小时内只发一次。
 * severity 必须在签名里：UV/AQI/沙尘等 WATCH/WARNING 两档共用同一 titleRes，
 * 缺了级别会让 6h 静默窗吞掉 WATCH→WARNING 的升级推送。
 * 旧格式（无 severity 段）条目与新签名天然不匹配，随 6h 窗口自然过期即可，无需迁移。
 */
internal fun severeNotificationSignature(
    cityName: String,
    spec: WeatherAlertGenerator.Spec,
): String = "$cityName|${spec.kind}|${spec.titleRes}|${spec.severity}"

/** 从快照生成通知候选（纯数据计算）：fresh 命中与联网刷新两条分支共用，避免跳过预警评估。 */
internal fun notificationSpecs(snapshot: WeatherSnapshot): List<WeatherAlertGenerator.Spec> =
    WeatherAlertGenerator.specs(
        snapshot.current,
        snapshot.hourly,
        snapshot.daily,
        snapshot.airQuality,
    )

/**
 * 系统层面是否允许展示通知（纯逻辑便于单测）：系统通知开关 + 渠道未被关闭。
 * 渠道不存在（null）视为允许，随后 [WeatherRefreshWorker] 会创建默认渠道。
 */
internal fun canDisplaySystemNotifications(
    systemNotificationsEnabled: Boolean,
    channelImportance: Int?,
): Boolean = systemNotificationsEnabled && channelImportance != NotificationManager.IMPORTANCE_NONE
