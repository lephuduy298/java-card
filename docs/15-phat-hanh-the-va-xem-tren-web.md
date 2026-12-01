# Phát hành thẻ từ JavaFX và xem trên website

> Luồng giao diện trong tài liệu này thuộc đợt trước. Hướng dẫn hiện tại là [tài liệu21](21-phieu-tren-web-va-quay-javafx.md): chuẩn bị hồ sơ/ảnh trên web, JavaFX nhận phiếu và nhập PIN; FlywayV4. Không cài lại applet nếu đã có bản hỗ trợ các lệnh maintenance.


## Phạm vi hiện tại

Luồng đầu tiên của G2/W1 đã có mã: đăng nhập nhân viên quầy, đặt trước mã thẻ, ghi hồ sơ/PIN vào applet mới một lần, đọc lại định danh/hồ sơ, xác nhận lên MySQL, tìm kiếm/xem thẻ trên Angular. Giai đoạn này chỉ dùng hồ sơ giả. Đợt mở rộng hồ sơ/ảnh/đổi PIN đã có mã, xem [hướng dẫn19](19-chay-ho-so-anh-va-doi-pin.md). Chưa có ví/vé, chữ ký thẻ hoặc đồng bộ giao dịch tài chính.

Backend mặc định vẫn kết nối MySQL 3306 của bạn; các cổng 3307/8081/4201 chỉ được dùng cho kiểm thử riêng. Không cần đổi cổng IDE đang dùng.

## 1. Run lại backend bằng IDE

Giữ cấu hình MySQL 3306 theo [hướng dẫn IDE](14-chay-bang-ide-va-mysql-3306.md). Stop rồi Run `TransportBackendApplication` để Flyway áp dụng V2. V1 users/roles/audit và tài khoản đã có được giữ nguyên; V2 thêm `terminals`, `card_issuances`, không tạo lại database.

Lần đầu backend mới tự tạo credential HTTP quầy tại `.local/terminal-credentials.properties` trong thư mục gốc dự án. File có terminal.id và terminal.key, không phải tài khoản web, PIN hay khóa ký APDU. Backend chỉ lưu SHA-256 của key trong registry và không in key ra log. Không đưa file lên web/repository. JavaFX cần đọc đúng file này. Không tự xóa để đổi key; nếu key không khớp DB, backend dừng bootstrap thay vì ghi đè. Khi chạy ngoài checkout hoặc dùng credential do hệ thống cấp riêng, tắt `app.terminal.local-bootstrap` và quản lý provisioning riêng (chưa có UI W2).

Nhân viên phải đăng nhập JavaFX bằng account ADMIN/OPERATOR. Session đó độc lập với cookie đăng nhập browser. API phát hành yêu cầu đồng thời staff session, CSRF và credential terminal QUAY_DICH_VU đang enabled. Đăng nhập website một mình không có quyền gửi sự kiện quầy. G2 chưa có chữ ký thiết bị trên APDU, vì vậy đây vẫn là bản phát triển, không phải bảo mật G4.

## 2. Build/Debug applet mới trong JCIDE

Source G2 đang build: `card-applet/src/main/java/vn/transport/card/TransportApplet.java`. Bản cho cấu trúc source JCIDE hiện có ở `card-applet/src/vn/transport/card/TransportApplet.java` đã được cập nhật đồng bộ. Chỉ đưa một bản vào project/compiler; không import cả hai như hai class khác nhau. Nếu bạn đã copy sang project khác thì cập nhật đúng source project đó trước Build.

Package/class/AID giữ như G1. Applet hiện dùng protocol 2 và install không có PIN/hồ sơ mẫu. Giữ instance/bản demo G1 nếu cần, sau đó load/install một instance G2 mới theo quy trình JCIDE. Xóa/cài lại applet sẽ mất dữ liệu trên instance đó; đừng làm với thẻ cần giữ để đối chiếu. Source G1 được giữ tại `card-applet/legacy-stage-1/TransportApplet.java`, ngoài source tree đang build.

