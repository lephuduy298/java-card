package vn.transport.mobile.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate

data class Passenger(val id: Long, val username: String, val displayName: String, val roles: List<String>)
data class TransitCard(val id: String, val code: String, val fullName: String?, val birthDate: String?, val priority: Int?, val status: String, val phoneNumber: String? = null)
data class Wallet(val balance: Long, val observedAt: String)
data class MonthlyPass(val scope: Int, val name: String, val start: LocalDate, val end: LocalDate, val status: String)
data class Passes(val cardCode: String?, val today: LocalDate, val items: List<MonthlyPass>)
data class HomeData(val card: TransitCard?, val wallet: Wallet?, val passes: Passes)
data class HistoryQuery(val kind: String = "", val from: String = "", val to: String = "", val page: Int = 0)
data class Transaction(
    val id: String, val kind: String, val status: String, val amount: Long?,
    val before: Long?, val after: Long?, val createdAt: String, val confirmedAt: String?,
    val paymentMethod: String, val route: Int?, val station: Int?
)
data class HistoryPage(val items: List<Transaction>, val total: Long, val page: Int, val size: Int, val cardLinked: Boolean) {
    val hasNext: Boolean get() = (page.toLong() + 1) * size < total
    fun append(next: HistoryPage): HistoryPage {
        require(next.page == page + 1 && next.size == size) { "Trang giao dịch trả về không khớp." }
        if (!next.cardLinked) return next.copy(items = emptyList())
        return next.copy(items = (items + next.items).associateBy { it.kind to it.id }.values.toList())
    }
}
data class PassProduct(val code: String, val name: String, val days: Int, val basePrice: Long, val discount: Int?, val personalFare: Long?)
data class RouteInfo(val id: Int, val code: String, val name: String, val baseFare: Long, val discount: Int?, val personalFare: Long?, val stations: List<String>)
data class Catalog(val version: Int, val category: String?, val products: List<PassProduct>, val routes: List<RouteInfo>)

data class PurchaseProduct(val scope: Int, val name: String, val fee: Long, val basePrice: Long, val start: LocalDate, val end: LocalDate)
data class CustomerShop(val previewId: String, val cardCode: String, val balance: Long, val products: List<PurchaseProduct>)
data class CustomerCommand(val id: String, val kind: String, val cardId: String, val amount: Long? = null, val previewId: String? = null, val scope: Int? = null, val start: String? = null, val expectedFee: Long? = null)
data class PurchaseResult(val id: String, val status: String, val message: String)

private fun JSONObject.textOrNull(key: String): String? = if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }
private fun JSONObject.longOrNull(key: String): Long? = if (isNull(key)) null else getLong(key)
private fun JSONObject.intOrNull(key: String): Int? = if (isNull(key)) null else getInt(key)
private fun <T> JSONArray.mapObjects(map: (JSONObject) -> T): List<T> = (0 until length()).map { map(getJSONObject(it)) }

object JsonModels {
    fun shop(json: JSONObject) = CustomerShop(json.getString("previewId"), json.getString("cardCode"), json.getLong("balance"), json.getJSONArray("products").mapObjects {
        PurchaseProduct(it.getInt("scope"), it.getString("name"), it.getLong("fee"), it.getLong("basePrice"), LocalDate.parse(it.getString("start")), LocalDate.parse(it.getString("end")))
    })
    fun commandBody(command: CustomerCommand): JSONObject = JSONObject().put("id", command.id).apply {
        if (command.kind == "TOP_UP") put("amount", command.amount)
        else { put("previewId", command.previewId);put("scope", command.scope);put("start", command.start);put("expectedFee", command.expectedFee) }
    }
    fun command(json: JSONObject) = CustomerCommand(json.getString("id"), json.getString("kind"), json.getString("cardId"), json.longOrNull("amount"), json.textOrNull("previewId"), json.intOrNull("scope"), json.textOrNull("start"), json.longOrNull("expectedFee"))
    fun passenger(json: JSONObject) = Passenger(json.getLong("id"), json.getString("username"), json.getString("displayName"),
        json.getJSONArray("roles").let { roles -> (0 until roles.length()).map(roles::getString) })
    fun card(json: JSONObject): Pair<TransitCard?, Wallet?> {
        val card = json.optJSONObject("card") ?: return null to null
        val result = TransitCard(card.getString("id"), card.getString("cardCode"), card.textOrNull("fullName"), card.textOrNull("birthDate"), card.intOrNull("priorityCode"), card.getString("managementStatus"), card.textOrNull("phoneNumber"))
        val wallet = json.optJSONObject("wallet")?.let { Wallet(it.getLong("balance"), it.getString("observedAt")) }
        return result to wallet
    }
    fun passes(json: JSONObject) = Passes(json.textOrNull("cardCode"), LocalDate.parse(json.getString("today")),
        json.getJSONArray("items").mapObjects { MonthlyPass(it.getInt("scope"), it.getString("name"), LocalDate.parse(it.getString("start")), LocalDate.parse(it.getString("end")), it.getString("status")) })
    fun transaction(json: JSONObject) = Transaction(json.getString("id"), json.getString("kind"), json.getString("status"), json.longOrNull("amount"),
        json.longOrNull("balanceBefore"), json.longOrNull("balanceAfter"), json.getString("createdAt"), json.textOrNull("confirmedAt"),
        json.getString("paymentMethod"), json.intOrNull("route"), json.intOrNull("station"))
    fun history(json: JSONObject) = HistoryPage(json.getJSONArray("items").mapObjects(::transaction), json.getLong("total"), json.getInt("page"), json.getInt("size"), json.getBoolean("cardLinked"))
    fun catalog(json: JSONObject) = Catalog(json.getInt("version"), json.textOrNull("category"),
        json.getJSONArray("passProducts").mapObjects { PassProduct(it.getString("code"), it.getString("name"), it.getInt("days"), it.getLong("basePrice"), it.intOrNull("discountPercent"), it.longOrNull("personalFare")) },
        json.getJSONArray("routes").mapObjects { r -> RouteInfo(r.getInt("id"), r.getString("code"), r.getString("name"), r.getLong("baseFare"), r.intOrNull("discountPercent"), r.longOrNull("personalFare"), r.getJSONArray("stations").mapObjects { it.getString("name") }) })
}
