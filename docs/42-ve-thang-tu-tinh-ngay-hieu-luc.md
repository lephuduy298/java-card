# Vé tháng tự tính ngày hiệu lực

Web và JavaFX không còn ô chọn ngày bắt đầu ở màn mua vé tháng. JavaFX cũng không cho chọn ngày giao dịch của việc mua vé; ngày giao dịch là hôm nay theo Asia/Ho_Chi_Minh.

- **Đăng ký mới**: từ hôm nay, hiệu lực 30 ngày gồm cả ngày bắt đầu.
- **Gia hạn**: bắt đầu ngay sau ngày hết hạn cuối cùng của gói đã mua.
- **Đăng ký kỳ tiếp theo**: nếu gói mới trùng quyền với gói còn hiệu lực/đã mua trước, bắt đầu sau ngày kết thúc cuối cùng của các kỳ đó.
- **Gói độc lập**: xe buýt và tàu điện có thể bắt đầu cùng hôm nay khi không trùng quyền. Liên tuyến phải chờ các kỳ xe buýt/tàu điện liên quan kết thúc.

Ví dụ: kỳ hiện tại đến hết 21/01/2027 thì kỳ tiếp theo từ 22/01/2027 đến hết 20/02/2027. Đây là gói 30 ngày, không đổi thành tháng dương lịch. Dòng **Hiệu lực** chỉ để xem trước, luôn khớp quyết định của backend và applet.

Bridge trả ngày đọc thẻ và các kỳ hiện tại theo ISO yyyy-MM-dd để web tính cùng quy tắc. Trước ghi, bridge kiểm tra ngày đã xác nhận và yêu cầu đọc lại nếu qua ngày mới. Backend chặn ngày bắt đầu tùy ý của giao dịch mới. JavaFX dùng lệnh đăng ký lịch vé tự tính ngày, kiểm tra lại thẻ/bảng giá trước khi ghi.

Giao dịch cũ đang chờ vẫn giữ ngày đã chốt để đối chiếu, không tự đổi ngày hoặc ghi lại. Giao thức chọn ngày cũ được giữ cho biên nhận/journal lịch sử. Không thay đổi thời hạn, giá, thanh toán bằng ví, quyền trạm hoặc cơ chế PIN.

Không cần migration hay CAP mới cho thay đổi này. Chạy lại backend và JavaFX, cập nhật web; giữ JCIDE/thẻ hiện tại.

Kiểm tra: `tools/backend.ps1 test`, `tools/desktop.ps1 test`, `tools/test-customer-ui.ps1 -Cases AutomaticPassStartUiSmoke,ScheduledPassUiSmoke,MonthlyPassPaymentUiSmoke,LegacyPricingUiSmoke,MoneyPrivacyUiSmoke` và Playwright `e2e/card-detail.spec.ts`.
