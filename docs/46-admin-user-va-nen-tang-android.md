# Tài khoản ADMIN/USER và nền tảng cho Android

## Phạm vi đã chuẩn bị

- ADMIN: quản trị website và thao tác tại quầy JavaFX.
- USER: tài khoản hành khách, đăng nhập website tại `/overview` và dùng chung màn hình ADMIN; dữ liệu giới hạn theo thẻ liên kết. Menu USER chỉ có Tổng quan, Chi tiết thẻ và Giao dịch; `/account` chuyển về Tổng quan. Xem [giao diện chung ADMIN/USER](67-webadmin-dung-chung-admin-user.md).
- Tạo/cập nhật tài khoản chỉ chấp nhận một role: ADMIN hoặc USER. Mật khẩu tối thiểu 8 ký tự, tối đa 72 byte UTF-8, băm bằng PasswordEncoder hiện có.
- ADMIN liên kết tài khoản USER với một thẻ đã phát hành thành công bằng mã thẻ. Một tài khoản có tối đa một thẻ hiện tại; một thẻ thuộc tối đa một tài khoản.
- Android tiếp tục đọc thẻ từ `/api/v1/customer/card`. Website dùng `/api/v1/customer/workspace/**` để trả dữ liệu cho màn hình chung; API kiểm tra liên kết từ tài khoản đăng nhập trước khi đọc thẻ theo ID/handle.
- USER không truy cập API danh sách thẻ, quản trị, giao dịch toàn hệ thống, bridge hay terminal.
- Thay role hoặc trạng thái hoạt động tăng `auth_version`, vô hiệu hóa phiên cũ khi có yêu cầu tiếp theo. Việc khóa rồi mở lại tài khoản không khôi phục phiên đã cấp trước đó.
- Hủy liên kết có hiệu lực ở lần đọc tiếp theo; không xóa tài khoản, hồ sơ, ví hoặc lịch sử của thẻ.

## Dữ liệu và migration

V22 thêm role USER, `users.auth_version` và bảng `user_cards`. V23 thêm quyền USER cho tài khoản OPERATOR/AUDITOR cũ không có ADMIN. Các bản ghi role lịch sử được giữ nguyên để tránh xóa dữ liệu; ứng dụng chỉ nhận ADMIN/USER khi đăng nhập hoặc gán quyền. Không sửa migration đã áp dụng và không chạy Flyway repair để che sai khác lịch sử.

Các tài khoản cũ không tự được gắn với những thẻ do họ phát hành: `created_by` là người thực hiện, không phải chủ thẻ. ADMIN xác minh và liên kết riêng từng tài khoản. Nếu tài khoản có thẻ liên kết, cần hủy liên kết trước khi đổi thành ADMIN. Khi cấp lại thẻ, hủy liên kết cũ rồi liên kết thẻ mới.

Trang Tài khoản cho phép tạo tài khoản và liên kết/hủy liên kết. Chưa triển khai đăng ký công khai, xác minh email, OTP, đăng nhập xã hội hoặc khôi phục mật khẩu tự động. Không tự sinh tài khoản hoặc mật khẩu từ PIN, mã thẻ hay ngày sinh.

## Hợp đồng kết nối Android

Dùng HTTPS đến backend Spring Boot. Android không kết nối MySQL và không gọi cầu nối JavaFX `127.0.0.1:8765` trên máy quầy.

1. `GET /api/v1/auth/csrf`: giữ cookie phiên và lấy `token`, `headerName`.
2. `POST /api/v1/auth/login`: gửi JSON `username`, `password`, cookie và header CSRF. Giữ cookie session sau đăng nhập; server có thể đổi session ID.
3. Gọi lại `GET /api/v1/auth/csrf` để lấy token mới sau đăng nhập.
4. `GET /api/v1/me`: khôi phục danh tính tài khoản. App hành khách chỉ tiếp tục khi có role USER, không sử dụng tài khoản ADMIN tại app hành khách.
5. `GET /api/v1/customer/card`: đọc thẻ của tài khoản. `card:null` là chưa liên kết; `wallet:null` là chưa có số dư đã đồng bộ.
6. `POST /api/v1/auth/logout`: gửi cookie và CSRF hiện tại; sau HTTP 204 xóa dữ liệu phiên cục bộ.

Mỗi thiết bị có phiên riêng. Thời hạn session hiện tại là 30 phút không hoạt động. HTTP 401 yêu cầu đăng nhập lại; HTTP 403 là không được cấp quyền, không tự đổi role hoặc thử API quản trị. Không lưu mật khẩu/PIN vào bộ nhớ lâu dài hoặc log. Không gắn khóa thiết bị quầy vào APK.

Số dư/vé trả về là bản đồng bộ trong database với thời điểm cập nhật. Đăng nhập app không đồng nghĩa đã xác thực PIN trên thẻ. Kết nối NFC và lệnh đọc/ghi thẻ là phần riêng, phụ thuộc thẻ vật lý và quyền thao tác, chưa nằm trong thay đổi tài khoản này.

Hợp đồng máy đọc: `api/foundation.openapi.yaml` và `api/customer.openapi.yaml`.

## Kiểm thử trước khi dùng

- Backend: CustomerAccessIntegrationTest kiểm tra đăng nhập USER, CSRF, chặn API quản trị, cách ly hai chủ thẻ, liên kết độc quyền, hủy liên kết, từ chối role cũ và thu hồi session.
- Browser: user-accounts.spec.ts kiểm tra phân trang đích theo role, menu USER, liên kết/hủy liên kết và giao diện điện thoại.
- Giữ nguyên kiểm thử JavaFX và bridge cho ADMIN; danh tính thiết bị TERMINAL vẫn là danh tính kỹ thuật, không phải role có thể gán cho người dùng.
