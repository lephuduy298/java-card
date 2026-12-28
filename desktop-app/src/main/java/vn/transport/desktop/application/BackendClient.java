package vn.transport.desktop.application;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import vn.transport.desktop.model.Profile;

/** Device/staff HTTP client; terminal credentials stay separate from browser sessions. */
public final class BackendClient {
    public static final class Failure extends IllegalStateException {
        private final int status;
        public Failure(int status,String message) {super(message);this.status=status;}
        public int status() {return status;}
    }
    private final ObjectMapper json=new ObjectMapper().registerModule(new JavaTimeModule()).disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private final HttpClient http=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ORIGINAL_SERVER)).connectTimeout(Duration.ofSeconds(5)).build();
    private final URI base;
    private final String terminalId,key;
    private volatile String csrf="",actor="",bridgeGrant="";
    public record TerminalCredential(String terminalId,String key){@Override public String toString(){return terminalId+" [credential]";}}
    public static TerminalCredential readCredential(Path credentialFile)throws Exception{Properties p=new Properties();try(var in=Files.newInputStream(credentialFile)){p.load(in);}String id=p.getProperty("terminal.id"),key=p.getProperty("terminal.key");if(id==null||key==null)throw new IllegalArgumentException("Thiếu credential thiết bị.");return new TerminalCredential(id,key);}
    public BackendClient(String url,Path credentialFile) throws Exception {this(url,readCredential(credentialFile));}
    public BackendClient(String url,TerminalCredential credential) throws Exception {
        base=URI.create(url.replaceAll("/+$",""));
        if(base.getHost()==null||base.getUserInfo()!=null||base.getQuery()!=null||base.getFragment()!=null||!Set.of("","/").contains(base.getPath())
            ||!("https".equals(base.getScheme())||("http".equals(base.getScheme())&&Set.of("127.0.0.1","localhost").contains(base.getHost())))) throw new IllegalArgumentException("Backend phải là địa chỉ localhost hoặc HTTPS hợp lệ.");
        terminalId=credential.terminalId(); key=credential.key();
        if(terminalId==null||key==null) throw new IllegalArgumentException("Thiếu credential quầy. Chạy backend mới trước.");
    }
    public String base() { return base.toString(); }
    public String actor() { return actor; }
    public String terminalId(){return terminalId;}
    public void beginCardWrite(String kind,UUID id)throws Exception{var r=send("POST","/api/v1/terminal/"+kind+"/"+id+"/begin-write",Map.of(),true);if(!id.toString().equals(r.path("id").asText())||!r.path("status").asText().equals("WRITE_STARTED"))throw new IllegalStateException("Máy chủ chưa cho phép ghi thẻ.");}
    public boolean discardCardAttempt(String kind,UUID id)throws Exception{var r=send("POST","/api/v1/terminal/"+kind+"/"+id+"/discard",Map.of(),true);return id.toString().equals(r.path("id").asText())&&Set.of("DISCARDED","SUCCESS","REJECTED","CONFIRMED").contains(r.path("status").asText());}
    public record CardActionSpec(String kind,Integer scope,LocalDate start,Boolean feeConfirmed,Long expectedFee){}
    public record CardActionAuthorization(UUID requestId,String actor,String terminalId,String cardHandle,CardActionSpec action){}
    public CardActionAuthorization authorizeCardAction(String grant,UUID requestId)throws Exception{
        if(grant==null||!grant.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("Quyền thao tác không hợp lệ.");
        bridgeGrant=grant;var result=json.treeToValue(send("GET","/api/v1/terminal/bridge/action-authorizations/"+requestId,null,true),CardActionAuthorization.class);
        if(!requestId.equals(result.requestId())||!terminalId.equals(result.terminalId())||result.action()==null)throw new IllegalStateException("Quyền thao tác không khớp.");actor=result.actor();return result;
    }
    public record TopUpBridgeAuthorization(UUID requestId,String actor,String terminalId,String cardHandle,int amount){}
    public TopUpBridgeAuthorization authorizeTopUpBridge(String grant,UUID requestId)throws Exception{
        if(grant==null||!grant.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("Quyền nạp tiền không hợp lệ.");
        bridgeGrant=grant;var result=json.treeToValue(send("GET","/api/v1/terminal/bridge/top-up-authorizations/"+requestId,null,true),TopUpBridgeAuthorization.class);
        if(!requestId.equals(result.requestId())||!terminalId.equals(result.terminalId()))throw new IllegalStateException("Quyền nạp tiền không khớp.");actor=result.actor();return result;
    }
    public Issuance authorizeBridge(String grant,UUID issuance) throws Exception {
        if(grant==null||!grant.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("Quyền kết nối không hợp lệ.");
        bridgeGrant=grant;Issuance i=previewIssuance(issuance);actor=i.createdBy();return i;
    }
    public JsonNode refreshDeviceContext() throws Exception {
        csrf=send("GET","/api/v1/auth/csrf",null,false).path("token").asText();
        return terminalContext();
    }
    public JsonNode connectDevice() throws Exception {
        JsonNode context=refreshDeviceContext();String device=context.path("terminalId").asText(),identity=context.path("actor").asText();
        if(!terminalId.equals(device)||identity.isBlank())throw new IllegalStateException("Backend chưa hỗ trợ phiên thiết bị. Cập nhật và khởi động lại backend.");
        actor=identity;return context;
    }
    public void login(String username,char[] password) throws Exception {
        try {
            csrf=send("GET","/api/v1/auth/csrf",null,false).path("token").asText();
            JsonNode user=send("POST","/api/v1/auth/login",Map.of("username",username,"password",new String(password)),false);
            boolean allowed=false; for(JsonNode role:user.path("roles")) if(role.asText().equals("ADMIN")) allowed=true;
            if(!allowed) throw new IllegalStateException("Tài khoản không có quyền phát hành.");
            actor=user.path("actorId").asText(user.path("username").asText()); csrf=send("GET","/api/v1/auth/csrf",null,false).path("token").asText();
        } finally { Arrays.fill(password,'\0'); }
    }
    public java.util.List<Issuance> issuanceRequests() throws Exception {return json.readerForListOf(Issuance.class).readValue(send("GET","/api/v1/terminal/issuance-requests",null,true));}
    public boolean requiresPinChange(String handle) throws Exception {
        if(handle==null||!handle.matches("[a-f0-9]{32}"))throw new IllegalArgumentException("Định danh thẻ không hợp lệ.");
        JsonNode policy=send("GET","/api/v1/terminal/cards/"+handle+"/pin-policy",null,true);
        if(!handle.equals(policy.path("cardHandle").asText())||!policy.path("changeRequired").isBoolean())throw new IllegalStateException("Không xác định được yêu cầu đổi PIN của thẻ. Kiểm tra phiên bản backend.");
        return policy.path("changeRequired").booleanValue();
    }
    public void observePinStatus(String handle,vn.transport.desktop.model.CardStatus status)throws Exception {
        if(handle==null||!handle.matches("[a-f0-9]{32}"))throw new IllegalArgumentException("Định danh thẻ không hợp lệ.");
        send("POST","/api/v1/terminal/cards/"+handle+"/pin-status",Map.of("lifecycle",status.lifecycle(),"remainingAttempts",status.tries()),true);
    }
    public JsonNode reissue(UUID issuance)throws Exception{return send("GET","/api/v1/terminal/issuances/"+issuance+"/reissue",null,true);}
    public CounterPassCommand authorizeReissue(UUID issuance,String context)throws Exception{return json.treeToValue(send("POST","/api/v1/terminal/issuances/"+issuance+"/reissue-authorize",Map.of("contextHex",context),true),CounterPassCommand.class);}
    public JsonNode confirmReissue(UUID issuance,String proof)throws Exception{return send("POST","/api/v1/terminal/issuances/"+issuance+"/reissue-confirm",Map.of("proofHex",proof),true);}
    public Issuance previewIssuance(UUID id) throws Exception {return json.treeToValue(send("GET","/api/v1/terminal/issuances/"+id+"/request",null,true),Issuance.class);}
    public Issuance claimIssuance(UUID id) throws Exception {return json.treeToValue(send("POST","/api/v1/terminal/issuances/"+id+"/claim",Map.of(),true),Issuance.class);}
    public Issuance closeIssuance(UUID id,boolean beforeWrite)throws Exception{return json.treeToValue(send("POST","/api/v1/terminal/issuances/"+id+"/discard",Map.of("beforeWrite",beforeWrite),true),Issuance.class);}
    public java.util.List<CardOperation> operationRequests() throws Exception {return json.readerForListOf(CardOperation.class).readValue(send("GET","/api/v1/terminal/card-operation-requests",null,true));}
    public byte[] operationPhoto(UUID id) throws Exception {return Base64.getDecoder().decode(send("GET","/api/v1/terminal/card-operations/"+id+"/photo",null,true).path("photoBase64").asText());}
    public Issuance reserve(UUID request,String name,LocalDate birth,int priority) throws Exception {
        return json.treeToValue(send("POST","/api/v1/terminal/issuances",Map.of("clientRequestId",request,"fullName",name,"birthDate",birth,"priorityCode",priority),true),Issuance.class);
    }
    public Issuance lookup(UUID request) throws Exception { return json.treeToValue(send("GET","/api/v1/terminal/issuances/by-client/"+request,null,true),Issuance.class); }
    public Issuance confirm(Issuance i,Profile p) throws Exception {
        return json.treeToValue(send("POST","/api/v1/terminal/issuances/"+i.id()+"/confirm",profileConfirmation(i,p),true),Issuance.class);
    }
    private Map<String,Object> profileConfirmation(Issuance i,Profile p){var data=new java.util.HashMap<String,Object>();data.put("protocolVersion",2);data.put("profileVersion",1);data.put("cardHandle",i.cardHandle());data.put("cardCode",p.cardId());data.put("fullName",p.name());data.put("birthDate",p.birthDate());data.put("priorityCode",p.priorityCode());data.put("phoneNumber",p.phoneNumber());return data;}
    public JsonNode accountChallenge(UUID id,String handle,String purpose)throws Exception{return send("POST","/api/v1/terminal/account-enrollments",Map.of("id",id,"cardHandle",handle,"purpose",purpose),true);}
    public JsonNode completeAccount(UUID id,String proof)throws Exception{return send("POST","/api/v1/terminal/account-enrollments/"+id+"/complete",Map.of("proofHex",proof),true);}
    public void uncertain(Issuance i) { try { send("POST","/api/v1/terminal/issuances/"+i.id()+"/uncertain",Map.of(),true); } catch(Exception ignored) { } }
    public JsonNode maintenance(String handle) throws Exception { return send("GET","/api/v1/cards/by-handle/"+handle+"/maintenance",null,false); }
    public CardOperation reserveOperation(Map<String,Object> request) throws Exception { return json.treeToValue(send("POST","/api/v1/terminal/card-operations",request,true),CardOperation.class); }
    public record CounterPassCommand(String authorizationHex,String commandHex){}
    public CounterPassCommand authorizePassRead(UUID id,String context)throws Exception{return json.treeToValue(send("POST","/api/v1/terminal/bridge/pass-read-authorizations/"+id,Map.of("contextHex",context),true),CounterPassCommand.class);}
    public CounterPassCommand authorizeCounterPass(UUID id,String context)throws Exception{return json.treeToValue(send("POST","/api/v1/terminal/travel-intents/"+id+"/authorize",Map.of("contextHex",context),true),CounterPassCommand.class);}
    public TravelIntent reserveCounterPass(TravelRequest r)throws Exception{return json.treeToValue(send("POST","/api/v1/terminal/travel-intents/counter",r,true),TravelIntent.class);}
    public TravelIntent confirmCounterPass(UUID id,String proof)throws Exception{return json.treeToValue(send("POST","/api/v1/terminal/travel-intents/"+id+"/counter-confirm",Map.of("proofHex",proof),true),TravelIntent.class);}
    public CardOperation reserveCounterReset(UUID id,String handle,int revision)throws Exception{return json.treeToValue(send("POST","/api/v1/terminal/card-operations/counter",Map.of("id",id,"cardHandle",handle,"kind","RESET_PIN","expectedRevision",revision),true),CardOperation.class);}
    public CardOperation reserveCounterUnlock(UUID id,String handle,int revision)throws Exception{return json.treeToValue(send("POST","/api/v1/terminal/card-operations/counter",Map.of("id",id,"cardHandle",handle,"kind","UNLOCK_PIN","expectedRevision",revision),true),CardOperation.class);}
    public String authorizeMaintenance(UUID id,String context)throws Exception{return send("POST","/api/v1/terminal/card-operations/"+id+"/counter-authorize",Map.of("contextHex",context),true).path("payloadHex").asText();}
    public CardOperation confirmCounterMaintenance(UUID id,String proof)throws Exception{return json.treeToValue(send("POST","/api/v1/terminal/card-operations/"+id+"/counter-confirm",Map.of("proofHex",proof),true),CardOperation.class);}
    public CardOperation reservePhoto(UUID id,String handle,int revision,byte[] photo)throws Exception{return json.treeToValue(send("POST","/api/v1/terminal/card-photo-requests",Map.of("id",id,"cardHandle",handle,"expectedRevision",revision,"photoBase64",Base64.getEncoder().encodeToString(photo)),true),CardOperation.class);}
    public CardOperation operation(UUID id) throws Exception { return json.treeToValue(send("GET","/api/v1/terminal/card-operations/"+id,null,true),CardOperation.class); }
    public CardOperation claimOperation(UUID id) throws Exception { return json.treeToValue(send("POST","/api/v1/terminal/card-operations/"+id+"/claim",Map.of(),true),CardOperation.class); }
    public CardOperation confirmOperation(UUID id,Map<String,Object> observed) throws Exception { return json.treeToValue(send("POST","/api/v1/terminal/card-operations/"+id+"/confirm",observed,true),CardOperation.class); }
    public TopUpIntent reserveTopUp(vn.transport.desktop.persistence.IssuanceJournal.TopUp r) throws Exception {
        return json.treeToValue(send("POST","/api/v1/terminal/top-ups",Map.of("id",r.id(),"cardHandle",r.cardHandle(),"expectedCounter",r.expectedCounter(),"balanceBefore",r.balanceBefore(),"amount",r.amount()),true),TopUpIntent.class);
    }
    public TopUpIntent topUp(UUID id) throws Exception {return json.treeToValue(send("GET","/api/v1/terminal/top-ups/"+id,null,true),TopUpIntent.class);}
    public String creditAuthority(UUID issuance)throws Exception{return send("GET","/api/v1/terminal/issuances/"+issuance+"/credit-authority",null,true).path("modulusHex").asText();}
    public void enrollCredit(UUID issuance,String envelope)throws Exception{send("POST","/api/v1/terminal/issuances/"+issuance+"/credit-enrollment",Map.of("envelopeHex",envelope),true);}
    public TopUpIntent reserveCounterTopUp(vn.transport.desktop.persistence.IssuanceJournal.TopUp r)throws Exception{return json.treeToValue(send("POST","/api/v1/terminal/top-ups/counter",Map.of("id",r.id(),"cardHandle",r.cardHandle(),"expectedCounter",r.expectedCounter(),"balanceBefore",r.balanceBefore(),"amount",r.amount()),true),TopUpIntent.class);}
    public String authorizeCounterTopUp(UUID id,String context)throws Exception{return send("POST","/api/v1/terminal/top-ups/"+id+"/authorize",Map.of("contextHex",context),true).path("payloadHex").asText();}
    public TopUpIntent confirmCounterTopUp(UUID id,String proof)throws Exception{return json.treeToValue(send("POST","/api/v1/terminal/top-ups/"+id+"/counter-confirm",Map.of("proofHex",proof),true),TopUpIntent.class);}
    public TopUpIntent confirmTopUp(String handle,vn.transport.desktop.model.TopUpReceipt r) throws Exception {
        return json.treeToValue(send("POST","/api/v1/terminal/top-ups/"+r.id()+"/confirm",Map.of("id",r.id(),"cardHandle",handle,"counter",r.counter(),"amount",r.amount(),"balanceBefore",r.balanceBefore(),"balanceAfter",r.balanceAfter(),"result",r.result()),true),TopUpIntent.class);
    }
    public void uncertainTopUp(UUID id){try{send("POST","/api/v1/terminal/top-ups/"+id+"/uncertain",Map.of(),true);}catch(Exception ignored){}}
    public JsonNode terminalContext()throws Exception{return send("GET","/api/v1/terminal/context",null,true);}
    public vn.transport.desktop.model.FarePolicy pricing()throws Exception{return json.treeToValue(send("GET","/api/v1/terminal/pricing",null,true),vn.transport.desktop.model.FarePolicy.class);}
    public JsonNode reconciliationRequests()throws Exception{return send("GET","/api/v1/terminal/reconciliation-requests",null,true);}
    public TravelIntent reserveTravel(TravelRequest request)throws Exception{return json.treeToValue(send("POST","/api/v1/terminal/travel-intents",request,true),TravelIntent.class);}
    public TravelIntent travel(UUID id)throws Exception{return json.treeToValue(send("GET","/api/v1/terminal/travel-intents/"+id,null,true),TravelIntent.class);}
    public TravelIntent confirmTravel(String handle,vn.transport.desktop.model.TravelReceipt receipt)throws Exception {
        com.fasterxml.jackson.databind.node.ObjectNode body=json.valueToTree(receipt);body.put("cardHandle",handle);return json.treeToValue(send("POST","/api/v1/terminal/travel-intents/"+receipt.id()+"/confirm",body,true),TravelIntent.class);
    }
    public void uncertainTravel(UUID id){try{send("POST","/api/v1/terminal/travel-intents/"+id+"/uncertain",Map.of(),true);}catch(Exception ignored){}}
    private JsonNode send(String method,String path,Object body,boolean terminal) throws Exception {
        HttpRequest.Builder builder=HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(10)).header("Accept","application/json");
        if(terminal) {builder.header("X-Terminal-Id",terminalId).header("X-Terminal-Key",key);if(!bridgeGrant.isEmpty())builder.header("X-Bridge-Grant",bridgeGrant);}
        if(!method.equals("GET")) builder.header("X-CSRF-TOKEN",csrf);
        byte[] payload=body==null?new byte[0]:json.writeValueAsBytes(body);
        HttpResponse<String> response;
        try {
            builder.header("Content-Type","application/json").method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofByteArray(payload));
            response=http.send(builder.build(),HttpResponse.BodyHandlers.ofString());
        } finally { Arrays.fill(payload,(byte)0); }
        if(response.statusCode()<200||response.statusCode()>=300) {
            String message="Backend từ chối yêu cầu (HTTP "+response.statusCode()+").";
            try { message=json.readTree(response.body()).path("message").asText(message); } catch(Exception ignored) { }
            throw new Failure(response.statusCode(),message);
        }
        return response.body().isBlank()?json.createObjectNode():json.readTree(response.body());
    }
}
