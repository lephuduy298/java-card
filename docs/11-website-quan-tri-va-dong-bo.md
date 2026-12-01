# Kế hoạch mở rộng website quản trị và database trung tâm

## Trạng thái và phạm vi

Đây là thiết kế đích đưa vào phạm vi theo yêu cầu người dùng ngày 29/11/2026. Hiện có applet/JavaFX G1 và bước 3 nền backend/Angular/MySQL: migration, session/CSRF/RBAC, overview và tài khoản chỉ đọc. Cập nhật01/12: đã chuyển chuẩn bị hồ sơ/ảnh lên web, JavaFX nhận phiếu và PIN theo [tài liệu21](21-phieu-tren-web-va-quay-javafx.md), ảnh tạm xóa khỏi bảng tác nghiệp sau confirm. Cập nhật 30/11: registry phát hành, credential terminal, journal và confirm đã triển khai ở tài liệu 15/16; giao dịch tiền/vé/outbox đầy đủ chưa có. Xem [cách chạy](12-chay-backend-va-website.md) và [bằng chứng nền](13-ket-qua-nen-backend-va-website.md). Người dùng xác nhận luồng thẻ G1 kết nối/PIN/hồ sơ thành công, chưa đủ G1-01..09.

Giữ bốn giai đoạn Java Card, bổ sung các mốc web W0..W3 gắn vào giai đoạn 2..4. Không thay thế yêu cầu AES, PIN và chữ ký bằng đăng nhập web. Website dành cho nhân viên quản trị; cổng hành khách, thanh toán ngân hàng, nạp tiền trực tiếp từ web và vận hành nhiều máy thực tế chưa thuộc bản đầu.

## Kiến trúc đề xuất

```mermaid
flowchart LR
    WEB[Website quản trị] --> API[Backend REST API]
    API --> DB[(MySQL)]
    FX[JavaFX tại quầy hoặc trạm] --> API
    FX --> LOCAL[(SQLite outbox)]
    FX --> PCSC[Đầu đọc PC/SC ảo]
    PCSC --> CARD[Applet trong JCIDE]
```

Theo yêu cầu người dùng, backend dùng Java, frontend Angular/TypeScript và MySQL. Nền hiện khóa Spring Boot 3.5.16/JDK 21, Angular 21.2.26 với CLI/build 21.2.31, TypeScript 5.9.3, Node 22.16 và MySQL 9.1 cục bộ. Có script tạo instance riêng, migration identity và tài khoản admin bootstrap; không cần Docker. SQLite journal phát hành đã có; outbox tiền/vé vẫn là công việc W1 tiếp theo. W0 còn cần chốt hợp đồng nghiệp vụ, credential/scope terminal và cấu hình server khi triển khai. Demo chạy một máy, chưa hosting/public Internet; giới hạn Flyway/MySQL trong tài liệu 12/13.

Các thư mục dự kiến bổ sung: `backend/`, `admin-web/`, `infra/`, `api/` (OpenAPI và ví dụ đã loại dữ liệu nhạy cảm). Desktop thêm `application`, `sync`, `persistence`, `api`; applet không phụ thuộc HTTP, JDBC, MySQL hoặc frontend. Trình duyệt không truy cập trực tiếp PC/SC; JavaFX vẫn là chương trình duy nhất giao tiếp thẻ trong bản đầu.

Lựa chọn chạy cập nhật 30/11/2026: Run/Debug Java và Angular từ IDE, dùng MySQL hiện có 3306; xem [tài liệu 14](14-chay-bang-ide-va-mysql-3306.md). Script/instance riêng 3307 chỉ là tùy chọn kiểm thử, không cần chuyển cổng hoặc cài lại MySQL hệ thống. Dữ liệu giữa hai instance không tự đồng bộ.

## Nguồn dữ liệu và quyền thay đổi

