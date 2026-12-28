package vn.transport.mobile.notifications

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.*
import kotlinx.coroutines.*
import vn.transport.mobile.BuildConfig
import vn.transport.mobile.data.*

/** Opt-in local demo monitor. No boot receiver, hidden restart, passwords, or card-write API calls. */
class CardMonitorService : Service() {
    companion object { const val STOP = "vn.transport.mobile.STOP_CARD_MONITOR" }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var api: TransitApi? = null
    private var binding: MonitorBinding? = null
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() { super.onCreate();CardNotificationDisplay.channels(this) }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { CardNotificationMonitor.stop(this, disable = true);stopSelf();return START_NOT_STICKY }
        val current = CardNotificationMonitor.active(this)
        if (current == null || !CardNotificationMonitor.allowed(this)) { stopSelf();return START_NOT_STICKY }
        val foreground = CardNotificationDisplay.monitor(this, "Thông báo khi nạp tiền, mua vé hoặc quẹt thẻ.")
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(CardNotificationDisplay.MONITOR_ID, foreground, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(CardNotificationDisplay.MONITOR_ID, foreground)
        } catch (_: RuntimeException) { CardNotificationMonitor.stop(this, expected = current);stopSelf();return START_NOT_STICKY }
        if (binding == current && job?.isActive == true) return START_NOT_STICKY
        job?.cancel();api?.cancelRequests();binding = current
        // A stale background response must never overwrite a newer foreground login cookie.
        val service = TransitApi(current.server, ReadOnlySessionStorage(EncryptedSessionStorage(this)), BuildConfig.DEBUG);api = service
        job = scope.launch {
            var failures = 0
            while (isActive && CardNotificationMonitor.active(this@CardMonitorService) == current) {
                try {
                    if (!service.hasSession()) { stopMonitor(current);break }
                    val page = service.cardEvents(CardNotificationMonitor.cursor(this@CardMonitorService, current))
                    if (!CardNotificationMonitor.deliver(this@CardMonitorService, current, page)) { stopMonitor(current);break }
                    failures = 0
                    updateStatus(if (page.cardId == null) "Chưa có thẻ liên kết. Mở Transit để xem thông tin." else "Đang theo dõi thẻ ••••${page.cardCode.orEmpty().takeLast(4)}.", current)
                    if (page.hasMore) continue
                    delay(3000)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) {
                    if (error is ApiException && error.status in listOf(401,403)) { stopMonitor(current);break }
                    updateStatus("Chưa kết nối được máy chủ. Đang thử kết nối lại…", current)
                    failures = (failures + 1).coerceAtMost(4);delay((3000L shl failures).coerceAtMost(30000L))
                }
            }
        }
        return START_NOT_STICKY
    }
    private fun stopMonitor(current: MonitorBinding) { CardNotificationMonitor.stop(this, expected = current);stopSelf() }
    private fun updateStatus(text: String, current: MonitorBinding) {
        CardNotificationMonitor.status(this, current, text)
    }
    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android's dataSync foreground-service budget is finite; return promptly, never restart in the background.
        binding?.let { CardNotificationMonitor.stop(this, expected = it) };stopSelf()
    }
    override fun onDestroy() {
        job?.cancel();api?.cancelRequests();scope.cancel();binding?.let { CardNotificationMonitor.stop(this, expected = it) }
        stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy()
    }
}
