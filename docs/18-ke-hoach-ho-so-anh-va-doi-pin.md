# Kế hoạch bước tiếp theo: hồ sơ, ảnh và đổi PIN

Cập nhật 01/12/2026 theo yêu cầu người dùng. Tiếp tục bước 2 và bước 3 của G2 sau luồng phát hành đã chạy thành công. Mốc nhiều thẻ mô phỏng/lưu trạng thái ở tài liệu 17 được dời xuống cuối G2, sau nghiệp vụ và W2, trước mã hóa G3. Mã applet/desktop/backend/Angular đã được bổ sung cho lát cắt này; xem [hướng dẫn19](19-chay-ho-so-anh-va-doi-pin.md) và [kết quả20](20-ket-qua-ho-so-anh-va-doi-pin.md). Các bước bên dưới giữ làm kế hoạch/tiêu chí đối chiếu; chưa nghiệm thu bộ nhớ/transaction/reset trên JCIDE thực tế.

## Kết quả cần đạt

Trên một thẻ đã phát hành, JavaFX đọc và cập nhật hồ sơ, tải/đọc ảnh, đổi PIN. Website theo dõi hồ sơ đã được xác nhận từ thẻ và tiến độ phiếu cập nhật; dữ liệu trung tâm không tự ghi đè thẻ. Giữ Java/Spring Boot, Angular, MySQL 3306 và cách Run bằng IDE.

## Thứ tự thực hiện

| Bước | Công việc | Điều kiện hoàn thành |
| --- | --- | --- |
| H1 — hợp đồng và phép thử bộ nhớ | Chốt trường được sửa, APDU, profileVersion, operationId, kết quả đối chiếu; thử dung lượng ảnh và transaction trên JCIDE | Đặc tả byte/API/migration thống nhất; ghi được giới hạn thực tế, chưa cam kết ảnh 8 KiB |
| H2 — sửa hồ sơ | Applet đọc/ghi hồ sơ có phiên bản và kiểm tra PIN; JavaFX cập nhật trên thẻ đang kết nối | Mã thẻ/handle/issuanceId không đổi; dữ liệu không hợp lệ và version cũ bị từ chối; ghi lỗi giữ hồ sơ cũ |
| H3 — phiếu và đồng bộ hồ sơ | Backend cấp phiếu/intent, JavaFX lưu journal bền vững trước APDU, đọc lại/đối chiếu rồi xác nhận; Angular xem/tạo phiếu theo quyền | Không đánh dấu hoàn tất trước xác nhận từ quầy; retry HTTP không nhân đôi; timeout không tự ghi lại APDU |
| H4 — ảnh trên thẻ | Chọn ảnh, giảm kích thước/nén ở JavaFX; truyền BEGIN/WRITE/COMMIT theo chunk; đọc và hiển thị ảnh đã commit | Ảnh thiếu/sai offset/quá lớn bị từ chối; upload gián đoạn giữ ảnh cũ; không sao ảnh lên server mặc định |
| H5 — đổi PIN chưa AES | PIN cũ + PIN mới 6 chữ số + nhập lại; kiểm tra và đổi trên applet; xóa quyền phiên | PIN mới dùng được, PIN cũ bị từ chối; không lưu PIN trong HTTP/journal/log; mất phản hồi báo chưa rõ kết quả |
| H6 — nghiệm thu | Chạy applet, JavaFX, backend và Angular; cập nhật hướng dẫn IDE và bằng chứng | Đạt ca thành công, từ chối và gián đoạn; giữ luồng phát hành/đối chiếu hiện có |

Ước lượng sơ bộ 5–8 ngày làm việc tập trung cho lát cắt này, điều chỉnh sau H1; nằm trong phạm vi G2/W1/W2 cũ, không cộng thêm lần nữa vào tổng lộ trình. Làm hồ sơ và đồng bộ ổn định trước ảnh, sau đó đổi PIN; không thêm ví/vé trong cùng đợt thay đổi.

## Quy tắc hồ sơ và website

- Cho phép sửa tên, ngày sinh và ưu tiên qua quầy có nhân viên đăng nhập; chốt ma trận quyền ở H1. Chưa mở cổng chủ thẻ tự sửa. API kiểm tra quyền/scope, không chỉ ẩn nút trên Angular.
- Mã thẻ, cardHandle và issuanceId bất biến. Tên UTF-8, ngày sinh, ưu tiên giữ giới hạn hiện có; profileVersion tăng khi commit hồ sơ thành công.
- Web tạo yêu cầu gắn cardHandle và profileVersion gốc. Quầy chỉ thực hiện khi đang có đúng thẻ, có PIN hợp lệ và backend online. Phải kiểm tra GET_IDENTITY trước khi gửi PIN.
- Không sửa trực tiếp dữ liệu gốc trong `card_issuances` để giả lập cập nhật: đây là bằng chứng phát hành. Thiết kế snapshot hồ sơ hiện tại/phiếu cập nhật và migration riêng, giữ lịch sử phát hành.
- Khi phiếu chờ, web hiển thị nội dung đề nghị tách khỏi hồ sơ đã xác nhận. Xác nhận chỉ sau đọc lại kết quả phù hợp; vẫn gắn nhãn TERMINAL_REPORTED, chưa có chữ ký G4.
- ADMIN/OPERATOR thực hiện theo scope được chốt; AUDITOR chỉ đọc dữ liệu đã che tương tự registry hiện có. Không cung cấp API đọc hoặc đổi PIN trên web.

