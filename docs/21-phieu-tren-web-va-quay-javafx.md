# Phiếu trên website, ghi thẻ tại quầy JavaFX

> Lựa chọn mới: [phát hành gồm PIN trực tiếp trên web](23-phat-hanh-truc-tiep-tren-web.md), không cần nhập PIN ở cửa sổ quầy. Tài liệu21 vẫn mô tả lựa chọn quầy tương thích và sửa hồ sơ/ảnh/đổi PIN. Bridge không đổi applet hoặc schemaV4.


Cập nhật01/12/2026 theo yêu cầu người dùng. Đây là hướng dẫn luồng hiện tại, thay phần nhập hồ sơ/chọn ảnh trực tiếp trong JavaFX ở tài liệu15/19. Nền vẫn Java/Spring Boot, Angular, MySQL3306, JavaFX và JCIDE.

## Phân công chức năng

| Thành phần | Chức năng hiện tại |
| --- | --- |
| Website nhân viên | Chuẩn bị hồ sơ và ảnh cho phát hành; tạo phiếu sửa hồ sơ hoặc thay ảnh; xem dữ liệu đã xác nhận và phiếu chờ |
| JavaFX quầy dịch vụ | Đăng nhập quầy, tải danh sách/nhận phiếu, kiểm tra nội dung, kết nối đúng thẻ và thực hiện ghi/đọc lại/confirm |
| Chủ thẻ tại JavaFX | Đặt PIN ban đầu, nhập PIN hiện tại để thực hiện phiếu, đổi PIN trực tiếp; PIN không gửi lên web/backend |
| Applet | Lưu và kiểm tra hồ sơ/ảnh/PIN, revision/receipt; chỉ INITIALIZE một lần |
| Backend/MySQL | Registry, phiếu bất biến, quyền/scope, ràng buộc terminal, snapshot và ảnh tạm chuyển tới quầy |

Đây vẫn là ứng dụng quầy dịch vụ. Màn hình đầu đọc trên xe/cổng soát vé và nghiệp vụ ví/vé chưa triển khai. Nhiều thẻ/lưu trạng thái vẫn ở cuốiG2 trướcG3.

## Chuẩn bị bằng IDE

1. MySQL vẫn3306. Run lại `TransportBackendApplication`; FlywayV4 thêm trường nguồn phiếu, terminal chưa nhận và hai bảng ảnh tạm. Giữ database/account/credential hiện có, không tạo database mới.
2. Angular Run script `start` như trước, website4200. JavaFX Run `vn.transport.desktop.ui.DesktopLauncher` trong IntelliJ với JDK21.
3. **Không sửa applet trong đợt chuyển giao diện này.** Nếu JCIDE đã chạy applet hỗ trợ GET_METADATA/GET_OPERATION/hồ sơ/ảnh/đổi PIN của đợt19 thì giữ phiên hiện tại; không cần Debug/cài lại để dùng luồng mới. Nếu vẫn applet cũ trước đợt19, cập nhật theo tài liệu19 và dùng dữ liệu giả mới khi cần.
4. Đăng nhập web và JavaFX bằng cùng nhân viên ADMIN/OPERATOR; giữ file credential HTTP quầy. Phiếu chỉ được nhận bởi người tạo, sau lần nhận gắn với terminal đó. Chưa có giao việc sang nhân viên/quầy khác.

## Phát hành thẻ mới

