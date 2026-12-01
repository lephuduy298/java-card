# Hợp đồng byte giai đoạn 1 (protocolVersion = 1)

Vector lịch sử cho source `card-applet/legacy-stage-1/TransportApplet.java`. Source hiện hành dùng [protocol 2](stage-2-issuance.md); thẻ vừa cài chưa được phát hành và không có PIN/hồ sơ mẫu G1.

Cấu hình AID có thẩm quyền: `protocol/stage-1.properties`. File `.jcproj` và `debugConfig.xml` là bản sao dành cho JCIDE; khi đổi AID phải cập nhật cả hai. Package AID `F05452414E01`, applet/instance AID `F05452414E0101` (AID thử nghiệm cục bộ).

CLA `80`, P1/P2 `00`. Chỉ dùng basic logical channel, short APDU. GET_STATUS/READ_PROFILE gửi Le `00` (256); END_SESSION có thể gửi case 1 hoặc Le `00`. Không hỗ trợ extended APDU, command chaining hoặc payload >255 byte. VERIFY dùng case 3, không cần Le. Không tự gửi lại VERIFY sau lỗi đường truyền.

## Request/response

| Lệnh | Request hex | Response hex sau cài mới |
| --- | --- | --- |
| SELECT | `00 A4 04 00 07 F0 54 52 41 4E 01 01 00` | `90 00` |
| GET_STATUS | `80 10 00 00 00` | `01 01 05 01 90 00` |
| READ_PROFILE trước PIN | `80 30 00 00 00` | `69 82` |
| VERIFY PIN demo đúng | `80 20 00 00 06 31 32 33 34 35 36` | `90 00` |
| READ_PROFILE sau PIN | `80 30 00 00 00` | `01 00 0A 44 45 4D 4F 30 30 30 30 30 31 02 00 10 4E 67 75 79 E1 BB 85 6E 20 56 C4 83 6E 20 41 6E 90 00` |
| END_SESSION | `80 11 00 00 00` | `90 00` |
| PIN sai, còn 4 lượt | `80 20 00 00 06 30 30 30 30 30 30` | `63 C4` |
| PIN thiếu chữ số, còn 3 lượt | `80 20 00 00 02 31 32` | `63 C3` |
| INS không hỗ trợ | `80 7F 00 00 00` | `6D 00` |
| CLA không hỗ trợ | `00 10 00 00 00` | `6E 00` |
| GET_STATUS có payload | `80 10 00 00 01 FF` | `67 00` |
| P1 khác 0 | `80 10 01 00 00` | `6A 86` |

PIN `123456`, mã `DEMO000001`, tên `Nguyễn Văn An` đều là dữ liệu giả công khai dành riêng cho demo. Các phản hồi trên là vector mong đợi; chưa phải bản ghi đo từ JCIDE.

GET_STATUS trả đúng 4 byte: version `01`, lifecycle (`01` hoạt động, `02` khóa), tries `00..05`, capabilities `01` (hồ sơ mẫu, không AES). Không chứa cờ xác thực hay hồ sơ. Thẻ bị khóa trả `01 02 00 01 90 00`. SELECT vẫn cho phép kiểm tra trạng thái thẻ khóa.

Hồ sơ gồm chính xác TLV tag `01` (mã thẻ, 1..24 byte), `02` (tên, 1..120 byte). Length là uint16 big endian; UTF-8 nghiêm ngặt. Không chấp nhận tag lạ/trùng, thiếu tag, length không hợp lệ hoặc byte thừa.

## Chính sách PIN và lỗi

Mỗi VERIFY có header hợp lệ là một lần trình PIN: payload phải đúng 6 chữ số ASCII. Sai độ dài (kể cả rỗng hoặc dài hơn 6) hay có ký tự khác chữ số đều dùng `OwnerPIN.check` với length 0 để tiêu thụ một lượt, trả `63Cx`. Payload hợp lệ được nhận đủ từng phần trước khi check. Lần sai cuối trả `63C0`; các lần sau trả `6983` và không gọi check nữa. PIN đúng đặt lại 5 lượt.

VERIFY luôn xóa quyền cũ trước khi kiểm tra P1/P2 hoặc payload. Lỗi framing (không nhận đủ Lc), CLA/INS không hợp lệ, P1/P2 khác 0 không phải lần so sánh PIN, không cung cấp kết quả đúng/sai của PIN; framing sai trả `6700`, P1/P2 sai trả `6A86`. Lỗi runtime ngoài dự kiến dọn phiên và trả `6F00`. Không có lệnh công khai reset bộ đếm.

END_SESSION, deselect và SELECT lại hủy quyền. OwnerPIN quản lý trạng thái xác thực transient trên reset; cần kiểm thử reset giữ EEPROM trên JCIDE. Cài lại applet tạo vòng đời mới (5 lượt) và không phải bằng chứng reset giữ bộ đếm.
