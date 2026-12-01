package vn.transport.desktop.bridge;
import com.sun.net.httpserver.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.net.*;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;

import vn.transport.desktop.application.*;
import vn.transport.desktop.persistence.IssuanceJournal;
import vn.transport.desktop.card.client.*;

/** Loopback-only issuance API. Pairing and scoped backend delegation are both mandatory. */
public final class LocalCardBridge implements AutoCloseable {
 private final HttpServer server;private final ExecutorService workers=Executors.newFixedThreadPool(4);
 private final CardTaskQueue queue;private final boolean ownsQueue;private final CardClient card;private final Path credentials,journalFile;
 private final String backend,token,terminal;private final Set<String> origins;
 private final ObjectMapper json=new ObjectMapper().registerModule(new JavaTimeModule()).enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
 public record Write(UUID issuanceId,String grant,String reader,char[] pin,String mode) { }
 public LocalCardBridge(int port,String backend,Path credentials,Path journalFile,CardClient card,String pairingToken,Set<String> origins)throws Exception {
  this(port,backend,credentials,journalFile,card,pairingToken,origins,new CardTaskQueue(),true);
 }
 public LocalCardBridge(int port,String backend,Path credentials,Path journalFile,CardClient card,String pairingToken,Set<String> origins,CardTaskQueue queue)throws Exception {
  this(port,backend,credentials,journalFile,card,pairingToken,origins,queue,false);
 }
 private LocalCardBridge(int port,String backend,Path credentials,Path journalFile,CardClient card,String pairingToken,Set<String> origins,CardTaskQueue queue,boolean ownsQueue)throws Exception {
  if(pairingToken==null||!pairingToken.matches("[a-f0-9]{64}")||origins.isEmpty())throw new IllegalArgumentException("Cấu hình kết nối không hợp lệ.");
  this.backend=backend;this.credentials=credentials;this.journalFile=journalFile;this.card=card;token=pairingToken;this.origins=Set.copyOf(origins);this.queue=queue;this.ownsQueue=ownsQueue;
  terminal=new BackendClient(backend,credentials).terminalId();
  server=HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),port),0);server.setExecutor(workers);server.createContext("/",this::handle);server.start();
 }
 public int port(){return server.getAddress().getPort();}
 private void handle(HttpExchange x)throws IOException {
  Write request=null;byte[] input=null;
  try {
   String host=x.getRequestHeaders().getFirst("Host"),origin=x.getRequestHeaders().getFirst("Origin");
   if(!Set.of("127.0.0.1:"+port(),"localhost:"+port()).contains(Objects.toString(host,""))||!origins.contains(Objects.toString(origin,""))){reply(x,403,Map.of("message","Nguồn kết nối không được cho phép."));return;}
   x.getResponseHeaders().set("Access-Control-Allow-Origin",origin);x.getResponseHeaders().set("Vary","Origin");
   String path=x.getRequestURI().getPath();if(x.getRequestURI().getRawQuery()!=null||!Set.of("/bridge/status","/bridge/issue").contains(path)){reply(x,404,Map.of("message","Không có chức năng này."));return;}
   if(x.getRequestMethod().equals("OPTIONS")) {
    String requested=x.getRequestHeaders().getFirst("Access-Control-Request-Method");if(!Set.of("GET","POST").contains(Objects.toString(requested,""))){reply(x,403,Map.of("message","Phương thức không được phép."));return;}
    String headers=Objects.toString(x.getRequestHeaders().getFirst("Access-Control-Request-Headers"),"").toLowerCase(Locale.ROOT);
    for(String h:headers.split(","))if(!h.isBlank()&&!Set.of("authorization","content-type").contains(h.trim())){reply(x,403,Map.of("message","Header không được phép."));return;}
    x.getResponseHeaders().set("Access-Control-Allow-Methods","GET, POST");x.getResponseHeaders().set("Access-Control-Allow-Headers","Authorization, Content-Type");x.getResponseHeaders().set("Access-Control-Allow-Private-Network","true");reply(x,204,null);return;
   }
   String supplied=x.getRequestHeaders().getFirst("Authorization");
   if(supplied==null||!MessageDigest.isEqual(("Bearer "+token).getBytes(StandardCharsets.US_ASCII),supplied.getBytes(StandardCharsets.US_ASCII))){reply(x,401,Map.of("message","Mã kết nối không đúng hoặc dịch vụ đã khởi động lại."));return;}
   if(path.equals("/bridge/status")&&x.getRequestMethod().equals("GET")) {
    var lease=queue.reserve("WEB_STATUS");
    if(lease==null){reply(x,200,Map.of("terminalId",terminal,"backend",backend,"busy",true,"readers",List.of()));return;}
    var readers=await(queue.submit(lease,card::readers));
    reply(x,200,Map.of("terminalId",terminal,"backend",backend,"busy",false,"readers",readers));return;
   }
   if(!path.equals("/bridge/issue")||!x.getRequestMethod().equals("POST")){reply(x,405,Map.of("message","Phương thức không được phép."));return;}
   if(!Objects.toString(x.getRequestHeaders().getFirst("Content-Type"),"").toLowerCase(Locale.ROOT).startsWith("application/json")){reply(x,415,Map.of("message","Cần dữ liệu JSON."));return;}
   input=x.getRequestBody().readNBytes(4097);if(input.length>4096){reply(x,413,Map.of("message","Yêu cầu quá lớn."));return;}
   try{request=json.readValue(input,Write.class);validate(request);}catch(Exception ex){reply(x,400,Map.of("message","Kiểm tra mã phiếu, đầu đọc và PIN 6 chữ số."));return;}
   var lease=queue.reserve("WEB");if(lease==null){reply(x,409,Map.of("message","Đầu đọc đang xử lý. Chờ thao tác hiện tại kết thúc."));return;}
   Write task=new Write(request.issuanceId(),request.grant(),request.reader(),request.pin().clone(),request.mode());
   Future<Map<String,Object>> future;
   try{future=queue.submit(lease,()->{try{return writeCard(task);}finally{Arrays.fill(task.pin(),'\0');try{card.disconnect();}catch(Exception ignored){}}});}
   catch(RuntimeException ex){Arrays.fill(task.pin(),'\0');throw ex;}
   reply(x,200,await(future));
  }catch(BackendClient.Failure e){reply(x,e.status()>=500?502:e.status(),Map.of("message",e.getMessage(),"needsReconcile",true));}
   catch(CardError e){reply(x,409,Map.of("message",e.getMessage(),"needsReconcile",true));}
   catch(IllegalStateException e){reply(x,409,Map.of("message",e.getMessage(),"needsReconcile",true));}
   catch(Exception e){reply(x,500,Map.of("message","Không hoàn tất ghi thẻ. Giữ thẻ gốc và đối chiếu; không phát hành lại.","needsReconcile",true));}
  finally {
   if(request!=null&&request.pin()!=null)Arrays.fill(request.pin(),'\0');if(input!=null)Arrays.fill(input,(byte)0);
   x.close();
  }
 }
 private <T> T await(Future<T> future)throws Exception {
  try{return future.get();}catch(ExecutionException ex){if(ex.getCause() instanceof Exception cause)throw cause;throw new IllegalStateException("Không xử lý được yêu cầu thẻ.");}
 }
 private Map<String,Object> writeCard(Write request)throws Exception {
   if(!card.readers().contains(request.reader()))throw new IllegalStateException("Đầu đọc đã thay đổi; tìm lại đầu đọc.");
   BackendClient api=new BackendClient(backend,credentials);Issuance expected=api.authorizeBridge(request.grant(),request.issuanceId());
   try(var journal=new IssuanceJournal(journalFile)) {
    card.connect(request.reader());Issuance result;
    if(request.mode().equals("RECOVER")) {
     var pending=journal.pending();
     if(pending==null) {
      if(!expected.status().equals("CONFIRMED")) {
       if(expected.status().equals("ISSUING")&&card.getStatus().lifecycle()==0){return Map.of("id",expected.id(),"cardCode",expected.cardCode(),"status","ISSUING","message","Chưa có thao tác ghi trong journal và thẻ đang trống. Kiểm tra đúng phiếu rồi chọn Tiếp tục phát hành.");}
       throw new IllegalStateException("Thiếu journal hoặc kết quả chưa rõ. Giữ thẻ gốc để đối chiếu, không ghi thẻ khác.");
      }
      var identity=card.identity();if(!identity.cardHandle().equals(expected.cardHandle())||!identity.issuanceId().equals(expected.id()))throw new IllegalStateException("Không phải thẻ của phiếu; không gửi PIN.");
      if(expected.photoOperationId()!=null&&!api.operation(expected.photoOperationId()).status().equals("CONFIRMED")){return Map.of("id",expected.id(),"cardCode",expected.cardCode(),"status","ISSUING","message","Hồ sơ đã xác nhận, ảnh còn chờ. Kiểm tra đúng thẻ rồi chọn Tiếp tục phát hành.");}
      return Map.of("id",expected.id(),"cardCode",expected.cardCode(),"status","CONFIRMED","message","Phiếu đã hoàn tất trước đó; không ghi lại thẻ.");
     }
     if(!pending.actor().equals(api.actor())||!pending.server().equals(api.base()))throw new IllegalStateException("Phiếu chờ thuộc nhân viên/backend khác.");
     if(pending.requestId().equals(expected.clientRequestId())&&pending.digest().equals("ISSUE:WEB:"+expected.id()))result=new IssuanceService(card,api,journal).recover(request.pin().clone());
     else if(expected.photoOperationId()!=null&&pending.requestId().equals(expected.photoOperationId())){new MaintenanceService(card,api,journal).recover(request.pin().clone());result=api.previewIssuance(expected.id());}
     else throw new IllegalStateException("Có phiếu chờ khác trên máy; không thực hiện phiếu này.");
    }else result=new IssuanceService(card,api,journal).issueRequest(request.issuanceId(),request.pin().clone());
    return Map.of("id",result.id(),"cardCode",result.cardCode(),"status",result.status(),"message",result.status().equals("CONFIRMED")?"Đã phát hành và hoàn tất ghi thẻ.":"Chưa ghi xong; nhập lại PIN và chọn Tiếp tục phát hành khi đã xác định chưa ghi.");
   }
 }
 private void validate(Write r){if(r.issuanceId()==null||r.grant()==null||!r.grant().matches("[a-f0-9]{64}")||r.reader()==null||r.reader().isBlank()||r.reader().length()>256||!Set.of("ISSUE","RECOVER").contains(Objects.toString(r.mode(),"")))throw new IllegalArgumentException();MaintenanceService.pin(r.pin()==null?new char[0]:r.pin());}
 private void reply(HttpExchange x,int status,Object body)throws IOException {x.getResponseHeaders().set("Cache-Control","no-store");x.getResponseHeaders().set("X-Content-Type-Options","nosniff");if(status==204){x.sendResponseHeaders(204,-1);return;}byte[] bytes=json.writeValueAsBytes(body);x.getResponseHeaders().set("Content-Type","application/json;charset=UTF-8");x.sendResponseHeaders(status,bytes.length);x.getResponseBody().write(bytes);}
 @Override public void close(){server.stop(0);workers.shutdownNow();if(ownsQueue)queue.close();}
}
