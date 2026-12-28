# P4 — mã hóa ví/vé và biên nhận cho demo JCIDE

Phạm vi người dùng duyệt: triển khai P4 và kiểm thử chức năng trên thẻ mô phỏng JCIDE; **không mở rộng xử lý thẻ vật lý, mất điện hoặc refresh thẻ**. Tiếp nối [P3 hồ sơ/ảnh](60-ket-qua-p3-ma-hoa-ho-so-va-anh-tren-the.md), giữ PBKDF2 10.000 vòng, Kenc/Kmac, AES-CBC/PKCS#7 và CMAC theo [đặc tả lưu trữ](../protocol/encrypted-storage.md). Không đổi payload nghiệp vụ, DB đang dùng, cấu hình ứng dụng hoặc phiên JCIDE hiện tại.

## Phần đã triển khai

`CardFinancialStore` quản lý các bản ghi mã hóa hai slot cho từng loại. Bản ghi sử dụng cùng format đã chốt ở P1, IV mới khi ghi, CMAC đủ16 byte trên domain/cardHandle/header/UUID/IV/ciphertext; xác minh trước giải mã. Không dùng creditKey của grant thay cho khóa lưu trữ.

| Type | Nội dung rõ trước mã hóa | Độ dài rõ P4 | Dung lượng mỗi slot |
| --- | --- | ---: | ---: |
| 3 | Counter, số dư, vé hiện tại, lịch vé, số lượng và cờ chọn kết quả |96 |208 |
| 4 | Biên nhận nạp tiền |31 |96 |
| 5 | Biên nhận đi trạm/mua vé, lịch vé, ngày yêu cầu và bảng giá/ưu tiên |144 |224 |
| 6 | Authorization và proof của lần nạp có quyền quầy |96 |176 |
| 7 | Proof quản trị hồ sơ/ảnh/reset PIN |127 |192 |
| 8 | Authorization mua vé tại quầy |106 |176 |

Không còn các mảng persistent rõ cũ `walletReceipt`, `travelReceipt`, `bookings0/1`, `requestedStartReceipt`, `pricingReceipt`, `creditLast`, `maintenanceLast`, `counterTravelAuthorization`. `walletBalance` và `passState` trở thành cache transient; lịch vé dùng workspace transient ở giai đoạn không có maintenance proof đang sống. Các cache/staging và cờ/số lượng được xóa cuối mỗi APDU; lần dùng sau nạp lại từ snapshot đã xác minh. Counter kỹ thuật, phiên bản/selector, revision và UUID điều phối cần thiết vẫn là metadata. Tiền, phạm vi/ngày vé, lịch vé, bảng giá/ưu tiên trong receipt không còn bản rõ persistent phụ.

Các luồng đọc ví/vé/biên nhận, nạp tiền, mua vé bằng ví/tiền mặt, lịch vé tương lai, tính giá theo ưu tiên, bus/metro không PIN và proof quản trị đều dùng store mới. Đường giải mã giữ quyền của handler hiện có: PIN đối với khách, grant/nonce/CMAC đối với nghiệp vụ quầy, quyền giới hạn đối với trạm hoặc lệnh đọc proof đã có. Mở K nội bộ không tạo phiên PIN hợp lệ.

Khi ghi, stage ciphertext của snapshot/biên nhận/bản sao trước, rồi publish selector/generation cùng counter hoặc revision/result trong transaction hiện có. Không đưa toàn bộ ciphertext vào transaction. Đọc kết quả dựng lại đúng payload cũ từ các bản ghi đã xác minh; UUID đã xử lý không ghi tiền lần hai. Đổi/reset PIN tiếp tục chỉ bọc lại K, không ghi lại ciphertext tài chính.

## Layout payload

Snapshot type3 dài96 byte: counter2 ở0; balance4 ở2; vé9 ở6; bookings72 ở15; bookingCount ở87; bookingsActive88; lastFinancialKind89; scheduled90; priced91; credit-authorized92; counter-travel93; reserved-zero94..95. Counter được đối chiếu với counter kỹ thuật khi nạp snapshot; bộ đệm và cờ đọc ra chỉ phục vụ APDU hiện tại.

Type5 dài144 byte: receipt49 ở0; bookingCount49; bookings72 ở50; requestedStart4 ở122; pricing13 ở126; priced139; scheduled140; reserved-zero141..143. Đường legacy chỉ trả receipt49; đường lịch vé nối thêm count/periods/start/pricing theo hợp đồng trước đây. Không thay chuẩn proof authority.

Mỗi loại có generation và selector kỹ thuật riêng. UUID nằm trong header được CMAC xác thực; type/cardHandle/generation được so với root đã chọn, ngăn nhầm loại hoặc chọn slot cũ. Generation dùng các bit u16 trong trường u32 v1, không được tăng qua0; định dạng dữ liệu không thay. Giới hạn counter nghiệp vụ32767 giữ nguyên. Snapshot ban đầu được tạo cùng phát hành, các loại receipt chỉ có khi nghiệp vụ tương ứng đã tạo kết quả.

## RAM và build

Native đo được:835 byte trống sau constructor;287 sau crypto nghiệp vụ; **112 byte** sau phát hành và sau toàn bộ hành trình P4. Phần thêm so với P3 là cache balance4 + pass9 =13 byte. Lịch vé72 byte mượn `maintenanceProof` khi handler chưa tạo hoặc không giữ maintenance proof; các luồng tạo proof và xử lý snapshot có vòng đời tách nhau. `recordCopy` giải mã từng block trong MAC workspace hiện có và xóa sau copy, không đụng incoming đang giữ request.

