package vn.transport.mobile.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

private fun icon(name: String, data: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
    .addPath(PathParser().parsePathString(data).toNodes(), fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()
object TransitIcons {
    val Bell = icon("Bell", "M18 8A6 6 0 0 0 6 8C6 15 3 15 3 17H21C21 15 18 15 18 8ZM10 21H14M12 2V1")
    val Home = icon("Home", "M3 10L12 3L21 10V20H15V14H9V20H3Z")
    val Card = icon("Card", "M5 5H19Q21 5 21 7V17Q21 19 19 19H5Q3 19 3 17V7Q3 5 5 5ZM3 10H21M7 15H11")
    val History = icon("History", "M4 8A9 9 0 1 1 3 15M3 3V9H9M12 7V12L15 14")
    val Ticket = icon("Ticket", "M4 5H20V9C16 9 16 15 20 15V19H4V15C8 15 8 9 4 9ZM14 5V8M14 11V13M14 16V19")
    val Person = icon("Person", "M16 7A4 4 0 1 1 8 7A4 4 0 1 1 16 7ZM4 21V19C4 11 20 11 20 19V21")
    val Arrow = icon("Arrow", "M5 12H19M13 6L19 12L13 18")
    val Back = icon("Back", "M15 6L9 12L15 18")
    val Next = icon("Next", "M9 6L15 12L9 18")
    val Refresh = icon("Refresh", "M20 10A8 8 0 0 0 5 6L3 9M3 4V9H8M4 14A8 8 0 0 0 19 18L21 15M16 15H21V20")
    val Calendar = icon("Calendar", "M5 5H19Q21 5 21 7V19Q21 21 19 21H5Q3 21 3 19V7Q3 5 5 5ZM7 3V7M17 3V7M3 11H21M7 15H10M14 15H17")
    val Lock = icon("Lock", "M7 10V7A5 5 0 0 1 17 7V10M5 10H19V21H5ZM12 14V17")
    val Logout = icon("Logout", "M9 4H4V20H9M9 12H21M16 7L21 12L16 17")
    val Server = icon("Server", "M4 4H20V10H4ZM4 14H20V20H4ZM7 7H8M7 17H8M16 7H17M16 17H17")
    val Info = icon("Info", "M22 12A10 10 0 1 1 2 12A10 10 0 1 1 22 12ZM12 11V17M12 7V7.2")
    val Close = icon("Close", "M6 6L18 18M18 6L6 18")
    val Eye = icon("Eye", "M2 12Q12 0 22 12Q12 24 2 12ZM15 12A3 3 0 1 1 9 12A3 3 0 1 1 15 12Z")
    val Bus = icon("Bus", "M7 3H17Q20 3 20 6V18H4V6Q4 3 7 3ZM4 11H20M9 3V11M4 18V21M20 18V21M7 15H8M16 15H17")
    val Train = icon("Train", "M7 3H17Q19 3 19 5V17Q19 19 17 19H7Q5 19 5 17V5Q5 3 7 3ZM5 11H19M12 3V11M8 22L10 19M16 22L14 19M8 15H9M15 15H16")
    val Wallet = icon("Wallet", "M20 8H5Q3 8 3 5Q3 3 5 3H19V8M3 5V19Q3 21 5 21H21V8H5M16 12H21V17H16ZM17 14.5H17.2")
}
