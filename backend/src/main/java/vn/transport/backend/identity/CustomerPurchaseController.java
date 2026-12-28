package vn.transport.backend.identity;

import jakarta.servlet.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/customer")
public class CustomerPurchaseController {
    private final CustomerPurchases purchases;
    public CustomerPurchaseController(CustomerPurchases purchases){this.purchases=purchases;}
    @GetMapping("/shop") public Object shop(Authentication auth,HttpSession session,HttpServletResponse response){response.setHeader("Cache-Control","no-store");return purchases.shop(auth,session);}
    @PostMapping("/top-ups") public Object topUp(@RequestBody CustomerPurchases.TopUp body,Authentication auth,HttpSession session,HttpServletResponse response){response.setHeader("Cache-Control","no-store");return purchases.topUp(body,auth,session);}
    @PostMapping("/pass-purchases") public Object purchase(@RequestBody CustomerPurchases.Purchase body,Authentication auth,HttpSession session,HttpServletResponse response){response.setHeader("Cache-Control","no-store");return purchases.purchase(body,auth,session);}
}
