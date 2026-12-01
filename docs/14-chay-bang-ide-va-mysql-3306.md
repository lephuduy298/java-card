# Chạy bằng IDE với MySQL có sẵn trên cổng 3306

Theo lựa chọn người dùng ngày 30/11/2026, cách chạy chính là Run/Debug từ IDE và dùng MySQL hiện có trên cổng 3306. Backend mặc định đã đổi về `127.0.0.1:3306/transport_admin`. Không cần chạy script PowerShell để khởi động backend/Angular.

## Vì sao trước đó có 3307?

Trong lần triển khai nền, MySQL riêng được tạo ở `.local/mysql-data`, cổng 3307 để không chạm instance/database hệ thống. Đây là instance khác, không phải đổi cổng MySQL đã cài. Dữ liệu/tài khoản ở 3307 không tự xuất hiện trên 3306. Bản thử cũ được giữ nguyên và chưa di chuyển dữ liệu. Test tích hợp vẫn mặc định dùng schema thử `transport_admin_test` ở 3307 để tránh xóa fixture trên DB quản trị.

| Thành phần | Cổng khi chạy theo cách chính |
| --- | --- |
| MySQL đang có | 3306 |
| Backend Java | 8080 |
| Angular | 4200 |
| MySQL riêng cũ, tùy chọn | 3307 |

## 1. Chuẩn bị MySQL bằng Workbench

1. Mở kết nối MySQL hiện có ở localhost:3306 trong MySQL Workbench.
2. Nếu server chưa chạy, khởi động đúng service MySQL qua Windows Services hoặc Server Administration bằng quyền của bạn. Workbench là chương trình quản lý, mở Workbench không tự bảo đảm server đã chạy.
3. Tạo schema mới tên `transport_admin`, charset `utf8mb4`. Không chọn database dự án khác làm nơi migration.
4. Chọn user database có quyền kết nối và tạo/đọc/ghi bảng trong schema này. Có thể cấp tài khoản ứng dụng riêng qua phần Users and Privileges của Workbench. Tên mặc định cấu hình là `transport_app`, nhưng bạn phải đổi DB_USERNAME nếu dùng user khác.

Không cần tự tạo bảng hoặc chép SQL migration để chạy tay: Flyway chạy V1 khi backend khởi động thành công. Không sử dụng mật khẩu trong `.local/local-stack.json` để kết nối MySQL 3306 trừ khi chính bạn đã tạo user tương ứng ở instance đó.

## 2. Mở backend như Maven project

Mở/import `backend/pom.xml` trong IDE, chọn JDK 21 và đợi Maven tải/đồng bộ dependency. IDE cần Internet nếu cache của IDE chưa có thư viện; cache `.m2` trong repository dùng cho script không tự cấu hình Maven của IDE.

Main class để Run/Debug:

```text
vn.transport.backend.TransportBackendApplication
```

File: `backend/src/main/java/vn/transport/backend/TransportBackendApplication.java`. Working directory chọn thư mục `backend`. Không chạy class này như một file Java rời chưa import dependencies Maven.

## 3. Cấu hình môi trường trong IDE

Điền trong Environment variables của run configuration, không sửa password vào source hoặc chia sẻ run configuration chứa secret:

| Biến | Giá trị |
| --- | --- |
| DB_URL | Có thể bỏ trống để dùng mặc định 3306; nếu điền: `jdbc:mysql://127.0.0.1:3306/transport_admin?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true` |
| DB_USERNAME | User MySQL trên instance 3306 của bạn |
| DB_PASSWORD | Mật khẩu MySQL của user trên |
| BOOTSTRAP_ADMIN_ENABLED | Không cần điền; mặc định `true`. Đặt `false` để tắt initializer |
| BOOTSTRAP_ADMIN_USERNAME | Không cần điền; mặc định `admin` |
| BOOTSTRAP_ADMIN_PASSWORD | Không cần điền cho demo localhost; mặc định công khai `Admin@123456`. Có thể thay bằng mật khẩu riêng ít nhất 12 ký tự, tối đa 72 byte UTF-8 |

DB_PASSWORD là mật khẩu database; BOOTSTRAP_ADMIN_PASSWORD là mật khẩu đăng nhập website. Cả hai không phải PIN thẻ. Sau Flyway, initializer tạo user ADMIN cùng password hash BCrypt và audit nếu username cấu hình chưa tồn tại, kể cả khi đã có các nhân viên khác. Nếu username đã tồn tại, không đổi password/role/trạng thái. Thay bootstrap password không phải thao tác reset password.

