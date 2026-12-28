# Kết quả tích hợp mã hóa MySQL theo kế hoạch 54

Ngày kiểm tra: 25/12/2026. Chưa nghiệm thu hoàn tất toàn bộ mã hóa thẻ/MySQL: nhánh MySQL đã được tích hợp và kiểm thử; applet chưa có gói K/PIN và mã hóa persistent. Provider/KDF/transient/OwnerPIN native đã đạt, tối ưu RAM OAEP 44 → 300 byte đã hoàn tất; xem [báo cáo 56](56-ket-qua-native-va-toi-uu-ram-oaep.md). Còn phải chốt thiết kế/ngân sách RAM cho bản mã hóa cuối. Không migration DB cũ, không cài/reset thẻ hoặc phiên JCIDE hiện tại.

## Phần đã triển khai

- Profile `encrypted`: nạp key ring bắt buộc, AES-256-GCM, AAD theo bảng/row/trường; từ chối bản rõ và envelope sai, không tự tạo khóa khi startup.
- Schema mới V27/V28: cột text/blob chứa envelope, chỉ mục HMAC riêng. Guard từ chối schema ngoài allowlist hoặc schema có dữ liệu nhưng thiếu marker mã hóa.
- Tích hợp phát hành, hồ sơ/ảnh, tài khoản/kích hoạt/đổi SĐT, ví/vé, receipt/proof, payload/result USER, thông báo, audit và lý do quản lý/đối chiếu.
- Actor nội bộ dùng token HMAC của login; trả login/display name đã giải mã cho phiên được phép. Desktop dùng `actorId` cho ownership/journal. Token nội bộ không được dùng như tên đăng nhập từ ngoài.
- Quyền/owner được kiểm tra trước giải mã trong các nhánh chi tiết/retry/claim; giữ kiểm tra nội dung UUID. Các bản sao hồ sơ/ảnh được mã hóa lại theo AAD của đích.
- Tra chính xác SĐT/mã thẻ bằng HMAC. Tìm tên tiếng Việt/mã gần đúng lọc trước phân trang; báo cáo/CSV tính bằng giá trị giải mã sau scope, không SUM ciphertext. Nhánh cấp lại grant PASS so sánh fee/ngày đã giải mã. Lịch sử vé còn chờ xác nhận dùng AAD của fee khi hiển thị báo giá thay cho charge chưa có.

Profile mặc định vẫn dùng schema cũ để giữ môi trường hiện có. Việc có mã nguồn mới **không làm database đang dùng tự trở thành database mã hóa**.

## Bản đồ dữ liệu/AAD

Tên cột dưới đây là tên trường AAD. Text dùng `tdb1:`; byte array dùng header `TDBC`. NULL vẫn là NULL.

| Bảng | Row ID trong AAD | Trường mã hóa |
| --- | --- | --- |
| card_issuances | card_handle | full_name, birth_date, priority_code, phone_number, card_code_value, account_error, credit_key_envelope (bytes) |
| card_profiles | card_handle | full_name, birth_date, priority_code, phone_number |
| card_operations | UUID id | full_name, birth_date, priority_code, phone_number, authorization_body/card_proof (bytes) |
| issuance_request_photos | issuance_id | content (bytes) |
| operation_request_photos | operation_id | content (bytes) |
| card_photos | card_handle | content (bytes) |
| users | id dạng chuỗi thập phân | login_value, display_name, phone_number |
| account_enrollments | UUID id | challenge (bytes) |
| account_phone_changes | UUID id | old_phone, new_phone, reason |
| card_wallets | card_handle | balance, pass_scope, pass_start, pass_end, pass_bookings |
| top_up_intents | UUID id | amount, balance_before, balance_after, authorization_body/card_proof (bytes) |
| travel_intents | UUID id | balance_before, fee, predicted_charge/balance/pass_scope/pass_start/pass_end/pass_bookings/reason, balance_after, charge, pass_scope/start/end/bookings, requested_start, pricing_quote, reason, authorization_body/card_proof (bytes) |
| customer_card_requests | UUID id | payload, result |
| card_usage_events | request_id | amount, balance_after, reason |
| audit_logs | id dạng chuỗi thập phân | reason |
| card_management | card_handle | reason |
| reconciliation_requests | UUID id | reason |

