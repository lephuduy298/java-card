package vn.transport.mobile.ui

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
import vn.transport.mobile.data.RouteInfo

@Composable fun CatalogScreen(state: TransitState, actions: TransitActions) {
    var routes by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    var selectedRoute by remember { mutableStateOf<RouteInfo?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item { SectionTitle("Vé & tuyến", "Chọn thông tin cho chuyến đi của bạn", trailing = { RefreshButton(state.catalog.loading, actions::refreshCatalog) }) }
        item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilterChip(!routes, { routes = false }, label = { Text("Vé tháng") }, leadingIcon = { Icon(TransitIcons.Ticket, null, Modifier.size(17.dp)) })
            FilterChip(routes, { routes = true }, label = { Text("Tuyến & trạm") }, leadingIcon = { Icon(TransitIcons.Bus, null, Modifier.size(17.dp)) })
        } }
        item { LoadState(state.catalog, actions::refreshCatalog) { catalog ->
            if (catalog.category != null) Information("Giá dành cho ${catalog.category.lowercase()} · Theo đối tượng trên hồ sơ thẻ.")
            else Information("Liên kết thẻ tại quầy để xem mức ưu đãi dành cho bạn. Hiện đang hiển thị giá gốc.")
        } }
        val catalog = state.catalog.data
        if (catalog != null) {
            if (!routes) {
                items(catalog.products, key = { it.code }) { product -> Panel {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(when (product.code) { "BUS30" -> TransitIcons.Bus;"MET30" -> TransitIcons.Train;else -> TransitIcons.Ticket });Text(product.code, color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                    Text(product.name, style = MaterialTheme.typography.titleLarge);Text("${product.days} ngày liên tiếp", color = Muted)
                    Text(money(product.personalFare ?: product.basePrice), color = Teal, style = MaterialTheme.typography.headlineMedium)
                    if ((product.discount ?: 0) > 0) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { Badge("Giảm ${product.discount}%");Text("Giá gốc ${money(product.basePrice)}", style = MaterialTheme.typography.bodySmall, color = Muted) }
                    else Text(if (product.personalFare == null) "Giá gốc" else "Giá áp dụng cho bạn", style = MaterialTheme.typography.bodySmall, color = Muted)
                } }
                if (state.home.data?.card != null) item { Button(onClick = { actions.openShop("PASS") }, modifier = Modifier.fillMaxWidth()) { Text("Mua / gia hạn vé bằng ví") } }
                item { Text("Mua vé bằng số dư ví thẻ. Giá và kỳ vé được xác nhận trước khi thanh toán.", style = MaterialTheme.typography.bodySmall, color = Muted) }
            } else {
                item { OutlinedTextField(search, { search = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Tìm tuyến hoặc trạm") }, singleLine = true, shape = RoundedCornerShape(14.dp)) }
                val matches = catalog.routes.filter { route -> search.isBlank() || (listOf(route.code, route.name) + route.stations).any { it.contains(search, ignoreCase = true) } }
                if (matches.isEmpty()) item { EmptyState("Không tìm thấy tuyến", "Thử tìm theo mã tuyến, tên tuyến hoặc tên trạm.", TransitIcons.Bus) }
                items(matches, key = { it.id }) { route -> Surface(onClick = { selectedRoute = route }, shape = RoundedCornerShape(20.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Line), color = Color.White, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { IconBadge(if (route.id == 1) TransitIcons.Bus else TransitIcons.Train);Column(Modifier.weight(1f)) { Text(route.name, style = MaterialTheme.typography.titleMedium);Text("${route.stations.size} trạm", color = Muted, style = MaterialTheme.typography.bodySmall) };Icon(TransitIcons.Next, null, Modifier.size(18.dp), tint = Muted) }
                        HorizontalDivider(color = Line)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Giá vé lượt", color = Muted);Text(money(route.personalFare ?: route.baseFare), color = Teal, fontWeight = FontWeight.Bold) }
                        if ((route.discount ?: 0) > 0) Text("Đã áp dụng ưu đãi ${route.discount}%", color = Teal, style = MaterialTheme.typography.bodySmall)
                    }
                } }
            }
            item { Text("Bảng giá phiên bản ${catalog.version}", style = MaterialTheme.typography.bodySmall, color = Muted) }
        }
    }
    selectedRoute?.let { route -> AlertDialog(onDismissRequest = { selectedRoute = null }, title = { Text(route.name) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            DetailRow("Giá vé lượt", money(route.personalFare ?: route.baseFare));Text("Các trạm trên tuyến", style = MaterialTheme.typography.titleMedium)
            route.stations.forEachIndexed { index, name -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Surface(shape = RoundedCornerShape(8.dp), color = Color(0xFFE7F4EF)) { Text("${index + 1}", color = Teal, modifier = Modifier.padding(9.dp)) };Text(name) } }
        }
    }, confirmButton = { TextButton(onClick = { selectedRoute = null }) { Text("Đóng") } }) }
}
