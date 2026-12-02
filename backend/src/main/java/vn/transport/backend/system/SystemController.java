package vn.transport.backend.system;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import vn.transport.backend.identity.UserStore;
@RestController
@RequestMapping("/api/v1")
public class SystemController {
    private final JdbcTemplate jdbc;
    private final UserStore users;
    public SystemController(JdbcTemplate jdbc, UserStore users) { this.jdbc=jdbc; this.users=users; }
    @GetMapping("/health") public Map<String,String> health() { return Map.of("status","UP"); }
    @GetMapping("/system/status") public Map<String,Object> status() {
        jdbc.queryForObject("SELECT 1", Integer.class);
        return Map.of("stage","W2_TRAVEL", "database","CONNECTED", "serverTime",Instant.now(),
            "schemaVersion",jdbc.queryForObject("SELECT version FROM flyway_schema_history WHERE success=1 ORDER BY installed_rank DESC LIMIT 1",String.class),
            "modules",List.of(new Module("identity","Đăng nhập và phân quyền","READY"),
                new Module("registry","Phát hành và danh sách thẻ","READY"), new Module("profiles","Hồ sơ, ảnh và đổi PIN tại quầy","READY"), new Module("transactions","Giao dịch, báo cáo và đối chiếu","READY"), new Module("travel","Vé lượt và vé tháng","READY"), new Module("administration","Tài khoản, thiết bị và audit","READY"),
                new Module("sync","Đồng bộ phát hành JavaFX","READY")));
    }
    @GetMapping("/admin/users") public Map<String,Object> list(@RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="20") int size) {
        if(page<0 || page>100000 || size<1 || size>100) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST);
        return Map.of("items",users.list(size,page*size),"page",page,"size",size,"total",jdbc.queryForObject("SELECT COUNT(*) FROM users",Long.class));
    }
    public record Module(String key, String name, String status) { }
}
