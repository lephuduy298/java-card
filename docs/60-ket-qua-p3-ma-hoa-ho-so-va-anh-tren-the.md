# P3 — mã hóa hồ sơ và ảnh trên thẻ

Phạm vi được người dùng duyệt: triển khai P3 hồ sơ/ảnh, kiểm thử đầy đủ, chốt trước nếu có thay đổi ngoài kế hoạch. Tiếp nối [P2 gói K/PIN](59-ket-qua-p2-goi-khoa-k-va-pin.md), giữ PBKDF2 10.000 vòng và [layout P1](../protocol/encrypted-storage.md). Thực hiện trên nhánh hiện có `feature-v1`, giữ nguyên các thay đổi có sẵn, không commit/stash/revert.

## Phần triển khai

Đã thêm `EncryptedRecordStore`, chuyển hai bank hồ sơ từ180 lên256 byte/bank, hai bank ảnh từ2.048 byte rõ lên3.072 byte bản ghi/bank, và thêm hai manifest ảnh96 byte. Không còn field/mảng persistent chứa bản hồ sơ hoặc ảnh rõ trong các đường này. Hồ sơ vẫn chứa mã hiển thị, tên, ngày sinh, loại ưu tiên, SĐT theo TLV hiện tại, nhưng được mã hóa trước khi ghi EEPROM.

Mỗi bản ghi theo format v1: header32, IV16 ngẫu nhiên mới, AES-128-CBC/PKCS#7, CMAC16. CMAC dùng Kmac độc lập với Kenc và bao phủ domain lưu trữ, cardHandle, type, generation, UUID, chỉ số/tổng chunk, độ dài, IV và ciphertext. Header được so với metadata đã chọn; kiểm MAC và padding trước khi trả hoặc sử dụng bản rõ. Sai dữ liệu trả6984, không fallback sang bản rõ.

Các đường đọc ưu tiên/cước, hồ sơ, SĐT/account proof và sửa hồ sơ đều đọc từ bản ghi mã hóa. Đọc trường nhỏ giải mã theo block vào workspace hiện có; không thêm bản hồ sơ rõ180 byte trong RAM hoặc EEPROM. Sửa hồ sơ giữ mã hiển thị/SĐT cũ khi payload không thay SĐT; bản rõ tạm được lắp trong APDU buffer và phần SĐT cần giữ trong creditWork ở riêng đường sửa hồ sơ. Hai vùng được xóa sau khi mã hóa hoặc lỗi. Không dùng creditWork làm scratch trong đường tài chính đang giữ authorization/proof.

Ảnh giữ giới hạn2.048 byte rõ, chia tối đa12 chunk176 byte. Chunk APDU bên ngoài giữ hợp đồng offset/length hiện có; adapter chia/ghép khi một yêu cầu đi qua nhiều chunk lưu trữ. Mỗi phần ảnh tạm cũng được mã hóa ngay vào bank chưa active, không staging ảnh rõ trong EEPROM. Chunk cuối chưa đủ được đọc/kiểm tra rồi nối thêm trong APDU buffer trước khi mã hóa lại với IV mới.

Manifest mã hóa chọn tổng độ dài và số chunk. Commit kiểm tra đủ toàn bộ chunk, UUID/generation/index/count/độ dài và ghi manifest trước. Transaction chỉ chuyển bank, metadata chọn và receipt/revision; dữ liệu ciphertext lớn đã ghi ngoài transaction. Hồ sơ/ảnh cũ vẫn active nếu upload thiếu, chunk hỏng hoặc transaction bị hủy. Đổi/reset PIN giữ nguyên K nên không ghi lại ciphertext hồ sơ/ảnh.

Ảnh quản trị vẫn phải đúng grant/content authenticator hiện có. Kiểm tra CMAC nội dung thực hiện streaming trên các chunk đã giải mã; lưu state CMAC authority48 byte trong maintenanceProof trong thời gian storage crypto dùng chung ECB/workspace, rồi khôi phục state. Không thay khóa authority, định dạng proof hoặc chính sách quyền. Metadata chọn gồm UUID/generation kỹ thuật, không chứa tên/SĐT/ngày sinh/ảnh rõ.

## Bộ nhớ

Sau khi khởi tạo mật mã hiện có:300 byte transient trống. Sau P2/P3, đọc/ghi hồ sơ và ảnh tối đa, đổi/reset PIN và các ca rollback: **125 byte** trống trên VM native đã đo. Không thêm transient array/provider/key mới ngoài ngân sách P1/P2. Commit buffer trở lại512 byte sau transaction; các transaction P3 thực tế đã commit/abort thành công trên native. Không dùng con số này để khẳng định chính xác lượng commit buffer dùng tại thời điểm giữa transaction.

Payload vùng hồ sơ/ảnh/manifest là `512 + 6144 + 192 = 6848` byte, thay cho hai hồ sơ rõ và hai ảnh rõ cũ; root kỹ thuật UUID/generation bổ sung36 byte. Gói K/PIN và các vùng nghiệp vụ khác giữ phạm vi P2. Getter EEPROM native trả32767 có giới hạn, không suy ra chính xác dung lượng còn trống.

