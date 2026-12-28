# Hai cách thanh toán vé tháng trên webadmin

Webadmin cho nhân viên chọn **Số dư ví** hoặc **Tiền mặt**, mặc định là ví.

- **Số dư ví**: xác nhận thanh toán, thẻ trừ đúng giá sau ưu đãi và ghi vé như trước. Thiếu tiền hiện “Số dư không đủ” cùng nút nạp tiền.
- **Tiền mặt**: popup ghi rõ giá và kỳ vé, nhân viên bấm **Đã thu tiền mặt** sau khi thu đủ. Thẻ ghi vé và biên nhận, không trừ ví. Có thể mua khi số dư ví không đủ. Hủy popup chưa tạo yêu cầu mua vé.

Cả hai cách không nhập PIN khách hàng trên web. Giữ quy tắc ngày tự động, bảng giá/ưu đãi, xác nhận quyền quầy, kiểm tra đổi PIN lần đầu và tự đọc lại số dư/vé sau giao dịch. Lịch sử lưu giá vé, số tiền trừ ví và phương thức thanh toán riêng; vé tiền mặt có charge=0, fee là giá nhân viên thu. Mua vé tại JavaFX tự phục vụ vẫn thanh toán bằng ví.

## Quyền và giao thức

Endpoint counter vẫn yêu cầu phiên ADMIN/OPERATOR, phạm vi thẻ, thiết bị QUAY_DICH_VU hợp lệ và grant chính xác. Tiền mặt dùng allowWallet=false, feeConfirmed=true; ví dùng true/false. Cùng UUID không thể đổi phương thức, giá hoặc kỳ vé. Hai cờ cùng true/cùng false bị từ chối. Phiên chỉ có khóa thiết bị không được tạo vé tiền mặt qua endpoint counter; endpoint tự phục vụ tiếp tục chặn yêu cầu tiền mặt mới.

Lệnh8F xác minh CMAC của toàn bộ nội dung, gồm byte phương thức thanh toán, rồi dùng chung quy tắc lịch vé. Biên nhận có xác thực ghi rõ phương thức và charge; backend kiểm tra đúng quyết định đã đặt trước khi cập nhật. Tiền mặt vẫn tăng counter chung để giữ thứ tự biên nhận, trong khi số dư ví giữ nguyên. Mất phản hồi đọc lại biên nhận/outbox, không ghi vé lần hai.

Feature mới **1B** kiểm tra hỗ trợ vé tiền mặt trước khi tạo intent. CAP cũ hỗ trợ19 chỉ dùng ví và sẽ báo cần cập nhật nếu chọn tiền mặt. Không hạ xuống luồng PIN hay ghi thiếu xác thực.

## Áp dụng

1. Chạy lại backend và desktop/bridge với mã mới, tải lại web. Không có migration mới ngoài V21 đã áp dụng ở thay đổi trước.
2. CAP mới đã build tại `card-applet/bin/vn/transport/card/javacard/card.cap`. Cài trên **thẻ thử trống riêng**, phát hành từ web để cấp quyền quầy và hoàn tất đổi PIN lần đầu.
3. Không reset JCIDE hoặc cài đè CAP đang giữ dữ liệu cần bảo toàn. Lần thay đổi này có sửa applet; chỉ chạy lại backend/desktop chưa đủ để dùng phương thức tiền mặt trên CAP cũ.

Kiểm tra dùng MySQL3307, JCA-backed applet doubles và HTTP fixture riêng. Backend kiểm tra thanh toán tiền mặt với ví0, chặn đổi mode/giả biên nhận và xác nhận lặp; applet kiểm tra sửa byte thanh toán bị từ chối, cash không trừ ví và biên nhận khôi phục; source end-to-end kiểm tra cash/mất ACK/CAP cũ; Playwright kiểm tra popup/hủy/hai radio/ví0/lịch sử/màn390px; JavaFX kiểm tra giữ thanh toán ví và tự làm mới khi chuyển màn. CAP converter hoàn tất0 lỗi/0 cảnh báo. Chưa cài CAP mới hoặc thực hiện giao dịch trên JCIDE đang chạy của người dùng.
