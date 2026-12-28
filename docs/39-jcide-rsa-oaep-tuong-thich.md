# RSA-OAEP trên JCIDE Default

Đã kiểm tra trực tiếp runtime JCIDE Default tại máy phát triển: SELECT/GET_STATUS trả
9000, nhưng `Cipher.getInstance(ALG_RSA_PKCS1_OAEP, false)` trả
CryptoException.NO_SUCH_ALGORITHM (bước6, mã3). Việc build CAP thành công không chứng minh
simulator có triển khai cipher này.

Applet ưu tiên OAEP native nếu có. Nếu factory báo đúng NO_SUCH_ALGORITHM, applet dùng
phần đệm RSAES-OAEP SHA-1/MGF1-SHA-1 theo
[RFC8017 mục7.1.1](https://www.rfc-editor.org/rfc/rfc8017#section-7.1.1), rồi gọi phép RSA
của runtime. Modulus vẫn2048 bit, label vẫn rỗng, seed20 byte từ ALG_SECURE_RANDOM. Gói
mã hóa vẫn256 byte chứa đúng thông điệp TKEY53 byte; backend tiếp tục dùng nguyên
`RSA/ECB/OAEPWithSHA-1AndMGF1Padding`. Không đổi API cấp quyền hoặc kiểm tra AES-CMAC.
Mảng tạm chứa thông điệp/seed/đệm được xóa sau khi mã hóa. Nếu thiếu RSA, SHA-1 hoặc
nguồn ngẫu nhiên bảo mật thì cấp quyền vẫn bị từ chối.

GET_COUNTER_CREDIT_SUPPORT (INS18, CLA80, body rỗng) chỉ khởi tạo provider/bộ nhớ phụ,
không cấp khóa thẻ, phát hành hồ sơ hay nạp tiền. Phản hồi5 byte:
version1, bước lỗi1 byte, mã nguyên nhân2 byte, portableOaep1 byte. Bước0/mã0 nghĩa là
đủ provider. Host cũng đọc được phản hồi4 byte của CAP chẩn đoán trước.

| Bước | Thành phần |
| --- | --- |
| 1, 2, 9 | Bộ nhớ tạm |
| 3 | AES-128 key |
| 4 | RSA-2048 public key |
| 5 | AES-ECB |
| 6 | RSA cipher |
| 7 | Nguồn ngẫu nhiên bảo mật |
| 8 | SHA-1 cho OAEP |

Kiểm tra provider bằng `tools/desktop.ps1 probe -CreditSupport -Reader 0`; không nhập PIN.
JCIDE dùng **F7** để Build All Packages, **Ctrl+F8** để Run, **F8** để Debug; **F5** là Go
trong phiên debug đang tạm dừng. Nếu editor báo file thay đổi ngoài chương trình, tải lại
file nguồn trước khi build. Bản nguồn JCIDE là `card-applet/src/vn/transport/card/TransportApplet.java`.
Script build chỉ đồng bộ bản nguồn này khi nội dung thực sự thay đổi.

Source harness chạy cả chế độ OAEP native và chế độ thiếu native; cả hai phải giải mã
được bằng cipher JCA của backend và vượt qua các kiểm tra quyền nạp/biên nhận/giới hạn ví.
Kiểm tra provider trên JCIDE không thay thế kiểm thử cấp khóa thực tế.

`integration-tests/CreditEnrollmentPcscSmoke.java` là kiểm thử cấp khóa thực tế có cờ xác
nhận rõ ràng. Chỉ chạy khi được phép dùng thẻ thử trống riêng: nó tạo khóa tạm trong thẻ
và cần khởi động lại simulator sau đó. Nó không gọi INITIALIZE, VERIFY_PIN, TOP_UP hoặc
backend. Không chạy kiểm thử này trên thẻ đang có dữ liệu.
