# Kết quả M0 và hướng dẫn chạy bộ thử mã hóa

## Trạng thái

Lượt đầu chỉ chuẩn bị bộ thử theo [kế hoạch 51](51-ke-hoach-ma-hoa-du-lieu-tren-the-demo.md). Cập nhật ngày 25/12/2026: đã tự chạy bộ thử trên `jcvm_Default.exe` riêng qua TCP cổng 19025, giữ nguyên phiên JCIDE/thẻ giao thông và không kết nối reader của phiên đó. Xem [kết quả native và tối ưu RAM](56-ket-qua-native-va-toi-uu-ram-oaep.md). Hướng dẫn PC/SC bên dưới vẫn dành cho phiên thử độc lập khi cần, không phải bước đã chạy trên phiên hiện tại.

| Phần | Kết quả |
| --- | --- |
| Baseline applet | Toàn bộ `tools/test-applet.ps1` đạt trước thay đổi |
| Baseline desktop | 159 tests, 0 failures, 0 errors, 0 skipped |
| M0 nguồn | 28 checks đạt; primitive JCA thật sau Java Card API doubles |
| Đối chiếu độc lập | AES-CBC với vector NIST; CMAC/HMAC với RFC; PBKDF2 với JCA ở 1, 2, 100, 1.000 và 10.000 vòng |
| Build CAP chẩn đoán | Converter Java Card 2.2.1: 0 lỗi, 0 cảnh báo |
| Provider/thời gian trên native engine JCIDE | SHA-256/CBC/CMAC/HMAC/PBKDF2/RNG đạt; benchmark 10.000 vòng khớp JCA, khoảng 150 ms/yêu cầu thử |
| RAM và commit buffer runtime | Nghiệp vụ sau chuẩn bị crypto: 44 → 300 byte trống nhờ tối ưu OAEP; commit 512 byte; chưa phải ngân sách bản mã hóa cuối |
| Transient key/RAM sau deselect | Đạt ca native reselect/CLEAR_ON_DESELECT |
| `OwnerPIN.update` trong transaction | Đạt ca native update/abort/check PIN cũ; chưa thay cho ca mất điện toàn nghiệp vụ |
| M1–M5 tích hợp mã hóa dữ liệu | Chưa bắt đầu; không đánh dấu G3 hoàn thành |

Fixture `JCSystem`/`OwnerPIN` hiện tại không thực hiện rollback thật. Vì vậy test rollback trong source doubles phải trả `6F02`, và bộ kiểm thử nguồn xác nhận đúng giới hạn đó; đây không phải kết quả thất bại của JCIDE. Getter bộ nhớ trong doubles trả `FFFF` để chỉ rõ chưa đo, không trả dung lượng giả được coi là thật.

## Những gì đã chuẩn bị

- [Project JCIDE độc lập](../card-crypto-probe/StorageCryptoProbe.jcproj) có applet AID `F05452414E7E0101`, không trùng thẻ giao thông `F05452414E0101`.
- [ProbeCrypto](../card-crypto-probe/src/vn/transport/probe/ProbeCrypto.java) chỉ phục vụ chẩn đoán M0: AES-CBC/CMAC, native SHA-256, HMAC và PBKDF2 trên dữ liệu công khai. Chưa phải lớp mật mã của applet nghiệp vụ.
- [Applet thử](../card-crypto-probe/src/vn/transport/probe/StorageCryptoProbeApplet.java) không tham chiếu applet giao thông hoặc dữ liệu người dùng; PIN thử, salt, khóa và plaintext đều là vector công khai.
- [Runner PC/SC](../integration-tests/StorageCryptoPcscProbe.java) chỉ chọn AID chẩn đoán. Nếu không tìm thấy hoặc nhận dạng sai applet, runner dừng trước các phép thử.
- [Script source/build/probe](../tools/test-storage-crypto.ps1); mode `source` và `build` không kết nối đầu đọc. Mode `probe` phải được gọi riêng với cờ `-TestCard`.

Kit 2.2.1 chưa có hằng `ALG_SHA_256`. Bộ thử sử dụng giá trị chuẩn `4` đã được khai báo trong nguồn API 2.2.2 có sẵn trên máy để hỏi provider qua API `MessageDigest.getInstance` hiện có. Không thay SHA-256 bằng SHA-1 và không tự viết primitive SHA-256 mới. Compile thành công không chứng minh runtime có provider; test 1 và 4 sẽ trả lỗi rõ nếu không được hỗ trợ.

## Cách chạy

### 1. Tự kiểm tra nguồn/build nếu cần

Trong thư mục gốc repository:

```powershell
./tools/test-storage-crypto.ps1 source
./tools/test-storage-crypto.ps1 build -KitRoot C:/JavaCardKit
```

CAP tạo ở `card-crypto-probe/bin/vn/transport/probe/javacard/probe.cap`. Script build không thay nguồn, CAP hoặc project của thẻ giao thông.

### 2. Chuẩn bị môi trường JCIDE thử riêng

