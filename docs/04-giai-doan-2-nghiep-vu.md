# Giai đoạn 2 hoàn thiện các nghiệp vụ cơ bản

> Cập nhật mốc4–6 ngày02/12/2026: đã triển khai vé lượt/vé tháng và W2, schemaV8/capability15. Checklist thống nhất ở [tài liệu27](27-ve-luot-ve-thang-va-w2.md); kết quả tự động không thay nghiệm thu JCIDE. Các dòng tiến độ cũ dưới đây là lịch sử.

> Cập nhật02/12/2026: nền intent/journal/outbox và nạp tiền đã triển khai, kiểm thử nguồn applet + JavaFX + HTTP/MySQL đạt; web có snapshot/lịch sử ví, schemaV6. Xem [hướng dẫn và giới hạn26](26-nap-tien-va-doi-chieu.md). Các mô tả “tiền/vé chưa làm” bên dưới là lịch sử trước đợt này; hiện còn vé lượt/vé tháng/W2 và nghiệm thu JCIDE.

Cập nhật 01/12/2026: bước phát hành một lần và registry web đã có mã, kiểm thử tự động đạt; người dùng xác nhận phát hành/đọc thẻ thành công. Xem [hướng dẫn](15-phat-hanh-the-va-xem-tren-web.md) và [bằng chứng](16-ket-qua-phat-hanh-the.md). Chưa đủ nghiệm thu lỗi gián đoạn/lưu trạng thái trên JCIDE, mã hồ sơ/ảnh/đổi PIN đã có và kiểm thử tự động đạt, tiền/vé chưa làm. Luồng phát hành mới nhận hồ sơ/ảnh/PIN trên web và ghi qua bridge cục bộ theo [tài liệu23](23-phat-hanh-truc-tiep-tren-web.md); backend không nhận PIN. Luồng quầy ở21 vẫn giữ tương thích. Chạy [hướng dẫn21](21-phieu-tren-web-va-quay-javafx.md), xem [bằng chứng/giới hạn22](22-ket-qua-phieu-web-va-quay.md); cần nghiệm thu trên JCIDE trước ví/vé. [Mốc nhiều thẻ mô phỏng và lưu trạng thái](17-ke-hoach-quan-ly-nhieu-the-mo-phong.md) được dời xuống cuối G2, sau nghiệp vụ/W2 và trước mã hóa G3; hiện mới lập kế hoạch. Các checklist hoàn thành toàn giai đoạn bên dưới vẫn giữ chờ nghiệm thu thực tế.

Mục tiêu là hoàn thành hành trình sử dụng thẻ với dữ liệu thử chưa mã hóa và hệ thống quản trị web nhận dữ liệu từ JavaFX. Mỗi nghiệp vụ kiểm tra bằng APDU trước, sau đó ghép desktop và đồng bộ backend. Phần thẻ/desktop dự kiến 10–14 ngày; công việc web W0..W2 là phần tăng thêm trong [kế hoạch 11](11-website-quan-tri-va-dong-bo.md), không nằm trong ước lượng cũ.

## Điều kiện đầu vào

- [ ] Giai đoạn 1 đã nghiệm thu.
- [ ] Bảng quyền, cước demo, giới hạn dữ liệu và quy tắc vé đã chốt.
- [ ] Đã thiết kế chỗ gọi kiểm tra quyền thiết bị cho giai đoạn 4.
- [ ] Có cơ chế xác thực PIN một lần cho các lệnh nạp tiền, gia hạn và qua trạm.
- [ ] Hoàn tất W0: stack/phiên bản, ERD/OpenAPI, quyền web/terminal, chính sách online và dữ liệu đồng bộ đã chốt.
- [ ] Có SQLite journal/outbox bền vững trước giao dịch thật; không chỉ dùng lịch sử RAM.

## Bước 1 phát hành thẻ

Thêm trạng thái UNINITIALIZED và ACTIVE. INITIALIZE_CARD nhận hồ sơ, PIN ban đầu và cấu hình cần thiết; chỉ chấp nhận ở UNINITIALIZED. Đánh dấu ACTIVE sau khi toàn bộ khởi tạo hoàn tất.

Tạo mã thẻ nghiệp vụ không đổi qua lệnh chủ thẻ; tạo cardHandle kỹ thuật riêng. Công cụ khởi tạo nằm ở tools/provisioning, không làm lệnh factory reset trong giao diện thông thường.

Khởi tạo bộ nhớ lỗi phải để thẻ chưa hoạt động và có quy trình làm lại rõ ràng. Sang giai đoạn 4, quy trình phát hành bổ sung danh tính khóa và bảo vệ bước cấp quyền ban đầu.

Quầy đặt trước mã thẻ/issuanceId với backend, ghi local journal rồi INITIALIZE_CARD. Chỉ xác nhận bản ghi trung tâm sau đối chiếu kết quả; mất phản hồi giữ ISSUING/UNKNOWN, không tự phát hành lại. Backend và thẻ không có transaction chung. Quy trình chi tiết và handle vòng đời mới ở tài liệu 11.

