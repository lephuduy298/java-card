# transport_admin:3306 — cấu hình mã hóa và nghiệm thu JCIDE

> Cập nhật: cấu hình chạy hiện tại đã dùng lại DB user/tài khoản web ban đầu và các lệnh Run thông thường. Xem [hướng dẫn65](65-chay-binh-thuong-ma-hoa-db-va-tai-khoan-cu.md). Các cổng web, tài khoản riêng và runtime trong báo cáo bên dưới là cấu hình nghiệm thu trước đó; không chạy lại script reset để khởi động hằng ngày.

## Kết quả

Đã tạo lại schema `transport_admin` trên MySQL `127.0.0.1:3306`, xóa dữ liệu cũ **không sao lưu** theo xác nhận của người dùng. Không migration dữ liệu cũ. Backend cổng 8080 hiện chạy chế độ encrypted và dùng chính schema này. Nghiệm thu toàn luồng trên production CAP trong VM native JCIDE riêng đạt PASS.

| Thành phần | Giá trị hiện tại |
|---|---|
| Web và backend | http://127.0.0.1:8080 |
| MySQL | 127.0.0.1:3306 / transport_admin |
| Tài khoản DB ứng dụng | crypto_admin_demo; chỉ được cấp quyền trên transport_admin |
| Bridge của bản demo này | http://127.0.0.1:18768 |
| VM thẻ mới | 19225; cổng phụ 19226/19235/19750/19751 |
| Reader | JCIDE transport_admin (isolated TCP) |
| Tài khoản web | demo_admin / demo_user; mật khẩu trong `.local/admin-encrypted-demo/access.txt` |
| Thẻ mới | TC2026000001 |
| Handle | ca0a2f4cd063c422f4a41e0855a6b622 |
| PIN sau nghiệm thu | 654321 |
| Số dư sau nghiệm thu | 155.000 VND |

Mở web ở **8080** để dùng đúng bản giao diện đã cấu hình bridge 18768. Bản web/bridge cũ đang mở bằng IDE không được dùng làm cấu hình nghiệm thu cho thẻ này. Không chạy lại cấu hình backend bản rõ của IDE trên DB đã mã hóa; guard mới sẽ từ chối khởi động.

## Phạm vi thay đổi

- `StorageConfiguration`: cho phép transport_admin khởi tạo khi schema rỗng hoặc mở lại khi marker phiên bản 1 hợp lệ. Schema có dữ liệu cũ nhưng chưa có marker vẫn bị từ chối; không tự chuyển dữ liệu.
- Chặn backend chạy chế độ bản rõ khi DB đã có marker mã hóa, tránh cấu hình IDE cũ ghi lẫn bản rõ.
- `EncryptedDemoRuntime`: giữ nguyên mặc định demo 3312/18195/18767/19125; thêm lựa chọn tường minh `deployment=transport_admin` cố định 3306/8080/18768/19225. Runtime xác nhận cả tên schema và cổng MySQL trước nghiệm thu.
- `NativeJcvmT0`: chỉ thêm cổng loopback 19225 vào danh sách VM test/demo được phép. Không kết nối PC/SC hoặc reader hiện tại.
- Web build được sao chép vào thư mục riêng và thay URL bridge trong bản sao. Không sửa mặc định URL bridge trong nguồn ứng dụng.
- Khóa MySQL và khóa authority riêng trong `.local/admin-encrypted-demo/`; thông tin đăng nhập ở file riêng được gitignore. Không ghi khóa dữ liệu vào báo cáo.

Script triển khai: `tools/start-admin-encrypted-demo.ps1 -ResetTransportAdmin`. Đây là thao tác khởi tạo một lần, không phải lệnh chạy hằng ngày: script từ chối khi đã có state hoặc marker mã hóa, không tự xóa lại DB đã nghiệm thu.

Trước thao tác DROP, script kiểm tra loopback/cổng/tên schema, định danh MySQL server, chủ sở hữu backend8080, các cổng VM mới; build CAP/backend/desktop/web và compile runtime. Chỉ dừng đúng backend dự án để thay cấu hình. SQL phá hủy chỉ áp dụng `DROP DATABASE transport_admin`, rồi tạo lại schema và principal riêng; không dừng MySQL và không xóa các schema khác.

Một lần triển khai dừng tại kiểm tra cổng 8080 chưa nhả ngay sau khi tiến trình backend cũ đã dừng; chưa có thao tác DROP. `-ResumePrepared` chỉ cho phép tiếp tục ở phase `prepared`, cùng MySQL server, DB chưa có marker và chưa có VM/runtime mới. Đã bổ sung chờ cổng nhả trước khi tiếp tục. Đây là kiểm soát bước chuẩn bị môi trường, không phải tính năng phục hồi thẻ.

## Nghiệm thu

