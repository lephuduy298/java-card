# Không giữ luồng tiếp tục cho yêu cầu lỗi

Web nạp tiền, mua vé tháng, sửa hồ sơ/ảnh và reset PIN không còn lưu tiến trình để người dùng phải tiếp tục. Các khóa sessionStorage cũ được dọn khi mở chức năng. Sau lỗi trước ghi thẻ, có thể đổi gói vé, số tiền hoặc nội dung và xác nhận một yêu cầu mới với UUID mới. Bỏ các nút tiếp tục/đối chiếu và thông báo yêu cầu đã lưu khác kỳ vé hoặc giá hiện tại.

Phát hành web đã dùng từng lần thử riêng và không có hàng chờ; cơ chế này được giữ. Lỗi cập nhật thông tin không khóa các trường nhập. Lịch sử giao dịch đã xác nhận và biên nhận từ chối, như thiếu tiền, vẫn là lịch sử nghiệp vụ.

## Xử lý bên trong

- Backend có mốc `write_started`. Bridge/quầy phải nhận xác nhận `begin-write` trước khi gửi lệnh làm thay đổi thẻ.
- Với giao dịch bằng quyền quầy, bridge lưu `WRITE_REQUESTED` trước khi xin mốc ghi và chỉ chuyển `WRITE_STARTED` sau ACK. Nếu mất ACK ở bước này, nhật ký gốc còn nguyên và chưa có lệnh ghi nào được gửi; hệ thống có thể hoàn tất đúng yêu cầu đã xác nhận một lần.
- Khi lỗi trước mốc này, đóng yêu cầu và giải phóng khóa nghiệp vụ. Yêu cầu tiền/vé chưa ghi được loại khỏi bảng giao dịch đang xử lý; cập nhật thẻ chuyển FAILED và xóa ảnh tạm. Chỉ giữ ID đã đóng trong bảng riêng cùng audit để UUID cũ không bị dùng lại.
- Sau mốc ghi, mất kết nối chưa chứng minh giao dịch thất bại. Web tự lấy yêu cầu gốc từ backend và đọc biên nhận qua bridge, hoặc gửi lại biên nhận trong outbox. Không gửi lại lệnh ghi sau WRITE_STARTED, không tự thực hiện thêm lần nạp/mua.
- Nhật ký của một giao dịch chưa rõ kết quả có thể được tách khỏi slot chung, giữ nguyên payload/biên nhận theo UUID và khôi phục khi tự đối chiếu. Một thẻ khác không bị giữ slot bởi giao dịch đó. Tài khoản, backend và thiết bị gốc phải khớp.
- Nếu không đọc được biên nhận, thẻ đã bị đổi hoặc máy chủ chưa kết nối được, phải xác định kết quả cũ trước khi ghi tiếp trên cùng thẻ. Không xóa bằng chứng tiền chỉ để bỏ thông báo lỗi.

Mốc ghi và đóng yêu cầu khóa cùng hàng hồ sơ thẻ trước khi khóa yêu cầu, tránh tranh chấp giữa hủy, ghi và tạo giao dịch mới. Backend chặn đóng yêu cầu đã bắt đầu ghi và chặn xác nhận hoặc tạo lại UUID đã đóng. READ_PASS grant không có quyền đóng hay bắt đầu ghi.

## Cập nhật

Dừng bản bridge cũ, chạy lại backend để áp dụng Flyway **V20/V21**, sau đó chạy lại JavaFX/bridge đã build. Web dev server tự cập nhật. Lần mở chức năng tiếp theo sẽ tự dọn yêu cầu cũ chắc chắn chưa ghi và các bản lưu trên trình duyệt.

Migration đánh dấu bảo toàn các yêu cầu cũ đã cấp quyền, UNKNOWN và các giao dịch PIN cũ không có mốc ghi đáng tin cậy. Không tự xóa dữ liệu tài chính chưa rõ kết quả của phiên bản trước. Thay đổi lần này không sửa applet và không cần build CAP khác với bản vé tháng không PIN ở tài liệu43.

Không thao tác tiền, reset PIN, cài CAP hoặc xóa nhật ký thật trong quá trình kiểm tra. Các bài kiểm tra dùng MySQL3307, source applet/JCA doubles và dữ liệu riêng.

Kiểm tra gồm backend; desktop; Playwright card-detail, web-top-up, maintenance; CounterAdminEndToEnd/CounterPassEndToEnd; JavaFX MonthlyPassPaymentUiSmoke, AutomaticPassStartUiSmoke, ResetPinFirstUseUiSmoke và CounterCashUiSmoke. Bao phủ lỗi trước ghi rồi đổi nội dung, UUID mới, mất phản hồi/ACK, đối chiếu không đầu đọc, giữ bằng chứng qua khởi động lại, phạm vi tài khoản/quầy và đóng yêu cầu lặp.
