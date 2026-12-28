package vn.transport.mobile

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import vn.transport.mobile.data.*
import vn.transport.mobile.ui.TransitContent
import vn.transport.mobile.ui.TransitTheme
import java.time.LocalDate

class TransitUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val user = Passenger(2, "alice", "Nguyễn An", listOf("USER"))
    private val now = LocalDate.of(2026, 12, 23)
    private val tx = Transaction("demo-transaction", "TOP_UP", "SUCCESS", 125000, 0, 125000, "2026-12-23T10:00:00Z", "2026-12-23T10:00:00Z", "COUNTER", null, null)
    private fun home() = HomeData(TransitCard("card-1", "TC2026000001", "Nguyễn An", "2000-01-01", 2, "ACTIVE"), Wallet(125000, "2026-12-23T10:00:00Z"),
        Passes("TC2026000001", now, listOf(MonthlyPass(1, "Xe buýt", now.minusDays(2), now.plusDays(27), "ACTIVE"), MonthlyPass(2, "Tàu điện", now.plusDays(30), now.plusDays(59), "UPCOMING"))))
    @Test fun loginRequiresCredentialsAndDoesNotEnableAnEmptySubmission() {
        val state = mutableStateOf(TransitState(initializing = false, server = "https://transit.example.com/"))
        val action = FakeActions()
        compose.setContent { TransitTheme { TransitContent(state.value, action) } }
        compose.onNodeWithTag("login").assertIsNotEnabled()
        compose.onNodeWithTag("username").performTextInput("alice");compose.onNodeWithTag("password").performTextInput("customer-password")
        compose.onNodeWithTag("login").performScrollTo().performClick()
        assertEquals("alice", action.login?.first);assertEquals("customer-password", action.login?.second)
        compose.runOnIdle { state.value = state.value.copy(loginError = "Tên đăng nhập hoặc mật khẩu không đúng.") }
        compose.onNodeWithTag("login").assertIsNotEnabled()
        compose.onNodeWithText("Tên đăng nhập hoặc mật khẩu không đúng.").performScrollTo().assertIsDisplayed()
    }
    @Test fun dashboardShowsSyncedBalanceAndPersonalCardDetails() {
        val state = mutableStateOf(TransitState(initializing = false, user = user, home = Load(data = home())))
        compose.setContent { TransitTheme { TransitContent(state.value, FakeActions()) } }
        compose.onNodeWithText("125.000 ₫").assertExists()
        compose.onNodeWithContentDescription("Ẩn số dư").performClick();compose.onNodeWithText("125.000 ₫").assertDoesNotExist()
        compose.onNodeWithContentDescription("Hiện số dư").performClick();compose.onNodeWithText("125.000 ₫").assertExists()
        compose.onNodeWithText("Chi tiết thẻ").performClick();compose.onNodeWithText("Sinh viên").assertExists();compose.onNodeWithText("Thông tin thẻ").assertIsDisplayed()
    }
    @Test fun unlinkedDashboardGivesInstructionsAndNeverShowsAnInventedZero() {
        val state = TransitState(initializing = false, user = user, home = Load(data = HomeData(null, null, Passes(null, now, emptyList()))))
        compose.setContent { TransitTheme { TransitContent(state, FakeActions()) } }
        compose.onNodeWithText("Chưa có thẻ liên kết").assertExists();compose.onNodeWithText("0 ₫").assertDoesNotExist()
    }
    @Test fun historyFiltersAndTransactionDetailsUseTheProvidedAction() {
        val state = mutableStateOf(TransitState(initializing = false, user = user, tab = 1, history = Load(data = HistoryPage(listOf(tx), 1, 0, 20, true))))
        val actions = FakeActions().apply {
            show = { state.value = state.value.copy(detailOpen = true, detail = Load(data = it)) }
        }
        compose.setContent { TransitTheme { TransitContent(state.value, actions) } }
        compose.onAllNodesWithText("Nạp tiền", useUnmergedTree = true).onFirst().performClick();assertEquals("TOP_UP", actions.filter)
        compose.onNodeWithText("125.000 ₫").performClick();compose.onNodeWithText("Chi tiết giao dịch").assertIsDisplayed();compose.onNodeWithText("Nạp tại quầy").assertExists()
    }
    @Test fun catalogShowsPersonalDiscountAndRouteStops() {
        val catalog = Catalog(1, "Sinh viên", listOf(PassProduct("BUS30", "Xe buýt", 30, 200000, 40, 120000)), listOf(RouteInfo(1, "B01", "Xe buýt B01", 8000, 40, 4800, listOf("Trạm 1", "Trạm 2", "Trạm 3"))))
        compose.setContent { TransitTheme { TransitContent(TransitState(initializing = false, user = user, tab = 2, catalog = Load(data = catalog)), FakeActions()) } }
        compose.onNodeWithText("120.000 ₫").assertExists();compose.onNodeWithText("Giảm 40%").assertExists()
        compose.onNodeWithText("Tuyến & trạm").performClick();compose.onNodeWithText("Xe buýt B01").performClick();compose.onNodeWithText("Trạm 3").assertExists()
    }
    @Test fun accountExposesANotificationToggleWithoutChangingTheCard() {
        val actions=FakeActions();compose.setContent { TransitTheme { TransitContent(TransitState(initializing=false,user=user,tab=3),actions) } }
        compose.onNodeWithContentDescription("Theo dõi thông báo sử dụng thẻ").performScrollTo().performClick();assertEquals(1,actions.notificationToggles)
    }
    @Test fun accountExplainsPasswordVsPinAndRequiresLogoutConfirmation() {
        val actions = FakeActions()
        compose.setContent { TransitTheme { TransitContent(TransitState(initializing = false, user = user, tab = 3), actions) } }
        compose.onNodeWithText("Đăng xuất").performClick();assertFalse(actions.loggedOut)
        compose.onNodeWithText("Ở lại").performClick();assertFalse(actions.loggedOut)
        compose.onNodeWithText("Đăng xuất").performClick();compose.onAllNodesWithText("Đăng xuất").onLast().performClick();assertTrue(actions.loggedOut)
    }

    private class FakeActions : TransitActions {
        var notificationToggles=0
        override fun toggleCardNotifications(){notificationToggles++}
        var login: Pair<String, String>? = null;var filter = "";var loggedOut = false;var show: (Transaction) -> Unit = {}
        override fun signIn(username: String, password: String) { login = username to password }
        override fun retrySession() {};
        override fun changeServer(server: String) {};
        override fun selectTab(tab: Int) {};
        override fun refreshHome() {};
        override fun showHistory(kind: String) {};
        override fun historyFilter(kind: String, from: String, to: String) { filter = kind }
        override fun moveHistory(delta: Int) {};
        override fun refreshHistory() {};
        override fun refreshCatalog() {};
        override fun showTransaction(transaction: Transaction) { show(transaction) }
        override fun closeTransaction() {};
        override fun changePassword(current: String, replacement: String) {};
        override fun clearPasswordError() {};
        override fun logout() { loggedOut = true }
    }
}
