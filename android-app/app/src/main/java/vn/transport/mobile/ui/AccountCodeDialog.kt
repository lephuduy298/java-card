package vn.transport.mobile.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import vn.transport.mobile.TransitActions
import vn.transport.mobile.TransitState

@Composable fun AccountCodeDialog(state: TransitState, actions: TransitActions, purpose: String, close: () -> Unit) {
    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    LaunchedEffect(state.accountCodeError, state.accountCodeSuccess) {
        if (state.accountCodeError != null || state.accountCodeSuccess) { password = "";confirmation = "" }
        if (state.accountCodeSuccess) code = ""
    }
    AlertDialog(onDismissRequest = { if (!state.accountCodeBusy) close() },
        title = { Text(if (purpose == "ACTIVATE") "Kích hoạt tài khoản" else "Đặt lại mật khẩu") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.accountCodeSuccess) Information("Đã đặt mật khẩu thành công. Đăng nhập bằng tài khoản của bạn.")
            else {
                Text("Nhập SĐT và mã được cấp, sau đó tự đặt mật khẩu ít nhất 8 ký tự.")
                OutlinedTextField(phone, { phone = it }, label = { Text("Số điện thoại") }, singleLine = true, enabled = !state.accountCodeBusy, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth().testTag("code-phone"))
                OutlinedTextField(code, { if (it.length <= 24) code = it }, label = { Text(if (purpose == "ACTIVATE") "Mã kích hoạt 6 chữ số" else "Mã khôi phục 6 chữ số") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, enabled = !state.accountCodeBusy, modifier = Modifier.fillMaxWidth().testTag("account-code"))
                OutlinedTextField(password, { password = it }, label = { Text("Mật khẩu mới") }, singleLine = true, enabled = !state.accountCodeBusy, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth().testTag("code-password"))
                OutlinedTextField(confirmation, { confirmation = it }, label = { Text("Nhập lại mật khẩu") }, singleLine = true, enabled = !state.accountCodeBusy, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth().testTag("code-confirmation"))
                state.accountCodeError?.let { Information(it, true) }
            }
        } },
        confirmButton = {
            if (state.accountCodeSuccess) TextButton(onClick = close) { Text("Về đăng nhập") }
            else TextButton(onClick = { actions.redeemAccount(phone, code, password, confirmation, purpose) }, enabled = !state.accountCodeBusy && phone.isNotBlank() && code.trim().matches(Regex("(?:[0-9]{6}|[a-fA-F0-9]{24})")) && password.length >= 8 && password == confirmation, modifier = Modifier.testTag("redeem-account-code")) { Text(if (state.accountCodeBusy) "Đang xử lý…" else "Đặt mật khẩu") }
        }, dismissButton = { if (!state.accountCodeSuccess) TextButton(onClick = close, enabled = !state.accountCodeBusy) { Text("Hủy") } })
}
