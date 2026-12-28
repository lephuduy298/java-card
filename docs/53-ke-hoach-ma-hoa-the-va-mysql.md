# Kế hoạch mã hóa thẻ và MySQL

## 1. Phạm vi theo lựa chọn hiện tại

Người dùng chọn **thẻ và MySQL trước; journal/cache, backup và đường truyền làm sau**. Kế hoạch này mở rộng phạm vi từ tài liệu 51, không thay đổi mô hình **PIN bảo vệ K, K mã hóa dữ liệu** trên thẻ.

> Cập nhật phạm vi mới nhất: **bỏ chuyển dữ liệu DB cũ**, dùng DB thử mới và dữ liệu giả tạo mới. Các phần tích hợp MySQL, tra cứu/báo cáo, applet và kiểm thử xuyên suốt vẫn làm đầy đủ. Thứ tự thực hiện, ma trận 70 ca kiểm thử và tiêu chí nghiệm thu nằm ở [kế hoạch 54](54-ke-hoach-trien-khai-day-du-va-kiem-thu-ma-hoa.md). Lượt cập nhật này chỉ sửa kế hoạch, chưa triển khai thêm mã.

Trạng thái: đã rà các điểm lưu dữ liệu; phần thẻ đang ở M0, có bộ thử nguồn và CAP riêng nhưng chưa có kết quả runtime JCIDE. Phần MySQL đã có lớp mật mã/key ring/chỉ mục HMAC độc lập với 10 unit test đạt; xem [định dạng và cách kiểm thử](../protocol/database-encryption.md). Chưa tích hợp vào SQL, chưa mã hóa dữ liệu MySQL đang dùng, chưa chạy migration và chưa thay kết nối database vận hành. Giữ nguyên phiên JCIDE hiện tại theo yêu cầu người dùng; kết quả native do người dùng chạy trong môi trường thử độc lập.

“Đủ” trong đợt này nghĩa là bảo vệ các dữ liệu nhạy cảm và các bản sao của chúng trên hai nơi lưu trữ đã chọn. Không chỉ mã hóa một bảng hồ sơ rồi để bản sao cùng thông tin ở bảng phiếu, tài khoản hoặc lịch sử dạng rõ. Các định danh kỹ thuật, trạng thái và chỉ mục cần cho điều phối sẽ được liệt kê rõ; không tuyên bố mọi byte trong file MySQL đều là bản mã.

## 2. Hai hệ khóa độc lập

| Nơi lưu | Thiết kế khóa | Thuật toán dự kiến |
| --- | --- | --- |
| Thẻ Java Card | K ngẫu nhiên trên thẻ; gói K bảo vệ bởi khóa từ PIN và gói nội bộ phục vụ nghiệp vụ không PIN | AES-128-CBC + AES-CMAC với hai khóa riêng, sau khi M0 xác nhận hỗ trợ |
| MySQL | Bộ khóa dữ liệu riêng do backend quản lý; không phụ thuộc PIN và không dùng K của thẻ | AES-256-GCM qua JCA, nonce 12 byte mới và tag 16 byte |
| Tra cứu giá trị mã hóa | Khóa HMAC riêng, tách khỏi khóa mã hóa database | HMAC-SHA-256 trên giá trị chuẩn hóa và miền tra cứu |

Đổi/reset PIN không làm thay khóa MySQL. Backend giải mã bản sao quản trị của mình sau khi kiểm tra quyền; không lấy khóa từ thẻ để hiển thị website. Khóa DB và khóa tra cứu nằm ngoài MySQL, không commit vào Git, không xuất qua API hoặc log; môi trường thử và vận hành dùng key ring riêng. Thiếu khóa/sai khóa phải báo lỗi; không tự sinh khóa thay thế khi đã có dữ liệu mã hóa, không tự lưu dữ liệu rõ để tiếp tục chạy.

Mật khẩu tiếp tục băm bằng PasswordEncoder/BCrypt hiện có. PIN không đưa vào database. Các mã kích hoạt/khôi phục và token đã lưu hash tiếp tục được xử lý theo đúng mục đích, không thay hash bằng mã hóa có thể giải ngược.

## 3. Dữ liệu MySQL cần chuyển

