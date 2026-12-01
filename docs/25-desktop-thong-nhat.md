# Desktop thống nhất: chỉ chạy DesktopLauncher

Ngày02/12/2026. Người dùng yêu cầu bỏ việc đổi class để chạy desktop hoặc bridge.

## Cách sử dụng hiện tại

1. Trong IntelliJ chỉ Run `vn.transport.desktop.ui.DesktopLauncher`, JDK21 và working directory trong checkout như trước.
2. Ứng dụng tự bật JavaFX và LocalCardBridge. Tab đầu tiên **Kết nối web** hiển thị trạng thái dịch vụ và mã kết nối đã che.
3. Bấm **Sao chép mã kết nối**, dán vào trang phát hành web rồi tìm reader. PIN phát hành vẫn nhập trên web.
4. Muốn đọc thẻ, nhận phiếu quầy hoặc đổi PIN, chuyển tab ngay trong cùng cửa sổ. Không chạy launcher thứ hai.
5. Đóng ứng dụng sẽ tắt cầu nối. Mỗi lần mở lại có mã mới. Nếu đang thao tác thẻ, đợi hoàn tất trước khi đóng.

Nếu cầu nối chưa khởi động vì thiếu credential hoặc cổng8765 đang bị phiên cũ chiếm, tab hiển thị lỗi và nút **Thử khởi động lại**. Run backend hoặc dừng phiên cũ rồi thử lại ngay tại đó. Không cần tắt các chức năng đọc thẻ và không xóa journal. `LocalBridgeLauncher` cũ giữ như alias tương thích, nay cũng mở ứng dụng thống nhất; không còn chế độ sản phẩm riêng cần chọn.

Backend/Angular/MySQL/JCIDE chạy như trước. Không thêm migration, thay applet/AID hoặc quản lý nhiều thẻ trong đợt này. Schema vẫnV4; MySQL3306, backend8080, web4200, bridge8765.

## Thay đổi kỹ thuật

- `TransportApp` sở hữu một CardClient và một CardTaskQueue dùng executor nền hiện có. Cả HTTP cầu nối và tác vụ JavaFX đi qua cùng worker, giữ quyền cho toàn bộ workflow (kể cả journal/HTTP), không chỉ từng APDU.
- Khi có tác vụ đang chạy, nguồn còn lại nhận trạng thái bận; giao diện khóa nút tương ứng. Website thao tác thẻ sẽ xóa PIN/hồ sơ đang hiển thị cũ trên JavaFX, sau khi xong kết nối được giải phóng để tránh dùng quyền phiên cũ.
- GET bridge/status chỉ liệt kê reader, không disconnect/reset phiên JavaFX. Đây là hành vi đã sửa so với bridge tách rời trước đó.
- Nếu HTTP handler bị ngắt, worker vẫn giữ quyền tới khi thao tác kết thúc, dùng bản sao PIN do worker tự xóa. Không giải phóng quyền sớm trong lúc APDU vẫn đang chạy.
- `WebConnectionPane` sở hữu lifecycle cầu nối và mã ngẫu nhiên; không ghi mã ra Console. Cầu nối không tự shutdown executor dùng chung khi đóng; ứng dụng quản lý worker/journal.
- Contract HTTP/Origin/pairing/grant/PIN không thay đổi; backend không cần sửa hoặc migrate thêm.

## Kết quả kiểm tra

- 24 desktop JUnit tests đạt, gồm giữ độc quyền workflow, giải phóng sau lỗi, HTTP waiter bị interrupt không nhường thiết bị sớm, web status giữ phiên JavaFX và bridge đóng không làm mất worker dùng chung.
- `UnifiedDesktopUiSmoke`: mở chính TransportApp với transport giả, tự có cầu nối/mã che, kết nối thẻ qua nút JavaFX, gọi HTTP discovery giữ APPLET_SELECTED, đóng app làm cổng dừng; đạt. Ảnh `integration-tests/target/unified-desktop.png`.
- Angular production build đạt; thay hướng dẫn lấy mã từ Console sang tab Kết nối web.
- Hai ca browser bridge đã đạt: phát hành web có ảnh và đối chiếu sau mất phản hồi không ghi/VERIFY lặp. Applet-source/API doubles dùng môi trường test3307/8081/4201, giữ các giới hạn chứng cứ của tài liệu24. Không dùng thay bằng chứng PCSC/JCIDE thật.

Các kiểm tra backend trước ở tài liệu24 được giữ là kết quả đợt trước; đợt này không sửa backend. Khi nghiệm thu tại máy người dùng, cần mở đúng một desktop, thử đọc JavaFX và phát hành web nối tiếp. Vẫn phải giữ thẻ/journal gốc khi thao tác chưa rõ kết quả.
