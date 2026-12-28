# Kế hoạch tích hợp đầy đủ mã hóa thẻ, MySQL và kiểm thử

Cập nhật nghiệm thu demo: người dùng đã chốt chỉ dùng thẻ mô phỏng JCIDE, không triển khai phần mở rộng thẻ vật lý/mất điện/refresh. P2/P3/P4 nhánh thẻ đã triển khai; xem [kết quả P4](61-ket-qua-p4-ma-hoa-vi-ve-va-bien-nhan-demo.md). Những mục thử nâng cao trong ma trận lịch sử bên dưới không phải điều kiện bổ sung cho phạm vi demo vừa chốt.

## 1. Phạm vi chốt cho lần triển khai tiếp theo

**Kế hoạch đã được cho phép triển khai.** Tiến độ và bằng chứng mới nằm trong [báo cáo 55](55-ket-qua-trien-khai-ma-hoa-mysql.md). Các mục “dự kiến/chưa chạy” bên dưới mô tả thời điểm lập kế hoạch; không thay cho báo cáo thực thi. Phạm vi gồm:

1. Tích hợp mã hóa vào mọi luồng đọc/ghi MySQL thuộc phạm vi hồ sơ, ảnh, SĐT, ví/vé, biên nhận và các bản sao liên quan.
2. Giữ hoạt động đúng các chức năng tra cứu, lọc, phân trang, báo cáo và CSV hiện có sau khi mã hóa.
3. Hoàn tất kiểm tra JCIDE trên môi trường thử riêng, rồi tích hợp K, đổi/reset PIN và mã hóa dữ liệu vào applet nghiệp vụ.
4. Kiểm thử đầy đủ theo các tầng và kịch bản bên dưới, lưu bằng chứng tách biệt theo môi trường.

**Bỏ chuyển dữ liệu DB cũ.** Dùng database mới, thẻ thử mới và dữ liệu giả tạo mới; không có công cụ backfill, dual-read dữ liệu rõ cũ hoặc nhập dữ liệu từ DB đang dùng. Việc tạo schema mới vẫn cần làm, nhưng đó không phải chuyển dữ liệu cũ.

Giữ nguyên phiên JCIDE và database hiện tại. Người dùng đã chọn tự chạy bộ thử native trong môi trường JCIDE thử độc lập. Journal/cache, backup và mã hóa đường truyền để giai đoạn sau như đã chốt; bài test mất phản hồi vẫn phải xác minh cơ chế journal/outbox hiện có hoạt động đúng với dữ liệu đã mã hóa.

## 2. Hiện trạng, không tính nhầm thành kết quả nghiệm thu mới

| Phần đã có | Bằng chứng hiện tại | Còn thiếu |
| --- | --- | --- |
| DatabaseCipher/DatabaseKeyRing | 10 unit test đạt trước lượt lập kế hoạch này | Bean/config, SQL/service/schema, tra cứu/báo cáo và test tích hợp MySQL |
| Bộ thử M0 | 28 kiểm tra nguồn và CAP chẩn đoán build bằng kit 2.2.1 | Provider/thời gian/bộ nhớ/transaction trên JCIDE thật |
| Nghiệp vụ cũ | Bộ test applet nguồn đạt, baseline desktop 159 test đạt trước thay đổi mã hóa | Chạy lại trên phiên bản đã tích hợp mã hóa, gồm backend/web/Android |
| Mô hình PIN/K | Có thiết kế PIN bọc K, gói hệ thống cho luồng không PIN | Tích hợp vào phát hành, read/write, đổi/reset PIN và lifecycle phiên |

Các con số trên là kết quả cũ của lớp nền/baseline. Không dùng chúng để đánh dấu các ca kiểm thử mới trong tài liệu này là PASS.

## 3. Thiết kế phải giữ khi tích hợp

- **Thẻ:** K gồm khóa mã hóa và khóa MAC ngẫu nhiên riêng; PIN bảo vệ gói K. Đổi/reset PIN bọc lại cùng K, không mã hóa lại toàn bộ ảnh/hồ sơ. Gói hệ thống chỉ phục vụ đúng handler không PIN, không tạo phiên PIN khách hàng.
- **MySQL:** AES-256-GCM với key ring riêng của backend, AAD theo bảng/bản ghi/trường; chỉ mục HMAC có khóa riêng cho SĐT/mã thẻ. Không lấy PIN hoặc K của thẻ làm khóa DB.
- **Kiểm tra quyền trước giải mã nghiệp vụ:** truy vấn metadata/owner để kiểm tra scope trước; sau đó mới gọi lớp giải mã cho các trường được phép. Luồng đăng nhập dùng chỉ mục/credential để xác thực, không giải mã hồ sơ của tài khoản trước khi cần thiết và được phép.
- **Không giữ bản rõ bền vững song song:** bao gồm bản sao trong phiếu, ảnh tạm, payload JSON, receipt, thông báo và audit. Các trường kỹ thuật được phép giữ rõ phải có danh sách cụ thể.
- **Không thay đổi nghiệp vụ:** giữ phân quyền ADMIN/USER và vai trò thiết bị hiện có, quy tắc giá/ưu đãi/lịch vé, giới hạn ví, UUID/counter và cơ chế đối chiếu.
- **Không tự thay thuật toán hoặc lưu rõ để vượt lỗi môi trường:** thiếu khóa/thuật toán, tag sai, phiên bản không hỗ trợ phải báo lỗi có kiểm soát và giữ dữ liệu nhất quán.

