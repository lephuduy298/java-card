# Demo Web – JavaFX – JCIDE

Nếu ví/vé trả `6F00` trên JAVACOS Contact Reader T=0, cần CAP và JavaFX có bản sửa tương thích T=0; xem [hướng dẫn cập nhật và nạp tiền](34-nap-tien-va-loi-pcsc-t0.md).

Cập nhật 21/12/2026. JavaFX luôn hiện ba tab quầy, trạm xe buýt và trạm tàu điện; chỉ quầy cần PIN. Một lần quét xác nhận một lượt đi, không có check-in/check-out. Xem [thiết lập và kiểm thử bản ba tab](30-ba-tab-va-tram-khong-pin.md).

## Giao diện quầy cảm ứng

- Dùng bàn phím máy tính hoặc bấm Bàn phím trên thanh công cụ để mở bàn phím cảm ứng. PIN chỉ nhận 6 chữ số và hiển thị che.
- Với tên/mật khẩu, chọn ABC, 123 hoặc #@; nút chữ hoa và dấu Việt hỗ trợ nhập tên bằng chuột.
- Nạp tiền có các mệnh giá chọn nhanh; chọn mệnh giá chỉ điền tiền, vẫn cần xác nhận Nạp tiền.
- Ngày sinh/ngày giao dịch có nút Chọn ngày với bộ chọn tháng, năm và ngày.
- Tuyến, trạm và gói vé dùng nút chọn lớn.
- Thanh ba tab luôn hiện trước và sau xác thực. Tại quầy, đọc thẻ rồi nhập PIN; ở hai trạm, bấm Đọc thẻ tại trạm, không có ô PIN. Cấu hình thiết bị vẫn quản lý trên website.
- Kế hoạch và kết quả kiểm thử nằm tại [giao diện quầy cảm ứng](29-ke-hoach-giao-dien-quay-cam-ung.md).

## Trách nhiệm các application

- Website: quản trị thẻ, tài khoản, thiết bị, giao dịch và báo cáo; phát hành và nạp tiền qua dịch vụ cục bộ khi có đúng thẻ.
- JavaFX: dùng chung PC/SC và hàng đợi, mỗi tab kết nối bằng credential thiết bị đúng vai trò. Quầy có sửa hồ sơ/ảnh/PIN, ví/nạp tiền và vé tháng sau PIN hợp lệ. Phát hành thực hiện trên website.
- JCIDE: chạy applet lưu hồ sơ, ảnh, PIN, tiền, vé và counter/receipt. Thẻ quyết định số dư và vé; backend chỉ giữ snapshot đã đồng bộ.

## Khởi động

1. Mở MySQL/backend/Angular theo cấu hình IDE hiện có. Không dùng DB người dùng để chạy harness.
2. Chạy applet trong JCIDE và bật đầu đọc PC/SC ảo. Dùng thẻ thử trống riêng cho phát hành; không cài lại thẻ đang chờ đối chiếu.
3. Run `vn.transport.desktop.ui.DesktopLauncher` với JDK21 và working directory của checkout.
4. Dịch vụ bridge tự chạy tại `http://127.0.0.1:8765`. Không có tab Kết nối web, mã pairing hoặc thao tác sao chép mã. Thanh trạng thái JavaFX báo dịch vụ đang chạy hoặc cho thử lại nếu lỗi.
5. Bridge lấy credential quầy từ `.local/terminal-credentials.properties` một lần khi khởi động. Sau khi thay file này, khởi động lại JavaFX khi không còn thao tác đang chạy. JavaFX và bridge dùng cùng credential khi khởi động; không hiển thị khóa hoặc cấu hình này trên màn hình khách.
6. JavaFX tự xác thực các thiết bị và tự nhận thẻ từ đầu đọc đang chọn. Tại Quầy dịch vụ, khách nhập PIN 6 chữ số rồi bấm Tiếp tục. Hai tab trạm dùng credential riêng và không cần PIN; chuyển tab không thay đổi quyền của thiết bị trên backend. Backend mới tự tạo hai credential trạm cục bộ khi bật local-bootstrap; khởi động lại backend trước JavaFX. Thiết lập đầu đọc được thu gọn trong nút Đầu đọc.

