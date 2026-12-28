# P1 — kết quả đo và bố trí RAM cho mã hóa trên thẻ

Ngày đo: 25/12/2026. Phạm vi người dùng duyệt: **triển khai P1, đo và chốt bố trí RAM, báo kết quả; thay đổi ngoài kế hoạch phải chốt trước**. P1 ở đây là mốc nhánh thẻ sau tối ưu OAEP, không phải P1 cấu hình MySQL trong kế hoạch 54.

**Kết luận: bố trí RAM cho các thành phần dự kiến đã đo đạt trên VM native. Còn 125 byte transient sau khi thêm provider/khóa và chạy thử cả hai chiều CBC. Không cần tối ưu thêm buffer nghiệp vụ trong P1. Chưa tích hợp gói K/PIN hoặc mã hóa persistent vào applet nghiệp vụ.**

## Số đo native

Dùng `jcvm_Default.exe` đi kèm JCIDE, khởi động tiến trình thử riêng trên cổng 19025 và các cổng phụ riêng. Script xác nhận cổng trống, kiểm PID sở hữu cổng và tự dừng đúng tiến trình nó tạo. Không kết nối reader PC/SC, không nạp CAP vào phiên JCIDE đang dùng, không thay DB/cấu hình ứng dụng.

CAP đo được tạo bằng cách bổ sung instrumentation vào **bản sao nguồn trong `.local`**. Hai file nguồn `TransportApplet.java` nghiệp vụ không đổi trong P1. Phép đo diễn ra sau khi khởi tạo toàn bộ crypto nghiệp vụ hiện có và cấp gói RSA-OAEP native thực tế; host đã giải mã gói RSA bằng JCA để kiểm tra độc lập.

| Thời điểm | RAM transient còn | Phần dùng thêm |
| --- | ---: | ---: |
| Constructor nghiệp vụ | 848 | — |
| Crypto nghiệp vụ sẵn sàng, sau RSA-OAEP enrollment | 300 | — |
| Thêm SHA-256 provider | 193 | 107 |
| Thêm AES-CBC provider | 159 | 34 |
| Thêm AES working ENC key transient | 142 | 17 |
| Thêm AES working MAC key transient | **125** | 17 |
| Thêm hai system key persistent, warm-up CBC encrypt/decrypt và ECB | **125** | 0 RAM báo thêm |
| KDF/CBC/CMAC, bản ghi 256 byte, cấp các bank EEPROM, transaction thử | **125** | 0 RAM báo thêm |
| Cấp thêm mảng transient 64 byte để kiểm tra dự phòng | 61 | 64, chỉ trong bản thử |

Tổng footprint transient mới đo được: **175 byte**. Không cấp mảng dự phòng 64 byte trong phương án sản phẩm. Đây là số đo component trên simulator cụ thể; cần đo lại CAP sau khi tích hợp đầy đủ, chưa phải bằng chứng toàn bộ P2–P5 đã chạy đủ RAM.

Commit buffer: 512 byte ban đầu. Transaction `OwnerPIN.update + ghi 64 byte metadata + đổi một con trỏ` còn **399 byte**, tức native tính dùng 113 byte. Abort khôi phục PIN cũ, metadata và con trỏ. Phần metadata 64 byte là reservation thử; transaction nghiệp vụ đầy đủ, UUID/receipt và các điểm mất điện vẫn phải được kiểm tra ở bước tích hợp.

## Bố trí RAM đã chốt

| Vùng | Cách dùng |
| --- | --- |
| Hai working AES key transient | Chứa Kenc/Kmac hoặc cặp khóa bọc từ PIN tùy giai đoạn; không cần bốn working key đồng thời |
| `incoming[255]` | Dùng cho KDF sau khi đã giữ lại dữ liệu request còn cần; sau KDF mới chuyển sang bản rõ/padding CBC |
| `creditMacWork[48]` hiện có | Dùng CMAC streaming; không dùng đồng thời với MAC xác thực nghiệp vụ |
| APDU buffer, tham chiếu cục bộ | Tạm giữ K32 tại 224..255 trong KDF; sau khi xóa K có thể dùng 0..255 cho bản ghi hoàn chỉnh |
| `creditWork[128]` | Giữ nguyên vùng bảo vệ authorization/proof đang sống; không dùng làm scratch KDF/CBC chung |
| Staging và ngữ cảnh quản trị hiện có | Giữ theo vòng đời nghiệp vụ; không gộp/xóa buffer trong P1 |

KDF dùng các khoảng không chồng nhau: PIN 0..5, salt 6..21, HMAC pad 22..85, inner digest 86..117, U 118..149, accumulator 150..181 và salt||blockIndex 182..201. CMAC dùng ba vùng 16 byte trong workspace 48 byte hiện có. Dùng lại ECB provider hiện có, luôn init đúng khóa trước mỗi phép toán.

Khi tích hợp sau này, việc giải phóng `incoming` phải theo thứ tự từng handler: kiểm quyền/xử lý request → giữ UUID/tham số còn cần vào staging hợp lệ → mới mượn buffer cho crypto. Ví dụ nạp tiền phải giữ `creditWork` chứa authorization/proof; quầy mua vé phải hoàn tất phần tạo proof còn dùng request trước khi ghi đè `incoming`. P1 chốt nguyên tắc và kiểm tra vùng nhớ, chưa thay thứ tự thực thi của những handler này.

## Định dạng và dung lượng đã chốt

Đặc tả byte layout, thứ tự kiểm MAC/giải mã, lỗi, envelope, slot và vòng đời buffer nằm trong [encrypted-storage.md](../protocol/encrypted-storage.md).

