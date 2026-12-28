# Chuẩn bị môi trường và chốt nghiệp vụ

Hoàn thành phần này trước giai đoạn 1 để tránh chọn giao thức, phiên bản hoặc thuật toán mà môi trường thực tế không hỗ trợ. Đây là các quyết định thiết kế đề xuất cho đồ án; những dòng cần xác minh chỉ được coi là chốt khi đã có kết quả chạy thử hoặc thống nhất với giảng viên.

## Phạm vi sản phẩm

Demo chạy trên một máy Windows gồm applet JCIDE, JavaFX, backend, MySQL và website quản trị. Ba chế độ JavaFX đại diện cho chủ thẻ, quầy dịch vụ và trạm kiểm soát; website phục vụ nhân viên quản trị, không kết nối PC/SC trực tiếp. Trong bản cuối, chuyển chế độ giao diện không tự cấp quyền; applet kiểm tra danh tính thiết bị, backend kiểm tra quyền API độc lập.

Phạm vi bắt buộc gồm PIN có thể đổi và khóa sau 5 lần sai; hồ sơ có ảnh; AES với khóa từ PIN; cập nhật hồ sơ; nạp tiền; gia hạn vé tháng; sử dụng cùng thẻ cho xe buýt và tàu điện; xác thực PIN và khóa công khai cho từng nghiệp vụ nhạy cảm.

Website quản trị và đồng bộ JavaFX → backend đã được thêm vào phạm vi; kế hoạch chi tiết ở [tài liệu 11](11-website-quan-tri-va-dong-bo.md). Bản đầu chỉ demo một máy, chưa vận hành nhiều quầy/trạm thực tế, thanh toán ngân hàng, cổng hành khách, ứng dụng di động hoặc giảm giá chuyển tuyến. Nếu giảng viên yêu cầu tính cước theo điểm lên/xuống thì phải sửa mô hình trước giai đoạn 2; hiện dùng một lần xác nhận cho một lượt đi.

MVP yêu cầu backend online cấp/ghi intent trước mỗi thao tác ghi thẻ. Mất mạng sau commit dùng SQLite journal/outbox để đồng bộ lại, không gửi lại nghiệp vụ thẻ. Database trung tâm quản lý danh sách và báo cáo; số dư/vé hiển thị có thời điểm quan sát, không thay quyết định của thẻ. Báo mất/tạm ngưng trong registry không phải mở/khóa PIN từ xa.

## Quy tắc nghiệp vụ đề xuất

| Mục | Quy tắc |
| --- | --- |
| PIN | Đúng 6 chữ số ASCII; tối đa 5 lần sai liên tiếp; đúng thì đặt lại số lần thử |
| Thẻ khóa | Từ chối PIN và nghiệp vụ được bảo vệ; không có lệnh mở khóa công khai |
| Hồ sơ | Mã thẻ hiển thị, họ tên, ngày sinh, đối tượng ưu tiên và ảnh |
| Ưu tiên | Bình thường, học sinh, sinh viên, người cao tuổi; chỉ quầy được xác nhận/chỉnh đối tượng |
| Vé lượt | Trừ số dư theo giá tuyến và mức ưu tiên |
| Vé tháng | Có ngày bắt đầu, ngày kết thúc và danh sách tuyến hợp lệ |
| Chế độ vé | Có thể có cả ví và vé tháng; ưu tiên vé tháng hợp lệ, nếu không hợp lệ thì yêu cầu người dùng xác nhận chuyển sang trả bằng ví |
| Nạp tiền | Chỉ quầy dịch vụ; số tiền dương và không vượt trần số dư |
| Gia hạn | Chỉ quầy; bỏ chọn “Đã thu tiền vé tại quầy” để thanh toán bằng ví, tích chọn nếu đã thu riêng thì giữ số dư. Thiếu tiền không thay đổi ví/vé |
| Ngày giờ | Thiết bị cung cấp; bản cuối thời gian được ký cùng yêu cầu; thiết bị được tin cậy về nguồn thời gian |
| Mỗi nghiệp vụ | Nạp tiền, gia hạn và qua trạm đều cần một lần xác thực PIN mới |
| Ảnh | JPEG hoặc PNG; ứng dụng giảm kích thước trước khi gửi; đề xuất tối đa 8 KiB nếu phép thử bộ nhớ cho phép |

Mức giá chỉ phục vụ demo: xe buýt B01 8.000 đồng, tàu điện M01 15.000 đồng; học sinh/sinh viên giảm 50%, người cao tuổi giảm 100%. Đây không phải bảng giá thực tế. Dù miễn phí, vẫn phải xác thực và ghi nhận lượt đi.

Tiền dùng số nguyên đồng. Đề xuất trần số dư 10.000.000 đồng, mức nạp tối đa mỗi lần 5.000.000 đồng. Chốt các giá trị trong cấu hình nghiệp vụ trước khi viết kiểm thử.

## Phân quyền

