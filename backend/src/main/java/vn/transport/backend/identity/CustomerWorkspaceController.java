package vn.transport.backend.identity;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.text.Normalizer;
import java.util.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import vn.transport.backend.issuance.*;
import vn.transport.backend.maintenance.MaintenanceService;
import vn.transport.backend.management.W2Service;
import vn.transport.backend.pricing.PricingService;
import vn.transport.backend.travel.TravelService;
import vn.transport.backend.wallet.TopUpService;

/** Read models for the shared web screens. Ownership always comes from the live account link. */
@RestController
@RequestMapping("/api/v1/customer/workspace")
@Transactional(readOnly=true)
public class CustomerWorkspaceController {
    private final JdbcTemplate db;
    private final UserStore users;
    private final IssuanceService issuance;
    private final MaintenanceService maintenance;
    private final TopUpService wallets;
    private final TravelService travel;
    private final W2Service management;
    private final PricingService pricing;
    private final ObjectMapper json;
    private final CardPinStatusService pinStatus;

    public CustomerWorkspaceController(JdbcTemplate db,UserStore users,IssuanceService issuance,
            MaintenanceService maintenance,TopUpService wallets,TravelService travel,W2Service management,
            PricingService pricing,ObjectMapper json,CardPinStatusService pinStatus) {
        this.db=db;this.users=users;this.issuance=issuance;this.maintenance=maintenance;
        this.wallets=wallets;this.travel=travel;this.management=management;this.pricing=pricing;
        this.json=json;this.pinStatus=pinStatus;
    }

    @ModelAttribute
    public void noStore(HttpServletResponse response) { response.setHeader("Cache-Control","no-store"); }

    private UserStore.LinkedCard linked(Authentication auth) {
        var card=users.linkedCard(UserStore.accountId(auth,db));
        if(card==null||db.queryForObject("SELECT COUNT(*) FROM card_issuances WHERE id=? AND status='CONFIRMED'",Integer.class,card.id())==0)return null;
        return card;
    }
    private UserStore.LinkedCard own(Authentication auth,String id,String handle) {
        var card=linked(auth);
        if(card==null||id!=null&&!card.id().equals(id)||handle!=null&&!card.cardHandle().equals(handle))
            throw new IssuanceFailure(404,"CARD_NOT_FOUND","Không tìm thấy thẻ trong tài khoản của bạn.");
        return card;
    }
    private Map<String,Object> card(UserStore.LinkedCard linked,Authentication auth) {
        var c=issuance.detail(UUID.fromString(linked.id()),auth.getName(),true,false);
        var profile=maintenance.readSnapshot(linked.cardHandle());
        var result=new LinkedHashMap<String,Object>();
        result.put("id",c.id());result.put("cardHandle",c.cardHandle());result.put("cardCode",c.cardCode());
        result.put("fullName",profile.fullName());result.put("birthDate",profile.birthDate());result.put("priorityCode",profile.priorityCode());
        result.put("phoneNumber",profile.phoneNumber());result.put("status",c.status());
        result.put("createdAt",c.createdAt());result.put("confirmedAt",c.confirmedAt());
        return result;
    }
    private static String search(String text) {
        return Normalizer.normalize(text,Normalizer.Form.NFD).replaceAll("\\p{M}","").replace('đ','d').replace('Đ','D').toLowerCase(Locale.ROOT);
    }

