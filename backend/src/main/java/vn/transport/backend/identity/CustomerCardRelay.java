package vn.transport.backend.identity;

import com.fasterxml.jackson.databind.*;
import java.net.URI;
import java.net.http.*;
import java.time.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import vn.transport.backend.issuance.IssuanceFailure;

/** Fixed loopback destination: neither mobile nor web supplies a bridge URL or credentials. */
@Component
public class CustomerCardRelay {
    private final URI base;
    private final String origin,backend;
    private final ObjectMapper json;
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    public CustomerCardRelay(ObjectMapper json,
            @Value("${app.customer-card.bridge-url:http://127.0.0.1:8765}") String bridge,
            @Value("${app.customer-card.bridge-origin:http://127.0.0.1:4200}") String origin,
            @Value("${app.customer-card.backend-url:http://127.0.0.1:${server.port:8080}}") String backend) {
        this.json=json;this.base=URI.create(bridge);this.origin=origin;this.backend=backend.replaceAll("/+$","");
        if(!"http".equals(base.getScheme())||!"127.0.0.1".equals(base.getHost())||base.getUserInfo()!=null||base.getQuery()!=null||base.getFragment()!=null||!(base.getPath().isEmpty()||base.getPath().equals("/")))throw new IllegalArgumentException("Customer bridge must be a fixed loopback HTTP origin");
    }
    public JsonNode status(){
        var status=call("/bridge/status",null);
        if(!backend.equals(status.path("backend").asText().replaceAll("/+$","")))throw new IssuanceFailure(409,"CUSTOMER_WRONG_BRIDGE","Ứng dụng đầu đọc đang kết nối máy chủ khác.");
        if(status.path("busy").asBoolean())throw new IssuanceFailure(409,"CUSTOMER_READER_BUSY","Đầu đọc đang xử lý giao dịch khác. Vui lòng thử lại.");
        if(!status.path("readers").isArray()||status.path("readers").isEmpty())throw new IssuanceFailure(409,"CUSTOMER_NO_READER","Chưa tìm thấy đầu đọc thẻ. Kiểm tra JavaFX và JCIDE.");
        return status;
    }
    public JsonNode call(String path,Object body){
        try {
            var request=HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(55)).header("Origin",origin);
            if(body==null)request.GET();else request.header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
            var response=http.send(request.build(),HttpResponse.BodyHandlers.ofString());
            var result=json.readTree(response.body());
            if(response.statusCode()>=400&&(!result.has("safeToSubmit")||!result.path("safeToSubmit").asBoolean()))throw new IssuanceFailure(409,"CUSTOMER_RETRY_SAME_REQUEST",result.path("message").asText("Chưa xác định được kết quả. Thử lại cùng giao dịch để hệ thống đối chiếu."));
            if(response.statusCode()>=400)return json.createObjectNode().put("status","FAILED").put("message",result.path("message").asText("Không thực hiện được giao dịch."));
            return result;
        }catch(IssuanceFailure e){throw e;}
        catch(InterruptedException e){Thread.currentThread().interrupt();throw unavailable();}
        catch(Exception e){throw unavailable();}
    }
    private IssuanceFailure unavailable(){return new IssuanceFailure(503,"CUSTOMER_RELAY_UNAVAILABLE","Chưa nhận được phản hồi từ đầu đọc. Kiểm tra JavaFX/JCIDE rồi thử lại cùng giao dịch.");}
}