## Ghi thẻ và phục hồi

Mọi thao tác ghi mới phải có intent online và journal bền vững trước APDU theo kiến trúc G2. Mở rộng journal/outbox theo operationId và loại nghiệp vụ; không dùng chung trạng thái phiếu phát hành để coi cập nhật là phát hành mới. Tạm giữ giới hạn một nghiệp vụ chưa đối chiếu trên máy, tránh làm mất phiếu cũ khi chuyển chức năng.

H1 phải đặc tả cách truy vấn kết quả gần nhất trên thẻ theo operationId/digest/version. Cùng ID khác payload phải bị từ chối. Sau timeout, chỉ truy vấn/đối chiếu; không tự lặp lệnh ghi hoặc xác thực lại. Không kết luận đổi PIN thành công bằng việc tự thử cả PIN cũ/mới vì có thể làm giảm tries. Backend chỉ nhận metadata trạng thái đổi PIN theo allowlist, không nhận PIN hay digest dẫn xuất từ PIN.

Upload ảnh dùng vùng staging, kiểm tra đủ dữ liệu rồi commit metadata/con trỏ nhỏ; không đặt cả ảnh vào transaction lớn. Quyền upload phải gắn với đúng nghiệp vụ đã xác thực và bị xóa khi kết thúc phiên/mất kết nối; không dùng quyền đó cho cập nhật khác. Chốt BEGIN/WRITE/COMMIT/ABORT và cách tiếp tục/hủy phiên ở H1. Giữ kiểm tra mới cho từng nghiệp vụ ghi độc lập.

Định dạng profile/ảnh và giao thức mới phải có version, cập nhật đồng thời hai bản source applet cho Maven/JCIDE, CardClient/codec và tài liệu APDU. Việc cài applet mới có thể làm mất dữ liệu thẻ demo; thông báo rõ trước nghiệm thu và phát hành dữ liệu giả mới khi cần, không hứa migration thẻ cũ.

## Ca nghiệm thu

1. Đọc hồ sơ cũ, sửa tên tiếng Việt/ngày sinh/ưu tiên, đọc lại khớp; mã thẻ không đổi, web chỉ cập nhật sau confirm.
2. Sai PIN, thẻ khác phiếu, trường sai định dạng, version cũ hoặc không đủ quyền: từ chối, không đổi hồ sơ.
3. Upload ảnh hợp lệ đọc lại được; ảnh quá lớn/sai định dạng/thiếu chunk/sai offset không thay ảnh cũ.
4. Ngắt kết nối khi ghi hồ sơ/ảnh và mất HTTP ACK sau commit: không xác nhận sai, không ghi lặp; giữ journal và đối chiếu đúng operationId.
5. Đổi PIN thành công, bắt xác thực lại; PIN cũ bị từ chối, PIN mới đọc hồ sơ được. Thử khóa PIN trên thẻ giả riêng và kiểm tra không mở khóa qua UI/backend.
6. Lỗi/mất phản hồi đổi PIN: không tự thử PIN, không tự gửi lại CHANGE_PIN; hướng dẫn đối chiếu rõ giới hạn nền tảng.
7. Đăng nhập/quyền Angular, phát hành một lần và đối chiếu phiếu phát hành tiếp tục hoạt động; không có PIN/payload nhạy cảm trong log hoặc DB/journal.

Ghi rõ các ca mới chỉ chạy harness và các ca đã chạy trên JCIDE. Chưa triển khai persistence nhiều thẻ nên không dùng restart JCIDE làm bằng chứng giữ bộ nhớ thẻ; không xóa journal để vượt qua kết quả chưa rõ.

## Chuẩn bị và các mốc sau

Chưa cần cài công cụ hoặc tạo database mới. Dùng MySQL 3306, backend, Angular, JavaFX và JCIDE như hiện tại; chuẩn bị hồ sơ giả và vài ảnh mẫu. Đo giới hạn ảnh trước khi chốt kích thước, bắt đầu với ảnh nhỏ. Với một instance simulator, giữ phiên đang chạy trong lúc nghiệm thu; khi cài lại applet phải phân biệt bản ghi thẻ cũ trên web với thẻ mới.

Lộ trình cập nhật: hồ sơ/phiếu/ảnh → đổi PIN chưa AES → nạp tiền và vé lượt → vé tháng/liên tuyến/lịch sử → hoàn tất quản trị/đối chiếu W2 → nhiều thẻ mô phỏng/lưu trạng thái (M1..M5) → mã hóa G3 → bảo mật giao dịch G4/W3. Phép thử khả năng mật mã nhỏ vẫn làm sớm theo kế hoạch gốc; chưa chuyển sang triển khai AES trước khi kết thúc các mốc trên.
