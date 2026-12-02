# Ví, nạp tiền và đối chiếu — mốc 1–3

Cập nhật 02/12/2026. Đã triển khai nền giao dịch và nạp tiền tại quầy JavaFX, backend/MySQL nhận intent/kết quả và website xem snapshot/lịch sử. Vé lượt, vé tháng và quản trị W2 chưa triển khai trong đợt này.

## Quy tắc demo

- Tiền nguyên đồng; mỗi lần nạp từ 1 đến 5.000.000 đồng; ví tối đa 10.000.000 đồng.
- Thẻ quyết định số dư. Web hiển thị snapshot có thời điểm, không phải số dư trực tiếp.
- Mỗi thao tác của người dùng phải nhập lại PIN. PIN chỉ dùng tại desktop/thẻ, không gửi backend hoặc lưu journal.
- Backend phải online để cấp intent trước khi ghi thẻ. Mất mạng sau khi ghi được phục hồi qua journal/outbox.
- Chứng cứ vẫn là `TERMINAL_REPORTED`, chưa có chữ ký thẻ/AES hoặc xác thực thiết bị trên APDU.
- Counter ví độc lập revision hồ sơ, tăng cho mỗi receipt SUCCESS hoặc REJECTED; đạt 32767 thì chặn giao dịch mới.

## Chạy trên môi trường người dùng

1. Hoàn tất đối chiếu các phiếu cũ trước khi thay applet. Không xóa journal hoặc cài lại thẻ gốc còn giao dịch chờ.
2. Run backend với cấu hình MySQL hiện có. Flyway chạy V5 ảnh và V6 ví/intent; website báo schema6.
3. Build applet theo `tools/build-applet.ps1`. Để nghiệm thu ví, dùng một instance thẻ thử trống riêng với applet mới; applet cũ không tự được cập nhật khi Run desktop.
4. Bản applet mới vẫn protocol2, GET_STATUS capability7 (bit4 hỗ trợ ví). Applet cũ capability3 vẫn đọc/phát hành theo luồng cũ nhưng không nạp tiền được.
5. Run `vn.transport.desktop.ui.DesktopLauncher`, kết nối đúng reader. Phát hành thẻ thử bằng luồng web/quầy hiện có.
6. Trong tab **Phát hành thẻ**, đăng nhập nhân viên/backend bằng credential quầy hiện có. Tab **Ví và nạp tiền** dùng cùng phiên và SQLite journal.
7. Nhập PIN → **Xác thực và đọc ví** → kiểm tra đúng thẻ và số dư → nhập số tiền nguyên đồng → nhập lại PIN → **Nạp tiền**.
8. Sau ACK, JavaFX hiển thị số dư và mã giao dịch. Mở chi tiết thẻ trên web → **Ví và lịch sử nạp tiền** → **Làm mới ví** để xem snapshot/lịch sử.

Không có chức năng SET_BALANCE hoặc nạp tiền trực tiếp từ web. Grant phát hành qua bridge không được mở rộng sang giao dịch tiền.

## Giao dịch và phục hồi

`PREPARING` ghi cùng chi tiết intent vào SQLite trước khi xin cấp quyền backend. Sau reserve là `RESERVED`; `WRITE_STARTED` được lưu bền vững trước APDU61. Receipt được lưu outbox trước HTTP confirm. Chỉ xóa journal sau ACK khớp đầy đủ kết quả.

| Tình huống | Xử lý |
| --- | --- |
| Reserve bị từ chối chắc chắn, GET intent trả404, chưa ghi | Dọn PREPARING và chi tiết tiền trong cùng SQLite transaction; cho phép thao tác khác |
| Mất reserve ACK, chưa tới WRITE_STARTED | Giữ cùng UUID/nội dung; **Đối chiếu / tiếp tục giao dịch chờ** xin lại intent idempotent, kiểm tra ví rồi mới ghi |
| Mất phản hồi APDU sau khi đã gửi TOP_UP | Giữ đúng thẻ và journal; nhập PIN rồi đối chiếu receipt. Không gửi TOP_UP lại |
| Thiếu receipt hoặc receipt không khớp | Giữ UNKNOWN và chặn ghi tiếp; không suy ra thành công chỉ từ số dư |
| Có outbox nhưng mất ACK HTTP | Đối chiếu chỉ gửi lại receipt HTTP; không cần thẻ/PIN và không phát APDU |
| Nhầm thẻ/nhân viên/backend | Chặn; dùng đúng thẻ và phiên đã tạo giao dịch |
| Nạp khiến ví vượt trần | Receipt REJECTED, số dư giữ nguyên, counter tăng; backend ghi nhận kết quả từ chối |

Cùng UUID/counter/amount của receipt gần nhất không cộng lại tiền. Cùng UUID khác nội dung bị từ chối. Backend kiểm tra scope, credential quầy, tuple intent/receipt, phép tính và thứ tự snapshot; ACK cũ không làm lùi ví.

