# Kế hoạch mã hóa dữ liệu trên thẻ cho bản demo

Cập nhật mới nhất: **P5 nhận diện thẻ mã hóa và xử lý lỗi ứng dụng đã triển khai**, xem [báo cáo62](62-ket-qua-p5-nhan-dien-the-ma-hoa-va-loi-ung-dung.md). Applet có feature21; ứng dụng chặn CAP cũ/không tương thích trước PIN/ghi và phân biệt lỗi dữ liệu mã hóa với lỗi PIN. Các trạng thái mốc trước bên dưới được giữ làm lịch sử.

Cập nhật mới nhất: **P4 ví/vé và biên nhận đã triển khai cho demo JCIDE**, native/JCA và hồi quy đạt, còn112 byte RAM; xem [báo cáo61](61-ket-qua-p4-ma-hoa-vi-ve-va-bien-nhan-demo.md). Người dùng loại khỏi phạm vi các phần mở rộng thẻ vật lý/mất điện/refresh. Các mốc trước bên dưới được giữ làm lịch sử triển khai.

Cập nhật mới nhất: **P3 hồ sơ/ảnh đã triển khai**, gồm mã hóa các bank và manifest, tra cứu ưu tiên/SĐT từ encrypted store, native/JCA và hồi quy; xem [báo cáo60](60-ket-qua-p3-ma-hoa-ho-so-va-anh-tren-the.md). P4 ví/vé/receipt chưa triển khai. Các trạng thái P1/P2 bên dưới ghi lại mốc trước đó.

Cập nhật sau P1: **P2 gói K/PIN đã triển khai và kiểm thử với10.000 vòng do người dùng chốt**; xem [kết quả P2](59-ket-qua-p2-goi-khoa-k-va-pin.md). Đo native còn125 byte RAM, đúng ngân sách P1. Hồ sơ/ảnh/ví/vé/receipt persistent chưa chuyển sang encrypted record store; các đoạn trạng thái P1 bên dưới là mốc trước P2.

Trạng thái cập nhật: đã chạy provider/KDF/transient/OwnerPIN trên simulator native riêng và tối ưu RAM RSA-OAEP, RAM trống tăng từ 44 lên 300 byte. Sau đó P1 đã đo/chốt layout component mã hóa: thêm provider và working keys dùng 175 byte, còn 125 byte; xem [kết quả P1 và bố trí RAM](57-ket-qua-p1-bo-tri-ram-ma-hoa-the.md) và [đặc tả lưu trữ](../protocol/encrypted-storage.md). **Chưa tích hợp gói K/PIN hoặc mã hóa dữ liệu persistent vào applet**; số vòng KDF sản phẩm và ngân sách bản tích hợp cuối còn phải hoàn tất trước/ở các mốc tiếp theo. Phiên JCIDE hiện tại được giữ nguyên; chưa triển khai ngoài P1 được duyệt. Thiết kế mục tiêu vẫn là **PIN bảo vệ gói K; K mã hóa dữ liệu; đổi PIN chỉ bọc lại K**.

Phạm vi demo: ưu tiên hành trình hiện có, không lấy bộ quản lý nhiều thẻ mô phỏng làm điều kiện bắt đầu G3. Tài liệu này là kế hoạch thực hiện G3 hiện tại; các lựa chọn khóa trực tiếp từ PIN và chuyển toàn bộ bản mã trong tài liệu 05 được giữ để tham khảo lịch sử.

> Phạm vi tổng thể đã mở rộng thành **thẻ và MySQL trước** theo [kế hoạch 53](53-ke-hoach-ma-hoa-the-va-mysql.md). Tài liệu 51 tiếp tục mô tả riêng nhánh mã hóa trên thẻ; nhánh MySQL dùng khóa riêng của backend, không phụ thuộc PIN/K của thẻ.

