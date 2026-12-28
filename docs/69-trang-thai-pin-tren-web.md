# Khóa thẻ do nhập sai PIN và hai cách mở khóa của ADMIN

Nhập sai PIN đủ 5 lần làm thẻ chuyển sang **Bị khóa**. Thẻ từ chối xác thực PIN; backend chặn tạo thao tác sử dụng thẻ mới. Lịch sử, số dư và vé đã có được giữ nguyên. Các kết quả giao dịch chưa đối chiếu vẫn được xử lý theo biên nhận gốc.

ADMIN có đúng hai lựa chọn trong phần trạng thái thẻ bị khóa:

1. **Mở khóa thẻ:** khôi phục 5 lượt nhập, giữ nguyên PIN hiện tại và yêu cầu đổi PIN hiện có.
2. **Mở khóa thẻ và reset mã PIN:** khôi phục lượt nhập, đặt PIN về `111111`, bắt buộc khách đổi PIN ở lần dùng tiếp theo.

Cả hai yêu cầu ADMIN đăng nhập, đặt đúng thẻ vào đầu đọc, xác nhận lựa chọn, nhận quyền có giới hạn cho thao tác và xác minh biên nhận từ thẻ. USER và phiên thiết bị đơn thuần không có quyền mở khóa. Không gửi PIN khách hàng lên backend.

## Đồng bộ và hiển thị

- Ứng dụng quầy đọc `GET_STATUS` và định danh thẻ khi theo dõi đầu đọc, kể cả thẻ đã khóa PIN. Kết quả sau khi khách nhập PIN cũng được báo lại.
- Thiết bị gửi `POST /api/v1/terminal/cards/{handle}/pin-status` với `lifecycle` và `remainingAttempts`, bằng credential thiết bị và CSRF. Không gửi PIN hay thay đổi thẻ.
- Backend lưu số lượt còn lại, thời gian nhận và thiết bị báo cáo qua V30. V31 thêm cờ khóa được giữ đến khi có xác nhận mở khóa của ADMIN. Quan sát số lượt lớn hơn 0 không tự xóa cờ này. Quan sát thiết bị có thể khóa thẻ theo hướng thận trọng; không thể dùng nó để cấp quyền mở khóa.
- ADMIN đọc `GET /api/v1/cards/by-handle/{handle}/pin-status`. USER đọc đường dẫn tương ứng dưới `/api/v1/customer/workspace`, chỉ với thẻ hiện đang liên kết với tài khoản.
- Màn Chi tiết thẻ và API trạng thái quản lý hiển thị **Bị khóa** / `LOCKED`. Trạng thái quản lý gốc vẫn được giữ để không ghi đè Báo mất hoặc Ngừng sử dụng. USER được hướng dẫn đến quầy; chỉ ADMIN thấy hai nút mở khóa.
- Web kiểm tra lại mỗi 10 giây và sau thao tác thành công. Kết quả lỗi không xóa cảnh báo đã biết. Chưa có dữ liệu không được suy ra thành PIN đang hoạt động hoặc bị khóa.
- Chỉ xác nhận hợp lệ của thao tác ADMIN `UNLOCK_PIN` hoặc `RESET_PIN` mới xóa cờ khóa. Đổi PIN thông thường, cập nhật trạng thái sang ACTIVE, đọc lại thẻ hoặc phát lại xác nhận cũ không xóa một lần khóa mới.
- Thẻ báo mất vẫn chỉ hiển thị Báo mất và ẩn các thao tác như luồng hiện tại.

## Áp dụng bản cập nhật

Khởi động lại backend để chạy V30/V31, chạy bản web mới và khởi động lại ứng dụng quầy. Thẻ cần applet/CAP có hỗ trợ `UNLOCK_PIN` (kind7) để mở khóa giữ PIN cũ. CAP cũ từ chối chức năng này; không tự hạ xuống reset PIN. Việc thay applet trên thẻ đang sử dụng cần quy trình riêng vì có thể làm mất dữ liệu; bản cập nhật mã nguồn không tự cài CAP lên thẻ hiện có.

Ứng dụng quầy kiểm tra tính năng mở khóa qua lệnh chỉ đọc `22` trước khi tạo phiếu mới. Với CAP cũ, web thông báo chưa hỗ trợ mở khóa giữ PIN thay cho lỗi kỹ thuật `AUTHORIZE_COUNTER_MAINTENANCE (SW=6A80)`. Khởi động lại ứng dụng quầy không tự thay CAP trong VM đã chạy; cần kiểm tra bản CAP thực sự được nạp.

Đặt thẻ vào đầu đọc để có quan sát trạng thái đầu tiên. Thẻ đã bị khóa trước khi cập nhật cũng được nhận biết qua đọc trạng thái, không cần nhập thêm PIN.

Các kiểm thử sử dụng thiết bị mô phỏng và cơ sở dữ liệu kiểm thử riêng; không tự reset PIN hoặc ghi lên thẻ đang sử dụng của khách.
