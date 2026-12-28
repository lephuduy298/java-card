package vn.transport.desktop;

import org.junit.jupiter.api.Test;
import vn.transport.desktop.application.InitialPinPolicy;
import vn.transport.desktop.application.MaintenanceService;
import static org.junit.jupiter.api.Assertions.*;

class InitialPinPolicyTest {
 @Test void bootstrapPinUsesSixOnesAndReturnsIndependentBuffers(){
  var first=InitialPinPolicy.initialPin();var second=InitialPinPolicy.initialPin();
  assertArrayEquals("111111".toCharArray(),first);first[0]='0';
  assertTrue(InitialPinPolicy.isInitial(second));assertFalse(InitialPinPolicy.isInitial(first));
 }
 @Test void changingToThePublicBootstrapPinIsRejected(){
  assertThrows(IllegalArgumentException.class,()->MaintenanceService.validatePinChange("123456".toCharArray(),"111111".toCharArray()));
  assertDoesNotThrow(()->MaintenanceService.validatePinChange("111111".toCharArray(),"654321".toCharArray()));
 }
}
