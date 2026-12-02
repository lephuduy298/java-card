package vn.transport.backend.wallet;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;
import static org.junit.jupiter.api.Assertions.*;

@JsonTest
class TopUpJsonTest {
 @Autowired ObjectMapper mapper;
 @Test void refusesFractionalMoneyAndCountersInsteadOfSilentlyTruncatingThem() {
  String json="{\"id\":\"00000000-0000-0000-0000-000000000001\",\"cardHandle\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\",\"expectedCounter\":0,\"balanceBefore\":0,\"amount\":1}";
  assertDoesNotThrow(()->mapper.readValue(json,TopUpService.Request.class));
  assertThrows(com.fasterxml.jackson.core.JsonProcessingException.class,()->mapper.readValue(json.replace("\"amount\":1","\"amount\":1.5"),TopUpService.Request.class));
  assertThrows(com.fasterxml.jackson.core.JsonProcessingException.class,()->mapper.readValue(json.replace("\"expectedCounter\":0","\"expectedCounter\":0.9"),TopUpService.Request.class));
 }
 @Test void refusesPinInReceipt() {
  assertThrows(com.fasterxml.jackson.core.JsonProcessingException.class,()->mapper.readValue("{\"pin\":\"123456\"}",TopUpService.Receipt.class));
 }
}
