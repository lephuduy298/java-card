# Kế hoạch điều chỉnh demo Web – JavaFX – JCIDE

## Kết quả thực thi — 04/12/2026

Đã triển khai Task1–5 và phần tích hợp/tài liệu của Task6. Giữ nguyên applet và schema MySQLV8; SQLite journal được thêm terminal_id để ràng buộc thiết bị qua restart. Mã chưa commit, giữ trên branch feature hiện có.

- Desktop: 47 tests PASS (`.local/demo-desktop-verified.log`).
- Backend: 79 tests PASS trên MySQL test3307 (`.local/demo-backend-reviewed.log`).
- Angular build PASS; hai OpenAPI YAML đã parse được.
- Browser toàn suite:32 PASS,11 SKIP do cờ fixture riêng (`.local/demo-browser-full-verified.log`). Ba ca bridge thật trong nhóm bị skip đã chạy riêng và PASS, gồm phát hành/nạp cùng thẻ và mất ACK không ghi trùng (`.local/demo-browser-reviewed.log`).
- Tích hợp source-applet/HTTP/MySQL và6 harness JavaFX PASS; có actual TransportApp đổi QUAY/BUS/METRO, xóa PIN và kết thúc phiên xác thực (`.local/demo-integration-reviewed.log`).
- Applet source:52 cơ bản +38 maintenance +65.611 wallet +174 travel checks PASS (`.local/demo-applet.log`). Đây là behavioral doubles, không phải nghiệm thu JCIDE.
- Đã review độc lập, sửa các phát hiện về retry trước ghi, terminal journal, reader lỗi/outbox, phiên PIN, kết quả nạp sau refresh, credential bridge bất biến và giới hạn ảnh.
- Còn nghiệm thu thủ công trên JCIDE/CAP/EEPROM/reset. Không ghi/cài lại thẻ JCIDE hoặc dùng DB3306 của người dùng trong lượt triển khai.

Hướng dẫn chạy: [demo28](../../28-demo-web-javafx-jcide.md). Các checklist bên dưới giữ nội dung kế hoạch gốc để đối chiếu phạm vi.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans để triển khai từng task sau khi người dùng duyệt kế hoạch. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Website phát hành/nạp tiền vào thẻ JCIDE qua bridge tự kết nối; JavaFX mô phỏng quầy, trạm xe buýt và trạm tàu điện với một lần quét xác nhận lượt đi.

**Architecture:** Giữ backend, CardClient, hàng đợi, journal/outbox và giao thức applet hiện tại. Tách vòng đời bridge khỏi tab giao diện; web và JavaFX gọi chung service nghiệp vụ. Quyền quầy/trạm tiếp tục do backend xác nhận từ credential thiết bị.

**Tech Stack:** Java 21, JavaFX, Java Smart Card I/O/PC/SC, Java Card/JCIDE, Spring Boot, Angular, MySQL, SQLite, JUnit, Playwright; giữ phiên bản/dependency hiện có.

**Spec:** Yêu cầu trong cuộc trao đổi ngày 04/12/2026; đối chiếu `README.md`, `docs/27-ve-luot-ve-thang-va-w2.md`, `protocol/travel.md`, `api/local-bridge.openapi.yaml`. Người dùng đã chọn **một lần quét xác nhận lượt đi như hiện tại**. Đây là kế hoạch đề xuất để duyệt, chưa phải thay đổi đã triển khai.

## Phạm vi và quyết định đề xuất

