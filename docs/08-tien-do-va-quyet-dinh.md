# Tiến độ triển khai và quyết định kỹ thuật

> Cập nhật mốc4–6 ngày02/12/2026: đã triển khai vé lượt/vé tháng và W2, schemaV8/capability15. Checklist thống nhất ở [tài liệu27](27-ve-luot-ve-thang-va-w2.md); kết quả tự động không thay nghiệm thu JCIDE. Các dòng tiến độ cũ dưới đây là lịch sử.

> Cập nhật02/12/2026: đã triển khai mốc2–3 nền giao dịch/nạp tiền, V6 và lịch sử ví trên web. Phần tự động mốc1 đã kiểm chứng trên MySQL thử; JCIDE vẫn chờ nghiệm thu. Bước tiếp theo là checklist [tài liệu26](26-nap-tien-va-doi-chieu.md), rồi vé lượt/vé tháng/W2. Danh sách công việc cũ dưới đây giữ làm lịch sử.

Thời gian dưới đây là ước lượng ngày làm việc tập trung, không phải cam kết lịch. Lộ trình thẻ/desktop ban đầu 37–51 ngày; phạm vi website/backend/DB mới thêm 11–16 ngày, tổng cũ 48–67 ngày. Ngày 01/12/2026 bổ sung mốc nhiều thẻ mô phỏng/lưu trạng thái, dự kiến tăng 6–11 ngày, tổng phạm vi 54–78 ngày; đây không phải số ngày còn lại. Mốc W0..W3 gắn G2..G4, chi phí thêm chỉ cộng một lần; ước lượng lại sau phép thử M1 và theo số giờ thực tế.

## Phân bổ công việc

| Mốc | Thời lượng | Ưu tiên | Điều kiện kết thúc |
| --- | --- | --- | --- |
| Chuẩn bị | 2–3 ngày | Kết nối ngoài JCIDE, khả năng mật mã và nghiệp vụ | Java console gửi APDU được, biết giới hạn nền tảng |
| Giai đoạn 1 | 4–5 ngày | PIN và đọc hồ sơ bằng JavaFX | Bản demo xuyên suốt ổn định |
| Giai đoạn 2 | 10–14 ngày | Phát hành, hồ sơ/ảnh, ví, vé và liên tuyến | Hoàn thành hành trình nghiệp vụ |
| Giai đoạn 3 | 7–10 ngày | KDF, AES, toàn vẹn và đổi PIN | Dữ liệu mã hóa, chuyển khóa nhất quán |
| Giai đoạn 4 | 10–14 ngày | Chữ ký, quyền, chống phát lại và hoàn thiện | Đủ yêu cầu bắt buộc và bằng chứng |
| Dự phòng | 4–5 ngày | Lỗi tích hợp, đóng gói và diễn tập | Chạy lại từ đầu được |
| W0 — thêm trước G2 | 2–3 ngày tăng thêm | Thiết kế API/DB/quyền, nền backend/web | Migration, auth và hợp đồng đồng bộ chốt |
| W1 — cùng G2 | 4–6 ngày tăng thêm | Registry, outbox, danh sách/giao dịch/dashboard cơ bản | Thẻ → JavaFX → DB → web chạy được |
| W2 — đóng G2 mở rộng | 3–4 ngày tăng thêm | Phiếu, quản trị, audit/CSV, đối chiếu | MVP quản trị và phục hồi có bằng chứng |
| W3 — cùng G3/G4 | 2–3 ngày tăng thêm | Dữ liệu server và verify receipt | Báo cáo phân loại chứng cứ, đủ quyền và hồi quy |
| M1..M5 — cuối G2, sau W2 và trước G3 | 6–11 ngày tăng thêm | Nhiều thẻ mô phỏng, lưu trạng thái và chọn thẻ trong JavaFX | A/B độc lập, restart giữ PIN/tries/hồ sơ, phục hồi phiếu đúng thẻ; chi tiết tài liệu 17 |

