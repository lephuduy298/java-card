# Ba tab và trạm không PIN

JavaFX luôn hiện Quầy dịch vụ, Trạm xe buýt và Trạm tàu điện. Chọn tab nào thì hiển thị nội dung tab đó. Các thao tác dùng chung một đầu đọc và hàng đợi, tạm khóa điều hướng khi đang xử lý thẻ.

## Cách sử dụng

- Quầy: kết nối/đọc thẻ → nhập PIN → Tiếp tục → menu Thông tin thẻ / Nạp tiền / Mua vé tháng / Đổi mã PIN. Menu mở ngay sau khi xác thực, không chờ đọc hồ sơ, ảnh, ví và vé. Chọn dịch vụ nào mới đọc dữ liệu dịch vụ đó. Nút ← Dịch vụ quay về menu.
- Phiên quầy được giữ khi chuyển tab với cùng thẻ. Trạm không dùng PIN này; quay lại quầy sẽ thấy menu. PIN sai không hiện dịch vụ. PIN được xóa khi kết thúc, đổi/rút thẻ, hết hai phút không thao tác tại quầy, đổi PIN, web ghi hoặc mất quyền quầy. Rời quầy vẫn cần bấm Kết thúc sử dụng.
- Hai trạm: đưa thẻ → Đọc thẻ tại trạm → chọn trạm/ngày → Xác nhận lượt đi. Không có ô PIN, không gửi VERIFY_PIN và không dùng phiên PIN của quầy.
- Vé tháng hợp lệ được ưu tiên. Trả bằng ví sau khi vé bị từ chối vẫn cần nút xác nhận riêng; không tự trừ tiền. Trạm chỉ đối chiếu giao dịch TRIP của đúng thiết bị/tuyến.
- Rút/đổi thẻ làm xóa kết quả đã đọc, yêu cầu đọc lại. Giao dịch chưa rõ kết quả vẫn giữ trong journal để đối chiếu, không tự tạo lại giao dịch.

## Khởi động bản mới

1. Dừng các giao dịch đang chạy rồi khởi động lại backend. Với `app.terminal.local-bootstrap=true` (mặc định ở checkout), backend tạo thêm hai thiết bị cục bộ nếu chưa có. Thiết bị hiện có không bị đổi vai trò, bật lại hoặc thay khóa.
2. Chuẩn bị thẻ thử riêng có applet mới capability31. CAP được build bằng `./tools/build-applet.ps1 -KitRoot C:/JavaCardKit`, đầu ra `card-applet/bin/vn/transport/card/javacard/card.cap`. Nạp và phát hành theo quy trình JCIDE hiện có. Không thay CAP trên thẻ đang có giao dịch chờ đối chiếu.
3. Run `vn.transport.desktop.ui.DesktopLauncher` với JDK21, working directory trong checkout.

Mặc định ba file nằm trong `.local`, không đưa vào Git:

| Tab | File credential | Vai trò backend |
| --- | --- | --- |
| Quầy | `terminal-credentials.properties` | `QUAY_DICH_VU` |
| Xe buýt | `bus-terminal-credentials.properties` | `TRAM_XE_BUYT` |
| Tàu điện | `metro-terminal-credentials.properties` | `TRAM_TAU_DIEN` |

Có thể chỉ định `-Dtransport.credential=...`, `-Dtransport.bus.credential=...`, `-Dtransport.metro.credential=...`. Nếu đổi file quầy, mặc định hai file trạm được tìm cạnh file quầy. Mỗi file có `terminal.id` và `terminal.key` đã cấp trên backend. Thiếu credential hoặc thiết bị bị thu hồi chỉ khóa dịch vụ tương ứng; thanh tab vẫn hiện. Backend tiếp tục kiểm tra đúng vai trò/tuyến và chủ giao dịch ở từng API.

## Giao thức bổ sung

Protocol vẫn là 2. Capability mới `0x10` cho trạm không PIN, tổng capabilities `0x1F` (31). Desktop vẫn nhận các applet cũ 3/7/15 tại quầy; hai trạm yêu cầu capability mới và không tự thử PIN khi gặp bản cũ.

CLA `80`, P1/P2 `00`, short APDU; số và ngày big endian như giao thức vé hiện có.

| INS | Chức năng | Payload / phản hồi |
| --- | --- | --- |
| `67` | Đọc ví/vé trạm | Không payload; trả counter(2), balance(4), passScope(1), passStart(4), passEnd(4), tổng 15 byte |
| `68` | Xác nhận lượt đi | Payload 25 byte và receipt 49 byte giống VALIDATE_TRIP `64`; giữ nguyên counter, UUID và xử lý lặp |
| `69` | Đọc receipt lượt đi | Không payload; receipt TRIP gần nhất 49 byte; `6A88` nếu giao dịch tài chính gần nhất không phải TRIP |

Ba lệnh mới chỉ dùng cho thẻ đã phát hành, chưa khóa PIN. Chúng hủy quyền PIN và phiên upload ảnh trước khi xử lý, không cấp quyền hồ sơ, ảnh, đổi PIN, nạp tiền hoặc gia hạn. Các lệnh quầy cũ giữ chính sách PIN. Đây vẫn là applet demo chưa có xác thực mật mã thiết bị trên thẻ; quyền thiết bị/tuyến được kiểm tra ở service/backend như kiến trúc hiện tại.

## Kiểm thử

```powershell
./tools/desktop.ps1 test
./tools/test-applet.ps1
mvn -B -ntp -o -f desktop-app/pom.xml "-Dmaven.repo.local=$PWD/.m2" dependency:build-classpath -Dmdep.outputFile=target/issuance-classpath.txt
./tools/test-customer-ui.ps1
```

Các smoke test JavaFX dùng applet nguồn và HTTP fixture riêng, không truy cập PC/SC, backend hay DB người dùng. Kiểm tra menu quầy, hai trạm không VERIFY_PIN, xác nhận ví riêng, credential/tuyến, đổi/rút thẻ, đổi vai trò/thu hồi, giữ phiên khi chuyển tab và giữ focus khi polling. CounterLoginUiSmoke dùng chuột/bàn phím thật ở cửa sổ1214×742, kiểm tra menu mở ngay cả khi lệnh đọc hồ sơ chưa sẵn sàng, bốn lựa chọn hoạt động và phiên còn hiệu lực qua làm mới nền. Build CAP kiểm tra compiler/converter; nghiệm thu nạp và chạy trên JCIDE vẫn cần thực hiện riêng.

Kết quả 21/12/2026: 71 unit test desktop, 17 test backend không dùng DB, năm bộ kiểm tra applet nguồn và năm smoke test JavaFX PASS. CAP chuyển đổi thành công với 0 lỗi, 0 cảnh báo. Ảnh kiểm tra nằm tại `integration-tests/target/customer-welcome.png` và `integration-tests/target/station-no-pin.png`.

Cập nhật menu sau PIN: 71 test desktop và sáu smoke test JavaFX PASS, gồm CounterLoginUiSmoke thao tác chuột/bàn phím thật. Ảnh menu bốn chức năng: `integration-tests/target/counter-service-menu.png`. Lần sửa menu chỉ cần chạy lại JavaFX; không thay đổi backend hoặc applet.