## Bước 2 hồ sơ và ảnh

1. Kiểm tra từng trường: tên UTF-8, ngày sinh, mã ưu tiên và giới hạn độ dài.
2. Tách trường chủ thẻ tự sửa và trường chỉ quầy được xác nhận.
3. Triển khai đọc/sửa hồ sơ bằng vùng dữ liệu có phiên bản.
4. Với ảnh, desktop kiểm tra định dạng, thu nhỏ và nén trước khi truyền.
5. BEGIN khai báo độ dài; WRITE kiểm tra offset; COMMIT chỉ kích hoạt khi đã đủ ảnh hợp lệ.
6. Ngắt tải ảnh phải giữ nguyên ảnh đã commit trước đó; không hiển thị ảnh nửa chừng.

Web có thể tạo phiếu sửa hồ sơ với profileVersion gốc; quầy thực hiện khi có thẻ/PIN và cập nhật trạng thái phiếu sau commit. Không sửa bản sao DB rồi coi hồ sơ thẻ đã đổi. Ảnh chủ động chuẩn bị trên web được lưu tạm gắn phiếu rồi xóa payload sau xác nhận; không tự sao ảnh đọc từ thẻ lên server; trường hồ sơ đồng bộ dùng allowlist. Mã thẻ không đổi sau phát hành.

Ở giai đoạn 2, chế độ quầy/trạm phía desktop chỉ là mô phỏng quyền, chưa được coi là bằng chứng xác thực thiết bị. Applet vẫn giữ các điểm kiểm tra quyền; bản phát triển được đánh dấu rõ để tránh nhầm với bản đủ bảo mật.

## Bước 3 đổi PIN chưa có AES

Nhập PIN cũ và PIN mới; xác thực trên thẻ; cập nhật PIN; xóa quyền phiên và bắt xác thực lại. PIN mới phải tuân thủ định dạng. PIN cũ không được hoạt động sau thành công.

Tách điều phối đổi PIN khỏi controller ngay từ đây để giai đoạn 3 thêm chuyển khóa và phục hồi mà không thay toàn bộ giao diện. Thử reset tại các điểm có thể mô phỏng; ghi giới hạn của công cụ khi không ngắt được chính xác ở từng lệnh ghi.

## Bước 4 nạp tiền

Luồng: nhập số tiền, xác thực PIN mới, gửi transactionId và yêu cầu nạp; thẻ kiểm tra tiền dương, trần mỗi lần và tràn số dư; commit số dư, bộ đếm và kết quả; desktop cập nhật từ phản hồi.

Không gửi yêu cầu SET_BALANCE từ giao diện. Dùng transactionId từ giai đoạn này để không phải đổi mô hình khi thêm chữ ký. Lưu cùng digest payload để phát hiện cùng mã nhưng khác nội dung.

Mọi nghiệp vụ ghi thẻ trong MVP phải có intent online đã xác nhận và PENDING local bền vững trước APDU, gồm cả qua trạm và cập nhật hồ sơ. Ghi kết quả/outbox sau phản hồi, đồng bộ HTTP idempotent; mất mạng sau commit không gửi lại APDU. Trạng thái quản lý thẻ do backend kiểm tra riêng với OwnerPIN trên thẻ. G2 chưa có biên nhận chữ ký nên website ghi TERMINAL_REPORTED, không gọi là đã xác minh mật mã.

## Bước 5 thanh toán vé lượt

1. Chọn tuyến và trạm từ danh mục hợp lệ.
2. Thẻ xác định phương tiện và giá theo routeId, không tin cước do giao diện tự nhập.
3. Thẻ đọc đối tượng ưu tiên và tính số tiền phải trả bằng số nguyên.
4. Kiểm tra số dư, trừ tiền và ghi kết quả trong cùng cập nhật nguyên tử.
5. Trả cước, số dư sau giao dịch và mã giao dịch để hiển thị.

Từ chối không được làm thay đổi số dư. Với ưu tiên miễn phí, vẫn tăng bộ đếm của lượt đi thành công và ghi kết quả nhưng không trừ tiền.

## Bước 6 vé tháng

Gia hạn nhận khoảng ngày và phạm vi tuyến hợp lệ. Quy tắc mặc định: nếu vé còn hiệu lực thì kỳ mới nối từ ngày sau hạn hiện tại; nếu hết hạn thì bắt đầu từ ngày được quầy xác nhận. Đề xuất gói 30 ngày liên tiếp để tránh nhập nhằng số ngày của tháng; cần thống nhất với giảng viên nếu muốn theo tháng lịch.

Khi VALIDATE_TRIP: vé tháng hợp lệ và đúng tuyến thì ghi lượt, không trừ ví. Nếu không hợp lệ, trả lý do và phương án trả bằng ví; desktop phải xin người dùng xác nhận rồi tạo nghiệp vụ mới, không tự trừ tiền sau một lần từ chối.

