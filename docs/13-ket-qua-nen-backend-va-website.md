# Kết quả bước 3 — Nền backend và website

Ngày chạy: 29/11/2026, giờ Việt Nam. Trạng thái: **đã triển khai và kiểm tra phần nền cục bộ**, chưa triển khai nghiệp vụ G2 hoặc nghiệm thu toàn bộ W0..W3. Cách chạy và giới hạn tại [tài liệu 12](12-chay-backend-va-website.md).

Cập nhật cấu hình 30/11/2026: người dùng chọn chạy bằng IDE và MySQL có sẵn 3306; default backend đã đổi tương ứng, hướng dẫn tại [tài liệu 14](14-chay-bang-ide-va-mysql-3306.md). Các kết quả lịch sử dưới đây được chạy trên instance riêng 3307, không phải bằng chứng đã kết nối MySQL 3306. Dữ liệu cũ được giữ nguyên, không có migration dữ liệu giữa hai instance trong thay đổi cấu hình này.

## Thành phần bàn giao

- `backend/`: Spring Boot 3.5.16/JDK 21, JDBC/MySQL, Flyway V1, BCrypt, session, CSRF, RBAC và rate limiter login một instance.
- `admin-web/`: Angular 21, login, shell responsive, tổng quan trạng thái thực, tài khoản chỉ đọc dành ADMIN, trang lộ trình; xử lý lỗi kết nối và phiên hết hiệu lực.
- `api/foundation.openapi.yaml`: hợp đồng auth/me/health/system/admin-users thực tế.
- `infra/backend.env.example`: cấu hình mẫu không chứa mật khẩu dùng thật.
- `tools/mysql-local.ps1`, `backend.ps1`, `web.ps1`: tạo/khởi động/dừng MySQL riêng và build/run/test hai ứng dụng.
- `.local/`: dữ liệu/credential phát triển sinh tự động, gitignored; không phải source hoặc artifact bàn giao công khai.

## Kết quả thực tế

| Kiểm tra | Kết quả | Bằng chứng |
| --- | --- | --- |
| MySQL riêng cổng 3307 | ĐẠT: MySQL 9.1.0, datadir trong workspace, tài khoản app riêng | Script start xác minh @@datadir trước provisioning; log ở `.local/mysql-server.log` |
| Flyway trên schema test sạch | ĐẠT: tạo users/roles/user_roles/audit_logs, version 1 | Log SecurityIntegrationTest lần đầu; V1 được validate khi chạy lại |
| Bộ test backend trên MySQL thật | ĐẠT: 12 tests, 0 failures/errors/skipped | `backend/target/surefire-reports`; 11 integration tests + 1 limiter unit test |
| Đóng gói backend | ĐẠT: executable Spring Boot JAR | `backend/target/transport-backend-0.1.0-SNAPSHOT.jar` |
| Build Angular production | ĐẠT: bundle khoảng 319.5 kB trước nén, không lỗi | `admin-web/dist/transport-admin/browser` |
| Dependency npm | ĐẠT tại thời điểm kiểm tra: 0 vulnerabilities sau override glob/minimatch | Installer npm ci với lockfile cuối; không có cam kết cho advisory tương lai |
| Browser E2E sau cập nhật cuối | ĐẠT: 4 tests, không thất bại | Playwright/Edge headless; `admin-web/test-results` |
| Restart backend với DB hiện có | ĐẠT: migration báo up to date; đăng nhập lại bằng account cũ, danh sách không bị seed lại | Log startup thứ hai và E2E sau restart |

Integration tests kiểm tra: migration, public liveness/401 khi chưa login, CSRF bắt buộc, sai password và tài khoản disabled cùng lỗi generic, đổi session ID/CSRF sau login, ADMIN list API, OPERATOR/AUDITOR bị chặn khi gọi trực tiếp API admin, phân trang/JSON/UTF-8 password length, logout hủy session và token cũ bị từ chối, status có schema thực và API thẻ chưa triển khai trả 404. Fixture chỉ ghi schema `transport_admin_test`, không sửa DB quản trị thật.

Browser tests kiểm tra: guard đưa về login, login lấy session và CSRF thật qua Angular proxy, cookie HttpOnly/SameSite=Lax, overview kết nối MySQL, danh sách account DB, reload giữ session và logout, sai password có lỗi/xóa ô nhập, giao diện khi API status mất kết nối, màn hình 390px không tràn ngang. Ảnh desktop/mobile đã được xem để kiểm tra bố cục; lỗi mạng trong ca UI được mô phỏng bằng chặn request, không phải bằng chứng outbox.

