# Môi trường demo mã hóa riêng và kết quả nghiệm thu

Trạng thái: **đã cấu hình, nghiệm thu đạt và đang giữ dịch vụ chạy**. Dùng CAP sản phẩm trên `jcvm_Default.exe` native riêng, DB mới và khóa riêng. Không dùng applet source doubles cho hành trình nghiệm thu này. Không cài lại CAP, dừng/reset hoặc đổi cấu hình phiên JCIDE đang dùng; không migration hoặc truy cập dữ liệu DB cũ.

## Truy cập demo

| Thành phần | Địa chỉ |
| --- | --- |
| Web và backend mã hóa | http://127.0.0.1:18195 |
| Bridge riêng | http://127.0.0.1:18767 |
| MySQL riêng |127.0.0.1:3312, schema `transport_crypto_demo` |
| VM JCIDE native riêng |127.0.0.1:19125, cổng phụ19126/19135/19650/19651 |
| Tên đầu đọc trong web demo |JCIDE encrypted demo (isolated TCP) |
| Tài khoản |`demo_admin` và `demo_user` |
| Mật khẩu |[access.txt](../.local/encrypted-demo/access.txt), không ghi vào tài liệu công khai |
| Thẻ đã nghiệm thu |`TC2026000001`, PIN hiện tại `654321`, số dư **155.000đ** |

VM dùng chính native engine của JCIDE, nhưng kết nối qua TCP riêng để giữ nguyên reader/GUI JCIDE hiện tại. Bridge demo chạy CardClient/services hiện có trên adapter T=0 native, không cần thay reader PC/SC hoặc mở thêm DesktopLauncher vào phiên cũ. Đây là cụm web/API/bridge có thể dùng ngay; các ứng dụng cũ vẫn giữ địa chỉ và cấu hình của chúng.

Thư mục riêng `.local/encrypted-demo/` chứa datadir, credential, key ring DB, khóa authority, journal, bản web demo, PID/state và log. Tất cả nằm trong đường dẫn ignored; không commit, không đưa khóa vào bản web. Cookie session của backend demo dùng tên riêng, tránh thay cookie của hệ thống cũ trên cùng localhost.

## Cấu hình đã thực hiện

- MySQL mới trên3312 với datadir `.local/encrypted-demo/mysql/data`; tài khoản `crypto_demo` chỉ được cấp quyền trên schema mới. Trước provisioning kiểm executable, PID giữ cổng và `@@datadir`. Không dùng server cũ3306 hoặc server test3311.
- Profile backend `encrypted`, bật mã hóa tường minh, bind127.0.0.1; key ring mới ở `.local/encrypted-demo/database.keys`. Bootstrap mặc định và terminal local mặc định bị tắt. ADMIN/USER và các thiết bị quầy/bus/metro được cấp riêng cho demo.
- Khóa authority được tạo riêng ở `.local/encrypted-demo/authority.key`; không dùng khóa test hoặc khóa của hệ thống đang chạy.
- Build CAP mới từ bốn nguồn applet đã đồng bộ, kiểm package/AID và chỉ load vào VM mới trống. CAP không có INS chẩn đoán/debug của các bản thử trước.
- Bản web được copy vào `.local/encrypted-demo/web`; chỉ bản copy này thay bridge8765 thành18767. Không sửa `LocalCardBridgeClient` trong source hoặc bản đang phục vụ trên4200. Browser đã kiểm bundle dùng18767 và không chứa bridge8765.
- Origin bridge chỉ nhận web demo18195. Browser kiểm tra Origin của ứng dụng cũ4200 bị bridge demo từ chối403; hệ thống cũ vẫn dùng bridge8765 của nó.
- Giới hạn đăng nhập đặt100 lần trong cửa sổ cấu hình mặc định **chỉ cho backend demo localhost**, phục vụ lượt nghiệm thu nhiều tài khoản/trạm. Không thay chính sách backend cũ.

Script [start-encrypted-demo.ps1](../tools/start-encrypted-demo.ps1) cấp môi trường lần đầu, từ chối cổng/datadir/state không phù hợp. `-ResumeSetup` chỉ tiếp tục bước MySQL của chính môi trường vừa tạo khi runtime/VM chưa chạy; không ghi đè một demo đã có thẻ. Khi môi trường đang chạy, không chạy script start lần nữa.

## Nghiệm thu thực tế

| Luồng | Kết quả |
| --- | --- |
| Phát hành |Tạo phiếu web có SĐT, claim tại quầy, RSA-enroll và INITIALIZE trên CAP native, xác nhận vào DB mã hóa; feature21 đúng |
| PIN lần đầu |PIN mặc định111111 →123456 qua luồng được hỗ trợ |
| USER nạp tiền |500.000 rồi100.000; UUID lặp không ghi lại; đổi nội dung cùng UUID hoặc tài khoản khác bị từ chối |
| USER mua vé |Hai lần vé200.000; một yêu cầu thiếu tiền bị từ chối mà không trừ ví; không gửi PIN trong luồng USER/grant |
| Bus/metro |Một lượt bus được vé bao phủ; một metro thiếu quyền ví bị từ chối; ba lượt metro chủ động trả15.000/lượt; không cần PIN |
| Sửa hồ sơ |Tên/ngày sinh/ưu tiên cập nhật, SĐT được giữ nguyên từ phát hành; đọc lại native đúng |
| Ảnh |Upload ảnh qua API, chuẩn bị ảnh ở backend, ghi chunk vào native CAP; đọc lại khớp chính xác ảnh đã chuẩn bị/giải mã từ DB |
| Đổi PIN thường |123456 →234567; PIN123456 cũ bị từ chối |
| Reset quản trị |Reset không cần PIN cũ, bật bắt buộc đổi PIN; đổi111111 →654321; tiền/vé/hồ sơ/ảnh giữ nguyên |
| Đối chiếu độc lập |Nạp600.000 − phí vé400.000 − cước45.000 = **155.000** trên thẻ và báo cáo backend |
| Browser ADMIN |Tìm thẻ, hồ sơ/ảnh, báo cáo đúng; không hiển thị envelope `tdb1:` |
| Browser USER |Thẻ/lịch sử10 giao dịch đúng; API ADMIN bị từ chối403 |
| Browser cấu hình riêng |Đúng backend18195/bridge18767/reader TCP riêng, bundle không trỏ8765, ảnh/SĐT hiển thị, Origin cũ bị chặn |

