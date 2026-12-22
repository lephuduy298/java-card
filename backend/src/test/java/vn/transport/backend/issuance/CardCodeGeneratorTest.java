package vn.transport.backend.issuance;

import java.util.Locale;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CardCodeGeneratorTest {
    @Test void padsSmallNumbersAndExpandsBeyondSixDigits() {
        assertEquals("TC2026000001",CardCodeGenerator.format(2026,1));
        assertEquals("TC2026999999",CardCodeGenerator.format(2026,999999));
        assertEquals("TC20261000000",CardCodeGenerator.format(2026,1000000));
        assertEquals("TC20261000001",CardCodeGenerator.format(2026,1000001));
    }

    @Test void largestCodeFitsExistingCardAndDatabaseLimit() {
        String code=CardCodeGenerator.format(2026,CardCodeGenerator.MAX_NUMBER);
        assertEquals(24,code.length());
        assertTrue(code.matches("[A-Z0-9]{24}"));
        assertThrows(IllegalArgumentException.class,()->CardCodeGenerator.format(2026,CardCodeGenerator.MAX_NUMBER+1));
        assertThrows(IllegalArgumentException.class,()->CardCodeGenerator.format(2026,Long.MAX_VALUE));
    }

    @Test void rejectsInvalidYearsAndSequenceNumbers() {
        assertThrows(IllegalArgumentException.class,()->CardCodeGenerator.format(0,1));
        assertThrows(IllegalArgumentException.class,()->CardCodeGenerator.format(10000,1));
        assertThrows(IllegalArgumentException.class,()->CardCodeGenerator.format(2026,0));
        assertThrows(IllegalArgumentException.class,()->CardCodeGenerator.format(2026,-1));
    }

    @Test void usesAsciiDigitsRegardlessOfServerLocale() {
        Locale original=Locale.getDefault();
        try { Locale.setDefault(Locale.forLanguageTag("ar-EG"));assertEquals("TC2026000001",CardCodeGenerator.format(2026,1)); }
        finally { Locale.setDefault(original); }
    }
}
