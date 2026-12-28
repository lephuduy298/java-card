package vn.transport.mobile

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import android.os.ParcelFileDescriptor

/** Opt-in test against an isolated backend fixture. Never uses production credentials. */
class BackendEndToEndTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private fun screenshot(name: String) {
        compose.mainClock.advanceTimeBy(150);compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        fun shell(command: String) { ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() } }
        shell("mkdir -p /sdcard/Download/transit-acceptance")
        shell("screencap -p /sdcard/Download/transit-acceptance/$name.png")
    }
    private fun waitText(text: String) { try { compose.waitUntil(30000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() } } catch (error: Exception) { screenshot("99-failure");throw error } }
    @Test fun sixFeaturesWorkAgainstRealBackendAndPasswordChangeRequiresNewLogin() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("transitE2e") == "true")
        if (android.os.Build.VERSION.SDK_INT >= 37) InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission("vn.transport.mobile", "android.permission.ACCESS_LOCAL_NETWORK")
        waitText("Kết nối máy chủ")
        compose.onNodeWithText("Kết nối máy chủ").performScrollTo().performClick()
        compose.onNode(hasSetTextAction() and hasText("Địa chỉ máy chủ")).performTextReplacement("http://10.0.2.2:8082/")
        compose.onNodeWithText("Lưu kết nối").performClick()
        compose.onNodeWithTag("username").performTextInput("android_demo")
        compose.onNodeWithTag("password").performTextInput("Android-demo-password-2026")
        screenshot("01-login")
        compose.onNodeWithTag("login").performScrollTo().performClick()
        waitText("125.000 ₫");compose.onNodeWithText("125.000 ₫").assertIsDisplayed();screenshot("02-home")
        compose.onNodeWithText("Chi tiết thẻ").performClick();compose.onNodeWithText("Học sinh").assertExists();compose.onNodeWithText("Đóng").performClick()
        compose.onNodeWithText("Vé tháng của tôi").performScrollTo();compose.onNodeWithText("Hiện tại").performScrollTo().performClick();compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Xe buýt"));screenshot("03-passes")
        compose.onNodeWithTag("tab-1").performClick();waitText("3 giao dịch");screenshot("04-history")
        compose.onNodeWithText("125.000 ₫").performClick();waitText("Chi tiết giao dịch");compose.onNodeWithText("Nạp tại quầy").assertExists();screenshot("05-transaction");compose.onNodeWithText("Đóng").performClick()
        compose.onAllNodesWithText("Nạp tiền", useUnmergedTree = true).onFirst().performClick();waitText("1 giao dịch")
        compose.onNodeWithTag("tab-2").performClick();waitText("BUS30");screenshot("06-products")
        compose.onNodeWithText("Tuyến & trạm").performClick();waitText("Xe buýt B01");compose.onNodeWithText("Xe buýt B01").performClick();compose.onNodeWithText("Trạm 3").assertExists();screenshot("07-route");compose.onNodeWithText("Đóng").performClick()
        compose.onNodeWithTag("tab-3").performClick();screenshot("08-account")
        compose.onNodeWithText("Đổi mật khẩu").performClick()
        compose.onNode(hasSetTextAction() and hasText("Mật khẩu hiện tại")).performTextInput("Android-demo-password-2026")
        compose.onNode(hasSetTextAction() and hasText("Mật khẩu mới")).performTextInput("Android-new-password-2026")
        compose.onNode(hasSetTextAction() and hasText("Xác nhận mật khẩu mới")).performTextInput("Android-new-password-2026")
        compose.onAllNodesWithText("Đổi mật khẩu").onLast().performClick()
        waitText("Đổi mật khẩu thành công")
        compose.onNodeWithTag("username").performTextReplacement("android_demo");compose.onNodeWithTag("password").performTextInput("Android-new-password-2026");compose.onNodeWithTag("login").performScrollTo().performClick()
        waitText("125.000 ₫")
        compose.onNodeWithTag("tab-3").performClick();compose.onNodeWithText("Đăng xuất").performClick();compose.onAllNodesWithText("Đăng xuất").onLast().performClick();waitText("Chào mừng trở lại")
    }
}
