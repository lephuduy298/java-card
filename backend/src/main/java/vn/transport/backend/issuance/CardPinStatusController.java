package vn.transport.backend.issuance;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
public class CardPinStatusController {
    private final CardPinStatusService service;
    public CardPinStatusController(CardPinStatusService service) { this.service=service; }
    @GetMapping("/api/v1/cards/by-handle/{handle}/pin-status")
    public ResponseEntity<Map<String,Object>> read(@PathVariable String handle) {
        return ResponseEntity.ok().header("Cache-Control","no-store").body(service.read(handle));
    }
    @PostMapping("/api/v1/terminal/cards/{handle}/pin-status")
    public ResponseEntity<Void> observe(@PathVariable String handle,@RequestBody CardPinStatusService.Observation observation,@RequestAttribute("terminalId") String terminal) {
        service.observe(handle,observation,terminal);return ResponseEntity.noContent().header("Cache-Control","no-store").build();
    }
}