    @GetMapping("/cards")
    public Object cards(Authentication auth,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="20")int size,
            @RequestParam(defaultValue="")String q,@RequestParam(defaultValue="")String status) {
        W2Service.page(page,size);
        if(q.length()>120||!status.isEmpty()&&!Set.of("CONFIRMED","ISSUING","UNKNOWN","FAILED").contains(status))
            throw new IssuanceFailure(400,"INVALID_FILTER","Bộ lọc không hợp lệ.");
        var linked=linked(auth);var items=new ArrayList<Map<String,Object>>();
        if(linked!=null&&(status.isEmpty()||status.equals("CONFIRMED"))) {
            var c=card(linked,auth);String needle=search(q.trim());
            if(needle.isEmpty()||search(Objects.toString(c.get("cardCode"),"")).contains(needle)||search(Objects.toString(c.get("fullName"),"")).contains(needle))items.add(c);
        }
        return Map.of("items",page==0?items:List.of(),"total",items.size(),"page",page,"size",size);
    }
    @GetMapping("/cards/{id}")
    public Object card(@PathVariable UUID id,Authentication auth) { return card(own(auth,id.toString(),null),auth); }

    @GetMapping("/cards/{id}/photo")
    public ResponseEntity<byte[]> photo(@PathVariable UUID id,Authentication auth) {
        own(auth,id.toString(),null);
        byte[] bytes=issuance.photo(id,auth.getName(),true,false);
        return bytes==null?ResponseEntity.noContent().build():ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).body(bytes);
    }
    @GetMapping("/cards/{id}/management")
    public Object state(@PathVariable UUID id,Authentication auth) {
        var c=own(auth,id.toString(),null);
        var states=db.queryForList("SELECT status,version FROM card_management WHERE card_handle=?",c.cardHandle());
        return CardPinStatusService.management(db,c.cardHandle(),states.isEmpty()?Map.of("status","ACTIVE","version",0):states.getFirst());
    }
    @GetMapping("/cards/by-handle/{handle}/maintenance")
    public Object profile(@PathVariable String handle,Authentication auth) {
        own(auth,null,handle);var result=new LinkedHashMap<String,Object>();
        result.put("snapshot",maintenance.readSnapshot(handle));return result;
    }
    @GetMapping("/cards/by-handle/{handle}/pin-status")
    public Object pinStatus(@PathVariable String handle,Authentication auth) {
        own(auth,null,handle);return pinStatus.read(handle);
    }
    // Only screen fields are returned; digests, staff identities and authorization evidence stay private.
    private Object fields(Object value,String names) {
        var source=json.valueToTree(value);var result=json.createObjectNode();
        for(String name:names.split(" "))if(source.has(name))result.set(name,source.get(name));
        return result;
    }
    @GetMapping("/cards/by-handle/{handle}/wallet")
    public Object wallet(@PathVariable String handle,Authentication auth) {
        own(auth,null,handle);var result=new LinkedHashMap<String,Object>();
        result.put("snapshot",wallets.snapshot(handle));
        result.put("transactions",wallets.list(handle).stream().map(t->fields(t,"id amount balanceBefore balanceAfter counter status createdAt confirmedAt")).toList());
        return result;
    }
    @GetMapping("/cards/by-handle/{handle}/travel")
    public Object travel(@PathVariable String handle,Authentication auth) {
        own(auth,null,handle);var result=new LinkedHashMap<String,Object>();
        result.put("snapshot",travel.snapshot(handle));
        result.put("transactions",travel.list(handle).stream().map(t->fields(t,"id kind status route station date charge fee allowWallet feeConfirmed balanceBefore balanceAfter result reason counter passScope passStart passEnd createdAt confirmedAt")).toList());
        return result;
    }
    @GetMapping("/users")
    public Object account(Authentication auth,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="20")int size) {
        W2Service.page(page,size);
        var user=users.viewById(UserStore.accountId(auth,db));
        return Map.of("items",page==0?List.of(user):List.of(),"total",1,"page",page,"size",size);
    }
    @GetMapping("/transactions")
    public Object transactions(@RequestParam Map<String,String> filters,@RequestParam(defaultValue="0")int page,
            @RequestParam(defaultValue="20")int size,Authentication auth) { return management.transactions(filters,page,size,auth); }

    @GetMapping("/transactions/export")
    @Transactional
    public ResponseEntity<String> export(@RequestParam Map<String,String> filters,Authentication auth) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
            .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=transactions.csv").body(management.export(filters,auth));
    }
    @GetMapping("/reports/summary")
    public Object summary(@RequestParam Map<String,String> filters,Authentication auth) { return management.summary(filters,auth); }

    @GetMapping("/catalog")
    public Object catalog() { return pricing.catalog(); }
}
