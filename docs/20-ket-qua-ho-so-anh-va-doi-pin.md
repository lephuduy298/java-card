# Kết quả triển khai hồ sơ, ảnh và đổi PIN

Ngày 01/12/2026. Đã bổ sung mã nguồn cho lát cắt kế hoạch18; chưa đánh dấu G2 hoàn tất hoặc nghiệm thu JCIDE mới.

## Đã triển khai

- Applet protocol2 mở rộng: metadata/revision, receipt thao tác gần nhất; sửa hồ sơ giữ định danh; ảnh hai bank2KiB với upload theo chunk; đổi PIN và receipt trong transaction. Quyền PIN kết thúc sau ghi; upload mất quyền khi kết thúc phiên hoặc lỗi.
- JavaFX tab Hồ sơ, ảnh và PIN dùng cùng staff session/journal với phát hành. Đọc đủ hồ sơ/ảnh, nén JPEG, phiếu local hoặc nhận UUID phiếu web, đọc lại/confirm và đối chiếu. Không tự gửi lại lệnh ghi sau WRITE_STARTED; đổi PIN không tự dò PIN khi đối chiếu.
- Flyway V3 tạo snapshot hồ sơ và phiếu PROFILE/PHOTO/PIN. Giữ hồ sơ phát hành gốc, kiểm tra revision, một phiếu chưa confirm/thẻ, scope staff/terminal và idempotency; không lưu PIN hoặc ảnh vào backend.
- Angular chi tiết thẻ có snapshot hiện tại tách khỏi hồ sơ đăng ký, form tạo phiếu, danh sách100 phiếu gần nhất. Lấy lại CSRF trước ghi kể cả sau reload; AUDITOR không thấy hồ sơ/phiếu chi tiết.

## Bằng chứng kiểm tra

| Kiểm tra | Kết quả |
| --- | --- |
| Converter Java Card2.2.1 và offcard verifier | 0 errors, 0 warnings |
| Applet source harness cũ | 52 APDU checks đạt |
| Applet source harness maintenance | 38 APDU checks đạt: hồ sơ/version/PIN, upload dở/sai offset, giữ ảnh cũ, receipt và PIN mới |
| Backend MySQL test3307 | 27 tests đạt, không failures/errors/skips; V3 migrate từ schema2 |
| Desktop JUnit | 16 tests đạt, gồm nén ảnh hợp lệ/ảnh giả và không bỏ journal đã RESERVED/WRITE_STARTED |
| HTTP/MySQL + source applet integration | Phát hành cũ đạt; sửa hồ sơ/ảnh/PIN đạt, mất APDU ACK sau commit và mất HTTP ACK sau commit, sai thẻ, không ghi lặp/PIN probe; phiếu web → claim quầy → ghi/đọc lại → confirm và từ chối rõ ràng trước reserve |
| JavaFX controls thực + HTTP/MySQL | Phát hành cũ đạt; đọc → sửa hồ sơ → đổi PIN → đọc bằng PIN mới đạt; xóa ô PIN/password và giải phóng journal |
| Angular production build | Đạt, khoảng344kB trước gzip |
| Browser integration | 6 ca đạt trong lần chạy cuối (4 nền, 1 phát hành, 1 maintenance); snapshot không đổi khi tạo phiếu mới; phiếu xuất hiện, chặn tạo tiếp, reload CSRF và viewport390px đạt |

Source harness dùng API doubles cho javacard.framework, không phải simulator Java Card đầy đủ. Kiểm thử MySQL dùng schema transport_admin_test riêng, cổng3307; backend8081 và Angular4201. Không chạy migration vào database3306 của người dùng. Backend/Angular/JavaFX khi dùng IDE vẫn là3306/8080/4200 như trước.

Artifact bỏ qua trong repository:

- `integration-tests/target/maintenance-ui.png`: JavaFX mới, đã xem ảnh kiểm tra.
- `admin-web/test-results/maintenance-detail.png`: snapshot/phiếu, đã xem ảnh kiểm tra.
- `integration-tests/target/maintenance-e2e/result.json`: định danh thẻ giả của lần chạy tích hợp.
- `.local/maintenance-backend-tests.log`, `.local/maintenance-desktop-tests.log`, `.local/maintenance-ui-tests.log`, `.local/maintenance-e2e-final.log`: log kiểm tra.

Các lệnh trong tools phục vụ tái chạy kiểm thử nội bộ; hướng dẫn người dùng chính là [Run bằng IDE](19-chay-ho-so-anh-va-doi-pin.md).

## Giới hạn và phần cần nghiệm thu

1. Chưa chạy bản applet mới trên JCIDE thực của người dùng; chưa đo EEPROM/commit buffer hoặc chứng minh rollback/reset của OwnerPIN/transaction. Hai bank ảnh cố định2KiB chỉ là cấu hình đã build. Trước nghiệm thu phải phát hành dữ liệu giả trên bản mới và chạy ca ở tài liệu18.
2. Cài lại applet có thể mất thẻ cũ. Không có migration trạng thái thẻ, lưu nhiều thẻ qua restart hoặc khôi phục từ DB. Mốc này vẫn cuốiG2 trướcG3.
3. Sau WRITE_STARTED, không có receipt khớp thì giữ phiếu để đối chiếu thủ công. Chưa có UI hủy/giải quyết trường hợp ghi bị từ chối hoặc upload chưa COMMIT. Không gọi trường hợp này là đã phục hồi tự động.
4. Receipt chỉ giữ thao tác mới nhất; không cho nghiệp vụ mới khi có phiếu chưa đối chiếu trong luồng tuân thủ. G2 chưa ký APDU/receipt, quyền thiết bị ở HTTP không ngăn công cụ local khác gửi APDU.
5. Ảnh nhỏ phục vụ demo; chưa streaming ảnh lớn/ảnh server. Phiếu web chỉ PROFILE, cùng nhân viên tạo nhận ở quầy. Chưa quản trị chuyển người/terminal cho phiếu.
6. Chưa có ví/vé, AES, chữ ký, outbox tài chính; hoàn thành mã cho lát cắt này không đồng nghĩa G2/W2 hoàn tất.

Bước tiếp theo sau nghiệm thu lát cắt: chốt cước/trạm và triển khai ví/nạp tiền/vé lượt theo tài liệu04/11. Giữ tiền trên thẻ và snapshot trên web, không thêm nút sửa số dư trực tiếp.
