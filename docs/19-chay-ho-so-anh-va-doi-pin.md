# Chạy hồ sơ, ảnh và đổi PIN bằng IDE

> Luồng giao diện trong tài liệu này thuộc đợt trước. Hướng dẫn hiện tại là [tài liệu21](21-phieu-tren-web-va-quay-javafx.md): chuẩn bị hồ sơ/ảnh trên web, JavaFX nhận phiếu và nhập PIN; FlywayV4. Không cài lại applet nếu đã có bản hỗ trợ các lệnh maintenance.


Cập nhật 01/12/2026. Mã cho lát cắt H2..H5 ở [kế hoạch 18](18-ke-hoach-ho-so-anh-va-doi-pin.md) đã được bổ sung và kiểm thử tự động. Chưa đủ nghiệm thu bộ nhớ, transaction/reset/đổi PIN trên JCIDE; xem [kết quả 20](20-ket-qua-ho-so-anh-va-doi-pin.md). Không có ví/vé, AES hoặc lưu nhiều thẻ qua restart trong đợt này.

## Khởi chạy

1. Giữ MySQL hiện tại cổng **3306**. Trong IntelliJ Run lại `TransportBackendApplication`. Flyway V3 thêm `card_profiles` (snapshot hiện tại) và `card_operations` (phiếu), không sửa migration V1/V2. Hồ sơ phát hành gốc được giữ trong `card_issuances`; thẻ CONFIRMED cũ được tạo snapshot revision1 khi migrate.
2. Cập nhật source applet trong project JCIDE: `card-applet/src/vn/transport/card/TransportApplet.java`, đồng bộ với bản Maven ở `card-applet/src/main/java/vn/transport/card/TransportApplet.java`. Chỉ dùng một bản trong project. Build/Debug theo cách đã chạy thành công. AID giữ nguyên, protocol2 mở rộng có GET_METADATA. Bản applet cũ không có các lệnh mới.
3. Dùng **thẻ demo mới** nếu cài bản mới làm mất dữ liệu. Chỉ làm khi không còn phiếu chờ cần thẻ gốc; bản ghi thẻ cũ trên web không tự chuyển sang thẻ mới. Việc bảo toàn bộ nhớ qua đóng JCIDE chưa được triển khai.
4. Run `vn.transport.desktop.ui.DesktopLauncher` trong IntelliJ với JDK21, Maven Reload nếu IDE chưa nhận lớp mới. Kết nối reader và phát hành thẻ mới như [tài liệu 15](15-phat-hanh-the-va-xem-tren-web.md).
5. Đăng nhập quầy ở tab **Phát hành thẻ** bằng tài khoản/credential đã có. Tab **Hồ sơ, ảnh và PIN** dùng cùng staff session và cùng journal, không cần account mới.
6. Angular vẫn Run script `start` trong IDE, mở localhost4200. Các cổng3307/8081/4201 trong bằng chứng là môi trường thử riêng.

## Đọc và sửa hồ sơ

Trong tab **Hồ sơ, ảnh và PIN**, nhập PIN hiện tại → **Xác thực và đọc đầy đủ**. Ứng dụng hiển thị họ tên/ngày sinh/đối tượng/ảnh, mã thẻ và revision. Sau đọc, phiên kết thúc; cần nhập lại PIN trước thao tác ghi.

Sửa tên, ngày sinh hoặc ưu tiên → nhập PIN hiện tại → **Cập nhật hồ sơ**. Quầy kiểm tra định danh, đặt phiếu online, ghi journal, VERIFY rồi cập nhật thẻ. Sau commit, đọc lại và confirm HTTP. Chỉ thông báo đã xác nhận khi có ACK backend. Mã thẻ/handle/issuanceId không đổi.

Trên web, vào **Danh sách thẻ → Xem chi tiết**. Phần trên là hồ sơ đăng ký ban đầu; phần **Hồ sơ hiện tại đã xác nhận** là snapshot mới. Snapshot có revision và thời điểm quan sát, mức chứng cứ quầy báo cáo.

## Tạo phiếu hồ sơ từ website

Ở chi tiết thẻ CONFIRMED, ADMIN hoặc OPERATOR trong scope nhập nội dung đề nghị → **Tạo phiếu cập nhật**. Hồ sơ hiện tại chưa đổi. Sao chép UUID trong danh sách phiếu.

