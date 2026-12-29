package vn.transport.mobile.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import vn.transport.mobile.Load
import vn.transport.mobile.R
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun money(amount: Long?) = amount?.let { NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(it) + " ₫" } ?: "Chưa xác nhận"
fun dateText(date: LocalDate) = date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
fun dateTime(text: String?): String = text?.let { runCatching { Instant.parse(it).atZone(ZoneId.of("Asia/Ho_Chi_Minh")).format(DateTimeFormatter.ofPattern("dd/MM/yyyy · HH:mm")) }.getOrDefault(it) } ?: "Chưa xác nhận"
fun category(priority: Int?) = when (priority) { 0 -> "Bình thường"; 1 -> "Học sinh"; 2 -> "Sinh viên"; 3 -> "Người cao tuổi"; else -> "Chưa có dữ liệu" }
fun transactionName(kind: String) = when (kind) { "TOP_UP" -> "Nạp tiền"; "TRIP" -> "Vé lượt"; "RENEW" -> "Vé tháng"; else -> kind }
fun paymentName(kind: String) = when (kind) { "SIMULATED" -> "Nạp mô phỏng"; "COUNTER" -> "Nạp tại quầy"; "CASH" -> "Tiền mặt"; "WALLET" -> "Số dư ví"; "CARD" -> "Thẻ giao thông"; else -> kind }
fun statusName(status: String) = when (status) {
    "ACTIVE" -> "Đang hoạt động"; "SUSPENDED" -> "Tạm khóa"; "LOST" -> "Đã báo mất"; "RETIRED" -> "Ngừng sử dụng"
    "SUCCESS" -> "Thành công"; "REJECTED" -> "Không thành công"; "PENDING" -> "Đang xử lý"; "UNKNOWN" -> "Chờ xác nhận"
    "UPCOMING" -> "Sắp hiệu lực"; "EXPIRED" -> "Đã hết hạn"; else -> status
}

@Composable fun Brand(compact: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Image(painterResource(R.drawable.transit_logo), contentDescription = null,
            modifier = Modifier.size(if (compact) 34.dp else 44.dp).clip(RoundedCornerShape(12.dp)))
        Column { Text("TRANSIT", fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleMedium);if (!compact) Text("ĐỒNG HÀNH MỖI NGÀY", style = MaterialTheme.typography.labelSmall, color = Muted) }
    }
}
@Composable fun SectionTitle(title: String, subtitle: String? = null, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleLarge);subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.padding(top = 4.dp)) } }
        trailing?.invoke()
    }
}
@Composable fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = Color.White, border = BorderStroke(1.dp, Line)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}
@Composable fun Badge(text: String, status: String = "ACTIVE") {
    val background = when (status) { "REJECTED", "LOST", "SUSPENDED" -> Color(0xFFFFECEB);"UNKNOWN", "PENDING", "UPCOMING" -> Warm;"EXPIRED", "RETIRED" -> Color(0xFFEDF1F3);else -> Color(0xFFE3F4EC) }
    val color = when (status) { "REJECTED", "LOST", "SUSPENDED" -> Color(0xFF9F3935);"UNKNOWN", "PENDING", "UPCOMING" -> Color(0xFF8B6424);"EXPIRED", "RETIRED" -> Muted;else -> Color(0xFF26775C) }
    Surface(color = background, shape = RoundedCornerShape(7.dp)) { Text(text, color = color, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)) }
}
@Composable fun IconBadge(icon: ImageVector, background: Color = Color(0xFFE7F4F0), tint: Color = Teal) {
    Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(background), contentAlignment = Alignment.Center) { Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp)) }
}
@Composable fun Information(text: String, error: Boolean = false) {
    Surface(color = if (error) MaterialTheme.colorScheme.errorContainer else Color(0xFFEAF2F5), shape = RoundedCornerShape(12.dp)) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Icon(TransitIcons.Info, null, tint = if (error) MaterialTheme.colorScheme.error else Muted, modifier = Modifier.size(18.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, color = if (error) MaterialTheme.colorScheme.onErrorContainer else Muted)
        }
    }
}
@Composable fun EmptyState(title: String, text: String, icon: ImageVector = TransitIcons.Card) {
    Panel { Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        IconBadge(icon);Text(title, style = MaterialTheme.typography.titleMedium);Text(text, style = MaterialTheme.typography.bodyMedium, color = Muted)
    } }
}
@Composable fun <T> LoadState(load: Load<T>, retry: () -> Unit, content: @Composable (T) -> Unit) {
    when {
        load.loading -> Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp) }
        load.error != null -> Panel { Information(load.error, true);OutlinedButton(onClick = retry) { Icon(TransitIcons.Refresh, null, Modifier.size(17.dp));Spacer(Modifier.width(8.dp));Text("Thử lại") } }
        load.data != null -> content(load.data)
    }
}
@Composable fun DetailRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { Text(label, style = MaterialTheme.typography.bodySmall, color = Muted);Text(value, style = MaterialTheme.typography.bodyMedium) }
}
