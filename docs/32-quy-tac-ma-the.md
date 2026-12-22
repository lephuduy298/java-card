# Quy tắc cấp mã thẻ

Mã thẻ mới có dạng `TC` + năm cấp mã (4 chữ số) + số thứ tự trong năm (tối thiểu 6 chữ số).

Ví dụ: `TC2026000001`, `TC2026000002`, …, `TC2026999999`, `TC20261000000`.
Sang năm 2027, dãy mới bắt đầu từ `TC2027000001`. Năm được xác định theo múi giờ `Asia/Ho_Chi_Minh` khi tạo phiếu phát hành, kể cả phiếu tạo từ website trước khi ghi thẻ.

- Backend cấp mã tập trung cho cả website và JavaFX. Bảng `card_code_sequences` lưu bộ đếm `BIGINT` riêng cho từng năm; khóa dòng trong giao dịch ngăn các quầy nhận cùng một số.
- Một phiếu chỉ giữ một mã. Gửi lại cùng yêu cầu trả về mã đã cấp. Mã của phiếu đã lưu không được cấp lại khi phiếu chưa hoàn tất hoặc không tiếp tục phát hành; dãy số không nhất thiết liên tục. Giao dịch tạo phiếu bị rollback chưa công bố mã thì cũng rollback bộ đếm.
- Bộ đếm được lưu trong database nên tiếp tục tăng sau khi backend khởi động lại. Không tự đặt lại bộ đếm của năm đã có.
- Khi vượt `999999`, số thứ tự tự tăng lên 7 chữ số, không cắt bớt hoặc quay vòng. Giới hạn hiện tại là 18 chữ số thứ tự để mã vẫn vừa giới hạn 24 ký tự của database và thẻ. Nếu hết dải, backend báo lỗi và không cấp mã trùng.
- Mã không chứa họ tên, ngày sinh, đối tượng hoặc PIN; thay đổi hồ sơ không làm đổi mã. UUID phiếu và định danh nội bộ của thẻ giữ nguyên cơ chế hiện tại.
- Thẻ và phiếu cũ giữ nguyên mã. Migration `V11__card_code_sequences.sql` chỉ tạo bộ đếm và lấy số lớn nhất nếu đã có mã đúng cấu trúc; không sửa mã đang lưu. Giữ nguyên migration `V9__terminal_station.sql` đã được áp dụng trong database hiện tại để Flyway tiếp tục kiểm tra lịch sử.

Dừng và chạy lại backend để Flyway áp dụng migration V11. Các phiếu tạo mới sau đó dùng quy tắc mới; phiếu cũ đang chờ tiếp tục dùng mã cũ. Không cần cập nhật CAP chỉ để đổi quy tắc này.

Đã kiểm tra: 110 kiểm thử backend trên MySQL tách biệt, gồm chuyển năm theo giờ Việt Nam, vượt 999999, cấp đồng thời và gửi lại yêu cầu từ quầy/website, giữ mã cũ và từ chối ảnh khác trên cùng phiếu. Thử migration trên dữ liệu có sẵn xác nhận bộ đếm tiếp tục từ số lớn nhất và không sửa các mã cũ. Kết quả tại `integration-tests/target/card-code-backend-tests.log` và `integration-tests/target/card-code-migration.log`.
