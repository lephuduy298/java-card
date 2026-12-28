package vn.transport.mobile

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import vn.transport.mobile.data.*
import vn.transport.mobile.ui.*
import java.time.LocalDate

class CustomerPurchaseUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val today = LocalDate.of(2026,12,24)
    private val product = PurchaseProduct(1, "Xe buýt", 200000, 200000, today, today.plusDays(29))
    private fun state(kind: String, balance: Long = 500000) = TransitState(initializing = false, user = Passenger(2,"alice","Alice",listOf("USER")), purchaseScreen = kind,
        shop = Load(data = CustomerShop("preview","TC1",balance,listOf(product))))
    @Test fun topUpNeedsExplicitConfirmationAndCancelDoesNotSubmit() {
        var amount: Long? = null
        val actions = object : StubActions() { override fun topUp(value: Long) { amount = value } }
        compose.setContent { TransitTheme { PurchaseScreen(state("TOP_UP"), actions) } }
        compose.onNodeWithText("Nạp tiền", substring = false).performScrollTo().performClick();assertNull(amount)
        compose.onNodeWithText("Hủy").performClick();assertNull(amount)
        compose.onNodeWithText("Nạp tiền", substring = false).performScrollTo().performClick();compose.onNodeWithText("Xác nhận giao dịch").performClick();assertEquals(100000L, amount)
    }
    @Test fun purchaseUsesWalletAndInsufficientFundsCannotSubmit() {
        val state = mutableStateOf(state("PASS", 100000));var purchased = false
        val actions = object : StubActions() { override fun buyPass(product: PurchaseProduct) { purchased = true } }
        compose.setContent { TransitTheme { PurchaseScreen(state.value, actions) } }
        compose.onNodeWithText("Mua vé Xe buýt").performScrollTo().assertIsNotEnabled();compose.onNodeWithText("Số dư không đủ.").assertExists()
        compose.onNodeWithText("Tiền mặt", substring = true).assertDoesNotExist()
        compose.runOnIdle { state.value = state("PASS") }
        compose.onNodeWithText("Mua vé Xe buýt").performScrollTo().performClick();assertFalse(purchased)
        compose.onNodeWithText("Xác nhận mua vé bằng ví").assertExists();compose.onNodeWithText("Xác nhận giao dịch").performClick();assertTrue(purchased)
    }
    @Test fun uncertainResultOffersRetryAndBlocksAnotherTopUp() {
        var retried = false
        val state = state("TOP_UP").copy(retryPurchase = CustomerCommand("same-id", "TOP_UP", "card", amount=100000))
        compose.setContent { TransitTheme { PurchaseScreen(state, object : StubActions() { override fun retryPurchase() { retried = true } }) } }
        compose.onNodeWithText("Nạp tiền", substring=false).performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Thử lại giao dịch").performScrollTo().performClick();assertTrue(retried)
    }
    private open class StubActions : TransitActions {
        override fun signIn(username:String,password:String){};override fun retrySession(){};override fun changeServer(server:String){};override fun selectTab(tab:Int){};override fun refreshHome(){};override fun showHistory(kind:String){};override fun historyFilter(kind:String,from:String,to:String){};override fun moveHistory(delta:Int){};override fun refreshHistory(){};override fun refreshCatalog(){};override fun showTransaction(transaction:Transaction){};override fun closeTransaction(){};override fun changePassword(current:String,replacement:String){};override fun clearPasswordError(){};override fun logout(){}
    }
}