| Dữ liệu | Nơi quyết định | Database/web có thể làm gì |
| --- | --- | --- |
| PIN, lượt thử, khóa do sai PIN | OwnerPIN trên thẻ | Backend không lưu PIN/hash PIN hoặc mở khóa; browser có thể nhận PIN khi phát hành và chuyển trực tiếp tới bridge local theo tài liệu23; server chỉ giữ trạng thái quan sát |
| Số dư và vé | Thẻ | Lưu snapshot quan sát, counter, thời điểm và mức xác minh; không có API SET_BALANCE |
| Hồ sơ trên thẻ | Thẻ, cập nhật tại quầy/chủ thẻ có quyền | Giữ bản sao tối thiểu phục vụ quản lý; sửa trên web tạo yêu cầu chờ thực hiện khi có thẻ |
| Danh sách thẻ, người dùng web, thiết bị, trạng thái quản lý | Backend | CRUD có phân quyền/audit, dữ liệu thẻ quản lý không đồng nghĩa trạng thái applet |
| Giao dịch đã tiếp nhận và audit | Backend | Lưu dài hạn, chống trùng, thống kê; không sửa/xóa lịch sử đã xác nhận |
| Giá và gói vé | Phiên bản có hiệu lực đã được cấp vào thẻ | Website lưu danh mục/phiên bản; bản đầu chỉ đọc bộ giá demo, không sửa giá trực tiếp áp vào thẻ |
| Bản ghi chờ gửi/đối chiếu | SQLite tại desktop | Giữ qua restart đến khi server xác nhận; không dùng để quyết định số dư |

Web luôn ghi rõ “Số dư/vé ghi nhận gần nhất”, `observedAt`, `syncedAt`, `counter`, phiên bản dữ liệu và mức xác minh. Không hứa số liệu thời gian thực hoặc tổng số dư hiện tại của mọi thẻ. Mã thẻ nghiệp vụ cố định sau phát hành; dùng cardHandle ngẫu nhiên 16 byte làm định danh kỹ thuật. Xóa/cài lại simulator là vòng đời mới với handle mới, không tái dùng handle/counter cũ.

PIN khóa và thẻ báo mất là hai trạng thái độc lập. MVP có `managementStatus = ACTIVE / SUSPENDED / LOST / RETIRED`; trạng thái applet và trạng thái phát hành lưu riêng. Đánh dấu LOST/SUSPENDED trên web làm backend từ chối cấp yêu cầu nghiệp vụ mới cho JavaFX tuân thủ chính sách, không thay đổi EEPROM hoặc mở/khóa OwnerPIN từ xa. Yêu cầu đã được cấp có thể đang thực thi; không cam kết thu hồi tức thời. Chặn trực tiếp tại thẻ cần giao thức bảo trì có xác thực bổ sung, ngoài MVP. Không xóa cứng thẻ đã có giao dịch.

## Danh sách chức năng website

| Mức | Chức năng | Phạm vi cụ thể |
| --- | --- | --- |
| MVP W0 | Đăng nhập, đăng xuất, phân quyền | ADMIN, OPERATOR, AUDITOR; kiểm quyền tại API, không chỉ ẩn nút |
| MVP W1 | Danh sách thẻ | Phân trang; tìm mã/tên theo quyền; lọc trạng thái, đối tượng, ngày phát hành, lần đồng bộ |
| MVP W1 | Chi tiết thẻ | Hồ sơ quản lý tối thiểu, trạng thái phát hành/quản lý/PIN quan sát, số dư/vé snapshot, thiết bị ghi nhận |
| MVP W1 | Theo dõi phát hành | Phiếu đang phát hành, thành công, cần đối chiếu; tạo yêu cầu để quầy thực hiện, không tự cài applet từ browser |
| MVP W1 | Danh sách và chi tiết giao dịch | Lọc thời gian, thẻ, quầy/trạm, loại nghiệp vụ, kết quả; mã giao dịch, counter và mức xác minh |
| MVP W1 | Dashboard cơ bản | Thẻ đã xác nhận phát hành, tiền nạp đã xác nhận, cước ví đã trừ, lượt đi theo B01/M01 và phương thức ví/vé tháng |
| MVP W2 | Trung tâm đồng bộ/đối chiếu | PENDING/UNKNOWN, trễ đồng bộ, xung đột digest/counter, thiếu kết quả; thao tác yêu cầu quầy tra cứu |
| MVP W2 | Yêu cầu sửa hồ sơ | Nội dung dự kiến, phiên bản gốc và tiến độ; hoàn tất khi quầy thực hiện trên thẻ và đồng bộ kết quả |
| MVP W2 | Báo mất/tạm ngưng/ngừng sử dụng | Đổi trạng thái quản lý có lý do và audit; không gọi đây là khóa PIN hoặc khóa vật lý từ xa |
| MVP W2 | Tài khoản và thiết bị | ADMIN quản lý nhân viên/role; registry terminalId, vai trò, quầy/trạm, trạng thái và lần liên lạc cuối |
| MVP W2 | Nhật ký quản trị | Ai, khi nào, thao tác, đối tượng, lý do và thay đổi đã che dữ liệu nhạy cảm |
| MVP W2 | Danh mục demo | Xem tuyến, trạm, ưu tiên, giá/gói vé có phiên bản; không cho nhập cước tùy ý để gửi xuống thẻ |
| MVP W2 | Xuất CSV | Theo bộ lọc và quyền; chống CSV formula injection, giới hạn phạm vi, audit lần xuất |
| W3 | Kiểm tra chứng cứ | Hiển thị biên nhận đã/chưa xác minh, khóa thẻ được pin qua phát hành tin cậy, cảnh báo chữ ký/counter lỗi |
| Sau MVP | Quản lý phiên bản giá có hiệu lực | Soạn/duyệt/phân phối cấu hình và xác nhận thẻ/thiết bị đã nhận; cần APDU bảo trì riêng |
| Sau MVP | Nghiệp vụ nâng cao | Cổng hành khách, hoàn tiền, cấp lại/chuyển số dư, đồng bộ nhiều máy và đi lại offline có chính sách thu hồi |