| Thao tác | Chủ thẻ | Quầy | Trạm |
| --- | --- | --- | --- |
| Xem hồ sơ sau PIN | Có | Khi chủ thẻ đồng ý và nhập PIN | Chỉ dữ liệu tối thiểu phục vụ kiểm soát |
| Đổi PIN | Có | Không thay người dùng qua lệnh quản trị thông thường | Không |
| Đổi tên và ảnh | Có sau PIN | Có sau xác thực phù hợp | Không |
| Đổi ngày sinh, đối tượng ưu tiên | Không | Có sau xác thực phù hợp | Không |
| Đổi mã thẻ sau phát hành | Không | Không; mã nghiệp vụ cố định cho vòng đời thẻ | Không |
| Nạp tiền, gia hạn | Không | Có, đồng thời cần PIN chủ thẻ | Không |
| Xác nhận chuyến đi | Không | Không | Có, đồng thời cần PIN chủ thẻ |
| Phát hành | Không | Chỉ trong trạng thái chưa phát hành, theo quy trình khởi tạo |

Trong demo, PIN do người đóng vai chủ thẻ nhập. Không lưu PIN để tự điền cho các giao dịch sau.

Quyền web ADMIN/OPERATOR/AUDITOR được mô tả riêng ở tài liệu 11. Tài khoản quản trị không tự cấp quyền ký APDU. Yêu cầu sửa hồ sơ trên web chờ quầy thực hiện trên thẻ; không ghi đè snapshot thành trạng thái đã áp dụng. Giá gói vé tháng, danh mục trạm và trường hồ sơ được phép sao lên server phải chốt trước triển khai G2.

## Công việc chuẩn bị

### Bước 1 ghi nhận công cụ

- [ ] Ghi phiên bản JCIDE, phiên bản Java Card mục tiêu và hệ điều hành.
- [ ] Xác định JDK mà công cụ build applet yêu cầu.
- [ ] Ghi cấu hình desktop JDK 21/JavaFX 21.0.2 đã build; đối chiếu cấu hình JCIDE thực tế. Applet dùng toolchain riêng.
- [ ] Ghi đường dẫn công cụ bằng cấu hình cục bộ, không hardcode đường dẫn cá nhân trong mã nguồn.
- [ ] Kiểm tra khả năng lưu và nạp lại trạng thái mô phỏng của JCIDE.

### Bước 2 chứng minh kết nối

1. Tạo applet tối thiểu, đặt AID thử nghiệm và chạy trong JCIDE.
2. Gửi SELECT và GET_STATUS bằng công cụ APDU trong JCIDE.
3. Bật PC/SC ảo và cài thành phần đầu đọc ảo nếu bản JCIDE yêu cầu.
4. Viết Java console dùng TerminalFactory để liệt kê đầu đọc.
5. Kết nối, gửi SELECT và GET_STATUS từ Java console.
6. Ghi tên đầu đọc, phản hồi và các bước khởi động vào hướng dẫn chạy.

Nếu console chưa thấy đầu đọc thì xử lý driver, trạng thái debugger và cấu hình PC/SC trước khi làm giao diện. Không mặc định JCIDE có socket TCP với cổng cụ thể. Nếu PC/SC không hoạt động, phải xác minh giao diện kết nối khác được chính bản JCIDE hỗ trợ rồi cập nhật kiến trúc transport.

### Bước 3 lập bảng khả năng mật mã

| Khả năng | Phép thử cần chạy | Kết quả |
| --- | --- | --- |
| AES | Tạo khóa, mã hóa và giải mã dữ liệu mẫu | Chưa kiểm tra |
| MAC hoặc AEAD | Xác thực thành công và từ chối dữ liệu bị sửa | Chưa kiểm tra |
| KDF | Dẫn xuất khóa có salt, đo thời gian và RAM | Chưa kiểm tra |
| Random | Sinh challenge, IV/nonce và salt | Chưa kiểm tra |
| RSA hoặc ECC | Sinh/nạp khóa, ký và xác minh; thử độ dài khóa dự kiến | Chưa kiểm tra |
| Transaction | Cập nhật nhỏ, thử abort và commit | Chưa kiểm tra |
| Bộ nhớ | Dữ liệu hồ sơ, hai vùng mã hóa và ảnh dự kiến | Chưa kiểm tra |

Không coi ví dụ trong tài liệu Java Card phiên bản mới là bằng chứng bản JCIDE hiện có hỗ trợ tính năng đó.

## Đầu ra và điều kiện chuyển giai đoạn

- [ ] Có quy tắc nghiệp vụ, bảng quyền và bảng giá demo đã thống nhất.
- [ ] Có bản ghi phiên bản và hướng dẫn gửi APDU từ Java console.
- [ ] Đã thử sớm AES và ít nhất một phương án chữ ký phù hợp.
- [ ] Đã xác định giới hạn APDU và ngân sách bộ nhớ ban đầu.
- [ ] Giảng viên chấp nhận mô phỏng thay cho thẻ thật nếu đây là điều kiện chấm đồ án.
- [ ] Trước G2: hoàn tất W0 về quyền web/terminal, ERD/OpenAPI, chính sách online, journal/outbox và dữ liệu cá nhân; chọn phiên bản backend/frontend/DB tương thích.
- [ ] Phân biệt khóa PIN trên thẻ với trạng thái quản lý server; chốt quy trình đối chiếu khi phát hành hoặc giao dịch mất phản hồi.

## Tài liệu tham khảo

- [JCIDE và khả năng giao tiếp PC/SC ảo](https://github.com/Tolice/JCIDE).
- [Oracle TerminalFactory và PC/SC](https://docs.oracle.com/en/java/javase/21/docs/api/java.smartcardio/javax/smartcardio/TerminalFactory.html).
