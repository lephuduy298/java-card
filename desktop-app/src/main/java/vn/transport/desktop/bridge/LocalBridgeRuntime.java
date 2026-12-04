package vn.transport.desktop.bridge;

import java.nio.file.Path;
import java.util.Set;
import vn.transport.desktop.application.CardTaskQueue;
import vn.transport.desktop.card.client.CardClient;

/** Owns the bridge independently of which desktop role/tab is visible. */
public final class LocalBridgeRuntime implements AutoCloseable {
 private final int port;private final String backend;private final Path credential,journal;
 private final CardClient card;private final CardTaskQueue queue;private LocalCardBridge bridge;
 public LocalBridgeRuntime(int port,String backend,Path credential,Path journal,CardClient card,CardTaskQueue queue){this.port=port;this.backend=backend;this.credential=credential;this.journal=journal;this.card=card;this.queue=queue;}
 public void start()throws Exception{if(bridge==null)bridge=new LocalCardBridge(port,backend,credential,journal,card,Set.of("http://127.0.0.1:4200","http://localhost:4200"),queue);}
 public int port(){return bridge==null?-1:bridge.port();}
 @Override public void close(){if(bridge!=null){bridge.close();bridge=null;}}
}
