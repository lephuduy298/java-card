package vn.transport.mobile.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import vn.transport.mobile.TransitActions
import vn.transport.mobile.TransitState
import vn.transport.mobile.data.MonthlyPass
import java.time.LocalDate

@Composable fun HomeScreen(state: TransitState, actions: TransitActions) {
    var profileOpen by remember { mutableStateOf(false) }
    var moneyVisible by rememberSaveable { mutableStateOf(true) }
    var passFilter by rememberSaveable { mutableStateOf("ALL") }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("Xin chào, ${state.user!!.displayName}", color = Muted, style = MaterialTheme.typography.bodyMedium);Text("Hành trình của bạn", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 5.dp)) }
            RefreshButton(state.home.loading, actions::refreshHome)
        } }
        item { LoadState(state.home, actions::refreshHome) { home ->
            if (home.card == null) EmptyState("Chưa có thẻ liên kết", "Mang thẻ đến quầy dịch vụ để liên kết với tài khoản. Bạn vẫn có thể tra cứu vé và tuyến.")
            else {
                Surface(color = Navy, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("THẺ GIAO THÔNG", color = Mint, style = MaterialTheme.typography.labelSmall);Icon(TransitIcons.Card, null, tint = Mint)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Text(home.card.code, color = Color.White, style = MaterialTheme.typography.titleLarge);Text(home.card.fullName ?: state.user!!.displayName, color = Color(0xFFC0D7E0), style = MaterialTheme.typography.bodyMedium) }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Badge(statusName(home.card.status), home.card.status)
                            TextButton(onClick = { profileOpen = true }, contentPadding = PaddingValues(horizontal = 0.dp)) { Text("Chi tiết thẻ", color = Mint);Icon(TransitIcons.Next, null, Modifier.size(18.dp), tint = Mint) }
                        }
                    }
                }
            }
        } }
        if (state.home.data?.card != null) {
            state.purchaseNotice?.let { item { Information(it) } }
            if (state.retryPurchase != null) item { Panel { Information("Lần giao dịch trước chưa nhận đủ phản hồi.");Button(onClick = { actions.openShop(state.retryPurchase.kind) }) { Text("Kiểm tra giao dịch") } } }
            item { Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { actions.openShop("TOP_UP") }, enabled = !state.purchaseBusy, modifier = Modifier.weight(1f)) { Text("Nạp tiền") }
                Button(onClick = { actions.openShop("PASS") }, enabled = !state.purchaseBusy, modifier = Modifier.weight(1f)) { Text("Mua vé") }
            } }
            item { val home = state.home.data!!
                Panel {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Icon(TransitIcons.Wallet, null, Modifier.size(20.dp), tint = Teal);Text("Số dư đã đồng bộ", color = Muted) }
                        IconButton(onClick = { moneyVisible = !moneyVisible }, modifier = Modifier.size(32.dp)) { Icon(TransitIcons.Eye, if (moneyVisible) "Ẩn số dư" else "Hiện số dư", Modifier.size(19.dp), tint = Muted) }
                    }
                    Text(if (!moneyVisible) "••••••" else home.wallet?.let { money(it.balance) } ?: "Chưa có dữ liệu", style = MaterialTheme.typography.headlineLarge, color = Teal)
                    Text(home.wallet?.let { "Cập nhật ${dateTime(it.observedAt)}" } ?: "Số dư sẽ xuất hiện sau lần đồng bộ đầu tiên.", color = Muted, style = MaterialTheme.typography.bodySmall)
                    HorizontalDivider(color = Line)
                    Text("Số dư phản ánh lần đồng bộ gần nhất với hệ thống.", color = Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
            item { Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { actions.showHistory("TOP_UP") }, Modifier.weight(1f), border = BorderStroke(1.dp, Line), shape = RoundedCornerShape(14.dp)) { Icon(TransitIcons.Wallet, null, Modifier.size(18.dp));Spacer(Modifier.width(7.dp));Text("Lịch sử nạp") }
                OutlinedButton(onClick = { actions.selectTab(2) }, Modifier.weight(1f), border = BorderStroke(1.dp, Line), shape = RoundedCornerShape(14.dp)) { Icon(TransitIcons.Ticket, null, Modifier.size(18.dp));Spacer(Modifier.width(7.dp));Text("Tra cứu vé") }
            } }
            item { SectionTitle("Vé tháng của tôi", "Trạng thái tính theo ngày tại Việt Nam") }
            item { Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) { listOf("ALL" to "Tất cả", "ACTIVE" to "Hiện tại", "UPCOMING" to "Sắp tới", "EXPIRED" to "Hết hạn").forEach { (key, name) -> FilterChip(selected = passFilter == key, onClick = { passFilter = key }, label = { Text(name, style = MaterialTheme.typography.labelSmall) }) } } }
            val home = state.home.data!!
            val periods = home.passes.items.filter { passFilter == "ALL" || it.status == passFilter }
            if (periods.isEmpty()) item { EmptyState("Chưa có vé trong mục này", "Vé tháng đã đồng bộ sẽ được hiển thị tại đây.", TransitIcons.Ticket) }
            items(periods, key = { "${it.scope}:${it.start}" }) { PassCard(it, home.passes.today) }
        }
    }
    if (profileOpen) state.home.data?.card?.let { card -> AlertDialog(onDismissRequest = { profileOpen = false }, title = { Text("Thông tin thẻ") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(17.dp)) { DetailRow("Mã thẻ", card.code);DetailRow("Số điện thoại", card.phoneNumber ?: "Chưa có");DetailRow("Họ và tên", card.fullName ?: "Chưa có dữ liệu");DetailRow("Ngày sinh", card.birthDate?.let { runCatching { dateText(LocalDate.parse(it)) }.getOrDefault(it) } ?: "Chưa có dữ liệu");DetailRow("Đối tượng ưu đãi", category(card.priority));DetailRow("Trạng thái", statusName(card.status));Text("Liên hệ quầy dịch vụ nếu thông tin cần điều chỉnh.", color = Muted, style = MaterialTheme.typography.bodySmall) } }, confirmButton = { TextButton(onClick = { profileOpen = false }) { Text("Đóng") } }) }
}

@Composable private fun PassCard(pass: MonthlyPass, today: LocalDate) {
    Panel {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { IconBadge(if (pass.scope == 1) TransitIcons.Bus else if (pass.scope == 2) TransitIcons.Train else TransitIcons.Ticket);Column { Text(pass.name, style = MaterialTheme.typography.titleMedium);Text("Vé 30 ngày", style = MaterialTheme.typography.bodySmall, color = Muted) } }
            Badge(if (pass.status == "ACTIVE") "Đang hiệu lực" else statusName(pass.status), pass.status)
        }
        Text("${dateText(pass.start)} – ${dateText(pass.end)}", style = MaterialTheme.typography.bodyMedium)
        if (pass.status == "ACTIVE") {
            val total = (pass.end.toEpochDay() - pass.start.toEpochDay() + 1).coerceAtLeast(1)
            val used = (today.toEpochDay() - pass.start.toEpochDay() + 1).coerceIn(0, total)
            LinearProgressIndicator(progress = { used.toFloat() / total }, modifier = Modifier.fillMaxWidth(), color = Teal, trackColor = Color(0xFFEAF2EF))
            Text("Còn ${pass.end.toEpochDay() - today.toEpochDay() + 1} ngày sử dụng", color = Teal, style = MaterialTheme.typography.bodySmall)
        }
    }
}
