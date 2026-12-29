package vn.transport.mobile.data

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class ApiException(val status: Int, override val message: String, cause: Throwable? = null) : Exception(message, cause)

object ServerAddress {
    fun isLocal(raw: String): Boolean {
        val host = raw.toHttpUrlOrNull()?.host ?: return false
        return host == "localhost" || host == "::1" || host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.") || host.endsWith(".local") ||
            (host.startsWith("172.") && host.split('.').getOrNull(1)?.toIntOrNull() in 16..31)
    }
    fun normalized(raw: String, allowHttp: Boolean): HttpUrl {
        val url = raw.trim().toHttpUrlOrNull() ?: throw IllegalArgumentException("Địa chỉ máy chủ không hợp lệ.")
        require(url.username.isEmpty() && url.password.isEmpty() && url.query == null && url.fragment == null && url.encodedPath == "/") { "Nhập địa chỉ máy chủ, ví dụ https://transit.example.com/" }
        require(url.isHttps || allowHttp) { "Bản phát hành yêu cầu máy chủ HTTPS." }
        return url
    }
}

class SessionCookies(private val origin: HttpUrl, private val storage: SessionStorage) : CookieJar {
    private var cookies = storage.read().mapNotNull { Cookie.parse(origin, it) }.filter { it.name == "TRANSPORT_SESSION" && it.matches(origin) && it.expiresAt > System.currentTimeMillis() }
    private fun sameOrigin(url: HttpUrl) = url.scheme == origin.scheme && url.host == origin.host && url.port == origin.port
    @Synchronized override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (!sameOrigin(url)) return
        val incoming = cookies.filter { it.name == "TRANSPORT_SESSION" && it.matches(origin) }
        if (incoming.isEmpty()) return
        this.cookies = incoming.filter { it.expiresAt > System.currentTimeMillis() }
        storage.write(this.cookies.map(Cookie::toString))
    }
    @Synchronized override fun loadForRequest(url: HttpUrl): List<Cookie> = if (sameOrigin(url)) cookies.filter { it.matches(url) && it.expiresAt > System.currentTimeMillis() } else emptyList()
    @Synchronized fun clear() { cookies = emptyList(); storage.clear() }
    @Synchronized fun hasSession() = cookies.isNotEmpty()
}

