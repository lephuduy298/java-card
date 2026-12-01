# Giao thức APDU và mô hình dữ liệu

Đặc tả này là khung triển khai chung cho desktop và applet. Mã lệnh được đề xuất để bắt đầu; phải chốt payload theo phiên bản giao thức trước khi viết từng chức năng. Khi thêm mã hóa và chữ ký, tăng phiên bản hoặc bổ sung capability rõ ràng, không âm thầm đổi nghĩa lệnh cũ.

Giai đoạn 1 đã có [hợp đồng byte phiên bản 1 và vector APDU](../protocol/examples/stage-1.md), dùng AID tại `protocol/stage-1.properties`. Tài liệu đó chốt chính xác GET_STATUS, VERIFY_PIN, READ_PROFILE, END_SESSION, mã `6A86` cho P1/P2 sai và chính sách PIN sai định dạng; các lệnh giai đoạn sau bên dưới vẫn là thiết kế.

## Quy ước chung

- SELECT dùng lệnh ISO phù hợp và AID đã cấu hình. AID được ghi ở một nơi trong cấu hình/phần hằng số giao thức.
- Lệnh ứng dụng đề xuất dùng CLA 0x80; INS như bảng dưới; P1/P2 bằng 0 nếu đặc tả lệnh không quy định khác.
- Bản đầu chỉ dựa vào short APDU. Ngân sách dữ liệu mỗi phần đề xuất 160 byte, cần xác minh trên JCIDE.
- Số nhiều byte dùng big endian; chuỗi dùng UTF-8 và giới hạn theo số byte, không theo số ký tự.
- Ngày nghiệp vụ vé dự kiến dùng số ngày từ mốc 2000-01-01, được desktop chuyển đổi; hạn vé hết hiệu lực sau ngày kết thúc. Riêng ngày sinh trong protocol 2 phát hành hiện dùng year[2 big endian]/month[1]/day[1] theo `protocol/examples/stage-2-issuance.md`, không diễn giải như số ngày G1.
- TLV ứng dụng đơn giản: tag 1 byte, length 2 byte không dấu, value có đúng length byte. Đây không phải toàn bộ BER-TLV.
- Bộ giải mã từ chối trường bắt buộc thiếu, trùng tag, length vượt buffer và dữ liệu thừa không được phép.
- Applet nhận đủ dữ liệu vào, không giả định một lần setIncomingAndReceive luôn trả toàn bộ payload.

Trước triển khai, thêm ví dụ request/response dạng hex cho từng lệnh vào protocol/examples. Không ghi PIN hoặc khóa thật trong ví dụ.

## Danh sách lệnh

| INS | Lệnh | Giai đoạn | Điều kiện và kết quả |
| --- | --- | --- | --- |
| 0x10 | GET_STATUS | 1 | Trạng thái phát hành/khóa, số lần thử, protocolVersion và capability; không lộ hồ sơ |
| 0x11 | END_SESSION | 1 | Xóa xác thực, challenge và khóa phiên |
| 0x12 | GET_IDENTITY | 2 | Sau phát hành; metadata protocol 2 gồm handle và issuanceId, không trả hồ sơ/PIN |
| 0x20 | VERIFY_PIN | 1 | PIN đúng tạo quyền tạm; PIN sai giảm lượt thử |
| 0x21 | CHANGE_PIN | 2 và 3 | PIN cũ đúng; giai đoạn 3 đồng bộ khóa và dữ liệu mã hóa |
| 0x30 | READ_PROFILE | 1 | Sau PIN; chỉ trả trường được phép theo vai trò |
| 0x31 | UPDATE_PROFILE | 2 | Sau PIN; kiểm tra quyền từng trường |
| 0x32 | BEGIN_PROFILE_UPDATE | 2 | Bắt đầu staging hồ sơ/ảnh, khai báo độ dài và phiên bản |
| 0x33 | WRITE_PROFILE_CHUNK | 2 | Ghi theo offset hợp lệ, không vượt giới hạn |
| 0x34 | COMMIT_PROFILE_UPDATE | 2 và 3 | Chỉ kích hoạt bản mới khi đủ dữ liệu và hợp lệ |
| 0x35 | READ_PHOTO_CHUNK | 2 | Sau PIN, đọc theo offset và độ dài |
| 0x40 | INITIALIZE_CARD | 2 | Chỉ trong vòng đời phát hành, không cho khởi tạo lại thẻ hoạt động |
| 0x50 | TOP_UP | 2 | PIN mới, số tiền hợp lệ; giai đoạn 4 thêm quyền/chữ ký quầy |
| 0x51 | RENEW_PASS | 2 | PIN mới, khoảng ngày và tuyến hợp lệ; giai đoạn 4 thêm quyền/chữ ký quầy |
| 0x52 | VALIDATE_TRIP | 2 | PIN mới; xác định vé tháng hoặc trừ ví; giai đoạn 4 thêm chữ ký trạm |
| 0x53 | GET_TRANSACTION_RESULT | 2 | Tra cứu trạng thái giao dịch, có xác thực phù hợp vì kết quả chứa dữ liệu cá nhân |
| 0x60 | GET_CHALLENGE | 4 | Tạo ngẫu nhiên và ngữ cảnh mới; hủy challenge cũ |
| 0x61 | BEGIN_AUTHORIZED_REQUEST | 4 | Khai báo envelope giao dịch có chữ ký |
| 0x62 | WRITE_REQUEST_CHUNK | 4 | Nhận các phần theo thứ tự/offset đã chốt |
| 0x63 | EXECUTE_AUTHORIZED_REQUEST | 4 | Xác minh đầy đủ rồi gọi nghiệp vụ TOP_UP/RENEW_PASS/VALIDATE_TRIP |