Ưu tiên chức năng thẻ và đồng bộ đúng trước trang trí. Dashboard cơ bản/CSV đã thuộc W1/W2, không còn là hạng mục tùy chọn sau G4. Khi chậm, hoãn biểu đồ nâng cao, vận hành nhiều máy, cổng hành khách và giảm giá chuyển tuyến; không cắt PIN, AES, chữ ký, journal hoặc tính nhất quán. Phạm vi chi tiết ở [tài liệu 11](11-website-quan-tri-va-dong-bo.md).

## Danh sách công việc kế tiếp

1. Giữ bản G1 đang chạy: người dùng đã xác nhận JavaFX kết nối PC/SC, nhập PIN và đọc hồ sơ thành công. Ghi source project JCIDE thực tế và cấu hình virtual reader.
2. Hoàn tất các ca G1 còn thiếu, đặc biệt reset giữ EEPROM, khóa PIN và mất kết nối; bổ sung log/ảnh vào tài liệu 10.
3. Người dùng đã xác nhận phát hành/đọc protocol 2 thành công; bổ sung bằng chứng và ca phục hồi JCIDE. Mã hồ sơ/ảnh/đổi PIN đã bổ sung; đã thêm phát hành trực tiếp trên web gồm PIN qua bridge loopback ở [tài liệu23](23-phat-hanh-truc-tiep-tren-web.md); backend không nhận PIN, bản quầy21 vẫn tương thích. Nghiệm thu JCIDE/commit buffer và ca gián đoạn theo [kết quả22](22-ket-qua-phieu-web-va-quay.md). Sau đó tiếp tục ví/vé theo G2.
4. Sau hồ sơ/ảnh/đổi PIN, chốt cước, giá vé tháng và trạm; triển khai tiền/vé, lịch sử, W1/W2 theo phụ thuộc. Cuối G2 mới làm [M1..M5 nhiều thẻ/lưu trạng thái](17-ke-hoach-quan-ly-nhieu-the-mo-phong.md), trước G3; chưa khóa thư viện trước M1.
5. Thử AES, random, MAC/KDF, RSA hoặc ECC và bộ nhớ để chuẩn bị G3/G4 cùng W3.

Đã triển khai applet/JavaFX G1; luồng kết nối/PIN/hồ sơ được người dùng xác nhận, G1 chưa đủ ca nghiệm thu. Bước 3 nền backend/Angular/MySQL đã có mã và chạy thực tế, báo cáo tại tài liệu 13. Luồng phát hành có registry, terminal credential HTTP, journal SQLite và danh sách/chi tiết web; người dùng xác nhận phát hành/đọc thành công, chưa đủ bằng chứng nghiệm thu JCIDE protocol 2 và phục hồi. Tiền/vé/outbox tài chính chưa viết. Tài liệu 18 là kế hoạch hồ sơ/ảnh/đổi PIN; mã và kiểm thử có ở tài liệu 19/20, còn chờ nghiệm thu JCIDE; tài liệu 17 dời nhiều thẻ/lưu trạng thái xuống cuối G2 trước G3, chưa triển khai; chưa hoàn tất G2.

## Sổ quyết định