Tiền nạp là dòng tiền nạp ví, không cộng chung với doanh thu cước. Phí gia hạn mô phỏng chỉ báo cáo riêng khi đã chốt giá và có sự kiện thu phí tương ứng; không suy diễn từ thay đổi số dư. Chỉ tổng hợp SUCCESS đủ điều kiện, phân loại mức xác minh; PENDING/UNKNOWN/REJECTED và bản ghi gửi lặp không cộng vào số tiền. Lượt miễn phí/vé tháng vẫn tính lượt, không tính cước ví. Báo cáo dùng múi giờ Asia/Ho_Chi_Minh và nêu rõ độ phủ dữ liệu đã đồng bộ.

## Phân quyền dự kiến

| Vai trò web | Quyền |
| --- | --- |
| ADMIN | Quản lý tài khoản, thiết bị, trạng thái quản lý thẻ và các chức năng OPERATOR; không được sửa số dư/biên nhận hoặc lưu PIN ở backend; đặt PIN phát hành chỉ qua bridge cục bộ theo tài liệu23 |
| OPERATOR | Tra cứu trong phạm vi được giao, tạo phiếu phát hành/sửa hồ sơ/báo mất, xử lý đối chiếu theo quy trình |
| AUDITOR | Chỉ xem báo cáo, giao dịch, audit; xuất dữ liệu trong phạm vi được cấp; hồ sơ cá nhân được che mặc định |

Danh tính API của JavaFX gắn terminalId và nhân viên đăng nhập; kiểm tra scope, trạng thái thiết bị và đối tượng ở backend. Đây là danh tính đồng bộ HTTP, tách biệt khóa ký APDU của quầy/trạm. Trình duyệt không có quyền gửi terminal events. Chặn tài khoản web không tự thu hồi khóa đã cấp vào thẻ.

## Luồng phát hành và đồng bộ

### Phát hành

1. Nhân viên chuẩn bị hồ sơ/ảnh và tạo phiếu phát hành trên website, sau đó đăng nhập JavaFX cùng tài khoản để nhận phiếu; backend cấp mã thẻ duy nhất và issuanceId, giữ trạng thái ISSUING. cardHandle được tạo bằng nguồn ngẫu nhiên phù hợp, không suy từ tên/PIN.
2. Ghi local journal bền vững (ID, digest, tiến độ; không PIN), rồi gửi INITIALIZE_CARD vào thẻ UNINITIALIZED. PIN do chủ thẻ nhập cục bộ, không đi qua HTTP.
3. Đọc lại định danh/phiên bản cần thiết sau khởi tạo; ghi kết quả vào outbox và đồng bộ backend. Chỉ chuyển bản ghi trung tâm sang CONFIRMED khi có kết quả phù hợp; giai đoạn 2 là bằng chứng terminal báo cáo, giai đoạn 4 bổ sung chứng cứ được xác minh.
4. Mất phản hồi: giữ ISSUING/UNKNOWN và đối chiếu đúng thẻ; không phát hành lại tự động, không coi phiếu server là thẻ đã hoạt động. Cài lại thẻ thử phải cấp handle mới, bản cũ giữ lịch sử.

Không có transaction nguyên tử chung giữa database và thẻ; cấp mã trên server chỉ là đặt trước. Phải thử lỗi ở từng khoảng giữa hai hệ thống.

### Nạp tiền, gia hạn, qua trạm và cập nhật hồ sơ