> Thứ tự thực hiện và nghiệm thu hiện tại theo [kế hoạch 54](54-ke-hoach-trien-khai-day-du-va-kiem-thu-ma-hoa.md): bỏ chuyển dữ liệu DB cũ, dùng DB/thẻ thử mới, giữ đầy đủ tích hợp MySQL, tra cứu/báo cáo, applet và kiểm thử. Chỉ cập nhật tài liệu trong lượt lập kế hoạch này.

## 1. Mục tiêu và quyết định cần phân biệt

Mã hóa hồ sơ, ảnh, ví, vé và dữ liệu kết quả nghiệp vụ trước khi ghi vào bộ nhớ bền vững của applet. Dữ liệu rõ chỉ tồn tại trong bộ đệm tạm khi xử lý. Các luồng quầy, trạm, web và Android tiếp tục sử dụng API nghiệp vụ; khóa mã hóa lưu trữ không đi ra desktop/backend.

Thiết kế G3 cũ trong tài liệu 05 dùng khóa dữ liệu dẫn xuất trực tiếp từ PIN và chuyển toàn bộ bản mã khi đổi PIN. Mã hiện tại đã bổ sung trạm không PIN, nạp/mua vé theo quyền quầy, cập nhật hồ sơ/ảnh và reset PIN quản trị không cần PIN cũ. Một thiết kế chỉ có khóa giải mã từ PIN sẽ không phục vụ được các luồng này sau reset thẻ.

**Phương án dùng để lập kế hoạch:** sinh khóa dữ liệu ngẫu nhiên trên thẻ; dùng khóa dẫn xuất từ PIN để bảo vệ một bản sao gói khóa dữ liệu. Thêm một bản sao gói khóa được bảo vệ bằng khóa hệ thống riêng nằm trong đối tượng khóa của thẻ, phục vụ các thao tác không PIN được ứng dụng cho phép. Giải mã nội bộ không đồng nghĩa với cho phép xuất hồ sơ hoặc mở phiên khách hàng.

Đây là điều chỉnh có chủ đích so với tài liệu 05: khóa AES mã hóa dữ liệu không được dẫn xuất trực tiếp từ PIN. Vì tồn tại đường truy cập hệ thống, PIN không phải yếu tố duy nhất có thể mở khóa dữ liệu. Báo cáo phải mô tả đúng lựa chọn này. Yêu cầu “khóa dữ liệu trực tiếp từ PIN và không có đường mở khóa khác” sẽ là một thay đổi phạm vi so với kế hoạch hiện tại, kéo theo thay đổi các luồng không PIN/reset.

### Quyết định thiết kế cho bản demo

- Một bộ dữ liệu mã hóa trên mỗi thẻ; hai gói khóa cùng bảo vệ một bộ K. Không tạo hai bản hồ sơ/ảnh cho hai đường truy cập.
- K gồm `Kenc` và `Kmac`, sinh một lần khi phát hành và không đổi khi đổi/reset PIN.
- Khóa hệ thống chỉ ở trong đối tượng khóa của applet; tách khỏi `creditKey` dùng cho xác thực giao dịch và khỏi khóa issuer ở backend.
- Khóa K chỉ được mở vào vùng/đối tượng transient cho thời gian xử lý cần thiết. Xác thực PIN không đồng nghĩa với cho phép các lệnh quản trị; đường hệ thống không tạo phiên khách hàng.
- Tài liệu này mô tả mã hóa dữ liệu lưu trên thẻ; mã hóa MySQL nằm trong nhánh riêng của kế hoạch 53. Mã hóa kênh APDU, journal/cache, backup, chữ ký G4, PKI, thanh toán thật và quản lý nhiều thẻ không nằm trong phạm vi hai nơi lưu trữ đang làm trước.

## 2. Bộ thuật toán dự kiến

