# Kiểm tra trọn luồng 1–6: phát hành, ví, vé và quản trị

**Cập nhật giao diện 04/12/2026:** dùng [kịch bản demo28](28-demo-web-javafx-jcide.md). Bridge tự kết nối, web nạp được tiền; JavaFX có phiên thiết bị chung và ba tab vai trò. Các hướng dẫn đăng nhập trong tab Phát hành thẻ bên dưới thuộc giao diện cũ.

Cập nhật 02/12/2026. Đã bổ sung mốc4 vé lượt, mốc5 vé tháng và các màn hình W2: giao dịch, báo cáo, đối chiếu, danh mục, audit, tài khoản, thiết bị và trạng thái quản lý. Giai đoạn này dùng dữ liệu giả, chưa AES/chữ ký; mọi kết quả tài chính vẫn TERMINAL_REPORTED.

## Chuẩn bị một lần

1. Giữ nguyên thẻ/journal đang chờ đối chiếu. Không cài lại thẻ gốc hoặc xóa SQLite để thử bản mới.
2. Run backend với MySQL3306 theo cấu hình IDE hiện có; Flyway áp dụng V7 (vé/trạng thái quản lý) và V8 (đối chiếu/audit), schema cuối8. Tự động kiểm thử chỉ dùng instance riêng3307.
3. Build applet bằng Java Card kit theo `tools/build-applet.ps1`; nạp vào **thẻ thử trống riêng**. Bản mới protocol2/capability15. Bản cũ capability3/7 vẫn được desktop nhận, nhưng không có lệnh vé63..66.
4. Run Angular và `vn.transport.desktop.ui.DesktopLauncher`. Dùng cùng tài khoản nhân viên đã tạo thẻ; ADMIN có quyền xem toàn bộ.
5. Web → Thiết bị: tạo một QUAY_DICH_VU, một TRAM_XE_BUYT và một TRAM_TAU_DIEN. Khóa chỉ hiển thị một lần; lưu mỗi thiết bị vào file properties cục bộ riêng:

```properties
terminal.id=BUS-DEMO-01
terminal.key=<khóa 64 ký tự vừa cấp>
```

Không commit file có khóa. Trên JavaFX tab Phát hành thẻ, thay đường dẫn Credential HTTP quầy bằng file của thiết bị cần đóng vai, đăng nhập lại. Tên tab giữ tương thích, phiên đăng nhập dùng chung các tab. Khi đổi vai trò, vào tab Vé lượt và vé tháng → Kiểm tra quyền thiết bị để kiểm tra vai trò từ backend.

## Quy tắc demo

| Nghiệp vụ | Quy tắc |
| --- | --- |
| Ví | Tối đa10.000.000đ; nạp1..5.000.000đ/lần |
| B01 | Route1, trạm1..3, cước8.000đ |
| M01 | Route2, trạm1..3, cước15.000đ |
| Ưu tiên | Bình thường đủ giá; học sinh/sinh viên50%; cao tuổi0đ, vẫn ghi lượt |
| Vé tháng | Gói30 ngày liên tiếp, ngày đầu/ngày cuối đều hợp lệ |
| Phí gói | B01 200.000đ; M01 300.000đ; cả hai450.000đ; thu mô phỏng tại quầy, không trừ ví |
| Gia hạn còn hạn | Cùng gói: nối30 ngày từ hạn cũ, giữ ngày bắt đầu cũ; đổi gói bị từ chối |
| Gia hạn hết hạn | Bắt đầu ngày yêu cầu, kết thúc sau29 ngày |
| Ngày | Do thiết bị demo cung cấp,2000..2099; chưa được ký/chưa phải thời gian tin cậy |

Thẻ tự tính cước từ tuyến/đối tượng. Nếu vé tháng hợp lệ đúng tuyến thì ưu tiên vé tháng và không trừ ví, kể cả người dùng đã cho phép ví. Khi vé không hợp lệ, lần yêu cầu đầu chỉ ghi kết quả từ chối. Muốn trả bằng ví phải nhập PIN mới và bấm **Đồng ý trả bằng ví cho lượt vừa bị từ chối**; đây là giao dịch mới, không phải tự retry request bị từ chối.

## Checklist kiểm tra liền một lượt