| Nhóm | Điểm lưu đã thấy trong nguồn | Phần cần bảo vệ |
| --- | --- | --- |
| Phiếu phát hành | `card_issuances` | Tên, ngày sinh, SĐT, mã thẻ hiển thị và thông tin cá nhân trong lỗi/ghi chú nếu có |
| Hồ sơ hiện tại | `card_profiles` | Hồ sơ/SĐT/đối tượng và dữ liệu cá nhân cần hiển thị |
| Phiếu sửa hồ sơ | `card_operations` | Hồ sơ/SĐT và nội dung tác nghiệp tương ứng |
| Ảnh chính và tạm | `card_photos`, `issuance_request_photos`, `operation_request_photos` | Toàn bộ nội dung ảnh; cả các bước chuyển ảnh từ phiếu sang thẻ |
| Tài khoản hành khách | `users`, `account_phone_claims` | Tên hiển thị, SĐT; username dạng SĐT và bản sao dùng làm thông tin nhận dạng |
| Đổi SĐT | `account_phone_changes` | Số cũ/mới và lý do có thể chứa thông tin cá nhân |
| Bằng chứng tài khoản | `account_enrollments` | Challenge/payload có chứa SĐT; không chỉ bảo vệ cột phone riêng |
| Ví và vé | Các bảng snapshot, `top_up_intents`, `travel_intents`, bookings | Số dư, số tiền, phí/cước, kỳ vé, quyết định và biên nhận nghiệp vụ cần lưu |
| Yêu cầu USER | `customer_card_requests` | JSON `payload` và `result`; phải còn đối chiếu UUID/nội dung sau restart |
| Thông báo, audit, đối chiếu | `card_usage_events`, `audit_logs`, yêu cầu đối chiếu và các cột ghi chú | Payload/lý do/chi tiết có thể chứa hồ sơ, số tiền hoặc thông tin vé; actor có dạng SĐT phải chuyển sang tham chiếu nội bộ |
| Khóa cấp quyền hiện có | `credit_key_envelope` và các proof/grant được lưu | Rà theo mục đích; giữ RSA-OAEP hiện có, bổ sung bảo vệ DB nếu thuộc bản ghi nhạy cảm, không giải bọc rồi lưu khóa thẻ rõ |

Trước khi chốt schema mã hóa mới cần đối chiếu lại schema hiện có và toàn bộ câu SQL. Bảng trên là danh sách công việc từ mã nguồn, không phải bằng chứng các dữ liệu đó đã được mã hóa. Không có bước backfill/chuyển các hàng của DB cũ.

Có thể giữ rõ các trường kỹ thuật đã chốt: UUID, cardHandle ngẫu nhiên, khóa ngoại nội bộ, phiên bản định dạng/khóa, counter/revision, loại/trạng thái tác nghiệp, mốc thời gian kỹ thuật và thông tin danh mục công khai. Không dùng ngoại lệ metadata để giữ lại tên, SĐT, số dư hoặc nội dung vé bản rõ.

## 4. Cách backend lưu và đọc

### Ghi

1. Kiểm tra quyền, dữ liệu đầu vào và điều kiện nghiệp vụ như hiện có.
2. Chuẩn hóa trường cần tra cứu, tính chỉ mục HMAC có khóa riêng khi cần.
3. Tạo nonce mới, mã hóa dữ liệu bằng AES-GCM và gắn AAD gồm phiên bản, bảng, khóa chính và tên trường/loại payload.
4. Lưu envelope có phiên bản/key ID, nonce và ciphertext/tag; không giữ thêm cột dữ liệu rõ dự phòng.
5. Commit dữ liệu và chỉ mục/metadata cần thiết trong cùng transaction.

### Đọc

1. Truy vấn theo định danh kỹ thuật hoặc chỉ mục HMAC sau khi kiểm tra scope.
2. Dùng key ID chọn khóa, kiểm tra AAD/tag và giải mã trong backend.
3. Chỉ trả trường được phép cho người dùng hiện tại. Không đưa envelope/khóa vào DTO hoặc thông báo lỗi.

Ảnh và proof cần cột BLOB đủ chứa overhead mã hóa; ngày sinh được giải mã thành LocalDate ở lớp ứng dụng, không còn giả định cột vật lý là DATE. JSON mã hóa lưu dưới dạng envelope nhị phân/text có phiên bản, không còn thao tác JSON SQL trực tiếp trên ciphertext.

## 5. Tra cứu và báo cáo sau mã hóa