- Web: giữ quản trị hiện có; giữ phát hành trực tiếp; bổ sung nạp tiền trực tiếp khi đúng thẻ đang sẵn sàng qua PC/SC. PIN chỉ gửi loopback, không gửi backend.
- JavaFX: thanh kết nối/đăng nhập thiết bị dùng chung, ba tab nghiệp vụ `Quầy dịch vụ`, `Trạm xe buýt`, `Trạm tàu điện`. Quầy chứa các phần phát hành, hồ sơ/ảnh/PIN, ví và vé tháng.
- Bỏ tab `Kết nối web`, ô nhập mã trên web và pairing token thủ công. Bridge vẫn chạy cùng DesktopLauncher; trạng thái/nút thử lại nằm ở thanh trạng thái JavaFX và khu vực thao tác thẻ trên web.
- Tự chấp nhận website demo tại `http://127.0.0.1:4200` và `http://localhost:4200`; địa chỉ kiểm thử cấu hình riêng. Giữ bind `127.0.0.1`, kiểm tra Host/Origin và JSON; không mở wildcard cho mọi website.
- Giữ grant backend tự cấp theo phiên web, giao dịch và thiết bị. Đây là ủy quyền nội bộ, không phải mã người dùng phải sao chép. Bỏ pairing không có nghĩa bỏ đăng nhập, PIN, credential hoặc kiểm tra scope.
- Bridge dùng credential quầy cấu hình riêng, cố định trong vòng đời bridge. Đổi credential phiên JavaFX sang trạm không biến bridge thành trạm và không cấp quyền nạp tiền cho trạm.
- Hồ sơ được sửa trực tiếp trong JavaFX sau PIN, đồng thời vẫn nhận phiếu web như hiện tại. Lưu ngày sinh, tính tuổi để hiển thị nếu cần; không thêm trường tuổi dễ lỗi thời.
- Phát hành tại JavaFX tiếp tục nhận phiếu đã chuẩn bị trên web; không bổ sung form phát hành độc lập trùng lặp trong đợt này.
- Giữ quét một lần, giá tuyến, ưu tiên vé tháng và xác nhận trả ví hiện có. Không thêm check-in/check-out, tính cước khoảng cách, AES/chữ ký hoặc nhiều thẻ mô phỏng trong đợt này.

## Global Constraints

- Dùng một thẻ thử JCIDE xuyên suốt, không sửa/xóa thẻ hoặc journal đang chờ đối chiếu.
- Không có SET_BALANCE; thẻ quyết định số dư, vé và counter. Web hiển thị snapshot có thời điểm.
- Nạp `1..5.000.000` đồng/lần; trần ví `10.000.000` đồng; PIN `6` chữ số, nhập mới cho mỗi thao tác nghiệp vụ theo quy tắc hiện tại.
- Không lưu PIN/password/grant trong log, DB, journal hoặc browser storage; xóa ô PIN sau khi gửi, xóa buffer do ứng dụng quản lý khi hoàn tất.
- Mọi thao tác với thẻ qua một CardClient/CardTaskQueue; giữ khóa suốt workflow, không chỉ từng APDU.
- Backend online cấp intent trước khi ghi; sau WRITE_STARTED không gửi lại APDU ghi. Có receipt thì chỉ gửi lại HTTP; thiếu receipt giữ UNKNOWN.
- Không xóa dữ liệu MySQL, journal hoặc tự cài lại applet để làm demo. Migration mới chỉ thêm khi phát hiện nhu cầu schema thực sự.
- Chứng cứ vẫn TERMINAL_REPORTED; không tuyên bố đã có chữ ký hay nghiệm thu EEPROM/reset.

## Review Focus

1. Web và JavaFX cùng ghi: workflow thứ hai nhận bận, không có hai lệnh tài chính xen nhau. Task 1, 3, 6.
2. Timeout/reload/bấm hai lần nạp web: giữ cùng UUID và nội dung, chỉ cộng tiền một lần. Task 2–4, 6.
3. Đổi thiết bị/nhân viên hoặc cắm nhầm thẻ: xóa dữ liệu/PIN cũ; kiểm tra đúng handle, scope và credential trước ghi. Task 2, 3, 5, 6.
4. Phiên web/grant hết hạn giữa ghi và ACK: giữ outbox, xin lại quyền đúng giao dịch để xác nhận, không ghi lại. Task 2–4.
5. Bridge không khởi động được hoặc reader mất kết nối: JavaFX vẫn mở được, báo trạng thái và có thử lại, không báo thành công giả. Task 1, 4, 6.