| Thành phần | Phương án |
| --- | --- |
| Mã hóa bản ghi | AES-128-CBC, padding PKCS#7; IV ngẫu nhiên 16 byte mới cho mỗi lần ghi |
| Toàn vẹn bản ghi | AES-CMAC đủ 16 byte trên metadata, IV và bản mã; khóa MAC tách khỏi khóa mã hóa |
| Khóa dữ liệu | Hai khóa ngẫu nhiên độc lập trên mỗi thẻ: `Kenc` và `Kmac` |
| Khóa từ PIN | Khảo sát PBKDF2-HMAC-SHA-256, salt ngẫu nhiên riêng, tham số lưu có phiên bản; chỉ chốt sau thử nền tảng |
| Bảo vệ gói khóa | Dùng bộ mã hóa có xác thực đã chốt cho lưu trữ, với các khóa bảo vệ riêng theo mục đích; không dùng khóa CMAC nạp tiền hiện có |
| Khóa hệ thống nội bộ | Khóa mã hóa/MAC độc lập, sinh trên thẻ, lưu trong đối tượng khóa của Java Card; không xuất hoặc gửi bản sao lên server |

CBC cung cấp bí mật; CMAC bổ sung kiểm tra toàn vẹn. Luôn xác minh MAC trước khi giải mã và xử lý padding. Không coi AES-CBC đơn lẻ là đủ, không dùng AES-ECB để mã hóa trực tiếp hồ sơ/ảnh, không dùng PIN sáu số làm khóa AES bằng cách thêm số 0.

Kết quả kiểm tra API cục bộ bằng `javap` trên kit 2.2.1: có AES-CBC/ECB và AES key transient; `MessageDigest` chỉ công bố `ALG_SHA`, chưa có hằng SHA-256, HMAC hoặc GCM trong các API vừa kiểm tra. Điều này không chứng minh runtime chạy được CBC, cũng không chứng minh có thể triển khai PBKDF2-HMAC-SHA-256 ngay. Bước M0 phải xác minh KDF thực tế bằng thành phần chuẩn tương thích, đo bộ nhớ/thời gian và đối chiếu kết quả với JCA. Không tự viết SHA-256 mới hoặc thay KDF bằng một lần băm để đi tiếp; nếu nền tảng không đáp ứng thì ghi rõ nút thắt và điều chỉnh nền tảng/phương án trước M1.

Đường PIN dự kiến cần 32 byte vật liệu khóa dẫn xuất, tách thành hai khóa AES-128 để bảo vệ gói khóa. Số vòng KDF phải được đo và ghi trong quyết định triển khai; kế hoạch này không tự chọn một số thấp chỉ để demo nhanh. PIN sáu số vẫn có giới hạn về độ mạnh; không tuyên bố chống phân tích vật lý hoặc mọi dạng dump simulator.

## 3. Luồng mã hóa và giải mã

### Phát hành

1. Kiểm tra toàn bộ payload và trạng thái thẻ trống bằng luồng hiện có.
2. Thẻ sinh `Kenc`, `Kmac`, các khóa hệ thống nội bộ và salt cho PIN.
3. Tạo hai gói khóa đã được mã hóa và xác thực: gói cho PIN và gói cho truy cập hệ thống. Gắn gói với cardHandle, phiên bản khóa và mục đích.
4. Tạo hồ sơ/giá trị ví/vé ban đầu trong RAM, mã hóa thành bản ghi ở vùng chưa active.
5. Commit PIN, metadata khóa và con trỏ dữ liệu bằng transaction nhỏ; chỉ đánh dấu đã phát hành khi mọi dữ liệu cần thiết đã được chuẩn bị.
6. Xóa vật liệu khóa/bản rõ tạm. Lỗi giữa chừng không được để lại thẻ ACTIVE nhưng thiếu gói khóa hoặc dữ liệu.

### Ghi hoặc cập nhật dữ liệu

1. Kiểm tra quyền nghiệp vụ, UUID, revision/counter và điều kiện hiện có.
2. Mở gói khóa bằng đường PIN đã xác thực hoặc đường hệ thống được phép cho thao tác đó.
3. Chuẩn bị dữ liệu trong RAM, sinh IV mới, thêm padding và mã hóa bằng `Kenc`.
4. Tính CMAC bằng `Kmac` trên metadata + IV + bản mã.
5. Ghi toàn bộ bản ghi vào slot chưa active; commit con trỏ cùng metadata/kết quả liên quan.
6. Xóa bộ đệm nhạy cảm theo vòng đời thao tác/phiên.

