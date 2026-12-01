package vn.transport.desktop;
import org.junit.jupiter.api.Test;
import vn.transport.desktop.application.CardTaskQueue;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
class CardTaskQueueTest {
 @Test void reservationCoversWorkflowAndReleasesAfterFailure()throws Exception{try(var q=new CardTaskQueue()){var first=q.reserve("WEB");assertNull(q.reserve("DESKTOP"));assertThrows(ExecutionException.class,()->q.submit(first,()->{throw new IllegalStateException("test");}).get());assertFalse(q.isBusy());var next=q.reserve("DESKTOP");assertEquals(42,q.submit(next,()->42).get());assertFalse(q.isBusy());}}
 @Test void interruptedHttpWaiterCannotReleaseDeviceWhileWorkContinues()throws Exception{
  try(var q=new CardTaskQueue()){var entered=new CountDownLatch(1);var release=new CountDownLatch(1);var interrupted=new CountDownLatch(1);var lease=q.reserve("WEB");var future=q.submit(lease,()->{entered.countDown();release.await();return 42;});assertTrue(entered.await(2,TimeUnit.SECONDS));
   Thread waiter=new Thread(()->{try{future.get();}catch(InterruptedException ex){interrupted.countDown();}catch(ExecutionException ex){throw new RuntimeException(ex);}});waiter.start();waiter.interrupt();assertTrue(interrupted.await(2,TimeUnit.SECONDS));try{assertTrue(q.isBusy());assertNull(q.reserve("DESKTOP"));}finally{release.countDown();}assertEquals(42,future.get(2,TimeUnit.SECONDS));waiter.join(2000);assertFalse(q.isBusy());
  }
 }
 @Test void rejectedSubmissionDoesNotLeaveQueueBusy(){var q=new CardTaskQueue();q.close();var lease=q.reserve("WEB");assertThrows(RejectedExecutionException.class,()->q.submit(lease,()->null));assertFalse(q.isBusy());}
}