## Các điểm mã nguồn đã xác minh

- `WebConnectionPane` hiện sở hữu LocalCardBridge, sinh pairing token và đóng bridge; không được chỉ xóa tab rồi bỏ luôn vòng đời dịch vụ.
- `LocalCardBridge` mới có `/bridge/status`, `/bridge/issue`; chưa có nạp tiền.
- `BridgeGrants` hiện chỉ ủy quyền phát hành và ảnh ban đầu; không tái sử dụng grant phát hành cho nạp tiền.
- `TopUpService.submit(String, int, char[])` đã có intent/journal/receipt nhưng tự sinh UUID; cần mở rộng tối thiểu để web retry bằng cùng UUID.
- `MaintenanceService.submit(..., webId=null)` đã hỗ trợ PROFILE/PHOTO trực tiếp; phần thiếu chủ yếu là form JavaFX.
- Phiên backend/journal đang được giữ trong `IssuancePane`; cần đưa ra thành phần phiên dùng chung thay vì buộc đăng nhập ở tab phát hành.
- `TravelPane` đang ghép mua vé tháng và qua trạm. Cần tách cách hiển thị theo vai trò, giữ service/protocol.

## Task 1: Bỏ pairing và tách bridge khỏi giao diện tab

**Files:**
- Create: `desktop-app/src/main/java/vn/transport/desktop/bridge/LocalBridgeRuntime.java`.
- Modify: `desktop-app/src/main/java/vn/transport/desktop/ui/TransportApp.java`, `desktop-app/src/main/java/vn/transport/desktop/bridge/LocalCardBridge.java`.
- Remove sau khi chuyển hết callers: `desktop-app/src/main/java/vn/transport/desktop/ui/WebConnectionPane.java`.
- Modify: `admin-web/src/app/local-card-bridge.ts`, `admin-web/src/app/issuance-request.ts`.
- Tests: `desktop-app/src/test/java/vn/transport/desktop/LocalBridgeTest.java`, `admin-web/e2e/local-bridge.spec.ts`, `integration-tests/UnifiedDesktopUiSmoke.java`, `integration-tests/LocalBridgeFixture.java`.

**Interfaces:** Runtime cung cấp `start()`, `close()`, `port()`; giữ cấu hình port/backend/credential/journal/origins được truyền từ TransportApp. Client web chuyển thành `status()` và `write(terminalId, reader, issuanceId, pin, mode)`, không còn tham số pairing token.

- [ ] Viết/sửa test: origin demo gọi status không cần Authorization; origin lạ/thiếu origin/Host sai vẫn bị từ chối; issue thiếu grant vẫn không ghi thẻ.
- [ ] Chạy test mới, xác nhận thất bại vì mã cũ còn bắt pairing.
- [ ] Chuyển start/close bridge sang Runtime, gỡ sinh/so khớp pairing token và tab. Thêm trạng thái hoạt động/bận/lỗi cùng nút thử lại ở JavaFX; khởi động lỗi không làm đóng JavaFX.
- [ ] Gỡ ô mã và thông báo sao chép mã trên web; tự dò bridge khi mở màn hình phát hành, cung cấp nút thử lại khi lỗi. Không polling liên tục qua hàng đợi trong khi ghi.
- [ ] Cập nhật fixture/test constructor và selector liên quan. Giữ test shared queue, close không đóng nhầm queue và bridge restart/port bị chiếm.
- [ ] Chạy test desktop và browser phần bridge/phát hành; kiểm tra phát hành kèm ảnh vẫn hoàn tất.

## Task 2: Ủy quyền backend riêng cho nạp tiền từ web

