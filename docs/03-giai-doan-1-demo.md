# Giai đoạn 1 xây dựng demo tối thiểu

Tài liệu này mô tả mốc G1 lịch sử. Source hiện hành đã chuyển sang protocol 2 phát hành một lần; source G1 giữ tại `card-applet/legacy-stage-1/TransportApplet.java`. Khi chạy bản hiện tại theo [tài liệu 15](15-phat-hanh-the-va-xem-tren-web.md), thẻ mới chưa có PIN/hồ sơ mẫu.

Mục tiêu là một ứng dụng JavaFX xác thực PIN và đọc hồ sơ mẫu thật sự từ applet trong JCIDE. Chưa làm ảnh, nạp tiền, AES hoặc chữ ký trong giai đoạn này.

Trạng thái cập nhật theo trao đổi ngày 29/11/2026: người dùng xác nhận kết nối JavaFX/PCSC, nhập PIN và đọc hồ sơ thành công. Kết quả NO_READER ban đầu đã được vượt qua; toàn bộ G1-01..09 chưa đủ bằng chứng nghiệm thu. Xem [hướng dẫn chạy](09-huong-dan-chay-giai-doan-1.md) và [báo cáo bằng chứng](10-ket-qua-giai-doan-1.md). Website/backend là kế hoạch bổ sung từ G2, không phải điều kiện để chạy G1.

Thời gian dự kiến 4 đến 5 ngày làm việc sau khi hoàn tất chuẩn bị. Nếu PC/SC chưa kết nối được thì chưa bắt đầu tính mốc giao diện.

## Điều kiện đầu vào

- [ ] Đã gửi APDU từ Java console vào JCIDE.
- [x] Chốt AID, CLA, INS và mã phản hồi cho các lệnh của giai đoạn 1 tại `protocol/examples/stage-1.md`.
- [ ] Biết cách reset mô phỏng và phân biệt với cài lại applet.
- [x] Có dữ liệu giả: Nguyễn Văn An, DEMO000001, PIN công khai 123456.

## Bước 1 tạo applet tối thiểu

1. Tạo TransportApplet với install, select, deselect và process phù hợp API mục tiêu.
2. Thêm GET_STATUS trả phiên bản, trạng thái và số lần thử PIN còn lại.
3. Từ chối INS/CLA không hỗ trợ và dữ liệu có độ dài sai.
4. Đảm bảo lệnh SELECT không bị diễn giải như lệnh nghiệp vụ.

Đầu ra: gửi APDU bằng công cụ JCIDE và nhận phản hồi ổn định. Lưu ví dụ hex không chứa bí mật thật.

## Bước 2 triển khai PIN

1. Tạo OwnerPIN với tryLimit bằng 5 và độ dài tối đa phù hợp PIN 6 chữ số.
2. Chốt cách xử lý payload PIN sai định dạng và kiểm thử rõ ràng; không để lỗi định dạng mở đường thử PIN miễn phí.
3. Trước mỗi lần kiểm tra PIN mới, dọn quyền xác thực cũ.
4. PIN đúng cho phép đọc hồ sơ; PIN sai trả số lần còn lại; PIN khóa không được gọi check như đường bỏ qua trạng thái khóa.
5. END_SESSION và deselect xóa quyền xác thực.
6. Không tạo lệnh reset số lần thử công khai.

OwnerPIN quản lý bộ đếm và trạng thái xác thực. Các cập nhật bộ đếm khi trình PIN không tham gia rollback transaction; không bọc check trong transaction rồi mong abort khôi phục số lần thử. [Oracle OwnerPIN](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacard/framework/OwnerPIN.html).

## Bước 3 đọc hồ sơ mẫu

1. Lưu mã thẻ và tên mẫu trong applet bằng định dạng đã đặc tả.
2. READ_PROFILE kiểm tra PIN trước khi trả dữ liệu.
3. Desktop decode UTF-8 đúng, có thử tên tiếng Việt có dấu.
4. GET_STATUS không trả hồ sơ và không thay thế READ_PROFILE.

Chưa mã hóa dữ liệu ở mốc này. Chỉ dùng hồ sơ giả và ghi rõ trạng thái chưa có AES trên màn hình giới thiệu demo hoặc hướng dẫn.

## Bước 4 xây lớp giao tiếp desktop

Tạo CardTransport, PcscTransport, CardClient, ApduCodec và đối tượng lỗi có cấu trúc. CardClient cung cấp getStatus, verifyPin, readProfile và endSession.

Quy định trạng thái kết nối: DISCONNECTED, CONNECTED, APPLET_SELECTED, AUTHENTICATED và PIN_BLOCKED. Desktop phản ánh trạng thái thẻ; không tin cờ AUTHENTICATED cục bộ để bỏ kiểm tra phía applet.

Tạo thông báo riêng cho không có đầu đọc, không có thẻ mô phỏng, SELECT sai AID, PIN sai và mất kết nối. Khi chưa rõ lỗi, giữ mã SW kỹ thuật để debug nhưng không ghi PIN vào log.

## Bước 5 làm giao diện nhỏ

Một cửa sổ gồm chọn đầu đọc, kết nối, trạng thái thẻ, ô PIN, nút xác thực, vùng mã thẻ/họ tên và nút kết thúc phiên.

- [ ] Giao tiếp chạy nền, màn hình không treo.
- [ ] Vô hiệu thao tác lặp khi APDU đang xử lý.
- [ ] Xóa ô PIN sau khi dùng, không lưu vào file/cấu hình.
- [ ] Mất kết nối thì xóa hồ sơ đang hiển thị và yêu cầu xác thực lại.
- [ ] Log chỉ giữ loại lệnh, thời gian, mã kết quả; không dump payload nhạy cảm.

## Kiểm thử bắt buộc

| Mã | Thao tác | Kết quả |
| --- | --- | --- |
| G1-01 | Kết nối và SELECT đúng AID | Thành công |
| G1-02 | Đọc hồ sơ trước PIN | Từ chối |
| G1-03 | PIN đúng rồi đọc | Tên và mã thẻ khớp applet |
| G1-04 | Sai 2 lần, đúng 1 lần | Bộ đếm trở lại 5 |
| G1-05 | Sai đủ 5 lần | Khóa; PIN đúng sau đó vẫn bị từ chối |
| G1-06 | Reset sau khi sai 3 lần | Số lần còn lại vẫn 2 nếu reset giữ bộ nhớ bền vững |
| G1-07 | END_SESSION hoặc deselect rồi đọc | Từ chối cho đến khi xác thực lại |
| G1-08 | Lệnh sai độ dài, INS/CLA sai | Lỗi đúng loại, không hỏng trạng thái |
| G1-09 | Tắt kết nối mô phỏng khi thao tác | UI không treo, quay về trạng thái cần kết nối |

## Nghiệm thu và bàn giao

- [ ] Chạy được từ đầu theo hướng dẫn trên cùng máy phát triển.
- [ ] Không có dữ liệu hồ sơ hardcode trong controller thay cho phản hồi thẻ.
- [ ] G1-01 đến G1-09 có kết quả và bằng chứng.
- [x] Có mã nguồn applet/desktop, cấu hình giao thức và hướng dẫn khởi động tại `docs/09-huong-dan-chay-giai-doan-1.md`.
- [ ] Giữ phiên bản ổn định, đề xuất tên mốc stage-1-demo.

Chỉ chuyển sang giai đoạn 2 khi luồng JavaFX đến JCIDE đã ổn định. Không dành thời gian làm dashboard hoặc hiệu ứng trước khi mốc này chạy được.
