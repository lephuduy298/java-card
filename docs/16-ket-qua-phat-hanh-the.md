# Kết quả bước phát hành thẻ — 30/11/2026

Trạng thái: mã nguồn luồng phát hành và registry đã triển khai, kiểm thử tự động đạt; **chưa có kết quả chạy applet protocol 2 trên JCIDE/PCSC thực tế của người dùng**. Chưa đánh dấu toàn bộ G2/W1 hoàn tất. [Hướng dẫn IDE](15-phat-hanh-the-va-xem-tren-web.md).

## Kết quả đã chạy

| Phần | Kết quả và bằng chứng |
| --- | --- |
| Applet | Compile/CAP converter/verifier Java Card 2.2.1: 0 errors, 0 warnings; CAP trong `card-applet/bin/vn/transport/card/javacard/card.cap` |
| Harness applet | 52 kiểm tra đạt: blank lifecycle, initialize một lần, metadata, PIN, nhận nhiều phần, đọc UTF-8 và lỗi; `tools/test-applet.ps1` |
| Backend/MySQL | 22 tests đạt, 0 failures/errors/skipped; schema riêng `transport_admin_test` trên MySQL 3307, không tác động DB người dùng 3306 |
| Desktop | 14 tests đạt: codec G1/G2, CardClient, SQLite journal qua restart, chuyển trạng thái/ID và không lưu secret/profile |
| Angular production | Build đạt; bundle khoảng 336.7 kB trước nén |
| HTTP liên thông | IssuanceEndToEnd đạt normal issuance và hai ca lost ACK HTTP/APDU sau commit; SQLite đóng/mở lại, giữ đúng card handle/issuanceId và không gửi INITIALIZE lần hai |
| JavaFX thực tế | IssuanceUiSmoke đã bấm login/điền hồ sơ/PIN/phát hành qua giao diện thật, nhận ACK từ backend/MySQL thật, xóa ô password/PIN; card dùng source harness |
| Browser | 4 ca foundation đạt; 1 ca registry sau chỉnh selector đã đạt: login → tìm mã được phát hành từ harness → chi tiết/đúng ngày sinh/mức chứng cứ |

Ảnh đã xem: `integration-tests/target/issuance-ui.png`, `admin-web/test-results/issuance-list.png`, `issuance-detail.png`. Toàn bộ hồ sơ thử là dữ liệu giả, test account/credential chỉ thuộc schema test. Các file target/log/secret không phải source công khai.

Backend tests bao gồm reservation idempotent, khác payload/actor bị chặn, staff session browser thiếu terminal key bị từ chối, key sai/terminal disabled/AUDITOR không phát hành, confirm sai readback bị chặn, confirm lặp không đổi thời điểm hoặc tạo trùng, UNKNOWN không hạ CONFIRMED, scope OPERATOR và che dữ liệu AUDITOR, giới hạn tên/ngày/JSON không nhận PIN. Test nền session/CSRF/bootstrap vẫn đạt.

## Mức bằng chứng của card source harness

IssuanceEndToEnd biên dịch **source TransportApplet đang dùng** với test doubles javacard.framework, rồi chạy CardClient/IssuanceService thật, HTTP backend thật, MySQL thật và SQLite thật. Thử lost response sau khi card source đã xử lý INITIALIZE; thử mất ACK sau khi backend đã commit; đối chiếu sai thẻ không gửi PIN. Mỗi thẻ nguồn chỉ nhận đúng một INITIALIZE dù đã phục hồi.

IssuanceUiSmoke dùng JavaFX controls thật và cùng kiểu source-card harness, không có chế độ thẻ giả trong ứng dụng sản phẩm. Harness không mô phỏng EEPROM, transaction rollback hoặc driver JCIDE đầy đủ. CAP verify không chứng minh commit buffer đủ hoặc persistence đúng trên simulator. Người dùng cần nạp instance protocol 2 và chạy luồng ở tài liệu 15 để đóng nghiệm thu thực tế.

## Chạy lại trong môi trường test riêng

Đây là công cụ dành cho kiểm thử mã; cách dùng hằng ngày vẫn Run IDE. Chạy backend tests trước để tạo fixture users và schema test. Test server dùng cổng 8081, DB_URL trỏ `transport_admin_test` tại 3307, DB_USERNAME/password của instance test, BOOTSTRAP_ADMIN_ENABLED=false, app.terminal.local-bootstrap=false và app.login.max-attempts=100. Không dùng user/database thật để chạy fixture.

Generate classpath bằng Maven dependency:build-classpath (output `target/issuance-classpath.txt`) trong module desktop. `tools/test-issuance-flow.ps1` biên dịch/runs harness; thêm `-Ui` để chạy JavaFX smoke trên Edge-independent JavaFX. Test chỉ ghi schema test, credential fixture nằm trong integration-tests/target. Account thử là fixture của backend tests, không phải tài khoản phát triển.

Browser riêng ở 4201 proxy API tới 8081; Playwright đặt E2E_BASE_URL/E2E_USERNAME/E2E_PASSWORD tương ứng và ISSUANCE_E2E=true để chạy ca registry. Nếu chưa bật ISSUANCE_E2E, ca registry được skip để không dùng ID fixture test khi đang xem database 3306. Cấu hình IDE mặc định 8080/4200/3306 không thay đổi.

## Công việc còn lại

- [ ] Chạy phát hành/đối chiếu protocol 2 trên JCIDE thực tế; kiểm tra reset giữ persistent memory, commit buffer và PIN mới.
- [ ] Ghi cấu hình project/source JCIDE cụ thể và log/ảnh đầu đọc sau khi chạy.
- [ ] Nghiệm thu manual hồ sơ lỗi/khóa PIN/mất simulator trong lúc phát hành.
- [ ] Tiếp tục ảnh/cập nhật hồ sơ/đổi PIN rồi ví/vé theo G2; quản trị hủy/cấp lại/credential và outbox tài chính theo W1/W2.
- [ ] G3 AES và G4 chữ ký/biên nhận vẫn chưa triển khai; không nâng TERMINAL_REPORTED lên verified.

## Đợt mở rộng tiếp theo

Ngày01/12/2026 đã bổ sung hồ sơ/ảnh/đổi PIN và FlywayV3; kết quả mới ở [tài liệu20](20-ket-qua-ho-so-anh-va-doi-pin.md). Các kết quả trong tài liệu16 là bằng chứng đợt phát hành trước, không thay nghiệm thu JCIDE bản mở rộng.