**Files:**
- Modify: `backend/src/main/java/vn/transport/backend/bridge/BridgeController.java`, `BridgeGrants.java`, `BridgeGrantFilter.java` cùng thư mục.
- Modify: `backend/src/main/java/vn/transport/backend/wallet/TopUpController.java`, `TopUpService.java` nếu cần áp scope cho payload.
- Modify: `desktop-app/src/main/java/vn/transport/desktop/application/BackendClient.java`.
- Tests: `backend/src/test/java/vn/transport/backend/BridgeGrantIntegrationTest.java`, `TopUpIntegrationTest.java`.

**Interfaces đề xuất:** Giữ endpoint grant phát hành. Thêm `POST /api/v1/bridge/top-up-grants` nhận `{requestId, terminalId, cardHandle, amount}` và trả `{token, expiresAt, actor}`. Grant loại TOP_UP ràng buộc đúng UUID/handle/amount/quầy/actor/phiên, hết hạn sau 300 giây như grant hiện có. Thêm `GET /api/v1/terminal/bridge/top-up-authorizations/{requestId}` được bảo vệ bởi credential thiết bị và X-Bridge-Grant, trả `{requestId, actor, terminalId, cardHandle, amount}` từ grant hợp lệ, không phụ thuộc intent đã tồn tại. Thêm `BackendClient.authorizeTopUpBridge(String grant, UUID requestId)` trả record `TopUpBridgeAuthorization(UUID requestId, String actor, String terminalId, String cardHandle, int amount)` và thiết lập actor; bridge đối chiếu record với body trước khi gọi service. Chỉ loại grant TOP_UP được gọi endpoint này.

- [ ] Viết test ADMIN/OPERATOR đúng scope được cấp; AUDITOR, sai chủ thẻ, thiết bị trạm/bị ngưng, phiên hết hạn và amount ngoài giới hạn bị chặn.
- [ ] Viết test grant phát hành không gọi được nạp; grant nạp không đổi UUID/handle/amount, không gọi issuance hoặc giao dịch khác. Payload reserve/confirm phải kiểm tra binding, không chỉ URL.
- [ ] Chạy test mới để xác nhận fail, rồi triển khai grant phân loại tối thiểu, dùng chung cơ chế session/terminal validation hiện có.
- [ ] Chỉ cho phép các đường reserve, lookup, confirm, uncertain của đúng giao dịch. Chặn thao tác mới khi thẻ LOST/SUSPENDED; vẫn cho đối chiếu giao dịch đã cấp theo quy tắc hiện tại.
- [ ] Test cấp lại grant cho cùng giao dịch sau timeout không tạo intent mới; logout/hết phiên từ chối sử dụng tiếp.
- [ ] Chạy suite backend trên DB test riêng, không migrate instance người dùng chỉ để chạy kiểm thử.

## Task 3: Nạp tiền qua bridge dùng service và journal hiện có

**Files:**
- Modify: `desktop-app/src/main/java/vn/transport/desktop/bridge/LocalCardBridge.java`.
- Modify: `desktop-app/src/main/java/vn/transport/desktop/application/TopUpService.java`.
- Tests: `desktop-app/src/test/java/vn/transport/desktop/TopUpServiceTest.java`, `LocalBridgeTest.java`.
- Integration: `integration-tests/TopUpEndToEnd.java`, `LocalBridgeFixture.java`.

**Interfaces:** Thêm `POST /bridge/top-up` nhận `{requestId, grant, reader, cardHandle, amount, pin, mode}` với `mode=SUBMIT|RECOVER`. Thêm overload `TopUpService.submit(UUID requestId, String expectedHandle, int amount, char[] pin)`; API cũ tiếp tục gọi overload với UUID mới. `recover(char[] pin)` giữ nghĩa hiện tại. Trả UUID/status/amount/balanceAfter/counter/message/needsReconcile; không trả PIN/grant.

