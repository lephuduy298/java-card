# Quy tắc làm việc trong dự án

## Backend phụ dùng để kiểm thử

- Có thể tạm dừng backend đang chạy, kể cả backend từ IDE, để chạy backend phụ phục vụ kiểm thử khi cần. Không cần xin xác nhận riêng cho việc này.
- Trước khi thay thế tiến trình, kiểm tra tiến trình đang giữ cổng và xác minh đó là backend của dự án. Ghi lại PID và cổng của backend phụ do mình khởi động.
- Sau khi kiểm thử xong, phải tắt backend phụ và giải phóng cổng đã sử dụng, đặc biệt là cổng **8080**, để người dùng có thể chạy backend từ IDE mà không gặp lỗi `Port 8080 was already in use`.
- Dọn tiến trình kiểm thử cả khi kiểm thử lỗi hoặc công việc bị ngắt; dùng `try/finally` khi có thể. Khi tiếp tục công việc sau gián đoạn, kiểm tra và dọn backend phụ còn chạy.
- Khi dọn, xác minh lại PID và tiến trình trước khi dừng; không dừng hàng loạt các tiến trình Java.
- Không để backend phụ tiếp tục chạy sau khi kết thúc công việc, trừ khi người dùng yêu cầu giữ chạy. Nếu đã tạm dừng backend từ IDE, thông báo rằng người dùng có thể bấm Run lại sau khi cổng đã được giải phóng.

## Ứng dụng desktop phụ

- Nếu mở JavaFX phụ để kiểm thử, phải đóng bản phụ sau khi kiểm tra, trừ khi người dùng yêu cầu giữ chạy. Bản phụ còn chạy có thể giữ cổng **18768** và độc chiếm kết nối tới thẻ mô phỏng ở cổng **19225**, khiến bản chạy từ IDE báo lỗi.
- Khi xử lý xung đột, xác minh PID để chỉ đóng bản phụ do mình mở; giữ bản IDE mà người dùng đang sử dụng. Không dừng hoặc khởi tạo lại VM JCIDE, không cài lại CAP hay xóa dữ liệu thẻ để giải phóng kết nối.