Mật khẩu demo mặc định chỉ được chấp nhận khi backend bind loopback và JDBC trỏ MySQL local; cấu hình host khác phải đặt password riêng hoặc tắt initializer. Không ghi password ra log. Nếu IDE còn giữ BOOTSTRAP_ADMIN_USERNAME/PASSWORD đã đặt trước thì các giá trị đó ưu tiên hơn mặc định; bỏ override nếu muốn khởi tạo tài khoản demo mới.

Nếu từng đặt DB_URL ở môi trường hệ thống/IDE là 3307, sửa hoặc bỏ override đó: biến môi trường ưu tiên hơn default trong application.yml. IDE không tự đọc `.local/local-stack.json` và không cần gọi `tools/backend.ps1`.

## 4. Chạy Java trong IDE

- IntelliJ IDEA: import Maven, mở main class rồi bấm Run cạnh main. Trong Run → Edit Configurations, chọn cấu hình đó, JDK 21 và thêm Environment variables (có thể cần Modify options). Loại Application thông thường cũng chạy được; không bắt buộc loại Spring Boot nếu phiên bản IDE không có.
- VS Code: dùng Java extensions, mở project để Java language server import Maven, chọn Run/Debug ở main class. Điền env trong cấu hình Java debugger riêng, không commit password.
- Eclipse/STS: import Existing Maven Projects ở `backend`, chọn main class và Run As → Java Application hoặc Spring Boot App nếu có; cấu hình tab Environment trong Run Configurations.

Backend cần chạy trên `127.0.0.1:8080`. Lỗi Unknown database nghĩa là chưa tạo schema; Access denied thường do user/password/quyền của instance 3306; Communications link failure thường do server/cổng chưa truy cập được. Không cần đổi cổng MySQL hệ thống để sửa các lỗi này.

## 5. Chạy Angular từ giao diện IDE

Mở thư mục `admin-web`, chọn Node.js 22.16 hiện có. Dependency đã được cài trong lần triển khai; khi cần cài lại, dùng thao tác Install dependencies/npm install của IDE theo package-lock (ưu tiên npm ci nếu IDE hỗ trợ lựa chọn).

Chọn script **start** trong `admin-web/package.json` rồi bấm Run:

- IntelliJ/WebStorm có hỗ trợ JavaScript/Node.js: dùng nút Run cạnh script `start` hoặc tạo run configuration loại npm, package.json trỏ tới `admin-web/package.json`, command `run`, script `start`.
- VS Code: trong NPM Scripts ở Explorer, mở package.json của admin-web và bấm Run ở `start`.
- IDE Java không có hỗ trợ Angular/npm: dùng IDE frontend có npm scripts UI như VS Code cho thư mục admin-web. Không cần gõ lệnh trong terminal nhưng vẫn cần Node/npm để IDE chạy Angular CLI.

Mở [website](http://127.0.0.1:4200). Angular proxy `/api` đến backend 8080. Sau khi Run backend với schema/user DB đúng, tài khoản mới mặc định là `admin` / `Admin@123456` (hoặc override của bạn); account cũ vẫn dùng password cũ. Dùng nút Stop của IDE để dừng ứng dụng. Không cần mở JCIDE/JavaFX khi chỉ tra cứu website; để phát hành, Run DesktopLauncher và nạp applet protocol 2 theo [tài liệu 15](15-phat-hanh-the-va-xem-tren-web.md).

## Phạm vi xác minh

Source đã đổi default về 3306 và tài liệu đã cập nhật. Chưa kết nối hoặc tạo schema/user trong MySQL 3306 của bạn vì chưa có cấu hình/quyền truy cập do bạn cung cấp. Không coi các test trước trên 3307 là bằng chứng cấu hình 3306 đã chạy. Các bước giao diện phụ thuộc IDE/phiên bản thực tế; cần đối chiếu nếu tên menu khác.

Tham khảo: [IntelliJ run configuration](https://www.jetbrains.com/help/idea/run-debug-configuration-spring-boot.html), [VS Code Java debugging](https://code.visualstudio.com/docs/java/java-debugging), [IntelliJ npm scripts](https://www.jetbrains.com/help/idea/running-and-debugging-node-js.html).
