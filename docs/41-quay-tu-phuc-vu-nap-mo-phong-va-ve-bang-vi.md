# Quầy tự phục vụ: nạp mô phỏng và vé tháng bằng ví

Luồng JavaFX và web thống nhất:

1. Chọn **Nạp tiền**, nhập/chọn số tiền rồi bấm **Xác nhận nạp tiền** (JavaFX: **Nạp tiền**).
2. Popup hiển thị số tiền. **Hủy** không tạo yêu cầu. **Đã chuyển tiền** xác nhận nạp mô phỏng, sau đó mới gửi lệnh tới thẻ.
3. Không có QR, xác thực ngân hàng hoặc bước nhân viên thu tiền mặt. Đây là mô phỏng; nút xác nhận không phải bằng chứng chuyển khoản thực tế.
4. Vé tháng mới luôn trừ **số dư ví**. Không còn checkbox hoặc lựa chọn trả tại quầy, không tự nạp tiền khi mua vé.
5. Nếu ví thiếu tiền, thông báo đúng **Số dư không đủ**, kèm liên kết **Nạp tiền**. Liên kết JavaFX mở ví trong cùng phiên khách; từ màn trạm chưa có phiên khách thì cần đăng nhập PIN ở quầy. Liên kết web mở thao tác nạp trên đúng thẻ đang xem.
6. Sau nạp, mở lại mua vé/làm mới thẻ rồi xác nhận mua bằng số dư mới. Giá, ưu đãi, lịch hiệu lực và biên nhận vẫn được kiểm tra trước/sau ghi thẻ.

API tiếp nhận giao dịch mới chặn RENEW không dùng ví (`allowWallet=false` hoặc `feeConfirmed=true`). JavaFX cũng từ chối trước khi gửi PIN/lệnh ghi. Trường `feeConfirmed` được giữ trong giao thức cũ nhưng luôn là false cho yêu cầu mới của giao diện.

Các giao dịch cũ đã gửi ghi thẻ/đã có biên nhận vẫn được đối chiếu theo nội dung gốc. Không đổi phương thức của giao dịch cũ; không xóa journal để tạo lại. Giao dịch trả ngoài ví còn ở giai đoạn chưa ghi không được tự tiếp tục ghi. Hủy popup, tải lại trang hoặc mất phản hồi không làm tạo giao dịch trùng.

Quyền nạp của thiết bị, grant web, AES-CMAC và kiểm tra biên nhận thẻ vẫn áp dụng. Thay đổi này không cần migration hoặc CAP mới; chạy lại backend và JavaFX, cập nhật bản web.

Kiểm tra:

- `tools/backend.ps1 test`: chặn vé mới trả ngoài ví và cho đối chiếu biên nhận cũ.
- `tools/desktop.ps1 test`: chặn trước khi chạm thẻ, xóa bản sao PIN, giữ giao dịch cũ và trả lỗi thiếu tiền gọn.
- `tools/test-customer-ui.ps1 -Cases MonthlyPassPaymentUiSmoke`: thẻ nguồn thật dưới doubles, thiếu tiền → liên kết nạp → Đã chuyển tiền → mua vé bằng ví, T=0 và không ghi trùng.
- Các smoke `PricingUiSmoke`, `MoneyPrivacyUiSmoke`, `AutomaticPassStartUiSmoke`, `ScheduledPassUiSmoke`, `CustomerSessionUiSmoke` kiểm tra giá/ưu đãi, ẩn số dư, ngày tự tính, lịch vé và phiên khách.
- Playwright `e2e/card-detail.spec.ts`, `e2e/web-top-up.spec.ts`: cùng luồng trên web; không QR, không PIN nạp, hủy không gửi và khôi phục cùng UUID.
