# PIN mặc định và đổi PIN lần đầu

Phiếu phát hành mới từ website dùng PIN mặc định **111111** khi ghi thẻ. Người dùng phải đổi PIN này tại quầy trước khi sử dụng dịch vụ hoặc đi trạm.

## Cách dùng

1. Trên website, nhập hồ sơ và ảnh rồi chọn Phát hành ngay từ web. Không còn hai ô đặt PIN cho thẻ mới. Có thể tạo phiếu trước rồi tiếp tục ghi/đối chiếu mà không nhập PIN mặc định.
2. Sau khi phát hành, tại JavaFX chọn Quầy dịch vụ, nhập `111111` và bấm Tiếp tục.
3. Ứng dụng mở riêng màn hình Đổi PIN lần đầu. Nhập PIN mới 6 chữ số và nhập lại. PIN phải khác `111111`, hai lần nhập phải khớp. Chưa hiển thị menu dịch vụ.
4. Đổi thành công thì nhập PIN mới để mở menu. PIN cũ không còn được chấp nhận. Những lần sau không bị yêu cầu đổi lần đầu nữa.
5. Nếu dùng thẻ mới ở trạm trước, ứng dụng hướng dẫn đổi PIN tại quầy và không xác nhận lượt đi. Sau khi đổi, hai trạm tiếp tục hoạt động không cần nhập PIN.

## Lưu trạng thái và cập nhật

- Migration V12 thêm `card_issuances.pin_change_required`. Chỉ phiếu website mới được đánh dấu; thẻ và phiếu cũ giữ nguyên PIN đã đặt, không bị đổi thành `111111`.
- Trạng thái bắt buộc đổi PIN nằm trong database, nên giữ nguyên khi rút thẻ, đổi máy hoặc khởi động lại. Backend chặn tạo giao dịch nạp tiền, vé lượt, vé tháng và sửa hồ sơ/ảnh cho thẻ chưa đổi PIN. Ảnh phát hành ban đầu vẫn được hoàn tất theo phiếu phát hành.
- Chỉ xác nhận giao dịch đổi PIN thành công mới bỏ cờ trong cùng giao dịch cập nhật revision/receipt. Xác thực PIN, đọc trạng thái hoặc nhập hai PIN không khớp không làm mất yêu cầu đổi PIN.
- PIN không được gửi lên backend hoặc lưu trong browser storage, database hay journal. Dịch vụ cục bộ chọn PIN mặc định dựa trên chính sách của phiếu, không dùng PIN tùy ý do trình duyệt truyền vào cho phiếu mới.
- Phiếu cũ đang chờ phát hành/đối chiếu vẫn có ô nhập PIN đã đặt trước đó. Không tự ghi lại thẻ hoặc xóa journal khi kết quả chưa rõ.
- Phiên đổi PIN ở JavaFX gắn với đúng thẻ, hết hạn sau 2 phút không thao tác; rút/đổi thẻ hoặc kết thúc phiên xóa bộ nhớ PIN và ô nhập.
- Nếu thẻ đã đổi PIN nhưng mất phản hồi xác nhận, đăng nhập bằng PIN mới trên đúng máy/thẻ sẽ đối chiếu phiếu PIN đang chờ trước khi mở dịch vụ; không gửi lại lệnh đổi PIN.

Dừng và chạy lại backend để Flyway áp dụng V12, chạy lại DesktopLauncher và tải lại website. Thay đổi này dùng giao thức đổi PIN hiện có, không cần cập nhật CAP.

## Kiểm tra

- Unit/integration backend: thẻ mới/cũ, chặn giao dịch trước khi đổi, xác nhận PIN sai không bỏ cờ, đổi thành công mở giao dịch và không kích hoạt lại cờ khi gửi lại phiếu.
- WebDefaultPinSmoke: đi qua HTTP bridge, IssuanceService, journal và applet nguồn; kiểm tra PIN thực tế là `111111` kể cả khi trình duyệt bỏ trống hoặc gửi mã khác, không gửi PIN lên backend.
- FirstUsePinUiSmoke: chỉ mở màn hình đổi PIN lần đầu, từ chối PIN mặc định/PIN không khớp trước khi ghi, chặn trạm, rút thẻ xóa ô nhập, đổi thành công rồi thử PIN cũ và PIN mới trên applet nguồn.
- FirstUsePinAckLossUiSmoke: cùng luồng trên khi backend đã xác nhận nhưng phản hồi bị mất; đăng nhập PIN mới hoàn tất journal trước khi mở menu.
- Playwright `first-use-issuance.spec.ts`: bỏ ô PIN cho phiếu mới, thông báo mặc định rõ ràng, phát hành/đối chiếu sau reload và giữ luồng PIN của phiếu cũ.

Ảnh màn hình: `integration-tests/target/first-use-pin-change.png`, `integration-tests/target/first-use-pin-services.png`, `admin-web/test-results/first-use-web-issuance.png`.

Kết quả: 114 kiểm thử backend, 75 kiểm thử desktop, 8 smoke JavaFX, WebDefaultPinSmoke và 3 kiểm thử Playwright đạt. Log tương ứng nằm tại `integration-tests/target/first-use-{backend-tests,desktop-tests,ui-final,ui-regression,web-tests}.log`.