1. Website → **Danh sách thẻ → Chuẩn bị phát hành**.
2. Nhập họ tên, ngày sinh, ưu tiên; chọn ảnh JPEG/PNG nếu cần. Không có ô PIN trên website.
3. Bấm **Tạo phiếu phát hành**. Lưu UUID phiếu hoặc mở chi tiết. Trạng thái ISSUING ở đây chỉ là phiếu chờ, chưa chứng minh thẻ đã được ghi. Mã thẻ/handle do backend cấp.
4. JavaFX → tab **Phát hành thẻ** → đăng nhập quầy → **Tải phiếu phát hành**. Chọn phiếu từ danh sách hoặc nhập UUID rồi **Xem phiếu**. Hồ sơ chỉ hiển thị để kiểm tra, không sửa tại quầy.
5. Kết nối một thẻ trống đang chạy trong JCIDE. Chủ thẻ nhập PIN ban đầu6 chữ số và nhập lại PIN.
6. Bấm **Ghi thẻ theo phiếu**. Quầy nhận/bind phiếu, ghi journal trước INITIALIZE, đọc lại identity/profile và confirm.
7. Nếu phiếu có ảnh: backend tạo phiếu PHOTO riêng revision1 trong cùng transaction xác nhận hồ sơ; JavaFX tiếp tục lấy ảnh, ghi theo chunk, đọc lại/so digest rồi confirm. Revision sau cả hai bước là2, không có ảnh là1.
8. Chỉ khi JavaFX báo **Đã phát hành và hoàn tất phiếu** mới kết thúc công việc. Web có thể đã CONFIRMED phần hồ sơ trong lúc ảnh còn chờ; kiểm tra snapshot độ dài ảnh và phiếu PHOTO, không coi CONFIRMED hồ sơ là ảnh đã ghi xong.

Có tối đa100 phiếu trong danh sách quầy. Nếu không thấy phiếu cũ có thể dán UUID trực tiếp. Phiếu của nhân viên khác hoặc terminal khác không được nhận. Thẻ đã phát hành không bị ghi đè để làm thẻ mới.

## Sửa hồ sơ hoặc thay ảnh

**Hồ sơ:** website → chi tiết thẻ → phần đề nghị cập nhật → nhập nội dung → tạo phiếu. Hồ sơ hiện tại chưa đổi.

**Ảnh:** website → chi tiết thẻ → **Đề nghị thay ảnh tại quầy** → chọn ảnh → **Tạo phiếu thay ảnh**. Snapshot chỉ giữ độ dài ảnh đã xác nhận, không hiển thị ảnh chủ thẻ từ server. Mỗi thẻ chỉ có một phiếu chưa xác nhận, không tạo hồ sơ và ảnh song song.

JavaFX → **Hồ sơ, ảnh và PIN** → **Tải phiếu hồ sơ/ảnh** → chọn phiếu, hoặc dán UUID và **Xem phiếu cập nhật**. Nút Xem theo UUID nhận/bind phiếu về terminal, chưa ghi thẻ. Nội dung từ website chỉ hiển thị để kiểm tra; không còn nút chọn ảnh hoặc sửa tên/ngày sinh/ưu tiên tại JavaFX.

Kết nối đúng thẻ, chủ thẻ nhập PIN hiện tại → **Thực hiện phiếu web**. Quầy kiểm tra identity/version trước khi gửi PIN, lấy ảnh tạm từ backend nếu là PHOTO, ghi/đọc lại/confirm. Ảnh gửi xuống thẻ là byte do backend đã chuẩn bị, phải khớp độ dài/SHA-256 trong phiếu. Làm mới web để xem snapshot và trạng thái CONFIRMED.

## Đọc thẻ và đổi PIN

JavaFX vẫn có **Xác thực và đọc đầy đủ** để đọc hồ sơ/ảnh từ thẻ. Sau đọc kết thúc quyền phiên, cần nhập lại PIN trước thao tác ghi.

Đổi PIN vẫn tại JavaFX: nhập PIN hiện tại, PIN mới6 chữ số, nhập lại → **Đổi PIN**. Không tạo phiếu đổi PIN từ website. Sau thành công dùng PIN mới để đọc. Applet/HTTP chưa có bảo mật chữ ký G4; đăng nhập web không thay quyền PIN trên thẻ.

## Ảnh tạm và quyền truy cập

Theo lựa chọn mới, website chủ động nhận ảnh để chuẩn bị phiếu. Giới hạn nguồn **2MB/4 triệu điểm ảnh**, chỉ JPEG/PNG; backend giải mã/kiểm tra định dạng rồi tạo JPEG nhỏ tối đa **2KiB**. JavaFX không tự chọn/chỉnh lại ảnh trong luồng mới.