- Bản ghi: header32 + IV16 + ciphertext có padding + CMAC16. Hồ sơ tối đa 180 byte, chunk ảnh 176 byte: đều cần slot tối đa **256 byte**.
- Ảnh vẫn tối đa 2.048 byte rõ; tối đa 12 chunk/bank. Chunk lưu trữ độc lập với chunk APDU hiện có; không đổi hợp đồng offset/length của host trong P1.
- Gói K gồm Kenc16 + Kmac16, được bọc thành **112 byte/gói**; hai slot PIN và một slot hệ thống. Đổi/reset PIN chỉ thay gói PIN.
- Tổng payload bank/slot + metadata dự kiến: **9.392 byte EEPROM**. Bộ thử cấp phát được lượng này **bên cạnh** các vùng persistent cũ; không xóa bản rõ nghiệp vụ trong bước P1.
- Getter EEPROM luôn trả 32767, nên không dùng nó để tuyên bố chính xác EEPROM còn trống. Object/key/array overhead không nằm trong con số payload 9.392.

PBKDF2-HMAC-SHA-256 10.000 vòng khớp JCA, khoảng **158–171 ms** trong các lượt P1. Số vòng này chỉ là benchmark công khai, **chưa chốt làm tham số phát hành sản phẩm**. Cần quyết định số vòng và giới hạn được chấp nhận trước bước triển khai gói PIN; P1 không âm thầm chọn tham số mới.

## Kiểm thử đã chạy trong P1

| Ca kiểm tra | Kết quả |
| --- | --- |
| Build CAP chẩn đoán và CAP đo có helper P1 bằng kit 2.2.1 | 0 lỗi, 0 cảnh báo |
| Bộ M0 nguồn chạy lại | 28/28 đạt; kết quả doubles được phân biệt với native |
| M0 native: SHA-256, CBC hai chiều, CMAC, HMAC/PBKDF2, RNG, transient key/RAM và OwnerPIN rollback | Đạt |
| Đo từng provider/key sau crypto nghiệp vụ và OAEP enrollment thực tế | Đạt, 300 → 125 byte |
| Khởi tạo lần đầu cả CBC encrypt/decrypt với working/system key | Không phát sinh RAM muộn trong ca thử |
| PBKDF2 dùng incoming, đồng thời giữ K giả lập ở đuôi APDU | Khớp JCA; K giả lập không bị ghi đè |
| CBC chunk176 + padding16; CBC gói K32 + padding16 | Khớp JCA độc lập |
| CMAC dùng workspace48 | Khớp vector RFC 4493 |
| Bản ghi đủ 256 byte, MAC input264 xử lý streaming | Digest toàn bản ghi khớp bản tạo độc lập bằng JCA |
| Giữ các buffer còn sống | Canary của 13 buffer không đổi trong từng phép thử |
| Dọn workspace khi thành công và khi cố tình trả lỗi 6982 | incoming255/mac48 đều bằng zero; tạo lại bản ghi thành công sau lỗi |
| Cấp toàn bộ bank payload9392 và thêm64 transient dự phòng | Đạt |
| Transaction thử PIN + metadata + pointer | Abort khôi phục đúng; commit capacity còn399 trong transaction, sau abort trở lại512 |
| Deselect/reselect sau phép thử | Hai working key tự mất trạng thái initialized |

Canary bao phủ `maintenanceAuth`, `maintenanceProof`, `maintenanceNonce`, `creditChallenge`, `creditWork`, `travelStaging`, `bookingsStaging`, `counterTravelStaging`, `requestedStartStaging`, `pricingStaging`, `walletStaging`, `maintenanceDomain`, `uploadId`. Đây là bảo toàn buffer trong các phép thử component; không thay thế nghiệm thu thứ tự/vòng đời dữ liệu của toàn bộ nghiệp vụ khi tích hợp.

Không chạy lại backend/UI/MySQL trong P1 vì không sửa mã sản phẩm hoặc các luồng đó. Không lấy kết quả hồi quy của mốc trước làm kết quả đã chạy ở P1. Ca gián đoạn mất điện thật và xuyên suốt applet mã hóa chưa được triển khai/chạy.

## Tệp và bằng chứng

- `integration-tests/native/CardStorageBudget.java`: helper chẩn đoán chỉ compile vào CAP thử; toàn bộ PIN/key/IV trong vector là dữ liệu thử công khai.
- `integration-tests/NativeAppletBudgetProbe.java`: thêm bộ kiểm tra budget và đối chiếu JCA cho mode thử riêng.
- `tools/test-native-storage-crypto.ps1 -StorageBudget`: tạo/chạy/dừng VM thử; instrumentation chỉ trong `.local`.
- `.local/plan54/p1/native-verified.log`: kết quả native P1.
- `.local/plan54/p1/m0-source.log`: 28 kiểm tra M0 nguồn chạy lại.
- `.local/plan54/p1/source-before.json` và `workspace-verification.log`: đối chiếu hash hai nguồn applet và kiểm tra dừng VM thử.

Chạy lại từ thư mục dự án:

```powershell
./tools/test-native-storage-crypto.ps1 -StorageBudget
```

Hash SHA-256 của cả hai `TransportApplet.java` trước/sau P1: `1D4D9922BDC81BD8074380B612E72A4F4EC69BC6A68C9D5579948209C500BA6E`.

P1 dừng tại kết quả đo/layout và bộ thử. Các bước tiếp theo mới triển khai helper sản phẩm, gói K/PIN, hồ sơ/ảnh, tài chính/receipt và tích hợp host/kiểm thử xuyên suốt. Chưa bắt đầu các bước đó, không phát sinh thay đổi sản phẩm ngoài phạm vi đã duyệt.
