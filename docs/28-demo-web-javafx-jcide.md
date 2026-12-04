# Demo Web – JavaFX – JCIDE

Cập nhật 04/12/2026. Một thẻ ảo JCIDE dùng xuyên suốt; JavaFX lần lượt mô phỏng quầy, trạm xe buýt và trạm tàu điện. Một lần quét xác nhận một lượt đi, không có check-in/check-out.

## Trách nhiệm các application

- Website: quản trị thẻ, tài khoản, thiết bị, giao dịch và báo cáo; phát hành và nạp tiền qua dịch vụ cục bộ khi có đúng thẻ.
- JavaFX: kết nối PC/SC, phiên nhân viên/thiết bị chung, ba tab Quầy dịch vụ / Trạm xe buýt / Trạm tàu điện. Quầy có phát hành theo phiếu, sửa hồ sơ/ảnh/PIN trực tiếp, ví/nạp tiền và vé tháng.
- JCIDE: chạy applet lưu hồ sơ, ảnh, PIN, tiền, vé và counter/receipt. Thẻ quyết định số dư và vé; backend chỉ giữ snapshot đã đồng bộ.

## Khởi động

1. Mở MySQL/backend/Angular theo cấu hình IDE hiện có. Không dùng DB người dùng để chạy harness.
2. Chạy applet trong JCIDE và bật đầu đọc PC/SC ảo. Dùng thẻ thử trống riêng cho phát hành; không cài lại thẻ đang chờ đối chiếu.
3. Run `vn.transport.desktop.ui.DesktopLauncher` với JDK21 và working directory của checkout.
4. Dịch vụ bridge tự chạy tại `http://127.0.0.1:8765`. Không có tab Kết nối web, mã pairing hoặc thao tác sao chép mã. Thanh trạng thái JavaFX báo dịch vụ đang chạy hoặc cho thử lại nếu lỗi.
5. Bridge lấy credential quầy từ `.local/terminal-credentials.properties` một lần khi khởi động. Sau khi thay file này, khởi động lại JavaFX khi không còn thao tác đang chạy. Đổi credential phiên JavaFX không đổi danh tính bridge.
6. Trên JavaFX, chọn đầu đọc và Kết nối. Ở phần phiên thiết bị, chọn file credential, nhập nhân viên/mật khẩu rồi Đăng nhập thiết bị. Backend xác định tab được dùng; bấm tab không tự cấp quyền.

Các origin demo được chấp nhận tự động: `http://127.0.0.1:4200` và `http://localhost:4200`. Bridge chỉ bind loopback. Đây là mô hình cùng máy của đồ án, không phải triển khai nhiều trạm thực tế.

## Phát hành và nạp trên web

1. Danh sách thẻ → Chuẩn bị phát hành. Website tự tìm bridge; có thể bấm Tìm đầu đọc cục bộ để thử lại.
2. Chọn đúng reader, nhập hồ sơ/ảnh/PIN và phát hành. PIN chỉ gửi tới loopback, không qua backend.
3. Mở chi tiết thẻ → Ví và lịch sử nạp tiền → Nạp tiền vào thẻ đang kết nối. Chọn đúng reader, số tiền, PIN rồi Nạp tiền từ web.
4. Nạp từ 1 đến 5.000.000đ/lần, trần ví 10.000.000đ. Bridge kiểm tra đúng cardHandle trước PIN/ghi; web không đặt số dư trực tiếp.
5. Cùng một UUID được giữ qua timeout/reload. Nút Tiếp tục yêu cầu chưa gửi chỉ xuất hiện khi yêu cầu chưa được dispatch hoặc bridge xác nhận chắc chắn chưa ghi. Các kết quả chưa rõ chỉ được đối chiếu.
6. Có receipt trong outbox thì đối chiếu không cần PIN/thẻ/PCSC. Chưa có receipt thì nhập PIN mới và dùng đúng thẻ, journal, nhân viên và thiết bị gốc. Thiếu journal không được tự nạp lại.

Grant backend được cấp tự động theo phiên web, UUID, thẻ, số tiền và quầy. Grant không phải mã người dùng phải sao chép; không dùng grant phát hành cho nạp tiền. Không lưu PIN/password/grant trong browser storage; chỉ metadata giao dịch cần phục hồi được giữ trong sessionStorage.

## Thao tác JavaFX

- Quầy: phát hành theo phiếu web; đọc hồ sơ bằng PIN rồi sửa tên/ngày sinh/ưu tiên hoặc chọn ảnh; nhập PIN mới cho thao tác ghi. Ảnh được chuẩn hóa JPEG tối đa96×96/2KiB, chỉ thành ảnh hiện tại trên web sau confirm.
- Đổi PIN: nhập PIN hiện tại, PIN mới và xác nhận PIN mới. Sau đó dùng PIN mới để đọc/giao dịch.
- Ví: xác thực và đọc ví, nhập số tiền, nhập PIN mới và nạp. Đối chiếu giao dịch chờ trước khi nạp tiếp.
- Vé tháng: quầy mua/gia hạn30ngày, xác nhận đã thu phí mô phỏng. Không trừ ví.
- Trạm bus/metro: đăng nhập bằng credential đúng vai, đọc ví/vé, chọn trạm/ngày demo và nhập PIN để xác nhận lượt. Vé tháng hợp lệ ưu tiên, không trừ ví. Nếu không có vé hợp lệ, trả bằng ví cần đồng ý riêng và PIN mới.

Đổi phiên/thẻ hoặc web ghi sẽ xóa PIN và readback cũ. Đổi thiết bị kết thúc phiên xác thực thẻ trong queue. Bridge và mọi tab JavaFX dùng cùng hàng đợi/journal, nên không thể ghi đồng thời.

## Kịch bản demo một thẻ

| Bước | Kết quả |
| --- | --- |
| Phát hành trên web, đối tượng bình thường | Hồ sơ/ảnh được xác nhận |
| Nạp100.000đ trên web | Ví100.000đ |
| Trạm bus B01, chưa có vé tháng | Từ chối, ví không đổi |
| Đồng ý trả ví, PIN mới | Ví92.000đ |
| Quầy mua vé tháng B01, thu mô phỏng200.000đ | Ví vẫn92.000đ |
| Bus B01 trong hạn vé | Lượt thành công, cước0đ |
| Metro M01, đồng ý trả ví | Ví77.000đ |
| Quầy nạp20.000đ bằng JavaFX | Ví97.000đ |
| Web xem lịch sử/báo cáo/CSV | Không tính trùng; phí vé tháng báo riêng |

## Journal cũ và giới hạn bằng chứng

SQLite được thêm cột terminal_id, không xóa journal cũ. Nếu journal cũ thiếu terminal, service chỉ nhận lại binding khi intent backend xác minh được thiết bị gốc. PREPARING cũ chưa có intent không đủ bằng chứng; giữ nguyên để đối chiếu thủ công, không tự nhận thành thiết bị mới.

Kiểm thử tự động dùng applet source với behavioral doubles, HTTP/MySQL test và JavaFX/browser thật. Chúng không thay thế nghiệm thu CAP/JCIDE, EEPROM, reset/mất điện. AES, chữ ký và nhiều thẻ mô phỏng vẫn là công việc riêng. Không đánh dấu đã nghiệm thu simulator nếu chưa chạy trực tiếp.