Chi tiết dữ liệu/thuật toán tham chiếu [kế hoạch 53](53-ke-hoach-ma-hoa-the-va-mysql.md), [kế hoạch applet 51](51-ke-hoach-ma-hoa-du-lieu-tren-the-demo.md) và [định dạng DB](../protocol/database-encryption.md).

## 4. Các mốc triển khai và sản phẩm phải có

| Mốc | Công việc | Điều kiện qua mốc |
| --- | --- | --- |
| P0 — chốt bản đồ dữ liệu | Liệt kê bảng/cột và bản sao nhạy cảm, từng SELECT/INSERT/UPDATE, lookup, phép tổng hợp, DTO, quyền đọc; ghi baseline chức năng | Mỗi trường có storage, AAD, lookup/quyền và test tương ứng; không bỏ sót actor/username dạng SĐT |
| P1 — cấu hình và DB mới | Config/bean key ring, schema mã hóa mới, chỉ mục UNIQUE, tài khoản DB và seed giả; guard tên DB cho script test | DB rỗng khởi tạo được, thiếu khóa không khởi động chế độ mã hóa; không tạo/sửa DB cũ |
| P2 — hồ sơ và ảnh | Tích hợp phát hành/đọc/sửa hồ sơ, SĐT trên phiếu và ba kho ảnh; kiểm tra quyền trước giải mã | API/UI đúng dữ liệu; SQL thô chỉ thấy envelope trong cột thuộc phạm vi, kể cả payload tạm |
| P3 — tài khoản và tra cứu | Users/phone claims/đổi số/challenge, actor nội bộ; lookup HMAC, UNIQUE và khóa cạnh tranh | Đăng nhập, kích hoạt, đổi/khôi phục mật khẩu, đổi SĐT và liên kết thẻ đúng; không sót SĐT rõ trong bản sao |
| P4 — ví/vé/biên nhận và báo cáo | Mã hóa số dư, tiền, kỳ vé, receipt, JSON USER, audit/thông báo; thay phép tính trên bản rõ cũ | Nạp/mua vé/qua trạm/đối chiếu và báo cáo đúng; không giữ cột tiền rõ để duy trì SUM cũ |
| P5 — hoàn tất tính năng tra cứu | Giữ tìm chính xác/gần đúng hiện có, lọc, sắp xếp, phân trang, CSV và scope sau mã hóa | Không mất kết quả do lọc sau phân trang hoặc giới hạn ngầm; tổng/CSV và UI khớp bộ dữ liệu kiểm chứng |
| P6 — xác nhận JCIDE | Chạy probe riêng, đo KDF và bộ nhớ, kiểm tra transient/OwnerPIN transaction, chốt định dạng/chunk | Có log native và thông số đã chốt; build CAP không thay thế kiểm thử runtime |
| P7 — tích hợp mã hóa vào applet | Lớp crypto/key store/record store, phát hành, hồ sơ/ảnh, ví/vé/receipt, đổi/reset PIN, feature/version và lỗi host | Dữ liệu nghiệp vụ bền vững là bản mã; tất cả luồng PIN/không PIN vẫn đúng; giữ hai cây nguồn và build script đồng bộ |
| P8 — nghiệm thu xuyên suốt | Chạy toàn bộ ma trận test, build các ứng dụng, kiểm tra JCIDE thật và lưu báo cáo | Toàn bộ ca bắt buộc có PASS/bằng chứng đúng môi trường; lỗi còn lại và phần chưa chạy được ghi rõ |

P1–P5 có thể thực hiện trên DB mới trong khi P6 chờ phiên thử của người dùng. P7 phụ thuộc kết quả P6; P8 phụ thuộc hoàn tất hai nhánh. Sau mỗi mốc chạy test liên quan, không đợi đến cuối mới kiểm tra hồi quy.

## 5. Môi trường và dữ liệu kiểm chứng