1. MVP yêu cầu backend truy cập được trước mỗi thao tác làm thay đổi thẻ, kể cả qua trạm. Backend kiểm tra nhân viên/thiết bị, managementStatus, phiên bản và cấp/ghi intent với operationId, cardHandle, digest nghiệp vụ; chưa đánh dấu thành công.
2. Desktop ghi PENDING và ý định đã được chấp nhận vào SQLite trước APDU. Nếu không ghi local journal được hoặc không có xác nhận online rõ ràng, không gửi nghiệp vụ xuống thẻ. Tạo transactionId trước cho nghiệp vụ tiền/vé; giữ nguyên mã khi đối chiếu.
3. Chủ thẻ nhập PIN mới; thẻ kiểm tra quyền và thực hiện. Không coi intent HTTP là quyền bỏ qua kiểm tra applet. Ở giai đoạn 4 vẫn cần envelope ký bởi thiết bị cùng PIN/challenge.
4. Sau phản hồi, local journal/outbox lưu kết quả và chứng cứ đã cho phép lưu. SQLite ghi bền vững trước khi báo đồng bộ xong; retry chỉ gửi sự kiện HTTP, tuyệt đối không replay APDU tài chính.
5. Backend tiếp nhận idempotent. Cùng (cardHandle, transactionId) và cùng digest trả bản cũ; khác digest cách ly xung đột, không ghi đè. Chỉ cập nhật snapshot từ kết quả hợp lệ có counter/phiên bản mới hơn. Bản ghi về muộn được giữ trong lịch sử, không kéo snapshot về quá khứ.
6. Mất phản hồi APDU hoặc crash trước ghi kết quả: giữ UNKNOWN, chặn nghiệp vụ làm thay đổi tiếp theo trên thẻ đó và tra GET_TRANSACTION_RESULT khi xác thực lại. Nếu kết quả không còn trên thẻ, yêu cầu đối chiếu, không suy thành REJECTED, không tự tạo giao dịch thay thế.
7. Mất mạng sau commit: báo “thẻ đã xử lý, chờ đồng bộ” nếu đã có kết quả; giữ outbox qua restart. Ngừng cấp nghiệp vụ mới khi backend không truy cập được. Đồng bộ lại chỉ xác nhận dữ liệu trung tâm, không thực hiện lại trên thẻ.

Cập nhật hồ sơ dùng operationId, profileVersion và digest; snapshot không được giả định dùng counter tài chính. Khi lệnh hồ sơ chưa có API tra kết quả riêng, đối chiếu phiên bản/digest dữ liệu đã commit trước khi hoàn tất phiếu. Một JavaFX chỉ có một nghiệp vụ thẻ đang chờ. Backend cấp ID/intent không tạo bảo đảm khóa thẻ với thiết bị độc lập; applet vẫn kiểm tra counter/version/chữ ký.

Retry có backoff, giới hạn batch, ACK từng sự kiện; không xóa local entry trước ACK. Trạng thái thực thi `PENDING/SUCCESS/REJECTED/UNKNOWN`, trạng thái gửi `QUEUED/ACKED/CONFLICT` và mức chứng cứ `TERMINAL_REPORTED/RECEIPT_VERIFIED/INVALID` là các chiều riêng. HTTP 200 không chứng minh giao dịch thẻ thành công. Chỉ server thực hiện chuyển sang RECEIPT_VERIFIED sau kiểm tra bằng khóa đã được tin cậy.

## Mô hình database dự kiến

| Bảng | Nội dung chính và ràng buộc |
| --- | --- |
| users, roles, user_roles | Nhân viên, password hash phù hợp, phạm vi quyền; không có PIN thẻ |
| terminals | terminalId duy nhất, quầy/trạm, vai trò và trạng thái API; không giữ private key thiết bị |
| cards | cardHandle duy nhất, cardCode duy nhất, issuanceId, trạng thái phát hành/quản lý, snapshot/counter và mốc đồng bộ |
| card_profiles | Bản sao tối thiểu được cho phép, profileVersion, quan sát lúc nào; không chứa ảnh; ảnh tạm gắn phiếu upload có chủ đích, không tự sao ảnh đọc từ thẻ |
| issuance_requests, profile_change_requests | Phiếu, actor, phiên bản gốc, tiến độ và lý do lỗi; không PIN |
| operations, transactions | Intent và kết quả; unique (cardHandle, transactionId), digest canonical, counter, amount nguyên đồng, loại/trạng thái/chứng cứ |
| sync_events | eventId duy nhất, schemaVersion, terminal xác thực, payloadDigest, kết quả ACK/xung đột và thời điểm nhận |
| card_snapshots | Giá trị quan sát theo counter/version và provenance; không cho admin sửa tay |
| routes, stations, fare_versions, pass_products | Danh mục có phiên bản, ngày hiệu lực, phí gia hạn cần chốt |
| audit_logs | Nhật ký append-only tại API; log đã che dữ liệu nhạy cảm |

