# Phát hành trực tiếp trên web, gồm PIN

Cập nhật02/12/2026: desktop đã gom về một điểm chạy DesktopLauncher; xem [kết quả25](25-desktop-thong-nhat.md). Website nhận hồ sơ/ảnh/PIN; dịch vụ cục bộ trên cùng máy ghi thẻ qua PC/SC. Không cần nhập PIN hoặc bấm nhận phiếu trong cửa sổ JavaFX khi phát hành trên web; ứng dụng desktop vẫn mở để cung cấp cầu nối. Luồng quầy ở tài liệu21 vẫn giữ làm lựa chọn tương thích cho đọc/sửa hồ sơ/ảnh/đổi PIN.

## Chuẩn bị bằng IDE

1. Giữ MySQL3306, Run lại `TransportBackendApplication` và Angular script `start` trong IDE. Đợt này không thêm migration; schema hiện tại vẫnV4. Backend thường ở127.0.0.1:8080, web ở127.0.0.1:4200 hoặc localhost:4200.
2. Giữ JCIDE chạy applet đã hỗ trợ hồ sơ/ảnh/đổi PIN. Không sửa/cài lại applet trong đợt này, không mất dữ liệu thẻ vì chỉ cập nhật web/cầu nối. Khi muốn phát hành mới, cần một thẻ trống; không ghi đè thẻ ACTIVE.
3. Trong IntelliJ mở Maven `desktop-app/pom.xml`, JDK21, working directory trong checkout. **Chỉ Run main `vn.transport.desktop.ui.DesktopLauncher`**. Ứng dụng mở JavaFX và tự bật dịch vụ web, dùng chung một CardClient/hàng đợi với giao diện. Không cần chạy thêm LocalBridgeLauncher.
4. Backend đã tạo `.local/terminal-credentials.properties` ở lần chạy trước; giữ đúng file này. Launcher tự đọc credential, không cần nhập mật khẩu nhân viên ở JavaFX. Quyền nhân viên được cấp từ phiên đăng nhập web cho đúng phiếu.
5. Mở tab **Kết nối web** trong ứng dụng → **Sao chép mã kết nối** → dán vào web trên máy này. Tab hiển thị trạng thái dịch vụ `http://127.0.0.1:8765`; mã được che trên màn hình, không in Console. Giữ mã riêng. Mã thay đổi mỗi lần Stop/Run, không phải PIN hay mật khẩu web. Cổng8765 dành cho cầu nối; MySQL vẫn3306.

Nếu tab Kết nối web báo chưa bật được dịch vụ: Run backend để tạo credential nếu còn thiếu; nếu còn phiên launcher cũ đang giữ cổng8765 thì dừng phiên cũ. Sau đó bấm **Thử khởi động lại** ngay trong tab này, không phải mở ứng dụng khác. Các chức năng JavaFX còn lại không bị dừng vì lỗi bật cầu nối. Không xóa journal/credential.

## Luồng phát hành

1. Đăng nhập website bằng ADMIN/OPERATOR. Vào **Danh sách thẻ → Chuẩn bị phát hành**.
2. Nhập **Mã kết nối dịch vụ cục bộ** từ tab Kết nối web → **Tìm đầu đọc cục bộ** → chọn reader có thẻ. Browser phải ở cùng máy với launcher. Nếu browser yêu cầu quyền kết nối thiết bị cục bộ, cho phép đối với trang local đang dùng.
3. Nhập hồ sơ, ảnh tùy chọn, PIN ban đầu6 chữ số và nhập lại PIN. Ảnh nguồn vẫn JPEG/PNG tối đa2MB/4 triệu điểm ảnh, được backend chuẩn bị thành JPEG tối đa2KiB.
4. Bấm **Phát hành ngay từ web**. Web chuẩn bị phiếu idempotent (không PIN), xin quyền ngắn hạn cho phiếu/quầy, rồi gửi PIN trực tiếp đến127.0.0.1:8765.
5. Cầu nối tự kết nối/SELECT applet, dùng luồng issuance/journal hiện có để INITIALIZE, đọc lại và confirm. Ảnh ban đầu là nghiệp vụ PHOTO riêng sau phần hồ sơ; chỉ báo hoàn tất khi cả phần ảnh cần thiết đã xác nhận.
6. Website hiện **Đã phát hành thẻ**, mã thẻ và kết quả. PIN và xác nhận PIN được xóa sau lần thử. Mã kết nối chỉ ở bộ nhớ trang, không lưu browser storage; reload cần nhập lại.

