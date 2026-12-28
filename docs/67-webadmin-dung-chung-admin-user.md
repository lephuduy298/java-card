# Webadmin dùng chung màn hình ADMIN và USER

Giao diện ADMIN là chuẩn. Hai role dùng chung shell, trang mặc định `/overview` và các màn hình Tổng quan, Chi tiết thẻ, Giao dịch. ADMIN giữ menu đầy đủ; USER chỉ có **Tổng quan**, **Chi tiết thẻ**, **Giao dịch**.

USER chọn **Chi tiết thẻ** sẽ đọc liên kết hiện tại từ `/api/v1/customer/card`, rồi mở thẳng `/cards/{id}`. Không hiển thị danh sách, bộ lọc hoặc bước Xem chi tiết. Nếu chưa liên kết, màn hình thông báo chưa có thẻ và hướng dẫn liên hệ quầy. `/cards` của ADMIN vẫn mở danh sách như trước. USER không mở được các trang `/reports`, `/users`, `/catalog`; `/account` cũ cũng chuyển về Tổng quan. Liên kết trên Tổng quan chỉ dẫn tới các màn hình còn lại.

| Phạm vi | ADMIN | USER |
|---|---|---|
| Thẻ, ảnh, ví, vé và lịch sử | Toàn hệ thống | Thẻ hiện được liên kết với tài khoản |
| Giao dịch, bộ lọc, xuất CSV | Toàn hệ thống | Chỉ giao dịch của thẻ đang liên kết |
| Nạp tiền, mua/gia hạn vé | Luồng quản trị hiện có | Nạp mô phỏng và mua vé bằng ví cho thẻ của mình |
| Báo cáo, tài khoản, danh mục vé/tuyến | Có màn hình | Không hiển thị; chặn điều hướng trực tiếp |
| Phát hành, sửa hồ sơ, reset PIN, đổi trạng thái, sửa bảng giá, liên kết thẻ, gán quyền | Giữ quyền ADMIN | Không được phép |

`AuthService.readApi` chọn nguồn dữ liệu cho cùng component. ADMIN tiếp tục gọi API hiện tại. API `/api/v1/customer/workspace` giới hạn dữ liệu theo USER với các đường dẫn dưới đây; website USER hiện chỉ dùng chi tiết thẻ và giao dịch/CSV, các API cá nhân khác được giữ để tương thích:

- `GET /cards`: phân trang, tìm mã thẻ/tên không dấu, lọc trạng thái trong phạm vi thẻ liên kết.
- `GET /cards/{id}`, `/cards/{id}/photo`, `/cards/{id}/management`.
- `GET /cards/by-handle/{handle}/maintenance`, `/wallet`, `/travel`.
- `GET /transactions`, `/transactions/export`, `/reports/summary`.
- `GET /catalog`: cùng dữ liệu danh mục/bảng giá với ADMIN, không có quyền sửa.
- `GET /users`: một tài khoản hiện tại; trang sau trả danh sách rỗng.

Các API đọc thẻ xác định chủ sở hữu từ account ID trong phiên và `user_cards`, trả 404 nếu ID/handle không thuộc tài khoản. Danh sách, báo cáo, CSV cũng lọc tại máy chủ theo liên kết này, không theo `created_by`. Hủy liên kết có hiệu lực ở lần đọc tiếp theo. USER chưa liên kết thẻ nhận danh sách rỗng và tổng bằng 0; số dư chưa có dữ liệu được hiển thị là chưa có dữ liệu.

Response workspace có `Cache-Control: no-store`. API ví/vé chỉ trả trường cần cho màn hình, loại bỏ digest và chứng cứ cấp quyền. Danh tính nhân viên/quầy không được trả trong dữ liệu USER. Quyền ghi quản trị vẫn bị chặn tại API, kể cả khi sửa URL hoặc tự gửi yêu cầu.

Nạp tiền/mua vé dùng lại `/api/v1/customer/card`, `/shop`, `/top-ups`, `/pass-purchases`. Form nằm trong vùng thao tác của trang Chi tiết thẻ, dùng cùng kiểu trình bày và xác nhận của ADMIN. USER chỉ có thanh toán bằng ví khi mua vé. UUID giao dịch và payload được giữ khi mất phản hồi; tải lại trang vẫn thử lại cùng giao dịch. Các API Android, bao gồm đổi mật khẩu, và luồng JavaFX hiện có được giữ nguyên.

Nhãn nút vé tháng dùng chung hàm `passActionLabel` cho ADMIN và USER:

- **Gia hạn**: đã có kỳ vé cùng loại, ngày kết thúc từ ngày giao dịch trở đi, gồm cả kỳ vé sắp tới.
- **Đăng ký kỳ tiếp theo**: chưa có kỳ vé cùng loại như trên nhưng có kỳ vé còn hiệu lực/sắp tới trùng phạm vi quyền, ví dụ có vé xe buýt rồi chọn vé liên tuyến.
- **Đăng ký**: không có kỳ vé còn hiệu lực/sắp tới cùng loại hoặc trùng phạm vi; vé đã hết hạn không làm đổi nhãn này.

`/api/v1/customer/shop` trả thêm `bookingDate` và `passes` từ chính live preview dùng tính giá/ngày bắt đầu. USER dùng ngày trên preview thay cho ngày trên trình duyệt hay snapshot cũ. Chọn gói và đọc lại thẻ cập nhật nhãn tương ứng.

Kiểm thử: `CustomerAccessIntegrationTest` và `EncryptedMysqlIntegrationTest` kiểm tra cách ly dữ liệu. `CustomerPurchasesIntegrationTest` kiểm tra metadata live preview và quyền giao dịch USER. Playwright kiểm tra menu theo role, mở thẻ trực tiếp, chưa liên kết/lỗi kết nối/thay liên kết, chặn trang đã bỏ, nhãn vé theo lịch và payload giao dịch.