Ngày giờ giai đoạn này được nhập/cung cấp bởi thiết bị demo chưa xác thực. Giai đoạn 4 phải ký thời gian trong yêu cầu; không tuyên bố đã có thời gian tin cậy ở giai đoạn 2.

## Bước 7 liên tuyến và lịch sử

Dùng cùng thẻ đi B01 rồi M01, áp dụng bảng giá tương ứng. Chưa cần nhận diện hành trình chuyển tuyến hoặc tính miễn/giảm phí chuyển tuyến.

Thẻ giữ ít nhất kết quả gần nhất với counter. Desktop dùng SQLite journal/outbox giữ PENDING, SUCCESS, REJECTED, UNKNOWN qua restart; backend/MySQL giữ lịch sử trung tâm. UNKNOWN là chưa rõ kết quả, chặn nghiệp vụ ghi tiếp trên thẻ đó cho đến khi đối chiếu. Trạng thái gửi và mức chứng cứ tách riêng với kết quả thẻ.

Chức năng GET_TRANSACTION_RESULT giúp đối chiếu sau timeout. Nếu kết quả đã bị thay thế trên thẻ, trả trạng thái không còn lưu và không thực hiện lại giao dịch cũ.

## Bước 8 ghép giao diện

Tạo màn hình phát hành, hồ sơ/ảnh, đổi PIN, nạp tiền, gia hạn, kiểm soát vé và lịch sử. Các thao tác dài có trạng thái đang xử lý; khóa gửi đồng thời. Tiếp tục che PIN và không ghi payload nhạy cảm vào log.

SQLite là thành phần bắt buộc cho journal/outbox trong bản mở rộng, không quyết định số dư/vé. Đọc lại trạng thái từ thẻ sau kết nối và giao dịch; không dùng số dư đơn lẻ để kết luận một transaction UNKNOWN thành công.

## Bước 9 website quản trị và đồng bộ W1/W2

Triển khai danh sách/chi tiết thẻ, lịch sử, dashboard cơ bản, phiếu phát hành/sửa hồ sơ, trạng thái quản lý, tài khoản/thiết bị, audit, CSV và trung tâm đối chiếu theo tài liệu 11. Database giữ snapshot có thời điểm/counter/version; trang web không đọc PC/SC hoặc gửi nạp tiền trực tiếp. Giá demo trên web chỉ đọc. Kiểm quyền ở API, không chỉ trên giao diện. Bản đầu không hỗ trợ đi lại offline khi backend ngừng hoạt động; outbox chỉ phục hồi đồng bộ sau thao tác đã thực hiện.

## Bước 10 nhiều thẻ mô phỏng và lưu trạng thái, trước G3

Sau khi các nghiệp vụ và W2 ổn định, triển khai M1..M5 theo [tài liệu 17](17-ke-hoach-quan-ly-nhieu-the-mo-phong.md): thử runtime, kho thẻ, JavaFX chọn/gắn/tháo, tích hợp journal và nghiệm thu restart. Đây không phải điều kiện bắt đầu hồ sơ/ảnh/đổi PIN hoặc ví/vé. Giữ dữ liệu giả và giới hạn phiên JCIDE rõ ràng trong thời gian chưa có persistence.

## Kiểm thử và điều kiện hoàn thành

- [ ] Phát hành đúng một lần; gọi lại INITIALIZE_CARD trên thẻ ACTIVE bị từ chối.
- [ ] Tên tiếng Việt và ảnh đọc lại khớp; ảnh lỗi hoặc thiếu phần không thay bản cũ.
- [ ] Đổi PIN thành công; PIN cũ không dùng được.
- [ ] Nạp hợp lệ thành công; số tiền âm, 0, quá trần và tràn số bị từ chối.
- [ ] Vé lượt đúng cước; thiếu tiền không làm giảm số dư.
- [ ] Vé tháng kiểm tra ngày đầu, ngày cuối, hết hạn và sai tuyến.
- [ ] Từng nghiệp vụ đòi PIN mới; không tái sử dụng quyền của nghiệp vụ trước.
- [ ] Cùng giao dịch không cộng/trừ hai lần; cùng mã khác nội dung bị từ chối.
- [ ] Chạy được hành trình phát hành, sửa hồ sơ, nạp tiền, xe buýt, tàu điện, gia hạn và đi vé tháng.
- [ ] W0..W2 hoàn tất; WEB-01..08 và WEB-10 liên quan G2 có bằng chứng, phần chữ ký của WEB-09 dành G4.
- [ ] Web thấy dữ liệu phát hành/giao dịch, nhãn snapshot rõ; retry/restart không nhân đôi và không kéo lùi snapshot.
- [ ] Thử backend mất trước intent, sau commit và trước ACK; không mất journal hoặc tự gửi lại APDU.

Đầu ra gồm stage-2-business với applet/desktop và MVP backend/web/DB, migration, hướng dẫn chạy, APDU/OpenAPI và bằng chứng. Bản này chưa đạt AES hoặc xác thực khóa công khai của sản phẩm cuối; tài khoản web không thay thế bảo mật applet.