Chạy Debug simulator và bật PC/SC như lần kết nối đã thành công. Thẻ G2 vừa cài phải trả status `02 00 05 03 9000` (chưa phát hành). Nếu còn `01 01 05 01`, đó là applet G1; không dùng nó để phát hành. G2 chỉ nhận INITIALIZE một lần. Không có factory reset trong ứng dụng.

### Giữ trạng thái và phát hành thẻ tiếp theo

Người dùng đã xác nhận phát hành/đọc thành công, nhưng sau mở lại JCIDE/Debug gặp trạng thái chưa phát hành. Chọn reader 0/1 không chọn giữa thẻ cũ/mới. Phát hành bị từ chối trên ACTIVE là đúng thiết kế, không tự tạo thẻ khác.

Không coi Save project hoặc CAP là bản lưu dữ liệu thẻ. [Trả lời của nhóm sản phẩm JavaCardOS](https://javacardos.com/javacardforum/viewtopic.php?t=551) nêu trạng thái giữ trong phiên đang chạy và mất khi Terminate rồi khởi động lại; nguồn từ 2016, cần đối chiếu phiên bản thực tế trước khi hướng dẫn lưu/khôi phục. Nếu cần giữ thẻ trong phiên hiện tại, ngắt JavaFX nhưng giữ simulator chạy, không cài lại applet. Không thể khôi phục nguyên thẻ/PIN chỉ từ registry MySQL.

Mốc [quản lý nhiều thẻ mô phỏng có lưu trạng thái](17-ke-hoach-quan-ly-nhieu-the-mo-phong.md) được dời xuống cuối G2, sau nghiệp vụ/W2 và trước mã hóa G3. Mã [hồ sơ, ảnh và đổi PIN](19-chay-ho-so-anh-va-doi-pin.md) đã bổ sung theo kế hoạch18; còn chờ nghiệm thu JCIDE. Chức năng tạo/chọn/gắn/tháo và lưu qua restart chưa có trong bản hiện tại. Nếu còn phiếu chờ, giữ journal và thẻ gốc; không Terminate/cài lại để phát hành tiếp.

## 3. Run JavaFX bằng IDE

Import Maven `desktop-app/pom.xml`, reload dependency (thêm Jackson/SQLite). Chọn JDK 21 và Run main class **`vn.transport.desktop.ui.DesktopLauncher`**. Đây là launcher Java thường dành cho IDE, gọi JavaFX và đặt cache trong workspace. Working directory nằm trong checkout, ví dụ `desktop-app` hoặc thư mục gốc, để tìm `.local` đúng vị trí. Cách chạy Maven JavaFX đã có vẫn được giữ nhưng không bắt buộc gõ lệnh.

Ở tab **Kết nối và đọc thẻ**, tìm reader → chọn JAVACOS Virtual Contact Reader → Kết nối. Không cần PIN để kết nối thẻ trống.

Ở tab **Phát hành thẻ**:

1. Backend URL mặc định `http://127.0.0.1:8080`.
2. File credential trỏ tới `.local/terminal-credentials.properties` backend vừa tạo; field mặc định tự điền theo checkout.
3. Nhập username/password nhân viên rồi bấm **Đăng nhập quầy**. Nếu dùng initializer mặc định ở 3306, account mới là `admin` / `Admin@123456`; account đã tồn tại vẫn dùng password cũ.
4. Nhập họ tên giả (tối đa 120 byte UTF-8), ngày sinh từ 1900 đến hiện tại, đối tượng và PIN ban đầu đúng 6 chữ số. DatePicker theo thiết lập vùng của máy; có thể chọn trực tiếp trong lịch.
5. Bấm **Phát hành thẻ**. Giữ nguyên thẻ/reader trong toàn bộ thao tác.
6. Chỉ khi nhận thông báo **Đã phát hành và đồng bộ** mới coi luồng hoàn tất. Lưu mã thẻ trả về để tra cứu website.

Mã thẻ/handle/issuanceId do backend cấp, không nhập tay. JavaFX ghi PENDING bền vững trước thao tác và ghi WRITE_STARTED trước APDU. PIN chỉ gửi xuống applet, không đi qua HTTP, SQLite hoặc log. Ô mật khẩu/PIN được xóa sau dùng. Sau ghi, JavaFX kiểm tra GET_IDENTITY, VERIFY_PIN, READ_PROFILE khớp phiếu, confirm backend và END_SESSION.

## 4. Xem trên Angular

Run script `start` trong `admin-web/package.json` bằng IDE như trước. Đăng nhập [website](http://127.0.0.1:4200), mở **Danh sách thẻ**, tìm mã thẻ/tên, lọc trạng thái và bấm **Xem chi tiết**.

| Trạng thái | Ý nghĩa |
| --- | --- |
| Đang phát hành (ISSUING) | Backend đã cấp phiếu/định danh, chưa xác nhận ghi thẻ |
| Chờ đối chiếu (UNKNOWN) | Quầy báo chưa rõ kết quả ghi; không được coi là thất bại chắc chắn |
| Đã phát hành (CONFIRMED) | Backend đã tiếp nhận hồ sơ/định danh đọc lại phù hợp từ quầy |

Thông tin đăng ký xuất hiện ngay khi đặt phiếu; không được gọi nó là hồ sơ đã đọc từ thẻ trước CONFIRMED. Thời điểm xác nhận là giờ server nhận kết quả, không phải đồng hồ trong thẻ. Mức chứng cứ hiện tại luôn TERMINAL_REPORTED, chưa có RECEIPT_VERIFIED. Trang chi tiết không giả lập số dư/vé.

ADMIN xem tất cả. OPERATOR chỉ xem phiếu/thẻ do mình phát hành. AUDITOR xem registry nhưng tên/ngày sinh/ưu tiên/digest bị che; tìm kiếm chỉ theo mã thẻ. Không có nút phát hành từ browser hoặc sửa số dư/PIN.

## 5. Phục hồi khi gián đoạn

Giữ file `.local/issuance-journal.sqlite`, đúng backend/nhân viên/credential và thẻ gốc. Journal chỉ chứa requestId, digest hồ sơ, server, actor và tiến độ; không lưu PIN, password hoặc hồ sơ bản rõ. Có tối đa một phiếu chờ trên máy. Các bước chuyển trạng thái kiểm tra requestId và trạng thái cũ, không cho tiến trình khác lùi WRITE_STARTED về RESERVED.

- Nếu chưa bắt đầu ghi: nhập lại cùng hồ sơ và bấm phát hành, backend trả lại cùng phiếu theo clientRequestId/digest. Có thể bấm Đối chiếu để tải thông tin phiếu rồi tiếp tục.
- Nếu có thể đã gửi INITIALIZE: nhập PIN của thẻ gốc, bấm **Đối chiếu phiếu chờ**. Ứng dụng kiểm tra handle/issuanceId trước khi gửi PIN. Chỉ đọc lại/xác nhận HTTP, không tự gửi lại INITIALIZE.
- Nếu thẻ hiện tại khác thẻ gốc, không gửi PIN và không xác nhận. Nếu journal đã WRITE_STARTED nhưng thẻ hiện tại trống, không thể chứng minh đây là thẻ gốc; dừng để đối chiếu thủ công, không cấp lại tự động.
- Nếu mạng mất sau DB commit nhưng trước ACK, confirm lại trả cùng kết quả/confirmedAt, không tạo thêm thẻ. Thông báo uncertain muộn không hạ CONFIRMED xuống UNKNOWN.
- Nếu không còn thẻ gốc, không xóa journal/cài lại để coi như chưa phát hành. Quy trình hủy/cấp lại có quản trị là công việc W2, chưa có ở bước này.

Journal là tiến độ bền vững cho phát hành; chưa phải outbox giao dịch tiền/vé đầy đủ. Hai hệ thống DB và thẻ không có transaction nguyên tử chung. Applet chỉ đảm bảo transaction nội bộ theo nền tảng Java Card; reset/commit buffer phải nghiệm thu trên JCIDE thật.

## Đặc tả và bằng chứng

- [APDU protocol 2](../protocol/examples/stage-2-issuance.md).
- [HTTP API phát hành](../api/issuance.openapi.yaml), bổ sung auth/session từ foundation API.
- [Kết quả kiểm thử](16-ket-qua-phat-hanh-the.md): CAP, backend, desktop, UI và phục hồi. Test source harness không thay nghiệm thu PC/SC/JCIDE.