Số tiền API/database là số nguyên đồng không âm với giới hạn nghiệp vụ; thời gian lưu UTC, tách occurredAt từ thiết bị với receivedAt của server. Khóa ngoại và migration có phiên bản, index theo ngày/thẻ/terminal/trạng thái. Counter thành công tiền/vé phải duy nhất trên cardHandle khi có kết quả đã xác nhận; sự kiện từ chối không chiếm counter thành công. Backend không tin digest hoặc receiptValid do client khai báo; tự tính từ encoding chuẩn, phân biệt digest yêu cầu APDU với digest sự kiện HTTP.

## Hợp đồng HTTP dự kiến

Bảng dưới là nhóm API đích. Auth/me đã triển khai trong [OpenAPI foundation](../api/foundation.openapi.yaml), kèm health/system status và GET admin/users chỉ đọc. API cards và terminal/issuances hiện có tại [OpenAPI issuance](../api/issuance.openapi.yaml); transactions/operation-intents/sync-events đầy đủ vẫn chưa triển khai.

| Nhóm | Ví dụ endpoint và hành vi |
| --- | --- |
| Phiên web | `POST /api/v1/auth/login`, `/logout`, `GET /api/v1/me` |
| Quản trị | `GET /api/v1/cards`, `/cards/{id}`, `/transactions`, `/reports/summary`, `/audit-logs` |
| Phiếu | `POST /api/v1/issuance-requests`, `/cards/{id}/profile-change-requests` |
| Trạng thái quản lý | `PATCH /api/v1/cards/{id}/management-status`, lý do và version bắt buộc |
| Desktop | `POST /api/v1/terminal/operation-intents`, `/terminal/sync-events`; xác thực terminal/nhân viên và idempotency |
| Quản lý nhân sự/thiết bị | `/api/v1/users`, `/terminals` với RBAC và audit |

API phân trang có giới hạn, lọc ngày có timezone, mã lỗi có cấu trúc. Terminal identity lấy từ credential đã xác thực, không tin terminalId trong body. Event tối thiểu gồm schemaVersion, eventId, cardHandle, operationId/transactionId, loại, digest, counter/version nếu có, kết quả, occurredAt; snapshot và biên nhận theo allowlist. Không có PIN, khóa, buffer giải mã hoặc dump APDU nguyên gói. Bản ghi thẻ chỉ đăng ký qua quy trình phát hành/đối chiếu tin cậy, không tự tạo từ một sync event tùy ý.

## Bảo mật và dữ liệu cá nhân

Đăng nhập web dùng session cookie HttpOnly, SameSite phù hợp, CSRF cho thao tác ghi; Secure cookie/HTTPS khi triển khai ngoài localhost. Desktop dùng credential riêng được cấp, không hardcode secret hoặc tái dùng cookie browser; cơ chế cấp/lưu/thu hồi phải chốt ở W0. Kiểm tra RBAC, scope tài nguyên, rate limit login, validation và audit tại API. CORS giới hạn origin khi cần; CORS không thay xác thực. Secret nằm ngoài repository; backend/frontend không chứa khóa riêng của thẻ/terminal.

Mã hóa AES trên thẻ không tự mã hóa database. Chỉ sao các trường hồ sơ cần thiết với quyền xem rõ ràng; không tự upload ảnh hoặc hồ sơ khi READ_PROFILE. Bảo vệ DB/backup, quyền tài khoản DB, cấu hình log và thời hạn lưu phải được chốt trước W1. Bản demo chỉ dùng hồ sơ giả. Raw plaintext trên thẻ vẫn phải loại bỏ ở giai đoạn 3; bản sao hồ sơ có chủ đích trên server được quản trị riêng, không dùng PIN làm khóa DB. Không hứa web kiểm tra PIN hoặc giải mã thẻ khi chủ thẻ vắng mặt.

## Kế hoạch và điều kiện bàn giao

