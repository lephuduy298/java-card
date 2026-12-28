# Chạy bình thường với mã hóa, DB và tài khoản ban đầu

Tài liệu này thay thế phần hướng dẫn khởi động runtime nghiệm thu trong tài liệu63/64. Không cần dùng tài khoản DB `crypto_admin_demo` hay tài khoản web `demo_admin` để chạy dự án.

## Cách chạy

Giữ MySQL3306 đang chạy. JavaFX tự khởi động VM riêng19225 và nạp CAP nếu VM chưa chạy; xem [bổ sung tự khởi động VM](66-tu-khoi-dong-vm-jcide-rieng.md). Tại thư mục dự án, mở ba terminal:

```powershell
./tools/backend.ps1 run
./tools/web.ps1 run
./tools/desktop.ps1 run
```

Hoặc chạy đúng các entry point bình thường trong IDE:

1. Backend: `vn.transport.backend.TransportBackendApplication`.
2. Angular: npm script `start`.
3. JavaFX: `vn.transport.desktop.ui.DesktopLauncher`.

Working directory nằm trong checkout như trước. Không phải truyền profile encrypted, tên tài khoản DB mới, mật khẩu demo mới hay chạy script reset DB. Backend tự chọn default profile `local-encrypted` khi không đặt active profile khác. Test dùng profile riêng, không bị ép sử dụng DB vận hành.

| Thành phần | Cấu hình hiện tại |
|---|---|
| Website | http://127.0.0.1:4200 |
| Backend | http://127.0.0.1:8080 |
| MySQL | 127.0.0.1:3306 / transport_admin |
| DB username/password | Giữ `DB_USERNAME`/`DB_PASSWORD` ban đầu trong application.yml hoặc override DB_* của người dùng; mặc định username root |
| Đăng nhập web | admin / Admin@123456, theo cấu hình bootstrap ban đầu |
| JavaFX bridge | 127.0.0.1:18768 |
| Thẻ riêng | native JCIDE TCP19225; reader `JCIDE transport_admin (isolated TCP)` |

Tài khoản `admin` đã được tạo lại bằng bootstrap bình thường vì dữ liệu tài khoản cũ đã bị xóa ở bước triển khai trước. Lần khởi động sau giữ nguyên mật khẩu và vai trò; không reset tài khoản mỗi lần Run. Các tài khoản `demo_user`/`demo_other` đã có từ nghiệm thu vẫn là fixture cho kiểm thử USER và không phải tài khoản bắt buộc để chạy ứng dụng.

Phiên JCIDE gốc và JavaFX/bridge8765 đang mở không bị chuyển sang thẻ mới hoặc cài lại CAP. JavaFX chạy từ mã nguồn hiện tại chỉ kết nối VM riêng19225. Nếu chưa có VM, helper tạo một VM riêng mới và nạp CAP; nếu VM đã chạy và đúng chủ sở hữu, helper giữ nguyên thẻ. Không tự rơi về PC/SC, xóa DB, cài đè thẻ hay phục hồi snapshot. VM mới chứa thẻ chưa phát hành; cần phát hành thẻ mới trên web, không dùng lại PIN của thẻ từ VM đã tắt.

## Khóa và cấu hình mã hóa

`application-local-encrypted.yml` bật mã hóa và locations Flyway tương ứng, dùng lại đúng hai file đã bảo vệ dữ liệu/thẻ hiện có:

- `.local/admin-encrypted-demo/database.keys`: AES-GCM và chỉ mục HMAC cho MySQL.
- `.local/admin-encrypted-demo/authority.key`: authority của các thẻ demo đã enrollment.

Các đường dẫn có tiền tố `project:` được tìm theo root dự án, dùng được khi IDE đặt working directory ở root hoặc module backend. Có thể override bằng `DB_STORAGE_KEY_FILE`/`TOP_UP_AUTHORITY_KEY_FILE` nếu cần, không phải nhập lại cho lần chạy hiện tại. Không tạo khóa thay thế khi thiếu file khóa. Thông tin kết nối MySQL ban đầu được giữ nguyên, mật khẩu MySQL không dùng thay khóa mã hóa.

