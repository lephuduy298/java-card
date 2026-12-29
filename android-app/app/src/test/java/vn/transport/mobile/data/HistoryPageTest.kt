package vn.transport.mobile.data

import org.junit.Assert.*
import org.junit.Test

class HistoryPageTest {
    private fun transaction(id: String, kind: String = "TRIP", status: String = "SUCCESS") =
        Transaction(id, kind, status, 8000, 16000, 8000, "2026-12-29T08:00:00Z", null, "WALLET", 1, 2)
    private fun page(number: Int, vararg items: Transaction) = HistoryPage(items.toList(), 6, number, 2, true)

    @Test fun pagesAppendInOrderAndTheServerPageDeterminesWhenToStop() {
        val first = page(0, transaction("1"), transaction("2"))
        val second = first.append(page(1, transaction("3"), transaction("4")))
        assertEquals(listOf("1", "2", "3", "4"), second.items.map { it.id });assertTrue(second.hasNext)
        val last = second.append(page(2, transaction("5"), transaction("6")))
        assertEquals(6, last.items.size);assertEquals(2, last.page);assertFalse(last.hasNext)
        assertEquals(2, first.items.size)
    }
    @Test fun overlappingPagesDoNotDuplicateRowsAndCanUpdateTheirStatus() {
        val first = page(0, transaction("1"), transaction("2", status = "PENDING"))
        val result = first.append(page(1, transaction("2"), transaction("3")))
        assertEquals(listOf("1", "2", "3"), result.items.map { it.id });assertEquals("SUCCESS", result.items[1].status)
    }
    @Test fun differentTransactionKindsCanShareARequestId() {
        val result = page(0, transaction("same", "TRIP")).append(page(1, transaction("same", "TOP_UP")))
        assertEquals(2, result.items.size)
    }
    @Test fun wrongPagesAreRejectedWithoutChangingTheLoadedList() {
        val first = page(0, transaction("1"))
        assertThrows(IllegalArgumentException::class.java) { first.append(page(0, transaction("2"))) }
        assertThrows(IllegalArgumentException::class.java) { first.append(page(2, transaction("2"))) }
        assertThrows(IllegalArgumentException::class.java) { first.append(page(1).copy(size = 20)) }
        assertEquals(listOf("1"), first.items.map { it.id });assertEquals(0, first.page)
    }
    @Test fun removingTheCardLinkClearsThePreviouslyLoadedTransactions() {
        val result = page(0, transaction("1")).append(HistoryPage(emptyList(), 0, 1, 2, false))
        assertTrue(result.items.isEmpty());assertFalse(result.cardLinked);assertFalse(result.hasNext)
    }
}
