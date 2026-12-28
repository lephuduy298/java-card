# P2 — gói khóa K và PIN, PBKDF2 10.000 vòng

Ngày thực hiện: 25/12/2026. Người dùng duyệt P2 gói K/PIN, chọn **10.000 vòng** cho demo và yêu cầu kiểm thử đầy đủ trong phạm vi này. Không triển khai migration DB hoặc thay các luồng sản phẩm ngoài phạm vi P2.

## Kết quả triển khai

Đã thêm `CardKeyStore` vào hai cây nguồn applet và nối với phát hành, VERIFY_PIN, đổi PIN, reset PIN quản trị và lifecycle phiên. K gồm hai khóa AES-128 ngẫu nhiên độc lập, tổng32 byte. Có hai slot gói PIN và một gói hệ thống, mỗi gói112 byte theo [đặc tả](../protocol/encrypted-storage.md).

- Phát hành sinh K, hai system key riêng, salt/IV ngẫu nhiên, tạo hai đường mở cùng K. Chỉ publish trạng thái gói cùng transaction phát hành/PIN; phát hành bị hủy vẫn là thẻ trống và có thể thử lại.
- VERIFY_PIN kiểm OwnerPIN/retry/lock trước, rồi dùng PBKDF2-HMAC-SHA-25610.000 vòng, salt16, đầu ra32 để mở gói PIN. Tách đầu ra thành hai AES key bọc ENC/MAC. Kiểm CMAC trước giải mã và kiểm padding trước nạp K.
- Đổi PIN dùng K của phiên PIN hợp lệ, tạo salt/IV mới và gói vào slot chưa active; commit `OwnerPIN.update`, con trỏ/generation và receipt/revision cùng nhau. K và gói hệ thống giữ nguyên.
- Sau commit xóa gói PIN cũ; sau abort xóa gói mới chưa active. SELECT tiếp theo cũng dọn slot chưa active để phục hồi nếu gián đoạn xảy ra trước bước xóa. Không xóa gói đang được con trỏ đã commit chọn.
- Reset giữ nguyên grant/CMAC/nonce/UUID/revision hiện có, mở K qua gói hệ thống rồi tạo gói PIN mặc định111111. Reset được cả khi PIN đang khóa; bật bắt buộc đổi PIN và giữ tiền/vé. Đường này không tạo phiên khách hàng.
- END_SESSION, deselect/select, PIN sai/bị khóa, VERIFY không hợp lệ, lỗi gói khóa và lỗi crypto/write kết thúc phiên sẽ xóa working key và scratch theo ngữ cảnh. Các lỗi đọc/tra cứu vốn giữ phiên PIN, ví dụ không có receipt6A88 hoặc đối chiếu proof không khớp, giữ hợp đồng cũ; không tự đổi chính sách phiên của các luồng đó.

Khóa dẫn xuất/PIN/K rõ dùng transient key objects, incoming và APDU buffer cục bộ; không lưu tham chiếu APDU vào field, không thêm mảng scratch lớn. Khi rewrap, raw K32 ở APDU224..255 trong thời gian KDF; vùng này được xóa ở `finally`. Request còn cần được phục hồi từ đầu APDU sau KDF và được `process.finally` xóa khỏi incoming. System key nằm trong key object persistent độc lập với authority creditKey và khóa MySQL.

`CardKeyStore.prepare()` khởi tạo provider/key từng phần có kiểm tra null, để lỗi provider có thể được từ chối và thử lại mà không liên tục cấp lại những phần đã thành công. Generation hiện hỗ trợ1..32767, encode trong trường u32 của format; đạt giới hạn thì từ chối đổi tiếp bằng6985, không wrap về0. Mọi PIN envelope P2 phải đúng10.000 vòng; header/salt/IV/ciphertext/tag sai trả6984, không fallback.

**P2 không mã hóa hồ sơ, ảnh, ví/vé hoặc receipt lưu trên thẻ.** Những dữ liệu này vẫn dùng cấu trúc nghiệp vụ cũ cho tới P3/P4. Vì thế chưa được mô tả toàn bộ mã hóa trên thẻ là hoàn thành. Bộ thử native dùng thẻ mới riêng; không nạp CAP mới vào thẻ/phiên JCIDE đang có dữ liệu và không chuyển dữ liệu cũ.

## Kiểm thử

