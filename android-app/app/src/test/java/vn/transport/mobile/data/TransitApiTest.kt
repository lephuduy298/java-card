package vn.transport.mobile.data

import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class TransitApiTest {
    private lateinit var server: MockWebServer
    private lateinit var store: MemoryStore
    private lateinit var api: TransitApi
    private val identity = """{"id":2,"username":"alice","displayName":"Hành khách","roles":["USER"]}"""
    @Before fun setup() { server = MockWebServer().apply { start() };store = MemoryStore();api = TransitApi(server.url("/").toString(), store, true) }
    @After fun shutdown() { server.shutdown() }
    private fun response(body: String, code: Int = 200) = MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)
    private fun login() {
        server.enqueue(response("""{"token":"before","headerName":"X-CSRF-TOKEN"}""").setHeader("Set-Cookie", "TRANSPORT_SESSION=anonymous; Path=/; HttpOnly"))
        server.enqueue(response(identity).setHeader("Set-Cookie", "TRANSPORT_SESSION=authenticated; Path=/; HttpOnly"))
        server.enqueue(response("""{"token":"after","headerName":"X-CSRF-TOKEN"}"""))
        assertEquals("alice", api.login("alice", "not-persisted" ).username)
    }
    @Test fun notificationFeedUsesReadOnlyOwnedCardCursorAndAnEmptyInitialQuery() {
        val card="10000000-0000-4000-8000-000000000001"
        server.enqueue(response("""{"accountId":42,"cardId":"$card","cardCode":"TC1","cursor":10,"latestCounter":10,"reset":true,"hasMore":false,"items":[]}"""))
        val first=api.cardEvents();assertEquals(10,first.cursor);assertEquals("/api/v1/customer/card-events",server.takeRequest().path)
        server.enqueue(response("""{"accountId":42,"cardId":"$card","cardCode":"TC1","cursor":10,"latestCounter":10,"reset":false,"hasMore":false,"items":[]}"""))
        api.cardEvents(CardEventCursor(card,10));val sent=server.takeRequest();assertEquals("GET",sent.method);assertEquals(card,sent.requestUrl!!.queryParameter("cardId"));assertEquals("10",sent.requestUrl!!.queryParameter("after"));assertNull(sent.getHeader("X-Terminal-Key"));assertNull(sent.getHeader("X-Bridge-Grant"))
    }
    @Test fun immediateUserPurchasesUseCustomerEndpointsFreshCsrfAndNoCashOrCardAuthority() {
        val id = java.util.UUID.randomUUID().toString()
        for (command in listOf(CustomerCommand(id, "TOP_UP", "own-card", amount = 100000), CustomerCommand(id, "PASS", "own-card", previewId = "preview", scope = 1, start = "2026-12-24", expectedFee = 200000))) {
            server.enqueue(response("""{"token":"purchase-csrf","headerName":"X-CSRF-TOKEN"}"""))
            server.enqueue(response("""{"id":"$id","status":"SUCCESS","message":"Đã ghi thẻ"}"""))
            assertEquals("SUCCESS", api.purchase(command).status)
            server.takeRequest();val sent = server.takeRequest();assertEquals("purchase-csrf", sent.getHeader("X-CSRF-TOKEN"))
            assertEquals(if (command.kind == "TOP_UP") "/api/v1/customer/top-ups" else "/api/v1/customer/pass-purchases", sent.path)
            val body = JSONObject(sent.body.readUtf8());assertEquals(id, body.getString("id"))
            for (field in listOf("cardId", "cardHandle", "terminalId", "grant", "pin", "feeConfirmed", "allowWallet")) assertFalse(body.has(field))
        }
    }
    @Test fun retryAfterLostPurchaseResponsePreservesExactlyTheSamePayload() {
        val command = CustomerCommand(java.util.UUID.randomUUID().toString(), "TOP_UP", "own-card", amount = 100000)
        server.enqueue(response("""{"token":"first","headerName":"X-CSRF-TOKEN"}"""));server.enqueue(response("""{"message":"Lost reply"}""", 503))
        assertThrows(ApiException::class.java) { api.purchase(command) };server.takeRequest();val first = server.takeRequest().body.readUtf8()
        server.enqueue(response("""{"token":"second","headerName":"X-CSRF-TOKEN"}"""));server.enqueue(response("""{"id":"${command.id}","status":"SUCCESS","message":"Đã ghi thẻ"}"""))
        api.purchase(command);server.takeRequest();assertEquals(first, server.takeRequest().body.readUtf8())
    }
    @Test fun aResponseWithoutTheExactTransactionIdIsNeverAcceptedAsSuccess() {
        server.enqueue(response("""{"token":"csrf","headerName":"X-CSRF-TOKEN"}"""));server.enqueue(response("""{"id":"wrong","status":"SUCCESS","message":"Wrong transaction"}"""))
        assertEquals(409, assertThrows(ApiException::class.java) { api.purchase(CustomerCommand("expected", "TOP_UP", "card", amount = 100000)) }.status)
    }
    @Test fun loginPreservesRotatedCookiesAndUsesFreshCsrfWithoutPersistingPassword() {
        login()
        val anonymous = server.takeRequest();val login = server.takeRequest();val fresh = server.takeRequest()
        assertEquals("/api/v1/auth/csrf", anonymous.path)
        assertEquals("TRANSPORT_SESSION=anonymous", login.getHeader("Cookie"));assertEquals("before", login.getHeader("X-CSRF-TOKEN"))
        assertEquals("TRANSPORT_SESSION=authenticated", fresh.getHeader("Cookie"))
        assertFalse(store.read().joinToString().contains("not-persisted"));assertEquals(1, store.read().size)
    }
    @Test fun restoredProcessReusesSessionAndLogoutClearsIt() {
        login();repeat(3) { server.takeRequest() }
        val restored = TransitApi(server.url("/").toString(), store, true)
        server.enqueue(response(identity));server.enqueue(response("""{"token":"restored","headerName":"X-CSRF-TOKEN"}"""));restored.restore()
        assertEquals("TRANSPORT_SESSION=authenticated", server.takeRequest().getHeader("Cookie"));server.takeRequest()
        server.enqueue(response("""{"token":"logout","headerName":"X-CSRF-TOKEN"}"""));server.enqueue(MockResponse().setResponseCode(204));restored.logout()
        server.takeRequest();assertEquals("logout", server.takeRequest().getHeader("X-CSRF-TOKEN"));assertTrue(store.read().isEmpty());assertFalse(restored.hasSession())
    }
    @Test fun sessionCookieNeverLeavesItsServerOrigin() {
        val origin = "https://transit.example.com/".toHttpUrl();val jar = SessionCookies(origin, store)
        jar.saveFromResponse(origin, listOf(Cookie.parse(origin, "TRANSPORT_SESSION=secret; Path=/; Secure; HttpOnly")!!))
        assertEquals(1, jar.loadForRequest(origin).size)
        assertTrue(jar.loadForRequest("https://other.example.com/".toHttpUrl()).isEmpty())
        assertTrue(jar.loadForRequest("http://transit.example.com/".toHttpUrl()).isEmpty())
        assertTrue(jar.loadForRequest("https://transit.example.com:8443/".toHttpUrl()).isEmpty())
    }
    @Test fun expiredSessionClearsSavedCookiesAndDoesNotSilentlyRetryPasswordRequests() {
        login();repeat(3) { server.takeRequest() }
        server.enqueue(response("""{"message":"Phiên đã hết hạn."}""", 401))
        val error = assertThrows(ApiException::class.java) { api.restore() }
        assertEquals(401, error.status);assertTrue(store.read().isEmpty());assertEquals(4, server.requestCount)
    }
    @Test fun historySendsOnlyFiltersAndUsesServerPagination() {
        server.enqueue(response("""{"items":[],"total":42,"page":1,"size":10,"cardLinked":true}"""))
        val result = api.history(HistoryQuery("TOP_UP", "2026-12-01", "2026-12-23", 1))
        assertTrue(result.hasNext);assertEquals(42L, result.total)
        val request = server.takeRequest().requestUrl!!
        assertEquals("TOP_UP", request.queryParameter("kind"));assertEquals("1", request.queryParameter("page"));assertEquals("10", request.queryParameter("size"));assertNull(request.queryParameter("cardHandle"))
    }
    @Test fun homeRejectsResponsesFromDifferentCardLinks() {
        server.enqueue(response("""{"card":{"id":"one","cardCode":"TC1","managementStatus":"ACTIVE"},"wallet":null}"""))
        server.enqueue(response("""{"cardCode":"TC2","today":"2026-12-23","items":[]}"""))
        assertEquals(409, assertThrows(ApiException::class.java) { api.home() }.status)
    }
    @Test fun nullSnapshotIsNotConvertedToZeroAndUnlinkedCatalogDoesNotInventDiscount() {
        val (card, wallet) = JsonModels.card(JSONObject("""{"card":{"id":"one","cardCode":"TC1","managementStatus":"ACTIVE"},"wallet":null}"""))
        assertNotNull(card);assertNull(wallet)
        val catalog = JsonModels.catalog(JSONObject("""{"version":1,"category":null,"passProducts":[{"code":"BUS30","name":"Xe buýt","days":30,"basePrice":200000,"discountPercent":null,"personalFare":null}],"routes":[]}"""))
        assertNull(catalog.products[0].personalFare);assertNull(catalog.products[0].discount)
    }
    @Test fun passwordChangeUsesCsrfThenClearsCookieOnlyAfterSuccess() {
        login();repeat(3) { server.takeRequest() }
        server.enqueue(response("""{"token":"password-token","headerName":"X-CSRF-TOKEN"}"""));server.enqueue(MockResponse().setResponseCode(204))
        api.changePassword("old-password", "new-password-2026");server.takeRequest();val request = server.takeRequest()
        assertEquals("password-token", request.getHeader("X-CSRF-TOKEN"));assertEquals("/api/v1/customer/password", request.path)
        assertTrue(store.read().isEmpty());assertNull(server.takeRequest(100, TimeUnit.MILLISECONDS))
    }
    @Test fun badPasswordAndMalformedResponseAreReportedWithoutFakeData() {
        server.enqueue(response("""{"message":"Mật khẩu không đúng."}""", 400))
        assertEquals("Mật khẩu không đúng.", assertThrows(ApiException::class.java) { api.catalog() }.message)
        server.enqueue(response("<html>Error</html>"))
        assertEquals(502, assertThrows(ApiException::class.java) { api.catalog() }.status)
    }
    @Test fun releaseRequiresHttpsAndAddressesCannotContainCredentialsOrPaths() {
        assertThrows(IllegalArgumentException::class.java) { ServerAddress.normalized("http://example.com/", false) }
        assertThrows(IllegalArgumentException::class.java) { ServerAddress.normalized("https://user:secret@example.com/", false) }
        assertThrows(IllegalArgumentException::class.java) { ServerAddress.normalized("https://example.com/api", false) }
        assertEquals("https://example.com/", ServerAddress.normalized("https://example.com", false).toString())
    }
    @Test fun localNetworkPermissionIsNeededOnlyForPrivateServerAddresses() {
        for (server in listOf("http://10.0.2.2:8080/", "http://192.168.1.10/", "http://172.16.0.1/", "http://127.0.0.1/", "http://localhost/", "http://transit.local/")) assertTrue(ServerAddress.isLocal(server))
        assertFalse(ServerAddress.isLocal("https://transit.example.com/"));assertFalse(ServerAddress.isLocal("https://172.32.0.1/"))
    }
    @Test fun activationUsesCsrfAndClearsSessionOnlyAfterSuccess() {
        server.enqueue(response("""{"token":"activation","headerName":"X-CSRF-TOKEN"}""").setHeader("Set-Cookie", "TRANSPORT_SESSION=activation-session; Path=/; HttpOnly"))
        server.enqueue(response("", 204))
        api.redeemAccount("0912345678", "a".repeat(24), "New-password-2026", "New-password-2026", "ACTIVATE")
        server.takeRequest();val request = server.takeRequest()
        assertEquals("/api/v1/auth/account-code", request.path);assertEquals("activation", request.getHeader("X-CSRF-TOKEN"))
        val payload = JSONObject(request.body.readUtf8());assertEquals("0912345678", payload.getString("phoneNumber"));assertEquals("ACTIVATE", payload.getString("purpose"));assertEquals(payload.getString("password"), payload.getString("confirmation"))
        assertTrue(store.read().isEmpty());assertFalse(api.hasSession())
    }
    @Test fun recoveryReportsInvalidCodeWithoutLoggingIn() {
        server.enqueue(response("""{"token":"recovery","headerName":"X-CSRF-TOKEN"}"""))
        server.enqueue(response("""{"message":"Mã đã hết hạn"}""", 400))
        val failure = assertThrows(ApiException::class.java) { api.redeemAccount("0912345678", "expired", "New-password-2026", "New-password-2026", "RESET") }
        assertEquals(400, failure.status);assertEquals("Mã đã hết hạn", failure.message);assertFalse(api.hasSession())
        server.takeRequest();assertEquals("RESET", JSONObject(server.takeRequest().body.readUtf8()).getString("purpose"))
    }
    private class MemoryStore : SessionStorage {
        private var cookies = emptyList<String>()
        override fun read() = cookies
        override fun write(cookies: List<String>) { this.cookies = cookies }
        override fun clear() { cookies = emptyList() }
    }
}
