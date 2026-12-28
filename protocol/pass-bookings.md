# Nhiều gói vé và đăng ký trước kỳ tiếp theo

Bản chọn ngày bắt đầu bổ sung migration **V14**, GET_BOOKING_FEATURES `15` và BOOK_PASS_AT `7F`. Capability vẫn `0xFF`; applet chỉ có `0xFF` nhưng chưa hỗ trợ `15` cần CAP mới để dùng ngày tự chọn. Host kiểm tra tính năng này trước khi tạo journal/intent. Bản **V15** bổ sung [giá và ưu đãi theo đối tượng](../docs/35-bang-gia-va-uu-dai.md); không có giảm riêng 10% khi gia hạn.

Giao diện giữ **một nút**: sản phẩm đã có kỳ còn hạn hoặc chờ thì ghi **Gia hạn**, tự nối lịch sau các quyền đã mua; chưa có cùng sản phẩm nhưng giao quyền với kỳ còn hạn/chờ thì ghi **Đăng ký kỳ tiếp theo**; không giao quyền thì ghi **Đăng ký**. Ví dụ đã mua BUS30: chọn BUS30 → Gia hạn, MET30 → Đăng ký, ALL30 → Đăng ký kỳ tiếp theo. Kỳ hết hạn không ảnh hưởng nhãn nút. Hai chế độ đăng ký hiện ngày bắt đầu với mặc định là ngày gợi ý; người dùng được chọn ngày khác từ ngày giao dịch trở đi, miễn toàn bộ 30 ngày không giao quyền với bất cứ kỳ đã mua nào. Ngày hiển thị luôn `dd/MM/yyyy`. Mã sản phẩm là **BUS30**, **MET30**, **ALL30**; ID số/quyền tuyến trên thẻ giữ nguyên.

BOOK_PASS_AT `7F`: body của `7B` (24 byte) + requestedStart:date4 = **28 byte**, cần PIN. Ngày giao dịch ở body cũ giữ nguyên, không được lấy ngày bắt đầu thay cho ngày giao dịch vì sẽ loại bỏ vé hiện tại sớm. Ngày bắt đầu cũ hơn ngày giao dịch, lịch trùng quyền hoặc ngày hết hạn vượt 2099 trả 6A80, không đổi ví/vé/counter. Thẻ không tự dời ngày người dùng đã chọn.

GET_BOOKING_FEATURES `15` không cần PIN, body rỗng, bản V14 trả `01`, bản giá V15 trả `03` (bit01: ngày tự chọn, bit02: báo giá). Receipt của `7F` chưa có báo giá gồm header49 + calendar + requestedStart:date4, dài **54..126 byte**; báo giá thêm 13 byte, tối đa **139 byte**. GET_TRAVEL_RESULT trả lại đúng định dạng này. Mọi lần ghi lịch thông thường/trip xóa trường requestedStart của kết quả mới; replay cùng UUID không được đổi giữa `7B`/`7F` hoặc đổi requestedStart. Ngày yêu cầu được chép nguyên tử cùng receipt/số dư/counter/bank.

REST request/intent/receipt có thêm `requestedStart` nullable. V14 thêm `travel_intents.requested_start`, giá trị null giữ hành vi cũ và digest cũ. Ngày khác với intent hoặc receipt bỏ ngày yêu cầu đều bị chặn. Backend tính dự đoán từ cả ngày giao dịch lẫn requestedStart và vẫn giữ toàn bộ kỳ vé hiện tại khi thanh toán vé tương lai. Lịch còn chỗ trống trước một kỳ tương lai có thể được đăng ký nếu đủ 30 ngày và không trùng quyền.

Để áp dụng bản chọn ngày: chạy backend mới với V14, JavaFX mới và CAP mới hỗ trợ `15`/`7F` trên thẻ mô phỏng mới; không reset/cài lại thẻ đang có dữ liệu.