- DB integration mới dự kiến `transport_crypto_test`; DB demo mới dự kiến `transport_crypto_demo`. Tên/URL/cổng thực tế phải được ghi khi chuẩn bị môi trường; các tên này hiện chỉ là dự kiến.
- Script cần allowlist chính xác DB thử; từ chối DB đang dùng và mọi đích không khớp trước khi seed/dọn bảng. Không sửa cấu hình global hoặc dùng schema thật làm test.
- Key ring riêng từng môi trường; test lỗi khóa chỉ đổi file/biến của môi trường thử. Không sửa ACL/xóa khóa đang dùng hoặc tạo khóa thay thế khi không tìm thấy khóa cũ.
- Thẻ JCIDE thử riêng, cardHandle mới, registry mới. Không cài CAP, Stop/Restart hoặc nhập sai PIN trên phiên hiện tại đang cần giữ.
- Tạo dữ liệu qua API/nghiệp vụ sau khi bật chế độ mã hóa: tiếng Việt có dấu, SĐT ở các dạng chuẩn hóa tương đương, ảnh 1 byte dưới ngưỡng/ngưỡng/từ chối vượt ngưỡng, đối tượng ưu tiên, nhiều kỳ vé, tiền mặt/ví, giao dịch thành công/từ chối/chưa rõ.
- Dữ liệu tài chính có sổ kỳ vọng độc lập: số dư đầu + nạp thành công − cước ví thành công − phí vé thanh toán bằng ví. Tiền mặt không trừ ví; vé còn quyền áp dụng có cước ví bằng 0; giao dịch từ chối không tạo doanh thu thành công.
- Lưu oracle theo UUID, dữ liệu trước/sau, charge, counter, kỳ vé và trạng thái. Không lấy chính số tổng từ API đang kiểm thử làm giá trị kỳ vọng.

## 6. Quy trình kiểm thử theo tầng

1. **Tầng mật mã/định dạng:** vector chuẩn, đối chiếu độc lập, giới hạn, sai ngữ cảnh và lifecycle khóa. Kết quả chỉ chứng minh lớp nền.
2. **Tầng backend + MySQL thật:** gọi service/API với key ring thử; đọc SQL thô bằng kết nối kiểm chứng riêng để kiểm tra envelope và các bản sao. Không thay MySQL bằng mock/H2 rồi gọi là nghiệm thu MySQL.
3. **Tầng applet nguồn + desktop:** kiểm tra logic nghiệp vụ, phiên PIN và lỗi có kiểm soát; theo dõi APDU để chứng minh không ghi lần hai. Behavioral doubles không chứng minh mất điện/EEPROM thật.
4. **Tầng UI/API:** web ADMIN/USER, JavaFX quầy/hai trạm, Android; gọi API trực tiếp sai quyền để tránh chỉ kiểm tra nút trên UI.
5. **Tầng JCIDE thật:** thuật toán, bộ nhớ, transient, PIN/transaction, APDU và hành trình trên thẻ thử riêng. Ghi rõ reset, deselect, ngắt phản hồi và dừng tiến trình là các tình huống khác nhau.
6. **Tầng xuyên suốt:** DB mã hóa + backend/bridge/desktop + applet, gồm restart/mất ACK và đối chiếu. Chạy đường nguồn trước, sau đó nghiệm thu native; không gộp hai loại bằng chứng.

## 7. Ma trận 70 ca kiểm thử bắt buộc

Đây là **70 ca dự kiến phải viết/chạy hoặc ánh xạ sang bài test sẵn có**, hiện chưa được coi là đạt. Một test tự động có thể bao phủ nhiều ca, nhưng báo cáo phải chỉ ra rõ từng ID và môi trường.

### A. Môi trường, cấu hình và khóa — 6 ca

| ID | Thao tác | Kết quả cần đạt |
| --- | --- | --- |
| ENV-01 | Tạo DB rỗng đúng allowlist, chạy schema mới, seed qua API | Có đúng schema/chỉ mục; dữ liệu nhạy cảm được mã hóa từ lần ghi đầu |
| ENV-02 | Trỏ script seed/dọn vào DB cũ hoặc tên ngoài allowlist | Bị từ chối trước thay đổi; DB/phiên thẻ hiện tại giữ nguyên |
| ENV-03 | Chạy chế độ mã hóa với khóa thiếu, file sai hoặc key ID không hợp lệ | Khởi động/đọc ghi bị chặn có kiểm soát; không tạo khóa thay thế hoặc ghi rõ |
| ENV-04 | Restart backend với cùng key ring, rồi thử một key ring khác trên DB thử | Cùng khóa đọc đúng; khác khóa bị từ chối, không sửa dữ liệu |
| ENV-05 | Chọn key ID mới để ghi nhưng vẫn giữ khóa đọc cũ | Bản cũ đọc được bằng ID cũ, bản mới dùng ID mới; lookup vẫn nhất quán với khóa chỉ mục đã chốt |
| ENV-06 | Rà cấu hình, log, lỗi, Git và metadata cho phép giữ rõ | Không có PIN/khóa/secret hoặc bản rõ nhạy cảm bị ghi ngoài allowlist; không nhầm hash mật khẩu với ciphertext |