Các origin demo được chấp nhận tự động: `http://127.0.0.1:4200` và `http://localhost:4200`. Bridge chỉ bind loopback. Đây là mô hình cùng máy của đồ án, không phải triển khai nhiều trạm thực tế.

## Phát hành và nạp trên web

1. Danh sách thẻ → Chuẩn bị phát hành. Website tự tìm bridge; có thể bấm Tìm đầu đọc cục bộ để thử lại.
2. Chọn đúng reader, nhập hồ sơ/ảnh và phát hành. Thẻ mới có PIN mặc định `111111`; website không yêu cầu nhập PIN lúc tạo. Tại JavaFX, nhập PIN mặc định rồi đổi PIN trước khi dùng dịch vụ hoặc đi trạm. Xem [luồng đổi PIN lần đầu](33-pin-mac-dinh-va-doi-pin-lan-dau.md).
3. Mở chi tiết thẻ → Ví và lịch sử nạp tiền → Nạp tiền vào thẻ đang kết nối. Chọn đúng reader, số tiền, PIN rồi Nạp tiền từ web.
4. Nạp từ 1 đến 5.000.000đ/lần, trần ví 10.000.000đ. Bridge kiểm tra đúng cardHandle trước PIN/ghi; web không đặt số dư trực tiếp.
5. Cùng một UUID được giữ qua timeout/reload. Nút Tiếp tục yêu cầu chưa gửi chỉ xuất hiện khi yêu cầu chưa được dispatch hoặc bridge xác nhận chắc chắn chưa ghi. Các kết quả chưa rõ chỉ được đối chiếu.
6. Có receipt trong outbox thì đối chiếu không cần PIN/thẻ/PCSC. Chưa có receipt thì nhập PIN mới và dùng đúng thẻ, journal, nhân viên và thiết bị gốc. Thiếu journal không được tự nạp lại.

Grant backend được cấp tự động theo phiên web, UUID, thẻ, số tiền và quầy. Grant không phải mã người dùng phải sao chép; không dùng grant phát hành cho nạp tiền. Không lưu PIN/password/grant trong browser storage; chỉ metadata giao dịch cần phục hồi được giữ trong sessionStorage.

## Thao tác JavaFX

- Quầy: PIN hợp lệ mở ngay menu Thông tin thẻ / Nạp tiền / Mua vé tháng / Đổi mã PIN; dữ liệu được đọc khi chọn chức năng. Nút Chọn dịch vụ khác quay lại menu. Phiên còn hiệu lực khi chuyển qua trạm và quay lại với cùng thẻ. Phát hành thẻ thực hiện trên website; JavaFX tiếp tục chạy nền để website dùng đầu đọc. Ảnh chuẩn hóa JPEG tối đa96×96/2KiB và chỉ cập nhật snapshot web sau confirm.
- Đối tượng (Bình thường/Học sinh/Sinh viên/Người cao tuổi) chỉ được xem tại quầy dịch vụ. Lưu thông tin cá nhân không thay đổi đối tượng; backend kiểm tra và từ chối yêu cầu đổi đối tượng qua API quầy. Quy trình quản trị trên website giữ nguyên.
- Đổi PIN: nhập PIN cũ ở phần Đổi PIN và bấm Xác thực PIN cũ. Chỉ khi xác thực thành công mới nhập được PIN mới và xác nhận PIN mới, rồi bấm Đổi PIN. Đổi thẻ, đổi phiên hoặc kết thúc phiên sẽ yêu cầu xác thực lại PIN cũ. Sau đó dùng PIN mới để đọc/giao dịch.
- Ví: xem số dư đã đọc, chọn mệnh giá rồi xác nhận nạp mô phỏng. Không nhập lại PIN cho mỗi thao tác trong phiên khách. Đối chiếu giao dịch chờ trước khi nạp tiếp.
- Vé tháng: quầy mua/gia hạn30ngày, xác nhận đã thu phí mô phỏng. Không trừ ví.
- Trạm bus/metro: đưa thẻ, bấm Đọc thẻ tại trạm, chọn trạm/ngày rồi xác nhận lượt; không nhập hoặc dùng lại PIN của quầy. Vé tháng hợp lệ ưu tiên, không trừ ví; nếu vé không hợp lệ, trả bằng ví vẫn cần đồng ý riêng. Cần applet capability31 mới.

