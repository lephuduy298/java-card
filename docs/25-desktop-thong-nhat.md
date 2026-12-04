# Desktop thống nhất

Cập nhật 04/12/2026. Run `vn.transport.desktop.ui.DesktopLauncher`; JavaFX và bridge cục bộ khởi động cùng nhau. Xem [kịch bản demo đầy đủ](28-demo-web-javafx-jcide.md).

- Phần chung: tìm/kết nối đầu đọc PC/SC, đăng nhập nhân viên và credential thiết bị; thanh trạng thái dịch vụ web, nút thử lại khi khởi động lỗi.
- Ba tab nghiệp vụ: Quầy dịch vụ, Trạm xe buýt, Trạm tàu điện. Backend trả role; chỉ tab tương ứng được dùng. Chuyển vai bằng đổi credential và đăng nhập lại, không bằng bấm tab.
- Quầy: phát hành theo phiếu, hồ sơ/ảnh/PIN, ví/nạp tiền, vé tháng. Hồ sơ/ảnh có form sửa trực tiếp và vẫn nhận phiếu từ web.
- Trạm: một lần quét xác nhận lượt đi; bus chỉ B01, metro chỉ M01; ưu tiên vé tháng, trả ví cần xác nhận và PIN mới.
- Bridge chạy nền, không có tab Kết nối web hay mã sao chép. Website demo tự kết nối, backend vẫn kiểm tra grant và credential quầy. Credential bridge được chụp khi khởi động, độc lập phiên trạm/quầy trên UI.
- CardClient/CardTaskQueue/journal dùng chung. Workflow web và JavaFX không xen nhau; thao tác đang chạy chặn đổi thiết bị/đóng cửa sổ.
- Journal mới lưu terminal_id. Journal cũ chỉ nhận binding từ intent đã xác minh; không tự nhận PREPARING chưa biết thiết bị gốc.

Không xóa SQLite/credential hoặc cài lại thẻ gốc đang chờ đối chiếu. Không lưu PIN vào log/backend/journal.