### B. Phép mật mã và định dạng — 8 ca

| ID | Thao tác | Kết quả cần đạt |
| --- | --- | --- |
| CRY-01 | Đối chiếu AES-GCM và envelope DB bằng triển khai JCA độc lập | Đọc/ghi nhị phân, text tiếng Việt, NULL, rỗng và giới hạn đúng |
| CRY-02 | Ghi cùng dữ liệu nhiều lần trong test | Nonce/bản mã mới; giải mã đúng; đây là kiểm tra triển khai, không phải bằng chứng toán học không bao giờ trùng |
| CRY-03 | Đưa bản ghi hợp lệ sang row/table/field khác | AAD không khớp, từ chối trước khi trả bản rõ |
| CRY-04 | Dùng envelope bị cắt ngắn, version/key ID lạ hoặc nội dung/tag không hợp lệ | Lỗi có kiểm soát; không fallback đọc rõ, không lộ một phần payload |
| CRY-05 | Đối chiếu AES-CBC encrypt/decrypt và padding của thẻ | Đúng vector; các độ dài 0/1/15/16/17/127/128/180 và chunk cuối được xử lý đúng |
| CRY-06 | Đối chiếu CMAC với dữ liệu rỗng, đủ block và thiếu block | Đúng vector/triển khai tham chiếu, kiểm tra MAC trước khi dùng bản rõ |
| CRY-07 | Đối chiếu HMAC/PBKDF2 và đo tham số đã chọn trên JCIDE | Kết quả khớp tham chiếu; có số vòng, thời gian và giới hạn bộ nhớ thực tế |
| CRY-08 | Kết thúc phiên, lỗi, deselect và reset trong ngữ cảnh thử | Khóa làm việc/buffer tạm bị xóa theo lifecycle; không xuất K hoặc PIN qua API/log |

### C. Lưu trữ MySQL và quyền — 12 ca

| ID | Thao tác | Kết quả cần đạt |
| --- | --- | --- |
| DB-01 | Phát hành hồ sơ có dấu/ngày sinh/ưu tiên/SĐT/mã thẻ | API được phép đọc đúng; cột thuộc phạm vi chỉ có bản mã |
| DB-02 | Đọc/sửa hồ sơ và xem phiếu phát hành/phiếu cập nhật | Dữ liệu hiện tại và mọi bản sao được bảo vệ, revision/UUID đúng |
| DB-03 | Upload/thay ảnh qua cả ba kho ảnh | Cột content là bản mã; tải về đúng JPEG gốc đã chuẩn hóa |
| DB-04 | Upload ảnh lỗi/hủy/gián đoạn trước confirm | Ảnh hiện tại còn nguyên; ảnh tạm không bị lưu rõ |
| DB-05 | Tạo tài khoản, kích hoạt, đăng nhập, đổi/khôi phục mật khẩu | Luồng đầy đủ hoạt động; mật khẩu vẫn băm, tên/SĐT và bản sao được mã hóa |
| DB-06 | Bổ sung/đổi SĐT và xác nhận ghi thẻ | Số cũ/mới, claim, challenge, username/actor liên quan không sót bản rõ; tài khoản chỉ đổi sau confirm đúng |
| DB-07 | Nạp tiền thành công/từ chối và đọc snapshot/receipt | Tiền/số dư/kết quả được mã hóa; giải mã đúng, không thay ví khi từ chối |
| DB-08 | Mua/gia hạn vé bằng tiền mặt và ví, có kỳ hiện tại/tương lai | Kỳ vé/phí/biên nhận được bảo vệ; quy tắc lịch và thanh toán đúng |
| DB-09 | USER nạp/mua vé và retry JSON yêu cầu/kết quả | Payload/result đều mã hóa; UUID/nội dung bất biến sau restart |
| DB-10 | Tạo sự kiện sử dụng thẻ, audit và yêu cầu đối chiếu | Nội dung nhạy cảm không sót ở thông báo/lý do/chi tiết hoặc actor SĐT |
| DB-11 | Chưa đăng nhập, USER khác, thiết bị/grant sai scope gọi trực tiếp API | Từ chối đúng; kiểm chứng lớp giải mã nghiệp vụ không được gọi trước khi quyền/scope hợp lệ |
| DB-12 | Kiểm tra SQL thô toàn bộ cột/bản sao trong bản đồ dữ liệu | Có envelope hợp lệ; giải mã kiểm chứng đúng; không có cột rõ dự phòng. Quét marker chỉ là kiểm tra hỗ trợ, không thay bản đồ cột |

