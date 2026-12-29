package vn.transport.mobile

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import vn.transport.mobile.data.Transaction
import vn.transport.mobile.ui.TransitContent
import vn.transport.mobile.ui.TransitTheme

class AccountCodeUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private class Actions : TransitActions {
        var redemption: List<String>? = null
        override fun redeemAccount(phone: String, code: String, password: String, confirmation: String, purpose: String) { redemption = listOf(phone, code, password, confirmation, purpose) }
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
    @Test fun activationRequiresMatchingPasswordsAndReturnsToLoginAfterSuccess() {
        val state = mutableStateOf(TransitState(initializing = false))
        val actions = Actions()
        compose.setContent { TransitTheme { TransitContent(state.value, actions) } }
        compose.onNodeWithText("Kích hoạt tài khoản").performScrollTo().performClick()
        compose.onNodeWithTag("redeem-account-code").assertIsNotEnabled()
        compose.onNodeWithTag("code-phone").performScrollTo().performTextInput("0912345678")
        compose.onNodeWithTag("account-code").performScrollTo().performTextInput("a".repeat(24))
        compose.onNodeWithTag("code-password").performScrollTo().performTextInput("Passenger-password-2026")
        compose.onNodeWithTag("redeem-account-code").assertIsNotEnabled()
        compose.onNodeWithTag("code-confirmation").performScrollTo().performTextInput("Passenger-password-2026")
        compose.onNodeWithTag("redeem-account-code").performClick()
        assertEquals("ACTIVATE", actions.redemption?.last())
        assertEquals(actions.redemption?.get(2), actions.redemption?.get(3))
        compose.runOnIdle { state.value = state.value.copy(accountCodeSuccess = true) }
        compose.onNodeWithText("Về đăng nhập").performClick()
        compose.onNodeWithTag("login").assertExists()
    }
    @Test fun recoveryUsesASeparatePurposeAndClearsPasswordsOnError() {
        val state = mutableStateOf(TransitState(initializing = false))
        val actions = Actions()
        compose.setContent { TransitTheme { TransitContent(state.value, actions) } }
        compose.onNodeWithText("Có mã khôi phục").performScrollTo().performClick()
        compose.onNodeWithTag("code-phone").performScrollTo().performTextInput("0912345678")
        compose.onNodeWithText("Mã khôi phục 6 chữ số").assertExists()
        compose.onNodeWithTag("account-code").performScrollTo().performTextInput("01234")
        compose.onNodeWithTag("code-password").performScrollTo().performTextInput("Passenger-password-2026")
        compose.onNodeWithTag("code-confirmation").performScrollTo().performTextInput("Passenger-password-2026")
        compose.onNodeWithTag("redeem-account-code").assertIsNotEnabled()
        compose.onNodeWithTag("account-code").performScrollTo().performTextInput("5")
        compose.onNodeWithTag("redeem-account-code").performClick()
        assertEquals("RESET", actions.redemption?.last())
        assertEquals("012345", actions.redemption?.get(1))
        compose.runOnIdle { state.value = state.value.copy(accountCodeError = "Mã đã hết hạn") }
        compose.onNodeWithTag("redeem-account-code").assertIsNotEnabled()
        compose.onNodeWithText("Mã đã hết hạn").performScrollTo().assertIsDisplayed()
    }
}
