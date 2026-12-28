package vn.transport.mobile.data

import org.json.JSONObject
import java.time.Instant

data class CardUsageEvent(val id: Long, val requestId: String, val counter: Int, val kind: String, val status: String, val amount: Long, val balanceAfter: Long, val route: Int?, val station: Int?, val paymentMethod: String, val reason: String, val createdAt: String)
data class CardEventPage(val accountId: Long, val cardId: String?, val cardCode: String?, val cursor: Int, val latestCounter: Int, val reset: Boolean, val hasMore: Boolean, val items: List<CardUsageEvent>)
data class CardEventCursor(val cardId: String?, val counter: Int)

object CardEventJson {
    private fun JSONObject.nullableString(key: String) = if (isNull(key)) null else getString(key)
    private fun JSONObject.nullableInt(key: String) = if (isNull(key)) null else getInt(key)
    fun parse(json: JSONObject): CardEventPage {
        val values = json.getJSONArray("items")
        val events = (0 until values.length()).map { index -> values.getJSONObject(index).let {
            val event = CardUsageEvent(it.getLong("id"), it.getString("requestId"), it.getInt("counter"), it.getString("kind"), it.getString("status"), it.getLong("amount"), it.getLong("balanceAfter"), it.nullableInt("route"), it.nullableInt("station"), it.getString("paymentMethod"), it.getString("reason"), it.getString("createdAt"))
            require(event.id > 0 && event.counter in 1..32767 && event.kind in listOf("TOP_UP", "RENEW", "TRIP") && event.status in listOf("SUCCESS", "REJECTED") && event.amount in 0..10_000_000 && event.balanceAfter in 0..10_000_000)
            Instant.parse(event.createdAt);event
        } }
        val page = CardEventPage(json.getLong("accountId"), json.nullableString("cardId"), json.nullableString("cardCode"), json.getInt("cursor"), json.getInt("latestCounter"), json.getBoolean("reset"), json.getBoolean("hasMore"), events)
        require(page.accountId > 0 && page.latestCounter in 0..32767 && page.cursor in 0..page.latestCounter && (!page.reset || page.items.isEmpty()))
        return page
    }
}

/** Pure validation shared by the polling service and tests. No checkpoint can skip unprocessed events. */
object CardEventDelivery {
    fun process(page: CardEventPage, accountId: Long, previous: CardEventCursor?, reset: () -> Unit, post: (CardUsageEvent) -> Boolean, save: (CardEventCursor) -> Unit): Boolean {
        validate(page, accountId, previous)
        if (page.reset) { reset();save(CardEventCursor(page.cardId, page.cursor));return true }
        page.items.forEach { if (!post(it)) return false;save(CardEventCursor(page.cardId, it.counter)) }
        return true
    }
    fun validate(page: CardEventPage, accountId: Long, previous: CardEventCursor?) {
        if (page.accountId != accountId) throw ApiException(401, "Tài khoản theo dõi thẻ đã thay đổi.")
        if (page.reset) { require(page.items.isEmpty() && !page.hasMore && page.cursor == page.latestCounter);return }
        require(previous != null && page.cardId == previous.cardId)
        var last = previous.counter
        page.items.forEach { require(it.counter > last && it.counter <= page.cursor);last = it.counter }
        require(page.cursor == last && page.hasMore == (page.cursor < page.latestCounter))
    }
}

/** Background readers may use the session, but can never overwrite a newer login or clear its cookie. */
class ReadOnlySessionStorage(private val source: SessionStorage) : SessionStorage {
    override fun read() = source.read()
    override fun write(cookies: List<String>) {}
    override fun clear() {}
}
