package vn.transport.desktop;
import com.sun.net.httpserver.HttpExchange;
import java.nio.charset.StandardCharsets;
final class AttemptHttpFixture {
 static boolean begin(HttpExchange exchange)throws java.io.IOException{
  String path=exchange.getRequestURI().getPath();if(!path.endsWith("/begin-write"))return false;
  String id=path.split("/")[5];byte[] bytes=("{\"id\":\""+id+"\",\"status\":\"WRITE_STARTED\"}").getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,bytes.length);exchange.getResponseBody().write(bytes);return true;
 }
}