| Bộ kiểm tra | Kết quả |
| --- | --- |
| Build CAP nghiệp vụ bằng kit2.2.1 | 0 lỗi, 0 cảnh báo; hai cây nguồn được đồng bộ |
| Toàn bộ nhóm source applet | Đạt: hồ sơ/ảnh, wallet, travel, bookings, pricing, trạm, PIN, account proof, grant quầy, OAEP và nhóm P2 mới |
| P2 source/JCA | Gói PIN khớp CMAC/JCA và giải mã ra K32; 19 trường header/salt/IV/ciphertext/tag bị sửa đều bị từ chối; K mới cho lần phát hành mới; đổi/reset giữ K và gói hệ thống |
| Lỗi provider nguồn | Không có SHA256/CBC/transient AES key: từ chối phát hành, thẻ vẫn trống; bỏ lỗi rồi thử lại đạt |
| Lỗi AES khi rewrap nguồn | Gói active/PIN cũ giữ nguyên, working key/input/MAC/APDU raw-key vùng256 được xóa; thử lại đạt |
| P2 native JCIDE | Chạy đúng CardKeyStore sản phẩm trong bản CAP thử có instrumentation; envelope được kiểm CMAC và giải mã bằng JCA độc lập |
| Native transaction | Chèn abort trước commit của phát hành, đổi PIN và reset: OwnerPIN, con trỏ/generation, trạng thái phát hành và kết quả còn nhất quán; thử lại thành công |
| Native/source dọn slot | Gói PIN cũ sau commit và gói mới sau abort đều được xóa; gói active cũ vẫn dùng được khi abort |
| Native PIN/reset | PIN sai/khóa bị từ chối; reset PIN bị khóa; bắt buộc đổi PIN111111; đổi lần đầu; K giữ nguyên xuyên suốt |
| Native phục hồi/clear | Proof reset đọc lại ổn định như khi mất ACK; gói hệ thống lỗi bị từ chối và có thể thử lại; END_SESSION, VERIFY không hợp lệ và reselect xóa working key |
| Desktop | 159/159 test đạt, không fail/error/skip |
| Backend/MySQL thử | 89/89 đạt:21 integration trên MySQL mã hóa thử3311 +68 unit |
| API → MySQL thử → bridge → applet nguồn | Đạt: phát hành, tiền/vé, quyền/UUID/replay, bus/metro không PIN, mất APDU/HTTP ACK/journal mở lại không ghi tiền hai lần; sửa hồ sơ/ảnh, reset/đổi PIN giữ tiền |
| Browser ADMIN/USER | 2/2 Playwright đạt với API thật trong harness thử |

Test wallet-counter boundary được setup trực tiếp tại32765 rồi kiểm32766,32767, replay và từ chối vượt biên, thay cho lặp VERIFY/KDF32.767 lần. Các phép carry đã có ca riêng. Đây là chỉnh bộ thử để tránh lặp hàng trăm triệu bước KDF; không thay số vòng hoặc logic counter sản phẩm. Các script compile/harness đã thêm helper mới.

Một lượt backend ban đầu không chạy ca nào do selector test sai; đã sửa selector và chạy lại89 ca đạt. Các lượt hồi quy đã phát hiện việc đóng phiên quá rộng làm đổi hành vi đọc/proof; bản cuối giữ quy tắc cũ và chỉ đóng phiên theo lỗi/đường nghiệp vụ liên quan như mô tả trên. Không thay hợp đồng host để xử lý khác biệt này.

## Bộ nhớ và môi trường

Native VM sau crypto nghiệp vụ/RSA enrollment:300 byte transient trống. Sau phát hành P2 và sau toàn bộ đổi/reset, corrupt/rollback: **125 byte**; commit buffer trở lại512 byte sau các transaction. Không cấp scratch mới ngoài175 byte provider/working-key footprint đã đo ở P1. Getter EEPROM vẫn capped32767; không suy ra dung lượng còn trống chính xác.

Runner tạo VM riêng trên19025 và các cổng phụ riêng, nạp CAP thử bằng secure channel và tự dừng VM. Debug INS2F và fault injection chỉ được chèn vào bản sao nguồn trong `.local`; không có trong source/CAP nghiệp vụ. Runner không đọc key value ra log. Không truy cập reader PC/SC hoặc thay cấu hình DB/app đang dùng.

Đây là nghiệm thu demo trên simulator native và source/API/browser harness. Chưa chạy mất điện thật/thẻ vật lý, Android instrumentation hoặc UI JavaFX bằng tay trong P2. Các ca mất phản hồi đã nêu có trong harness; chúng không đồng nghĩa với mất điện thật. Lệnh nhận diện storage/host UI mới và encrypted record store vẫn thuộc các mốc sau, không tự bổ sung vào P2.

## Bằng chứng và chạy lại

Log trong `.local/plan54/p2/`: `source-verified.log`, `native-keys.log`, `cap-build.log`, `desktop.log`, `backend-verified.log`, `end-to-end.log`, `workspace-verification.log`.

```powershell
./tools/test-applet.ps1
./tools/test-native-storage-crypto.ps1 -KeyStoreTest
./tools/build-applet.ps1 -KitRoot C:/JavaCardKit
./tools/desktop.ps1 test
./tools/test-encrypted-end-to-end.ps1
```

Không cài CAP vào phiên JCIDE hiện tại để chạy các lệnh này. Native runner sử dụng VM thử riêng; source/end-to-end dùng applet nguồn và DB thử, không dùng thẻ hiện tại.