Ảnh tái tạo được tại `admin-web/test-results/login.png`, `overview.png`, `mobile.png`; không đưa dữ liệu thẻ giả vào dashboard. Session giữ trong RAM backend nên restart làm mất phiên như thiết kế.

## Mức đáp ứng kế hoạch

| Hạng mục | Mức hiện tại |
| --- | --- |
| Bước 3 dựng nền backend/web | Đã có source, chạy/build/test thực tế |
| W0 toàn bộ | Phần nền đã làm; còn hợp đồng/scope/credential terminal và thiết kế chi tiết nghiệp vụ G2 |
| WEB-01 | Login/logout/RBAC/CSRF/reload đạt phần nền; chưa chờ đủ 30 phút timeout hoặc thử scope thẻ/terminal chưa có |
| WEB-10 | Migration/restart backend đạt; backup/restore DB và journal/outbox chưa thực hiện |
| W1/W2/W3 và WEB-02..09 | Chưa triển khai/kiểm tra nghiệp vụ tương ứng |
| JavaFX ↔ backend | Chưa có API client, terminal credential, SQLite journal/outbox hoặc đồng bộ |
| JCIDE/app PIN/số dư/vé | Source giai đoạn 1 giữ nguyên trong bước này |

## Giới hạn cần biết

1. Flyway 11.7.2 cảnh báo MySQL 9.1 mới hơn dải thư viện đã thử nghiệm; migration/test thực tế đạt trên máy hiện tại. Không coi là chứng nhận mọi cấu hình MySQL; kiểm tra lại khi đổi phiên bản.
2. Đây là hệ thống chạy localhost: cookie Secure=false cho HTTP cục bộ, limiter/session trong RAM, bootstrap qua môi trường. Chưa triển khai Internet, HTTPS/reverse proxy, backup/restore, quản lý secret tập trung hoặc thu hồi phiên theo thay đổi role.
3. Kết quả 29/11 dùng bootstrap qua môi trường khi users trống. Cập nhật 30/11 theo yêu cầu người dùng: initializer mặc định tạo `admin` / `Admin@123456` trong demo localhost khi username chưa tồn tại, không đổi account đã có; có cấu hình tắt/override. OPERATOR/AUDITOR chỉ được thử bằng fixture; UI account hiện chỉ đọc, chưa CRUD W2.
4. Bảng audit mới ghi bootstrap/login thành công; chưa có audit quản trị/nghiệp vụ đầy đủ hoặc trang xem audit. Không lưu password/PIN/private key trong log/API.
5. Chưa khóa mốc stage-2-business hoặc nghiệm thu toàn bộ G1. Việc web login thành công không xác thực thiết bị Java Card và không kiểm tra PIN của thẻ.

## Công việc tiếp theo

Chốt ERD/OpenAPI G2 và credential/scope terminal, giữ snapshot/provenance rõ ràng; sau đó làm luồng phát hành: intent backend → journal JavaFX → INITIALIZE_CARD → đối chiếu → đồng bộ → web thấy một thẻ. Không thêm số dư mẫu hoặc API sửa trực tiếp ví để thay cho luồng này.

## Cập nhật initializer — 30/11/2026

Theo yêu cầu người dùng chạy IDE với MySQL 3306, AdminBootstrap tự tạo tài khoản demo `admin` / `Admin@123456` nếu username chưa tồn tại. Lưu BCrypt, cấp ADMIN và ghi audit trong transaction; restart không reset password, promote role hay bật lại tài khoản cũ. Có thể override hoặc tắt initializer. Demo password mặc định chỉ cho server loopback và JDBC MySQL local.

Đã chạy 16 backend tests (15 integration + 1 limiter), 0 failures/errors/skipped trên schema test riêng. Bổ sung ca tạo mới khi đã có nhân viên khác, password hash/role/audit, đăng nhập bằng account vừa tạo, chạy lại không tạo trùng/đổi password, không promote operator, tắt/sai cấu hình không tạo user và từ chối default password ngoài loopback. Cấu hình test dùng TEST_DB_USERNAME/TEST_DB_PASSWORD riêng để không bị ảnh hưởng user root trong cấu hình chạy thường.

Đây là bằng chứng cho initializer, không phải xác nhận đã ghi user vào MySQL 3306 của người dùng. Account được tạo ở database mà backend thực sự kết nối khi người dùng Run lại trong IDE; DB_URL mặc định vẫn là 3306. Log kiểm thử mới ở `.local/bootstrap-test.log` và `backend/target/surefire-reports`.