| Mã | Chủ đề | Phương án hiện tại | Trạng thái và thời điểm phải chốt |
| --- | --- | --- | --- |
| D01 | Nền tảng giao diện | JavaFX desktop | Đã chọn theo trao đổi |
| D02 | Nền tảng thẻ | JCIDE, không có thẻ thật | Đã chọn; xác nhận điều kiện chấm với giảng viên |
| D03 | Giao tiếp | PC/SC ảo và javax.smartcardio | Người dùng xác nhận JavaFX kết nối/đọc hồ sơ 29/11/2026; chờ đủ bằng chứng G1 |
| D04 | Phiên bản công cụ | Desktop JDK 21/JavaFX 21.0.2; applet API/converter 2.2.1, compiler legacy chạy trên JDK 21 hoặc Build trong JCIDE | Build/kiểm thử nguồn đạt; người dùng xác nhận applet/JavaFX chạy, cần ghi cấu hình JCIDE thành công |
| D05 | Cước demo | Bảng nhỏ trên thẻ, B01 và M01 | Cần xác nhận nghiệp vụ trước giai đoạn 2 |
| D06 | Vé tháng | Gói 30 ngày, tập tuyến nhỏ | Cần thống nhất cách hiểu, trước giai đoạn 2 |
| D07 | Ưu tiên | Mức giảm demo và quyền quầy xác nhận | Cần xác nhận trước giai đoạn 2 |
| D08 | Giới hạn ảnh | Đề xuất 8 KiB, giảm nếu thiếu bộ nhớ | Sau phép thử bộ nhớ, trước triển khai ảnh |
| D09 | AES và toàn vẹn | AEAD nếu hỗ trợ; nếu không khảo sát CBC cộng MAC | Chưa chọn bộ cuối, thử sớm và chốt trước giai đoạn 3 |
| D10 | KDF | Khảo sát PBKDF2-HMAC-SHA-256 trên thẻ | Chưa chốt tham số, phải có phép đo trước giai đoạn 3 |
| D11 | Đổi PIN | Dựng bank mới, transaction nhỏ đổi PIN và metadata | Cần thử OwnerPIN.update, trước nghiệm thu giai đoạn 3 |
| D12 | Chữ ký | Một trong RSA-2048/SHA-256 hoặc ECC P-256/SHA-256 | Theo phép thử JCIDE, trước giai đoạn 4 |
| D13 | Danh tính | Pin public key qua phát hành, không bắt buộc PKI đầy đủ | Thiết kế cơ sở cho demo |
| D14 | Kênh truyền | PC/SC cục bộ được tin cậy trong bản cơ sở | Phải ghi phạm vi; bổ sung kênh bảo mật nếu yêu cầu chấm |
| D15 | Dữ liệu cũ | Phát hành lại dữ liệu giả khi chuyển định dạng mã hóa | Phương án cơ sở, không xây migration sớm |
| D16 | Lịch sử và đồng bộ | MySQL trung tâm, SQLite journal/outbox tại desktop | Đổi theo phạm vi web; bắt buộc từ W1/G2, G1 không cần |
| D17 | Website quản trị | W0..W3 gắn G2..G4; nền identity/khung web đã triển khai | Bước 3 nền đã chạy 29/11/2026; nghiệp vụ thẻ chưa tích hợp |
| D18 | Công nghệ web | Spring Boot 3.5.16/JDK 21; Angular 21.2.26, CLI/build 21.2.31, TypeScript 5.9.3; MySQL 9.1 cục bộ | Build/test đạt trên Node 22.16; cảnh báo Flyway/MySQL và cách chạy ở tài liệu 12/13 |
| D19 | Chính sách mạng | MVP online trước mọi thao tác ghi thẻ, outbox phục hồi sau commit | Thiết kế được chọn cho kế hoạch; đi lại offline để sau MVP |
| D20 | Quyền dữ liệu | Thẻ quyết định ví/vé, backend quyết định registry; web chỉ snapshot | Cần chốt ERD/OpenAPI/allowlist W0 |
| D21 | Khóa quản trị | LOST/SUSPENDED chặn intent mới ở backend, không thay OwnerPIN | Phạm vi MVP; khóa vật lý/thu hồi khóa thẻ cần thiết kế sau |
| D22 | Chứng cứ | G2 TERMINAL_REPORTED, G4 backend tự verify receipt | Không tin cờ client; triển khai W1 và W3 |
| D23 | Bảng giá trên web | MVP chỉ đọc phiên bản demo; phân phối cấu hình có xác thực để sau | Không cho giá DB tự thay giá thẻ |
| D24 | Cách chạy phát triển | Người dùng chọn Run/Debug trong IDE, MySQL có sẵn cổng 3306; 3307 chỉ giữ cho stack thử riêng | Chốt 30/11/2026; default/sample đã đổi, chưa xác minh credential/schema trên 3306; tài liệu 14 |
| D25 | Nhiều thẻ mô phỏng và persistence | Giữ JCIDE/PCSC, khảo sát thêm runtime chạy cùng nguồn applet qua CardTransport; kho thẻ local tách MySQL | Điều chỉnh 01/12/2026: cuối G2 sau W2, trước G3 (tài liệu 17); ứng viên jCardSim chưa chốt, phải qua M1; không tái tạo thẻ bằng phát lại INITIALIZE/PIN |