- **SĐT/username SĐT:** chuẩn hóa bằng PhoneNumbers hiện có rồi tính HMAC để tìm kiếm chính xác và giữ UNIQUE. Các bảng claim/đổi số dùng cùng quy tắc chuẩn hóa và miền chỉ mục phù hợp, giữ transaction/locking khi tranh chấp số.
- **Mã thẻ:** nếu cần tìm chính xác, dùng chỉ mục HMAC riêng; cardHandle tiếp tục là tham chiếu kỹ thuật. Không mã hóa bằng cách sinh bản mã cố định để làm chỉ mục.
- **Tên:** không tiếp tục dùng `LIKE` trực tiếp trên cột đã mã hóa. Với demo, lọc trên tập đã giới hạn theo quyền sau khi giải mã; chốt giới hạn số bản ghi và thông báo trên UI nếu cần. Không âm thầm đổi kết quả tìm kiếm.
- **Số tiền/số dư/kỳ vé:** các câu `SUM`, so sánh hoặc sắp xếp trên trường đã chuyển phải thay bằng tính toán backend trên dữ liệu đã giải mã theo scope, hoặc thiết kế bản ghi tổng hợp cũng được mã hóa. Không để cột tiền rõ chỉ để giữ nguyên SQL báo cáo.
- **Actor/owner:** dùng định danh tài khoản ổn định cho liên kết/quyền, tránh sao chép username dạng SĐT rõ sang các bảng nghiệp vụ. Giữ xử lý auth_version và thu hồi phiên hiện có.
- **Hash/chỉ mục:** request digest, hash mật khẩu/token và chỉ mục HMAC có mục đích riêng; không tuyên bố chúng là dữ liệu có thể giải mã. Các khóa mã hóa và khóa chỉ mục phải tách biệt.

## 6. Trình tự triển khai và điều kiện hoàn thành

| Mốc | Việc thực hiện | Điều kiện hoàn thành |
| --- | --- | --- |
| D0 — rà dữ liệu và thiết kế | Lập danh sách cột/bản sao, SQL tra cứu, actor SĐT, các phép tổng hợp và schema mới | Mỗi dữ liệu nhạy cảm có nơi lưu, cách mã hóa, cách tra cứu và kiểm thử tương ứng |
| D1 — lớp mật mã DB | Key ring ngoài DB, AES-GCM, AAD, chỉ mục HMAC, xử lý lỗi không lộ dữ liệu | Đối chiếu độc lập; ciphertext/tag/AAD sai bị từ chối; restart đọc lại được; không có fallback rõ |
| D2 — hồ sơ và ảnh | Chuyển phát hành, hồ sơ hiện tại, phiếu sửa và cả ba kho ảnh | UI/API đọc đúng, SQL trực tiếp không thấy hồ sơ/ảnh rõ, luồng phát hành/sửa/ảnh vẫn đúng |
| D3 — tài khoản và SĐT | Chuyển users/claims/đổi số/challenge; giữ unique, locking và định danh phiên | Đăng nhập/cấp tài khoản/kích hoạt/đổi số/khôi phục chạy đúng; không sót SĐT ở actor/username/payload |
| D4 — tài chính và các bản sao | Chuyển ví/vé/biên nhận, JSON USER, thông báo/audit/đối chiếu; sửa báo cáo | Số dư/tiền/vé và báo cáo không đổi; mất ACK/restart không ghi lặp; không sót bản rõ trong các bảng phạm vi |
| D5 — DB mới và kiểm thử tích hợp | Tạo schema mã hóa trên DB thử mới, cấp khóa riêng, tạo dữ liệu giả qua luồng ứng dụng | Khởi tạo từ DB rỗng đạt; đọc/ghi, UNIQUE/quyền/rollback/restart và kiểm tra SQL thô đạt; không chạm DB cũ |
| D6 — tích hợp hai phía | Hồi quy desktop/web/Android/bridge với DB mới; nghiệm thu phần thẻ khi M0 cho phép | Chứng minh được mã hóa hai nơi và các luồng nghiệp vụ chính vẫn chạy |

Nhánh MySQL có thể thực hiện trên môi trường thử độc lập trong khi chờ kết quả JCIDE; không cần đổi PIN, cài CAP hoặc reset thẻ hiện tại để làm D0–D5. Nhánh thẻ tiếp tục theo [tài liệu 51](51-ke-hoach-ma-hoa-du-lieu-tren-the-demo.md), không bỏ điều kiện M0 hoặc tự đổi KDF.

## 7. DB thử mới và dữ liệu hiện tại

