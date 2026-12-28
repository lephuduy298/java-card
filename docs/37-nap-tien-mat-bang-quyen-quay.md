# Nạp tiền mô phỏng bằng quyền của quầy

Mở **Nạp tiền** → chọn số tiền → **Xác nhận nạp tiền**.
Popup hiện thẻ, số tiền và xác nhận chuyển tiền mô phỏng. **Hủy** không tạo giao
dịch. **Đã chuyển tiền** mới cấp quyền và gửi lệnh đến đầu đọc. Không có QR, bước thu tiền mặt hoặc ô PIN trong
biểu mẫu, payload web, loopback top-up hoặc yêu cầu nạp đến backend.

Web vẫn cần phiên ADMIN/OPERATOR và phạm vi thẻ; JavaFX dùng credential thiết bị quầy `QUAY_DICH_VU`.
Backend cấp lệnh có AES-CMAC gắn với thẻ, giao dịch, quầy, số tiền, số dư, bộ đếm và
challenge vừa đọc. Thẻ chỉ cộng tiền sau khi kiểm tra lệnh. Backend chỉ xác nhận số dư
sau khi kiểm tra biên nhận có mã xác thực từ thẻ. Thao tác nạp không cấp quyền đọc hồ
sơ, đổi PIN hay mua vé. Điều kiện PIN lần đầu vẫn áp dụng cho các nghiệp vụ cũ; nạp tiền
mặt không yêu cầu đã đổi PIN mặc định. Thẻ đã khóa PIN vẫn cần xử lý khóa trước.

## Cập nhật môi trường

1. Build và khởi động lại backend có Flyway **V16**, cùng desktop/bridge mới. Không chạy
   bridge cũ với trang web mới vì hợp đồng top-up đã bỏ trường PIN.
2. Build CAP bằng `tools/build-applet.ps1 -KitRoot C:/JavaCardKit`. File là
   `card-applet/bin/vn/transport/card/javacard/card.cap`.
3. Cài CAP lên **thẻ thử trống riêng**, sau đó phát hành thẻ qua web hoặc ứng dụng phát
   hành mới. Không cài đè, reset hay xóa thẻ đang dùng hoặc có giao dịch chưa đối chiếu.
4. Khi phát hành, applet tự tạo khóa AES, mã hóa khóa bằng RSA-OAEP gửi về backend.
   Quầy chỉ nhận khóa công khai và chuyển tiếp gói mã hóa; không nhận khóa AES rõ.
5. Đặt thẻ vừa phát hành trên đầu đọc, tải lại trang và nạp thử bằng popup. Thẻ có thể
   nạp tiền mặt trước khi khách đổi PIN lần đầu; các thao tác cần PIN vẫn theo chính sách cũ.

Thẻ cũ chưa có chức năng/khóa mới sẽ báo rõ không hỗ trợ trước khi tạo intent. Migration
database không tự nâng cấp applet hoặc cấp quyền cho thẻ cũ. Việc chuyển thẻ đang có số
dư cần quy trình đổi thẻ và đối soát riêng; thay đổi này không tự thực hiện chuyển số dư.
Màn JavaFX tại quầy tự chọn luồng xác thực mới cho thẻ đã cấp quyền; chỉ thẻ cũ chưa cấp
quyền mới dùng luồng PIN cũ. Quầy dùng credential thiết bị đang bật với vai trò
`QUAY_DICH_VU`, không cần phiên nhân viên web. Popup yêu cầu xác nhận đã thu đủ tiền mặt
trước khi tạo giao dịch; hủy không gửi lệnh. Giao dịch đang chờ được đối chiếu theo đúng
phương thức ban đầu, không tự đổi phương thức hay nạp lại. Các thao tác hồ sơ/ảnh/vé/PIN
không đổi giao thức.