| Mốc | Thứ tự/phụ thuộc | Sản phẩm và tiêu chí |
| --- | --- | --- |
| W0 — Thiết kế và nền | Trước khi viết nghiệp vụ G2 | Chốt stack/phiên bản, ERD/OpenAPI, quyền, online policy, credential, snapshot/digest; backend+DB migration+đăng nhập, web khung; chưa ghi thẻ |
| W1 — Phát hành và quan sát | Cùng G2 phát hành/hồ sơ/tiền/vé | JavaFX API client, SQLite journal/outbox, phát hành đối chiếu được; web danh sách/chi tiết/giao dịch/dashboard cơ bản có nhãn dữ liệu cũ |
| W2 — Quản trị và phục hồi | Hoàn tất G2, trước nghiệm thu G2 mở rộng | Phiếu sửa, trạng thái quản lý, tài khoản/thiết bị/audit/CSV, retry/conflict/restart; toàn luồng thẻ → JavaFX → DB → web đạt |
| W3 — Bảo vệ chứng cứ | Cùng G3 và G4 | Quyền dữ liệu server/backup ở G3; verify receipt và phân loại báo cáo ở G4; credential/role không bỏ qua chữ ký thẻ |

Ước lượng bổ sung ban đầu: W0 2–3 ngày, W1 4–6, W2 3–4, W3 2–3, tổng 11–16 ngày làm việc; cộng với ước lượng 37–51 ngày của lộ trình cũ thành khoảng 48–67 ngày. Đây là phần công việc tăng thêm, không cộng các mốc này lần nữa vào G2/G3/G4. Cần điều chỉnh sau W0 theo mức giao diện và môi trường thật; chưa cam kết ngày hoàn tất.

Trước triển khai cần giữ bản G1 chạy được và ghi đường dẫn source thực tế của project JCIDE để tránh nạp bản applet cũ. Chốt thêm giá vé tháng, danh mục trạm và giới hạn ảnh sau phép thử bộ nhớ. Chưa cần cài server public hoặc mua dịch vụ; việc cài DB/công cụ frontend thuộc bước triển khai W0 sau kế hoạch này.

## Nghiệm thu phần mở rộng

- [ ] WEB-01: đăng nhập, logout, hết phiên; truy cập API sai role/đối tượng bị chặn kể cả gọi trực tiếp.
- [ ] WEB-02: phát hành thành công xuất hiện một bản ghi thẻ; mất mạng giữa INITIALIZE và ACK giữ trạng thái cần đối chiếu, không cài/phát hành lặp.
- [ ] WEB-03: thẻ nạp/đi/gia hạn thành công cập nhật lịch sử/snapshot và dashboard đúng; không tính trùng và không gộp tiền nạp với cước.
- [ ] WEB-04: sync event lặp cùng digest trả ACK cũ; khác digest/counter xung đột bị cách ly; credential khác không mạo danh terminal được.
- [ ] WEB-05: sự kiện cũ đến sau không rollback snapshot; UNKNOWN/REJECTED không thành SUCCESS chỉ vì HTTP thành công.
- [ ] WEB-06: tắt mạng/backend trước intent không thay đổi thẻ; mất mạng sau commit và restart desktop vẫn còn outbox, gửi lại HTTP không gửi lại APDU.
- [ ] WEB-07: phiếu sửa/báo mất trên web hiển thị đúng trạng thái pending/management; không tự đổi PIN/số dư/hồ sơ trong EEPROM.
- [ ] WEB-08: lọc/phân trang/CSV đúng scope, timezone và dữ liệu đầu vào; dữ liệu cá nhân bị che theo quyền.
- [ ] WEB-09: giai đoạn 4 biên nhận giả, digest sửa, khóa chưa pin không được đánh dấu verified hoặc tính vào nhóm báo cáo verified.
- [ ] WEB-10: restart backend/DB giữ dữ liệu, thử backup/restore và migration; không có PIN/private key/dump nhạy cảm trong DB/outbox/log/CSV.

Bàn giao đích gồm mã bốn thành phần, migration/seed giả, cấu hình không secret, OpenAPI và hướng dẫn khởi động đầy đủ. WEB-01 đã kiểm tra phần nền login/logout/RBAC/CSRF/khôi phục phiên; chưa thử chờ hết timeout 30 phút hoặc scope đối tượng nghiệp vụ G2. WEB-10 mới kiểm tra migration/restart phần nền, chưa backup/restore hay outbox. Không đánh dấu toàn bộ WEB-01..10 hoàn tất; kết quả cụ thể tại tài liệu 13.