- [ ] Viết test nạp 100.000đ từ ví 0 thành 100.000đ; vượt trần từ chối; sai handle không gửi PIN tới thẻ nhầm; sai grant/thiết bị không gửi APDU ghi.
- [ ] Viết test UUID lặp cùng nội dung trả lại kết quả đã có, khác nội dung bị chặn; web và JavaFX tranh queue chỉ một workflow chạy.
- [ ] Chạy test fail, triển khai endpoint: kiểm tra grant → giữ queue → kết nối đúng reader/thẻ → gọi TopUpService → trả kết quả; không tự ghép APDU nạp mới ở bridge.
- [ ] UUID do web tạo phải được dùng xuyên suốt intent/journal/ACK. Nếu backend đã có kết quả cuối, trả kết quả đó sau khi đối chiếu nội dung, không tạo journal mới/không ghi lại.
- [ ] Khi có pending khớp UUID dùng recover; pending khác trả bận/cần đối chiếu. Sau WRITE_STARTED chỉ đọc receipt; outbox có receipt chỉ gửi HTTP, không bắt thẻ/PIN. Không yêu cầu reader còn hoạt động cho nhánh chỉ gửi outbox.
- [ ] Test mất phản hồi APDU và mất ACK HTTP qua restart; grant hết hạn vẫn giữ journal. Dọn buffer và disconnect sau workflow, thông báo JavaFX xóa readback cũ.
- [ ] Chạy desktop tests và tích hợp nạp qua bridge, kiểm tra DB chỉ có một giao dịch, số dư không cộng hai lần.

## Task 4: Giao diện nạp tiền trực tiếp trên web

**Files:**
- Modify: `admin-web/src/app/wallet.ts`, `local-card-bridge.ts`, `cards.ts` nếu cần gắn trạng thái kết nối.
- Tests: `admin-web/e2e/wallet.spec.ts`, `wallet-live.spec.ts`, `local-bridge.spec.ts`; thêm `admin-web/e2e/web-top-up.spec.ts` cho kịch bản mới.

**Interfaces:** Client có `topUp(terminalId, reader, requestId, handle, amount, pin, mode)`; tự xin grant ở Task 2 rồi gọi loopback Task 3. Form đặt trong chi tiết thẻ, lấy cardHandle từ thẻ đang xem; bridge kiểm tra handle thực trước PIN/ghi.

- [ ] Viết browser test không còn ô pairing; không có bridge báo mở JavaFX; chưa có reader/đang bận/sai quyền thì không cho nạp.
- [ ] Viết test chỉ request loopback chứa PIN; backend/grant không nhận PIN, không lưu PIN/grant trong storage, không echo vào lỗi.
- [ ] Thêm chọn reader, amount nguyên đồng, PIN, nút nạp, trạng thái xử lý và đối chiếu. Phân biệt snapshot đã đồng bộ với kết quả thao tác trực tiếp vừa nhận.
- [ ] Giữ UUID/handle/amount/terminal cho giao dịch chưa rõ kết quả qua reload bằng metadata không nhạy cảm, không lưu PIN/grant. Retry xin grant mới với cùng nội dung; UUID không đổi đến khi có kết luận hoặc xác định chắc chắn chưa ghi.
- [ ] Timeout không báo thất bại chắc chắn, không tự submit giao dịch mới. Nếu có outbox, cho đối chiếu không PIN; nếu cần chạm thẻ yêu cầu PIN mới. Chỉ hiện thành công cuối sau ACK khớp.
- [ ] Test double-click/reload/401/403/timeout/nhầm thẻ; xác nhận web không vượt scope OPERATOR và AUDITOR không có nút ghi.
- [ ] Chạy build và browser tests mới, hồi quy phát hành, ảnh và trang ví hiện có.

## Task 5: JavaFX chia theo vai trò và sửa hồ sơ trực tiếp