Khóa riêng RSA của backend được tạo lần đầu khi cấp quyền phát hành, lưu tại
`../.local/top-up-authority.key` tính từ thư mục chạy backend. Có thể đặt đường dẫn tuyệt
đối bằng `TOP_UP_AUTHORITY_KEY_FILE`. Hạn chế quyền đọc file cho tài khoản chạy backend
và sao lưu cùng dữ liệu. Không commit, chuyển sang quầy hoặc xóa file sau khi đã phát hành
thẻ. Backend từ chối tự sinh khóa thay thế khi database đã có thẻ được cấp quyền; phải khôi
phục đúng file gốc. Test dùng file riêng trong `backend/target` và database3307.

## Khi mất kết nối

Giữ nguyên thẻ, quầy và tài khoản. Chọn **Kiểm tra kết quả**; không tạo giao dịch mới hoặc
xóa journal. Sau khi đã đánh dấu WRITE_STARTED, chỉ đọc lại biên nhận, không gửi lại lệnh
nạp. Biên nhận đã lưu cục bộ có thể gửi lại backend mà không cần thẻ hoặc đầu đọc. Giao
dịch cũ tạo bằng PIN phải đối chiếu bằng luồng cũ tại quầy; không chuyển kiểu xác thực.

## Nếu SELECT lỗi ngay cả với thẻ trống

Thẻ chưa phát hành vẫn phải SELECT được và GET_STATUS trả lifecycle0. SW6A82 xảy ra
trước khi website có thể ghi hồ sơ: instance applet chưa hiện diện ở AID đang chọn.
Không cần tạo phiếu khác để thử lại. Bản sửa tách khởi tạo AES/RSA, nguồn ngẫu nhiên và
bộ nhớ phụ khỏi constructor để lỗi tài nguyên của các phần này không ngăn `register()`.
Cơ chế xác thực nạp tiền vẫn bắt buộc; nếu cấp quyền không khởi tạo được, bước đó trả
SW6A81 (crypto) hoặc6A84 (tài nguyên), và thẻ vẫn ở trạng thái chưa phát hành.

Sau khi build bản sửa, Run/Debug lại dự án `card-applet/TransportCard.jcproj` trong JCIDE
để nạp code mới trên thẻ thử trống. Instance AID là `F05452414E0101`, package AID là
`F05452414E01`. Chỉ mở cửa sổ JCIDE không xác nhận CAP mới đã được chạy. Không cài đè
thẻ đang có dữ liệu. Kiểm tra bằng `tools/desktop.ps1 probe`: SELECT/GET_STATUS phải trả
protocol2, lifecycle0 trước khi phát hành. Việc build CAP và chạy harness không tự nạp
CAP vào simulator đang chạy.

## Kiểm tra

- `tools/test-applet.ps1`: toàn bộ suite cũ và cấp quyền RSA-OAEP, nạp/biên nhận AES-CMAC,
  khôi phục, giới hạn ví và cô lập quyền PIN.
- `tools/backend.ps1 test`: phân quyền quầy/phiên, cấp quyền phát hành, CMAC theo vector
  NIST, intent không đổi, đối chiếu có xác thực và idempotency; chỉ dùng database test.
- `tools/desktop.ps1 test`: không gửi VERIFY_PIN khi nạp mới, mất phản hồi thẻ hoặc ACK,
  gửi lại outbox và giữ nguyên giao dịch cũ.
- `cd admin-web; npm run build` và `npx playwright test e2e/web-top-up.spec.ts e2e/card-detail.spec.ts`:
  không có PIN, đúng popup, hủy không gửi, lỗi hiển thị, giữ UUID và giao diện điện thoại.

Đặc tả: [APDU](../protocol/counter-top-up.md), [API backend](../api/counter-top-up.openapi.yaml),
[API loopback](../api/local-bridge.openapi.yaml). Build CAP xác nhận tương thích API Java Card
2.2.1; harness không thay thế kiểm tra RSA/AES và mất điện trên JCIDE hoặc thẻ thật.
