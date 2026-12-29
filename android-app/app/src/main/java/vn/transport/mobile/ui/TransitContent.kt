package vn.transport.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import vn.transport.mobile.TransitActions
import vn.transport.mobile.TransitState

@Composable fun TransitContent(state: TransitState, actions: TransitActions) {
    when {
        state.initializing -> Surface(color = Background, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(30.dp, Alignment.CenterVertically)) { Brand();CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 3.dp) }
        }
        state.user == null -> LoginScreen(state, actions)
        else -> PassengerApp(state, actions)
    }
}

@Composable private fun LoginScreen(state: TransitState, actions: TransitActions) {
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var serverDialog by remember { mutableStateOf(false) }
    var codePurpose by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state.server) { codePurpose = null }
    LaunchedEffect(state.loginError) { if (state.loginError != null) password = "" }
    Surface(color = Background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Spacer(Modifier.height(8.dp));Brand()
            Surface(color = Navy, shape = RoundedCornerShape(26.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(26.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("XE BUÝT & TÀU ĐIỆN", color = Mint, style = MaterialTheme.typography.labelSmall)
                    Text("Mỗi hành trình.\nMột kết nối.", color = Color.White, style = MaterialTheme.typography.headlineLarge)
                    Text("Thẻ, số dư và vé của bạn trong cùng một ứng dụng.", color = Color(0xFFC2D6DF), style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Icon(TransitIcons.Bus, null, tint = Mint);Icon(TransitIcons.Train, null, tint = Mint);Icon(TransitIcons.Card, null, tint = Mint) }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Text("Chào mừng trở lại", style = MaterialTheme.typography.headlineMedium);Text("Đăng nhập bằng tài khoản hành khách được cấp.", color = Muted) }
            state.notice?.let { Information(it) }
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(username, { username = it }, modifier = Modifier.fillMaxWidth().testTag("username"), label = { Text("Tên đăng nhập") }, singleLine = true, enabled = !state.loginBusy,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), shape = RoundedCornerShape(14.dp))
                OutlinedTextField(password, { password = it }, modifier = Modifier.fillMaxWidth().testTag("password"), label = { Text("Mật khẩu") }, singleLine = true, enabled = !state.loginBusy,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = { IconButton(onClick = { passwordVisible = !passwordVisible }) { Icon(TransitIcons.Eye, if (passwordVisible) "Ẩn mật khẩu" else "Hiện mật khẩu") } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { if (!state.loginBusy) actions.signIn(username, password) }), shape = RoundedCornerShape(14.dp))
                state.loginError?.let { Information(it, true) }
                Button(onClick = { actions.signIn(username, password) }, enabled = !state.loginBusy && username.isNotBlank() && password.isNotEmpty(), modifier = Modifier.fillMaxWidth().height(52.dp).testTag("login"), shape = RoundedCornerShape(14.dp)) {
                    if (state.loginBusy) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp) else { Text("Đăng nhập");Spacer(Modifier.width(12.dp));Icon(TransitIcons.Arrow, null, Modifier.size(19.dp)) }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { actions.clearAccountCodeState();codePurpose = "ACTIVATE" }, enabled = !state.loginBusy) { Text("Kích hoạt tài khoản") }
                TextButton(onClick = { actions.clearAccountCodeState();codePurpose = "RESET" }, enabled = !state.loginBusy) { Text("Có mã khôi phục") }
            }
            Text("Cấp tài khoản tại quầy hoặc trên web. Quên mật khẩu: liên hệ nhân viên để được xác minh và cấp mã.", style = MaterialTheme.typography.bodySmall, color = Muted)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { serverDialog = true }, enabled = !state.loginBusy) { Icon(TransitIcons.Server, null, Modifier.size(17.dp));Spacer(Modifier.width(7.dp));Text("Kết nối máy chủ") }
                TextButton(onClick = actions::retrySession, enabled = !state.loginBusy) { Text("Thử kết nối lại") }
            }
            Text("Transit · Đồng hành mỗi ngày", style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    }
    codePurpose?.let { purpose -> AccountCodeDialog(state, actions, purpose) { codePurpose = null;actions.clearAccountCodeState() } }
    if (serverDialog) {
        var address by remember { mutableStateOf(state.server) }
        AlertDialog(onDismissRequest = { serverDialog = false }, icon = { Icon(TransitIcons.Server, null) }, title = { Text("Kết nối máy chủ") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { Text("Nhập địa chỉ máy chủ do đơn vị vận hành cung cấp.");OutlinedTextField(address, { address = it }, label = { Text("Địa chỉ máy chủ") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), singleLine = true) } },
            confirmButton = { TextButton(onClick = { actions.changeServer(address);serverDialog = false }) { Text("Lưu kết nối") } }, dismissButton = { TextButton(onClick = { serverDialog = false }) { Text("Hủy") } })
    }
}

@Composable private fun PassengerApp(state: TransitState, actions: TransitActions) {
    val tabs = listOf("Trang chủ", "Giao dịch", "Vé & tuyến", "Tài khoản")
    val icons = listOf(TransitIcons.Home, TransitIcons.History, TransitIcons.Ticket, TransitIcons.Person)
    Scaffold(containerColor = Background,
        topBar = { Surface(color = Background) { Row(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 22.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Brand(compact = true)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = { actions.selectTab(3) }, enabled = !state.purchaseBusy) { Icon(TransitIcons.Bell, "Thông báo sử dụng thẻ", Modifier.size(22.dp), tint = Teal) }
                Surface(color = Color(0xFFE2F0EC), shape = RoundedCornerShape(12.dp)) { Text(state.user!!.displayName.trim().take(1).uppercase(), color = Teal, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) }
            }
        } } },
        bottomBar = { NavigationBar(containerColor = Color.White, tonalElevation = 0.dp) { tabs.forEachIndexed { index, name -> NavigationBarItem(selected = state.tab == index, onClick = { actions.selectTab(index) },
            icon = { Icon(icons[index], null, Modifier.size(22.dp)) }, label = { Text(name, style = MaterialTheme.typography.labelSmall) }, modifier = Modifier.testTag("tab-$index")) } } }
    ) { padding -> Box(Modifier.padding(padding).fillMaxSize()) {
        if (state.purchaseScreen != null) PurchaseScreen(state, actions)
        else when (state.tab) { 0 -> HomeScreen(state, actions);1 -> HistoryScreen(state, actions);2 -> CatalogScreen(state, actions);else -> AccountScreen(state, actions) }
    } }
    if (state.detailOpen) TransactionDialog(state, actions)
}

@Composable fun RefreshButton(refreshing: Boolean, onClick: () -> Unit) {
    IconButton(onClick, enabled = !refreshing) { Icon(TransitIcons.Refresh, "Làm mới") }
}