Journal phát hành/maintenance/nạp tiền dùng cùng slot trong `.local/issuance-journal.sqlite`, vì vậy một giao dịch chưa đối chiếu chặn thao tác ghi tiếp trên máy. Backend cũng chặn intent tiền hoặc maintenance mới trên cùng thẻ khi có giao dịch chưa rõ kết quả.

## Dữ liệu và hợp đồng

- Migration V6: `card_wallets` giữ snapshot đã confirm; `top_up_intents` giữ PENDING/UNKNOWN/SUCCESS/REJECTED và nội dung bất biến.
- SQLite bổ sung `top_up_journal`, chỉ chứa ID/handle/counter/số tiền/receipt đã allowlist, không chứa PIN/password/hồ sơ/raw APDU.
- POST `/api/v1/terminal/top-ups`; GET `.../top-ups/{id}`; POST `.../{id}/confirm`, `.../{id}/uncertain`.
- GET `/api/v1/cards/by-handle/{handle}/wallet`: snapshot hoặc null và tối đa100 giao dịch gần nhất. OPERATOR theo scope chủ thẻ; AUDITOR nhận masked.
- Tiền/counter lẻ trong JSON bị từ chối, không tự cắt phần thập phân.
- Hợp đồng byte: [protocol/top-up.md](../protocol/top-up.md).

## Kiểm chứng tự động và giới hạn

MySQL portable9.1 chỉ chạy tại3307 trong `.local`; backend thử8081, Angular thử4201. Không migrate MySQL3306 hoặc thay applet JCIDE của người dùng.

- Backend: 52 tests PASS trên MySQL test, gồm migrationV5/V6, lưu ảnh sau confirm, intent/receipt/idempotency/scope, UNKNOWN và chặn maintenance.
- Desktop: 35 tests PASS; có regression RED→GREEN cho reserve403 không để journal quầy bị kẹt khi intent không tồn tại.
- Applet nguồn: 52 checks phát hành/PIN, 38 maintenance và65.611 wallet APDU PASS; bao gồm counter giới hạn, byte carry, replay/conflict, auth và từ chối vượt trần.
- Tích hợp nguồn applet → CardClient → HTTP → MySQL PASS: nạp đúng, từ chối vượt trần, mất phản hồi APDU và HTTP qua restart không cộng lại.
- JavaFX PASS: đọc ví, nạp50.000đ, số dư xác nhận và xóa PIN; hồi quy phát hành/hồ sơ/ảnh/PIN và desktop thống nhất cũng PASS.
- Trình duyệt sau restart backend: 21 tests PASS, gồm ví/ảnh doubles, lịch sử ví live không trùng ACK, ảnh đã confirm vẫn giải mã/hiển thị được, đăng nhập, phát hành và maintenance. Hai ca bridge được skip vì không bật fixture bridge riêng. Log `.local/topup-browser-suite.log` ghi đầy đủ kết quả.

Artifact kiểm thử (ignored): `.local/backend-full-test.log`, `desktop-app/target-wallet-tests.log`, `.local/topup-full-integration.log`, `integration-tests/target/topup-e2e/result.json`, `integration-tests/target/wallet-ui.png`, `admin-web/test-results/wallet-live.png`.

Mốc1 chưa được đánh dấu nghiệm thu JCIDE: source API doubles không chứng minh rollback khi mất điện, EEPROM qua restart simulator hoặc khả năng transaction buffer trên Java Card thật. Chưa build CAP vì máy kiểm thử không có JAVACARD_KIT_ROOT. Chưa có kiểm thử race nhiều transaction đồng thời; các ca MySQL hiện kiểm tra tuần tự và dùng khóa FOR UPDATE.

## Checklist nghiệm thu JCIDE còn lại

- [ ] Phát hành một thẻ thử trống với capability7, đọc hồ sơ/ảnh và ví0.
- [ ] Upload ảnh, reload/restart backend/web vẫn hiển thị; thay ảnh gián đoạn giữ ảnh cũ.
- [ ] Đổi PIN, PIN cũ bị từ chối, PIN mới dùng được với thao tác ví.
- [ ] Nạp50.000đ; đọc lại đúng số dư/counter, web có đúng một giao dịch.
- [ ] Nạp vượt giới hạn lần/trần ví và kiểm tra không tăng sai số dư.
- [ ] Mô phỏng mất phản hồi/đóng ứng dụng ở điểm cho phép; đối chiếu đúng thẻ không nạp lại.
- [ ] Ghi rõ giới hạn reset/persistence của phiên JCIDE, không xóa/cài lại thẻ đang UNKNOWN.

Sau nghiệm thu mốc1 và ổn định nạp tiền: tiếp tục mốc4 vé lượt, mốc5 vé tháng rồi W2; nhiều thẻ mô phỏng vẫn ở cuối G2.