Backend từ chối mở schema đã có marker bằng chế độ bản rõ. Việc thay user DB sang root không thay khóa MySQL, vì vậy không cần mã hóa lại dữ liệu hiện tại. Trong lần chỉnh này không DROP/TRUNCATE schema và không thay khóa.

JavaFX dùng credential quầy/bus/metro ban đầu trong `.local/*terminal-credentials.properties`, được TerminalBootstrap đăng ký lại vào schema hiện có. Journal của lần chạy thẻ riêng ở `.local/normal-run/issuance.sqlite`, không mở hay chỉnh journal gắn với cửa sổ JavaFX cũ.

## Thay đổi mã nguồn

- Thêm default profile local-encrypted; giữ các giá trị DB_* và bootstrap ban đầu.
- Thêm resolver `ProjectFiles` cho file khóa để Run từ IDE/module nhất quán.
- JavaFX mặc định dùng `NativeSimulatorTransport`/T=0 tại loopback19225. Adapter dựa trên giao thức đã kiểm thử native, giới hạn cổng và không gọi PC/SC.
- Đồng bộ URL bridge18768 giữa Angular, JavaFX và cấu hình CustomerCardRelay của backend local. CORS bridge cho web4200 như cách dùng bình thường.
- Cập nhật test/hướng dẫn vốn tham chiếu bridge8765 hoặc mật khẩu của stack3307. Không thay chính sách quyền, thuật toán mã hóa, PIN, phí hay nghiệp vụ mua vé.

## Bằng chứng nghiệm thu

File kết quả nằm trong `.local/normal-run/`.

| Kiểm tra | Bằng chứng |
|---|---|
| Backend mã hóa và mặc định local | `backend-tests.log`: **44 PASS**, gồm mặc định DB3306/root/admin/encrypted, profile test tách biệt, schema guard, cipher/key ring và encrypted MySQL integration |
| Desktop | `desktop-tests.log`: **169 PASS**, gồm reader riêng không chọn được PC/SC và wire từ chối cổng ngoài19225 |
| Build web | `web-build.log`: PASS |
| JavaFX UI | `javafx-tests.log`: **3 PASS** — nhận diện/lỗi mã hóa, phiên khách hàng, đổi PIN. Các ca này dùng fixture riêng, không tác động thẻ hiện tại |
| Backend chạy bình thường | `backend.log`: TransportBackendApplication, không truyền profile/DB mới, default local-encrypted, bootstrap tạo admin |
| Restart bình thường | `backend-restarted.log`, `backend-final.log`: dùng lại DB/khóa; bootstrap báo giữ nguyên account credentials/roles |
| DB user thực tế | `db-connection-evidence.log`: MySQL3306 / transport_admin, **5 connection pool dùng root** |
| Thẻ native + trạm | `stations.log`, `stations-pass.txt`: transport thật19225 + BackendClient/TravelService thật + credential thiết bị ban đầu; không PIN khi qua trạm |
| Nghiệp vụ web/API + JavaFX thật | `acceptance.log`, `acceptance.json`: PASS; không khởi động backend nhúng trong harness |
| Audit DB sau ghi | `database-audit.txt`, `database-audit-summary.log`: **57 trường văn bản/ảnh**, mọi ô khác NULL có envelope mã hóa |
| Trình duyệt live | `browser-live.log`: ADMIN và USER trên web4200; profile/ảnh/số dư/báo cáo, CORS bridge thật, từ chối ADMIN API cho USER |
| Hồi quy giao diện | **75 PASS**: 4 ca foundation đăng nhập/cookie/logout/mobile đạt trong `web-regression-final.log`; 71 ca còn lại đạt trong `web-fixtures-final.log`. **13 ca cần harness riêng được skip** ở lệnh hồi quy, không tính là PASS; hai ca encrypted ADMIN/USER được chạy live riêng bên trên |

