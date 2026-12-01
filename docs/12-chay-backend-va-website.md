# Chạy nền backend và website quản trị

Cập nhật 30/11/2026: cách chạy chính đã đổi sang [IDE và MySQL 3306](14-chay-bang-ide-va-mysql-3306.md) theo lựa chọn người dùng. Backend mặc định 3306. Các lệnh dưới đây là **phương án tùy chọn cho instance thử riêng 3307**, không phải yêu cầu bắt buộc để sử dụng dự án. Dữ liệu 3307 trước đây vẫn giữ nguyên, chưa chuyển sang MySQL 3306.

## Phạm vi đã triển khai

Bước 3 “Dựng nền backend và website” đã có source: Java/Spring Boot, Angular, MySQL, Flyway migration, đăng nhập/logout bằng session, CSRF, ADMIN/OPERATOR/AUDITOR, API danh sách tài khoản chỉ đọc dành ADMIN, tổng quan trạng thái database và trang lộ trình. Cập nhật tiếp theo: phát hành/danh sách/chi tiết thẻ, credential terminal và journal JavaFX đã có theo tài liệu 15/16; nạp tiền, transaction API và outbox tiền/vé chưa có. Phần dưới giữ hướng dẫn nền/backend.

Chỉ dùng web thì không cần mở JCIDE/JavaFX. Để phát hành cần applet mới protocol 2 và JavaFX mới theo tài liệu 15. Không có số dư hoặc giao dịch tài chính mẫu giả làm dữ liệu đã đồng bộ.

## Phiên bản đã dùng

| Thành phần | Phiên bản |
| --- | --- |
| JDK | 21.0.6 |
| Spring Boot | 3.5.16 |
| Maven | 3.9.11 |
| Angular core/compiler | 21.2.26 |
| Angular CLI/build | 21.2.31 |
| TypeScript | 5.9.3 |
| Node.js / npm | 22.16.0 / 10.9.2 |
| MySQL trên máy phát triển | 9.1.0, instance riêng cổng 3307 |
| Flyway / Connector/J | 11.7.2 / 9.7.0 do Spring Boot quản lý |

