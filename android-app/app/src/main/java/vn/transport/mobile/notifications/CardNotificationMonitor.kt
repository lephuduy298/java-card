package vn.transport.mobile.notifications

import android.Manifest
import android.app.NotificationManager
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONObject
import vn.transport.mobile.data.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

data class MonitorBinding(val server: String, val accountId: Long, val generation: String)

/** One process-wide lock orders logout/account switches against delivery and durable checkpoints. */
object CardNotificationMonitor {
    private val guard = Any()
    private val changed = MutableSharedFlow<MonitorBinding>(extraBufferCapacity = 1)
    val changes = changed.asSharedFlow()
    private fun preferences(context: Context) = context.getSharedPreferences("transit_card_notifications", Context.MODE_PRIVATE)
    private fun wantedKey(server: String, accountId: Long) = "wanted:$server:$accountId"
    private fun cursorKey(binding: MonitorBinding) = "cursor:${binding.server}:${binding.accountId}"
    fun wanted(context: Context, server: String, accountId: Long) = preferences(context).getBoolean(wantedKey(server, accountId), true)
    fun asked(context: Context) = preferences(context).getBoolean("permission_asked", false)
    fun markAsked(context: Context) { preferences(context).edit().putBoolean("permission_asked", true).apply() }
    fun allowed(context: Context): Boolean = (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) && context.getSystemService(NotificationManager::class.java).let { it.areNotificationsEnabled() && it.getNotificationChannel(CardNotificationDisplay.EVENT_CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE }
    fun active(context: Context): MonitorBinding? = synchronized(guard) {
        runCatching { preferences(context).getString("active", null)?.let { raw -> JSONObject(raw).let { MonitorBinding(it.getString("server"), it.getLong("accountId"), it.getString("generation")) } } }.getOrNull()
    }
    fun isActive(context: Context, server: String, accountId: Long): Boolean = active(context)?.let { it.server == server && it.accountId == accountId && allowed(context) && wanted(context, server, accountId) } == true
    fun enable(context: Context, server: String, accountId: Long) {
        synchronized(guard) {
            val key = wantedKey(server, accountId)
            val binding = MonitorBinding(server, accountId, "")
            val edit = preferences(context).edit().putBoolean(key, true)
            if (!wanted(context, server, accountId)) edit.remove(cursorKey(binding))
            check(edit.commit())
        }
    }
    fun ensure(context: Context, server: String, accountId: Long): Boolean {
        if (!wanted(context, server, accountId) || !allowed(context)) return false
        synchronized(guard) {
            val old = active(context)
            if (old?.server != server || old.accountId != accountId) {
                context.getSystemService(NotificationManager::class.java).cancelAll()
                val value = JSONObject().put("server", server).put("accountId", accountId).put("generation", java.util.UUID.randomUUID().toString())
                check(preferences(context).edit().putString("active", value.toString()).commit())
            }
        }
        return try { context.startForegroundService(Intent(context, CardMonitorService::class.java));true }
        catch (_: RuntimeException) { stop(context);false }
    }
    fun cursor(context: Context, binding: MonitorBinding): CardEventCursor? = synchronized(guard) {
        runCatching { preferences(context).getString(cursorKey(binding), null)?.let { raw -> JSONObject(raw).let { CardEventCursor(if (it.isNull("cardId")) null else it.getString("cardId"), it.getInt("counter")) } } }.getOrNull()
    }
    private fun save(context: Context, binding: MonitorBinding, cursor: CardEventCursor) {
        check(preferences(context).edit().putString(cursorKey(binding), JSONObject().put("cardId", cursor.cardId ?: JSONObject.NULL).put("counter", cursor.counter).toString()).commit())
    }
    fun deliver(context: Context, binding: MonitorBinding, page: CardEventPage): Boolean = synchronized(guard) {
        if (active(context) != binding || !wanted(context, binding.server, binding.accountId) || !allowed(context)) return@synchronized false
        val previous = cursor(context, binding)
        val delivered = CardEventDelivery.process(page, binding.accountId, previous,
            reset = { CardNotificationDisplay.clearEvents(context) },
            post = { CardNotificationDisplay.post(context, binding, page.cardId, it) },
            save = { save(context, binding, it) })
        if (delivered && (page.items.isNotEmpty() || previous != null && previous.cardId != page.cardId)) changed.tryEmit(binding)
        delivered
    }
    @android.annotation.SuppressLint("MissingPermission") // allowed() is checked under the same lock as logout and delivery.
    fun status(context: Context, binding: MonitorBinding, text: String) {
        synchronized(guard) {
            if (active(context) == binding && allowed(context)) context.getSystemService(NotificationManager::class.java).notify(CardNotificationDisplay.MONITOR_ID, CardNotificationDisplay.monitor(context, text))
        }
    }
    fun stop(context: Context, disable: Boolean = false, expected: MonitorBinding? = null) {
        synchronized(guard) {
            val current = active(context)
            if (expected != null && expected != current) return
            val edit = preferences(context).edit().remove("active")
            if (disable && current != null) edit.putBoolean(wantedKey(current.server, current.accountId), false)
            check(edit.commit())
            context.getSystemService(NotificationManager::class.java).cancelAll()
            context.stopService(Intent(context, CardMonitorService::class.java))
        }
    }
    fun disable(context: Context, server: String, accountId: Long) {
        synchronized(guard) { check(preferences(context).edit().putBoolean(wantedKey(server, accountId), false).commit());stop(context) }
    }
}