class TransitApi(server: String, storage: SessionStorage, allowHttp: Boolean) {
    val origin = ServerAddress.normalized(server, allowHttp)
    private val cookies = SessionCookies(origin, storage)
    private val client = OkHttpClient.Builder().cookieJar(cookies).followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).connectTimeout(10, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).callTimeout(65, TimeUnit.SECONDS).build()
    private var csrf = ""
    private var csrfHeader = "X-CSRF-TOKEN"
    fun hasSession() = cookies.hasSession()
    fun clear() { csrf = ""; cookies.clear() }
    fun cancelRequests() { client.dispatcher.cancelAll() }
    private fun request(method: String, path: String, body: JSONObject? = null, query: Map<String, String> = emptyMap()): JSONObject {
        val url = origin.newBuilder().addPathSegments(path.removePrefix("/"))
        query.filterValues(String::isNotEmpty).forEach { (key, value) -> url.addQueryParameter(key, value) }
        val builder = Request.Builder().url(url.build()).header("Accept", "application/json")
        if (method !in listOf("GET", "HEAD") && csrf.isNotEmpty()) builder.header(csrfHeader, csrf)
        builder.method(method, if (method == "GET") null else (body ?: JSONObject()).toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        try {
            client.newCall(builder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    if (response.code == 401) clear()
                    val message = try { JSONObject(raw).optString("message").takeIf(String::isNotBlank) } catch (_: JSONException) { null }
                    throw ApiException(response.code, message ?: when (response.code) {
                        401 -> "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
                        403 -> "Tài khoản không được cấp quyền thực hiện yêu cầu."
                        429 -> "Bạn thao tác quá nhanh. Vui lòng thử lại sau."
                        else -> "Không tải được dữ liệu. Vui lòng thử lại."
                    })
                }
                return if (response.code == 204) JSONObject() else JSONObject(raw)
            }
        } catch (e: IOException) { throw ApiException(0, "Không kết nối được máy chủ. Kiểm tra kết nối mạng và thử lại.", e) }
        catch (e: JSONException) { throw ApiException(502, "Máy chủ trả về dữ liệu không hợp lệ. Vui lòng thử lại.") }
    }
    private fun freshCsrf() { val data = request("GET", "/api/v1/auth/csrf"); csrf = data.getString("token"); csrfHeader = data.getString("headerName") }
    private fun passenger(json: JSONObject): Passenger {
        val user = JsonModels.passenger(json)
        if (user.roles != listOf("USER")) {
            try { logout() } finally { clear() }
            throw ApiException(403, "Ứng dụng dành cho tài khoản USER. Vui lòng dùng tài khoản hành khách.")
        }
        return user
    }
    fun login(username: String, password: String): Passenger {
        freshCsrf()
        val user = passenger(request("POST", "/api/v1/auth/login", JSONObject().put("username", username).put("password", password)))
        freshCsrf(); return user
    }
    fun redeemAccount(phone: String, code: String, password: String, confirmation: String, purpose: String) {
        freshCsrf()
        request("POST", "/api/v1/auth/account-code", JSONObject().put("phoneNumber", phone).put("code", code).put("password", password).put("confirmation", confirmation).put("purpose", purpose))
        clear()
    }
    fun restore(): Passenger { val user = passenger(request("GET", "/api/v1/me")); freshCsrf(); return user }
    fun logout() { try { if (hasSession()) { freshCsrf(); request("POST", "/api/v1/auth/logout") } } finally { clear() } }
    fun home(): HomeData {
        val (card, wallet) = JsonModels.card(request("GET", "/api/v1/customer/card"))
        val passes = JsonModels.passes(request("GET", "/api/v1/customer/passes"))
        if (card?.code != passes.cardCode) throw ApiException(409, "Thẻ liên kết vừa thay đổi. Vui lòng làm mới để tải lại.")
        return HomeData(card, wallet, passes)
    }
    fun history(query: HistoryQuery) = JsonModels.history(request("GET", "/api/v1/customer/transactions", query = mapOf("kind" to query.kind, "from" to query.from, "to" to query.to, "page" to query.page.toString(), "size" to "10")))
    fun transaction(item: Transaction) = JsonModels.transaction(request("GET", "/api/v1/customer/transactions/${item.kind}/${item.id}"))
    fun catalog() = JsonModels.catalog(request("GET", "/api/v1/customer/catalog"))
    fun cardEvents(cursor: CardEventCursor? = null): CardEventPage {
        val query = if (cursor?.cardId == null) emptyMap() else mapOf("cardId" to cursor.cardId, "after" to cursor.counter.toString())
        return try { CardEventJson.parse(request("GET", "/api/v1/customer/card-events", query = query)) }
        catch (e: IllegalArgumentException) { throw ApiException(502, "Dữ liệu thông báo không hợp lệ.", e) }
        catch (e: org.json.JSONException) { throw ApiException(502, "Dữ liệu thông báo không hợp lệ.", e) }
    }
    fun shop() = JsonModels.shop(request("GET", "/api/v1/customer/shop"))
    fun purchase(command: CustomerCommand): PurchaseResult {
        require(command.kind in listOf("TOP_UP", "PASS"))
        freshCsrf()
        val path = "/api/v1/customer/" + if (command.kind == "TOP_UP") "top-ups" else "pass-purchases"
        val result = request("POST", path, JsonModels.commandBody(command))
        if (result.getString("id") != command.id || result.getString("status") !in listOf("SUCCESS", "REJECTED", "FAILED")) throw ApiException(409, "Chưa nhận được kết quả xác nhận. Thử lại cùng giao dịch.")
        return PurchaseResult(result.getString("id"), result.getString("status"), result.getString("message"))
    }
    fun changePassword(current: String, replacement: String) {
        freshCsrf(); request("POST", "/api/v1/customer/password", JSONObject().put("currentPassword", current).put("newPassword", replacement)); clear()
    }
}
