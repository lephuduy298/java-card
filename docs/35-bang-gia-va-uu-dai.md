# Bảng giá và ưu đãi theo đối tượng

## Sử dụng

Web admin → **Danh mục vé và tuyến** → **Chỉnh sửa bảng giá**. Admin có thể đổi giá gốc của ba gói 30 ngày, hai loại vé lượt và phần trăm giảm theo đối tượng. Hai cột giảm vé 30 ngày/vé lượt chỉnh độc lập. Tài khoản khác chỉ được xem; API cũng kiểm tra quyền ADMIN và CSRF khi lưu.

Mức giảm khởi tạo, áp dụng cho cả hai loại vé:

| Đối tượng | Giảm |
| --- | --- |
| Bình thường | 0% |
| Học sinh | 60% |
| Sinh viên | 40% |
| Người cao tuổi | 80% |

Giá gốc ban đầu: BUS30 **200.000đ**, MET30 **300.000đ**, ALL30 **450.000đ**; vé lượt xe buýt **8.000đ**, tàu điện **15.000đ**. Ví dụ học sinh mua BUS30 trả **80.000đ**, đi xe buýt bằng ví trả **3.200đ**. Nếu đã có gói còn hiệu lực đúng tuyến thì lượt đi vẫn không thu thêm tiền.

Giá gốc là số nguyên từ 1 đến 10.000.000 đồng; phần trăm giảm là số nguyên 0–100. Đối tượng bình thường luôn 0%. Tiền phải trả = làm tròn lên đến đồng của `giá gốc × (100 − mức giảm) / 100`, không dùng số thực trong phép tính backend/thẻ. Mức giảm 100% cho phép vé miễn phí. Không có giảm riêng 10% khi gia hạn.

JavaFX lấy đối tượng đang lưu trên thẻ, hiện giá gốc gạch ngang, giá phải trả và mức giảm trước thanh toán. Khách không tự đổi đối tượng tại quầy. Bỏ chọn **Đã thu tiền vé tại quầy** để trả số tiền sau giảm bằng ví; chọn nếu đã thu riêng số tiền đó thì không trừ ví. Thiếu số dư giữ nguyên ví và mọi kỳ vé.

Thay đổi bảng giá có hiệu lực với giao dịch mới. Màn hình đang mở giá cũ phải **Làm mới** trước khi mua; phiên PIN vẫn được giữ. Giá đã chốt trong giao dịch đang chờ/receipt được giữ để đối chiếu, kể cả admin sửa giá sau đó. Hai admin sửa cùng phiên bản: lần lưu sau báo xung đột, giữ nội dung đã nhập để kiểm tra lại.

## Triển khai

1. Chạy backend mới để Flyway áp dụng **V15__configurable_fares.sql**. Migration thêm bảng phiên bản giá, con trỏ giá hiện hành và báo giá nullable cho intent; không sửa số dư/vé cũ.
2. Chạy lại web admin và JavaFX từ bản build mới.
3. Dùng CAP mới `card-applet/bin/vn/transport/card/javacard/card.cap` trên **thẻ mô phỏng mới**, phát hành và đổi PIN lần đầu như trước. CAP có GET_BOOKING_FEATURES trả `03`. Khởi động lại JavaFX không nâng cấp applet đã nạp. Không reset/cài lại thẻ đang có dữ liệu hoặc giao dịch chờ.

Client/CAP cũ vẫn đối chiếu giao dịch cũ. Backend từ chối tạo giao dịch không có báo giá khi số tiền cũ khác chính sách hiện tại, trước khi host ghi thẻ. Muốn dùng đầy đủ giá và ưu đãi mới cần backend, JavaFX và CAP mới.

### Thông báo “Cần CAP mới hỗ trợ chọn ngày bắt đầu”

Đã kiểm tra đầu đọc đang dùng: GET_STATUS trả `02 01 05 FF`, nhưng GET_BOOKING_FEATURES `15` trả `6D00`. Đây là bản lịch vé cũ; capability `FF` chưa xác nhận hỗ trợ ngày tự chọn hoặc ưu đãi. Backend đang chạy đã trả đúng bảng giá phiên bản1 với giảm `0/60/40/80` cho cả hai loại vé. Khởi động lại backend hoặc JavaFX không thay applet đang chạy trong JCIDE.

Đợt kiểm tra cũng thấy `card-applet/src/vn/transport/card/TransportApplet.java` đã trở lại bản cũ, trong khi `src/main/java/...` vẫn có tính năng mới; CAP trên đĩa bị build lại thành bản cũ. Đã lưu bản nguồn JCIDE cũ tại `integration-tests/target/legacy-jcide-source-before-sync.java`, đồng bộ lại hai bản và build lại CAP. Script `tools/build-applet.ps1 -KitRoot C:/JavaCardKit` giờ tự đồng bộ nguồn JCIDE trước khi build. Trong JCIDE, **đóng tab nguồn cũ và mở lại file từ đĩa** trước khi Build; tránh lưu đè bộ đệm nguồn cũ lên file đã cập nhật.