- Không viết công cụ chuyển dữ liệu cũ, backfill, dual-read/dual-write hoặc chuyển tiếp định dạng plaintext của dữ liệu cũ.
- DB thử dự kiến `transport_crypto_test`, DB demo mới dự kiến `transport_crypto_demo`; đây là tên sẽ cấu hình khi triển khai, hiện chưa tạo. Cả hai phải khác database đang dùng và các database test cũ.
- Tạo schema mã hóa từ DB rỗng, giữ lịch sử migration cũ nguyên vẹn. Nếu sử dụng Flyway cho DDL mới thì cấu hình rõ location/profile dành cho DB mới; không tự áp DDL mã hóa lên DB cũ.
- Script chuẩn bị/test phải kiểm tra tên DB/URL đích trước thao tác tạo bảng hoặc dọn dữ liệu; không chỉ dựa vào chữ `test` trong tên. Không gọi `clean`, `DROP` hoặc `TRUNCATE` trên DB không đúng danh sách môi trường thử.
- Cấp key ring riêng cho môi trường mới; tạo hồ sơ/ảnh/tài khoản/ví/vé giả qua API/luồng phát hành hiện có. Mọi dữ liệu thuộc phạm vi phải được mã hóa ngay lần ghi đầu, kể cả ảnh/payload tạm.
- Kiểm chứng trực tiếp SQL trên DB mới sau từng nhóm nghiệp vụ. Không coi việc lưu cả cột rõ lẫn cột mã hóa là hoàn thành.
- Giữ nguyên database hiện tại, phiên JCIDE hiện tại và lịch sử cũ; không sao chép dữ liệu thật vào DB mới trong đợt này. Thẻ thử mới có cardHandle/registry mới, không dùng lại handle cũ để xóa số dư/lịch sử.
- Backup, journal/cache và đường truyền vẫn nằm ngoài phạm vi đợt này theo lựa chọn trước đó; không tuyên bố bản sao DB cũ đã được bảo vệ bởi schema mới.

## 8. Kiểm thử bắt buộc của nhánh MySQL

1. Đọc/ghi tiếng Việt, ngày sinh, SĐT, ảnh, payload JSON và số tiền đúng sau giải mã.
2. Cùng dữ liệu ghi hai lần có nonce/ciphertext mới; nội dung AAD khác bảng/bản ghi/trường không được dùng lẫn.
3. Thiếu khóa, key ID lạ, bản mã/tag không hợp lệ trả lỗi có kiểm soát; không lộ dữ liệu trong lỗi/log.
4. Restart backend vẫn đọc được dữ liệu cũ khi giữ key ring; không tự tạo khóa thay thế khi key ring bị mất.
5. Đăng nhập bằng SĐT, cấp tài khoản đồng thời, UNIQUE, đổi số và thu hồi phiên vẫn đúng.
6. Phát hành/sửa hồ sơ/ảnh, USER nạp/mua vé, thông báo và đối chiếu không làm mất idempotency.
7. Lọc, phân trang, báo cáo và CSV giữ đúng quyền và tổng số; không cộng tiền trên ciphertext.
8. Kiểm tra SQL thô trên DB thử: tất cả cột đã xác định nhạy cảm và bản sao của chúng không còn dữ liệu rõ.
9. Khởi tạo DB rỗng, seed qua ứng dụng và restart giữ đúng dữ liệu/khóa; không đánh dấu hoàn thành khi còn cột/bản ghi rõ trong phạm vi hoặc mới chỉ kiểm thử helper.

## 9. Theo dõi

- [x] Chốt phạm vi trước mắt là thẻ và MySQL; các phần còn lại làm sau.
- [x] Chốt bỏ chuyển dữ liệu DB cũ; giữ đầy đủ các chức năng còn lại và kiểm thử theo kế hoạch 54.
- [x] Rà các nơi lưu hồ sơ, ảnh, tài khoản/SĐT, ví/vé, payload và bản sao liên quan trong mã nguồn.
- [ ] Hoàn thành D0 với ma trận cột và SQL cụ thể trước D2.
- [x] Triển khai/kiểm thử D1 trên lớp mật mã độc lập: `DatabaseCipher`, `DatabaseKeyRing`, AES-256-GCM/AAD, HMAC riêng, envelope có phiên bản, nạp khóa tường minh; 10 unit test đạt. Chưa kích hoạt bean hoặc mã hóa cột SQL.
- [ ] Hoàn thành D2–D5 trên DB thử.
- [ ] Có kết quả M0 native và tiếp tục nhánh thẻ.
- [ ] Hoàn thành D6 và báo cáo rõ phần đã/chưa nghiệm thu.

Tham chiếu: [OWASP Cryptographic Storage](https://cheatsheetseries.owasp.org/cheatsheets/Cryptographic_Storage_Cheat_Sheet.html), [JCA Cipher Java 21](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/javax/crypto/Cipher.html). Mật mã trên thẻ và server có bộ thuật toán riêng theo khả năng nền tảng; không bắt buộc dùng cùng một chế độ AES ở hai nơi.