Bản cuối không để TOP_UP/RENEW_PASS/VALIDATE_TRIP trở thành đường gọi trực tiếp bỏ qua envelope có chữ ký. Có thể giữ INS nhưng chỉ cho thực thi từ luồng đã được cấp quyền, hoặc từ chối các lệnh trực tiếp khi secureMode bắt buộc.

READ_PROFILE ở giai đoạn 1 dùng dữ liệu mẫu. INITIALIZE_CARD hoàn chỉnh chỉ bổ sung ở giai đoạn 2; công cụ tạo dữ liệu mẫu không được để thành cửa khởi tạo lại thẻ trong bản cuối.

## Mã kết quả đề xuất

| SW | Ý nghĩa |
| --- | --- |
| 0x9000 | Thành công |
| 0x63Cx | PIN sai, x là số lần thử còn lại |
| 0x6983 | PIN đã khóa; lần sai cuối có thể trả 0x63C0, lần sau trả 0x6983 |
| 0x6982 | Chưa đáp ứng xác thực hoặc quyền |
| 0x6985 | Trạng thái/vòng đời không cho thao tác |
| 0x6700 | Sai độ dài APDU |
| 0x6A80 | Payload hoặc giá trị không hợp lệ |
| 0x6D00 | INS không được hỗ trợ |
| 0x6E00 | CLA không được hỗ trợ |
| 0x6F00 | Lỗi nội bộ đã được xử lý và dọn phiên |

Mã nghiệp vụ như INSUFFICIENT_BALANCE, PASS_EXPIRED, ROUTE_NOT_ALLOWED, REPLAY_DETECTED, SIGNATURE_INVALID, RESULT_NOT_RETAINED được định nghĩa riêng trong payload kết quả có cấu trúc. Không dùng cùng một mã để che mất sự khác biệt giữa lỗi giao tiếp và giao dịch bị từ chối. Mỗi mã có thông báo tiếng Việt ở desktop.

## Mô hình dữ liệu logic

| Nhóm | Trường và giới hạn đề xuất |
| --- | --- |
| Kỹ thuật | protocolVersion, cardHandle ngẫu nhiên 16 byte, capabilities, lifecycle |
| Hồ sơ | Mã thẻ tối đa 24 byte UTF-8, tên tối đa 120 byte, ngày sinh, mã ưu tiên 1 byte |
| Ảnh | mimeType, tổng độ dài, phiên bản, nội dung tối đa 8 KiB nếu đủ bộ nhớ |
| Ví | balance 4 byte không dấu theo đồng, bị giới hạn bởi trần nghiệp vụ |
| Vé | Loại, ngày bắt đầu/kết thúc, tập tuyến nhỏ hoặc bitmask được đặc tả |
| Giao dịch | terminalId, transactionId 16 byte, counter 4 byte, loại, số tiền, tuyến/trạm, thời gian và kết quả |
| Mật mã | salt, phiên bản bộ thuật toán, IV/nonce, tag/MAC, khóa thẻ và khóa tin cậy thiết bị |

Không dựa vào Java int trên applet trước khi kiểm tra hỗ trợ. Nếu cần, biểu diễn số 4 byte bằng mảng và viết phép cộng, so sánh, trừ có kiểm tra tràn; desktop có thể dùng long. Khi counter hết miền giá trị thì dừng giao dịch và yêu cầu bảo trì, không quay về 0.

Những thông tin nghiệp vụ của chủ thẻ, bao gồm loại vé và hạn sử dụng, thuộc dữ liệu cần mã hóa. Số dư và bản ghi giao dịch cũng được đưa vào vùng dữ liệu nghiệp vụ mã hóa ở bản cuối. Metadata kỹ thuật tối thiểu phục vụ điều phối và xác thực được tách riêng, không chứa tên, ngày sinh hoặc mã thẻ hiển thị.

## Yêu cầu giao dịch có chữ ký

Envelope được encode theo một thứ tự cố định, ký đúng chuỗi byte đó, không ký lại dữ liệu hiển thị trên giao diện:

```text
domainSeparator | protocolVersion | cardHandle | terminalId
operation | transactionId | expectedCounter | challenge
timestamp | operationPayloadLength | operationPayload
```

operationPayload chứa số tiền hoặc thông tin vé/tuyến/trạm. Thẻ xác minh danh tính thiết bị, vai trò, chữ ký, challenge và bộ đếm trước khi giải quyết nghiệp vụ. Biên nhận ký bởi thẻ bao phủ mã giao dịch, digest yêu cầu, counter mới, kết quả và các trường cần đối chiếu.

Chữ ký RSA có thể lớn hơn một short APDU. Envelope dùng BEGIN/WRITE/EXECUTE; phần kết quả dài cũng phải đọc theo phần với offset và tổng độ dài. Giới hạn envelope đề xuất 1 KiB, cần điều chỉnh sau phép thử thuật toán.

## PIN và vòng đời một yêu cầu

Giai đoạn 1 cho phép một phiên xem hồ sơ sau PIN và có END_SESSION. Giai đoạn 2 trở đi, nghiệp vụ thay đổi tiền/vé phải tiêu thụ quyền PIN một lần. Trước mỗi lần VERIFY_PIN mới, xóa trạng thái xác thực cũ để PIN sai không kế thừa quyền trước đó.

Giai đoạn 4 dùng thứ tự: lấy challenge, tải envelope, xác thực PIN, EXECUTE. Sau khi đã tải xong, buffer yêu cầu bị đóng băng; chỉnh payload phải hủy quyền PIN và tạo lại ngữ cảnh. Khi thành công hoặc từ chối EXECUTE, tiêu thụ quyền PIN và challenge. Reset/deselect cũng hủy toàn bộ ngữ cảnh.

## Gửi lại và truy vấn kết quả

Desktop sinh transactionId trước khi gửi và ghi trạng thái PENDING mà không lưu PIN. Khi timeout, truy vấn kết quả trước, không tự sinh mã mới rồi thực hiện lại.

Thẻ lưu kết quả gần nhất cùng digest yêu cầu và counter. Nếu cùng transactionId và cùng digest đã commit, trả kết quả cũ; nếu cùng mã nhưng payload khác thì từ chối. Yêu cầu cũ ngoài vùng nhớ kết quả bị từ chối bởi counter/challenge và trả RESULT_NOT_RETAINED khi tra cứu; không hứa truy xuất lịch sử vô hạn trên thẻ.

Yêu cầu lặp không được thực thi như giao dịch mới. Truy vấn kết quả sau mất phiên yêu cầu xác thực lại. Sau commit nhưng trước khi ký/gửi biên nhận, thẻ vẫn phải có đủ dữ liệu để tạo lại biên nhận cho cùng kết quả.

## Ranh giới APDU và đồng bộ HTTP

APDU là hợp đồng JavaFX ↔ thẻ. HTTP `/api/v1` là hợp đồng JavaFX/web ↔ backend riêng, mô tả tại [tài liệu 11](11-website-quan-tri-va-dong-bo.md); chưa có endpoint triển khai. Web không gửi APDU. Giữ hợp đồng G1 phiên bản 1 hiện có, không sửa payload ngầm để phục vụ web. Chốt schema/capabilities G2 và OpenAPI trước khi viết hai phía.

- Dùng cardHandle cho registry; mã thẻ nghiệp vụ cố định sau phát hành. Reinstall thẻ giả tạo handle/vòng đời mới.
- TransactionId liên kết intent, kết quả thẻ, journal và DB; eventId là ID lần ghi sự kiện đồng bộ, không thay transactionId. Cập nhật hồ sơ có operationId/profileVersion riêng.
- Digest yêu cầu APDU được tính trên encoding chuẩn đã chốt; digest event HTTP là trường khác. Backend tự tính/kiểm tra, không tin cờ receiptValid từ client.
- Tách executionStatus, deliveryStatus và evidenceLevel. HTTP ACK chỉ xác nhận server nhận event, không xác nhận APDU thành công. G2 là TERMINAL_REPORTED; G4 mới RECEIPT_VERIFIED sau verify tại server.
- MVP cấp intent online và ghi SQLite PENDING trước APDU. Retry HTTP idempotent không thực thi lại APDU. UNKNOWN phải đối chiếu trước nghiệp vụ ghi tiếp theo; RESULT_NOT_RETAINED không biến thành thất bại chắc chắn.
- Snapshot cần observedAt, syncedAt, counter/profileVersion và provenance. Event cũ vẫn lưu lịch sử nhưng không kéo lùi snapshot. Backend không cung cấp SET_BALANCE, reset PIN hoặc raw APDU endpoint.
- Tuyệt đối không đồng bộ PIN/hash PIN, khóa riêng, khóa AES hoặc dump APDU. Snapshot hồ sơ có chủ đích dùng allowlist/quyền riêng, không upload tự động khi READ_PROFILE.
