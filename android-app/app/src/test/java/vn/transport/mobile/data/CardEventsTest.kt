package vn.transport.mobile.data

import org.junit.Assert.*
import org.junit.Test
import vn.transport.mobile.notifications.CardNotificationDisplay

class CardEventsTest {
    private fun event(counter: Int, kind: String = "TRIP", status: String = "SUCCESS", amount: Long = 8000, reason: String = "OK") = CardUsageEvent(counter.toLong(), "request-$counter", counter, kind, status, amount, 92000, 1, 2, "WALLET", reason, "2026-12-24T08:00:00Z")
    private fun page(vararg counters: Int) = CardEventPage(42, "own-card", "TC1", counters.lastOrNull() ?: 0, counters.lastOrNull() ?: 0, false, false, counters.map { event(it) })
    @Test fun firstSubscriptionRecordsBaselineAndDoesNotNotifyHistoricalEvents() {
        var saved: CardEventCursor? = null;var posts = 0;var resets = 0
        CardEventDelivery.process(CardEventPage(42,"own-card","TC1",12,12,true,false,emptyList()),42,null,{resets++},{posts++;true},{saved=it})
        assertEquals(0, posts);assertEquals(1, resets);assertEquals(CardEventCursor("own-card",12), saved)
    }
    @Test fun cursorAdvancesOnlyAfterEachSuccessfulNotificationAndFailedDeliveryCanResume() {
        var saved = CardEventCursor("own-card",0);val posted = mutableListOf<Int>()
        val ok = CardEventDelivery.process(page(1,2,3),42,saved,{}, { if(it.counter==2) false else {posted+=it.counter;true} },{saved=it})
        assertFalse(ok);assertEquals(1,saved.counter)
        CardEventDelivery.process(page(2,3),42,saved,{}, {posted+=it.counter;true},{saved=it})
        assertEquals(listOf(1,2,3),posted);assertEquals(3,saved.counter)
    }
    @Test fun duplicateUnorderedAndSkippedPagesCannotAdvanceACheckpoint() {
        val previous=CardEventCursor("own-card",1)
        for (invalid in listOf(page(1),page(3,2),page(2).copy(cursor=3,latestCounter=3),page(2).copy(hasMore=true))) {
            var posts=0;assertThrows(IllegalArgumentException::class.java) { CardEventDelivery.process(invalid,42,previous,{}, {posts++;true},{fail("must not save")}) };assertEquals(0,posts)
        }
    }
    @Test fun aSilentWalletConsentCheckDoesNotBlockOrDuplicateTheLaterPaymentNotification() {
        var saved=CardEventCursor("own-card",1);val posted=mutableListOf<CardUsageEvent>()
        assertTrue(CardEventDelivery.process(CardEventPage(42,"own-card","TC1",1,1,false,false,emptyList()),42,saved,{fail("same card")},{posted+=it;true},{saved=it}))
        assertTrue(posted.isEmpty());assertEquals(1,saved.counter)
        assertTrue(CardEventDelivery.process(page(3),42,saved,{fail("same card")},{posted+=it;true},{saved=it}))
        assertEquals(3,saved.counter);assertEquals(listOf("SUCCESS"),posted.map { it.status });assertTrue(CardNotificationDisplay.text(posted.single()).second.contains("8.000đ"))
        assertTrue(CardEventDelivery.process(CardEventPage(42,"own-card","TC1",3,3,false,false,emptyList()),42,saved,{fail("same card")},{posted+=it;true},{saved=it}));assertEquals(1,posted.size)
    }
    @Test fun anotherAccountCannotDeliverAndCardChangesRequireAnExplicitReset() {
        assertEquals(401,assertThrows(ApiException::class.java) { CardEventDelivery.validate(page(1).copy(accountId=43),42,CardEventCursor("own-card",0)) }.status)
        assertThrows(IllegalArgumentException::class.java) { CardEventDelivery.validate(page(1).copy(cardId="other-card"),42,CardEventCursor("own-card",0)) }
        CardEventDelivery.validate(CardEventPage(42,"new-card","TC2",6,6,true,false,emptyList()),42,CardEventCursor("old-card",10))
    }
    @Test fun backgroundCookieStorageCannotClearOrOverwriteAForegroundSession() {
        var value=listOf("new-session")
        val store=object:SessionStorage {override fun read()=value;override fun write(cookies:List<String>){value=cookies};override fun clear(){value=emptyList()}}
        val reader=ReadOnlySessionStorage(store);reader.clear();reader.write(listOf("old-session"));assertEquals(listOf("new-session"),value)
        store.write(listOf("newer-session"));assertEquals(listOf("newer-session"),reader.read())
    }
    @Test fun messagesDistinguishTopUpWalletPassFreeTripAndRejectedUse() {
        assertTrue(CardNotificationDisplay.text(event(1,"TOP_UP",amount=100000)).second.contains("+100.000đ"))
        assertTrue(CardNotificationDisplay.text(event(2,"RENEW",amount=200000)).second.contains("-200.000đ từ ví"))
        val free=CardNotificationDisplay.text(event(3,amount=0));assertTrue(free.first.contains("thành công"));assertTrue(free.second.contains("Trạm 2"));assertTrue(free.second.contains("0đ"))
        val rejected=CardNotificationDisplay.text(event(4,"RENEW","REJECTED",200000,"INSUFFICIENT"));assertTrue(rejected.first.contains("không thành công"));assertTrue(rejected.second.contains("Số dư không đủ"));assertFalse(rejected.second.contains("-200.000"))
    }
}
