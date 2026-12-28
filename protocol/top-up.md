# Ví và nạp tiền (protocol 2)

Luồng web mới dùng các lệnh `17`, `80..85` và xác thực quyền quầy; xem [đặc tả nạp tại quầy](counter-top-up.md). Các lệnh `60..62` dưới đây là luồng cũ. Trên thẻ đã cấp quyền nạp mới, `61` bị từ chối kể cả khi PIN đúng. Chỉ luồng cũ có mức chứng cứ `TERMINAL_REPORTED`; luồng mới lưu biên nhận có AES-CMAC.

Cập nhật PC/SC T=0: mã logic `60..62` được truyền thành `70..72`; applet hỗ trợ cả hai nhóm và báo capability `0x3F`. Layout dữ liệu giữ nguyên. Xem [bản sửa và cách nạp tiền](../docs/34-nap-tien-va-loi-pcsc-t0.md).

MVP dữ liệu giả, mức chứng cứ `TERMINAL_REPORTED`; chưa AES hoặc chữ ký thiết bị.
GET_STATUS vẫn trả protocolVersion `2`; capability flags thêm mask `0x04` (tổng hiện tại `0x07`). Không đổi APDU phát hành hoặc maintenance.

Mọi APDU dưới đây dùng CLA `80`, P1/P2 `00`. Các số nhiều byte dùng big-endian; UUID là 16 byte theo thứ tự MSB rồi LSB. Tiền là số nguyên đồng, unsigned u32. Thẻ mới phát hành có counter 0 và số dư 0.

| INS | Lệnh | Dữ liệu yêu cầu | Phản hồi khi SW9000 |
| --- | --- | --- | --- |
| `60` | GET_WALLET | rỗng | counter:u16 + balance:u32 (6 byte) |
| `61` | TOP_UP | UUID16 + expectedCounter:u16 + amount:u32 (22 byte) | receipt (31 byte) |
| `62` | GET_TRANSACTION_RESULT | rỗng | receipt gần nhất (31 byte) |

Cả ba lệnh yêu cầu thẻ đã phát hành và VERIFY_PIN thành công trong phiên hiện tại. TOP_UP luôn kết thúc quyền PIN và phiên upload ảnh, kể cả khi lỗi hoặc replay. Deselect kết thúc quyền PIN; số dư và receipt vẫn được giữ. GET_WALLET/GET_TRANSACTION_RESULT không tiêu thụ quyền PIN, tương tự các lệnh đọc khác; ứng dụng yêu cầu nhập PIN mới cho từng thao tác của người dùng.

Receipt có thứ tự:

| Offset | Độ dài | Nội dung |
| --- | --- | --- |
| 0 | 16 | UUID intent |
| 16 | 2 | counter sau giao dịch |
| 18 | 4 | amount |
| 22 | 4 | balanceBefore |
| 26 | 4 | balanceAfter |
| 30 | 1 | result: 1 SUCCESS, 2 REJECTED |

Ví tối đa 10.000.000 đồng. Amount từ 1 đến 5.000.000 đồng. Vượt trần ví là từ chối nghiệp vụ: SW9000, result2, before bằng after; counter vẫn tăng. Cả SUCCESS và REJECTED cập nhật số dư, counter, receipt trong cùng Java Card transaction. Thẻ chỉ giữ receipt gần nhất.

Replay đúng UUID, expectedCounter và amount của receipt gần nhất trả nguyên receipt cũ, không tăng counter hoặc ghi lại số dư. Cùng UUID nhưng khác nội dung trả SW6985. UUID đã cũ hơn receipt gần nhất bị chặn khi dùng expectedCounter cũ. Counter dừng ở 32767; replay receipt gần nhất vẫn được phép tại giới hạn này.

| SW | Ý nghĩa |
| --- | --- |
| `6982` | Chưa xác thực PIN |
| `6985` | Chưa phát hành, expectedCounter sai/hết counter, hoặc cùng UUID khác nội dung |
| `6A80` | UUID toàn zero, amount zero hoặc lớn hơn 5.000.000 |
| `6700` | Độ dài body sai |
| `6A86` | P1/P2 sai |
| `6A88` | Chưa có receipt |

Các lỗi validation không tạo receipt và không tăng counter. Amount/UUID được kiểm tra sau phát hiện replay/conflict UUID gần nhất; conflict luôn trả 6985.

Nếu mất phản hồi TOP_UP, terminal phải giữ trạng thái chưa rõ và đối chiếu bằng GET_TRANSACTION_RESULT trên cùng thẻ/cùng intent sau VERIFY_PIN mới. Không tự gửi lại TOP_UP sau WRITE_STARTED. Chỉ confirm backend khi receipt khớp đầy đủ intent; không coi SW9000 một mình là SUCCESS nghiệp vụ.

`tools/test-applet.ps1` chạy source harness bao gồm WalletChecks. Harness không mô phỏng mất điện/rollback transaction thật và không thay thế nghiệm thu JCIDE hoặc thẻ thật. Không reset/cài lại JCIDE để chạy các kiểm tra này.
