# Giai đoạn 4 bảo mật giao dịch và hoàn thiện sản phẩm

Mục tiêu là đáp ứng phần bắt buộc còn lại của đề tài: xác thực khóa công khai cùng PIN cho từng nghiệp vụ, kiểm tra quyền thiết bị, chống phát lại và xử lý giao dịch không rõ kết quả. Thời gian dự kiến 10 đến 14 ngày làm việc, chưa tính dự phòng.

Bổ sung W3 theo [tài liệu 11](11-website-quan-tri-va-dong-bo.md): backend tự xác minh chứng cứ giao dịch, website phân biệt TERMINAL_REPORTED và RECEIPT_VERIFIED; chi phí web là phần tăng thêm trong tài liệu 08/11. Xác thực HTTP hoặc tài khoản ADMIN không thay PIN/chữ ký APDU.

## Điều kiện đầu vào

- [ ] Giai đoạn 3 ổn định; đổi PIN và cập nhật bản mã đã có phép thử gián đoạn.
- [ ] Chọn một bộ chữ ký đã chạy thử: RSA-2048 với SHA-256 hoặc ECC P-256 với SHA-256 nếu được hỗ trợ đầy đủ.
- [ ] Chốt encoding chữ ký, khóa công khai và payload ký, có ví dụ đối chiếu hai phía.
- [ ] Có ngân sách RAM/buffer cho envelope chia phần và biên nhận.
- [ ] Chốt phạm vi tin cậy của máy tính, nguồn thời gian và đường PC/SC.

Không tự hạ xuống thuật toán yếu hơn chỉ để chạy được. Nếu bộ dự kiến không hỗ trợ thì thử phương án còn lại hoặc điều chỉnh môi trường trước khi triển khai sâu.

## Bước 1 cấp danh tính và khóa

1. Tạo cặp khóa của thẻ, ưu tiên sinh trên thẻ nếu môi trường hỗ trợ; không đưa khóa riêng vào phản hồi.
2. Tạo riêng danh tính QUAY_DICH_VU và TRAM_KIEM_SOAT, mỗi danh tính có khóa và terminalId riêng.
3. Trong phát hành, cấp các khóa công khai thiết bị và vai trò tương ứng vào thẻ.
4. Lưu public key thẻ ở desktop bằng quy trình phát hành được tin cậy, gắn với cardHandle.
   Đồng thời đăng ký public key/provenance tại backend theo cùng quy trình tin cậy; không tự pin khóa nhận từ sync event bất kỳ. Server chỉ giữ public key, không có private key thẻ/terminal.
5. Thẻ ACTIVE không chấp nhận thay khóa tin cậy qua lệnh chủ thẻ thông thường.

Với demo một máy, có thể pin trực tiếp public key thay vì xây PKI/chứng chỉ đầy đủ. Không tin khóa công khai bất kỳ chỉ vì chính đối tượng đang yêu cầu xác thực vừa gửi nó.

Kho khóa thiết bị nằm ngoài mã nguồn và được bảo vệ bằng keystore phù hợp. Không commit khóa riêng thật, mật khẩu keystore hoặc bản dump thẻ. Khóa demo tái tạo được bằng công cụ phát hành, không hardcode vào controller.

## Bước 2 chuẩn hóa yêu cầu có chữ ký

Làm đúng envelope trong tài liệu giao thức. Mỗi chữ ký phải ràng buộc thẻ đích, thiết bị, vai trò/thao tác, transactionId, expectedCounter, challenge, thời gian và payload.

Viết phép thử đối chiếu: desktop ký thì thẻ verify đúng; thay từng trường phải verify thất bại hoặc bị kiểm tra nghiệp vụ từ chối. Với ECC phải chốt dạng DER hay r/s cố định; với RSA phải chốt padding chữ ký và không nhầm sang thuật toán mã hóa RSA.

Chữ ký xác thực thiết bị; PIN xác thực chủ thẻ. Không dùng challenge-response chung không gắn số tiền/tuyến để thay thế chữ ký cho giao dịch cụ thể.

## Bước 3 triển khai một giao dịch hoàn chỉnh