### Đọc hoặc sử dụng dữ liệu

1. Kiểm tra quyền của lệnh trước khi truy cập dữ liệu.
2. Mở đúng gói khóa; kiểm tra loại bản ghi, giới hạn độ dài và phiên bản mong đợi.
3. Xác minh CMAC trước; lỗi xác thực hoặc padding trả lỗi dữ liệu được bảo vệ, không trả bản rõ một phần.
4. Giải mã vào RAM. Applet có thể dùng dữ liệu để tính cước hoặc trả trường được phép theo API hiện có.
5. Xóa bộ đệm và khóa làm việc khi kết thúc ngữ cảnh; END_SESSION, lỗi, deselect và reset phải được xử lý rõ ràng.

Không có lệnh APDU nhận bản mã tùy ý rồi giải mã, không trả khóa, không có cờ client tự bật quyền hệ thống. Ngữ cảnh hệ thống chỉ phục vụ handler nội bộ và không đặt `OwnerPIN` vào trạng thái đã xác thực. Phần này giữ ranh giới quyền hiện có; chữ ký thiết bị G4 là hạng mục riêng.

### Đổi PIN và reset PIN quản trị

- Đổi PIN thông thường: kiểm tra PIN cũ; mở gói khóa dữ liệu; tạo salt mới và gói bảo vệ bằng PIN mới; commit `OwnerPIN.update`, salt/tham số KDF, gói PIN và revision/biên nhận cùng nhau. Các bản mã dữ liệu và gói hệ thống không đổi.
- Reset quản trị: xác minh quyền reset hiện có, mở gói hệ thống, tạo gói PIN cho PIN mặc định theo chính sách hiện tại và commit cùng cờ bắt buộc đổi PIN. Không cần biết PIN cũ; không thay số dư/vé.
- Trước commit vẫn dùng PIN/gói cũ; sau commit dùng PIN/gói mới. Không tự thử lần lượt hai PIN khi mất ACK. Đối chiếu bằng UUID/biên nhận như hiện có.
- Giữ bản mã dữ liệu khi đổi PIN là lợi ích của khóa dữ liệu ngẫu nhiên, không phải phép thay khóa dữ liệu. Xoay khóa dữ liệu thực sự nằm ngoài bản demo đầu.

## 4. Dữ liệu được bảo vệ và bố trí bộ nhớ

| Nhóm hiện tại | Chuyển đổi dự kiến |
| --- | --- |
| `profile0/profile1` | Hai slot hồ sơ mã hóa; gồm mã thẻ hiển thị, tên, ngày sinh, ưu tiên, SĐT |
| `photo0/photo1` | Hai bank ảnh mã hóa theo chunk; giữ giới hạn ảnh rõ 2 KiB, cộng dung lượng cho IV/padding/tag |
| `walletBalance`, trạng thái vé, bookings | Bản ghi tài chính mã hóa; chuẩn bị slot mới và commit con trỏ cùng trạng thái kết quả |
| `walletReceipt`, `travelReceipt`, các receipt phụ | Mã hóa thông tin nghiệp vụ cần giữ để đối chiếu; phải đọc lại được sau reset theo quyền của lệnh |
| `creditLast`, `maintenanceLast`, `counterTravelAuthorization` và bản sao phụ | Rà từng trường; phần chứa hồ sơ/tiền/vé/biên nhận cần chuyển vào bản ghi bảo vệ hoặc xóa nếu không cần lưu bền vững |
| `identity`, counter/revision, cờ vòng đời | Chỉ giữ metadata kỹ thuật tối thiểu cần điều phối; định danh nghiệp vụ/SĐT không chuyển sang metadata công khai |
| `incoming`, staging và scratch | Transient; không để bản rõ trong mảng persistent hoặc trường primitive lưu bền vững |

Định dạng dự kiến: `formatVersion | recordType | keyVersion | recordVersion | plaintextLength | chunkIndex/chunkCount nếu có | IV | ciphertext | CMAC`.

