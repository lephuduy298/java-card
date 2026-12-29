package vn.transport.mobile

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vn.transport.mobile.data.*
import vn.transport.mobile.notifications.CardNotificationMonitor

data class Load<out T>(val data: T? = null, val loading: Boolean = false, val error: String? = null)
data class TransitState(
    val initializing: Boolean = true, val user: Passenger? = null, val server: String = "",
    val loginBusy: Boolean = false, val loginError: String? = null, val notice: String? = null, val tab: Int = 0,
    val home: Load<HomeData> = Load(), val query: HistoryQuery = HistoryQuery(), val history: Load<HistoryPage> = Load(),
    val historyLoadingMore: Boolean = false, val historyLoadMoreError: String? = null,
    val catalog: Load<Catalog> = Load(), val detail: Load<Transaction> = Load(), val detailOpen: Boolean = false,
    val passwordBusy: Boolean = false, val passwordError: String? = null,
    val accountCodeBusy: Boolean = false, val accountCodeError: String? = null, val accountCodeSuccess: Boolean = false,
    val purchaseScreen: String? = null, val shop: Load<CustomerShop> = Load(), val purchaseBusy: Boolean = false,
    val purchaseError: String? = null, val purchaseNotice: String? = null, val retryPurchase: CustomerCommand? = null,
    val cardNotificationsEnabled: Boolean = false, val cardNotificationStatus: String = "Bật theo dõi để nhận thông báo sử dụng thẻ."
)
interface TransitActions {
    fun toggleCardNotifications() {}
    fun openShop(kind: String) {}
    fun closeShop() {}
    fun refreshShop() {}
    fun topUp(amount: Long) {}
    fun buyPass(product: PurchaseProduct) {}
    fun retryPurchase() {}
    fun signIn(username: String, password: String)
    fun redeemAccount(phone: String, code: String, password: String, confirmation: String, purpose: String) {}
    fun clearAccountCodeState() {}
    fun retrySession()
    fun changeServer(server: String)
    fun selectTab(tab: Int)
    fun refreshHome()
    fun showHistory(kind: String = "")
    fun historyFilter(kind: String, from: String, to: String)
    fun moveHistory(delta: Int)
    fun loadMoreHistory() { moveHistory(1) }
    fun refreshHistory()
    fun refreshCatalog()
    fun showTransaction(transaction: Transaction)
    fun closeTransaction()
    fun changePassword(current: String, replacement: String)
    fun clearPasswordError()
    fun logout()
}

class TransitViewModel(application: Application) : AndroidViewModel(application), TransitActions {
    private val settings = application.getSharedPreferences("transit_settings", Application.MODE_PRIVATE)
    private val storage = EncryptedSessionStorage(application)
    private var server = runCatching { ServerAddress.normalized(settings.getString("server", BuildConfig.DEFAULT_SERVER_URL)!!, BuildConfig.DEBUG).toString() }.getOrDefault(BuildConfig.DEFAULT_SERVER_URL)
    private var api = TransitApi(server, storage, BuildConfig.DEBUG)
    private val mutable = MutableStateFlow(TransitState(server = server))
    val state = mutable.asStateFlow()
    private var generation = 0
    private var loginJob: Job? = null
    private var homeJob: Job? = null
    private var historyJob: Job? = null
    private var catalogJob: Job? = null
    private var detailJob: Job? = null
    private var passwordJob: Job? = null
    private var accountCodeJob: Job? = null
    private var shopJob: Job? = null
    private var purchaseJob: Job? = null

