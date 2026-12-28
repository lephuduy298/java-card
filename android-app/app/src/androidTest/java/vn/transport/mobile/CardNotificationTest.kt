package vn.transport.mobile

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import vn.transport.mobile.data.*
import vn.transport.mobile.notifications.*

/** Real notification manager, background display, durable cursors and account revocation. No login or card writes. */
@RunWith(AndroidJUnit4::class)
class CardNotificationTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences get() = context.getSharedPreferences("transit_card_notifications", Context.MODE_PRIVATE)
    private val manager get() = context.getSystemService(NotificationManager::class.java)
    private val binding = MonitorBinding("https://notification-test.invalid/",42,"isolated-notification-test")
    private var original: Map<String, *> = emptyMap<String,String>()
    private fun activate(value: MonitorBinding = binding) { preferences.edit().putString("active", JSONObject().put("server",value.server).put("accountId",value.accountId).put("generation",value.generation).toString()).commit() }
    private fun event(n: Int) = CardUsageEvent(n.toLong(),"request-$n",n,"TOP_UP","SUCCESS",100000,100000,null,null,"SIMULATED","OK","2026-12-24T08:00:00Z")
    private fun baseline(n: Int = 0) = CardEventPage(42,"own-card","TC0001",n,n,true,false,emptyList())
    private fun page(n: Int) = CardEventPage(42,"own-card","TC0001",n,n,false,false,listOf(event(n)))
    private fun count(): Int = manager.activeNotifications.count { it.tag?.startsWith(CardNotificationDisplay.EVENT_PREFIX) == true }
    private fun shell(command: String) { android.os.ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText() } }
    private fun awaitCount(expected: Int) { val end=System.currentTimeMillis()+3000;while(count()!=expected && System.currentTimeMillis()<end)Thread.sleep(30);assertEquals(expected,count()) }
    @Before fun setup() {
        original=preferences.all.toMap();context.stopService(android.content.Intent(context,CardMonitorService::class.java));preferences.edit().clear().commit();manager.cancelAll()
        if(Build.VERSION.SDK_INT>=33)InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName,Manifest.permission.POST_NOTIFICATIONS)
        CardNotificationDisplay.channels(context);activate()
    }
    @After fun cleanup() {
        CardNotificationMonitor.stop(context);val edit=preferences.edit().clear();original.forEach { (key,value)->when(value){is String->edit.putString(key,value);is Boolean->edit.putBoolean(key,value);is Int->edit.putInt(key,value);is Long->edit.putLong(key,value);is Float->edit.putFloat(key,value)} };edit.commit()
    }
    @Test fun nativeNotificationAppearsInBackgroundAndRetryDoesNotCreateAnotherOne() {
        assertTrue(CardNotificationMonitor.deliver(context,binding,baseline()))
        shell("input keyevent KEYCODE_HOME")
        assertTrue(CardNotificationMonitor.deliver(context,binding,page(1)));awaitCount(1)
        val shown=manager.activeNotifications.first { it.tag?.startsWith(CardNotificationDisplay.EVENT_PREFIX)==true }.notification
        assertEquals("Nạp tiền thành công",shown.extras.getString(Notification.EXTRA_TITLE));assertTrue(shown.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("100.000đ"))
        assertEquals(Notification.VISIBILITY_PRIVATE,shown.visibility);assertNotNull(shown.publicVersion);assertNotNull(shown.contentIntent)
        val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
        assertTrue(automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS));Thread.sleep(500)
        // Assert notification content through the app's native record; capture System UI for visual review.
        // The emulator can keep Launcher as the active accessibility root while the shade is visible.
        val bitmap=checkNotNull(automation.takeScreenshot())
        java.io.File(context.getExternalFilesDir(null),"notification-acceptance.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) };bitmap.recycle()
        shell("cmd statusbar collapse")
        assertEquals(CardEventCursor("own-card",1),CardNotificationMonitor.cursor(context,binding))
        assertTrue(CardNotificationMonitor.deliver(context,binding,page(1).copy(items=emptyList())));awaitCount(1)
    }
    @Test fun changingAccountRejectsAnInFlightResponseFromTheOldAccount() {
        CardNotificationMonitor.deliver(context,binding,baseline());activate(binding.copy(accountId=43,generation="new-account"))
        assertFalse(CardNotificationMonitor.deliver(context,binding,page(1)));awaitCount(0);assertEquals(0,CardNotificationMonitor.cursor(context,binding)?.counter)
    }
    @Test fun stoppingMonitoringClearsNotificationsAndBlocksAnyLateDelivery() {
        CardNotificationMonitor.deliver(context,binding,baseline());CardNotificationMonitor.deliver(context,binding,page(1));awaitCount(1)
        CardNotificationMonitor.stop(context,expected=binding);awaitCount(0);assertNull(CardNotificationMonitor.active(context));assertFalse(CardNotificationMonitor.deliver(context,binding,page(2)))
    }
    @Test fun subscribingDoesNotReplayHistoryAndTheServiceIsNotExported() {
        assertTrue(CardNotificationMonitor.deliver(context,binding,baseline(12)));awaitCount(0)
        assertTrue(CardNotificationMonitor.deliver(context,binding,page(13)));awaitCount(1)
        val info=context.packageManager.getServiceInfo(ComponentName(context,CardMonitorService::class.java),0);assertFalse(info.exported)
        if(Build.VERSION.SDK_INT>=29)assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,info.foregroundServiceType)
    }
}
