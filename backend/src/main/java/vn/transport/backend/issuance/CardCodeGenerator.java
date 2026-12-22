package vn.transport.backend.issuance;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Allocates a public card code in the same transaction as its issuance request. */
@Service
public class CardCodeGenerator {
    static final long MAX_NUMBER=999_999_999_999_999_999L; // TC + 4-digit year + 18 digits = 24 bytes.
    private static final ZoneId BUSINESS_ZONE=ZoneId.of("Asia/Ho_Chi_Minh");
    private final JdbcTemplate jdbc;
    private final Clock clock;

    @Autowired public CardCodeGenerator(JdbcTemplate jdbc) { this(jdbc,Clock.systemUTC()); }
    CardCodeGenerator(JdbcTemplate jdbc,Clock clock) { this.jdbc=jdbc;this.clock=clock; }

    @Transactional(propagation=Propagation.MANDATORY)
    public String nextCode() {
        int year=LocalDate.now(clock.withZone(BUSINESS_ZONE)).getYear();
        // The upsert locks this year's row, including when several counters create it together.
        jdbc.update("INSERT INTO card_code_sequences(code_year,last_number) VALUES(?,0) ON DUPLICATE KEY UPDATE last_number=last_number",year);
        long last=jdbc.queryForObject("SELECT last_number FROM card_code_sequences WHERE code_year=? FOR UPDATE",Long.class,year);
        if(last>=MAX_NUMBER)throw new IssuanceFailure(503,"CARD_CODE_EXHAUSTED","Đã hết dải mã thẻ của năm cấp mã.");
        long next=last+1;
        jdbc.update("UPDATE card_code_sequences SET last_number=? WHERE code_year=?",next,year);
        return format(year,next);
    }

    static String format(int year,long number) {
        if(year<1||year>9999||number<1||number>MAX_NUMBER)throw new IllegalArgumentException("Năm hoặc số thứ tự mã thẻ không hợp lệ.");
        // Width 6 is a minimum: 999999 is followed by 1000000, never truncated or wrapped.
        return String.format(Locale.ROOT,"TC%04d%06d",year,number);
    }
}