- [ ] **1 — Phát hành/ảnh/PIN:** phát hành một thẻ thử từ web với ảnh và PIN6 số; đọc lại đúng hồ sơ/ảnh. Reload web và restart backend vẫn có ảnh. Thay ảnh lỗi giữ ảnh cũ. Đổi PIN: PIN cũ bị từ chối, PIN mới dùng được. Xem thêm tài liệu26.
- [ ] **2–3 — Ví/nạp:** JavaFX với credential QUAY, đọc ví0 rồi nạp100.000đ. Web chi tiết có snapshot và một giao dịch SUCCESS. Số0/âm/quá5triệu bị từ chối; vượt trần ví không cộng tiền.
- [ ] **4 — Vé lượt:** đăng nhập credential TRAM_XE_BUYT, kiểm tra quyền, đọc ví/vé. Chọn B01/trạm1/ngày demo, nhập PIN và xác nhận lượt. Chưa có vé tháng → REJECTED/NO_PASS, ví vẫn100.000đ. Nhập PIN mới, xác nhận trả ví → cước8.000đ, ví92.000đ. Quầy không được qua trạm; trạm bus không được đi M01/gia hạn.
- [ ] **5 — Vé tháng:** đăng nhập lại credential QUAY, kiểm tra quyền, đọc ví/vé. Chọn B01/ngày bắt đầu, đánh dấu đã thu phí mô phỏng200.000đ, nhập PIN và gia hạn. Ví vẫn92.000đ, vé đủ30 ngày. Qua B01 ngày đầu/ngày cuối: cước0đ. Đi M01 hoặc ngày hết hạn+1: từ chối, chỉ trả ví khi xác nhận riêng. Gia hạn cùng gói khi còn hạn nối30 ngày; đổi gói không làm mất vé cũ.
- [ ] **6 — Giao dịch/báo cáo:** web lọc theo thẻ, loại, trạng thái, thiết bị và ngày UTC+7; counter tăng xuyên suốt TOP_UP/TRIP/RENEW. Tiền nạp, cước ví và phí vé tháng được cộng riêng; REJECTED/UNKNOWN/PENDING không cộng doanh số thành công. CSV đúng bộ lọc/quyền, không chứa khóa/PIN.
- [ ] **6 — Đối chiếu:** tạo tình huống mất phản hồi bằng harness hoặc cách JCIDE hỗ trợ. Web đối chiếu hiển thị PENDING/UNKNOWN; gửi yêu cầu có lý do không tự đổi thành SUCCESS. JavaFX tải yêu cầu từ web, dùng đúng máy/journal/thẻ gốc để đối chiếu. Có outbox chỉ gửi lại HTTP, không cần chạm thẻ/PIN. Thiếu receipt giữ UNKNOWN, không đoán từ số dư.
- [ ] **6 — Trạng thái/quyền:** báo LOST/SUSPENDED có lý do → intent mới bị backend chặn; ACTIVE cho phép tiếp tục. Đây không phải khóa vật lý/PIN trên thẻ. Phiếu đã cấp vẫn được đối chiếu. AUDITOR chỉ xem dữ liệu đã che, không chỉnh quản trị hoặc gửi yêu cầu. OPERATOR chỉ thao tác trong scope thẻ của mình.
- [ ] **6 — Tài khoản/thiết bị/audit:** ADMIN tạo/sửa role hoặc ngưng tài khoản/thiết bị, không tự bỏ admin của mình hoặc admin cuối. Danh sách thiết bị không trả key/hash; key chỉ có lúc tạo. Audit có actor/action/đối tượng/thời điểm, không mật khẩu/PIN/key. Đăng nhập lại sau thay đổi quyền để kiểm tra phiên mới.

## Phục hồi và giới hạn

SQLite vẫn một slot chung cho phát hành, maintenance, nạp tiền và vé. Ghi đầy đủ request trước reserve; WRITE_STARTED trước APDU; receipt outbox trước confirm. Khi WRITE_STARTED không gửi lại APDU. Shared counter bảo vệ thứ tự giữa nạp/vé; receipt khác kind hoặc khác UUID/nội dung không được coi là kết quả đúng. Cả lượt miễn phí hoặc REJECTED nghiệp vụ đều có counter/receipt, không làm giảm tiền sai.

Web đối chiếu gửi yêu cầu đến đúng terminal/creator, không tự sửa số dư/vé hoặc receipt. Dữ liệu chỉ là snapshot đã đồng bộ có thời điểm. Hệ thống demo online không hỗ trợ đi lại offline. Bộ lọc giao dịch tối đa100 dòng/trang; CSV tối đa10.000 dòng, vượt giới hạn cần thu hẹp bộ lọc.

Không tự nạp/update applet vào phiên JCIDE hiện có; chưa có bằng chứng CAP converter, EEPROM qua đóng/mở JCIDE hoặc rollback thực khi mất điện trong môi trường này. Kiểm thử nguồn applet không thay thế các mục nghiệm thu trên thiết bị. AES/chữ ký/secure time và nhiều thẻ mô phỏng vẫn ở các mốc sau.

## Bằng chứng tự động đợt này

- Applet nguồn: 52 Applet +38 Maintenance +65.611 Wallet +174 Travel APDU PASS; hai nguồn applet đồng bộ.
- Desktop:41 tests PASS; source applet → desktop → HTTP/MySQL PASS, bao gồm pass-first, fallback tường minh, gia hạn, counter chung và mất ACK APDU/HTTP không ghi lại.
- JavaFX: các harness phát hành, hồ sơ/ảnh/PIN, desktop thống nhất, ví và TravelUiSmoke PASS; xác nhận đúng vai trò và xóa PIN.
- Backend:74 tests PASS trên MySQL9.1 test3307; có test concurrent transaction REPEATABLE READ và API W2/filter/CSV/RBAC.
- Web:22 tests W2/ảnh/ví PASS; production build PASS. Lượt toàn bộ/live34 PASS,2 bridge tests skip do không bật fixture riêng. Lịch sử vé và báo cáo đã kiểm tra qua trình duyệt với MySQL thật, ghi tại `.local/travel-browser-full.log`.

Logs/artifacts ignored: `.local/travel-backend-final.log`, `.local/travel-full-integration.log`, `.local/travel-web-targeted.log`, `.local/travel-browser-full.log`, `integration-tests/target/travel-e2e/result.json`, `integration-tests/target/travel-ui.png`.

Rà soát cuối do tác giả tự thực hiện vì reviewer agent hết lượt sử dụng; chưa có review độc lập cuối. Lỗi hiển thị lý do CSV dạng blob và bộ lọc Unicode W2 đã tái hiện bằng test rồi sửa.