### Các thao tác thực tế trong lần nghiệm thu này

- Giữ đúng handle thẻ đã có `ca0a2f4cd063c422f4a41e0855a6b622` và dữ liệu mã hóa, không phát hành đè lên thẻ.
- Đọc lại hồ sơ, ảnh, PIN và ví trên native simulator sau khi đổi chủ kết nối từ runtime nghiệm thu sang JavaFX bình thường.
- Bus có vé: phí0; metro không được dùng ví: REJECTED; metro cho dùng ví:15.000, số dư155.000 →140.000.
- Đăng nhập bằng `admin`/mật khẩu ban đầu. Chuẩn bị phiếu phát hành rồi hủy trước ghi để xác nhận quyền và API; không ghi đè thẻ hiện có. Luồng phát hành đầy đủ trên production CAP đã được nghiệm thu ở tài liệu64; không gọi phiếu nháp này là lần phát hành native mới.
- USER fixture nạp215.000, gửi lại đúng UUID không nạp thêm, thay nội dung cùng UUID và tài khoản không sở hữu bị từ chối.
- USER mua vé xe buýt200.000; không dùng tiền mặt. Số dư cuối **155.000**.
- ADMIN sửa hồ sơ và ảnh qua đúng JavaFX bridge18768; SĐT được giữ nguyên.
- Đổi PIN654321 →234567; ADMIN reset; đổi PIN bắt buộc111111 →654321; đọc lại vé/ví từ thẻ, số dư đúng.
- Báo cáo sau cùng: tổng nạp **815.000**, phí vé **600.000**, phí đi lại **60.000**; đối chiếu phần tăng so với trước kiểm thử.
- USER xem thẻ/lịch sử đúng dữ liệu đã giải mã; ADMIN API403. Giao diện không hiển thị `tdb1:`.

Một số bài web cũ cần chỉnh fixture/assertion: credential3307 không còn là credential vận hành; USER hiện được nạp tiền nên assertion cấm nút nạp là lỗi thời; locator status cần phân biệt notice với trạng thái đang tải; test hủy phiếu và mua vé liên tiếp cần chờ đúng giao dịch bất đồng bộ hoàn tất, tránh đọc notice thành công của lần trước. Bài live USER giữ mật khẩu fixture riêng và hiển thị10 giao dịch mỗi trang, không dùng mật khẩu admin hoặc kỳ vọng tổng15 dòng trên một trang. Không sửa nghiệp vụ để đáp ứng các assertion cũ. Giữ nguyên giới hạn đăng nhập5 lần/300giây; các đợt browser đăng nhập thật được tách qua các phiên restart backend bình thường để kiểm tra lại cấu hình và không nới giới hạn.

## Tự kiểm tra sau khi Run

```powershell
./tools/project-status.ps1
./tools/audit-admin-encryption.ps1 -ReportDirectory .local/normal-run
```

MySQL Workbench tiếp tục dùng thông tin kết nối cũ:

```sql
USE transport_admin;
SELECT @@port, DATABASE();
SELECT full_name, birth_date, phone_number FROM card_profiles;
SELECT balance, pass_bookings FROM card_wallets;
```

Các trường này là `tdb1:...` trong DB, được giải mã khi ứng dụng xử lý theo quyền. Các ID/trạng thái kỹ thuật vẫn đọc được. Không chạy lại `start-admin-encrypted-demo.ps1 -ResetTransportAdmin` để khởi động hằng ngày.

Nghiệm thu trong phạm vi demo JCIDE, không mở rộng thẻ vật lý, mất điện hoặc lưu/phục hồi toàn bộ VM sau shutdown. Các dịch vụ bình thường được giữ chạy sau bàn giao; kiểm tra lại bằng project-status khi cần.