### D. Tra cứu, báo cáo và đồng thời — 9 ca

| ID | Thao tác | Kết quả cần đạt |
| --- | --- | --- |
| LOOK-01 | Tra/đăng nhập SĐT dạng 0..., +84..., có dấu cách/dấu phân cách hợp lệ | Chuẩn hóa về cùng giá trị và chỉ mục; không tạo tài khoản khác |
| LOOK-02 | Hai yêu cầu đồng thời claim cùng SĐT | UNIQUE/locking còn đúng; không có hai chủ sở hữu hoặc lỗi làm mất claim cũ |
| LOOK-03 | Đổi số rồi tra số cũ/mới, kiểm tra phiên trước đó | Chỉ mục cập nhật nguyên tử, thu hồi phiên đúng; không giữ đường đăng nhập số cũ ngoài chính sách |
| LOOK-04 | Tra mã thẻ chính xác và tìm gần đúng đang có trên UI | Chính xác dùng HMAC; tìm gần đúng vẫn đúng trong scope sau giải mã |
| LOOK-05 | Tìm tên tiếng Việt, khác hoa/thường/cách gõ có dấu theo hành vi đã chốt | Không mất chức năng so với bộ tiêu chí baseline đã ghi; không đổi ngầm thành exact-only |
| LOOK-06 | Lọc/sắp xếp/phân trang nhiều trang có dữ liệu khớp ở cuối tập | Total/items/thứ tự đúng; không lọc sau LIMIT rồi làm thiếu bản ghi |
| LOOK-07 | Tính báo cáo nhiều loại giao dịch, USER và thiết bị khác nhau | Tách tiền nạp/cước/phí vé; loại đúng REJECTED/UNKNOWN/PENDING; không SUM ciphertext |
| LOOK-08 | Lọc khoảng ngày qua ranh giới ngày UTC+7 và kiểm tra scope | Giao dịch thuộc đúng kỳ/quyền; tổng khớp sổ kỳ vọng độc lập |
| LOOK-09 | Xuất CSV với cùng bộ lọc/quyền, Unicode và giới hạn xuất | Dữ liệu/tổng khớp UI, không trùng hoặc thiếu; không có khóa/PIN/envelope nội bộ |

### E. Applet, PIN và nghiệp vụ thẻ — 12 ca

| ID | Thao tác | Kết quả cần đạt |
| --- | --- | --- |
| CARD-01 | Chạy probe, build CAP nghiệp vụ, đo bộ nhớ trên JCIDE thử | Đủ provider/KDF/RNG/RAM/EEPROM/commit buffer; lưu log native đúng phiên bản |
| CARD-02 | Phát hành thẻ mới và đọc lại, thử phát hành lần hai | Hồ sơ/ảnh đúng; một lần phát hành; không có thẻ ACTIVE thiếu gói K/dữ liệu |
| CARD-03 | Đọc/sửa hồ sơ và từng chunk ảnh bằng đường PIN/quản trị hợp lệ | Nội dung đúng; quyền từng đường giữ nguyên; không lộ hồ sơ/ảnh cho trạm |
| CARD-04 | Upload ảnh thiếu, chunk khác phiên bản hoặc bản ghi xác thực không hợp lệ | Không commit ảnh lỗi; ảnh cũ vẫn dùng được, không trả bản rõ không hợp lệ |
| CARD-05 | Đổi PIN lần đầu và PIN thông thường, kiểm tra bản ghi dữ liệu | PIN mới đọc đúng, PIN cũ thất bại; K và bản mã dữ liệu không bị thay chỉ vì đổi PIN; chỉ gói PIN/metadata liên quan đổi |
| CARD-06 | Nhập sai PIN đến khóa rồi reset/deselect trong môi trường thử | Giới hạn thử đúng; không có đường khách bỏ qua trạng thái khóa |
| CARD-07 | Reset PIN bằng quản trị khi không biết PIN cũ hoặc PIN đã khóa | Đúng quyền mới thực hiện; giữ hồ sơ/ảnh/tiền/vé/K; bật bắt buộc đổi PIN |
| CARD-08 | Qua bus/metro không PIN sau reset phiên, và gọi lệnh khách chưa có PIN | Trạm hợp lệ dùng đúng dữ liệu; không tạo phiên PIN hoặc quyền đọc hồ sơ cho khách |
| CARD-09 | Nạp tiền hợp lệ, số tiền sai, vượt trần và quyền thiết bị sai | Đúng giới hạn, số dư/counter/receipt; không ghi tiền trái điều kiện |
| CARD-10 | Mua/gia hạn BUS/MET/ALL, tiền mặt/ví, thiếu tiền và giới hạn lịch vé | Giữ đầy đủ lịch vé/ưu tiên/thu phí và điều kiện đủ tiền hiện có |
| CARD-11 | Qua hai trạm với vé hợp lệ/hết hạn/sai tuyến, giá mới và các đối tượng ưu tiên | Đúng cước/làm tròn/chính sách trả ví; lượt được vé bao phủ không trừ ví |
| CARD-12 | Rà toàn bộ vùng persistent và bản sao receipt/staging sau nghiệp vụ | Không giữ hồ sơ/ảnh/tiền/vé rõ trong phạm vi; không có APDU xuất khóa hoặc fallback lệnh cũ bỏ quyền |