```text
Desktop kết nối và SELECT
→ nhận metadata và xác định thẻ đã được tin cậy
→ GET_CHALLENGE
→ tạo envelope với transactionId và expectedCounter
→ ký bằng khóa thiết bị phù hợp
→ tải envelope theo phần và đóng băng nội dung
→ yêu cầu chủ thẻ nhập PIN, VERIFY_PIN
→ EXECUTE_AUTHORIZED_REQUEST
→ thẻ kiểm tra PIN, chữ ký, vai trò, challenge, counter và nghiệp vụ
→ commit dữ liệu cùng kết quả
→ ký biên nhận, trả kết quả
→ desktop verify biên nhận, ghi journal/outbox và cập nhật lịch sử
→ backend verify lại biên nhận bằng khóa đã tin cậy, tiếp nhận idempotent
→ website hiển thị kết quả và snapshot có thời điểm/mức xác minh
```

Thực hiện với TOP_UP trước, sau đó RENEW_PASS và VALIDATE_TRIP. Hết một lần EXECUTE, dù thành công hay từ chối, hủy quyền PIN/challenge. Mọi đường sửa request sau VERIFY_PIN đều phải hủy xác thực.

Đọc hồ sơ là quyền phiên riêng, không được làm quyền giao dịch tồn tại mãi. Thiết bị trạm không có quyền nạp tiền dù chủ thẻ nhập đúng PIN.

## Bước 4 chống phát lại và xử lý lặp

- Challenge sinh ngẫu nhiên và chỉ dùng trong một ngữ cảnh; tạo challenge mới làm ngữ cảnh cũ hết hiệu lực.
- expectedCounter phải khớp trạng thái thẻ; counter tăng sau commit thành công, không quay vòng.
- Cùng transactionId và cùng digest đã commit trả kết quả cũ, không cập nhật tiền/vé thêm lần nữa.
- Cùng transactionId nhưng khác digest phải từ chối.
- Sau reset, challenge cũ không còn hợp lệ; bản ghi kết quả đã commit vẫn giữ theo cơ chế lưu bền vững.
- Nếu giao dịch cũ không còn trong vùng kết quả, không tự thực hiện lại; báo không còn kết quả để đối chiếu lịch sử desktop.

Trong một session, chỉ một yêu cầu đang chờ. Không dùng timestamp làm cơ chế chống phát lại duy nhất. Thiết bị được tin cậy về giờ; chữ ký không thay thế một đồng hồ tin cậy độc lập.

## Bước 5 xử lý commit và mất phản hồi

Chia luồng thành trước commit, commit và sau commit. Thực hiện tính toán, kiểm tra chữ ký và chuẩn bị bản mã ngoài transaction; chỉ cập nhật trạng thái bền vững cần nguyên tử trong transaction nhỏ.

| Điểm lỗi | Hành vi cần có |
| --- | --- |
| Thiếu phần envelope | Không thực hiện, không đổi dữ liệu |
| PIN/chữ ký/quyền sai | Từ chối, không cập nhật tiền/vé |
| Trước commit | Trạng thái cũ còn hợp lệ |
| Trong commit | Khôi phục trạng thái cũ hoặc hoàn chỉnh mới theo transaction, không nửa chừng |
| Sau commit trước phản hồi | Dữ liệu mới giữ nguyên; GET_TRANSACTION_RESULT trả kết quả đã commit |
| Ký biên nhận lỗi sau commit | Không hoàn tác giả định; giữ kết quả để ký/trả lại khi tra cứu |

Desktop lưu PENDING trước khi gửi. Khi mất phản hồi, hiển thị chưa xác định kết quả và hướng dẫn tra cứu; không tự lặp giao dịch với mã mới. Đọc lại số dư chỉ là đối chiếu, không đủ để khẳng định một transaction cụ thể thành công.

Trong bản mở rộng, PENDING/outbox nằm trong SQLite bền vững. Backend online cấp intent trước thao tác ghi nhưng không commit thay thẻ. Lỗi sau thẻ commit chỉ retry đồng bộ HTTP, không retry APDU. Backend tự kiểm tra chữ ký, request digest và counter; bản ghi nghi vấn bị cách ly, không đánh dấu RECEIPT_VERIFIED theo cờ client. Không tự nâng các giao dịch G2 cũ sang verified khi thiếu biên nhận. Snapshot trễ không ghi đè bản mới.

## Bước 6 đóng các đường bỏ qua bảo mật