Quyết định D26 (01/12/2026): web chuẩn bị hồ sơ/ảnh; JavaFX quầy nhận phiếu, ghi/đọc lại và xử lý PIN. Ảnh tạm gắn phiếu, xóa payload tác nghiệp sau confirm; không sao ảnh từ thẻ khi đọc. Không đổi applet trong đợt chuyển giao diện. Chi tiết21/22.

Quyết định D27 (01/12/2026): phát hành được nhập PIN trên browser, gửi trực tiếp loopback8765 qua bridge có mã kết nối mỗi lần Run. Backend chỉ cấp grantRAM5 phút gắn staff session/phiếu/terminal, không nhận PIN; schemaV4 và applet không đổi. Giữ giới hạn local-origin4200, chưa public/remote/TLS. Chi tiết23/24.

Quyết định D28 (02/12/2026): một DesktopLauncher tự bật JavaFX và bridge, mã ở tab Kết nối web. Dùng chung CardClient/CardTaskQueue để không trộn workflow; alias LocalBridgeLauncher cũ cũng mở cùng ứng dụng. Tài liệu25; không đổi backend/schema/applet.

Khi chốt hoặc thay quyết định, bổ sung kết quả thử, phiên bản và tài liệu bị ảnh hưởng. Không sửa chỉ một phía APDU rồi để giao diện và applet hiểu khác nhau.

## Quản lý phiên bản

Đề xuất stage-1-demo, stage-2-business (gồm W0..W2), stage-3-encrypted-storage và stage-4-final (đủ W3). W0..W3 là mốc theo dõi thiết kế/triển khai web, không tự tạo tag. Chỉ tạo commit/tag giai đoạn khi nghiệm thu thật, không đánh dấu trước.

Mỗi mốc cần có: cách build/chạy, cấu hình đã kiểm tra, ca kiểm thử đạt/chưa đạt, điểm chưa hoàn thiện và dữ liệu demo tái tạo được. Tách cấu hình/keystore cá nhân khỏi repository. Không ép tạo worktree hoặc nhánh mới nếu checkout hiện tại phù hợp.

## Rủi ro và cách xử lý

| Rủi ro | Dấu hiệu | Hành động |
| --- | --- | --- |
| PC/SC ảo không chạy | Java không thấy đầu đọc hoặc SELECT thất bại | Xử lý môi trường ở bước chuẩn bị, chưa đầu tư giao diện |
| Thuật toán không hỗ trợ | CryptoException hoặc verify không tương thích | Chạy probe nhỏ, khóa bộ thuật toán tương thích |
| Ảnh và hai bank quá lớn | Thiếu persistent/transient memory | Giảm ảnh, chia record, đo lại; không bỏ yêu cầu mã hóa |
| Commit buffer không đủ | TransactionException khi ghi lớn | Chỉ commit dữ liệu nhỏ/con trỏ, dùng staging |
| Đổi PIN lỗi | PIN mới không đọc được bản mã | Giữ một điểm commit cho PIN và metadata; thử các điểm ngắt |
| Mất phản hồi gây trùng tiền | Người dùng bấm lại sau timeout | transactionId, counter, digest và truy vấn kết quả |
| Phạm vi phình to | Thêm web nhiều máy/cổng hành khách hoặc thay giá từ xa ngoài MVP | Giữ W0..W3 đã duyệt trong kế hoạch, hoãn phần sau MVP |
| DB và thẻ lệch nhau | Lỗi mạng sau commit, outbox mất hoặc sự kiện trễ | Journal bền vững, UNKNOWN, retry HTTP idempotent, snapshot theo counter/version |
| Web hiển thị sai quyền/trạng thái | Admin sửa snapshot như số dư thật, gọi LOST là khóa PIN | API RBAC/scope, phiếu chờ, audit và nhãn dữ liệu quan sát |
| Giả định mô phỏng bị hiểu là thẻ thật | Báo cáo khẳng định tốc độ/độ bền chip | Ghi đúng môi trường đo và phần chưa kiểm định |
| Mất trạng thái simulator hoặc khôi phục lùi | Sau mở lại thẻ trống, tries hồi lại hoặc định danh trùng | M1 kiểm tra runtime; lưu nguyên tử trước phản hồi, xóa quyền phiên; không hỗ trợ clone/restore tùy ý trong MVP |

