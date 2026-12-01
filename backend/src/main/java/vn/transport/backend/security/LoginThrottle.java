package vn.transport.backend.security;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
/** Bounded in-memory limiter for the single-instance W0 deployment; not a distributed lockout. */
@Component
public class LoginThrottle {
    private final int max;
    private final long window;
    private final Map<String, Bucket> buckets = new LinkedHashMap<>();
    private final Clock clock;
    @org.springframework.beans.factory.annotation.Autowired
    public LoginThrottle(@Value("${app.login.max-attempts}") int max, @Value("${app.login.window-seconds}") long window) {
        this(max,window,Clock.systemUTC());
    }
    LoginThrottle(int max, long window, Clock clock) { this.max=max; this.window=window; this.clock=clock; }
    public synchronized boolean allow(String address) {
        long now=clock.instant().getEpochSecond();
        buckets.entrySet().removeIf(e -> e.getValue().start + window <= now);
        if (!buckets.containsKey(address) && buckets.size()>=10000) return false;
        Bucket bucket=buckets.computeIfAbsent(address, k -> new Bucket(now));
        return ++bucket.count <= max;
    }
    private static final class Bucket { final long start; int count; Bucket(long start) { this.start=start; } }
}