Angular 21 được chọn để tương thích Node 22.16 đang có, theo [bảng tương thích Angular](https://angular.dev/reference/versions). Spring Boot 3.5 hỗ trợ JDK 21 theo [yêu cầu hệ thống chính thức](https://docs.spring.io/spring-boot/3.5/system-requirements.html). Package-lock được giữ để cài lặp lại; glob 14.0.6/minimatch 11.0.9 được override để khắc phục advisory trong tooling CLI. Không dùng `npm audit fix --force` đổi Angular xuống major khác.

Flyway 11.7.2 phát cảnh báo MySQL 9.1 mới hơn dải đã thử nghiệm của thư viện. Migration và test trên instance 9.1 thực tế đã chạy; không coi đây là chứng nhận hỗ trợ mọi phiên bản MySQL. Khi thay server/toolchain cần kiểm tra migration và bộ test lại.

## Tùy chọn: khởi động stack riêng 3307 bằng script

Mở PowerShell tại thư mục gốc:

```powershell
cd D:\download\java_card\public_transport_card
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
```

### 1. Khởi động MySQL riêng của dự án

```powershell
.\tools\mysql-local.ps1 start
# Nếu MySQL được cài ở thư mục khác:
# .\tools\mysql-local.ps1 start -MySqlHome 'C:\duong-dan\MySQL Server'
```

Script dùng binaries MySQL đã cài, không cần Docker. Tạo datadir trong `.local/mysql-data`, bind `127.0.0.1:3307`; không đổi service/port 3306 hoặc database hiện có. Tạo hai schema `transport_admin` và `transport_admin_test`, tài khoản DB riêng và mật khẩu ngẫu nhiên cho root/app/admin web. Dữ liệu và secret chỉ ở `.local/` đã gitignore; không gửi hoặc commit thư mục này.

`--initialize-insecure` chỉ dùng để khởi tạo datadir mới; script đặt mật khẩu root trong bước provisioning trước khi báo ready. Nếu khởi tạo bị ngắt, không tự xóa datadir hoặc cấu hình. Kiểm tra `.local/mysql-initialize.log`, `.local/mysql-server.log` và trạng thái hiện có để phục hồi. Cổng đã dùng bởi server khác sẽ không bị sửa nếu không xác minh đúng datadir. Instance này chỉ phục vụ phát triển cục bộ; không mở ra mạng hoặc dùng tài khoản có quyền migration cho triển khai thật.

### 2. Khởi động backend — terminal thứ nhất

```powershell
.\tools\backend.ps1 run -UseProjectMySql
```

Backend ở `http://127.0.0.1:8080`. Switch `-UseProjectMySql` chọn rõ instance thử 3307 và credential từ local-stack; không có switch thì backend dùng default 3306 hoặc DB_URL bạn cấu hình, không tự đọc password/admin của 3307 cho luồng run. Flyway tạo các bảng nền. Initializer tạo ADMIN bằng BCrypt nếu username cấu hình chưa tồn tại, restart không reset password/role hoặc tạo trùng account.

Đường dẫn liveness: `http://127.0.0.1:8080/api/v1/health`. Trạng thái database thực tế chỉ có trong `/api/v1/system/status` sau đăng nhập.

### 3. Khởi động Angular — terminal thứ hai

```powershell
.\tools\web.ps1 install  # npm ci, chỉ cần lần đầu hoặc khi lockfile thay đổi
.\tools\web.ps1 run
```

Mở [website cục bộ](http://127.0.0.1:4200). Dùng cùng hostname `127.0.0.1` xuyên suốt để tránh cookie bị chia giữa localhost và IP. `/api/**` được proxy tới backend; không cần CORS mở rộng. Giữ hai terminal backend/Angular đang chạy. Lần tải dependency đầu cần Internet.

### 4. Lấy tài khoản đăng nhập cục bộ

Riêng phương án script `-UseProjectMySql` ở 3307: username là `admin`, password ngẫu nhiên từ MySQL setup được truyền qua môi trường, ghi đè demo default. Cách IDE ở 3306 không đọc file này, dùng `admin` / `Admin@123456` khi tạo mới và không có override. Xem **chỉ mật khẩu admin web của stack 3307** bằng lệnh trên máy bạn:

```powershell
(Get-Content .local/local-stack.json -Raw | ConvertFrom-Json).adminPassword
```

Không dùng PIN `123456` để đăng nhập website. Không chia sẻ toàn bộ file local-stack.json vì có cả mật khẩu DB/root. File giữ cấu hình phát triển, không phải hệ thống quản lý secret cho môi trường triển khai. Không có tính năng đổi/reset mật khẩu trên website ở bước nền này.

### 5. Dừng và mở lại

Trong hai terminal web/backend, bấm Ctrl+C. Dừng MySQL riêng bằng:

```powershell
.\tools\mysql-local.ps1 stop
```

Mở lại theo thứ tự MySQL → backend → Angular. Dữ liệu/tài khoản nằm trong MySQL datadir và không mất khi dừng/mở lại. Session hiện lưu trong RAM backend, mất khi backend restart hoặc hết hạn sau 30 phút không hoạt động; khi đó đăng nhập lại.

## Dùng MySQL có sẵn 3306 từ IDE

Cách chính ở tài liệu 14: tạo schema `transport_admin` utf8mb4 bằng Workbench, cấu hình DB user/password trong IDE, bấm Run main class và Run npm script start. Initializer mặc định tạo `admin` / `Admin@123456` cho demo localhost nếu username chưa tồn tại; có thể override hoặc tắt bằng BOOTSTRAP_ADMIN_ENABLED=false. `infra/backend.env.example` mô tả biến tùy chỉnh, không tự nạp như `.env`. Không commit password riêng/run configuration có secret. Credential 3307 không tự dùng cho 3306.

Tests bắt buộc dùng schema riêng tên `transport_admin_test`, không dùng schema có dữ liệu quản trị. Cấu hình `TEST_DB_URL`, `TEST_DB_USERNAME`, `TEST_DB_PASSWORD` nếu cần; mặc định user test là `transport_app`, không lấy user root của cấu hình chạy thường. Fixture chỉ xóa/tạo nhân viên thử trong schema test sau khi xác minh đúng tên DB. Không chạy tests vào database có dữ liệu cần giữ.

## Kiểm thử và build

```powershell
.\tools\backend.ps1 test       # MySQL đang chạy, dùng transport_admin_test
.\tools\backend.ps1 package    # tạo backend/target/transport-backend-0.1.0-SNAPSHOT.jar
.\tools\web.ps1 build          # admin-web/dist/transport-admin/browser
# Với backend/Angular đang chạy:
.\tools\web.ps1 test           # Edge headless; dùng tài khoản admin cục bộ
```

Playwright dùng Microsoft Edge đã cài, không tự tải browser. Nếu dùng tài khoản môi trường khác thì đặt E2E_USERNAME/E2E_PASSWORD thay cho đọc local-stack. Test UI có 4 lần đăng nhập đúng/sai tổng cộng theo kịch bản; bộ giới hạn đăng nhập W0 là 5 lần/IP/5 phút, tính cả đăng nhập thành công. Khi chạy lại quá nhanh có thể nhận 429; chờ hết cửa sổ hoặc restart backend phát triển. Không dùng cách restart để thay chính sách triển khai thật.

Ảnh UI được tạo tại `admin-web/test-results/login.png`, `overview.png`, `mobile.png`. Test không quay trace hoặc lưu mật khẩu vào ảnh/log. Báo cáo backend ở `backend/target/surefire-reports`. Kết quả thực tế ở [tài liệu 13](13-ket-qua-nen-backend-va-website.md).

## API và phân quyền nền

Đặc tả endpoint đã triển khai: [OpenAPI foundation](../api/foundation.openapi.yaml). Endpoint phát hành/cards đã có OpenAPI issuance bổ sung; tiền/vé trong tài liệu 11 vẫn là kế hoạch.

| Đường dẫn | Quyền |
| --- | --- |
| GET `/api/v1/health`, `/api/v1/auth/csrf` | Công khai; csrf tạo session ẩn danh để đăng nhập |
| POST `/api/v1/auth/login` | Có session ẩn danh và CSRF hợp lệ |
| POST `/api/v1/auth/logout` | CSRF hợp lệ; hủy session |
| GET `/api/v1/me`, `/api/v1/system/status` | ADMIN/OPERATOR/AUDITOR |
| GET `/api/v1/admin/users` | ADMIN; danh sách chỉ đọc, không trả password hash |

Cookie TRANSPORT_SESSION HttpOnly/SameSite=Lax, đổi session ID sau login; CSRF token trong RAM frontend, đổi sau login/logout. Session được tạo và kiểm tra ở backend. Không lưu cookie đăng nhập hoặc password trong localStorage. Local HTTP dùng Secure=false; trước triển khai ngoài localhost phải bật HTTPS/Secure cookie, cấu hình host/proxy và kiểm tra lại bảo mật. Rate limiter chỉ trong RAM cho một backend, chưa dùng được như limiter chia sẻ nhiều máy. Tài khoản disabled bị chặn khi đăng nhập; quản lý/thu hồi phiên khi thay quyền là việc W2, chưa có UI chỉnh tài khoản.

Cập nhật W1: backend mới tạo credential HTTP quầy ở .local/terminal-credentials.properties và terminal issuance API kiểm tra credential cùng staff scope; quy trình ở tài liệu 15. DB giữ password hash của nhân viên web, tuyệt đối không phải PIN/hash PIN của thẻ. Bảng audit ghi bootstrap/login và reserve/confirm phát hành; audit quản trị/nghiệp vụ đầy đủ bổ sung W2.
