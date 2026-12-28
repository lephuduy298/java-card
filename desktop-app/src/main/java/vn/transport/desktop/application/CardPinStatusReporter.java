package vn.transport.desktop.application;

import java.time.*;
import vn.transport.desktop.model.CardStatus;

/** Called on the card worker. Reporting failures never change the outcome of a card operation. */
public final class CardPinStatusReporter {
    private final Clock clock;
    private String lastKey="",lastAttemptKey="";
    private Instant lastSuccess=Instant.MIN,lastAttempt=Instant.MIN;
    public CardPinStatusReporter() { this(Clock.systemUTC()); }
    public CardPinStatusReporter(Clock clock) { this.clock=clock; }
    public void observe(BackendClient backend,String handle,CardStatus status) {
        if(backend==null||handle==null||status==null||status.lifecycle()==0)return;
        String key=backend.base()+":"+backend.terminalId()+":"+handle+":"+status.lifecycle()+":"+status.tries();
        Instant now=clock.instant();
        if(key.equals(lastKey)&&now.isBefore(lastSuccess.plusSeconds(30))
            ||key.equals(lastAttemptKey)&&now.isBefore(lastAttempt.plusSeconds(5)))return;
        lastAttemptKey=key;lastAttempt=now;
        try{backend.observePinStatus(handle,status);lastKey=key;lastSuccess=now;}
        catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
        catch(Exception ignored){/* Keep the last confirmed observation and retry without resubmitting a card command. */}
    }
}
