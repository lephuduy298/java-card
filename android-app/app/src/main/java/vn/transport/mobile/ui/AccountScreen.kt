package vn.transport.mobile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import vn.transport.mobile.TransitActions
import vn.transport.mobile.TransitState

@Composable fun AccountScreen(state: TransitState, actions: TransitActions) {
    var passwordOpen by rememberSaveable { mutableStateOf(false) }
    var logoutOpen by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        SectionTitle("Tài khoản", "Thông tin đăng nhập và bảo mật")
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) { IconBadge(TransitIcons.Person);Column { Text(state.user!!.displayName, style = MaterialTheme.typography.titleLarge);Text("Hành khách Transit", style = MaterialTheme.typography.bodySmall, color = Muted) } }
            HorizontalDivider(color = Line);DetailRow("Tên đăng nhập", state.user!!.username)
            state.home.data?.card?.let { DetailRow("Thẻ liên kết", it.code);DetailRow("Số điện thoại", it.phoneNumber ?: "Chưa có") }
        }
        Panel {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(TransitIcons.Bell, null, tint = Teal)
                Text("Thông báo sử dụng thẻ", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Switch(checked = state.cardNotificationsEnabled, onCheckedChange = { actions.toggleCardNotifications() }, modifier = Modifier.semantics { contentDescription = "Theo dõi thông báo sử dụng thẻ" })
            }
            Text(state.cardNotificationStatus, color = Muted, style = MaterialTheme.typography.bodyMedium)
            Text("Nạp tiền, mua vé và quẹt tại trạm sẽ có thông báo. Bấm thông báo để mở lịch sử giao dịch.", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        Panel {
            Row(Modifier.fillMaxWidth().clickable { actions.clearPasswordError();passwordOpen = true }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Icon(TransitIcons.Lock, null, tint = Teal);Column(Modifier.weight(1f)) { Text("Đổi mật khẩu", style = MaterialTheme.typography.titleMedium);Text("Mật khẩu tài khoản đăng nhập", style = MaterialTheme.typography.bodySmall, color = Muted) };Icon(TransitIcons.Next, null, Modifier.size(18.dp), tint = Muted)
            }
            HorizontalDivider(color = Line)
            Row(Modifier.fillMaxWidth().clickable { logoutOpen = true }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) { Icon(TransitIcons.Logout, null, tint = Muted);Text("Đăng xuất", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium);Icon(TransitIcons.Next, null, Modifier.size(18.dp), tint = Muted) }
        }
        Information("Mật khẩu tài khoản khác với PIN trên thẻ. Việc đổi mật khẩu tại đây không thay đổi PIN thẻ.")
        Panel { Text("Cần hỗ trợ?", style = MaterialTheme.typography.titleMedium);Text("Mang thẻ đến quầy dịch vụ để được hỗ trợ liên kết tài khoản, cập nhật hồ sơ hoặc cấp lại thẻ.", color = Muted, style = MaterialTheme.typography.bodyMedium) }
        Text("Transit · Phiên bản 1.0.0", color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
    if (logoutOpen) AlertDialog(onDismissRequest = { logoutOpen = false }, title = { Text("Đăng xuất?") }, text = { Text("Bạn có thể đăng nhập lại bằng tài khoản của mình bất cứ lúc nào.") }, confirmButton = { TextButton(onClick = { logoutOpen = false;actions.logout() }) { Text("Đăng xuất") } }, dismissButton = { TextButton(onClick = { logoutOpen = false }) { Text("Ở lại") } })
    if (passwordOpen) PasswordDialog(state, actions) { passwordOpen = false }
}

@Composable private fun PasswordDialog(state: TransitState, actions: TransitActions, dismiss: () -> Unit) {
    var current by remember { mutableStateOf("") };var replacement by remember { mutableStateOf("") };var confirm by remember { mutableStateOf("") }
    val invalid = when {
        replacement.isEmpty() -> null
        replacement.length < 8 -> "Mật khẩu mới cần ít nhất 8 ký tự."
        replacement.toByteArray(Charsets.UTF_8).size > 72 -> "Mật khẩu mới vượt giới hạn 72 byte UTF-8."
        replacement == current -> "Mật khẩu mới phải khác mật khẩu hiện tại."
        confirm.isNotEmpty() && replacement != confirm -> "Mật khẩu xác nhận chưa khớp."
        else -> null
    }
    AlertDialog(onDismissRequest = { if (!state.passwordBusy) dismiss() }, title = { Text("Đổi mật khẩu") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Sau khi đổi thành công, tất cả thiết bị cần đăng nhập lại.", color = Muted, style = MaterialTheme.typography.bodySmall)
            listOf(Triple("Mật khẩu hiện tại", current, { value: String -> current = value }), Triple("Mật khẩu mới", replacement, { value: String -> replacement = value }), Triple("Xác nhận mật khẩu mới", confirm, { value: String -> confirm = value })).forEach { (label, value, change) ->
                OutlinedTextField(value, change, label = { Text(label) }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), enabled = !state.passwordBusy, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
            }
            invalid?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) };state.passwordError?.let { Information(it, true) }
        }
    }, confirmButton = { TextButton(onClick = { actions.changePassword(current, replacement) }, enabled = !state.passwordBusy && current.isNotEmpty() && replacement.isNotEmpty() && confirm == replacement && invalid == null) {
        if (state.passwordBusy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Đổi mật khẩu")
    } }, dismissButton = { TextButton(onClick = dismiss, enabled = !state.passwordBusy) { Text("Hủy") } })
}