Bố trí thử đầu cấp lịch vé thành mảng riêng làm RAM còn40 byte; đã thay bằng vùng dùng chung ở vòng đời phù hợp, không thêm provider/key hoặc thay thuật toán. Một lỗi native ban đầu do runner dùng INS60 thay alias T=0-safe70, và một grant thử có UUID khác UUID payload; đã sửa runner theo giao thức hiện có, không sửa quyền hoặc payload sản phẩm để né lỗi.

Tổng payload hai slot cho types3..8 là `416+192+448+352+384+352 = 2144` byte; root generation6×2 byte và selector1 byte. Đây là payload, chưa cộng overhead đối tượng. Getter EEPROM native vẫn bị giới hạn32767 nên không tuyên bố dung lượng còn trống chính xác. CAP kit2.2.1 build0 lỗi/0 cảnh báo; bốn file nguồn applet được đồng bộ giữa Maven và JCIDE.

## Kết quả kiểm thử

Ca mới chạy trước triển khai thất bại vì walletBalance còn rõ sau APDU (`.local/plan54/p4/red.log`). Bản cuối kiểm tra độc lập bằng JCA cho snapshot và toàn bộ types3..8, kiểm tra legacy arrays đã bỏ và cache/staging/cờ đã xóa.

| Nhóm | Kết quả |
| --- | --- |
| Source applet | Toàn bộ nhóm đạt: wallet, pass/travel, lịch vé, giá/ưu tiên, trạm, quầy, SĐT/account proof, hồ sơ/ảnh, PIN và OAEP |
| P4/JCA | CMAC và CBC giải mã độc lập cho types3..8; số dư/counter/lịch8 vé/receipt/proof đúng; sửa header/IV/ciphertext/tag bị từ chối |
| Native demo | Đúng helper sản phẩm trên VM JCIDE riêng; các bản ghi3..8/JCA đạt; kiểm PIN/grant, lặp UUID, PIN change/reset giữ ciphertext, gói dữ liệu hỏng bị từ chối |
| Phép tính native | Nạp600.000 − vé bằng ví200.000 − bus8.000 − metro15.000 − vé tương lai100.000 = **277.000**; vé tiền mặt không giảm ví |
| Native RAM | **112 byte** transient trống sau hành trình; commit buffer trở lại512 byte |
| Desktop |159/159, không fail/error/skip |
| Backend/DB thử |89/89:21 integration MySQL mã hóa +68 unit, không fail/error/skip |
| API/bridge/app nguồn | Phát hành, nạp/mua vé, quyền sở hữu/UUID/thiếu tiền, trạm không PIN, hồ sơ/ảnh, reset/đổi PIN giữ tiền và báo cáo độc lập đạt |
| Browser |2/2 ADMIN/USER với API thật đạt |
| CAP |0 lỗi,0 cảnh báo |

Các kiểm thử hồi quy cũ về retry/journal vẫn được giữ; không xây dựng thêm tính năng hoặc quy trình thẻ vật lý/mất điện/refresh. Mode native mới `-FinancialDemo` chạy hành trình chức năng trên một VM thử, không chạy thêm các kịch bản abort/reselect của mode P2/P3. Nhóm test mật mã nền có sẵn được giữ nguyên. Không đặt thẻ vật lý hoặc mất điện làm điều kiện nghiệm thu demo này.

Test biên counter dùng setup snapshot đã mã hóa thay cho sửa cache rõ, rồi kiểm32766/32767/replay/từ chối vượt biên. Trong ca lịch vé8 phần tử, bảy lần mua giá1 có một lần gộp kỳ liền nhau, nên số dư đúng là4.899.993; kỳ đầy bị từ chối không trừ tiền. Đây là sửa kỳ vọng/setup bộ thử theo nghiệp vụ hiện có, không thay phép tính tiền sản phẩm.

Review chỉ đọc P4 không phát hiện lỗi chặn về quyền, dữ liệu rõ, publish hoặc dùng chung buffer. Kiểm tra cuối xác nhận nguồn đồng bộ, VM thử đã dừng và cổng thử riêng đã được giải phóng.

## Chạy lại và bằng chứng

```powershell
./tools/test-applet.ps1
./tools/test-native-storage-crypto.ps1 -FinancialDemo
./tools/build-applet.ps1 -KitRoot C:/JavaCardKit
./tools/desktop.ps1 test
./tools/test-encrypted-end-to-end.ps1
```

Log tại `.local/plan54/p4/`: `red.log`, `source-verified.log`, `native.log`, `cap-build.log`, `desktop.log`, `backend.log`, `end-to-end.log`, `workspace-verification.log`. File thử native có thêm debug trong bản sao `.local` để host đối chiếu, không thêm INS debug vào nguồn hoặc CAP sản phẩm, không in khóa ra log.

P2/P3/P4 hiện bao phủ gói K/PIN, hồ sơ/ảnh và ví/vé/receipt trên thẻ trong phạm vi demo. Các thay đổi nhận diện CAP/feature hoặc UI lỗi mới của mốc host riêng chưa được tự triển khai; các luồng UI hiện có đã được hồi quy. Không migration DB/thẻ cũ hoặc tự cài CAP lên phiên JCIDE đang dùng. Công việc giữ trên nhánh `feature-v1`, không commit/stash/revert các thay đổi có sẵn.
