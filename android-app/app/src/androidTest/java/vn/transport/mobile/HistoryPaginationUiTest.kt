package vn.transport.mobile

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import vn.transport.mobile.data.HistoryPage
import vn.transport.mobile.data.Transaction
import vn.transport.mobile.ui.HistoryScreen
import vn.transport.mobile.ui.TransitTheme
import vn.transport.mobile.ui.money

class HistoryPaginationUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private fun page(number: Int) = HistoryPage((1..10).map { offset ->
        val id = number * 10 + offset
        Transaction("trip-$id", "TRIP", "SUCCESS", id * 1000L, 100000, 92000, "2026-12-29T08:00:00Z", null, "WALLET", 1, 2)
    }, 30, number, 10, true)

    @Test fun scrollingLoadsMoreOnceShowsAFooterAndPreservesTheEarlierRows() {
        val state = mutableStateOf(TransitState(initializing = false, history = Load(data = page(0))))
        val actions = Actions { state.value = state.value.copy(historyLoadingMore = true, historyLoadMoreError = null) }
        compose.setContent { TransitTheme { Box(Modifier.height(420.dp)) { HistoryScreen(state.value, actions) } } }
        compose.onNodeWithText("Trang sau").assertDoesNotExist();assertEquals(0, actions.requests)
        compose.onNodeWithTag("history-list").performScrollToIndex(11)
        compose.onNodeWithText(money(8000)).assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, actions.requests) }
        compose.onNodeWithTag("history-list").performScrollToIndex(14)
        compose.onNodeWithTag("history-loading-more").assertIsDisplayed()
        compose.onNodeWithText(money(10000)).assertIsDisplayed();assertEquals(1, actions.requests)
        compose.runOnIdle { state.value = state.value.copy(historyLoadingMore = false, query = state.value.query.copy(page = 1), history = Load(data = state.value.history.data!!.append(page(1)))) }
        compose.onNodeWithText(money(10000)).assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, actions.requests) }
        compose.onNodeWithTag("history-list").performScrollToIndex(24)
        compose.onNodeWithTag("history-loading-more").assertIsDisplayed();assertEquals(2, actions.requests)
        compose.runOnIdle { state.value = state.value.copy(historyLoadingMore = false, query = state.value.query.copy(page = 2), history = Load(data = state.value.history.data!!.append(page(2)))) }
        compose.onNodeWithTag("history-list").performScrollToIndex(34)
        compose.onNodeWithText("Đã hiển thị tất cả giao dịch").assertIsDisplayed();assertEquals(2, actions.requests)
        compose.runOnIdle { assertEquals(30, state.value.history.data!!.items.size) }
    }

    @Test fun failedAppendKeepsTheListAndWaitsForAnExplicitRetry() {
        val state = mutableStateOf(TransitState(initializing = false, history = Load(data = page(0))))
        val actions = Actions { state.value = state.value.copy(historyLoadingMore = true, historyLoadMoreError = null) }
        compose.setContent { TransitTheme { HistoryScreen(state.value, actions) } }
        compose.onNodeWithTag("history-list").performScrollToIndex(14)
        compose.onNodeWithTag("history-loading-more").assertIsDisplayed()
        compose.runOnIdle { state.value = state.value.copy(historyLoadingMore = false, historyLoadMoreError = "Không kết nối được máy chủ.") }
        compose.onNodeWithText("Thử tải lại").assertIsDisplayed();compose.waitForIdle();assertEquals(1, actions.requests)
        compose.onNodeWithText(money(10000)).assertIsDisplayed()
        compose.onNodeWithText("Thử tải lại").performClick()
        compose.onNodeWithTag("history-loading-more").assertIsDisplayed();assertEquals(2, actions.requests)
        compose.runOnIdle { assertEquals(10, state.value.history.data!!.items.size);assertEquals(0, state.value.history.data!!.page) }
    }

    private class Actions(val append: () -> Unit) : TransitActions {
        var requests = 0
        override fun loadMoreHistory() { requests++;append() }
        override fun signIn(username: String, password: String) {}
        override fun retrySession() {}
        override fun changeServer(server: String) {}
        override fun selectTab(tab: Int) {}
        override fun refreshHome() {}
        override fun showHistory(kind: String) {}
        override fun historyFilter(kind: String, from: String, to: String) {}
        override fun moveHistory(delta: Int) {}
        override fun refreshHistory() {}
        override fun refreshCatalog() {}
        override fun showTransaction(transaction: Transaction) {}
        override fun closeTransaction() {}
        override fun changePassword(current: String, replacement: String) {}
        override fun clearPasswordError() {}
        override fun logout() {}
    }
}
