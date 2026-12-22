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
            boolean allowed=false; for(JsonNode role:user.path("roles")) if(role.asText().equals("ADMIN")||role.asText().equals("OPERATOR")) allowed=true;
            if(!allowed) throw new IllegalStateException("Tài khoản không có quyền phát hành.");
            actor=user.path("username").asText(); csrf=send("GET","/api/v1/auth/csrf",null,false).path("token").asText();
        } finally { Arrays.fill(password,'\0'); }
    }
    public java.util.List<Issuance> issuanceRequests() throws Exception {return json.readerForListOf(Issuance.class).readValue(send("GET","/api/v1/terminal/issuance-requests",null,true));}
    public Issuance previewIssuance(UUID id) throws Exception {return json.treeToValue(send("GET","/api/v1/terminal/issuances/"+id+"/request",null,true),Issuance.class);}
    public Issuance claimIssuance(UUID id) throws Exception {return json.treeToValue(send("POST","/api/v1/terminal/issuances/"+id+"/claim",Map.of(),true),Issuance.class);}
    public java.util.List<CardOperation> operationRequests() throws Exception {return json.readerForListOf(CardOperation.class).readValue(send("GET","/api/v1/terminal/card-operation-requests",null,true));}
    public byte[] operationPhoto(UUID id) throws Exception {return Base64.getDecoder().decode(send("GET","/api/v1/terminal/card-operations/"+id+"/photo",null,true).path("photoBase64").asText());}
    public Issuance reserve(UUID request,String name,LocalDate birth,int priority) throws Exception {
        return json.treeToValue(send("POST","/api/v1/terminal/issuances",Map.of("clientRequestId",request,"fullName",name,"birthDate",birth,"priorityCode",priority),true),Issuance.class);
    }
    public Issuance lookup(UUID request) throws Exception { return json.treeToValue(send("GET","/api/v1/terminal/issuances/by-client/"+request,null,true),Issuance.class); }
    public Issuance confirm(Issuance i,Profile p) throws Exception {
        return json.treeToValue(send("POST","/api/v1/terminal/issuances/"+i.id()+"/confirm",Map.of("protocolVersion",2,"profileVersion",1,"cardHandle",i.cardHandle(),"cardCode",p.cardId(),"fullName",p.name(),"birthDate",p.birthDate(),"priorityCode",p.priorityCode()),true),Issuance.class);
    }
    public void uncertain(Issuance i) { try { send("POST","/api/v1/terminal/issuances/"+i.id()+"/uncertain",Map.of(),true); } catch(Exception ignored) { } }
    public JsonNode maintenance(String handle) throws Exception { return send("GET","/api/v1/cards/by-handle/"+handle+"/maintenance",null,false); }
    public CardOperation reserveOperation(Map<String,Object> request) throws Exception { return json.treeToValue(send("POST","/api/v1/terminal/card-operations",request,true),CardOperation.class); }
    public CardOperation reservePhoto(UUID id,String handle,int revision,byte[] photo)throws Exception{return json.treeToValue(send("POST","/api/v1/terminal/card-photo-requests",Map.of("id",id,"cardHandle",handle,"expectedRevision",revision,"photoBase64",Base64.getEncoder().encodeToString(photo)),true),CardOperation.class);}
    public CardOperation operation(UUID id) throws Exception { return json.treeToValue(send("GET","/api/v1/terminal/card-operations/"+id,null,true),CardOperation.class); }
    public CardOperation claimOperation(UUID id) throws Exception { return json.treeToValue(send("POST","/api/v1/terminal/card-operations/"+id+"/claim",Map.of(),true),CardOperation.class); }
    public CardOperation confirmOperation(UUID id,Map<String,Object> observed) throws Exception { return json.treeToValue(send("POST","/api/v1/terminal/card-operations/"+id+"/confirm",observed,true),CardOperation.class); }
    public TopUpIntent reserveTopUp(vn.transport.desktop.persistence.IssuanceJournal.TopUp r) throws Exception {
        return json.treeToValue(send("POST","/api/v1/terminal/top-ups",Map.of("id",r.id(),"cardHandle",r.cardHandle(),"expectedCounter",r.expectedCounter(),"balanceBefore",r.balanceBefore(),"amount",r.amount()),true),TopUpIntent.class);
    }
    public TopUpIntent topUp(UUID id) throws Exception {return json.treeToValue(send("GET","/api/v1/terminal/top-ups/"+id,null,true),TopUpIntent.class);}
    public TopUpIntent confirmTopUp(String handle,vn.transport.desktop.model.TopUpReceipt r) throws Exception {
        return json.treeToValue(send("POST","/api/v1/terminal/top-ups/"+r.id()+"/confirm",Map.of("id",r.id(),"cardHandle",handle,"counter",r.counter(),"amount",r.amount(),"balanceBefore",r.balanceBefore(),"balanceAfter",r.balanceAfter(),"result",r.result()),true),TopUpIntent.class);
    }
    public void uncertainTopUp(UUID id){try{send("POST","/api/v1/terminal/top-ups/"+id+"/uncertain",Map.of(),true);}catch(Exception ignored){}}
    public JsonNode terminalContext()throws Exception{return send("GET","/api/v1/terminal/context",null,true);}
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