MAC bao phủ cardHandle, metadata có ý nghĩa, IV và toàn bộ bản mã. Với ảnh, thêm định danh lần cập nhật, chỉ số chunk và tổng số chunk; chỉ commit ảnh sau khi đầy đủ. Có thể chia khối mã hóa cố định khác với kích thước chunk APDU; host vẫn đọc offset/length như cũ.

Không thêm bản rõ dự phòng trong EEPROM. Bộ đệm bản rõ sử dụng transient, kích thước đủ nhỏ cho một hồ sơ/chunk hoặc snapshot tài chính. Cần đo RAM/EEPROM và commit buffer trước khi chọn kích thước chunk. Bản mã ghi trước vào slot chưa active, transaction chỉ chuyển metadata nhỏ; không bọc cả ảnh trong một transaction.

CMAC kiểm tra tính toàn vẹn của bản ghi không tự ngăn phục hồi toàn bộ snapshot thẻ cũ. Bản demo giữ counter/revision và đối chiếu hiện có; không hứa chống rollback vật lý.

## 5. Các mốc thực hiện

| Mốc | Việc làm | Điều kiện hoàn thành |
| --- | --- | --- |
| M0 — kiểm tra nền tảng | Thử CBC, RNG, CMAC, KDF, transient keys và `OwnerPIN.update`/transaction trên kit/runtime mục tiêu; đo bộ nhớ | Có bộ thuật toán chạy được, tham số KDF, định dạng bản ghi và ngân sách bộ nhớ; phân biệt rõ test JCA với JCIDE |
| M1 — nền mật mã và quản lý khóa | Tách `CardCrypto`, `CardKeyStore`, `EncryptedRecordStore`; tạo/mở hai gói khóa, tích hợp phát hành, đổi PIN lần đầu, đổi/reset PIN và kết thúc phiên | Đọc/ghi một bản ghi mẫu bằng khóa ngẫu nhiên; đổi/reset PIN không đổi K; không có gói khóa dang dở được phục vụ |
| M2 — hồ sơ và ảnh | Chuyển hồ sơ/SĐT/ưu tiên, sau đó ảnh theo chunk và hai bank; hỗ trợ luồng khách và quản trị | Dữ liệu đọc đúng; ảnh lỗi giữ ảnh cũ; không còn bản rõ bền vững của hồ sơ/ảnh trong phiên bản hoàn tất |
| M3 — ví, vé và kết quả | Chuyển trạng thái tài chính, bookings, receipt và mọi bản sao liên quan; tích hợp nạp/mua vé/qua trạm | Không đổi số dư/vé/counter khi gặp lỗi dữ liệu; phục hồi ACK không ghi lần hai; trạm không PIN vẫn chạy sau reset |
| M4 — giao thức và ứng dụng | Feature/version cho lưu trữ, nhận diện CAP cũ/mới, phản hồi lỗi rõ ở CardClient/UI, kiểm tra tương thích bridge/web/Android | Client nhận biết CAP mới; luồng người dùng hiện có chạy xuyên suốt; backend không nhận PIN/khóa |
| M5 — kiểm tra demo | Build CAP, chạy các bộ kiểm thử liên quan, nghiệm thu ngắn trên thẻ thử riêng và cập nhật hướng dẫn | Kịch bản xuyên suốt đạt, có kết quả và giới hạn thực tế được ghi rõ |

Mỗi mốc chạy lại các test nghiệp vụ liên quan; không đợi chuyển hết dữ liệu mới phát hiện mất tương thích. Tách helper applet cần cập nhật build/harness hiện đang truyền đích danh một file `TransportApplet.java`, đồng thời đồng bộ cả hai cây nguồn JCIDE và Maven.

Ước lượng ban đầu: M0 khoảng 0,5–1 ngày khảo sát; M1–M5 khoảng 5–8 ngày làm việc sau khi M0 đạt. Nếu KDF không tương thích kit hiện tại, phải ước lượng lại; đây không phải cam kết thời gian.

### Checklist công việc theo thứ tự

