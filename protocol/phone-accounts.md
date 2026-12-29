# SĐT và bằng chứng cấp tài khoản (bổ sung protocol 2)

CAP mới vẫn trả GET_STATUS protocol 2/capability byte hiện có. Không thêm bit 256. Dùng lệnh tính năng riêng để phân biệt; client cũ vẫn đọc hồ sơ cũ, client mới chấp nhận hồ sơ có SĐT. Không cài lại applet lên thẻ đang có dữ liệu để nâng cấp.

## Nhận diện và hồ sơ

- `80 1C 00 00 00`: trả `01 01`, phiên bản tính năng SĐT/tài khoản 1. CAP cũ trả `6D00` được client nhận diện là chưa hỗ trợ.
- READ_PROFILE thêm TLV tag `05`, length `000A`, mười byte ASCII SĐT chuẩn hóa `0[35789][0-9]{8}`. Không có tag nghĩa là chưa lưu SĐT, không tự suy SĐT từ mã thẻ.
- INITIALIZE giữ payload cũ khi không có số. Khi có số, nối `0A || phone[10]` sau sáu byte PIN. Mọi dữ liệu được kiểm tra trước transaction ghi hồ sơ.
- UPDATE_PROFILE và nội dung COUNTER_UPDATE_PROFILE nối cùng `0A || phone[10]` sau priorityCode. Nếu không có phần nối, CAP mới giữ tag SĐT đang có khi sửa tên/ngày sinh/đối tượng.
- Nội dung PROFILE được cấp quyền có thể dài tối đa 137 byte thay vì 126. SĐT thuộc nội dung được xác thực, không phải trường chỉ do desktop báo cáo. Dữ liệu trên thẻ và backend được xác nhận cùng phoneNumber.

## Bằng chứng tại quầy

`80 1D 00 00 50 <challenge[80]>` trả `proof[96]`, SW `9000`.

Điều kiện: thẻ đã phát hành và đã enroll khóa thẻ hiện có, PIN đã xác thực, đã đổi PIN mặc định nếu được yêu cầu, có SĐT trên hồ sơ. Lệnh này không đổi ví/vé, PIN hoặc revision.

| Offset | Byte | Nội dung challenge |
| --- | --- | --- |
| 0 | 4 | ASCII TACQ |
| 4 | 1 | Phiên bản 01 |
| 5 | 1 | 01 ENROLL, 02 CODE, 03 STATUS |
| 6 | 16 | cardHandle dạng byte |
| 22 | 16 | UUID yêu cầu, hai long theo thứ tự big endian |
| 38 | 16 | Nonce ngẫu nhiên từ backend |
| 54 | 16 | 16 byte đầu SHA-256 của terminalId ASCII |
| 70 | 10 | SĐT ASCII đã xác nhận ở backend |

Applet kiểm tra phiên bản, mục đích, cardHandle và SĐT hiện tại trên chip; không chấp nhận client chọn số khác. Phản hồi gồm 80 byte thân challenge với magic đổi thành TACR, theo sau là AES-CMAC 16 byte của thân phản hồi, sử dụng khóa thẻ đã enroll. Miền TACR tách biệt với nạp tiền và quản trị hồ sơ; không có HTTP API MAC tùy ý.

Backend giữ challenge trong database, gắn với đúng thiết bị/UUID/thẻ/mục đích, hạn 120 giây. Chỉ nhận bằng chứng khớp challenge, MAC hợp lệ, SĐT hiện hành và quyền thiết bị QUAY_DICH_VU. ENROLL/STATUS lặp trong hạn chỉ trả trạng thái; CODE lặp không trả lại mã rõ. Cấp lại mã cần yêu cầu CODE mới và xác nhận của khách. Không gửi PIN lên backend.

Mã kích hoạt/khôi phục thuộc backend, không ghi lên chip. Mã cấp mới gồm 6 chữ số ngẫu nhiên (có thể bắt đầu bằng 0), lưu SHA-256 và phiên bản tài khoản, dùng một lần. Mã kích hoạt có hạn 5 phút; mã khôi phục có hạn 24 giờ. Mã cũ gồm 24 ký tự hex vẫn dùng được đến khi hết hạn hoặc bị cấp lại; mã kích hoạt cũ cũng bị giới hạn 5 phút từ lúc tạo. Tài khoản chờ kích hoạt chỉ trở thành tài khoản đăng nhập sau khi khách tự đặt mật khẩu.
