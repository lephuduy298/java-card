package vn.transport.desktop.bridge;
import com.sun.net.httpserver.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.net.*;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;

import java.util.*;
import java.util.concurrent.*;

import vn.transport.desktop.application.*;
import vn.transport.desktop.persistence.IssuanceJournal;
import vn.transport.desktop.card.client.*;

/** Same-machine demo API. Exact Origin/Host and scoped backend delegation are mandatory. */
public final class LocalCardBridge implements AutoCloseable {
 private final HttpServer server;private final ExecutorService workers=Executors.newFixedThreadPool(4);
 private final CardActionBridge actions;private final CardTaskQueue queue;private final boolean ownsQueue;private final CardClient card;private final Path journalFile;private final BackendClient.TerminalCredential credentialSnapshot;
 private final String backend,terminal;private final Set<String> origins;
 private final ObjectMapper json=new ObjectMapper().registerModule(new JavaTimeModule()).disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
 public record Write(UUID issuanceId,String grant,String reader,char[] pin,String mode) { }
  public record TopUp(UUID requestId,String grant,String reader,String cardHandle,int amount,String mode) { }
 private static final class TopUpFailure extends Exception{final boolean safeToSubmit;TopUpFailure(String message,boolean safe){super(message);safeToSubmit=safe;}}
 public LocalCardBridge(int port,String backend,Path credentials,Path journalFile,CardClient card,Set<String> origins)throws Exception {
  this(port,backend,credentials,journalFile,card,origins,new CardTaskQueue(),true);
 }
 public LocalCardBridge(int port,String backend,Path credentials,Path journalFile,CardClient card,Set<String> origins,CardTaskQueue queue)throws Exception {
  this(port,backend,credentials,journalFile,card,origins,queue,false);
 }
 private LocalCardBridge(int port,String backend,Path credentials,Path journalFile,CardClient card,Set<String> origins,CardTaskQueue queue,boolean ownsQueue)throws Exception {
  if(origins.isEmpty())throw new IllegalArgumentException("Cấu hình kết nối không hợp lệ.");
  this.backend=backend;this.credentialSnapshot=BackendClient.readCredential(credentials);this.journalFile=journalFile;this.card=card;this.origins=Set.copyOf(origins);this.queue=queue;this.ownsQueue=ownsQueue;
  terminal=new BackendClient(backend,credentialSnapshot).terminalId();actions=new CardActionBridge(card,backend,credentialSnapshot,journalFile);
  server=HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),port),0);server.setExecutor(workers);server.createContext("/",this::handle);server.start();
 }
 public int port(){return server.getAddress().getPort();}
 private void handle(HttpExchange x)throws IOException {
  Write request=null;TopUp topUp=null;CardActionBridge.Request action=null;byte[] input=null;
  try {
   String host=x.getRequestHeaders().getFirst("Host"),origin=x.getRequestHeaders().getFirst("Origin");
   if(!Set.of("127.0.0.1:"+port(),"localhost:"+port()).contains(Objects.toString(host,""))||!origins.contains(Objects.toString(origin,""))){reply(x,403,Map.of("message","Nguồn kết nối không được cho phép."));return;}
   x.getResponseHeaders().set("Access-Control-Allow-Origin",origin);x.getResponseHeaders().set("Vary","Origin");
   String path=x.getRequestURI().getPath();if(x.getRequestURI().getRawQuery()!=null||!Set.of("/bridge/status","/bridge/issue","/bridge/top-up","/bridge/card-action").contains(path)){reply(x,404,Map.of("message","Không có chức năng này."));return;}
   if(x.getRequestMethod().equals("OPTIONS")) {
    String requested=x.getRequestHeaders().getFirst("Access-Control-Request-Method");if(!Set.of("GET","POST").contains(Objects.toString(requested,""))){reply(x,403,Map.of("message","Phương thức không được phép."));return;}
    String headers=Objects.toString(x.getRequestHeaders().getFirst("Access-Control-Request-Headers"),"").toLowerCase(Locale.ROOT);
    for(String h:headers.split(","))if(!h.isBlank()&&!Set.of("authorization","content-type").contains(h.trim())){reply(x,403,Map.of("message","Header không được phép."));return;}
    x.getResponseHeaders().set("Access-Control-Allow-Methods","GET, POST");x.getResponseHeaders().set("Access-Control-Allow-Headers","Authorization, Content-Type");x.getResponseHeaders().set("Access-Control-Allow-Private-Network","true");reply(x,204,null);return;
   }
   if(path.equals("/bridge/status")&&x.getRequestMethod().equals("GET")) {
    if(queue.isBusy()){reply(x,200,Map.of("terminalId",terminal,"backend",backend,"busy",true,"readers",List.of()));return;}
    var result=await(queue.probe(()->{Map<String,Object> st=new LinkedHashMap<>(Map.of("terminalId",terminal,"backend",backend,"busy",false));try{st.put("readers",card.readers());}catch(CardError e){st.put("readers",List.of());st.put("readerError","PC/SC chưa sẵn sàng. Vẫn có thể gửi lại kết quả đã lưu.");}return st;}));
    reply(x,200,result==null?Map.of("terminalId",terminal,"backend",backend,"busy",true,"readers",List.of()):result);return;
   }
   if(!Set.of("/bridge/issue","/bridge/top-up","/bridge/card-action").contains(path)||!x.getRequestMethod().equals("POST")){reply(x,405,Map.of("message","Phương thức không được phép."));return;}
   if(!Objects.toString(x.getRequestHeaders().getFirst("Content-Type"),"").toLowerCase(Locale.ROOT).startsWith("application/json")){reply(x,415,Map.of("message","Cần dữ liệu JSON."));return;}
   input=x.getRequestBody().readNBytes(4097);if(input.length>4096){reply(x,413,Map.of("message","Yêu cầu quá lớn."));return;}
   if(path.equals("/bridge/card-action")){
    try{action=json.readValue(input,CardActionBridge.Request.class);CardActionBridge.validate(action);}catch(Exception ex){reply(x,400,Map.of("message","Kiểm tra thẻ, đầu đọc và PIN 6 chữ số.","safeToSubmit",true));return;}
    var lease=queue.reserve("WEB");if(lease==null){reply(x,409,Map.of("message","Đầu đọc đang bận. Vui lòng chờ.","safeToSubmit",!action.mode().equals("RECOVER")));return;}
    var task=new CardActionBridge.Request(action.requestId(),action.grant(),action.reader(),action.cardHandle(),action.mode(),action.previewId(),action.pin().clone(),action.newPin().clone());
    try{reply(x,200,await(queue.submit(lease,()->{try{return actions.execute(task);}finally{Arrays.fill(task.pin(),'\0');Arrays.fill(task.newPin(),'\0');try{card.disconnect();}catch(Exception ignored){}}})));}
    catch(RuntimeException ex){Arrays.fill(task.pin(),'\0');Arrays.fill(task.newPin(),'\0');lease.close();throw ex;}return;
   }
   if(path.equals("/bridge/top-up")){
    try{topUp=json.readValue(input,TopUp.class);if(topUp.requestId()==null||topUp.grant()==null||!topUp.grant().matches("[a-f0-9]{64}")||topUp.cardHandle()==null||!topUp.cardHandle().matches("[a-f0-9]{32}")||topUp.amount()<1||topUp.amount()>5_000_000||topUp.reader()==null||topUp.mode()!=null&&topUp.mode().equals("SUBMIT")&&topUp.reader().isBlank()||topUp.reader().length()>256||!Set.of("SUBMIT","RECOVER").contains(Objects.toString(topUp.mode(),"")))throw new IllegalArgumentException();}
    catch(Exception ex){reply(x,400,Map.of("message","Kiểm tra mã giao dịch, số tiền và đầu đọc.","safeToSubmit",true));return;}
    var lease=queue.reserve("WEB");if(lease==null){reply(x,409,Map.of("message","Đầu đọc đang xử lý. Vui lòng chờ.","needsReconcile",true,"safeToSubmit",topUp.mode().equals("SUBMIT")));return;}
    TopUp task=new TopUp(topUp.requestId(),topUp.grant(),topUp.reader(),topUp.cardHandle(),topUp.amount(),topUp.mode());
    try{reply(x,200,await(queue.submit(lease,()->{try{return topUpCard(task);}finally{try{card.disconnect();}catch(Exception ignored){}}})));}
    catch(RuntimeException ex){lease.close();throw ex;}return;
   }
   try{request=json.readValue(input,Write.class);validate(request);}catch(Exception ex){reply(x,400,Map.of("message","Kiểm tra mã phiếu, đầu đọc và PIN 6 chữ số."));return;}
   var lease=queue.reserve("WEB");if(lease==null){reply(x,409,Map.of("message","Đầu đọc đang xử lý. Chờ thao tác hiện tại kết thúc."));return;}
   Write task=new Write(request.issuanceId(),request.grant(),request.reader(),request.pin()==null?new char[0]:request.pin().clone(),request.mode());
   Future<Map<String,Object>> future;
   try{future=queue.submit(lease,()->{try{return writeCard(task);}finally{Arrays.fill(task.pin(),'\0');try{card.disconnect();}catch(Exception ignored){}}});}
   catch(RuntimeException ex){Arrays.fill(task.pin(),'\0');throw ex;}
   reply(x,200,await(future));
  }catch(CardActionBridge.Failure e){reply(x,409,Map.of("message",Objects.toString(e.getMessage(),"Không hoàn tất thao tác thẻ."),"needsReconcile",!e.safeToSubmit,"safeToSubmit",e.safeToSubmit));}catch(TopUpFailure e){reply(x,409,Map.of("message",e.getMessage(),"needsReconcile",!e.safeToSubmit,"safeToSubmit",e.safeToSubmit));}
   catch(BackendClient.Failure e){reply(x,e.status()>=500?502:e.status(),Map.of("message",e.getMessage(),"needsReconcile",true));}
   catch(CardError e){reply(x,409,Map.of("message",e.getMessage(),"needsReconcile",true));}
   catch(IllegalStateException e){reply(x,409,Map.of("message",e.getMessage(),"needsReconcile",true));}
   catch(Exception e){reply(x,500,Map.of("message","Không hoàn tất ghi thẻ. Giữ thẻ gốc và đối chiếu; không phát hành lại.","needsReconcile",true));}
  finally {
   if(action!=null){if(action.pin()!=null)Arrays.fill(action.pin(),'\0');if(action.newPin()!=null)Arrays.fill(action.newPin(),'\0');}if(request!=null&&request.pin()!=null)Arrays.fill(request.pin(),'\0');if(input!=null)Arrays.fill(input,(byte)0);
   x.close();
  }
 }
 private <T> T await(Future<T> future)throws Exception {
  try{return future.get();}catch(ExecutionException ex){if(ex.getCause() instanceof Exception cause)throw cause;throw new IllegalStateException("Không xử lý được yêu cầu thẻ.");}
 }
 private Map<String,Object> topUpCard(TopUp r)throws Exception{
  BackendClient api=new BackendClient(backend,credentialSnapshot);BackendClient.TopUpBridgeAuthorization auth;
  try{auth=api.authorizeTopUpBridge(r.grant(),r.requestId());if(!r.cardHandle().equals(auth.cardHandle())||r.amount()!=auth.amount())throw new IllegalStateException("Quyền nạp không khớp thẻ/số tiền.");}
  catch(Exception e){throw new TopUpFailure(e.getMessage(),r.mode().equals("SUBMIT"));}
  try(var journal=new IssuanceJournal(journalFile)){
   journal.retireUnwrittenWebIssuance();
   journal.prepareFor(r.requestId(),api.base(),api.actor(),api.terminalId());
   try{
   var p=journal.pending();if(p!=null&&!p.requestId().equals(r.requestId()))throw new IllegalStateException("Có thao tác khác đang chờ trên máy.");
   var local=journal.topUp(r.requestId());boolean httpOnly=local!=null&&local.receipt()!=null;
   if(p==null){try{var old=api.topUp(r.requestId());if(Set.of("SUCCESS","REJECTED").contains(old.status()))httpOnly=true;}catch(BackendClient.Failure e){if(e.status()!=404)throw e;}}
   if(!httpOnly){
    if("RECOVER".equals(r.mode())&&p==null)throw new IllegalStateException("Chưa có journal để đối chiếu. Không tự nạp lại.");
    if(!card.readers().contains(r.reader()))throw new IllegalStateException("Chọn đúng đầu đọc đang có thẻ.");card.connect(r.reader());
   }
   var result=new CounterTopUpService(card,api,journal).submit(r.requestId(),r.cardHandle(),r.amount());
   return Map.of("id",result.id(),"status",result.status(),"amount",result.amount(),"balanceAfter",result.balanceAfter(),"counter",result.counter(),"message",result.status().equals("SUCCESS")?"Đã nạp tiền và xác nhận với máy chủ.":"Vượt trần ví; không cộng tiền.","needsReconcile",false);
   }catch(Exception e){
    FailedCardAttempt.discard(card,api,journal,"top-ups",r.requestId());
    boolean safe=false;var pending=journal.pending();
    if(r.mode().equals("SUBMIT")&&(pending==null||(pending.requestId().equals(r.requestId())&&pending.state().equals("PREPARING")))){
     try{api.topUp(r.requestId());}catch(BackendClient.Failure lookup){safe=lookup.status()==404;}catch(Exception ignored){}
    }
    throw new TopUpFailure(e.getMessage(),safe);
   }
  }
 }
 private Map<String,Object> writeCard(Write request)throws Exception {
   if(!card.readers().contains(request.reader()))throw new IllegalStateException("Đầu đọc đã thay đổi; tìm lại đầu đọc.");
   BackendClient api=new BackendClient(backend,credentialSnapshot);Issuance expected=api.authorizeBridge(request.grant(),request.issuanceId());
   Path issuanceFile=journalFile.toAbsolutePath().resolveSibling("issuance-attempts").resolve(expected.id()+".sqlite");
   try(var journal=new IssuanceJournal(issuanceFile)) {
    try{
    card.connect(request.reader());Issuance result;
    if(expected.replacementId()!=null){
     card.requireLostCardRestore();
     var reissuePending=journal.pending();
     if(expected.status().equals("CONFIRMED")&&(reissuePending==null||reissuePending.requestId().equals(expected.replacementId()))){new LostCardReissueService(card,api,journal).execute(expected);return reissueResult(expected);}
    }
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
     else if(expected.photoOperationId()!=null&&pending.requestId().equals(expected.photoOperationId())){new MaintenanceService(card,api,journal).recover(expected.pinChangeRequired()?InitialPinPolicy.initialPin():request.pin().clone());result=api.previewIssuance(expected.id());}
     else throw new IllegalStateException("Có phiếu chờ khác trên máy; không thực hiện phiếu này.");
    }else result=new IssuanceService(card,api,journal).issueRequest(request.issuanceId(),request.pin().clone());
    if(result.replacementId()!=null){new LostCardReissueService(card,api,journal).execute(result);return reissueResult(result);}
    return Map.of("id",result.id(),"cardCode",result.cardCode(),"status",result.status(),"message",result.status().equals("CONFIRMED")?(result.pinChangeRequired()?"Đã phát hành thẻ. PIN mặc định: 111111. Chủ thẻ cần đổi PIN tại quầy trong lần sử dụng đầu tiên.":"Đã phát hành và hoàn tất ghi thẻ."):"Chưa ghi xong; giữ đúng thẻ gốc và đối chiếu kết quả trước khi tiếp tục.");
    }catch(Exception failure){
     var pending=journal.pending();
     if(expected.replacementId()==null&&(pending==null||!pending.state().equals("WRITE_STARTED")))try{api.closeIssuance(expected.id(),true);}catch(Exception close){failure.addSuppressed(close);}
     // Keep all evidence and reconciliation support after WRITE_STARTED. This file is not the shared queue.
     throw failure;
    }
   }
 }
 private Map<String,Object> reissueResult(Issuance card){return Map.of("id",card.id(),"cardCode",card.cardCode(),"status","CONFIRMED","message","Đã cấp lại thẻ và khôi phục số dư, vé còn hiệu lực. Tài khoản và mật khẩu cũ được giữ nguyên. PIN thẻ mới: 111111, cần đổi khi sử dụng lần đầu.");}
 private void validate(Write r){if(r.issuanceId()==null||r.grant()==null||!r.grant().matches("[a-f0-9]{64}")||r.reader()==null||r.reader().isBlank()||r.reader().length()>256||!Set.of("ISSUE","RECOVER").contains(Objects.toString(r.mode(),"")))throw new IllegalArgumentException();if(r.pin()!=null&&r.pin().length!=0)MaintenanceService.pin(r.pin());}
 private void reply(HttpExchange x,int status,Object body)throws IOException {x.getResponseHeaders().set("Cache-Control","no-store");x.getResponseHeaders().set("X-Content-Type-Options","nosniff");if(status==204){x.sendResponseHeaders(204,-1);return;}byte[] bytes=json.writeValueAsBytes(body);x.getResponseHeaders().set("Content-Type","application/json;charset=UTF-8");x.sendResponseHeaders(status,bytes.length);x.getResponseBody().write(bytes);}
 @Override public void close(){server.stop(0);workers.shutdownNow();if(ownsQueue)queue.close();}
}
