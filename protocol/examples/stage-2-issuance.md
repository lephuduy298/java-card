# Protocol 2 — Phát hành một lần

Đặc tả hiện hành từ 30/11/2026. AID giữ tại `protocol/stage-1.properties` để tương thích cấu hình build; protocol.version hiện là 2. Không âm thầm diễn giải applet G1 như applet G2. Source G1 được giữ ở `card-applet/legacy-stage-1/TransportApplet.java`; source đang build là applet G2 chưa phát hành khi install.

## Header và trạng thái

Basic channel, short APDU, CLA `80`, P1/P2 `00`, tối đa 255 byte vào. Các lệnh đọc gửi Le `00`.

| INS | Lệnh | Payload/response |
| --- | --- | --- |
| 10 | GET_STATUS | 4 byte: `02 lifecycle tries 03` |
| 11 | END_SESSION | Không payload; hủy quyền |
| 12 | GET_IDENTITY | Không payload; sau phát hành trả `02 cardHandle[16] issuanceId[16]`, không có hồ sơ/PIN |
| 20 | VERIFY_PIN | 6 chữ số ASCII; chính sách 5 lần giống G1 |
| 30 | READ_PROFILE | Sau PIN; TLV tags 01,02,03,04 bên dưới |
| 40 | INITIALIZE_CARD | Chỉ UNINITIALIZED; payload cố định bên dưới; thành công `9000`, không tự cấp quyền đọc |

Lifecycle: `00` UNINITIALIZED, `01` ACTIVE, `02` PIN_BLOCKED. Capability `03`: profile và issuance/identity; không AES/chữ ký. Install không cài PIN/hồ sơ mặc định. Trên thẻ trống, VERIFY/READ_PROFILE/GET_IDENTITY trả `6985`; GET_STATUS/END_SESSION/SELECT vẫn hoạt động. INITIALIZE lần nữa trên ACTIVE hoặc PIN_BLOCKED đều `6985`, không phải đường reset PIN.

## Payload INITIALIZE_CARD

```text
cardHandle[16]
issuanceId[16]       # UUID: mostSignificantBits big endian, rồi leastSignificantBits
cardCodeLength[1] | cardCode[1..24 ASCII A-Z0-9]
fullNameLength[1] | fullName[1..120 UTF-8]
birthYear[2 big endian] | birthMonth[1] | birthDay[1]
priorityCode[1]     # 0 bình thường, 1 học sinh, 2 sinh viên, 3 cao tuổi
pin[6 ASCII digits]
```

Backend sinh handle bằng SecureRandom và cấp issuanceId/cardCode. JavaFX dùng đúng giá trị trả về, không tạo thẻ chỉ từ trạng thái cache. Backend/desktop kiểm tra ngày sinh 1900..hôm nay; applet kiểm tra ngày lịch hợp lệ 1900..2099 do không có đồng hồ tin cậy. UTF-8 applet từ chối overlong, surrogate, codepoint quá giới hạn và control ASCII; backend chuẩn hóa NFC và từ chối tên rỗng/control. Cần dữ liệu giả ở bản chưa mã hóa.

Tất cả thay đổi persistent (identity, profile, PIN và lifecycle) dùng một transaction. Buffer transient được xóa sau xử lý. CAP đã verify nhưng commit buffer/reset/persistence vẫn phải thử trên JCIDE thực tế; harness không mô phỏng EEPROM/rollback đầy đủ.

READ_PROFILE dùng TLV tag 1 byte/length 2 byte big endian: `01 cardCode`, `02 fullName`, `03 birthDate[4]` cùng định dạng năm/tháng/ngày trên, `04 priorityCode[1]`. Đây là thay đổi có phiên bản so với G1 chỉ có hai tag; desktop vẫn decode hồ sơ G1 để đọc nhưng không cho phát hành vào G1.

## Ví dụ trạng thái (không phải log JCIDE)

```text
SELECT:       00 A4 04 00 07 F0 54 52 41 4E 01 01 00  => 90 00
GET_STATUS:   80 10 00 00 00                        => 02 00 05 03 90 00  # vừa cài
READ_PROFILE: 80 30 00 00 00                        => 69 85
# Sau INITIALIZE thành công:
GET_STATUS:   80 10 00 00 00                        => 02 01 05 03 90 00
READ_PROFILE: 80 30 00 00 00                        => 69 82             # chưa PIN
```

Sai length/framing `6700`, nội dung khởi tạo không hợp lệ `6A80`, lifecycle không cho phép `6985`, PIN chưa đúng `6982`, lỗi runtime đã dọn phiên `6F00`; CLA/INS/P1P2 và PIN retry như G1. VERIFY sai format mất lượt chỉ khi thẻ đã có PIN. Khởi tạo là lệnh phát triển chưa xác thực khóa công khai; credential HTTP không thay kiểm tra chữ ký tại thẻ. G4 phải bảo vệ phát hành và khóa quầy theo thiết kế.