JavaFX đã sửa để đọc hồ sơ đã xác thực của thẻ cũ và hiển thị **số dư, đối tượng, mức giảm, giá tham khảo sau giảm**. Không gửi `16` xuống applet cũ. Nút mua và xác nhận thu tiền bị khóa ngay từ lúc đọc, với thông báo cập nhật thẻ; không tạo journal/intent thanh toán rồi mới thất bại. Khi kết nối lại thẻ có tính năng `03`, đọc lại sẽ tự bật ngày bắt đầu và thanh toán theo giá mới.

Để mua thực sự, nạp file CAP mới nêu ở trên vào **thẻ mô phỏng mới trong JCIDE**, chạy applet/bật đầu đọc ảo, rồi phát hành thẻ và đổi PIN mặc định qua luồng hiện có. Dừng/chạy lại DesktopLauncher, kết nối đúng đầu đọc và bấm Làm mới. Không xóa instance của thẻ cũ để thử cập nhật vì có thể mất hồ sơ, số dư và vé. File CAP đã build mới chỉ nằm trên đĩa; nó chưa tự được nạp vào JCIDE.

Kiểm tra bản sửa tương thích: **117** kiểm thử desktop; JavaFX `LegacyPricingUiSmoke`, `PricingUiSmoke`, `CustomPassStartUiSmoke`, `MonthlyPassPaymentUiSmoke`. Ca cũ tái hiện đúng `FF/6D00`, giữ số dư/giá ưu đãi, không ghi hoặc tạo giao dịch chờ, rồi kiểm tra lại tính năng sau kết nối mới và mua đúng một lần với phí đã giảm. Log `integration-tests/target/legacy-pricing-*.log`; ảnh `legacy-pricing-preview.png`.

## Giao thức và lưu giao dịch

- GET `/api/v1/pricing`, GET `/api/v1/terminal/pricing`: đọc chính sách. PUT `/api/v1/admin/pricing`: gửi toàn bộ chính sách cùng `version` đã đọc. Server lưu phiên bản bất biến và audit `PRICING_UPDATED`, tăng phiên bản trong cùng transaction. Thiết bị trạm được đọc giá, không được sửa giá.
- Request/intent/receipt có `pricing` nullable gồm `version`, `basePrice`, `discounts` (bốn đối tượng), `priorityCode`, `payable`. Backend chốt báo giá theo phiên bản hiện hành và hồ sơ đối tượng khi reserve, rồi đối chiếu receipt với bản đã chốt; không tính lại theo bảng giá mới lúc confirm. Giá trị null giữ tương thích digest/journal cũ.
- GET_BOOKING_FEATURES `INS15`, không PIN: trả `03`; bit01 hỗ trợ ngày tự chọn, bit02 hỗ trợ báo giá. GET_PRICING_PRIORITY `INS16`, không PIN: trả đối tượng thực 0–3 của thẻ hoạt động chưa bị khóa, không cấp quyền PIN/hồ sơ/nạp tiền.
- Body `7B`, `7F`, `7C`/`7E` có thể thêm **12 byte**: version:u32 + basePrice:u32 + bốn discount:u8. Độ dài lần lượt **36**, **40**, **37** byte. Thẻ tự chọn mức giảm theo đối tượng đang lưu, không nhận đối tượng do terminal chọn.
- Receipt có báo giá thêm **13 byte** sau calendar và requestedStart nếu có: 12 byte báo giá + đối tượng thực:u8. Receipt tối đa **139 byte**. Client kiểm tra đầy đủ phần đuôi; GET_TRAVEL_RESULT/GET_STATION_TRIP_RESULT giữ nguyên báo giá của giao dịch đó.
- Báo giá được lưu nguyên tử cùng kết quả, counter, số dư và bank lịch vé. Replay cùng UUID phải khớp báo giá, ngày, tuyến và phương thức thanh toán. Sau WRITE_STARTED chỉ đọc kết quả; có outbox chỉ gửi lại HTTP confirm, không ghi thanh toán lần hai.

Đây vẫn là mô hình demo **TERMINAL_REPORTED**: backend kiểm tra chính sách và thẻ tính theo đối tượng thực, không phải receipt có chữ ký thẻ hay bảng giá có chữ ký. Thời gian giao dịch do terminal demo cung cấp.

## Kiểm tra

- Backend: 139 kiểm thử; desktop: 115 kiểm thử.
- `tools/test-applet.ps1`: 10 bộ kiểm tra source, gồm tính giá, làm tròn, cash/wallet, replay và quyền trạm. CAP converter/verify: 0 lỗi, 0 cảnh báo.
- `tools/test-pass-schedule.ps1`: 480 đối chiếu lịch cũ và 480 đối chiếu bảng giá theo đối tượng giữa backend/applet/client.
- `tools/test-customer-ui.ps1 -Cases PricingUiSmoke`: giá học sinh, đổi giá giữa phiên, làm mới, thiếu số dư, thu tiền tại quầy và trạm không PIN.
- `admin-web/e2e/pricing.spec.ts`: lưu/đọc lại bảng giá, phân quyền, dữ liệu sai và xung đột phiên bản. HTTP được mock; backend có kiểm thử tích hợp riêng trên MySQL cô lập.

Log tại `integration-tests/target/pricing-*.log`; ảnh `pricing-student.png`, `pricing-updated.png`, `pricing-admin.png`. Source doubles và CAP converter không thay cho kiểm thử trên JCIDE/thẻ thực. Cơ sở dữ liệu và thẻ đang dùng không bị reset trong đợt kiểm tra này.