- [x] **M0.1:** Chạy bộ kiểm thử hiện có để ghi baseline trên môi trường thử; không tác động DB hoặc thẻ đang dùng. Toàn bộ applet source suite và 159 test desktop đạt.
- [ ] **M0.2:** Ghi kết quả thử provider, thời gian dẫn xuất khóa và bộ nhớ; chốt KDF, số vòng, salt, kích thước chunk và giới hạn bản ghi.
- [ ] **M0.3:** Byte layout/lỗi đã đặc tả trong `protocol/encrypted-storage.md` ở P1; opcode và payload nhận diện host cụ thể còn hoàn tất ở mốc giao thức trước khi nối host/applet.
- [ ] **M1.1:** Tạo ba helper Java Card tối thiểu, đồng bộ hai cây nguồn; cập nhật cách compile các file helper trong script/harness.
- [ ] **M1.2:** Thêm kiểm thử đối chiếu phép mã hóa/KDF/gói khóa với triển khai độc lập; không chỉ kiểm tra hàm mã hóa rồi gọi lại chính hàm đó để giải mã.
- [ ] **M1.3:** Tích hợp gói PIN và gói hệ thống vào phát hành; dọn trạng thái chuẩn bị khi phát hành không hoàn tất.
- [ ] **M1.4:** Tích hợp đổi/reset PIN, cờ bắt buộc đổi PIN và lifecycle khóa tạm; kiểm tra tính nguyên tử trước khi mở rộng sang ảnh.
- [ ] **M2.1:** Chuyển hồ sơ và mọi helper đọc ưu tiên/SĐT sang store; kiểm tra cả thao tác khách và cập nhật quản trị không PIN.
- [ ] **M2.2:** Chuyển ảnh sang chunk mã hóa; giữ offset/length của API, hai bank và quy tắc commit hiện có.
- [ ] **M3.1:** Chuyển ví/vé/bookings vào snapshot có mã hóa; không để các field persistent cũ tiếp tục giữ số dư/vé bản rõ.
- [ ] **M3.2:** Chuyển toàn bộ receipt/bản sao phụ chứa dữ liệu nghiệp vụ; giữ đối chiếu đúng UUID sau reset/mất ACK.
- [ ] **M4.1:** Thêm nhận diện tính năng ở CardClient; hiển thị đúng lỗi không hỗ trợ hoặc dữ liệu không hợp lệ.
- [ ] **M4.2:** Kiểm tra phát hành, quản trị, PIN, nạp/mua vé, hai trạm và luồng USER web/Android qua bridge.
- [ ] **M5.1:** Build CAP bằng kit thật, kiểm tra trên thẻ thử riêng và ghi kết quả; mọi bước chưa chạy phải giữ trạng thái chưa kiểm tra.
- [ ] **M5.2:** Cập nhật hướng dẫn demo, đặc tả lưu trữ và kết quả kiểm thử; đánh dấu hoàn thành G3 chỉ khi mọi dữ liệu trong phạm vi đã được chuyển.

### Tệp dự kiến thay đổi khi triển khai

