# Nạp tiền và lỗi PC/SC T=0

## Nguyên nhân đã xác nhận

`JAVACOS Virtual Contact Reader 0` kết nối bằng T=0 và không kết nối được T=1. Thẻ trả status `02 01 05 1F`, GET_METADATA thành công, nhưng GET_WALLET `60` và GET_PASS `63` cùng trả `6F00`. Log: `integration-tests/target/live-card-support.log`. Chỉ gửi các lệnh đọc; không gửi PIN hoặc giao dịch tiền.

ISO/IEC 7816-3 quy định INS `6x` và `9x` không hợp lệ với T=0. Bộ mô phỏng gọi trực tiếp applet trước đây chưa tái hiện giới hạn này. [ISO/IEC 7816-3:2006, mục 10.3.2](https://www.freecalypso.org/pub/GSM/ISO7816/ISO_7816-3_2006.pdf#page=28).

## Bản sửa

JavaFX chuyển mã lệnh tại lớp PC/SC khi dùng T=0. Applet mới nhận các mã bổ sung và đi qua cùng kiểm tra PIN, bộ đếm, UUID và receipt. Body và Le được giữ nguyên; header APDU gốc được giữ trong applet để truyền procedure bytes đúng INS.

| Chức năng | Mã logic / T=1 | Mã truyền qua T=0 |
|---|---|---|
| Đọc ví | `60` | `70` |
| Nạp tiền | `61` | `71` |
| Kết quả nạp tiền | `62` | `72` |
| Đọc vé | `63` | `73` |
| Xác nhận lượt đi | `64` | `74` |
| Mua/gia hạn vé | `65` | `75` |
| Kết quả vé | `66` | `76` |
| Đọc thẻ tại trạm | `67` | `77` |
| Lượt đi tại trạm | `68` | `78` |
| Kết quả lượt tại trạm | `69` | `79` |

Capability `0x20` báo hỗ trợ nhóm lệnh mới; tổng capability là `0x3F` (63). Hai bản nguồn applet cho build/JCIDE đã đồng bộ; đường dẫn output JCIDE đã sửa về `card-applet/bin` của checkout này.

Bản thanh toán vé tháng bằng ví bổ sung bit `0x40`, nên CAP hiện tại báo `0x7F` (127). Bỏ chọn “Đã thu tiền vé tại quầy” để trả bằng ví; thiếu tiền giữ nguyên ví/vé. Tích chọn nếu đã thu riêng tại quầy thì không trừ ví. Cần đồng bộ bản backend/JavaFX/CAP mới; không có migration mới riêng cho luồng thanh toán.

## Cách nạp tiền

1. Dùng thẻ mô phỏng mới trong JCIDE để giữ dữ liệu thẻ hiện tại. Nạp CAP đã build tại `card-applet/bin/vn/transport/card/javacard/card.cap`; AID applet là `F05452414E0101`.
2. Dừng/chạy lại DesktopLauncher để dùng lớp PC/SC mới. Phát hành thẻ mới trên website và đổi PIN mặc định `111111` trong lần sử dụng đầu tiên.
3. JavaFX: Quầy dịch vụ → đăng nhập PIN mới → Nạp tiền → Làm mới. Số dư phải hiện trước khi nút Nạp tiền được bật.
4. Chọn mệnh giá, ví dụ 100.000đ, hoặc nhập số tiền nguyên đồng rồi bấm Nạp tiền. Khi thành công, giao diện hiển thị số tiền đã nạp và số dư mới.
5. Nếu kết quả chưa rõ, giữ đúng thẻ và dùng Giao dịch chưa hoàn tất để đối chiếu; không tạo giao dịch khác cho cùng lần nạp.

Khởi động lại JavaFX đơn thuần không nâng cấp applet đang nạp trên thẻ. Việc xóa/cài lại instance có thể làm mất dữ liệu thẻ; dùng thẻ thử mới để giữ nguyên thẻ hiện tại. Backend không có migration mới cho bản sửa này.

## Kiểm tra

- 84 unit test desktop đạt, gồm chuyển mã T=0 và giữ nguyên body/Le/mã T=1.
- Sáu bộ kiểm tra applet đạt: phát hành/PIN, maintenance, ví, vé, trạm và mã T=0 mới.
- CAP converter/verify hoàn tất với 0 lỗi và 0 cảnh báo.
- PcscT0UiSmoke mô phỏng transport từ chối INS 6x/9x rồi chạy thông tin thẻ → nạp tiền → mua vé; xác nhận các mã 70/71/73/75 được dùng và không có mã 6x/9x xuống transport.
- ServiceCounterUiSmoke, CustomerSessionUiSmoke, DeviceRolesUiSmoke và FirstUsePinUiSmoke tiếp tục đạt.

Log: `integration-tests/target/t0-{desktop-tests,applet-tests,ui-tests,cap-build}.log`. Kiểm thử source/converter chưa thay việc nạp CAP mới trên JCIDE. Thẻ hiện tại chỉ được kiểm tra đọc trạng thái; chưa bị cài lại hoặc nạp tiền.
