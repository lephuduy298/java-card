# Protocol 2 mở rộng: hồ sơ, ảnh và đổi PIN

Ngày 01/12/2026. Giữ AID, SELECT, GET_STATUS, GET_IDENTITY và INITIALIZE theo [phát hành](stage-2-issuance.md). Status vẫn `02 lifecycle tries 03`; dùng GET_METADATA để phát hiện applet đã có phần mở rộng, applet cũ trả 6D00. Cần build/cài bản mới, không suy ra tính năng từ status cũ.

Tất cả INS dùng CLA80/P1=P2=0, short APDU, số nhiều byte big endian. UUID mã hóa 16 byte (hai long UUID), handle giữ nguyên qua mọi cập nhật. revision bắt đầu 1 sau INITIALIZE, tăng cho cả sửa hồ sơ, ảnh và đổi PIN, tối đa 32767. Khi hết revision từ chối ghi, không quay vòng.

| INS | Đầu vào | Đầu ra / quyền |
| --- | --- | --- |
| 13 GET_METADATA | Rỗng | revision:u16, photoLength:u16, maxPhotoLength:u16; không cần PIN |
| 14 GET_OPERATION | Rỗng | lastOperationId:16, kind:u8, revision:u16; không cần PIN, ID/kind bằng 0 nếu chưa ghi nghiệp vụ mới |
| 50 UPDATE_PROFILE | operationId:16, expectedRevision:u16, nameLength:u8, name:UTF8, year:u16, month:u8, day:u8, priority:u8 | PIN hợp lệ; commit hồ sơ + receipt; xóa quyền PIN sau thao tác |
| 51 CHANGE_PIN | operationId:16, expectedRevision:u16, newPin:6 ASCII digits | PIN cũ đã VERIFY; PIN mới + receipt cùng transaction; xóa quyền |
| 52 BEGIN_PHOTO | operationId:16, expectedRevision:u16, length:u16 | PIN hợp lệ; length1..2048; mở upload và xóa quyền PIN chung |
| 53 WRITE_PHOTO | offset:u16, chunk:1..253 byte | Chỉ upload đang mở, offset phải liên tiếp; desktop dùng chunk tối đa 220 byte |
| 54 COMMIT_PHOTO | operationId:16 | Chỉ đủ length và đúng upload ID; chuyển bank + receipt, đóng quyền upload |
| 55 READ_PHOTO | offset:u16, length:u8 | Cần PIN, length1..220; trả đúng đoạn ảnh đã commit |
| 56 ABORT_PHOTO | Rỗng | Hủy quyền upload, không thay ảnh đã commit; không giải quyết phiếu HTTP/journal |

PROFILE validation: tên1..120 byte UTF-8 hợp lệ, không ký tự ASCII điều khiển; ngày hợp lệ1900..2099 và ưu tiên0..3. Desktop/backend giới hạn ngày không ở tương lai. Không nhận mã thẻ mới trong UPDATE_PROFILE.

Ảnh dùng hai bank 2048 byte, hồ sơ hai bank180 byte; ghi bank tạm non-atomic, transaction chỉ đổi con trỏ/length/revision/receipt. BEGIN/WRITE không thay ảnh chính. Applet lưu byte ảnh; JavaFX chịu trách nhiệm kiểm tra ảnh nguồn JPEG/PNG và tạo JPEG nhỏ trước khi gửi. Applet chưa tự giải mã JPEG hoặc kiểm tra digest ảnh; đối chiếu SHA-256 thực hiện ở terminal, chứng cứ TERMINAL_REPORTED.

Một VERIFY cho một nghiệp vụ ghi; upload BEGIN/WRITE/COMMIT là cùng một nghiệp vụ. END_SESSION, SELECT/deselect và VERIFY tiếp theo hủy quyền upload. Lỗi lệnh maintenance cũng xóa quyền PIN/upload. GET_STATUS/METADATA/OPERATION không cấp thêm quyền. Sau đổi PIN, muốn đọc hồ sơ phải VERIFY PIN mới.

operationId không được zero hoặc trùng receipt hiện tại; expectedRevision phải đúng revision. Không gửi lại lệnh ghi khi mất ACK. GET_OPERATION chỉ giữ kết quả mới nhất; nếu không khớp, giữ journal và đối chiếu thủ công, không giả định thất bại. SW6982 thiếu quyền; 6985 version/lifecycle/receipt/upload không phù hợp; 6A80 dữ liệu sai; 6700 độ dài; 63Cx/6983 giữ ngữ nghĩa PIN cũ.

G2 chưa AES/chữ ký APDU; quyền staff/terminal HTTP không chứng minh quyền applet. Thử nguồn với API doubles không chứng minh rollback thực. [OwnerPIN.update](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacard/framework/OwnerPIN.html#update(byte%5B%5D,short,byte)) mô tả PIN mới dùng transaction khi có transaction; phải nghiệm thu trên kit2.2.1/JCIDE thực tế. Không lưu PIN thêm trong applet ngoài OwnerPIN và buffer tạm được xóa.