Tại JavaFX, đăng nhập **đúng nhân viên đã tạo phiếu**, kết nối đúng thẻ, nhập UUID vào ô mã phiếu, nhập PIN → **Thực hiện phiếu web**. Quầy nhận phiếu, lấy nội dung từ backend (không lấy các ô hồ sơ JavaFX), kiểm tra revision/identity và ghi/đọc lại/confirm. Một phiếu đã nhận gắn với đúng terminal đó; không tự chuyển máy để vượt scope.

Mỗi thẻ chỉ một phiếu chưa xác nhận. AUDITOR không được tạo phiếu và không thấy hồ sơ/chi tiết phiếu chưa che. Website không gửi APDU, không đổi PIN hoặc ghi ảnh.

## Ảnh

**Chọn ảnh JPEG/PNG** → ứng dụng kiểm tra nguồn tối đa10MB/16 triệu điểm ảnh, thu nhỏ tối đa96px rồi giảm tiếp nếu cần để JPEG không quá **2048 byte**. Đây là ảnh nhỏ cho demo, chưa phải mức8KiB từng đề xuất. Giới hạn2KiB trong mã đã build CAP, chưa có phép đo dung lượng/commit buffer trên JCIDE đang dùng.

Nhập PIN hiện tại → **Ghi ảnh lên thẻ**. JavaFX gửi BEGIN, WRITE theo chunk220 byte, COMMIT. Sau đó VERIFY lại để đọc đúng byte ảnh, so SHA-256 và xác nhận backend. Server chỉ giữ độ dài/digest metadata, không giữ ảnh. Đọc đầy đủ sẽ đọc ảnh từ thẻ; muốn thay ảnh phải chọn lại file mới.

## Đổi PIN

Nhập PIN hiện tại, PIN mới6 chữ số, nhập lại PIN mới → **Đổi PIN**. PIN cũ được VERIFY trên thẻ; PIN mới chỉ gửi qua APDU, không đi qua HTTP hoặc SQLite/log. Applet đổi PIN cùng receipt trong transaction và kết thúc quyền phiên.

Sau thông báo thành công, nhập **PIN mới** để đọc. Không tự kiểm tra bằng PIN cũ trên thẻ cần giữ tries. Đây là đổi PIN chưa AES; G3 sẽ bổ sung chuyển khóa dữ liệu.

## Khi lỗi hoặc mất phản hồi

Giữ đúng thẻ, đúng backend/nhân viên/terminal và file `.local/issuance-journal.sqlite`. Đây là journal dùng chung, tối đa một nghiệp vụ chưa đối chiếu trên máy; không bắt đầu phát hành/cập nhật khác khi còn phiếu. Journal chỉ giữ ID/digest/tiến độ, không giữ hồ sơ/ảnh/PIN. Digest đổi PIN không dẫn xuất từ PIN.

- Lỗi reserve bị backend từ chối rõ ràng400/403/404/409 trước khi RESERVED: chỉ bỏ dòng PREPARING của đúng request, chưa có APDU ghi. Lỗi mạng không tự bỏ dòng.
- RESERVED và chưa WRITE_STARTED: dùng lại đúng nội dung/nút ban đầu để tiếp tục; phiếu web dùng lại cùng UUID. Sai PIN không tự ghi thẻ.
- WRITE_STARTED hoặc đã commit: dùng **Đối chiếu cập nhật**. PROFILE/PHOTO cần PIN hiện tại để đọc lại. PIN không cần nhập PIN vào nút đối chiếu: app chỉ kiểm tra receipt/revision và đồng bộ, không tự thử PIN cũ/mới.
- Nếu backend đã CONFIRMED nhưng ACK mất, đối chiếu trả lại phiếu đã xác nhận và giải phóng journal, không ghi lại APDU.
- Nếu thẻ khác/receipt khác hoặc không có receipt tương ứng: không confirm, không tự ghi lại, không xóa journal. Ảnh dở dang hoặc lệnh bị từ chối sau WRITE_STARTED có thể cần xử lý thủ công; chưa có UI hủy/giải quyết các phiếu này. Giữ dữ liệu để đối chiếu, không xóa file hoặc cài lại thẻ để bỏ qua.

Mất thẻ mô phỏng sau đóng JCIDE không khôi phục từ MySQL được. Mốc nhiều thẻ/lưu trạng thái vẫn ở cuối G2 trước G3 theo [tài liệu 17](17-ke-hoach-quan-ly-nhieu-the-mo-phong.md).

Đặc tả: [APDU mở rộng](../protocol/examples/stage-2-maintenance.md) và [HTTP maintenance](../api/maintenance.openapi.yaml).
