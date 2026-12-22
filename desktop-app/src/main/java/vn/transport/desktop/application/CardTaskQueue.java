package vn.transport.desktop.application;
import java.util.concurrent.*;
import java.util.function.Consumer;
/** Reserves a whole workflow, not a single APDU. Shared by JavaFX and loopback HTTP. */
public final class CardTaskQueue implements AutoCloseable {
 private final ExecutorService worker;private final boolean ownsWorker;private volatile Lease current;
 private volatile Consumer<String> listener=owner->{};
 public CardTaskQueue(){this(Executors.newSingleThreadExecutor(),true);}
 public CardTaskQueue(ExecutorService worker){this(worker,false);}
 private CardTaskQueue(ExecutorService worker,boolean ownsWorker){this.worker=worker;this.ownsWorker=ownsWorker;}
 public void onChange(Consumer<String> listener){this.listener=listener;}
 public boolean isBusy(){return current!=null;}
 public synchronized Lease reserve(String owner){if(current!=null)return null;current=new Lease(owner);notifyChange(owner);return current;}
 private void notifyChange(String owner){try{listener.accept(owner);}catch(RuntimeException ignored){}}
 public <T> Future<T> submit(Lease lease,Callable<T> action){
  if(lease==null||current!=lease)throw new IllegalStateException("Cần giữ quyền thao tác thẻ.");
  try{return worker.submit(()->{try{return action.call();}finally{lease.close();}});}catch(RuntimeException ex){lease.close();throw ex;}
 }
 /** Read-only discovery on the same worker, without reserving a workflow or locking UI input.
  * Returns null if a workflow has priority; a workflow reserved during a probe runs after it. */
 public <T> Future<T> probe(Callable<T> action){return worker.submit(()->isBusy()?null:action.call());}
 public final class Lease implements AutoCloseable {
  private final String owner;private boolean released;
  private Lease(String owner){this.owner=owner;}
  public String owner(){return owner;}
  public void close(){synchronized(CardTaskQueue.this){if(released)return;released=true;if(current==this)current=null;notifyChange(null);}}
 }
 @Override public void close(){if(ownsWorker)worker.shutdown();}
}
