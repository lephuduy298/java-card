package vn.transport.backend.issuance;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.concurrent.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest @ActiveProfiles("test") @Transactional
class CardCodeSequenceIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;

    @BeforeEach void testDatabaseOnly() {
        assertEquals("transport_admin_test",jdbc.queryForObject("SELECT DATABASE()",String.class));
    }

    private CardCodeGenerator at(String instant) {
        return new CardCodeGenerator(jdbc,Clock.fixed(Instant.parse(instant),ZoneOffset.UTC));
    }

    @Test void newYearStartsAtOneUsingVietnamMidnightRatherThanServerTimezone() {
        jdbc.update("DELETE FROM card_code_sequences WHERE code_year IN (2090,2091)");
        var before=at("2090-12-31T16:59:59Z");
        assertEquals("TC2090000001",before.nextCode());
        assertEquals("TC2090000002",before.nextCode());
        assertEquals("TC2091000001",at("2090-12-31T17:00:00Z").nextCode());
        assertEquals("TC2090000003",before.nextCode());
    }

    @Test void databaseCounterCrossesOneMillionWithoutWrapping() {
        jdbc.update("DELETE FROM card_code_sequences WHERE code_year=2092");
        jdbc.update("INSERT INTO card_code_sequences(code_year,last_number) VALUES(2092,999999)");
        var generator=at("2092-06-15T00:00:00Z");
        assertEquals("TC20921000000",generator.nextCode());
        assertEquals("TC20921000001",generator.nextCode());
        assertEquals(1000001L,jdbc.queryForObject("SELECT last_number FROM card_code_sequences WHERE code_year=2092",Long.class));
    }

    @Test void exhaustionCannotOverflowOrProduceAnOversizedCardCode() {
        jdbc.update("DELETE FROM card_code_sequences WHERE code_year=2093");
        jdbc.update("INSERT INTO card_code_sequences(code_year,last_number) VALUES(2093,?)",CardCodeGenerator.MAX_NUMBER);
        var error=assertThrows(IssuanceFailure.class,()->at("2093-06-15T00:00:00Z").nextCode());
        assertEquals("CARD_CODE_EXHAUSTED",error.code);
        assertEquals(CardCodeGenerator.MAX_NUMBER,jdbc.queryForObject("SELECT last_number FROM card_code_sequences WHERE code_year=2093",Long.class));
    }

    @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void concurrentAllocationsAndRecreatedGeneratorUseOnePersistentSequence() throws Exception {
        // Dedicated test year; never reset a counter belonging to an existing test run.
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM card_code_sequences WHERE code_year=2198",Integer.class));
        try(var pool=Executors.newFixedThreadPool(4)) {
            var start=new CountDownLatch(1);
            var futures=new ArrayList<Future<String>>();
            for(int i=0;i<24;i++)futures.add(pool.submit(()->{
                assertTrue(start.await(5,TimeUnit.SECONDS));
                return new TransactionTemplate(transactions).execute(tx->at("2198-06-15T00:00:00Z").nextCode());
            }));
            start.countDown();
            var actual=new HashSet<String>();
            for(var future:futures)assertTrue(actual.add(future.get(15,TimeUnit.SECONDS)),"Each allocation is unique");
            var expected=new HashSet<String>();
            for(int i=1;i<=24;i++)expected.add(CardCodeGenerator.format(2198,i));
            assertEquals(expected,actual);
            assertEquals("TC2198000025",new TransactionTemplate(transactions).execute(tx->at("2198-06-15T00:00:00Z").nextCode()));
        } finally { jdbc.update("DELETE FROM card_code_sequences WHERE code_year=2198"); }
    }
}
