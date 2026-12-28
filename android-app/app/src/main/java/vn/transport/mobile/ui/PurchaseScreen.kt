package vn.transport.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import vn.transport.mobile.TransitActions
import vn.transport.mobile.TransitState
import vn.transport.mobile.data.PurchaseProduct

@Composable fun PurchaseScreen(state: TransitState, actions: TransitActions) {
    var amount by remember { mutableStateOf("100000") }
    var confirmAmount by remember { mutableStateOf<Long?>(null) }
    var confirmProduct by remember { mutableStateOf<PurchaseProduct?>(null) }
    val topUp = state.purchaseScreen == "TOP_UP"
    val blocked = state.purchaseBusy || state.retryPurchase != null
    BackHandler { if (!state.purchaseBusy) actions.closeShop() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        TextButton(onClick = actions::closeShop, enabled = !state.purchaseBusy) { Text("← Quay lại") }
        SectionTitle(if (topUp) "Nạp tiền mô phỏng" else "Mua / gia hạn vé", "Giao dịch được ghi trực tiếp vào thẻ đang kết nối.")
        state.purchaseNotice?.let { Information(it) }
        state.purchaseError?.let { Information(it, true) }
        if (state.purchaseBusy) { CircularProgressIndicator();Text("Đang thực hiện giao dịch trên thẻ…") }
        if (state.retryPurchase != null && !state.purchaseBusy) {
            Information("Lần gửi trước chưa nhận đủ phản hồi. Thử lại cùng giao dịch để tránh ghi trùng.")
            Button(onClick = actions::retryPurchase, modifier = Modifier.fillMaxWidth()) { Text("Thử lại giao dịch") }
        }
        OutlinedButton(onClick = actions::refreshShop, enabled = !blocked && !state.shop.loading, modifier = Modifier.fillMaxWidth()) { Text("Đọc lại thẻ") }
        LoadState(state.shop, actions::refreshShop) { shop ->
            Panel {
                DetailRow("Thẻ", shop.cardCode)
                DetailRow("Số dư trên thẻ", money(shop.balance))
            }
            if (topUp) {
                OutlinedTextField(amount, { if (it.length <= 8 && it.all(Char::isDigit)) amount = it }, label = { Text("Số tiền nạp (đ)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), enabled = !blocked, modifier = Modifier.fillMaxWidth().testTag("top-up-amount"))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(50000L, 100000L, 200000L).forEach { value -> OutlinedButton(onClick = { amount = value.toString() }, enabled = !blocked, contentPadding = PaddingValues(8.dp), modifier = Modifier.weight(1f)) { Text(money(value), style = MaterialTheme.typography.labelSmall) } }
                }
                Text("Nạp từ 1 đến 5.000.000đ/lần. Trần ví 10.000.000đ. Đây là giao dịch mô phỏng.", color = Muted, style = MaterialTheme.typography.bodySmall)
                Button(onClick = { confirmAmount = amount.toLongOrNull() }, enabled = !blocked && amount.toLongOrNull() in 1L..5_000_000L, modifier = Modifier.fillMaxWidth()) { Text("Nạp tiền") }
            } else {
                Text("Thanh toán bằng ví thẻ. Kỳ vé 30 ngày được tính tự động.", color = Muted)
                shop.products.forEach { product -> Panel {
                    Text(product.name, style = MaterialTheme.typography.titleLarge)
                    Text(money(product.fee), style = MaterialTheme.typography.headlineMedium, color = Teal)
                    if (product.fee != product.basePrice) Text("Giá gốc ${money(product.basePrice)}, đã áp dụng ưu đãi.", color = Muted)
                    Text("${dateText(product.start)} – ${dateText(product.end)}")
                    if (shop.balance < product.fee) {
                        Information("Số dư không đủ.", true)
                        OutlinedButton(onClick = { actions.openShop("TOP_UP") }, enabled = !blocked) { Text("Nạp thêm tiền") }
                    }
                    Button(onClick = { confirmProduct = product }, enabled = !blocked && shop.balance >= product.fee, modifier = Modifier.fillMaxWidth()) { Text("Mua vé ${product.name}") }
                } }
            }
        }
    }
    if (confirmAmount != null || confirmProduct != null) {
        val product = confirmProduct;val value = confirmAmount
        AlertDialog(onDismissRequest = { confirmAmount = null;confirmProduct = null }, title = { Text(if (product == null) "Xác nhận nạp tiền mô phỏng" else "Xác nhận mua vé bằng ví") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Thẻ: ${state.shop.data?.cardCode.orEmpty()}")
                Text("Số tiền: ${money(product?.fee ?: value)}")
                if (product != null) { Text(product.name);Text("${dateText(product.start)} – ${dateText(product.end)}");Text("Tiền được trừ trong ví thẻ.") }
                else Text("Đây là nạp tiền mô phỏng, ghi trực tiếp vào thẻ.")
            } },
            confirmButton = { TextButton(onClick = { confirmAmount = null;confirmProduct = null;if (product != null) actions.buyPass(product) else if (value != null) actions.topUp(value) }) { Text("Xác nhận giao dịch") } },
            dismissButton = { TextButton(onClick = { confirmAmount = null;confirmProduct = null }) { Text("Hủy") } })
    }
}
