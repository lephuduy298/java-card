package vn.transport.mobile

import android.os.Bundle
import android.os.Build
import android.content.pm.PackageManager
import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import vn.transport.mobile.ui.TransitContent
import vn.transport.mobile.ui.TransitTheme
import vn.transport.mobile.data.ServerAddress
import vn.transport.mobile.notifications.CardNotificationMonitor
import vn.transport.mobile.notifications.CardNotificationDisplay

class MainActivity : ComponentActivity() {
    private var pendingLocalAction: (() -> Unit)? = null
    private lateinit var model: TransitViewModel
    private var notificationPromptInFlight = false
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        notificationPromptInFlight = false
        if (allowed) syncNotifications(false)
        else model.notificationState(false, "Chưa được cấp quyền thông báo. Bạn có thể bật lại tại đây.")
    }
    private val localPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        val action = pendingLocalAction;pendingLocalAction = null
        if (allowed) action?.invoke() else model.localNetworkDenied()
    }
    private fun withLocalNetwork(action: () -> Unit) {
        if (BuildConfig.DEBUG && Build.VERSION.SDK_INT >= 37 && ServerAddress.isLocal(model.state.value.server) && checkSelfPermission("android.permission.ACCESS_LOCAL_NETWORK") != PackageManager.PERMISSION_GRANTED) {
            pendingLocalAction = action;localPermission.launch("android.permission.ACCESS_LOCAL_NETWORK")
        } else action()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        model = ViewModelProvider(this)[TransitViewModel::class.java]
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                CardNotificationMonitor.changes.collect { binding ->
                    val state = model.state.value
                    if (state.user?.id == binding.accountId && state.server == binding.server && !state.purchaseBusy) {
                        model.refreshHome()
                        if (state.tab == 1) model.refreshHistory()
                        if (state.tab == 2) model.refreshCatalog()
                    }
                }
            }
        }
        val actions = object : TransitActions by model {
            override fun toggleCardNotifications() {
                val state = model.state.value;val user = state.user ?: return
                if (state.cardNotificationsEnabled) { CardNotificationMonitor.disable(this@MainActivity, state.server, user.id);model.notificationState(false, "Đã tắt thông báo sử dụng thẻ.");return }
                CardNotificationMonitor.enable(this@MainActivity, state.server, user.id)
                if (CardNotificationMonitor.allowed(this@MainActivity)) syncNotifications(false)
                else if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED && (!CardNotificationMonitor.asked(this@MainActivity) || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) requestNotifications()
                else startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            }
            override fun signIn(username: String, password: String) { withLocalNetwork { model.signIn(username, password) } }
            override fun retrySession() { withLocalNetwork { model.retrySession() } }
            override fun redeemAccount(phone: String, code: String, password: String, confirmation: String, purpose: String) { withLocalNetwork { model.redeemAccount(phone, code, password, confirmation, purpose) } }
            override fun openShop(kind: String) { withLocalNetwork { model.openShop(kind) } }
            override fun refreshShop() { withLocalNetwork { model.refreshShop() } }
            override fun topUp(amount: Long) { withLocalNetwork { model.topUp(amount) } }
            override fun buyPass(product: vn.transport.mobile.data.PurchaseProduct) { withLocalNetwork { model.buyPass(product) } }
            override fun retryPurchase() { withLocalNetwork { model.retryPurchase() } }
        }
        setContent { TransitTheme {
            val state by model.state.collectAsStateWithLifecycle()
            LaunchedEffect(state.user?.id, state.initializing) { syncNotifications(true);openNotificationHistory() }
            TransitContent(state, actions)
        } }
        if (savedInstanceState == null && model.hasSavedSession()) withLocalNetwork { model.retrySession() }
    }
    private fun requestNotifications() {
        if (notificationPromptInFlight || Build.VERSION.SDK_INT < 33) return
        notificationPromptInFlight = true;CardNotificationMonitor.markAsked(this);notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    private fun syncNotifications(prompt: Boolean) {
        if (!::model.isInitialized || model.state.value.initializing) return
        val state = model.state.value;val user = state.user
        if (user == null) { CardNotificationMonitor.stop(this);return }
        CardNotificationDisplay.channels(this)
        if (!CardNotificationMonitor.wanted(this, state.server, user.id)) { CardNotificationMonitor.stop(this);model.notificationState(false, "Đã tắt thông báo sử dụng thẻ.");return }
        if (!CardNotificationMonitor.allowed(this)) {
            CardNotificationMonitor.stop(this)
            model.notificationState(false, "Cho phép thông báo để nhận cập nhật khi thẻ được sử dụng.")
            if (prompt && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED && !CardNotificationMonitor.asked(this)) requestNotifications()
            return
        }
        withLocalNetwork {
            val enabled = CardNotificationMonitor.ensure(this, state.server, user.id)
            model.notificationState(enabled, if (enabled) "Đang theo dõi thẻ, kể cả khi chuyển ứng dụng xuống nền." else "Chưa bật được theo dõi nền. Mở lại ứng dụng và thử lại.")
        }
    }
    private fun openNotificationHistory() {
        if (intent?.getBooleanExtra(CardNotificationDisplay.OPEN_HISTORY, false) == true && ::model.isInitialized && model.state.value.user != null) {
            intent.removeExtra(CardNotificationDisplay.OPEN_HISTORY);model.selectTab(1)
        }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent);setIntent(intent);openNotificationHistory() }
    override fun onResume() {
        super.onResume();syncNotifications(false)
        if (::model.isInitialized && model.state.value.user != null && !model.state.value.purchaseBusy) model.refreshHome()
    }
}