**3 ca browser đã đạt**: hai ca ADMIN/USER trong runtime và một ca kiểm bản triển khai/bridge riêng. Ảnh minh chứng: [admin-card.png](../.local/encrypted-demo/admin-card.png).

DB audit chỉ đọc xác nhận:

| Dữ liệu | Tổng số | Số dòng đúng envelope trong các cột kiểm tra |
| --- | ---: | ---: |
| Hồ sơ/SĐT |1 |1 |
| Ví/lịch vé |1 |1 |
| Ảnh với header TDBC |1 |1 |
| Nạp tiền |2 |2 |
| Vé/lượt đi |8 |8 |
| Payload/result USER |5 |5 |
| Thao tác hồ sơ/ảnh/PIN/reset |6 |6 đã xác nhận |

Đây là kiểm tra các cột nằm trong phạm vi mã hóa. Metadata kỹ thuật/trạng thái, UUID/counter, giá công khai và hash mật khẩu/credential vẫn giữ thiết kế đã chốt, không được mô tả thành dữ liệu đã mã hóa toàn bộ.

## Giữ nguyên môi trường cũ

So sánh trước/sau xác nhận các cổng3306,3311,8080,4200,8765 vẫn do cùng PID giữ. JCIDE GUI PID9024 và native VM cũ PID12988 vẫn chạy. Không kết nối reader PC/SC của chúng, không nạp CAP hoặc đổi DB URL của ứng dụng cũ.

Các dịch vụ mới đang chạy khi bàn giao: MySQL PID16268, VM demo PID23264, backend/bridge PID5324. Dùng script status để kiểm tra tình trạng hiện tại, không dựa cố định vào PID nếu người dùng đã đóng tiến trình.

## Ghi nhận khi cấu hình

MySQL9.1 trên Windows có tiến trình khởi chạy khác PID server giữ cổng; script đã xác minh executable/datadir và lưu PID server thật trước provisioning. Không coi một server không xác định là server demo.

Lượt đầu hoàn thành phát hành và năm giao dịch USER rồi dừng ở giới hạn đăng nhập5 lần trước các lượt trạm. Sau khi đặt ngưỡng riêng cho demo, đã tiếp tục trên **cùng native VM/thẻ và cùng DB**, kiểm tra CAP hash/card identity/năm request và balance200.000 trước khi chạy tiếp; không xóa dữ liệu, phát hành/nạp hoặc mua vé lặp. `--continue-after-user-flow` trong runtime là guard hẹp cho checkpoint nghiệm thu này, không phải tính năng phục hồi/thay thẻ của sản phẩm. Các log hai giai đoạn được giữ để đối chiếu.

SĐT được đưa vào luồng phát hành được hỗ trợ, không nới guard đổi SĐT qua sửa hồ sơ. Ảnh so với dữ liệu backend đã chuẩn bị, không giả định bytes upload luôn giữ nguyên khi xử lý ảnh. Một locator browser ban đầu trùng hai nơi hiển thị SĐT; đã chọn đúng trường `<dd>` và chạy lại đạt. Không đổi nghiệp vụ/quyền của dự án để làm test qua.

## Kiểm tra và bằng chứng

```powershell
./tools/encrypted-demo-status.ps1
```

Các tệp chính:

- `.local/encrypted-demo/acceptance.json`: PASS, URL/cổng, card code, số dư và SHA-256 CAP; `nativeWrites` là số lệnh ghi thành công trong tiến trình nghiệm thu giai đoạn cuối.
- `runtime.log`, `runtime-continued.log` và stderr tương ứng: nghiệm thu native/API; kết quả browser ADMIN/USER và dòng PASS cuối.
- `database-audit.txt`: kiểm marker mã hóa, scope DB/cổng và số dòng envelope.
- `browser-isolation.log`, `admin-card.png`: ca browser bản triển khai riêng.
- `existing-ports-before.json`, `existing-processes-before.json`, `preservation-verification.log`: đối chiếu hệ thống cũ.
- `health.log`: PID/cổng/URL và bridge đúng instance đang hoạt động.
- `access.txt`: tài khoản, mật khẩu và PIN demo; `state.json`, `demo.properties` và các file khóa chứa bí mật, không đưa vào Git/chia sẻ công khai.

Không thêm yêu cầu thẻ vật lý, mất điện hoặc refresh/khôi phục snapshot thẻ. Cụm demo đang được giữ chạy, chưa có cơ chế lưu/khôi phục thẻ sau khi tắt VM và không tự phát hành lại khi khởi động. Không cần triển khai các phần mở rộng đó để nghiệm thu phạm vi demo hiện tại.