## Kiểm thử và bằng chứng

Ca mới được chạy trước triển khai và thất bại đúng vì thấy tên UTF-8 trong profile persistent (`.local/plan54/p3/red.log`). Sau chuyển store, toàn bộ source suite và nhóm P3 đạt.

| Nhóm | Nội dung xác minh |
| --- | --- |
| Đối chiếu độc lập | JCA xác minh CMAC và giải mã hồ sơ, từng chunk ảnh, manifest; không chỉ gọi hàm ghi rồi dùng chính helper đọc lại |
| Ảnh tối đa | 2.048 byte, host chunk1/175/176/177/220; nguồn còn kiểm chunk253 tương thích khả năng APDU cũ; đọc220 byte tại offset0/1/175/176/177/351/352/1828 tùy bộ thử |
| Padding/ảnh nhỏ | Nguồn kiểm kích thước1/15/16/175/176/177/2047/2048, đọc byte cuối và giải mã chunk cuối bằng JCA |
| Toàn vẹn | Sửa header/type/generation/index/count/length/UUID/IV/ciphertext/tag, đổi vị trí chunk và sửa manifest bị từ chối; không trả bản rõ một phần |
| Phục hồi nguồn | Upload thiếu hoặc staged ciphertext hỏng giữ bank active cũ; đổi PIN/reset giữ K và dữ liệu; không tìm thấy tên/đoạn ảnh rõ trong các bank hồ sơ/ảnh |
| Native thật | Đúng helper sản phẩm trên VM JCIDE riêng; hủy transaction phát hành/PIN/reset/hồ sơ/ảnh, đọc lại trạng thái cũ và retry; proof/receipt giữ sau mất ACK mô phỏng bằng reselect |
| Native quản trị | Sửa hồ sơ giữ SĐT, ảnh2048 với content-CMAC streaming thành công/sai nội dung, abort commit ảnh và retry, durable proof |
| Hồi quy applet | Hồ sơ/ảnh, wallet/travel/bookings/pricing, trạm không PIN, grant quầy, account proof/SĐT, OAEP và toàn bộ P2 |
| Desktop |159 test, không fail/error/skip |
| Backend/MySQL thử |89 test gồm21 integration mã hóa và68 unit, không fail/error/skip |
| API/bridge/DB/app nguồn | Phát hành, tiền/vé, quyền/UUID/replay, trạm không PIN, mất APDU/HTTP ACK/journal mở lại, sửa hồ sơ/ảnh, reset/đổi PIN giữ tiền |
| Browser |2 Playwright ADMIN/USER với API thật, hồ sơ/ảnh/báo cáo/lịch sử và quyền |
| CAP |Kit2.2.1, 0 lỗi/0 cảnh báo; hai cây nguồn đồng bộ |

Native runner dùng `-KeyStoreTest` để chạy cả bộ P2 và P3. INS chẩn đoán đọc/mutate bank và chèn abort chỉ được thêm vào bản sao nguồn trong `.local`, không có trong nguồn/CAP sản phẩm. Một lượt bộ thử admin abort ban đầu đặt lệnh debug sau grant khiến capability bị hủy đúng theo hợp đồng; đã chuyển bật fault trước grant, không sửa chính sách sản phẩm. Converter cũ cần cast short cho phép chia chunk; đã sửa tương thích kit, không đổi kích thước hoặc thuật toán.

Log trong `.local/plan54/p3/`: `red.log`, `profile-photo.log`, `source-verified.log`, `native.log`, `cap-build.log`, `desktop.log`, `backend.log`, `end-to-end.log`, `workspace-verification.log`. Kết quả cuối chỉ được chốt sau khi kiểm tra các log này. Review chỉ đọc riêng P3 không phát hiện lỗi chặn; đề nghị thêm native admin photo đã được đưa vào bộ thử.

```powershell
./tools/test-applet.ps1
./tools/test-native-storage-crypto.ps1 -KeyStoreTest
./tools/build-applet.ps1 -KitRoot C:/JavaCardKit
./tools/desktop.ps1 test
./tools/test-encrypted-end-to-end.ps1
```

## Phạm vi còn lại

P3 chuyển hồ sơ/ảnh và mọi đường sử dụng chúng sang encrypted store. **Ví/vé/bookings/receipt và các bản sao nghiệp vụ tài chính vẫn thuộc P4**, chưa được chuyển trong lượt này; category nằm trong receipt pricing cũng là bản sao tài chính cần xử lý ở P4. Không tuyên bố toàn bộ dữ liệu trên thẻ đã mã hóa xong.

Không migration dữ liệu DB/thẻ cũ, không thay cấu hình/phiên JCIDE hoặc cài CAP mới vào thẻ đang dùng. Kiểm thử native chỉ chạy VM mới riêng rồi tự dừng. Chưa thử mất điện vật lý hoặc thẻ phần cứng; abort transaction/reselect và lỗi phản hồi trong harness không thay cho mất điện thật. Chưa chạy Android instrumentation/JavaFX UI bằng tay ở P3. Nhận diện capability lưu trữ và UI lỗi mới thuộc mốc host sau; P3 giữ payload nghiệp vụ hiện tại.
