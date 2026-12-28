# Kết quả native và tối ưu RAM RSA-OAEP

Ngày kiểm tra: 25/12/2026. Phạm vi được người dùng duyệt: **tối ưu buffer RSA-OAEP trước, kiểm thử đầy đủ các luồng liên quan; mọi thay đổi khác phải chốt riêng**.

## Thay đổi đã thực hiện

Trong hai cây nguồn `TransportApplet.java`, bỏ mảng transient `creditOaepWork` 256 byte. Nhánh OAEP portable mượn `apdu.getBuffer()` qua tham số phương thức trong lúc đóng gói khóa, không lưu tham chiếu tới APDU buffer trong field. Vùng 256 byte này được xóa trong `finally` cả khi thành công và khi RSA phát sinh lỗi. Nhánh OAEP native giữ nguyên cách xử lý.

Giữ RSA-2048, OAEP SHA-1/MGF1-SHA-1, message 53 byte, binding, khóa nạp, UUID và payload APDU hiện có. Không thay thuật toán hoặc bổ sung đường bỏ qua xác thực. Bộ đệm APDU nhỏ hơn 256 byte bị từ chối bằng `6A84` trước khi tạo OAEP trong vùng mượn; môi trường native đang kiểm tra đáp ứng kích thước này.

Các thay đổi đi kèm chỉ phục vụ kiểm thử: thêm kiểm tra không cấp phát được mảng 256 byte, xóa bộ đệm sau lỗi, thử lại và tương thích JCA; cập nhật ca lỗi cũ vốn giả định luôn phải cấp phát mảng OAEP riêng. Không thay backend, web, Android hoặc giao thức nghiệp vụ trong bước tối ưu này.

## Kết quả đo native

Chạy chính `jcvm_Default.exe` đi kèm JCIDE, bằng tiến trình thử mới trên cổng `19025`, cùng các cổng phụ riêng. Không dùng reader PC/SC của phiên người dùng, không dừng/reset/cài CAP lên phiên JCIDE hiện tại. Script tự dừng VM thử sau kiểm tra.

CAP đo bộ nhớ được tạo từ nguồn nghiệp vụ với một lệnh đọc bộ nhớ bổ sung **chỉ trong bản thử ở `.local`**. Lệnh đo không có trong nguồn/CAP nghiệp vụ được build thông thường.

| Thời điểm | Trước tối ưu | Sau tối ưu |
| --- | ---: | ---: |
| RAM transient còn lại sau constructor | 848 byte | 848 byte |
| Sau khởi tạo provider và buffer mật mã nghiệp vụ | 44 byte | **300 byte** |
| Sau cấp khóa RSA-OAEP thực tế | Chưa đo ở baseline | **300 byte** |
| Commit buffer còn lại | 512 byte | 512 byte |

Tiết kiệm đo được: **256 byte RAM transient**. Getter EEPROM trả 32767, có thể là giá trị bị giới hạn; không suy ra dung lượng EEPROM thực chỉ từ số này. 300 byte trống chưa chứng minh đủ ngân sách cho toàn bộ gói K và encrypted record store.

Native đã upload modulus RSA thử, cấp gói khóa, đọc hai chunk envelope và giải mã bằng JCA độc lập: đúng `TKEY`, phiên bản và 32 byte binding. Yêu cầu cấp lại khóa bị từ chối đúng `6985`; không in giá trị khóa ra log.

## M0 native

Các phép kiểm tra trên CAP chẩn đoán độc lập đã đạt:

- SHA-256; AES-CBC encrypt/decrypt; AES-CMAC; HMAC/PBKDF2-SHA-256 so với vector/tham chiếu độc lập.
- Secure RNG, transient AES key, tự xóa RAM/key khi deselect/reselect.
- `OwnerPIN.update` rồi abort transaction khôi phục PIN cũ trong ca thử native.
- PBKDF2 10.000 vòng khớp JCA, thời gian một yêu cầu benchmark khoảng 150 ms trong các lượt đã chạy. Đây là số đo thử, **chưa phải quyết định số vòng cho sản phẩm**.

Đây là runtime native của simulator, không phải Java Card API doubles. Chưa có bằng chứng power-loss thật, ngân sách bản applet mã hóa cuối hoặc phần cứng thẻ vật lý.

## Kiểm thử hồi quy cho bước tối ưu

| Bộ kiểm tra | Kết quả |
| --- | --- |
| Applet nguồn | Toàn bộ nhóm trong `tools/test-applet.ps1` đạt, gồm native/portable OAEP, tiền/vé, PIN, quản trị và trạm |
| Ca RAM/OAEP bổ sung | Đạt: không cần mảng 256 byte; OAEP/JCA đúng; xóa buffer khi thành công/lỗi RSA; buffer APDU ngắn trả `6A84`; lỗi giữ thẻ trống và retry thành công |
| M0 nguồn | 28 kiểm tra đạt |
| Backend/MySQL thử | **89/89**: 21 integration MySQL mã hóa + 68 unit, không fail/error/skip |
| Desktop | **159/159**, không fail/error/skip |
| API → MySQL mã hóa → bridge → applet nguồn | Đạt: nạp/mua vé, thiếu tiền, ownership/UUID, bus/metro không PIN, mất APDU/HTTP ACK và journal mở lại không ghi tiền lần hai; sửa hồ sơ/ảnh, reset/đổi PIN giữ số dư |
| Browser ADMIN/USER | **2/2** đạt, API thật; hồ sơ/ảnh, số dư/lịch sử, báo cáo và quyền USER |
| Android | Unit/lint thành công; một số task dùng kết quả cache. Không chạy instrumentation hoặc cài lại app đang dùng |
| CAP nghiệp vụ | Kit 2.2.1: **0 lỗi, 0 cảnh báo**; hai cây nguồn đồng nhất |

Bằng chứng trong `.local/plan54/ram-optimization/`: `before-budget.txt`, `native.log`, `applet-verified.log`, `m0-source.log`, `backend.log`, `desktop.log`, `end-to-end.log`, `android.log`, `cap-build.log`. Ca kiểm tra mới được chạy trước sửa và thất bại đúng `9000` kỳ vọng / `6A84` thực tế (`red.log`), sau sửa đã đạt.

## Chạy lại môi trường thử

```powershell
./tools/test-native-storage-crypto.ps1 -BusinessBudget
./tools/test-applet.ps1
./tools/test-storage-crypto.ps1 source
./tools/test-encrypted-end-to-end.ps1
```

Native runner từ chối khi cổng thử đang được dùng, xác nhận PID sở hữu cổng và chỉ nạp CAP vào VM thử mới. Dùng [GlobalPlatformPro v25.10.20 chính thức](https://github.com/martinpaljak/GlobalPlatformPro/releases/tag/v25.10.20), kiểm SHA-256 trước khi dùng; secure channel do thư viện thực hiện. File dependency chỉ nằm trong thư mục ignored `.local`.

## Trạng thái tiếp theo

**Bước tối ưu RAM đã hoàn tất. Chưa tích hợp mã hóa dữ liệu persistent hoặc gói K/PIN vào applet.** Cập nhật tiếp theo: người dùng đã duyệt riêng P1 đo/chốt RAM; [kết quả P1](57-ket-qua-p1-bo-tri-ram-ma-hoa-the.md) ghi 175 byte footprint crypto mới, còn 125 byte và layout thử đạt. Chưa bắt đầu tích hợp nghiệp vụ sau P1. Giữ nguyên DB cũ, cấu hình các app và phiên JCIDE hiện tại; không tự cài CAP mới vào phiên đó.