Giữ nguyên phiên TransportCard đang có dữ liệu. Chỉ chạy các bước tiếp theo sau khi có môi trường/phiên thử độc lập mà việc Run/Debug không dừng hoặc khởi động lại phiên hiện tại. Bộ công cụ không tự tạo simulator riêng và không tự xác minh JCIDE có thể chạy hai simulator song song trên máy này.

Trong môi trường thử:

1. Mở `card-crypto-probe/StorageCryptoProbe.jcproj`.
2. F7 để Build All Packages; dùng kit 2.2.1 như cấu hình project.
3. Ctrl+F8 để Run. F8 là Debug; F5 chỉ tiếp tục phiên debug đang tạm dừng.
4. Bật `Tool → IDE Options → Run/Debug → Enable PCSC Interface` cho phiên thử.
5. Kiểm tra phiên thử đang chạy applet `StorageCryptoProbeApplet`, AID `F05452414E7E0101`.

Nếu hiện chưa có môi trường độc lập, giữ kết quả ở trạng thái chờ; không dùng thao tác Stop/Restart của thẻ giao thông để thay cho bước này.

### 3. Chạy phép thử native

```powershell
./tools/test-storage-crypto.ps1 probe -Reader 0 -TestCard -BenchmarkRounds 100
```

Thay `0` bằng reader của phiên thử. Runner liệt kê tên reader, chọn đúng AID trước khi thực hiện, không tự thử applet khác và không gửi lệnh INITIALIZE, VERIFY_PIN, TOP_UP của thẻ giao thông. Runner không reset/power-cycle thẻ; nó reselect applet chẩn đoán để kiểm tra deselect.

Phép benchmark chỉ dùng PIN công khai `123456`, salt `00..0F`, xuất 32 byte để host đối chiếu nội bộ với JCA; runner không in khóa/dữ liệu dẫn xuất. Số vòng 100 là điểm đo đầu, không phải tham số KDF được chấp thuận cho lưu trữ thực tế. Sau khi lượt đầu đạt mới đo thêm 1.000/10.000 vòng nếu thời gian phù hợp; chưa chốt số vòng trước kết quả runtime.

Kết quả được lưu tại `.local/storage-crypto-probe/native-result.txt`. Dùng kết quả đó cho bước tiếp theo; không gửi PIN, khóa hoặc dump dữ liệu thẻ thật.

## Đọc kết quả

| Test | Điều kiểm tra |
| --- | --- |
| 1 | Native SHA-256 tính đúng digest `abc` |
| 2 | AES-CBC mã hóa đúng vector NIST và giải mã đúng bản mã độc lập |
| 3 | AES-CMAC với thông điệp rỗng và một block theo RFC 4493 |
| 4 | HMAC theo RFC 4231 và PBKDF2-SHA-256 với vector đã đối chiếu độc lập |
| 5 | Provider RNG, AES key transient và `clearKey`; không phải đánh giá chất lượng ngẫu nhiên vật lý |
| 6 | `OwnerPIN.update` có rollback PIN khi abort transaction trên đối tượng PIN thử |
| Benchmark | PBKDF2 native khớp JCA và thời gian một APDU ở số vòng đã chọn |
| Reselect | Tự xóa marker RAM và AES transient key khi deselect/reselect applet; không có code explicit clear ở select/deselect |

Response của từng test: `version1 | testId1 | category1 | reason2`. `category=1, reason=0000` là đạt; `2` là CryptoException, `3` là SystemException, `4` là vector/trạng thái không đạt. `category=2, reason=0003` thường là NO_SUCH_ALGORITHM. `category=4, reason=6F02` ở test 6 là PIN cũ không được khôi phục sau abort.

Nếu test 1/4 không được hỗ trợ, phần KDF dự kiến chưa chạy được trên runtime hiện tại. Nếu test 6 không đạt, chưa được dùng thiết kế cập nhật PIN/gói khóa trong một transaction như đã định. Báo kết quả cụ thể; không hạ thuật toán hoặc chuyển về lưu rõ để đánh dấu đạt.

## Điều kiện tiếp tục M1

Sau khi có log native: xác nhận provider/vectors, xem hành vi PIN/transient, đo thời gian KDF, lập ngân sách RAM/EEPROM cho slot/chunk và chốt tham số/đặc tả lưu trữ. Provider probe chỉ đo overhead của bộ thử, chưa chứng minh applet đầy đủ sẽ đủ bộ nhớ. M1 chỉ bắt đầu sau khi những điều kiện M0 liên quan đã rõ theo kế hoạch.

Tham chiếu: [NIST SP 800-38A](https://nvlpubs.nist.gov/nistpubs/legacy/sp/nistspecialpublication800-38a.pdf), [RFC 4493](https://www.rfc-editor.org/rfc/rfc4493), [RFC 4231](https://www.rfc-editor.org/rfc/rfc4231), [RFC 8018](https://www.rfc-editor.org/rfc/rfc8018), [Oracle về deselection](https://docs.oracle.com/en/java/javacard/3.1/guide/deselection-multiselectable-applets.html). Khả năng hỗ trợ của môi trường cũ phải lấy từ kết quả thử thực tế.
