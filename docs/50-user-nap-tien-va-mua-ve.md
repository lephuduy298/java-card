# USER nạp tiền và mua vé trực tiếp trên Android và web

## Phạm vi

Web dùng màn hình chung với ADMIN: **Chi tiết thẻ → Nạp tiền / Đăng ký vé tháng**, **Giao dịch**. Menu USER chỉ có Tổng quan, Chi tiết thẻ và Giao dịch; `/account` chuyển về `/overview`. Android giữ luồng hiện có, bao gồm đổi mật khẩu. USER nạp tiền mô phỏng, mua/gia hạn vé bằng ví, xem số dư/vé, lọc lịch sử. Không có bước chờ cộng tiền, QR hoặc yêu cầu mang thẻ tới quầy. Thẻ mô phỏng được giữ kết nối với JCIDE/JavaFX trên máy backend. Xem [phạm vi quyền trên giao diện chung](67-webadmin-dung-chung-admin-user.md).

USER chỉ giao dịch trên thẻ đang liên kết. Backend tự xác định thẻ, giữ credential thiết bị trong JavaFX và cấp quyền ngắn hạn cho đúng UUID/thẻ/nội dung. USER không được gọi API quản trị/quầy hoặc tự chọn thẻ, terminal, PIN, giá thấp hơn hay phương thức tiền mặt. Vé mới của USER luôn `allowWallet=true`, `feeConfirmed=false`.

## Cách dùng

1. Giữ JCIDE đang chạy, bật **Tool → IDE Options → Run/Debug → Enable PCSC Interface**. Khởi động JavaFX với credential quầy hiện có và backend đúng địa chỉ. Thẻ phải có bản CAP hỗ trợ quyền giao dịch quầy, được phát hành và đã đổi PIN lần đầu.
2. Khởi động lại backend đã build để nạp API mới. Flyway thêm V25 `customer_card_requests`; không xóa thẻ hoặc dữ liệu cũ. Cập nhật web và cài đè APK debug mới.
3. Đăng nhập USER có thẻ liên kết. Web mở **Chi tiết thẻ → Nạp tiền / Đăng ký vé tháng**; Android dùng hai nút tương ứng trên Trang chủ hoặc mở mua vé tại Vé & tuyến.
4. **Nạp tiền:** đọc số dư trên thẻ → chọn/nhập tiền → Nạp tiền → xác nhận nạp mô phỏng. Giới hạn 1..5.000.000đ/lần và trần ví 10.000.000đ.
5. **Mua vé:** đọc thẻ → xem ba gói và giá sau ưu đãi → kiểm tra kỳ vé 30 ngày tự tính → xác nhận trừ ví. Thiếu tiền có nút mở nạp thêm. Hoàn tất nạp thì đọc lại thẻ để lấy giá/số dư/kỳ vé mới.
6. Thành công chỉ xuất hiện sau biên nhận được backend xác thực. Trên web, xem số dư/vé và các tab lịch sử trong **Chi tiết thẻ**, hoặc lọc tại **Giao dịch**. Android giữ Trang chủ và Lịch sử như hiện có. Nạp USER là nạp mô phỏng; mua vé USER thanh toán bằng **Số dư ví**.

Đây là mô phỏng tiền, không phải tích hợp ngân hàng. Không có lựa chọn trả tiền cho nhân viên trong giao diện USER.

## Kết nối

Android/web gọi API backend; backend gọi bridge loopback `http://127.0.0.1:8765`. Android không gọi cổng bridge trên điện thoại. Bridge kiểm tra thẻ thực tế và dùng chung hàng đợi/journal với JavaFX, tránh ghi đồng thời. Giữ đầu đọc Contact đang có thẻ mô phỏng làm đầu đọc đầu tiên trong môi trường demo.

Cấu hình backend tùy chọn:

| Property | Mặc định |
|---|---|
| `app.customer-card.bridge-url` | `http://127.0.0.1:8765` (chỉ nhận loopback 127.0.0.1) |
| `app.customer-card.bridge-origin` | `http://127.0.0.1:4200` (phải nằm trong danh sách Origin bridge cho phép) |
| `app.customer-card.backend-url` | `http://127.0.0.1:<server.port>` (phải khớp backend của JavaFX) |

Không có đầu đọc/không đúng thẻ thì báo lỗi. Mất phản hồi sau khi ghi thì **Thử lại giao dịch** sử dụng đúng UUID và nội dung ban đầu, lấy lại biên nhận thay vì ghi lần hai. Đây là phục hồi lỗi truyền thông, không có nghiệp vụ chờ thanh toán hoặc chờ cộng tiền. Web lưu metadata yêu cầu trong sessionStorage theo tài khoản; Android lưu theo server/tài khoản trong settings. Không lưu mật khẩu/PIN trong metadata. Backend giữ UUID và nội dung bất biến ở V25, kể cả sau khởi động lại.

## Kiểm chứng

- `CustomerPurchasesIntegrationTest`: USER/CSRF/thẻ liên kết, chặn trường tiền mặt/thẻ khác, grant giới hạn endpoint, thu hồi quyền, UUID bất biến, biên nhận bắt buộc và mất phản hồi.
- `admin-web/e2e/customer-purchases.spec.ts`: xác nhận/hủy nạp, mua bằng ví, thiếu tiền, lịch sử, màn hình hẹp và giữ UUID sau reload.
- Android `TransitApiTest` và `CustomerPurchaseUiTest`: CSRF, payload USER, biên nhận đúng UUID, thử lại cùng nội dung, xác nhận/hủy và chặn thiếu tiền.
- `tools/test-customer-purchases.ps1`: USER HTTP → backend/MySQL test thật → bridge thật → mã nguồn applet dưới Java Card API doubles; nạp/mua ngay, chứng minh tiền trên thẻ khớp DB, mất APDU không ghi lặp, từ chối tiền mặt và thiếu tiền. Chỉ chạy với database `transport_admin_test` trên 3308.

Kiểm thử nguồn applet không thay thế nghiệm thu CAP/JCIDE. Luồng mới tái sử dụng APDU hiện có, không cần nâng CAP riêng nếu thẻ hiện tại đã hỗ trợ giao dịch quầy.
