# Vé tháng trên web bằng quyền của quầy

Màn đăng ký vé tháng tự đọc thẻ khi mở, hiển thị ba gói BUS30/MET30/ALL30, giá sau ưu đãi, hiệu lực và số dư ví. Đầu đọc nằm trong mục thu gọn. Không nhập PIN khách hàng hoặc chọn ngày. Webadmin hỗ trợ thêm tiền mặt theo [tài liệu45](45-web-ve-thang-tien-mat.md). Bấm đăng ký/gia hạn mở popup kiểm tra gói, kỳ vé và số tiền; chỉ sau xác nhận mới gửi giao dịch mua vé.

Giá, đối tượng ưu đãi, thanh toán bằng ví và lịch 30 ngày dùng cùng quy tắc với JavaFX: gói mới từ hôm nay theo Asia/Ho_Chi_Minh, gói trùng quyền bắt đầu sau ngày kết thúc cuối cùng đã mua. Sau hoàn tất, web đọc lại số dư và lịch vé. Thiếu tiền chỉ hiện **Số dư không đủ** và nút **Nạp tiền**. Quy định đổi PIN lần đầu sau phát hành/reset vẫn có hiệu lực; web không xin PIN để vượt quy định này.

Backend chỉ cấp quyền khi có nhân viên ADMIN/OPERATOR đang được phép quản lý thẻ, thiết bị QUAY_DICH_VU hợp lệ và grant web còn hiệu lực, khớp UUID/thẻ/gói/giá/ngày. READ_PASS chỉ cấp quyền đọc trạng thái vé, không cấp quyền mua. Applet kiểm tra xác thực của quầy trước khi trừ ví, dùng lại quyết định mua vé hiện có và trả biên nhận có AES-CMAC. Backend chỉ chốt giao dịch khi biên nhận khớp quyền đã cấp và quyết định đã đặt. Không thay đổi kiểm tra PIN của lệnh khách hàng cũ.

Nhật ký dùng loại COUNTER_PASS riêng. Sau WRITE_STARTED chỉ đọc lại biên nhận, không phát lại lệnh mua. Nếu đã có biên nhận trong outbox, đối chiếu chỉ cần HTTP và không cần đầu đọc. UUID cũ không được chuyển từ giao dịch PIN sang COUNTER. Journal cũ vẫn được đối chiếu theo phương thức ban đầu.

## Cập nhật và chạy

1. Chạy lại backend để áp dụng Flyway **V19**; giữ khóa quyền quầy hiện có.
2. Build và chạy lại JavaFX/bridge. Web đang chạy dev server sẽ nhận giao diện mới.
3. Build CAP bằng `tools/build-applet.ps1 -KitRoot C:/JavaCardKit -HostJava 'C:/Program Files/Java/jdk-21/bin/java.exe'`. CAP nằm tại `card-applet/bin/vn/transport/card/javacard/card.cap`.
4. Cài CAP mới trên **thẻ thử trống riêng**, phát hành từ website để cấp khóa quyền quầy, rồi hoàn tất đổi PIN lần đầu tại quầy. Không cài đè CAP hoặc reset simulator đang chứa thẻ cần giữ. CAP cũ không có feature19 sẽ báo cần cập nhật trước khi tạo giao dịch.

Không tự cài CAP, khởi động lại JCIDE hoặc thay đổi thẻ thật trong các bước kiểm tra mã nguồn.

## Kiểm tra

- Backend: toàn bộ bài kiểm tra, gồm grant đọc/mua riêng, chặn phiên chỉ có khóa thiết bị, biên nhận bị sửa, chặn xác nhận không có xác thực và xác nhận lặp không trừ ví hai lần.
- `tools/test-applet.ps1`: quyền đọc giới hạn, mua bằng ví không PIN, biên nhận bền vững, chặn phát lại, thiếu tiền, lịch đủ tám kỳ, độ dài biên nhận tối đa và chính sách đổi PIN lần đầu.
- `tools/test-counter-admin.ps1`: chạy bridge thật và mã nguồn applet qua JCA-backed doubles, mua/gia hạn/thiếu tiền, mất phản hồi thẻ, mất ACK, đối chiếu không đầu đọc, CAP cũ và grant bị từ chối. Đếm lệnh VERIFY_PIN bằng 0 cho toàn bộ luồng web vé tháng.
- Playwright `e2e/card-detail.spec.ts`: tự đọc giá, không có ô PIN, popup/hủy, kỳ vé tự động, nối sang nạp tiền, đối chiếu cùng UUID và màn 390px không tràn ngang.
- JavaFX: MonthlyPassPaymentUiSmoke, AutomaticPassStartUiSmoke, PricingUiSmoke.

Các kiểm tra dùng dữ liệu và thiết bị giả lập tách biệt; chưa cài hoặc thử CAP mới trên JCIDE đang chạy của người dùng. Chi tiết giao thức ở [counter-monthly-pass.md](../protocol/counter-monthly-pass.md).