Bấm Kết thúc sử dụng, rút/đổi thẻ, thay đổi vai trò/vô hiệu hóa thiết bị quầy, web ghi hoặc hết 2 phút không thao tác tại quầy sẽ xóa PIN tạm và dữ liệu khách. Chuyển tab vẫn giữ phiên quầy cho cùng thẻ; các thao tác trạm không dùng hoặc kéo dài phiên PIN. Đổi PIN thành công đóng phiên, yêu cầu PIN mới. Bridge và JavaFX dùng cùng hàng đợi/journal nên không ghi đồng thời. Không lưu PIN vào file, DB hoặc journal.

## Kịch bản demo một thẻ

| Bước | Kết quả |
| --- | --- |
| Phát hành trên web, đối tượng bình thường | Hồ sơ/ảnh được xác nhận |
| Nạp100.000đ trên web | Ví100.000đ |
| Trạm bus B01, chưa có vé tháng | Từ chối, ví không đổi |
| Đồng ý trả ví trong phiên khách | Ví92.000đ |
| Quầy mua vé tháng B01, thu mô phỏng200.000đ | Ví vẫn92.000đ |
| Bus B01 trong hạn vé | Lượt thành công, cước0đ |
| Metro M01, đồng ý trả ví | Ví77.000đ |
| Quầy nạp20.000đ bằng JavaFX | Ví97.000đ |
| Web xem lịch sử/báo cáo/CSV | Không tính trùng; phí vé tháng báo riêng |

## Journal cũ và giới hạn bằng chứng

SQLite được thêm cột terminal_id, không xóa journal cũ. Nếu journal cũ thiếu terminal, service chỉ nhận lại binding khi intent backend xác minh được thiết bị gốc. PREPARING cũ chưa có intent không đủ bằng chứng; giữ nguyên để đối chiếu thủ công, không tự nhận thành thiết bị mới.

Kiểm thử tự động dùng applet source với behavioral doubles, HTTP/MySQL test và JavaFX/browser thật. Chúng không thay thế nghiệm thu CAP/JCIDE, EEPROM, reset/mất điện. AES, chữ ký và nhiều thẻ mô phỏng vẫn là công việc riêng. Không đánh dấu đã nghiệm thu simulator nếu chưa chạy trực tiếp.

## Quản trị và cấu hình một lần

- Website đã có mục Người dùng, phân quyền và Thiết bị (`/users`, `/devices`, chỉ ADMIN).
- Tạo/cập nhật thiết bị và chọn vai trò QUAY_DICH_VU, TRAM_XE_BUYT hoặc TRAM_TAU_DIEN trên website. JavaFX làm mới quyền mỗi 10 giây khi rảnh; API kiểm tra credential và quyền ở từng yêu cầu.
- Credential vẫn cần được cấp cho máy chạy JavaFX một lần, mặc định `.local/terminal-credentials.properties` gồm `terminal.id` và `terminal.key`. Không nhập credential qua giao diện khách. Có thể chọn file khác bằng VM option `-Dtransport.credential=...`; backend bằng `-Dtransport.backend=...`.
- Thiết bị dùng actor riêng và quyền TERMINAL giới hạn ở API nghiệp vụ được phép. Không tự đăng nhập ADMIN/OPERATOR, không dùng mật khẩu nhân viên; CSRF vẫn bắt buộc với thao tác ghi. Phiếu cũ của nhân viên/thiết bị khác không được nhận làm phiếu của phiên mới.
- Khởi động lại backend và JavaFX sau khi cập nhật mã nguồn. Trạm không PIN cần CAP mới có capability31; CAP cũ vẫn dùng được dịch vụ quầy nhưng báo chưa hỗ trợ tại trạm. Chuẩn bị thẻ thử riêng để nạp CAP mới; không cài lại thẻ đang có giao dịch chờ đối chiếu.
- Vé tháng/nạp tiền là thu phí mô phỏng của đồ án; chưa có kết nối cổng thanh toán thật.
