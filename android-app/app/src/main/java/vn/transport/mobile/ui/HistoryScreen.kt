package vn.transport.mobile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import vn.transport.mobile.TransitActions
import vn.transport.mobile.TransitState
import vn.transport.mobile.data.Transaction
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable fun HistoryScreen(state: TransitState, actions: TransitActions) {
    var dateField by remember { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { SectionTitle("Lịch sử giao dịch", "Các giao dịch của thẻ đang liên kết", trailing = { RefreshButton(state.history.loading, actions::refreshHistory) }) }
        item { Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("" to "Tất cả", "TOP_UP" to "Nạp tiền", "RENEW" to "Vé tháng", "TRIP" to "Di chuyển").forEach { (key, name) -> FilterChip(selected = state.query.kind == key, onClick = { actions.historyFilter(key, state.query.from, state.query.to) }, label = { Text(name) }) }
        } }
        item { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { dateField = "from" }, modifier = Modifier.weight(1f)) { Icon(TransitIcons.Calendar, null, Modifier.size(16.dp));Spacer(Modifier.width(6.dp));Text(state.query.from.takeIf(String::isNotEmpty)?.let { dateText(LocalDate.parse(it)) } ?: "Từ ngày", style = MaterialTheme.typography.bodySmall) }
            OutlinedButton(onClick = { dateField = "to" }, modifier = Modifier.weight(1f)) { Icon(TransitIcons.Calendar, null, Modifier.size(16.dp));Spacer(Modifier.width(6.dp));Text(state.query.to.takeIf(String::isNotEmpty)?.let { dateText(LocalDate.parse(it)) } ?: "Đến ngày", style = MaterialTheme.typography.bodySmall) }
        } }
        if (state.query.from.isNotEmpty() || state.query.to.isNotEmpty()) item { TextButton(onClick = { actions.historyFilter(state.query.kind, "", "") }, contentPadding = PaddingValues(0.dp)) { Icon(TransitIcons.Close, null, Modifier.size(15.dp));Spacer(Modifier.width(6.dp));Text("Xóa lọc ngày") } }
        item { LoadState(state.history, actions::refreshHistory) { history ->
            if (!history.cardLinked) EmptyState("Chưa có thẻ liên kết", "Liên hệ quầy dịch vụ để liên kết thẻ với tài khoản.", TransitIcons.History)
            else if (history.items.isEmpty()) EmptyState("Chưa có giao dịch phù hợp", "Thử thay đổi bộ lọc hoặc làm mới sau khi thẻ được đồng bộ.", TransitIcons.History)
            else Text("${history.total} giao dịch · Trang ${history.page + 1}", color = Muted, style = MaterialTheme.typography.bodySmall)
        } }
        items(state.history.data?.items.orEmpty(), key = { it.kind + it.id }) { item -> TransactionCard(item) { actions.showTransaction(item) } }
        state.history.data?.takeIf { it.total > it.size }?.let { history -> item { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            OutlinedButton(onClick = { actions.moveHistory(-1) }, enabled = !state.history.loading && history.page > 0) { Icon(TransitIcons.Back, null, Modifier.size(18.dp));Text("Trang trước") }
            OutlinedButton(onClick = { actions.moveHistory(1) }, enabled = !state.history.loading && history.hasNext) { Text("Trang sau");Icon(TransitIcons.Next, null, Modifier.size(18.dp)) }
        } } }
    }
    dateField?.let { field -> CalendarDialog(if (field == "from") "Chọn ngày bắt đầu" else "Chọn ngày kết thúc", if (field == "from") state.query.from else state.query.to,
        onDismiss = { dateField = null }, onDate = { date -> actions.historyFilter(state.query.kind, if (field == "from") date else state.query.from, if (field == "to") date else state.query.to);dateField = null }) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun CalendarDialog(title: String, current: String, onDismiss: () -> Unit, onDate: (String) -> Unit) {
    val date = rememberDatePickerState(initialSelectedDateMillis = current.takeIf(String::isNotEmpty)?.let { LocalDate.parse(it).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() })
    DatePickerDialog(onDismissRequest = onDismiss, confirmButton = { TextButton(onClick = { date.selectedDateMillis?.let { onDate(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()) } }, enabled = date.selectedDateMillis != null) { Text("Áp dụng") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }) {
        DatePicker(date, title = { Text(title, modifier = Modifier.padding(start = 24.dp, top = 20.dp), style = MaterialTheme.typography.titleMedium) })
    }
}

@Composable private fun TransactionCard(transaction: Transaction, click: () -> Unit) {
    Surface(onClick = click, shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp), color = androidx.compose.ui.graphics.Color.White, border = androidx.compose.foundation.BorderStroke(1.dp, Line), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconBadge(when (transaction.kind) { "TOP_UP" -> TransitIcons.Wallet;"TRIP" -> TransitIcons.Bus;else -> TransitIcons.Ticket })
                Column(Modifier.weight(1f)) { Text(transactionName(transaction.kind), style = MaterialTheme.typography.titleMedium);Text(dateTime(transaction.createdAt), style = MaterialTheme.typography.bodySmall, color = Muted) }
                Icon(TransitIcons.Next, "Xem chi tiết", Modifier.size(18.dp), tint = Muted)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Badge(statusName(transaction.status), transaction.status)
                Text(money(transaction.amount), fontWeight = FontWeight.Bold, color = if (transaction.kind == "TOP_UP" && transaction.status == "SUCCESS") Teal else Navy, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable fun TransactionDialog(state: TransitState, actions: TransitActions) {
    AlertDialog(onDismissRequest = actions::closeTransaction, title = { Text("Chi tiết giao dịch") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            when {
                state.detail.loading -> CircularProgressIndicator(Modifier.size(25.dp))
                state.detail.error != null -> Information(state.detail.error, true)
                state.detail.data != null -> { val item = state.detail.data
                    Text(transactionName(item.kind), style = MaterialTheme.typography.titleMedium);Badge(statusName(item.status), item.status)
                    DetailRow("Số tiền", money(item.amount));DetailRow("Thanh toán", paymentName(item.paymentMethod));DetailRow("Số dư trước", money(item.before));DetailRow("Số dư sau", money(item.after))
                    DetailRow("Thời điểm tạo", dateTime(item.createdAt));DetailRow("Thời điểm xác nhận", dateTime(item.confirmedAt))
                    item.route?.let { route -> DetailRow("Tuyến / phạm vi", if (item.kind == "TRIP") if (route == 1) "Xe buýt B01" else "Tàu điện M01" else when (route) { 1 -> "Xe buýt";2 -> "Tàu điện";else -> "Liên tuyến" }) }
                    item.station?.takeIf { it > 0 }?.let { DetailRow("Trạm", "Trạm $it") };DetailRow("Mã giao dịch", item.id)
                    if (item.status in listOf("UNKNOWN", "PENDING")) Information("Giao dịch đang chờ xác nhận. Liên hệ quầy dịch vụ nếu trạng thái chưa được cập nhật.")
                }
            }
        }
    }, confirmButton = { TextButton(onClick = actions::closeTransaction) { Text("Đóng") } })
}