Miền HMAC: `phone`, `login`, `card_code`. Cột `users.username` giữ token login; `account_phone_claims.phone_number` giữ token phone; `card_issuances.card_code` giữ token card_code. `phone_lookup`/`new_phone_lookup` giữ token phone. Khóa lookup phải được giữ ổn định khi đổi active data key.

Metadata được giữ rõ: UUID/card_handle/user ID, token actor/lookup, liên kết/owner/terminal/role, trạng thái/kết quả nghiệp vụ, kind/route/station, counter/revision/protocol/feature/payment flags, thời điểm tạo/xác nhận/quan sát và ngày đi, độ dài/digest/idempotency hash, giá công khai và bộ đếm cấp mã. Hash mật khẩu vẫn là BCrypt; hash mã kích hoạt/khôi phục và credential thiết bị vẫn là hash. Các trường này không được tuyên bố là đã mã hóa. Journal/cache/backup/đường truyền vẫn ngoài đợt này.

## Môi trường và lệnh kiểm thử

MySQL 9.1 riêng: `127.0.0.1:3311/transport_crypto_test`, data dir `.local/plan54/mysql/data`. Backend harness `18194`, bridge `18766`. Script kiểm tra datadir trước provisioning; không dùng các schema/cổng cũ.

```powershell
./tools/prepare-encrypted-demo.ps1
./tools/test-encrypted-mysql.ps1
./tools/test-encrypted-end-to-end.ps1
```

Chạy hai suite MySQL/hành trình tuần tự vì cùng schema thử. Suite hành trình tạo fixture riêng, dọn theo ID/handle đã tạo và dùng applet nguồn dưới Java Card API doubles. Nó không kết nối PC/SC. Tùy chọn `-SkipWebSmoke` bỏ build/browser khi chỉ cần chẩn đoán đường API; không dùng tùy chọn đó để tuyên bố UI đã đạt.

Các lệnh hồi quy đã chạy:

```powershell
./tools/test-encrypted-mysql.ps1 -Tests '*Test,!*IntegrationTest'
./tools/desktop.ps1 test
./tools/test-applet.ps1
./tools/web.ps1 build
./tools/android.ps1 test
```

| Bộ kiểm tra | Kết quả/bằng chứng |
| --- | --- |
| Backend + MySQL mã hóa | 89 bài: 21 integration trên MySQL thật + 68 unit (gồm 18 crypto/config/photo adapter), 0 fail/error/skip (`.local/plan54/backend-verified.log`) |
| Desktop | 159 bài, 0 fail/error/skip (`desktop-regression.log`) |
| Applet nguồn | Các nhóm của `test-applet.ps1` đạt (`applet-source-regression.log`); không phải chứng cứ EEPROM/transaction native |
| Web build | Thành công (`web-build.log`) |
| Android | Gradle unit/lint thành công (`android-regression.log`); unit task UP-TO-DATE, không chạy instrumentation trên thiết bị |
| Hành trình API/bridge/source | Đạt (`end-to-end-verified.log`); xem oracle bên dưới |
| Web ADMIN/USER trên backend mã hóa | 2 bài Playwright đạt (`end-to-end-verified.log`): ADMIN tìm thẻ/xem hồ sơ/ảnh/báo cáo/logout; USER xem thẻ/số dư/lịch sử và bị từ chối API ADMIN. Không mock API |

Oracle hành trình độc lập: nạp 500.000 + 100.000; mua hai BUS30 bằng ví, mỗi lần 200.000; một lần ALL30 thiếu tiền bị từ chối; bus được vé bao phủ không trừ ví; metro không đồng ý trả ví bị từ chối; ba lần metro trả ví 15.000/lần. Số dư cuối 155.000; tổng tiền nạp 600.000, phí vé thành công 400.000, cước ví 45.000. Có mất phản hồi credit/pass/trip/profile sau commit, mất ACK HTTP trip và mở lại journal; theo dõi lệnh ghi để chứng minh không gửi lại thao tác tài chính. Sửa hồ sơ/ảnh, reset về PIN thử mặc định rồi đổi PIN mới giữ số dư và dữ liệu. Các ca PIN này chỉ kiểm tra nghiệp vụ nguồn, **chưa kiểm tra gói K hoặc mã hóa thẻ**.