| Nhóm | Tệp/khu vực | Thay đổi dự kiến |
| --- | --- | --- |
| Applet | `card-applet/src/main/java/vn/transport/card/TransportApplet.java` và bản tương ứng trong `card-applet/src/vn/transport/card/` | Tích hợp store/khóa vào các handler hiện có, bỏ bản rõ persistent |
| Helper applet | `CardCrypto.java`, `CardKeyStore.java`, `EncryptedRecordStore.java` trong cùng package và cây nguồn JCIDE tương ứng | Tập trung phép mật mã, lifecycle khóa và ghi/đọc slot mã hóa; chưa tạo framework tổng quát |
| Giao thức | `protocol/encrypted-storage.md` mới; cập nhật đặc tả maintenance/top-up/travel/phone khi có thay đổi nhìn thấy từ host | Chốt phiên bản, bố trí dữ liệu, lệnh nhận diện và lỗi |
| Desktop | `CardClient.java`, các service PIN/phát hành/quản trị và UI liên quan | Nhận diện CAP, xử lý lỗi và đổi/reset PIN; không đưa khóa lưu trữ sang desktop |
| Kiểm thử | `integration-tests/fixtures/javacard*`, kiểm thử applet/desktop và end-to-end liên quan | Bổ sung CBC/decrypt/IV/transient key cho doubles và ca hồi quy cần thiết; không mặc định fixture có rollback thật |
| Build | `tools/build-applet.ps1`, `tools/test-applet.ps1`, `tools/test-counter-admin.ps1`, `tools/test-customer-ui.ps1`, `tools/test-customer-purchases.ps1`, `tools/test-issuance-flow.ps1`, `tools/test-pass-schedule.ps1` | Compile/đồng bộ đủ helper thay vì chỉ truyền một file applet; kiểm tra các điểm compile khác khi thực hiện |
| Backend/web/Android | Chỉ các điểm thực sự bị ảnh hưởng bởi phiên bản/lỗi/PIN policy | Giữ hợp đồng nghiệp vụ nếu payload không đổi; không mặc định thêm migration DB hoặc thiết kế lại giao diện |

### Ma trận đường truy cập phải giữ

| Nghiệp vụ | Gói khóa sử dụng | Điều kiện/quyền và giới hạn |
| --- | --- | --- |
| Đọc hồ sơ/ảnh của khách, đổi PIN | Gói PIN | OwnerPIN đúng, session và chính sách PIN hiện có; khóa được giữ theo ngữ cảnh hợp lệ rồi xóa |
| Quầy tự phục vụ đã nhập PIN | Gói PIN cho dữ liệu khách; gói hệ thống chỉ ở thao tác quầy có ngữ cảnh riêng | Không dùng phiên PIN để tự cấp quyền quản trị |
| Sửa hồ sơ/ảnh, nạp/mua vé theo quyền quản trị/quầy | Gói hệ thống | Giữ kiểm tra grant, CMAC, UUID, nonce, revision/counter tương ứng hiện có; giới hạn đúng handler |
| Trạm xe buýt/tàu điện không PIN | Gói hệ thống | Giữ kiểm tra thẻ, tuyến, cước, trạng thái PIN và điều kiện nghiệp vụ hiện có; không mở quyền đọc toàn bộ hồ sơ/ảnh. Không tuyên bố G3 đã bổ sung chữ ký thiết bị trên thẻ |
| Reset PIN quản trị | Gói hệ thống | Đúng quyền reset; bọc lại cùng K cho PIN mặc định, bật bắt buộc đổi PIN; không sửa tiền/vé |
| USER nạp/mua vé trên web hoặc Android | Gói hệ thống trong handler quầy/bridge hiện có | Backend kiểm tra USER và thẻ liên kết, grant giới hạn thao tác; applet xử lý qua luồng quầy sẵn có |
| Đối chiếu kết quả sau mất ACK | Theo quyền của lệnh tra cứu kết quả hiện có | Chỉ giải mã/trả biên nhận đúng UUID/ngữ cảnh; không gửi lại thao tác ghi hoặc yêu cầu khách nhập PIN lại khi hợp đồng hiện tại không cần |

M0 không phải hạng mục phát triển sản phẩm bổ sung. Nếu API/runtime hiện tại không chạy được KDF dự kiến, hoàn tất báo cáo tương thích và phần đặc tả có thể làm độc lập, rồi ghi cụ thể phần bị chặn; không triển khai một cơ chế bảo vệ PIN khác một cách âm thầm.

## 6. Giao thức, tương thích và dữ liệu thử

