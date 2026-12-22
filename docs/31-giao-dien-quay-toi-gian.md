# Giao diện quầy tối giản

Giao diện JavaFX được rút gọn cho mô phỏng quầy dịch vụ, mặc định khoảng1040×720 và hỗ trợ cửa sổ từ860×600.

- Một thanh công cụ nhỏ, ba tab quầy/bus/metro và một vùng thao tác chính. Bỏ banner, khung hướng dẫn nhiều bước và hai cột bên luôn hiển thị.
- Quầy: nhập PIN giữa màn hình, bấm Tiếp tục, chọn một trong bốn dịch vụ. Trong mỗi dịch vụ chỉ có nội dung đang chọn và nút ← Dịch vụ để quay lại; không hiện thêm thanh tab con.
- Thông tin thẻ: ảnh trong khung cố định, tên chủ thẻ nổi bật, mã thẻ/ngày sinh/đối tượng chia thành từng dòng nhãn–giá trị. Ngày sinh theo định dạng dd/MM/yyyy, đối tượng có nền xanh nhạt, nút Làm mới đặt bên phải tên. Biểu mẫu chỉnh sửa được thu gọn trong Sửa thông tin. Đối tượng chỉ được xem tại quầy; lưu tên/ngày sinh giữ nguyên đối tượng đã đọc từ thẻ. API quầy từ chối yêu cầu thay đổi đối tượng.
- Nạp tiền giữ số dư, các mệnh giá, ô số tiền và nút Nạp tiền.
- Vé tháng giữ ví/vé hiện tại, gói30ngày, xác nhận thu phí và nút mua/gia hạn.
- Trạm giữ nút Đọc thẻ, trạng thái ví/vé, chọn trạm và xác nhận lượt đi. Trả bằng ví vẫn cần người dùng xác nhận riêng.
- Nút Bàn phím mở/đóng bàn phím cảm ứng khi cần. Có thể dùng bàn phím máy tính bình thường; Enter tại ô PIN cũng xác nhận.
- Đổi PIN yêu cầu xác thực PIN cũ, PIN mới gồm6chữsố và phải khác PIN cũ, hai lần nhập PIN mới phải khớp. Mã trùng bị chặn ngay tại biểu mẫu và lớp nghiệp vụ trước khi tạo giao dịch hoặc ghi PIN mới.
- Nút Đầu đọc mở/đóng lựa chọn đầu đọc, kết nối/ngắt và trạng thái thiết bị. Không hiện các thông tin này mặc định.
- Ngày giao dịch và hỗ trợ đối chiếu nằm trong phần thu gọn. Mã giao dịch có trong tooltip kết quả; thông báo thành công hoặc lỗi vẫn hiện khi cần.
- Thông báo dùng chữ lớn, khung đỏ cho lỗi và khung xanh cho thành công. PIN sai hiện ngay dưới ô PIN, kèm số lần thử còn lại và viền đỏ của ô nhập. Lỗi kết nối hiện phía trên vùng thao tác; kết quả giao dịch hiện ở đầu biểu mẫu. Không đưa thông báo xuống góc chân cửa sổ hoặc tự ẩn theo thời gian.

Luồng PIN, quyền thiết bị, hàng đợi, journal và giao thức thẻ không thay đổi. Chỉ cần dừng và chạy lại `DesktopLauncher` để dùng giao diện mới.

Kiểm tra:71 unit test desktop và sáu smoke test JavaFX; ảnh các màn hình tại `integration-tests/target/customer-{welcome,services,counter,wallet,pass}.png`, `counter-service-menu.png` và `station-no-pin.png`.

Ảnh kiểm tra thông báo PIN sai: `integration-tests/target/customer-pin-error.png`. Smoke test kiểm tra cả vị trí dưới ô PIN, cỡ chữ, phân biệt lỗi/thành công và vị trí thông báo mất kết nối.