**Files:**
- Create: `desktop-app/src/main/java/vn/transport/desktop/ui/DeviceSessionPane.java` cho đăng nhập/credential/role dùng chung.
- Modify: `TransportApp.java`, `IssuancePane.java`, `MaintenancePane.java`, `WalletPane.java`, `TravelPane.java` cùng thư mục UI.
- Reuse: `MaintenanceService.java`, `TravelService.java`, `PhotoPreparation.java`, `BackendClient.terminalContext()`.
- Tests: `desktop-app/src/test/java/vn/transport/desktop/MaintenanceTest.java`, `integration-tests/UnifiedDesktopUiSmoke.java`, `MaintenanceUiSmoke.java`, `TravelUiSmoke.java`.

**Interfaces:** DeviceSessionPane phát sự kiện phiên `{BackendClient, IssuanceJournal, terminalId, role}` sau login + terminalContext; các pane nhận `session(...)` thay vì phụ thuộc login trong IssuancePane. TravelPane nhận chế độ hiển thị QUAY/BUS/METRO; cùng service xử lý RENEW/TRIP.

- [ ] Viết UI smoke: ba tab vai trò, không có tab kết nối web; chưa xác định role không bật thao tác ghi; chọn tab không tự đổi credential.
- [ ] Đưa đăng nhập/đổi thiết bị và kết nối PC/SC lên phần chung; chuyển ownership journal về vòng đời ứng dụng. Chỉ đóng journal sau khi các workflow kết thúc, không đóng khi đổi tab.
- [ ] Chỉ tab đúng role được thao tác: quầy có hồ sơ/PIN/nạp/gia hạn; bus chỉ B01; metro chỉ M01. Backend vẫn kiểm tra quyền độc lập. Đổi thiết bị bị chặn khi queue bận; pending yêu cầu giữ đúng actor/thiết bị để đối chiếu.
- [ ] Tách vùng gia hạn khỏi vùng qua trạm về mặt giao diện; tái sử dụng TravelPane/service thay vì sao chép logic. Giữ nút xác nhận trả ví, PIN mới và quy tắc vé tháng hiện tại.
- [ ] Thêm form sửa họ tên/ngày sinh/đối tượng và chọn ảnh ở quầy; gọi MaintenanceService.submit với webId=null. Vẫn giữ nhận phiếu web. Đọc lại trước điền form, giữ revision, sau ghi phải confirm rồi mới hiện đã cập nhật.
- [ ] Test PIN sai, ngày sinh sai, ảnh vượt giới hạn sau chuẩn hóa, stale revision, pending khác, mất phản hồi; đổi PIN cũ/mới và dữ liệu trên web sau confirm.
- [ ] Khi đổi phiên/thẻ hoặc bridge ghi: xóa PIN, ảnh/hồ sơ/readback, fallback trả ví cũ và trạng thái đã xác thực; yêu cầu đọc lại. Quyền đọc dữ liệu nhạy cảm của trạm không được mở rộng chỉ do tái dùng pane.
- [ ] Chạy desktop tests và UI smoke quầy/bus/metro; kiểm tra đóng/mở lại ứng dụng, reader mất kết nối và bridge vẫn dùng credential quầy riêng.

## Task 6: Tích hợp và nghiệm thu demo JCIDE

**Files:**
- Update: `api/local-bridge.openapi.yaml` cùng hợp đồng grant/nạp liên quan.
- Update: `README.md`, `docs/23-phat-hanh-truc-tiep-tren-web.md`, `docs/25-desktop-thong-nhat.md`, `docs/27-ve-luot-ve-thang-va-w2.md`.
- Add: `docs/28-demo-web-javafx-jcide.md`.
- Update fixtures/E2E ở các task trước, không sửa applet trừ khi kiểm thử phát hiện lỗi độc lập.