## Đối chiếu ma trận kế hoạch 54

ĐẠT chỉ áp dụng môi trường ghi bên cạnh; MỘT PHẦN chưa đủ để nghiệm thu toàn bộ ID. Không quy đổi số bài JUnit thành 70/70 ca kế hoạch.

| ID | Mức bằng chứng hiện tại / phần còn thiếu |
| --- | --- |
| ENV-01 | ĐẠT schema MySQL mới, tạo fixture bằng service/API |
| ENV-02 | ĐẠT guard unit + script allowlist/datadir; không thử ghi vào DB cũ |
| ENV-03 | ĐẠT unit thiếu/sai key file và envelope/key ID; không có fallback rõ |
| ENV-04 | MỘT PHẦN: cùng key qua nhiều lần restart harness, unit sai key từ chối; chưa chạy đủ fault startup/đối chiếu trên process riêng |
| ENV-05 | ĐẠT unit active key mới đọc envelope cũ và tách lookup key |
| ENV-06 | MỘT PHẦN: key/state/log thử nằm ignored, lỗi không trả payload; chưa nghiệm thu toàn bộ log/UI/runtime |
| CRY-01, CRY-02, CRY-03, CRY-04 | ĐẠT unit JCA độc lập, nonce, AAD, lỗi định dạng/tag/plaintext |
| CRY-05, CRY-06, CRY-07, CRY-08 | MỘT PHẦN: M0 nguồn đã có; thiếu số liệu provider/KDF/bộ nhớ và lifecycle native, thiếu record store nghiệp vụ |
| DB-01, DB-02, DB-03 | ĐẠT phần MySQL trong integration/hành trình: hồ sơ, sửa, ba kho ảnh |
| DB-04 | MỘT PHẦN: photo store/ảnh cũ và lỗi đầu vào có hồi quy; chưa đủ fault upload trên MySQL mới |
| DB-05, DB-06 | MỘT PHẦN: tạo/kích hoạt/login/đổi số/challenge đã thử; chưa đủ khôi phục mật khẩu và mọi phiên bị thu hồi trên UI |
| DB-07, DB-09, DB-10 | ĐẠT các luồng MySQL ví/JSON USER/events/audit/đối chiếu được nêu trong test; còn giới hạn kiểm kê ở DB-12 |
| DB-08 | MỘT PHẦN: ví, kỳ hiện tại/tương lai và proof đã thử; chưa thử đủ tiền mặt trên DB mã hóa |
| DB-11 | MỘT PHẦN: đã thử sai owner/UUID, quyền USER/API, token login và grant; chưa vét toàn bộ endpoint và tổ hợp role/thiết bị |
| DB-12 | MỘT PHẦN: bản đồ trường + rà SQL + assertion envelope tại các fixture; chưa phủ mọi tổ hợp cột nullable/bản sao/lỗi bằng tự động |
| LOOK-01, LOOK-02, LOOK-03 | ĐẠT MySQL: chuẩn hóa, hai claim đồng thời chỉ một chủ, đổi số và vô hiệu login cũ |
| LOOK-04, LOOK-05, LOOK-06 | ĐẠT service: HMAC exact, tìm tên Việt/mã, lọc trước phân trang; browser bổ sung là kiểm tra riêng |
| LOOK-07, LOOK-08, LOOK-09 | MỘT PHẦN: tổng độc lập, REJECTED/UNKNOWN, ranh giới UTC+7, CSV/Unicode; chưa chạy fixture 10.001 dòng cho giới hạn CSV |
| CARD-01 | MỘT PHẦN: probe/provider/KDF/OwnerPIN native và RAM baseline sau tối ưu đã đo; chờ ngân sách/build mã hóa cuối và nghiệm thu gián đoạn |
| CARD-02, CARD-03, CARD-04, CARD-05, CARD-06, CARD-07, CARD-08, CARD-09, CARD-10, CARD-11 | MỘT PHẦN nghiệp vụ applet nguồn; chưa tích hợp/kiểm thử mã hóa persistent, gói K và runtime |
| CARD-12 | CHƯA ĐẠT: applet nghiệp vụ hiện chưa mã hóa persistent theo thiết kế K |
| REC-01, REC-02 | MỘT PHẦN: hồi quy desktop/bridge hiện có; cần ma trận fault riêng trên build mã hóa cuối |
| REC-03, REC-04 | ĐẠT đường nguồn + DB mã hóa cho các điểm ngắt đã nêu; cần nghiệm thu native tương ứng |
| REC-05 | MỘT PHẦN: đóng/mở lại journal và HTTP-only recovery; chưa kill/restart cả backend/desktop giữa mọi mốc |
| REC-06, REC-07, REC-08 | CHỜ record store/gói K và transaction native; source doubles không chứng minh rollback |
| REC-09 | MỘT PHẦN: UUID lặp/khác nội dung/owner và claim SĐT; chưa cạnh tranh mọi loại giao dịch |
| REC-10 | MỘT PHẦN: unit sai key/envelope và quyền trước decode; chưa đủ hành trình đối chiếu lỗi từng receipt |
| UI-01, UI-02, UI-03, UI-04 | MỘT PHẦN: API/bridge và hai browser smoke đã đạt; chưa thử mọi tương tác nhập/sửa/mua/retry/CSV trên giao diện |
| UI-05, UI-06 | MỘT PHẦN: desktop unit và service thật qua source applet; chưa chạy lại đầy đủ màn hình JavaFX trên DB mới |
| UI-07 | MỘT PHẦN: Android unit/lint; thiếu instrumentation/emulator kết nối DB mã hóa |
| UI-08 | MỘT PHẦN: quyền USER/other user/grant trong harness, chưa đổi role/link giữa mọi thao tác UI |
| FLOW-01, FLOW-02, FLOW-03, FLOW-04 | MỘT PHẦN: hành trình DB/source ở trên; thiếu Android/JavaFX UI đầy đủ, lưu trữ thẻ mã hóa và native |
| FLOW-05 | CHƯA ĐẠT toàn bộ: chờ P6/P7 và những mục ghi MỘT PHẦN |