Nút **Tạo phiếu phát hành** vẫn cho phép chuẩn bị phiếu trước mà chưa ghi thẻ. Để ghi phiếu đó ngay trên web, nhập lại PIN ở phần phiếu đã tạo và bấm **Tiếp tục phát hành**. Đây là lựa chọn phụ, không bắt buộc chuyển sang JavaFX.

## Đối chiếu và tiếp tục

- Sau timeout/lỗi ghi, giữ thẻ gốc và `.local/issuance-journal.sqlite`. Không tạo phiếu khác hoặc tự cài lại thẻ. Web khóa nút Tiếp tục khi chưa rõ kết quả; nhập lại PIN và dùng **Đối chiếu kết quả**.
- Nếu cầu nối đã hoàn tất nhưng phản hồi về browser bị mất, đối chiếu kiểm tra đúng identity và trạng thái backend, không INITIALIZE/COMMIT lại và không tự thử PIN.
- Nếu có journal ghi dở, đối chiếu dùng đúng request và đúng nhân viên/backend. Không nhận một phiếu khác để vượt qua journal.
- Nếu thẻ đang trống, phiếu ISSUING và chưa có thao tác ghi, đối chiếu chỉ trả thông tin; người dùng kiểm tra rồi chủ động bấm Tiếp tục phát hành. Không tự chuyển UNKNOWN thành thất bại.
- Khi hồ sơ đã confirm nhưng ảnh chưa bắt đầu, đối chiếu cho biết ảnh còn chờ; tiếp tục ghi phải là thao tác chủ động. Nếu receipt không khớp hoặc thiếu journal cho kết quả chưa rõ thì giữ dữ liệu, chưa có UI giải quyết thủ công.
- Sau reload hoặc quay lại: URL giữ UUID phiếu (không giữ PIN/mã kết nối/quyền). Cũng có thể mở **Danh sách thẻ → Chi tiết → Phát hành / đối chiếu bằng đầu đọc cục bộ**. Kết nối lại dịch vụ, nhập lại PIN để đối chiếu/tiếp tục.
- Quyền cầu nối hết hạn sau5 phút hoặc khi phiên web kết thúc. Lần thử tiếp theo xin quyền mới; không cần lưu token. Mất quyền sau khi APDU đã commit vẫn cần đối chiếu, không được coi là chưa ghi thẻ.

## Ranh giới bảo mật và giới hạn

PIN không nằm trong request tạo phiếu, request cấp quyền, MySQL, SQLite journal hoặc log ứng dụng. Browser gửi PIN trong body JSON của request loopback, không trong URL; bridge xóa mảng PIN/buffer tự quản lý sau xử lý. JavaScript/JVM vẫn có bản sao tạm trong RAM và không bảo đảm xóa mọi bản sao do runtime tạo ra.

Đóng ứng dụng sẽ tắt cầu nối. Khi đang xử lý thẻ, giao diện yêu cầu chờ hoàn tất trước khi đóng; buộc dừng tiến trình vẫn có thể để lại journal cần đối chiếu. Tìm reader trên web không ngắt phiên thẻ đang mở tại JavaFX; một tác vụ đang ghi sẽ khóa thao tác từ giao diện kia.

Bridge chỉ bind IPv4 loopback127.0.0.1, kiểm tra Host, Origin chính xác, mã kết nối ngẫu nhiên256-bit mỗi lần Run; không dùng cookie cho HTTP loopback và không cho Origin wildcard. Nguồn mặc định chỉ http://127.0.0.1:4200 và http://localhost:4200. Backend grant ngẫu nhiên chỉ ở RAM5 phút, gắn staff session/phiếu/terminal; mỗi HTTP backend còn cần credential quầy. Grant không cho liệt kê/sửa thẻ khác hoặc tạo nghiệp vụ tùy ý. PIN không có trong grant.

Kênh loopback là HTTP cục bộ được xác thực, chưa TLS; mô hình demo tin cậy máy local/PCSC. Không tuyên bố chống người kiểm soát máy, XSS trên origin được cho phép hoặc thay thế AES/chữ ký G3/G4. Chưa hỗ trợ website public/HTTPS hoặc điều khiển đầu đọc trên máy khác; cần thiết kế cấu hình origin/TLS riêng cho phạm vi đó.

Đây là phát hành từ web; sửa hồ sơ/ảnh và đổi PIN vẫn theo luồng ở tài liệu21. Không bổ sung lưu nhiều thẻ qua restart JCIDE, không khôi phục thẻ từ database.

Đặc tả [bridge API](../api/local-bridge.openapi.yaml); [kết quả kiểm thử](24-ket-qua-phat-hanh-web-va-pin.md).
