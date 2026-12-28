package vn.transport.backend.identity;

import java.util.UUID;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/users/{userId}/card-replacements")
public class CardReplacementController {
    @PostMapping
    public Object replace(@PathVariable long userId,@RequestBody CardReplacements.Request body,Authentication auth,HttpServletResponse response){
        response.setHeader("Cache-Control","no-store");throw new vn.transport.backend.issuance.IssuanceFailure(410,"REPLACEMENT_RETIRED","Luồng cấp lại cũ đã ngừng. Vào chi tiết thẻ báo mất để cấp lại và khôi phục dữ liệu.");
    }
    @PostMapping("/{id}/recovery-code")
    public PassengerAccounts.IssuedCode recovery(@PathVariable long userId,@PathVariable UUID id,Authentication auth,HttpServletResponse response){
        response.setHeader("Cache-Control","no-store");throw new vn.transport.backend.issuance.IssuanceFailure(410,"REPLACEMENT_RETIRED","Cấp mã khôi phục tại chi tiết thẻ đang liên kết.");
    }
}