- [ ] Hồi quy phát hành + ảnh qua bridge không pairing; JavaFX vẫn nhận phiếu nếu phát hành ở quầy; phiếu gián đoạn đối chiếu được.
- [ ] Trên một thẻ thử: phát hành web → nạp 100.000đ web → bus xác nhận trả ví còn 92.000đ → quầy mua vé tháng B01 → bus đi vé tháng giữ 92.000đ → metro trả ví còn 77.000đ.
- [ ] Nạp thêm 20.000đ tại JavaFX quầy → ví 97.000đ; sửa hồ sơ/ảnh; đổi PIN; web nhận đúng giao dịch/snapshot/ảnh đã xác nhận.
- [ ] Trạm không nạp/gia hạn được; LOST chặn yêu cầu mới; giao dịch cũ vẫn đối chiếu theo quyền. Kiểm tra báo cáo tách phí vé tháng khỏi tiền ví, CSV không chứa bí mật.
- [ ] Tạo lỗi phản hồi bằng harness đã kiểm soát, xác nhận không ghi trùng. Chỉ thử reset JCIDE khi đã xác minh cơ chế lưu trạng thái và có thẻ thử riêng, không phá thẻ đang UNKNOWN.
- [ ] Ghi bằng chứng thật: phiên bản simulator/CAP, reader, counter/số dư, ảnh giao diện và kết quả test. Phân biệt test doubles với nghiệm thu JCIDE; không đánh dấu EEPROM/reset đạt khi chưa thử.
- [ ] Cập nhật tài liệu vận hành: thứ tự mở dịch vụ, credential mẫu không có key thật, không còn hướng dẫn copy mã/tab đã bỏ; hướng dẫn khôi phục journal/outbox.

## Lệnh kiểm chứng khi triển khai

Chạy tại root, dùng DB test riêng đã cấu hình; kiểm tra script test yêu cầu môi trường nào trước khi chạy.

```powershell
.\tools\desktop.ps1 test
mvn -B -ntp -f backend/pom.xml "-Dmaven.repo.local=D:/dev/java-card/.m2" test
.\tools\test-applet.ps1
npm --prefix admin-web run build
```

Chạy tại `admin-web`, với backend/web/fixture test đã mở đúng port và E2E_BASE_URL tương ứng:

```powershell
npm run test:e2e -- e2e/local-bridge.spec.ts e2e/web-top-up.spec.ts e2e/wallet.spec.ts e2e/issuance.spec.ts
```

Sau các test mục tiêu đạt, chạy toàn suite liên quan một lần; chỉ lặp lại nếu có sửa hoặc lỗi mới. UI smoke/integration Java chạy bằng runner hiện có sau khi đọc cấu hình classpath/fixture trong repo, không giả định có script travel riêng.

## Thứ tự và điều kiện bàn giao

Task 1 → Task 2 → Task 3 → Task 4 → Task 5 → Task 6. Mỗi task có kiểm tra riêng; chỉ commit nhóm file của task sau khi test liên quan đạt nếu người dùng yêu cầu commit trong giai đoạn thực thi.

Hoàn thành khi: không còn thao tác copy mã/tab kết nối web; web phát hành và nạp được vào đúng thẻ; JavaFX có vai quầy/bus/metro đúng quyền; sửa hồ sơ tại quầy được; một lần quét vẫn đúng cước/vé; phục hồi không cộng/trừ hai lần; tài liệu và bằng chứng khớp bản chạy.

## Tự rà soát kế hoạch

- Phạm vi web/JavaFX/JCIDE và lựa chọn một lần quét đều có task, không mở rộng protocol không cần thiết.
- Phân biệt bỏ pairing với bỏ grant; có ràng buộc payload nạp, credential quầy riêng và kiểm tra đồng thời.
- Có nghiệm thu UUID lặp sau reload, outbox không cần thẻ/PIN, nhầm thẻ, hết phiên và reader/port lỗi.
- Không thay applet hay schema khi chưa có nhu cầu; không thêm dependency; tái sử dụng nghiệp vụ hiện có.
- Chưa chạy test hay thay đổi mã ứng dụng trong lượt lập kế hoạch này.
