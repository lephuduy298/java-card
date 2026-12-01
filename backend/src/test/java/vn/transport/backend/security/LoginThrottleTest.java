package vn.transport.backend.security;
import org.junit.jupiter.api.Test;
import java.time.*;
import static org.junit.jupiter.api.Assertions.*;
class LoginThrottleTest {
    @Test void differentIpsHaveSeparateLimitsAndWindowExpires() {
        MutableClock clock=new MutableClock(); LoginThrottle throttle=new LoginThrottle(2,300,clock);
        assertTrue(throttle.allow("127.0.0.1")); assertTrue(throttle.allow("127.0.0.1")); assertFalse(throttle.allow("127.0.0.1"));
        assertTrue(throttle.allow("127.0.0.2"));
        clock.now=Instant.ofEpochSecond(301); assertTrue(throttle.allow("127.0.0.1"));
    }
    private static final class MutableClock extends Clock {
        Instant now=Instant.EPOCH;
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return this; }
        public Instant instant() { return now; }
    }
}
