# Phát hành trực tiếp trên website

Cập nhật 04/12/2026. Hướng dẫn hiện hành nằm tại [demo Web – JavaFX – JCIDE](28-demo-web-javafx-jcide.md).

1. Mở backend, Angular, JCIDE và `vn.transport.desktop.ui.DesktopLauncher`.
2. Bridge tự chạy trên127.0.0.1:8765 với credential quầy; không cần mã pairing, không còn tab Kết nối web.
3. Website → Danh sách thẻ → Chuẩn bị phát hành. Chọn reader, nhập hồ sơ/ảnh/PIN và phát hành.
4. PIN chỉ gửi loopback; backend cấp grant theo phiên/phiếu/quầy. Ảnh được xác nhận sau ghi và đọc lại.
5. Mất phản hồi: giữ đúng thẻ/journal và dùng Đối chiếu kết quả. Không tạo phiếu mới hoặc cài lại thẻ.
6. Nạp từ web nằm ở chi tiết thẻ → Ví và lịch sử nạp tiền; dùng grant nạp riêng, cùng queue/journal và PIN cục bộ.

Các kết quả kiểm thử ghi ở tài liệu24 thuộc bản lịch sử; không dùng hướng dẫn pairing cũ cho bản hiện tại. AES/chữ ký chưa triển khai.