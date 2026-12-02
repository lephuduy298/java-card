# Vé lượt và vé tháng (protocol 2)

Applet hỗ trợ travel báo capability `0x0F`: bit `0x08` bổ sung cho capability cũ `0x03`/`0x07`. Layout GET_WALLET60, TOP_UP61 và GET_TOPUP_RESULT62 giữ nguyên. Tất cả số nhiều byte dùng big-endian; date4 là year:u16, month:u8, day:u8, giới hạn 2000-01-01..2099-12-31. Ngày do thiết bị cung cấp chưa được ký; đây là dữ liệu demo, không phải thời gian đáng tin.

CLA `80`, P1/P2 `00`. Mọi lệnh cần thẻ đã phát hành và VERIFY_PIN thành công. Lệnh đọc giữ quyền PIN; TRIP/RENEW luôn kết thúc quyền PIN và upload ảnh kể cả validation lỗi hoặc replay. Deselect kết thúc quyền PIN, giữ ví/vé/receipt.

| INS | Lệnh | Body | Kết quả SW9000 |
| --- | --- | --- | --- |
| `63` | GET_PASS | rỗng | scope:u8 + start4 + end4 (9 byte) |
| `64` | TRIP | UUID16 + expectedCounter:u16 + route:u8 + station:u8 + date4 + allowWallet:u8 (25 byte) | receipt49 |
| `65` | RENEW | UUID16 + expectedCounter:u16 + scope:u8 + date4 (23 byte) | receipt49 |
| `66` | GET_TRAVEL_RESULT | rỗng | receipt49 gần nhất thuộc TRIP/RENEW |

Chưa có vé: GET_PASS trả 9 byte zero. Scope1 = B01, scope2 = M01, scope3 = cả hai. Route1 = B01 giá 8.000 đồng, route2 = M01 giá 15.000 đồng; station hợp lệ 1..3 của mỗi tuyến. Priority lấy từ hồ sơ trên thẻ: 0 đủ giá, 1/2 giảm 50%, 3 miễn phí. Không nhận cước hoặc phí gia hạn từ terminal.

TRIP dùng vé tháng nếu đúng tuyến và ngày trong khoảng start..end, bao gồm hai đầu; charge0 ngay cả khi allowWallet1. Vé không hợp lệ và allowWallet0 tạo receipt REJECTED, không trừ ví. Terminal chỉ tạo intent UUID mới với allowWallet1 sau xác nhận rõ ràng của người dùng; không thay body để replay intent đã bị từ chối. Khi allowWallet1, thẻ tính cước theo priority; thiếu tiền tạo REJECTED/INSUFFICIENT, giữ số dư, charge ghi cước cần trả. Thứ tự lý do vé không hợp lệ: NO_PASS, WRONG_ROUTE, NOT_YET_VALID, EXPIRED.

RENEW không trừ ví, charge0, balanceBefore=balanceAfter. Phí demo 200.000/300.000/450.000 đồng được thu mô phỏng tại quầy và xác nhận trên ứng dụng, không phải khoản ghi nợ thẻ. Chưa có vé/hết hạn: start=ngày yêu cầu, end=start+29 ngày. Vé cùng scope còn hạn hoặc sắp hiệu lực: giữ start cũ, end=end cũ+30 ngày. Đổi scope khi vé còn hạn/sắp hiệu lực: REJECTED/SCOPE_CHANGE_ACTIVE và giữ vé cũ. Ngày hết hạn vượt 2099-12-31 trả 6A80, không ghi state/receipt/counter.

| Offset | Độ dài | Receipt49 |
| --- | --- | --- |
| 0 | 16 | UUID |
| 16 | 2 | counter sau giao dịch |
| 18 | 1 | kind: 2 TRIP, 3 RENEW |
| 19 | 1 | route hoặc scope yêu cầu |
| 20 | 1 | station; 0 khi RENEW |
| 21 | 4 | ngày yêu cầu |
| 25 | 1 | allowWallet 0/1; 0 khi RENEW |
| 26 | 4 | charge:u32 |
| 30 | 4 | balanceBefore:u32 |
| 34 | 4 | balanceAfter:u32 |
| 38 | 1 | result: 1 SUCCESS, 2 REJECTED |
| 39 | 1 | reason: 0 OK, 1 INSUFFICIENT, 2 NO_PASS, 3 EXPIRED, 4 WRONG_ROUTE, 5 NOT_YET_VALID, 6 SCOPE_CHANGE_ACTIVE |
| 40 | 1 | resultingPassScope |
| 41 | 4 | resultingPassStart; zero khi scope0 |
| 45 | 4 | resultingPassEnd; zero khi scope0 |

TOP_UP/TRIP/RENEW dùng chung walletCounter, tăng cho mỗi receipt SUCCESS hoặc REJECTED; giới hạn 32767. Số dư, vé, counter, lastFinancialKind và receipt được cập nhật trong một Java Card transaction. Validation lỗi không tạo receipt, không tăng counter. REJECTED giữ nguyên số dư/vé; charge0 trừ trường hợp INSUFFICIENT ghi cước cần trả.

Thẻ chỉ cho đọc kết quả thuộc loại tài chính gần nhất: lastFinancialKind1 TOPUP cho GET_TOPUP_RESULT62, kind2 TRIP/kind3 RENEW cho GET_TRAVEL_RESULT66. Lệnh đọc khác kind trả 6A88, dù vùng receipt cũ còn dữ liệu. Replay cùng UUID, expectedCounter và toàn bộ body của receipt gần nhất trả nguyên receipt, không ghi lại. Cùng UUID gần nhất khác kind/body trả 6985. Receipt cũ hơn bị chặn với expectedCounter cũ. Replay đúng vẫn được phép khi counter đã đạt 32767.

| SW | Ý nghĩa |
| --- | --- |
| `6982` | Chưa xác thực PIN |
| `6985` | Chưa phát hành; counter sai/hết; UUID gần nhất xung đột kind/body |
| `6A80` | UUID zero; ngày/tuyến/trạm/scope/allowWallet sai; gia hạn vượt 2099 |
| `6700` | Body sai độ dài |
| `6A86` | P1/P2 sai |
| `6A88` | Chưa có receipt thuộc kind tài chính gần nhất |

Sau WRITE_STARTED không gửi lại APDU ghi. Đối chiếu receipt trên đúng thẻ bằng lệnh đọc tương ứng với VERIFY_PIN mới; nếu chưa có receipt khớp toàn bộ intent thì giữ UNKNOWN. SW9000 có thể chứa REJECTED; không tự coi là giao dịch SUCCESS. Outbox đã có receipt chỉ gửi lại HTTP confirm.

`tools/test-applet.ps1` chạy AppletChecks, MaintenanceChecks, WalletChecks, TravelChecks trên source với Java Card behavioral doubles. Harness không mô phỏng mất điện hoặc rollback EEPROM thật và không thay thế converter Java Card 2.2.1, JCIDE hay thẻ thật. Chưa tuyên bố AES/chữ ký hoặc chứng cứ cao hơn TERMINAL_REPORTED.
