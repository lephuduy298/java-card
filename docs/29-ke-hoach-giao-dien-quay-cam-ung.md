# Kế hoạch giao diện JavaFX quầy dịch vụ

## Mục tiêu
Giao diện sáng rõ, thao tác bằng chuột/cảm ứng; PIN và số tiền nhập bằng phím 0–9 trên màn hình. Tên và thông tin văn bản có bàn phím chữ với dấu tiếng Việt. Bàn phím vật lý vẫn dùng được.

## Bố cục
- Thanh đầu: thương hiệu và tên điểm dịch vụ. Quản trị tài khoản/thiết bị thực hiện trên website.
- Cột trái: chọn đầu đọc, kết nối, trạng thái thẻ và thao tác đọc nhanh.
- Vùng giữa: nhóm quầy / xe buýt / tàu điện và biểu mẫu nghiệp vụ theo từng khu vực.
- Cột phải: bàn phím ảo bám theo ô đang chọn; PIN hiển thị che.
- Màn hình nhỏ: biểu mẫu tự xếp thành một cột, nội dung cuộn độc lập.

## Các hạng mục
1. Tạo stylesheet JavaFX, thành phần card, tiêu đề, thông báo và nút có kích thước dễ bấm.
2. Bàn phím số, chữ, ký tự; sửa theo vị trí con trỏ, xóa ký tự, xóa hết; chặn nhập vào ô khóa.
3. Mệnh giá nạp nhanh; nút chọn tuyến/trạm/gói vé; chọn ngày/tháng/năm bằng hộp lịch.
4. Sắp xếp hồ sơ/ảnh, đổi PIN hai bước và vé theo nhóm tác vụ; phát hành chỉ qua website.
5. Giữ hàng đợi xử lý thẻ, trạng thái nghiệp vụ, phân quyền và cách đối chiếu hiện có.
6. Kiểm thử số tiền/PIN bằng chuột, che PIN, không tự gửi giao dịch khi chọn mệnh giá, giữ focus khi polling; chạy hồi quy đổi PIN và dịch vụ web.
7. Chụp và kiểm tra các màn hình JavaFX trước khi bàn giao.

## Phạm vi
Thay đổi giao diện JavaFX. Các nghiệp vụ hiện có tiếp tục sử dụng cùng lớp service, backend, journal và applet. Luồng đổi PIN vẫn bắt buộc xác thực PIN cũ trước.
## Kết quả triển khai

Cập nhật 21/12/2026: thanh ba tab luôn hiện; quầy có PIN riêng, hai trạm dùng không PIN và có credential riêng. Hành vi giới hạn/ẩn tab theo phiên trong kết quả cũ bên dưới đã được thay bằng [luồng ba tab mới](30-ba-tab-va-tram-khong-pin.md).

- Hoàn thành bố cục quầy dịch vụ và stylesheet đóng gói trong desktop-app; bỏ thông tin đăng nhập/cấu hình nhân viên khỏi JavaFX.
- Có bàn phím 0–9, chữ thường/hoa, ký tự và dấu tiếng Việt; PIN che nội dung và giới hạn 6 chữ số.
- Có mệnh giá nạp nhanh, nút chọn trạm/tuyến/gói vé và lịch chọn ngày/tháng/năm.
- JavaFX tự kết nối thiết bị bằng credential đã cấp. Khách đưa thẻ → nhập PIN → Bắt đầu sử dụng; cùng phiên dùng cho hồ sơ, ví và vé. Đổi PIN vẫn xác thực PIN cũ trước.
- Màn hình chào thay biểu mẫu bị khóa. Không có tab phát hành, tài khoản nhân viên hoặc cấu hình thiết bị.
- Phiên khách xóa khi kết thúc, hết 2 phút không thao tác, rút/đổi thẻ, web ghi, thay vai trò/thu hồi thiết bị hoặc đổi PIN thành công.
- 65 unit test desktop và 23 test backend (không dùng DB) PASS, gồm bộ lọc bảo mật thực, CSRF, thu hồi/quyền thiết bị, giới hạn API và quyền sở hữu phiếu.
- ServiceCounterUiSmoke PASS: PIN sai không mở phiên; PIN đúng dùng cho hồ sơ/nạp tiền/mua vé không nhập lại; giữ đổi PIN hai bước; kết thúc xóa dữ liệu khách.
- DeviceRolesUiSmoke PASS: đổi vai trò quầy/bus/metro từ server đóng phiên và giới hạn tab; đổi thẻ không gửi PIN cũ; rút thẻ hoặc thu hồi thiết bị đóng truy cập.
- Ảnh giao diện mới: `integration-tests/target/customer-{welcome,counter,wallet,pass}.png`.
- Các kiểm thử UI dùng applet nguồn và HTTP fixture riêng; không phát hành, nạp tiền hoặc thay đổi thẻ/DB người dùng.
- InputFocusUiSmoke PASS: 120 ký tự và con trỏ giữ nguyên qua 8 lần đọc trạng thái, 39 lần web dò đầu đọc và làm mới quyền/CSRF. UnifiedDesktopUiSmoke và PinChangeUiSmoke PASS.
