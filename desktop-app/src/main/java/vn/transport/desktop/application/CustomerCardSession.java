package vn.transport.desktop.application;

import java.time.Duration;
import java.util.*;
import java.util.function.LongSupplier;
import vn.transport.desktop.card.client.CardClient;

/** In-memory customer PIN, bound to one card and erased on expiry/end. Never persisted. */
public final class CustomerCardSession implements AutoCloseable {
 private final LongSupplier clock;private final long timeout;
 private char[] secret;private String handle;private long lastActivity,generation;
 private final List<char[]> issued=new ArrayList<>();
 public CustomerCardSession(){this(System::nanoTime,Duration.ofMinutes(2).toNanos());}
 public CustomerCardSession(LongSupplier clock,long timeout){if(timeout<=0)throw new IllegalArgumentException();this.clock=clock;this.timeout=timeout;}
 public synchronized void open(String cardHandle,char[] pin){
  try{MaintenanceService.pin(pin);if(cardHandle==null||!cardHandle.matches("[a-f0-9]{32}"))throw new IllegalArgumentException("Định danh thẻ không hợp lệ.");
   close();secret=pin.clone();handle=cardHandle;lastActivity=clock.getAsLong();
  }finally{Arrays.fill(pin,'\0');}
 }
 public synchronized boolean active(){if(secret!=null&&clock.getAsLong()-lastActivity>=timeout)close();return secret!=null;}
 public synchronized void touch(){if(active())lastActivity=clock.getAsLong();}
 public synchronized char[] copyPin(){char[] copy=active()?secret.clone():new char[0];if(secret!=null)lastActivity=clock.getAsLong();issued.add(copy);return copy;}
 public synchronized Secrets takeIssued(){var copies=new ArrayList<>(issued);issued.clear();return new Secrets(copies);}
 public void requireCard(CardClient card)throws Exception{
  String expected;long version;
  synchronized(this){if(!active())throw new IllegalStateException("Phiên sử dụng đã kết thúc. Vui lòng nhập lại PIN.");expected=handle;version=generation;}
  String actual=card.identity().cardHandle();
  synchronized(this){if(!active()||generation!=version||!expected.equals(actual)){if(generation==version)close();throw new IllegalStateException("Thẻ đã thay đổi. Vui lòng nhập PIN của thẻ đang sử dụng.");}}
 }
 @Override public synchronized void close(){if(secret!=null)Arrays.fill(secret,'\0');secret=null;handle=null;for(char[] pin:issued)Arrays.fill(pin,'\0');issued.clear();generation++;}
 public static final class Secrets implements AutoCloseable {
  private final List<char[]> pins;private Secrets(List<char[]> pins){this.pins=pins;}
  @Override public void close(){for(char[] pin:pins)Arrays.fill(pin,'\0');pins.clear();}
 }
}