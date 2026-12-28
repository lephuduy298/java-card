# Webadmin: chi tiết thẻ và thao tác tại đầu đọc

Màn chi tiết thẻ có ba tab: **Thông tin thẻ**, **Lịch sử giao dịch** (lượt đi và vé tháng), **Lịch sử nạp tiền**. Tab thông tin hiển thị ảnh, hồ sơ đã xác nhận mới nhất, số dư/vé đã đồng bộ và trạng thái quản lý. Bảng lịch sử chỉ hiển thị khi mở tab; các mã giao dịch và trường kỹ thuật nằm trong “Xem thêm”.

Các thao tác chỉ mở biểu mẫu khi được chọn. Nạp tiền và đăng ký vé tháng nằm ở đầu trang; chỉnh sửa hồ sơ nằm trong phần thông tin; reset PIN là thao tác phụ. Thẻ bị tạm ngưng hoặc báo mất có nút **Mở khóa thẻ**, yêu cầu lý do, phiên bản trạng thái và popup xác nhận. Đây là mở lại trạng thái quản lý; khóa do hết lượt PIN được xử lý bằng reset PIN có xác thực.

## Thao tác trực tiếp trên web

Khởi động lại backend và `vn.transport.desktop.ui.DesktopLauncher` sau khi cập nhật mã nguồn, đồng thời giữ JCIDE/đầu đọc đang chạy. Angular đang chạy bằng `npm start` sẽ tự cập nhật; bản đã build cần build lại. Không thay credential hay journal hiện có.

- **Nạp tiền**: nhập số tiền, mở popup rồi bấm **Đã chuyển tiền** để nạp mô phỏng; không có QR hay bước thu tiền mặt. Không nhập hoặc gửi PIN khách hàng. Thẻ kiểm tra quyền nạp do backend cấp cho quầy; cần applet và cấp quyền khi phát hành theo [luồng nạp](37-nap-tien-mat-bang-quyen-quay.md).
- **Đăng ký vé tháng**: chọn gói và nhập PIN → **Đọc thẻ và xem giá** → xem thời hạn tự tính/giá sau giảm, xác nhận, nhập lại PIN → **Xác nhận đăng ký vé tháng**. Không chọn ngày: vé mới từ hôm nay, gia hạn/kỳ tiếp nối sau kỳ đã mua. Chỉ thanh toán bằng ví. Khi thiếu tiền, hiện **Số dư không đủ** kèm **Nạp tiền**. Xem [quy tắc ngày hiệu lực](42-ve-thang-tu-tinh-ngay-hieu-luc.md).
- **Reset PIN thẻ**: xác nhận popup để đưa PIN về `111111`, không nhập PIN khách hàng. Khách phải đổi PIN ở lần sử dụng tiếp theo.
- **Chỉnh sửa thông tin**: sửa họ tên, ngày sinh hoặc đối tượng rồi bấm **Cập nhật thông tin**, không nhập PIN. Thẻ kiểm tra lệnh quản trị của quầy; backend xác thực biên nhận trước khi cập nhật hồ sơ hiển thị.
- **Thay ảnh**: chọn JPEG/PNG rồi bấm **Cập nhật ảnh**, không nhập PIN. Backend chuẩn hóa ảnh, thẻ kiểm tra nội dung được cấp quyền trước khi commit; backend xác thực proof rồi cập nhật ảnh chân dung.

Luồng này cần Flyway V18, bridge và CAP có lệnh quản trị mới. Cách cập nhật và kiểm tra sau reset: [quản trị thẻ không PIN](40-quan-tri-the-khong-pin-va-reset-pin.md). Chức năng khách tự đổi PIN trong JavaFX vẫn yêu cầu PIN hiện tại.

## Gián đoạn và quyền truy cập

Nạp tiền, mua vé, reset PIN và cập nhật hồ sơ/ảnh giữ nguyên UUID qua lần thử lại và tải lại trang. Khi kết quả chưa rõ, giữ thẻ gốc, quầy và tài khoản; dùng **Đối chiếu kết quả** hoặc **Đối chiếu cập nhật**. Nhật ký/outbox dùng chung với JavaFX; không xóa để thử lại. Sau WRITE_STARTED, quản trị thẻ chỉ đọc lại proof, không ghi lại lệnh. Proof đã lưu có thể xác nhận HTTP mà không cần thẻ hoặc PIN. Giao dịch theo giao thức PIN cũ vẫn cần đối chiếu đúng luồng cũ.

PIN chỉ gửi đến `127.0.0.1:8765`, không gửi backend hoặc lưu vào sessionStorage/journal. SessionStorage tạm giữ UUID, thẻ, quầy và nội dung cần tiếp tục; cập nhật hồ sơ giữ bản nháp tên/ngày sinh/đối tượng, cập nhật ảnh chỉ giữ dấu kiểm tra nội dung ảnh. Không lưu PIN, grant hoặc ảnh gốc trong sessionStorage; thông tin tiếp tục được xóa khi hoàn tất. Grant ngắn hạn gắn với phiên web, nhân viên, thẻ, thiết bị và nghiệp vụ. Grant mua vé còn ràng buộc gói, ngày bắt đầu, hình thức thanh toán và giá phải trả. Grant cập nhật hồ sơ/ảnh chỉ cho nhận, đọc và xác nhận đúng yêu cầu đã chuẩn bị, không cho tạo thao tác khác. Mỗi request kiểm tra lại phiên web và quyền nhân viên; AUDITOR không có điều khiển ghi.

API mới được mô tả trong [local-bridge.openapi.yaml](../api/local-bridge.openapi.yaml): `/bridge/card-action`, `/api/v1/bridge/action-grants`, `/api/v1/terminal/bridge/action-authorizations/{id}`.

## Kiểm tra

- `cd admin-web; npm run build`
- `cd admin-web; npx playwright test e2e/maintenance.spec.ts e2e/card-detail.spec.ts e2e/card-photo.spec.ts e2e/wallet.spec.ts e2e/web-top-up.spec.ts e2e/w2.spec.ts`
- `./tools/desktop.ps1 test`
- `./tools/backend.ps1 test` với MySQL thử nghiệm `transport_admin_test` tại cổng 3307.

Nếu database thử nghiệm cũ có migration V10 đã bị loại khỏi checkout, có thể đặt `SPRING_FLYWAY_IGNORE_MIGRATION_PATTERNS=*:missing` riêng cho tiến trình kiểm thử. Không cần sửa lịch sử Flyway hoặc cấu hình ứng dụng đang chạy.

Các bài kiểm tra trình duyệt dùng API/đầu đọc mô phỏng. Kiểm tra bridge dùng transport mô phỏng để xác minh từ chối sai thẻ trước khi gửi PIN, từ chối grant sai và đối chiếu receipt không ghi lại thẻ. Việc xác nhận trực tiếp với JCIDE/đầu đọc của người dùng thực hiện sau khi khởi động lại backend và JavaFX.
