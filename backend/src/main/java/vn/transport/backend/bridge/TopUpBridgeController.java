package vn.transport.backend.bridge;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
@RestController
public class TopUpBridgeController {
 private final BridgeGrants grants;
 public TopUpBridgeController(BridgeGrants grants){this.grants=grants;}
 @GetMapping("/api/v1/terminal/bridge/action-authorizations/{id}")
 public BridgeGrants.ActionAuthorization action(@PathVariable UUID id,@RequestAttribute("bridgeGrant")BridgeGrants.Grant grant){return grants.actionAuthorization(grant,id);}
 @GetMapping("/api/v1/terminal/bridge/top-up-authorizations/{id}")
 public BridgeGrants.TopUpAuthorization authorization(@PathVariable UUID id,@RequestAttribute("bridgeGrant")BridgeGrants.Grant grant){
  var result=grants.authorization(grant);grants.bindTopUp(grant,id,result.cardHandle(),result.amount());return result;
 }
}