## Trạng thái khởi đầu

- [x] Chọn lộ trình 4 giai đoạn và kiến trúc desktop JavaFX với JCIDE.
- [x] Có bộ tài liệu triển khai và tiêu chí nghiệm thu.
- [x] Người dùng xác nhận kết nối JavaFX/PCSC và đọc hồ sơ sau PIN thành công (29/11/2026); còn thiếu hồ sơ nghiệm thu đầy đủ.
- [x] Tạo mã nguồn giai đoạn 1, build CAP và chạy kiểm thử tự động (29/11/2026).
- [ ] Nghiệm thu giai đoạn 1 trên JCIDE/PCSC và JavaFX với G1-01..09.
- [ ] Hoàn thành giai đoạn 2, 3 và 4.
- [x] Lập kế hoạch website quản trị và đồng bộ; đồng nhất tài liệu (29/11/2026).
- [x] Bước 3: dựng nền Java/Angular/MySQL và identity/session/CSRF/RBAC.
- [x] Luồng phát hành W1: protocol 2, journal SQLite, credential quầy, registry/confirm và danh sách/chi tiết web đã có mã và kiểm thử tự động.
- [x] Người dùng xác nhận phát hành/đọc thẻ protocol 2 thành công (01/12/2026); chưa thay bộ bằng chứng nghiệm thu.
- [ ] Hoàn tất nghiệm thu luồng phát hành/đối chiếu và gián đoạn trên JCIDE/PCSC thực tế.
- [x] Lập kế hoạch nhiều thẻ mô phỏng và lưu trạng thái (tài liệu 17, 01/12/2026).
- [x] Mã và kiểm thử tự động hồ sơ/phiếu/ảnh/đổi PIN chưa AES theo tài liệu18..20.
- [x] Chuyển chuẩn bị phát hành/hồ sơ/ảnh lên web, JavaFX nhận phiếu; FlywayV4, tài liệu21/22.
- [x] Phát hành gồm PIN trên web qua LocalBridgeLauncher, grant ngắn hạn/scope phiếu và Origin/pairing; tài liệu23/24, không thêm migration/applet.
- [x] Gom về DesktopLauncher, tab Kết nối web, mã che/copy và hàng đợi chung (02/12/2026, tài liệu25).
- [ ] Nghiệm thu desktop thống nhất với PCSC/JCIDE thật của người dùng.
- [ ] Nghiệm thu dung lượng ảnh/transaction/đổi PIN/reset trên JCIDE thực tế, bổ sung log/ảnh.
- [ ] Cuối G2 sau W2, trước G3: thực hiện M1..M5, gồm lưu cả trạng thái ví/vé và counter khi đã triển khai.
- [ ] Ví/vé và outbox tài chính; hồ sơ/ảnh/đổi PIN đã có mã, nghiệm thu JCIDE theo ô riêng.
- [ ] Hoàn tất W0 thiết kế nghiệp vụ G2 và credential/scope terminal.
- [ ] Triển khai và nghiệm thu W0..W3/backend/web/database.

Các ô hoàn thành phân biệt lập kế hoạch, kiểm thử tự động và xác nhận của người dùng. NO_READER là kết quả lịch sử trước khi người dùng thiết lập thành công; chưa có đầy đủ bằng chứng G1 hoặc khả năng mật mã. Không dùng harness hoặc kế hoạch web thay nghiệm thu simulator/backend thực tế.
