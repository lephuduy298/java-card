# Định dạng mã hóa trường MySQL — phiên bản 1

Trạng thái: **đã tích hợp vào service/SQL qua profile `encrypted`**, với schema mới và kiểm thử MySQL thật. Profile mặc định và database cũ được giữ nguyên; không chuyển dữ liệu DB cũ. Bật profile mới mới sử dụng đường lưu trữ mã hóa. Xem [báo cáo triển khai](../docs/55-ket-qua-trien-khai-ma-hoa-mysql.md) về phạm vi và bằng chứng.

`DatabaseCipher` dùng JCA `AES/GCM/NoPadding`, khóa 256 bit, nonce ngẫu nhiên 12 byte và tag 16 byte. `StorageConfiguration` nạp key ring tường minh khi bật profile; không có khóa mặc định hoặc tự sinh khóa khi startup.

## Envelope nhị phân

| Offset | Độ dài | Giá trị |
| --- | --- | --- |
| 0 | 4 | ASCII `TDBC` |
| 4 | 1 | Phiên bản `01` |
| 5 | 1 | Số byte key ID, từ 1 đến 32 |
| 6 | n | Key ID ASCII, chỉ chữ/số/`_`/`-` |
| 6+n | 12 | Nonce GCM |
| 18+n | còn lại | Ciphertext và tag GCM 16 byte ở cuối |

AAD gồm header đến hết key ID, rồi ba trường length-prefix: `tableLength:u16 | tableUTF8 | rowIdLength:u16 | rowIdUTF8 | fieldLength:u16 | fieldUTF8`. Số nguyên big-endian. Tên bảng/trường tối đa 64 ký tự ASCII theo quy tắc định danh, row ID tối đa 256 byte UTF-8.

Một envelope không được chuyển sang trường, bản ghi hoặc bảng khác rồi vẫn giải mã thành công. Đổi header/nonce/ciphertext/tag bị từ chối; không trả dữ liệu rõ một phần và không có nhánh đọc chuỗi rõ như phương án dự phòng.

Chuỗi lưu ở cột text dùng `tdb1:` rồi Base64 URL không padding của envelope nhị phân. Dữ liệu NULL vẫn là NULL; dữ liệu rỗng có envelope và tag hợp lệ. Giới hạn payload của lớp nền là 16 MiB; các giới hạn nghiệp vụ nhỏ hơn, như ảnh 2 KiB, vẫn phải kiểm tra ở service.

## Chỉ mục tra cứu

`HMAC-SHA-256(lookupKey, domainLength:u8 | domainASCII | valueLength:u32 | normalizedValueUTF8)`, kết quả hex thường 64 ký tự. Miền tra cứu tối đa 64 ký tự, giá trị được chuẩn hóa ở service trước khi gọi. Ví dụ SĐT đi qua PhoneNumbers trước; hàm mật mã không tự đoán cách chuẩn hóa tên/điện thoại.

Các miền hiện dùng: `phone` nhận SĐT đã chuẩn hóa; `login` nhận `PhoneNumbers.login` rồi lowercase `Locale.ROOT` trong profile mã hóa; `card_code` nhận mã thẻ uppercase đã trim. Cách chuẩn hóa này giữ đăng nhập/tra mã không phân biệt hoa thường của schema cũ. `login_value` vẫn giữ cách viết tên tài khoản để hiển thị.

Khóa lookup tách khỏi toàn bộ khóa mã hóa; constructor từ chối dùng cùng vật liệu khóa. Chỉ mục hỗ trợ so khớp chính xác và UNIQUE. Tìm gần đúng tên/mã thẻ và tổng hợp tiền được thực hiện sau khi truy vấn theo quyền/metadata và giải mã; lọc trước phân trang. Không dùng SQL SUM/LIKE trên ciphertext để tính số liệu nghiệp vụ.

## Key ring

`DatabaseKeyRing.load(path)` đọc file tường minh ngoài MySQL, tối đa 64 KiB:

```properties
format=1
active=v1
data.v1=<base64 của khóa AES-256>
lookup=<base64 của khóa HMAC riêng 256 bit>
```

Các chỗ `<...>` là mô tả, không phải khóa có thể chạy. Có thể giữ nhiều `data.<id>` để đọc envelope của key ID cũ và chọn một ID đang hoạt động để ghi mới. Chưa có công cụ chuyển khóa/migration database trong mốc lớp nền.

`createNew(path)` chỉ dành cho bước cấp khóa tường minh, dùng CREATE_NEW để không ghi đè và fsync trước khi trả về. Trên POSIX tạo file `0600`; trên Windows kế thừa ACL của thư mục chứa khóa, không tự thay ACL vì tài khoản dịch vụ/restricted token có thể cần các SID riêng. Trước khi cấp khóa vận hành trên Windows, phải chuẩn bị thư mục có quyền đọc phù hợp chỉ cho các tài khoản vận hành/backend cần thiết. Filesystem không hỗ trợ POSIX/ACL bị từ chối. Không tự gọi hàm này khi startup hoặc khi không tìm thấy key ring.

Giữ key ring ngoài database và không commit. Trong đợt kiểm thử chỉ tạo file khóa ngẫu nhiên tạm thuộc test, không tạo khóa vận hành. Cần giữ đúng key ring để đọc lại dữ liệu sau restart.

## Chạy kiểm thử lớp nền

```powershell
./tools/test-database-crypto.ps1
```

Bộ này chỉ chạy unit test, không khởi động Spring context, không kết nối MySQL và không chạy Flyway. Tích hợp MySQL chạy bằng `tools/test-encrypted-mysql.ps1`; hành trình API/desktop/bridge/applet nguồn và web chạy bằng `tools/test-encrypted-end-to-end.ps1`. Trình tự và nghiệm thu theo [kế hoạch 54](../docs/54-ke-hoach-trien-khai-day-du-va-kiem-thu-ma-hoa.md). Không triển khai công cụ chuyển dữ liệu DB cũ.