CARD-05 kiểm tra K bằng test nội bộ trên dữ liệu thử và kiểm tra bản ghi; không bổ sung API xuất K chỉ để phục vụ kiểm thử. CARD-12 dùng rà mã và công cụ bộ nhớ phù hợp trong môi trường thử, không hứa chống mọi dạng phân tích vật lý.

### F. Gián đoạn, rollback và đối chiếu — 10 ca

| ID | Điểm ngắt/tình huống | Kết quả cần đạt |
| --- | --- | --- |
| REC-01 | Backend không truy cập DB/không cấp được intent trước thao tác thẻ | Không có thao tác ghi thẻ; không báo thành công giả |
| REC-02 | Mất ACK HTTP reserve/begin-write trước APDU ghi | Giữ đúng UUID/trạng thái; không phát sinh thao tác ghi không được xác nhận |
| REC-03 | Applet đã commit nhưng phản hồi APDU bị mất | Retry chỉ tra cứu receipt đúng UUID; không cộng/trừ/ghi vé lần hai |
| REC-04 | Đã lưu receipt/outbox nhưng ACK confirm HTTP mất | Retry HTTP cùng nội dung; DB/lịch sử/báo cáo chỉ ghi nhận một lần |
| REC-05 | Restart desktop/backend ở trạng thái chưa rõ | Journal/outbox hiện có phục hồi đúng owner/server/thẻ/UUID; không đoán kết quả từ số dư |
| REC-06 | Ngắt đổi PIN trước commit chuyển PIN/gói khóa | PIN/gói cũ còn nhất quán; không dùng gói mới dang dở |
| REC-07 | Commit đổi PIN xong nhưng ACK mất | PIN/gói mới nhất quán, dữ liệu không đổi; UI không tự thử cả hai PIN làm giảm tries |
| REC-08 | Lỗi trước/sau commit cập nhật tiền/vé/ảnh và tạo receipt | Con trỏ dữ liệu, revision/counter và kết quả cùng trạng thái; không có nửa giao dịch |
| REC-09 | Hai yêu cầu đồng thời hoặc retry UUID với nội dung/owner/thẻ khác | Một giao dịch hợp lệ hoặc xung đột có kiểm soát; không thay dữ liệu đã chốt |
| REC-10 | Bản ghi DB/receipt không hợp lệ hoặc key ring không khớp khi đối chiếu | Không tự nâng UNKNOWN thành SUCCESS; không gửi lại APDU ghi để chữa lỗi; giữ thông tin đối chiếu cần thiết |

Lỗi truyền thông được tạo ở transport/HTTP harness có kiểm soát, không cần gây hỏng DB hoặc tắt máy thật. Transaction/reset/PIN còn phải kiểm chứng trên runtime JCIDE theo khả năng thực tế. Nếu chưa có bằng chứng runtime cho một ca thì ghi CHƯA CHẠY/CHỜ MÔI TRƯỜNG, không dùng source doubles để gán PASS cho phần native.

### G. UI và API hồi quy — 8 ca