- Giữ payload nghiệp vụ rõ giữa host và applet khi có thể; mã hóa/giải mã lưu trữ diễn ra bên trong applet. Đây không phải mã hóa đường truyền APDU, database hoặc dữ liệu đã hiển thị trên UI.
- Byte capability hiện tại đã sử dụng hết; dùng lệnh nhận diện tính năng/phiên bản lưu trữ riêng hoặc tăng protocol có phối hợp. Không thêm bit 256 vào byte hoặc diễn giải ngầm CAP cũ như đã mã hóa.
- Lỗi thiếu thuật toán/bộ nhớ hay dữ liệu xác thực không hợp lệ phải trả mã lỗi rõ; không tự chuyển về lưu rõ.
- Dùng thẻ thử trống riêng và cardHandle mới cho phiên bản mã hóa đầu; giữ lịch sử cũ. Không viết migration dữ liệu thẻ cũ trong bản demo này, không cài đè CAP hoặc reset thẻ người dùng đang có ví/vé/journal chờ.
- Backend/web/Android chỉ cần thích ứng nhận diện phiên bản và lỗi nếu có; không thêm nơi lưu PIN, vật liệu KDF hoặc khóa lưu trữ lên server.

## 7. Kiểm thử đủ cho demo

1. Phát hành, đọc lại và sửa hồ sơ/SĐT/ảnh đúng nội dung; cả luồng PIN và quản trị đều chạy.
2. Kiểm tra riêng AES-CBC, padding, CMAC và KDF bằng vector/cặp triển khai độc lập. Test doubles phải chạy phép mật mã thực, không chỉ trả dữ liệu đầu vào.
3. Cùng nội dung ghi lại có IV mới; bản ghi có IV/tag/metadata không hợp lệ bị từ chối trước khi sử dụng bản rõ.
4. Ảnh upload chưa đủ hoặc chunk sai phiên bản không thay ảnh active.
5. Đổi PIN: PIN cũ bị từ chối, PIN mới đọc đúng hồ sơ/ảnh; không thay số dư/vé/counter. Đổi PIN lần đầu và reset quản trị cũng phải đạt.
6. Gián đoạn trước/sau commit đổi PIN cho trạng thái nhất quán. Test fixture `OwnerPIN` hiện không mô phỏng rollback transaction, vì vậy test nguồn không đủ chứng minh điều này; cần kiểm tra trên runtime mục tiêu.
7. Nạp tiền, mua/gia hạn vé, trạm bus/metro và USER web/Android vẫn hoạt động; đặc biệt thử sau reset applet mà chưa có phiên PIN khách.
8. Mất ACK sau ghi: đọc lại kết quả đúng UUID; retry không ghi lại và không tự thử PIN khác.
9. Rà mã và vùng nhớ dữ liệu thuộc phạm vi: không còn hồ sơ/ảnh/tiền/vé bản rõ trong các mảng/field persistent; khóa tạm và buffer được xóa theo vòng đời đã định nghĩa.
10. Build CAP bằng kit thật và chạy một kịch bản demo JCIDE ngắn. Không coi behavioral doubles là bằng chứng reset/EEPROM thực tế.

## 8. Tham chiếu

- [Thiết kế G3 gốc](05-giai-doan-3-ma-hoa.md), [trạm không PIN](30-ba-tab-va-tram-khong-pin.md), [quản trị/reset PIN](40-quan-tri-the-khong-pin-va-reset-pin.md), [USER nạp tiền/mua vé](50-user-nap-tien-va-mua-ve.md).
- [NIST SP 800-38A](https://nvlpubs.nist.gov/nistpubs/legacy/sp/nistspecialpublication800-38a.pdf): chế độ CBC và yêu cầu IV.
- [NIST SP 800-38B](https://doi.org/10.6028/NIST.SP.800-38B): CMAC xác thực dữ liệu.
- [NIST SP 800-132](https://csrc.nist.gov/pubs/sp/800/132/final): dẫn xuất khóa từ mật khẩu để bảo vệ dữ liệu hoặc khóa bảo vệ dữ liệu; đây là cơ sở cho lựa chọn bọc khóa, không phải bằng chứng PIN sáu số có độ mạnh cao.
- [Oracle OwnerPIN](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacard/framework/OwnerPIN.html): tham chiếu ngữ nghĩa PIN/transaction; phải kiểm tra lại trên kit 2.2.1 và JCIDE mục tiêu, không suy khả năng của bản cũ từ API 3.2.