| Nhóm kiểm tra | Kết quả và bằng chứng |
|---|---|
| Backend mã hóa | **42 tests PASS**: AES-GCM, key ring, adapter, ảnh, encrypted MySQL integration; schema rỗng/legacy/version và chặn startup bản rõ. `backend-crypto.log` |
| Desktop | **167 tests PASS**, không lỗi hoặc bỏ qua. `desktop-tests.log` |
| Applet source | Toàn bộ nhóm trong `tools/test-applet.ps1` PASS, gồm khóa/PIN, hồ sơ/ảnh, tài chính và feature. Đây là source harness, phân biệt với native CAP bên dưới. `applet-tests.log` |
| Native JCIDE test riêng | `tools/test-native-storage-crypto.ps1 -FinancialDemo` PASS: provider/KDF/key envelope, OAEP, trạng thái/vé/biên nhận, PIN đổi/reset giữ ciphertext, phát hiện sửa bản ghi, feature nhận diện. `native-tests.log` |
| Production CAP + DB đích | Nghiệm thu trực tiếp CAP native19225 → CardClient/services → bridge/API8080 → transport_admin3306 PASS; không dùng source doubles cho chặng này. `runtime.log`, `acceptance.json` |
| Browser chức năng | **2 PASS**: ADMIN tra cứu/hồ sơ/ảnh/báo cáo; USER số dư/lịch sử và ADMIN API403. Chạy trên chính backend8080 trong nghiệm thu native. `runtime.log` |
| Browser cấu hình | **1 PASS**: bundle dùng bridge18768, bridge trỏ backend8080/đúng reader, từ chối Origin4200, hiển thị hồ sơ/SĐT/ảnh. `browser-environment.log` |
| Kiểm tra DB | 57 trường văn bản/ảnh thuộc mapping được kiểm tra; mọi giá trị khác NULL có envelope `tdb1:` hoặc binary `TDBC`, không phát hiện giá trị ngoài envelope. `database-audit.txt`, `database-audit-summary.log` |
| Bảo toàn JCIDE | PID và thời điểm khởi động JCIDE9024/native12988 cùng VM demo trước23264 không đổi. `health.log`, `preserved-processes.json` |

Các file bằng chứng ở `.local/admin-encrypted-demo/`.

### Luồng nghiệp vụ đã chạy trên DB đích

1. Phát hành với hồ sơ và SĐT; cấp khóa tín dụng RSA-OAEP; đổi PIN lần đầu 111111 → 123456.
2. USER nạp 500.000 và 100.000; mua hai vé 200.000; ca thiếu tiền bị từ chối không trừ ví.
3. Gửi lại cùng UUID không ghi thẻ lần nữa; thay nội dung cùng UUID và dùng tài khoản không sở hữu bị từ chối.
4. Qua xe buýt có vé không thu phí; metro không đúng tuyến và không cho phép ví bị từ chối; ba lượt metro trả ví, mỗi lượt 15.000.
5. ADMIN sửa hồ sơ và ảnh; nội dung đọc lại từ native card khớp dữ liệu chuẩn bị đã giải mã từ DB; giữ nguyên SĐT.
6. Đổi PIN 123456 → 234567; PIN cũ bị từ chối. ADMIN reset, bắt buộc đổi PIN 111111 → 654321; hồ sơ/ảnh/ví vẫn đúng.
7. Đọc lại thẻ và báo cáo: tổng nạp 600.000, phí vé 400.000, phí đi lại 45.000, số dư **155.000**.

Ảnh giao diện nghiệm thu: `.local/admin-encrypted-demo/admin-card.png`.

CAP được nạp cho lần này có SHA256 `73b2acf6626e23f3d91e0f00d86adaeb1a76d9253ed82a8aff48c2818b02c91a`, được ghi lại trong manifest nghiệm thu. Không khẳng định CAP build khác thời điểm có cùng hash.

## Cách tự kiểm tra

```powershell
./tools/admin-encrypted-demo-status.ps1
./tools/audit-admin-encryption.ps1
```

Trong MySQL Workbench, chọn kết nối 3306 và chạy:

```sql
USE transport_admin;
SELECT @@port, DATABASE();
SELECT card_handle, full_name, birth_date, phone_number FROM card_profiles;
SELECT card_handle, balance, pass_bookings FROM card_wallets;
SELECT card_handle, OCTET_LENGTH(content), HEX(LEFT(content,4)) FROM card_photos;
```

Tên/SĐT/số dư có tiền tố `tdb1:`; đầu ảnh là hex `54444243` (`TDBC`). Đối chiếu với hồ sơ và số dư hiển thị trên web8080. Các ID/trạng thái/metadata kỹ thuật vẫn có thể đọc được; không phải mọi cột đều thuộc phạm vi mã hóa. Trường NULL hoặc bảng rỗng không chứng minh đã chạy luồng tương ứng; audit envelope được kết hợp với kiểm thử mã hóa và nghiệm thu nghiệp vụ bên trên.

## Giới hạn đã chốt

Demo chỉ dùng JCIDE; không mở rộng sang thẻ vật lý, mất điện hoặc refresh/phục hồi snapshot thẻ. Không chạy thao tác lên reader JCIDE hiện tại. Không reset PIN hay phát hành lại thẻ cũ trong phiên đó. Dữ liệu demo mới trong DB3306 tương ứng với **thẻ mô phỏng mới19225**, không tương ứng với dữ liệu của thẻ cũ.

Các dịch vụ mới được giữ chạy để trình diễn. Trạng thái PASS mô tả thời điểm nghiệm thu; dùng script status để kiểm tra trạng thái hiện tại. Script khởi tạo một lần không phục hồi toàn bộ môi trường sau shutdown.