| ID | Nhóm giao diện | Kết quả cần đạt |
| --- | --- | --- |
| UI-01 | Web ADMIN phát hành và xem chi tiết/ảnh/hồ sơ | Đúng dữ liệu được phép sau giải mã; không hiển thị envelope/lỗi chứa dữ liệu nội bộ |
| UI-02 | Web ADMIN sửa hồ sơ/ảnh/SĐT, cấp tài khoản và reset PIN | Confirm gắn đúng thẻ/UUID, cập nhật đúng màn hình và trạng thái |
| UI-03 | Web USER xem thẻ, đổi mật khẩu, nạp/mua vé, lịch sử và retry | Đúng tài khoản/thẻ và kết quả; không mất UUID khi reload |
| UI-04 | Web tìm kiếm, lọc, phân trang, báo cáo và CSV | Giữ đủ chức năng hiện có, số liệu khớp API và sổ kiểm chứng |
| UI-05 | JavaFX quầy: phiên PIN, hồ sơ/ảnh, nạp/mua vé, đổi PIN | Không lộ khóa; giao diện phản hồi đúng thành công/từ chối/chưa rõ |
| UI-06 | JavaFX bus/metro: không PIN, vé/tiền và quyền tab | Đọc/tính cước đúng; không cấp quyền quầy hoặc làm lộ hồ sơ |
| UI-07 | Android: kích hoạt/đăng nhập, thẻ/ví/vé, mua/nạp/lịch sử/thông báo | Cùng kết quả với web; trạng thái phiên và retry đúng sau restart |
| UI-08 | Logout, đổi tài khoản/role/liên kết thẻ/thiết bị trong lúc có yêu cầu | Thu hồi quyền đúng, không tái dùng dữ liệu hoặc grant của tài khoản cũ |

### H. Kịch bản xuyên suốt — 5 ca

| ID | Hành trình | Kết quả cần đạt |
| --- | --- | --- |
| FLOW-01 | DB mới → phát hành web có ảnh/SĐT → đổi PIN → kích hoạt tài khoản → đọc trên JavaFX/web/Android | Mọi nơi hiển thị cùng dữ liệu; storage thẻ/MySQL trong phạm vi là bản mã |
| FLOW-02 | Nạp → đi bus và metro bằng ví → mua vé tháng bằng ví → đi tuyến được vé bao phủ → báo cáo/CSV | Số dư, phí/cước, kỳ vé và tổng báo cáo khớp sổ kỳ vọng theo từng receipt |
| FLOW-03 | Sửa hồ sơ/ảnh → đổi SĐT → xác nhận thẻ → reset PIN → đổi PIN mới → đăng nhập lại | Giữ tiền/vé/lịch sử, đúng danh tính/phiên; các bản sao DB không sót dữ liệu rõ |
| FLOW-04 | Lặp hành trình tài chính với mất ACK APDU/HTTP và restart tại các điểm REC | Không nhân đôi tiền/vé/lịch sử/thông báo/báo cáo; đối chiếu đúng UUID |
| FLOW-05 | Chạy toàn bộ hồi quy trên build mã hóa cuối, sau đó nghiệm thu JCIDE thật | Có báo cáo nguồn/DB/UI/native riêng, không có fail chưa xử lý hoặc ca bắt buộc bị bỏ ngầm |

## 8. Quy trình demo chuẩn có số liệu đối chiếu

Fixture giả dành riêng cho test, đối tượng thường, cấu hình giá có phiên bản đã kiểm soát: bus 8.000đ/lượt, metro 12.000đ/lượt, BUS30 200.000đ, kỳ vé bắt đầu trong ngày kiểm thử. Không giả định môi trường người dùng đang có đúng bảng giá này.

1. Tạo DB/key ring mới, cài CAP lên thẻ thử mới, phát hành từ web có ảnh/SĐT và đăng ký tài khoản.
2. Đổi PIN lần đầu, kích hoạt tài khoản; đối chiếu hồ sơ/ảnh trên cả ba ứng dụng và SQL thô.
3. Nạp 1.000.000đ; đi bus bằng ví 8.000đ, đi metro bằng ví 12.000đ → ví 980.000đ.
4. Mua BUS30 bằng ví 200.000đ → ví 780.000đ; đi bus trong kỳ vé → vẫn 780.000đ.
5. Báo cáo phải tách tiền nạp 1.000.000đ, cước ví 20.000đ và phí vé 200.000đ; đối chiếu từng receipt/counter, kể cả các lượt REJECTED nếu giao thức tạo receipt trước khi người dùng xác nhận trả ví.
6. Thử riêng các ca thiếu tiền, vé sai tuyến/hết hạn, ưu đãi và tiền mặt bằng fixture khác để không làm sai oracle của hành trình chuẩn.
7. Đổi PIN và reset PIN quản trị; hoàn tất đổi PIN bắt buộc; ví/vé/ảnh/hồ sơ không đổi ngoài nội dung đã chủ động cập nhật.
8. Gây mất phản hồi cho một giao dịch mới, restart và đối chiếu; cùng UUID không thay tiền lần hai, API/UI/báo cáo cùng kết quả.
9. Rà lại SQL/bản sao trong phạm vi và dữ liệu persistent của applet; lưu bằng chứng bằng dữ liệu giả.

## 9. Công cụ hiện có và công cụ sẽ bổ sung