Applet vẫn dùng protocol 2, AID `F05452414E0101`; capability hiện tại là `0xFF`. Bit `0x80` báo hỗ trợ lịch vé. Các capability cũ vẫn được nhận diện. Không gửi lệnh ghi lịch vé mới xuống applet thiếu bit này.

## Quy tắc

- Mỗi giao dịch chỉ mua/gia hạn một sản phẩm: BUS30 (scope1, giá gốc ban đầu 200.000đ), MET30 (scope2, 300.000đ), ALL30 — Liên tuyến (scope3, 450.000đ). Scope đồng thời là bit quyền tuyến. V15 cho admin chỉnh giá và giảm theo đối tượng.
- Mỗi kỳ có scope, ngày bắt đầu và ngày hết hạn riêng; hai đầu đều có hiệu lực. Một kỳ mua mới dài 30 ngày, không theo tháng dương lịch.
- Ngày bắt đầu được thẻ/backend tính: lấy ngày yêu cầu hoặc ngày sau ngày hết hạn muộn nhất của mọi kỳ có quyền giao nhau, tùy ngày nào muộn hơn. Tính cả kỳ đang dùng và kỳ chờ.
- BUS30 và MET30 được trùng thời gian vì quyền khác nhau. ALL30 giao quyền với cả hai gói lẻ. Không có hai kỳ giao quyền và giao thời gian.
- Ví dụ BUS30 đến 30/06, MET30 đến 10/07: ALL30 mua trước mặc định bắt đầu 11/07, hết hạn 09/08. Gói lẻ nối sau đó bắt đầu sớm nhất 10/08. BUS30 cũ giữ nguyên hạn 30/06.
- Thanh toán ngay lúc đăng ký. `allowWallet=true, feeConfirmed=false` trừ ví; `allowWallet=false, feeConfirmed=true` xác nhận đã thu tại quầy, giữ số dư. Thiếu tiền không thay đổi bất cứ kỳ vé nào.
- Có tối đa 8 khoảng vé trên thẻ. Các kỳ cùng sản phẩm nối tiếp được gộp, giữ nguyên toàn bộ quyền đã mua. Khoảng đã hết hạn được thu hồi khi mua thành công; không xóa kỳ tương lai để lấy chỗ. Đầy lịch: REJECTED/SCHEDULE_FULL, charge0, giữ nguyên ví/lịch vé.
- Qua trạm: duyệt các kỳ, chỉ dùng miễn phí khi quyền tuyến và ngày đi cùng hợp lệ. Vé chờ không được dùng sớm. Ví chỉ được dùng theo lựa chọn rõ ràng của người dùng khi vé không dùng được.

## APDU

CLA `80`, P1/P2 `00`. Các INS mới không thuộc nhóm 6x/9x nên dùng trực tiếp được trên T=0; không chuyển mã chúng.

| INS | Lệnh | Body | Phản hồi |
| --- | --- | --- | --- |
| `7A` | GET_PASS_BOOKINGS, cần PIN | rỗng | calendar |
| `7B` | BOOK_PASS, cần PIN | UUID16 + expectedCounter:u16 + scope:u8 + date4 + payFromWallet:u8 (24 byte) | receipt49 + calendar |
| `7C` | TRIP_WITH_BOOKINGS, cần PIN | body TRIP25 cũ | receipt49 + calendar |
| `7D` | READ_STATION_BOOKINGS, không PIN | rỗng | counter:u16 + balance:u32 + calendar |
| `7E` | STATION_TRIP_WITH_BOOKINGS, không PIN | body TRIP25 cũ | receipt49 + calendar |

`calendar` = count:u8 + count × (scope:u8 + start4 + end4), tối đa 73 byte. Không có vé: một byte 00. date4, UUID, money, counter giữ định dạng big-endian cũ.

Receipt mới có độ dài 50..122 byte. Header49 giữ layout cũ, thêm reason7 = SCHEDULE_FULL. Ba trường passScope/passStart/passEnd trong header chỉ là phần tử đầu của lịch, hoặc zero nếu lịch rỗng; client bắt buộc kiểm tra chúng khớp calendar. Không dùng phần tóm tắt này thay cho toàn bộ danh sách vé.