- [ ] Các lệnh TOP_UP/RENEW_PASS/VALIDATE_TRIP trực tiếp không bỏ qua kiểm tra cuối cùng.
- [ ] Không có nút hoặc lệnh đặt số dư, mở khóa PIN, thay vai trò hoặc cấp khóa tùy ý trên thẻ ACTIVE.
- [ ] Chế độ phát triển chưa xác thực thiết bị không thể được bật bằng tham số người dùng trong bản cuối.
- [ ] Lệnh ảnh/hồ sơ kiểm tra quyền trường và không làm lộ dữ liệu cho trạm.
- [ ] Không ghi PIN, khóa riêng, khóa dẫn xuất hoặc dump plaintext vào log/báo lỗi; DB/lịch sử chỉ giữ trường quản trị có chủ đích theo allowlist tài liệu 11.
- [ ] API kiểm tra quyền/scope, session web/credential terminal; không có endpoint đặt số dư, reset PIN hoặc gửi raw APDU.
- [ ] Kết quả trả về được xác thực trước khi desktop hiển thị thành công cuối cùng.

AES lưu trữ và chữ ký không tự giấu PIN trên đường truyền. Nếu giữ giả định đường PC/SC cục bộ tin cậy, nêu rõ trong báo cáo. Nếu yêu cầu chấm có bảo mật đường truyền, đây là hạng mục phải bổ sung trước nghiệm thu: thiết kế/cấp khóa kênh bảo mật, chống phát lại bản tin và thử bảo vệ PIN; không tự gọi một phép ký là secure channel.

## Bước 7 hoàn thiện bản demo

1. Hoàn thiện ba chế độ giao diện; quyền thực vẫn do applet kiểm tra.
2. Có log nghiệp vụ cho thấy transactionId, kết quả verify và counter mà không hiển thị dữ liệu nhạy cảm.
3. Đóng gói ứng dụng desktop và hướng dẫn runtime/JavaFX; thử khởi động lại từ đầu.
4. Ghi rõ JCIDE và PC/SC ảo là thành phần phải khởi chạy, ứng dụng chưa phải bản tự chứa simulator.
5. Chuẩn bị dữ liệu demo, script phát hành, hướng dẫn reset/cài lại và video dự phòng.
6. Hoàn thiện báo cáo, sơ đồ và slide nếu cần, đồng bộ với chức năng thực tế.
7. Đóng gói backend/web, migration/seed, cấu hình mẫu và backup/restore; hướng dẫn DB → backend → web, JCIDE → JavaFX. Registry thiết bị bị ngưng không được cấp intent mới, không tuyên bố thu hồi khóa trên thẻ tức thời.

## Kiểm thử và nghiệm thu

- [ ] Nạp tiền, gia hạn và qua trạm đều cần PIN mới cùng yêu cầu có chữ ký hợp lệ.
- [ ] Thẻ/thiết bị giả, khóa lạ và vai trò sai bị từ chối.
- [ ] Sửa số tiền, cardHandle, thời gian, tuyến hoặc mã giao dịch sau khi ký bị từ chối.
- [ ] Phát lại yêu cầu không cộng/trừ/ghi lượt lần hai.
- [ ] Mất phản hồi sau commit tra cứu được kết quả mà không thực hiện lại.
- [ ] Kết quả/biên nhận bị sửa không được desktop coi là thành công đã xác thực.
- [ ] Toàn bộ kiểm thử giai đoạn trước vẫn đạt.
- [ ] Hướng dẫn và báo cáo phân biệt kết quả trên mô phỏng với các đặc tính chưa đo trên thẻ thật.
- [ ] W3 và WEB-01..10 đạt; backend từ chối biên nhận sai/khóa chưa tin cậy và báo cáo không tính trùng.
- [ ] Demo đồng bộ lại sau lỗi/restart, phân quyền web, nhãn số dư quan sát và khác biệt khóa PIN/trạng thái quản lý.

Đầu ra là stage-4-final gồm applet/JavaFX/backend/web, DB migration và bộ bằng chứng. Dashboard cơ bản và CSV thuộc phạm vi W1/W2 đã bổ sung; biểu đồ trang trí, phân tích nâng cao, giảm giá chuyển tuyến và cổng hành khách để sau MVP. Không cắt AES/chữ ký để bù thời gian web.