    init { retrySession() }
    fun hasSavedSession() = api.hasSession()
    fun notificationState(enabled: Boolean, status: String) { mutable.update { it.copy(cardNotificationsEnabled = enabled, cardNotificationStatus = status) } }
    fun localNetworkDenied() { mutable.update { it.copy(initializing = false, loginError = "Cần cho phép kết nối mạng cục bộ để truy cập máy chủ này. Bạn có thể cấp quyền trong Cài đặt ứng dụng hoặc dùng máy chủ HTTPS công khai.") } }
    private fun message(error: Exception) = (error as? ApiException)?.message ?: "Không xử lý được yêu cầu. Vui lòng thử lại."
    private fun stopRequests() {
        listOf(homeJob, historyJob, catalogJob, detailJob, passwordJob, accountCodeJob, shopJob, purchaseJob).forEach { it?.cancel() }
        api.cancelRequests()
    }
    private fun expired() {
        CardNotificationMonitor.stop(getApplication())
        generation++; stopRequests(); api.clear()
        mutable.value = TransitState(initializing = false, server = server, notice = "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.")
    }
    private fun <T> load(begin: (TransitState) -> TransitState, request: (TransitApi) -> T, success: (TransitState, T) -> TransitState, failure: (TransitState, String) -> TransitState, sessionRequired: Boolean = true, minimumLoadingMillis: Long = 0): Job {
        val version = generation; val service = api
        mutable.update(begin)
        return viewModelScope.launch {
            try {
                val startedAt = System.nanoTime()
                val value = try { withContext(Dispatchers.IO) { request(service) } }
                finally {
                    val remaining = minimumLoadingMillis - (System.nanoTime() - startedAt) / 1_000_000
                    if (remaining > 0) delay(remaining)
                }
                if (version == generation) mutable.update { success(it, value) }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                if (version == generation) {
                    if (sessionRequired && error is ApiException && error.status == 401) expired()
                    else mutable.update { failure(it, message(error)) }
                }
            }
        }
    }
    override fun retrySession() {
        if (!api.hasSession()) { mutable.update { it.copy(initializing = false) }; return }
        loginJob?.cancel()
        loginJob = load({ it.copy(initializing = true, loginError = null) }, { it.restore() },
            { old, user -> old.copy(initializing = false, user = user, loginBusy = false) },
            { old, error -> old.copy(initializing = false, loginBusy = false, loginError = error) })
        viewModelScope.launch { loginJob?.join(); if (mutable.value.user != null) refreshHome() }
    }
    override fun signIn(username: String, password: String) {
        if (mutable.value.loginBusy || mutable.value.accountCodeBusy || username.isBlank() || password.isEmpty()) return
        CardNotificationMonitor.stop(getApplication())
        loginJob?.cancel(); mutable.update { it.copy(notice = null) }
        loginJob = load({ it.copy(loginBusy = true, loginError = null) }, { it.login(username.trim(), password) },
            { old, user -> old.copy(initializing = false, loginBusy = false, user = user, tab = 0, notice = null) },
            { old, error -> old.copy(initializing = false, loginBusy = false, loginError = error) }, sessionRequired = false)
        viewModelScope.launch { loginJob?.join(); if (mutable.value.user != null) refreshHome() }
    }
    override fun redeemAccount(phone: String, code: String, password: String, confirmation: String, purpose: String) {
        if (mutable.value.user != null || mutable.value.loginBusy || mutable.value.accountCodeBusy) return
        accountCodeJob = load({ it.copy(accountCodeBusy = true, accountCodeError = null, accountCodeSuccess = false) },
            { it.redeemAccount(phone, code, password, confirmation, purpose) },
            { old, _ -> old.copy(accountCodeBusy = false, accountCodeSuccess = true) },
            { old, error -> old.copy(accountCodeBusy = false, accountCodeError = error) }, sessionRequired = false)
    }
    override fun clearAccountCodeState() {
        if (mutable.value.accountCodeBusy) return
        mutable.update { it.copy(accountCodeError = null, accountCodeSuccess = false) }
    }
    override fun changeServer(server: String) {
        if (mutable.value.user != null || mutable.value.loginBusy || mutable.value.accountCodeBusy) return
        val normalized = try { ServerAddress.normalized(server, BuildConfig.DEBUG).toString() }
        catch (error: IllegalArgumentException) { mutable.update { it.copy(loginError = error.message) }; return }
        generation++;loginJob?.cancel();stopRequests();api.clear()
        CardNotificationMonitor.stop(getApplication())
        this.server = normalized;settings.edit().putString("server", normalized).apply()
        api = TransitApi(normalized, storage, BuildConfig.DEBUG)
        mutable.value = TransitState(initializing = false, server = normalized, notice = "Đã cập nhật địa chỉ máy chủ.")
    }
    override fun selectTab(tab: Int) {
        if (mutable.value.purchaseBusy) return
        mutable.update { it.copy(tab = tab, purchaseScreen = null) }
        if (tab == 0 && !mutable.value.home.loading) refreshHome()
        if (tab == 1 && mutable.value.history.data == null && !mutable.value.history.loading) refreshHistory()
        if (tab == 2 && !mutable.value.catalog.loading) refreshCatalog()
    }
    override fun refreshHome() {
        if (mutable.value.user == null) return
        val previousCard = mutable.value.home.data?.card?.code
        homeJob?.cancel();homeJob = load({ it.copy(home = Load(loading = true)) }, TransitApi::home,
            { old, value -> if (value.card?.code != previousCard) {
                historyJob?.cancel()
                old.copy(home = Load(data = value), history = Load(), historyLoadingMore = false, historyLoadMoreError = null, catalog = Load(), query = HistoryQuery(), retryPurchase = savedPurchase(old.user?.id))
            } else old.copy(home = Load(data = value), retryPurchase = savedPurchase(old.user?.id)) },
            { old, error -> old.copy(home = Load(error = error)) })
    }
    override fun showHistory(kind: String) { mutable.update { it.copy(tab = 1, query = HistoryQuery(kind = kind)) };refreshHistory() }
    override fun historyFilter(kind: String, from: String, to: String) {
        mutable.update { it.copy(query = HistoryQuery(kind, from, to)) };refreshHistory()
    }
    override fun moveHistory(delta: Int) {
        if (delta > 0) loadMoreHistory()
    }
    override fun loadMoreHistory() {
        val old = mutable.value
        val history = old.history.data ?: return
        if (old.user == null || old.history.loading || old.historyLoadingMore || !history.cardLinked || !history.hasNext) return
        val previousQuery = old.query
        val nextQuery = previousQuery.copy(page = history.page + 1)
        historyJob = load({ it.copy(historyLoadingMore = true, historyLoadMoreError = null) }, { history.append(it.history(nextQuery)) },
            { current, value -> if (current.query == previousQuery) current.copy(query = nextQuery, history = Load(data = value), historyLoadingMore = false, historyLoadMoreError = null) else current },
            { current, error -> if (current.query == previousQuery) current.copy(historyLoadingMore = false, historyLoadMoreError = error) else current },
            minimumLoadingMillis = 1000)
    }
    override fun refreshHistory() {
        if (mutable.value.user == null) return
        val query = mutable.value.query.copy(page = 0)
        historyJob?.cancel();historyJob = load({ it.copy(query = query, history = Load(loading = true), historyLoadingMore = false, historyLoadMoreError = null) }, { it.history(query) },
            { old, value -> old.copy(history = Load(data = value)) }, { old, error -> old.copy(history = Load(error = error)) })
    }
    override fun refreshCatalog() {
        if (mutable.value.user == null) return
        catalogJob?.cancel();catalogJob = load({ it.copy(catalog = Load(loading = true)) }, TransitApi::catalog,
            { old, value -> old.copy(catalog = Load(data = value)) }, { old, error -> old.copy(catalog = Load(error = error)) })
    }
    override fun showTransaction(transaction: Transaction) {
        detailJob?.cancel();detailJob = load({ it.copy(detailOpen = true, detail = Load(loading = true)) }, { it.transaction(transaction) },
            { old, value -> old.copy(detail = Load(data = value)) }, { old, error -> old.copy(detail = Load(error = error)) })
    }
    override fun closeTransaction() { detailJob?.cancel();mutable.update { it.copy(detailOpen = false, detail = Load()) } }
    override fun clearPasswordError() { mutable.update { it.copy(passwordError = null) } }
    override fun changePassword(current: String, replacement: String) {
        if (mutable.value.passwordBusy) return
        val version = generation; val service = api
        mutable.update { it.copy(passwordBusy = true, passwordError = null) }
        passwordJob = viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { service.changePassword(current, replacement) }
                if (version == generation) {
                    CardNotificationMonitor.stop(getApplication())
                    generation++;stopRequests()
                    mutable.value = TransitState(initializing = false, server = server, notice = "Đổi mật khẩu thành công. Vui lòng đăng nhập bằng mật khẩu mới.")
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                if (version == generation) {
                    if (error is ApiException && error.status == 401) expired()
                    else mutable.update { it.copy(passwordBusy = false, passwordError = message(error)) }
                }
            }
        }
    }
    override fun logout() {
        CardNotificationMonitor.stop(getApplication())
        val service = api;generation++;loginJob?.cancel();stopRequests()
        mutable.value = TransitState(initializing = true, server = server)
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { service.logout() } }
            mutable.value = TransitState(initializing = false, server = server)
        }
    }
    private fun purchaseKey(userId: Long) = "customer-request:$server:$userId"
    private fun savedPurchase(userId: Long?): CustomerCommand? = if (userId == null) null else runCatching { settings.getString(purchaseKey(userId), null)?.let { JsonModels.command(org.json.JSONObject(it)) } }.getOrNull()
    override fun openShop(kind: String) {
        if (mutable.value.purchaseBusy || kind !in listOf("TOP_UP", "PASS")) return
        mutable.update { it.copy(purchaseScreen = kind, purchaseError = null, purchaseNotice = null) };refreshShop()
    }
    override fun closeShop() { if (!mutable.value.purchaseBusy) mutable.update { it.copy(purchaseScreen = null) } }
    override fun refreshShop() {
        if (mutable.value.user == null || mutable.value.purchaseBusy || mutable.value.shop.loading) return
        shopJob = load({ it.copy(shop = Load(loading = true)) }, { it.shop() },
            { old, value -> old.copy(shop = Load(data = value)) }, { old, error -> old.copy(shop = Load(error = error)) })
    }
    override fun topUp(amount: Long) {
        val card = mutable.value.home.data?.card ?: return
        if (amount !in 1L..5_000_000L || mutable.value.shop.data?.cardCode != card.code || mutable.value.retryPurchase != null) return
        executePurchase(CustomerCommand(java.util.UUID.randomUUID().toString(), "TOP_UP", card.id, amount = amount))
    }
    override fun buyPass(product: PurchaseProduct) {
        val card = mutable.value.home.data?.card ?: return;val shop = mutable.value.shop.data ?: return
        if (shop.cardCode != card.code || product !in shop.products || shop.balance < product.fee || mutable.value.retryPurchase != null) return
        executePurchase(CustomerCommand(java.util.UUID.randomUUID().toString(), "PASS", card.id, previewId = shop.previewId, scope = product.scope, start = product.start.toString(), expectedFee = product.fee))
    }
    override fun retryPurchase() { mutable.value.retryPurchase?.let(::executePurchase) }
    private fun executePurchase(command: CustomerCommand) {
        val state = mutable.value;val user = state.user ?: return
        if (state.purchaseBusy) return
        if (state.home.data?.card?.id != command.cardId) { mutable.update { it.copy(purchaseError = "Thẻ liên kết đã thay đổi. Giao dịch cũ không được gửi cho thẻ mới.") };return }
        val stored = JsonModels.commandBody(command).put("kind", command.kind).put("cardId", command.cardId)
        if (!settings.edit().putString(purchaseKey(user.id), stored.toString()).commit()) { mutable.update { it.copy(purchaseError = "Không lưu được mã giao dịch. Vui lòng thử lại.") };return }
        val version = generation;val service = api
        mutable.update { it.copy(purchaseBusy = true, purchaseError = null, purchaseNotice = null, retryPurchase = command) }
        purchaseJob = viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { service.purchase(command) }
                if (version == generation) {
                    settings.edit().remove(purchaseKey(user.id)).commit()
                    mutable.update { it.copy(purchaseBusy = false, retryPurchase = null, shop = Load(), purchaseNotice = if (result.status == "SUCCESS") result.message else null, purchaseError = if (result.status == "SUCCESS") null else result.message) }
                    refreshHome()
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                if (version == generation) {
                    if (error is ApiException && error.status == 401) expired()
                    else mutable.update { it.copy(purchaseBusy = false, purchaseError = message(error)) }
                }
            }
        }
    }
    override fun onCleared() { api.cancelRequests();super.onCleared() }
}