- Ảnh phát hành nằm tạm trong `issuance_request_photos`. Khi hồ sơ được confirm, nội dung chuyển sang `operation_request_photos` gắn với phiếu PHOTO riêng; phần ảnh phát hành ban đầu bị xóa khỏi bảng tác nghiệp.
- Ảnh thay mới nằm tạm trong `operation_request_photos`. API chỉ trả nội dung cho staff/terminal đã nhận đúng phiếu PHOTO và chưa CONFIRMED.
- Khi confirm ảnh thành công, xóa nội dung khỏi bảng tác nghiệp trong cùng transaction. Metadata length/digest/ID còn để đối chiếu. Không xóa hoặc thay ảnh trên thẻ vì thao tác xóa payload server này.
- Phiếu bị gián đoạn giữ ảnh tạm để phục hồi; chưa có cơ chế hết hạn/hủy hoặc chuyển nhân viên/quầy. Không hứa xóa ảnh vật lý khỏi binary log/backup; DB/backup phải được quản lý riêng. Bản demo tiếp tục chỉ dùng dữ liệu giả.
- Không tự tải ảnh từ thẻ lên server khi đọc. PIN/hash PIN/khóa vẫn không đi qua backend. AUDITOR không được chuẩn bị phiếu và không được lấy payload ảnh tạm.

## Gián đoạn và đối chiếu

Giữ nguyên `.local/issuance-journal.sqlite`, credential, backend/nhân viên/terminal và thẻ gốc. Chỉ một thao tác chưa đối chiếu trên máy.

- Web chưa nhận kết quả: giữ nội dung đang hiển thị, bấm gửi lại cùng phiếu. Request ID và payload được giữ trong bộ nhớ trang cho lần thử lại. Sau reload trang, đối chiếu danh sách/chi tiết trước khi tạo phiếu khác; chưa có draft local bền vững trong browser.
- Mất phản hồi INITIALIZE/confirm hồ sơ: JavaFX dùng **Đối chiếu phiếu chờ** ở tab phát hành; đọc lại, không gửi INITIALIZE lần nữa. Phiếu phát hành có ảnh sẽ tiếp tục phần ảnh sau xác nhận hồ sơ.
- Nếu ảnh đã bắt đầu ghi: dùng **Đối chiếu cập nhật** tại tab hồ sơ/ảnh/PIN. Cũng có thể chọn lại đúng phiếu phát hành và bấm Ghi thẻ theo phiếu; nếu journal là PHOTO của chính phiếu đó, hệ thống đối chiếu receipt thay vì ghi lại.
- Nếu hồ sơ đã confirm nhưng chưa bắt đầu ảnh, phiếu vẫn còn trong danh sách phát hành và danh sách PHOTO. Có thể tiếp tục đúng phiếu với PIN hiện tại; không INITIALIZE lại thẻ ACTIVE.
- Mất ACK ảnh sau DB commit: server trả phiếu CONFIRMED, giải phóng journal; payload đã xóa không khiến hệ thống tải lại/ghi lại ảnh.
- Đổi PIN chưa rõ kết quả: dùng Đối chiếu cập nhật, hệ thống đọc receipt, không tự thử PIN cũ/mới.
- Receipt không khớp, thẻ trống sau WRITE_STARTED hoặc upload dở chưa commit: giữ phiếu/journal, chưa có UI giải quyết thủ công. Không xóa file hoặc cài lại applet để bỏ qua.

Backend vẫn giữ API terminal nhập hồ sơ/ảnh kiểu cũ để tương thích bộ kiểm thử và luồng phục hồi đã có; giao diện JavaFX chính không còn cung cấp cách nhập/chọn này. Mốc này chưa triển khai thu hồi các API legacy hoặc dữ liệu đã có.

Đặc tả [web work API](../api/web-work.openapi.yaml); kết quả và phần chưa nghiệm thu ở [tài liệu22](22-ket-qua-phieu-web-va-quay.md).