## Dùng DB demo mã hóa mới

Không đổi cấu hình mặc định hoặc trỏ DB cũ vào profile mã hóa. Chuẩn bị DB demo mới và khóa riêng bằng hành động tường minh:

```powershell
./tools/prepare-encrypted-demo.ps1 -Environment demo
./tools/new-database-key.ps1 -KeyFile .local/plan54/keys/demo.keys
```

Lệnh cấp khóa từ chối file đã có; thư mục khóa cần ACL vận hành phù hợp. Không dùng key thử trong `backend/target` làm khóa demo bền vững. Khi khởi động backend chọn profile `encrypted`, đặt `CRYPTO_DB_URL` tới `transport_crypto_demo` cổng 3311, `CRYPTO_DB_USERNAME=crypto_app`, `CRYPTO_DB_PASSWORD` lấy từ state provisioning riêng và `CRYPTO_DB_KEY_FILE` trỏ khóa demo vừa tạo. Key ring thiếu sẽ làm startup thất bại. Bootstrap/terminal local bị tắt trong profile; nếu cần tài khoản ADMIN mới, bật bootstrap tường minh với mật khẩu được cấu hình khi khởi tạo DB mới. Không in secret vào log hoặc đưa state/key vào Git.

## Phần cần tiếp tục sau đợt này

1. Đã có log M0 native và tối ưu RAM theo [báo cáo 56](56-ket-qua-native-va-toi-uu-ram-oaep.md); cần chốt số vòng KDF và ngân sách record/key store của bản mã hóa cuối.
2. Chốt với người dùng trước khi sửa tiếp P7: gói K theo PIN + quyền hệ thống, mã hóa record persistent, đổi/reset PIN chỉ bọc lại K.
3. Hoàn tất các dòng MỘT PHẦN/CHỜ trong ma trận trên, đặc biệt fault/restart, JavaFX/Android UI và native. Chỉ sau đó mới đánh dấu toàn bộ kế hoạch 54 hoàn thành.
