package vn.transport.mobile.notifications

import android.app.*
import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import vn.transport.mobile.MainActivity
import vn.transport.mobile.R
import vn.transport.mobile.data.CardUsageEvent
import java.text.NumberFormat
import java.util.Locale

object CardNotificationDisplay {
    const val MONITOR_CHANNEL = "card_monitor"
    const val EVENT_CHANNEL = "card_usage"
    const val MONITOR_ID = 100
    const val EVENT_PREFIX = "card-usage:"
    const val OPEN_HISTORY = "open_card_history"
    fun channels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(MONITOR_CHANNEL, "Theo dõi thẻ", NotificationManager.IMPORTANCE_LOW).apply { description = "Trạng thái theo dõi thẻ mô phỏng";setSound(null, null) })
        manager.createNotificationChannel(NotificationChannel(EVENT_CHANNEL, "Sử dụng thẻ", NotificationManager.IMPORTANCE_HIGH).apply { description = "Nạp tiền, mua vé và sử dụng thẻ tại trạm";lockscreenVisibility = Notification.VISIBILITY_PRIVATE })
    }
    private fun open(context: Context, history: Boolean): PendingIntent = PendingIntent.getActivity(context, if (history) 1 else 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra(OPEN_HISTORY, history), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun monitor(context: Context, text: String): Notification {
        val stop = PendingIntent.getService(context, 2, Intent(context, CardMonitorService::class.java).setAction(CardMonitorService.STOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(context, MONITOR_CHANNEL).setSmallIcon(R.drawable.ic_card_notification).setContentTitle("Transit đang theo dõi thẻ").setContentText(text)
            .setContentIntent(open(context, false)).setOnlyAlertOnce(true).setOngoing(true).setCategory(Notification.CATEGORY_SERVICE)
            .addAction(Notification.Action.Builder(null, "Tắt theo dõi", stop).build()).build()
    }
    fun text(event: CardUsageEvent): Pair<String,String> {
        fun money(value: Long) = NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(value) + "đ"
        val action = when (event.kind) { "TOP_UP" -> "Nạp tiền";"RENEW" -> "Mua vé tháng";else -> "Quẹt thẻ tại trạm" }
        val title = if (event.status == "SUCCESS") "$action thành công" else "$action không thành công"
        val detail = if (event.status == "REJECTED") when (event.reason) { "INSUFFICIENT" -> "Số dư không đủ";"NO_PASS" -> "Chưa có vé phù hợp";"EXPIRED" -> "Vé đã hết hạn";"WALLET_LIMIT" -> "Vượt trần ví";else -> "Giao dịch bị từ chối" }
            else when (event.kind) { "TOP_UP" -> "+${money(event.amount)}";"RENEW" -> if (event.paymentMethod == "CASH") "${money(event.amount)} · Thanh toán tại quầy" else "-${money(event.amount)} từ ví";else -> "${if (event.route == 1) "Xe buýt" else "Tàu điện"} · Trạm ${event.station ?: "—"} · ${money(event.amount)}" }
        return title to "$detail. Số dư: ${money(event.balanceAfter)}."
    }
    fun post(context: Context, binding: MonitorBinding, cardId: String?, event: CardUsageEvent): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled() || manager.getNotificationChannel(EVENT_CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return false
        val (title, text) = text(event)
        val public = Notification.Builder(context, EVENT_CHANNEL).setSmallIcon(R.drawable.ic_card_notification).setContentTitle("Thẻ vừa được sử dụng").setContentText("Mở Transit để xem chi tiết.").build()
        val notification = Notification.Builder(context, EVENT_CHANNEL).setSmallIcon(R.drawable.ic_card_notification).setContentTitle(title).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open(context, true)).setAutoCancel(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(public)
            .setWhen(runCatching { java.time.Instant.parse(event.createdAt).toEpochMilli() }.getOrDefault(System.currentTimeMillis())).build()
        manager.notify("$EVENT_PREFIX${binding.server}:${binding.accountId}:$cardId:${event.id}", event.counter, notification)
        return true
    }
    fun clearEvents(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.activeNotifications.filter { it.tag?.startsWith(EVENT_PREFIX) == true }.forEach { manager.cancel(it.tag, it.id) }
    }
}