| Công cụ | Trạng thái và cách dùng trong kế hoạch |
| --- | --- |
| `tools/test-database-crypto.ps1` | Đã có, chỉ kiểm thử lớp mật mã; không thay cho test MySQL |
| `tools/test-storage-crypto.ps1` | Đã có source/build/probe; mode probe chỉ dành phiên thử riêng |
| `tools/test-applet.ps1`, `tools/desktop.ps1 test` | Đã có, cần cập nhật đủ helper applet mới và chạy lại hồi quy |
| Backend integration tests | Đã có các suite phát hành, maintenance, phone accounts, top-up, travel, W2 và USER; cần bổ sung cấu hình DB mã hóa mới và assertion SQL thô |
| `tools/test-issuance-flow.ps1`, `tools/test-counter-admin.ps1`, `tools/test-customer-purchases.ps1`, `tools/test-pass-schedule.ps1` | Đã có; một số đang khóa URL/schema/cổng của môi trường test cũ. Phải cập nhật nhận cấu hình DB thử mới có guard trước khi chạy, không chạy nguyên trạng lên DB mới |
| `admin-web/e2e`, Android unit/instrumentation và UI harness JavaFX | Đã có các nhóm bài test; cập nhật fixture cho schema/key ring mã hóa và bổ sung ca thiếu |
| `tools/prepare-encrypted-demo.ps1` | Đã tạo: chuẩn bị MySQL riêng cổng 3311, allowlist schema và kiểm tra datadir; cấp khóa tường minh bằng `tools/new-database-key.ps1` |
| `tools/test-encrypted-mysql.ps1` | Đã tạo: integration MySQL + tra cứu/báo cáo + SQL thô; nhận `-Tests` để chạy unit hồi quy |
| `tools/test-encrypted-end-to-end.ps1` | Đã tạo: API/bridge/desktop/applet nguồn + browser ADMIN/USER, không tự cài/reset thẻ hiện tại; không thay nghiệm thu JCIDE |

Trong lượt lập kế hoạch này không chạy các script, không tạo file khóa, không gọi Flyway, không cài CAP và không cập nhật dữ liệu.

## 10. Bằng chứng, lỗi và điều kiện nghiệm thu cuối

Mỗi ca ghi: ID, phiên bản source/build/CAP, môi trường DB/reader/emulator, fixture/UUID, thời điểm, kỳ vọng, kết quả thực tế, PASS/FAIL/CHƯA CHẠY/CHỜ MÔI TRƯỜNG và đường dẫn bằng chứng. Chỉ ghi định danh test an toàn; không in PIN/khóa hoặc payload rõ nhạy cảm vào log/báo cáo lỗi.

Khi triển khai, dự kiến lưu báo cáo tại `.local/encrypted-acceptance/<run-id>/`: kết quả unit, integration, UI, source applet và native tách riêng; ảnh màn hình chỉ dùng dữ liệu giả. Các đường dẫn này chưa có báo cáo nghiệm thu mới trong lượt lập kế hoạch.

Điều kiện hoàn thành:

- [ ] P0–P8 hoàn tất ở đúng môi trường; mỗi dữ liệu nhạy cảm trong scope có đường ghi/đọc tích hợp và kiểm chứng storage.
- [ ] 70 ID đều có kết quả và bằng chứng; test lỗi phải kiểm tra cả dữ liệu giữ nguyên và số lần thao tác ghi, không chỉ mã HTTP/SW.
- [ ] Không còn test bắt buộc FAIL, skip hoặc chưa chạy mà vẫn ghi “đã hoàn thành”; native chờ môi trường phải được báo riêng, chưa nghiệm thu cuối.
- [ ] Tìm kiếm, lọc, phân trang, báo cáo và CSV giữ đúng hành vi/quyền/tổng số sau mã hóa.
- [ ] Đổi/reset PIN giữ cùng K và đúng dữ liệu; nghiệp vụ không PIN hoạt động đúng giới hạn sau reset phiên.
- [ ] Mất phản hồi/restart/retry không ghi tiền/vé lần hai; lỗi khóa/bản mã không tự thành SUCCESS.
- [ ] Build backend, desktop, web, Android và CAP đạt; hai cây nguồn applet đồng bộ.
- [ ] Chỉ DB/thẻ thử mới được thay đổi; không có bước chuyển dữ liệu DB cũ hoặc thay phiên hiện tại.
- [ ] Bàn giao hướng dẫn chạy, đặc tả, bảng phạm vi đã mã hóa, báo cáo kiểm thử và các giới hạn mô phỏng còn lại.

Ước lượng chỉ chốt sau P0/P6 vì còn phụ thuộc khả năng KDF/bộ nhớ JCIDE và số câu SQL cần sửa. Không đánh đổi việc tích hợp hoặc các ca kiểm thử bắt buộc để giữ một mốc thời gian chưa được đo.