GET_TRAVEL_RESULT `66` (`76` trên T=0) và GET_STATION_TRIP_RESULT `69` (`79` trên T=0) trả đúng phiên bản receipt của lần ghi gần nhất. Lệnh trạm chỉ đọc receipt TRIP. TOP_UP gần nhất vẫn làm GET_TRAVEL_RESULT trả 6A88.

Lệnh ghi mới kết thúc quyền PIN kể cả lỗi/replay; lệnh trạm xóa quyền PIN trước kiểm tra dữ liệu, không mở quyền đọc hồ sơ/nạp tiền. Thẻ khóa PIN không được dùng trạm. UUID/counter/ngày/tuyến/phương thức/phiên bản phải khớp khi replay, không trừ tiền lần hai.

## Ghi nguyên tử và tương thích

Lịch dùng hai bank EEPROM, staging RAM. Bank không hoạt động được chuẩn bị trước; transaction chỉ đổi bank/count, số dư, receipt/header, projection, counter và loại kết quả. Mất điện trước commit vẫn dùng bank cũ; transaction không phải chép cả lịch 72 byte vào vùng rollback.

GET_PASS/READ_STATION_STATE và receipt49 cũ được giữ cho thẻ/intent cũ. Trước lần ghi theo lịch đầu tiên, vé đơn cũ được lấy làm lịch một phần tử. Sau khi đã dùng lịch, applet từ chối các lệnh ghi travel cũ để không làm mất gói khác hoặc dùng sai vé. Không tự cài lại applet trên thẻ đang có dữ liệu.

Request REST mới có `scheduled: true`; receipt, intent đã xác nhận và snapshot có `passes: [{scope,start,end}, ...]`. Request cũ thiếu trường này được coi là false. Backend lưu dự đoán toàn bộ lịch ngay khi reserve và chỉ confirm receipt khớp toàn bộ; request/receipt đổi phiên bản hoặc bỏ một gói đều bị chặn. Migration V13 thêm JSON lịch vé và cờ phiên bản, giữ nguyên intent cũ, số dư và ngày vé cũ.

Journal giữ cả phiên bản yêu cầu và toàn bộ receipt. Sau WRITE_STARTED chỉ đọc kết quả trên thẻ; khi đã có outbox chỉ gửi lại HTTP confirm, không ghi thẻ lại. Giao diện kiểm tra snapshot ví/lịch đã đọc trước khi gửi mua để tránh thanh toán kỳ khác với phần xem trước.

## Áp dụng và kiểm tra

1. Chạy backend mới để áp dụng migration V13, sau đó chạy JavaFX mới.
2. Dùng thẻ mô phỏng mới với `card-applet/bin/vn/transport/card/javacard/card.cap` capability `0xFF`, phát hành và đổi PIN mặc định như trước. Giữ thẻ hiện tại; không reset/cài lại để thử tính năng này.
3. Quầy → Vé tháng: chọn đúng một gói, kiểm tra dòng Hiệu lực rồi thanh toán. Nếu kỳ bắt đầu sau ngày yêu cầu, nút ghi Đăng ký kỳ tiếp theo. Thông tin thẻ/web hiển thị tất cả kỳ và trạng thái theo ngày hiện tại.

Kiểm tra source: `tools/test-applet.ps1`; đối chiếu applet/backend/preview: `tools/test-pass-schedule.ps1`; JavaFX: `tools/test-customer-ui.ps1 -Cases ScheduledPassUiSmoke`. Converter/verify dùng `tools/build-applet.ps1 -KitRoot C:/JavaCardKit`. Source doubles không mô phỏng mất điện/EEPROM thực; CAP converter không thay cho kiểm thử trên JCIDE/thẻ. Ngày do terminal demo cung cấp, chưa có thời gian tin cậy/chữ ký thẻ.
