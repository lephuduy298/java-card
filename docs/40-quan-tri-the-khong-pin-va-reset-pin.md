# Quản trị thẻ trên webadmin không nhập PIN khách hàng

- **Chỉnh sửa thông tin / Cập nhật ảnh**: ghi trực tiếp qua đầu đọc, không có ô PIN.
- **Đổi trạng thái / Mở khóa thẻ**: nhập lý do, xem popup trạng thái trước/sau rồi xác nhận. Hủy không gửi PATCH.
- **Reset PIN thẻ**: popup xác nhận đưa PIN về `111111`; không nhập PIN cũ hoặc chọn PIN mới. Hủy không cấp grant, tạo thao tác hay ghi thẻ.
- Reset khôi phục cả thẻ khóa do hết lượt nhập PIN. Thẻ đặt lại số lượt và cờ bắt buộc đổi PIN; backend chỉ cập nhật cờ sau khi xác thực biên nhận.
- Lần đăng nhập kế tiếp bằng `111111` chỉ mở màn đổi PIN. PIN mới phải khác `111111`, nhập lại trùng khớp. Sau khi hoàn tất, khách đăng nhập lại bằng PIN mới. Cờ bắt buộc được kiểm tra ở cả applet sau reset và ứng dụng/backend.

Luồng web dùng phiên ADMIN/OPERATOR còn hiệu lực, phạm vi thẻ, credential quầy đang bật và grant gắn đúng thẻ/chức năng/UUID. Chỉ credential thiết bị không đủ quyền sửa hồ sơ hay reset PIN. Lệnh và biên nhận dùng AES-CMAC, tái sử dụng khóa thẻ đã cấp khi phát hành. Lệnh ràng buộc nội dung, phiên bản, nonce và quầy; không thêm yêu cầu thuật toán mới lên simulator. Quyền quản trị không tạo phiên đã xác thực PIN của khách. Đổi PIN do chính khách thực hiện ở JavaFX vẫn yêu cầu PIN hiện tại.

Khi mất phản hồi, giữ nguyên UUID và nhật ký. Sau WRITE_STARTED chỉ đọc lại biên nhận; không gửi lại lệnh sửa/reset. Outbox đã có proof có thể đối chiếu HTTP mà không cần thẻ. Không tự chuyển giao dịch PIN cũ sang giao thức quản trị mới.

## Cài bản cập nhật

1. Khởi động lại backend để chạy Flyway **V18**, rồi chạy lại JavaFX/bridge và cập nhật webadmin.
2. CAP đã build tại `card-applet/bin/vn/transport/card/javacard/card.cap`; nguồn JCIDE tương ứng cũng đã đồng bộ. Giao thức mới cần CAP có lệnh `86`–`8D` và thẻ được cấp khóa quầy khi phát hành.
3. Kiểm tra trên thẻ thử trống riêng: cài CAP mới rồi phát hành thẻ qua web. Không reset/cài đè thẻ đang có số dư hay thao tác chưa đối chiếu. Migration backend không thay mã applet trong thẻ cũ. CAP cũ bị từ chối rõ ràng; không bỏ PIN hay xác thực thẻ để tương thích.

## Kiểm tra

- `tools/test-applet.ps1`: hồ sơ, ảnh, reset, nội dung/thẻ không khớp, nonce đã dùng, proof, khôi phục PIN bị khóa và bắt buộc đổi PIN sau reset.
- `tools/test-counter-admin.ps1`: web loopback → bridge → applet nguồn → JCA; không PIN, mất phản hồi thẻ/ACK không ghi trùng, CAP cũ và grant bị từ chối không ghi thẻ.
- `tools/backend.ps1 test`: phân quyền, scope, proof, chặn xác nhận theo luồng PIN cũ, idempotency, ảnh tạm, cờ PIN.
- `tools/test-customer-ui.ps1 -Cases ResetPinFirstUseUiSmoke,CounterCashUiSmoke`: màn đổi PIN sau reset và hồi quy nạp tiền.
- `cd admin-web; npx playwright test e2e/maintenance.spec.ts e2e/card-detail.spec.ts e2e/w2.spec.ts e2e/web-top-up.spec.ts --workers=1`: không ô/payload PIN, xác nhận/hủy popup và khôi phục yêu cầu.

Các kiểm tra applet dùng behavioral doubles có JCA, không phải bằng chứng chạy CAP trên JCIDE/thẻ thật. Không thao tác PIN hay số dư trên thẻ đang dùng trong quá trình kiểm thử tự động.
