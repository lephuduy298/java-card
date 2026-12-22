package vn.transport.desktop;
import org.junit.jupiter.api.Test;
import vn.transport.desktop.application.CardTaskQueue;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
class CardTaskQueueTest {
 @Test void probeKeepsInputAvailableAndSerializesTheNextWorkflow()throws Exception{
  try(var q=new CardTaskQueue()){
   var entered=new CountDownLatch(1);var release=new CountDownLatch(1);var workflowEntered=new CountDownLatch(1);
   var notifications=new java.util.concurrent.CopyOnWriteArrayList<String>();q.onChange(owner->notifications.add(String.valueOf(owner)));
   var probe=q.probe(()->{entered.countDown();release.await();return 7;});
   try{
    assertTrue(entered.await(2,TimeUnit.SECONDS));assertFalse(q.isBusy());assertTrue(notifications.isEmpty());
    var lease=q.reserve("DESKTOP");assertNotNull(lease);
    var workflow=q.submit(lease,()->{workflowEntered.countDown();return 42;});
    assertFalse(workflowEntered.await(100,TimeUnit.MILLISECONDS));release.countDown();
    assertEquals(7,probe.get(2,TimeUnit.SECONDS));assertEquals(42,workflow.get(2,TimeUnit.SECONDS));
    assertEquals(java.util.List.of("DESKTOP","null"),notifications);assertFalse(q.isBusy());
   }finally{release.countDown();}
  }
 }
 @Test void probeYieldsToAnAlreadyReservedWorkflow()throws Exception{
  try(var q=new CardTaskQueue()){
   var lease=q.reserve("WEB");var invoked=new java.util.concurrent.atomic.AtomicBoolean();
   try{assertNull(q.probe(()->{invoked.set(true);return 7;}).get(2,TimeUnit.SECONDS));assertFalse(invoked.get());assertTrue(q.isBusy());}
   finally{lease.close();}
  }
 }
 @Test void failedProbeDoesNotLeaveWorkflowLocked()throws Exception{
  try(var q=new CardTaskQueue()){
   assertThrows(ExecutionException.class,()->q.probe(()->{throw new IllegalStateException("probe");}).get(2,TimeUnit.SECONDS));
   assertFalse(q.isBusy());var lease=q.reserve("WEB");assertNotNull(lease);lease.close();
  }
 }
 @Test void reservationCoversWorkflowAndReleasesAfterFailure()throws Exception{try(var q=new CardTaskQueue()){var first=q.reserve("WEB");assertNull(q.reserve("DESKTOP"));assertThrows(ExecutionException.class,()->q.submit(first,()->{throw new IllegalStateException("test");}).get());assertFalse(q.isBusy());var next=q.reserve("DESKTOP");assertEquals(42,q.submit(next,()->42).get());assertFalse(q.isBusy());}}
 @Test void interruptedHttpWaiterCannotReleaseDeviceWhileWorkContinues()throws Exception{
  try(var q=new CardTaskQueue()){var entered=new CountDownLatch(1);var release=new CountDownLatch(1);var interrupted=new CountDownLatch(1);var lease=q.reserve("WEB");var future=q.submit(lease,()->{entered.countDown();release.await();return 42;});assertTrue(entered.await(2,TimeUnit.SECONDS));
   Thread waiter=new Thread(()->{try{future.get();}catch(InterruptedException ex){interrupted.countDown();}catch(ExecutionException ex){throw new RuntimeException(ex);}});waiter.start();waiter.interrupt();assertTrue(interrupted.await(2,TimeUnit.SECONDS));try{assertTrue(q.isBusy());assertNull(q.reserve("DESKTOP"));}finally{release.countDown();}assertEquals(42,future.get(2,TimeUnit.SECONDS));waiter.join(2000);assertFalse(q.isBusy());
  }
 }
 @Test void rejectedSubmissionDoesNotLeaveQueueBusy(){var q=new CardTaskQueue();q.close();var lease=q.reserve("WEB");assertThrows(RejectedExecutionException.class,()->q.submit(lease,()->null));assertFalse(q.isBusy());}
}
