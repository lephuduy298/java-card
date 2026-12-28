package vn.transport.backend.notifications;

import java.util.UUID;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/customer/card-events")
public class CardUsageController {
    private final CardUsageEvents events;
    public CardUsageController(CardUsageEvents events){this.events=events;}
    @GetMapping public CardUsageEvents.Feed after(Authentication auth,@RequestParam(required=false)UUID cardId,@RequestParam(required=false)Integer after,@RequestParam(defaultValue="50")int limit,HttpServletResponse response){
        response.setHeader("Cache-Control","no-store");return events.after(auth,cardId,after,limit);
    }
}
