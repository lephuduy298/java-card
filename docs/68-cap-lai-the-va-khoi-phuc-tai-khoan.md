# Cấp lại từ thẻ báo mất và khôi phục tài khoản, số dư, vé

Luồng hiện tại thay thế hoàn toàn màn cấp lại cũ tại Tài khoản. Không phát hành riêng một thẻ mới rồi nhập mã để đổi liên kết.

## Sử dụng

1. Phát hành thông thường luôn bắt buộc SĐT. Nếu SĐT đã thuộc tài khoản hoặc đang được giữ chỗ, chỉ hiển thị **Số điện thoại đã được sử dụng.** Kể cả bỏ chọn cấp tài khoản, không tự liên kết hay tự chuyển sang cấp lại.
2. ADMIN vào **Danh sách thẻ**, tìm bằng SĐT đầy đủ (hỗ trợ +84), mã thẻ hoặc họ tên. Danh sách hiển thị SĐT hiện tại, ngày sinh, tình trạng sử dụng và thẻ đang liên kết tài khoản; tìm SĐT trả cả thẻ hiện tại và các thẻ cũ. ADMIN xác minh đúng chủ thẻ trước khi thao tác.
3. Mở chi tiết đúng thẻ, **Đổi trạng thái → Báo mất**. Báo mất có thể thực hiện trước; cấp lại thực hiện sau. USER không có quyền cấp lại.
4. Ngay tại chi tiết thẻ **Báo mất**, chọn **Cấp lại thẻ**. Xem số dư, thời điểm đồng bộ, các kỳ vé chưa hết hạn; nhập lý do, xác nhận chủ thẻ và xác nhận dữ liệu nguồn. Chọn đầu đọc có thẻ trắng rồi **Xác nhận cấp lại và ghi thẻ**.
5. Hệ thống tạo phiếu thẻ mới, lấy sẵn tên/ngày sinh/đối tượng/SĐT, ghi thẻ, khôi phục đúng số dư và toàn bộ kỳ vé còn hiệu lực hoặc chưa tới ngày bắt đầu. Giữ nguyên ngày hiệu lực/hết hạn; không mua vé mới, cộng thêm thời hạn hay ghi doanh thu nạp tiền.
6. Chỉ khi có biên nhận khôi phục hợp lệ từ chip, hệ thống mới hoàn tất liên kết thẻ mới với chính tài khoản cũ. Giữ user ID, tên đăng nhập, mật khẩu và trạng thái kích hoạt. Thu hồi phiên và mã cũ; khách đăng nhập lại. Thẻ mới có PIN **111111** và bắt buộc đổi PIN lần đầu. Thẻ cũ tiếp tục **Báo mất**.
7. Nếu khách quên mật khẩu, dùng chức năng cấp mã khôi phục hiện có tại chi tiết thẻ mới. Màn kết quả cấp lại cũng hiển thị tài khoản này. Không tự đặt lại mật khẩu khi thay thẻ.

Thẻ chưa từng có tài khoản vẫn có thể cấp lại sau xác minh; không tự tạo tài khoản mới. Ảnh và lịch sử của thẻ cũ được giữ tại thẻ cũ; có thể cập nhật ảnh trên thẻ mới sau khi hoàn tất.

## Nguồn dữ liệu và đối chiếu

Khôi phục theo dữ liệu tài chính đã đồng bộ trên máy chủ, có thời điểm hiển thị để ADMIN xác nhận. Mọi giao dịch chưa đồng bộ cần đối chiếu trước, không tự đoán số dư trên thẻ mất. Các yêu cầu tiền/vé/hồ sơ/đổi SĐT chưa kết thúc chặn cấp lại.

Thẻ chưa từng có yêu cầu tài chính nào được xác định là ví 0, không có vé, với mốc phát hành. Nếu đã có giao dịch nhưng thiếu snapshot thì từ chối; không mặc định số dư 0. Vé đã hết hạn tại lúc tạo yêu cầu không được khôi phục. Yêu cầu giữ nguyên dữ liệu đã chốt khi tiếp tục; nếu snapshot nguồn thay đổi thì chặn ghi/hoàn tất để đối chiếu.

Trong lúc chờ, tài khoản vẫn liên kết thẻ mất và thẻ mới sau khi ghi hồ sơ có trạng thái **Tạm ngưng**. Không thể kích hoạt thủ công thẻ đang cấp lại, mở lại thẻ mất thuộc yêu cầu, hay hủy liên kết giữa chừng. Không xóa dữ liệu tài chính lịch sử của thẻ cũ. Biên nhận lưu rõ thẻ cũ/mới và dữ liệu khôi phục; không thể cấp lại cùng thẻ mất lần hai.

Nếu mất kết nối, giữ **đúng thẻ mới**, mở lại chi tiết thẻ mất, tìm đầu đọc và chọn **Tiếp tục / kiểm tra cấp lại** trên cùng ADMIN/quầy. Không cần nhập lại thông tin hay mã thẻ. Phiếu lưu trên máy chủ; nhật ký ghi và biên nhận lưu bền trên máy quầy. Sau khi bắt đầu ghi khôi phục, chỉ đọc lại biên nhận, không gửi lại lệnh khôi phục. Mất phản hồi xác nhận máy chủ được đối chiếu bằng biên nhận đã lưu.

## Triển khai

- Flyway V32 thêm lost_card_reissues và card_issuances.replacement_id; giữ V29 để bảo toàn lịch sử luồng cũ.
- Lý do, số dư, lịch vé, nội dung cấp quyền và biên nhận dùng StoredFields, mã hóa khi bật profile encrypted.
- Các endpoint cũ /admin/users/{id}/card-replacements và recovery-code trả HTTP 410. Không còn nút cấp lại tại Tài khoản.
- Chức năng mới: GET/POST /api/v1/admin/cards/{handle}/reissue và GET .../reissue/snapshot.
- Desktop dùng grant phát hành giới hạn đúng phiếu; các endpoint .../terminal/issuances/{id}/reissue, reissue-authorize, reissue-confirm không cấp quyền ghi tùy ý.
- Applet mới có capability INS 23, nội dung quản trị kind 8 và lệnh RESTORE_LOST_CARD INS 90. Khôi phục chỉ được thực hiện trên chip vừa khởi tạo, revision 1, counter 0; áp dụng dữ liệu tài chính và biên nhận trong cùng transaction. Sau đó counter 1, revision 2, yêu cầu đổi PIN.
- Thẻ trắng cần CAP mới. Desktop kiểm tra hỗ trợ trước khi ghi hồ sơ. Không nâng cấp/khởi tạo lại thẻ cũ đã có dữ liệu. Khởi động lại backend để áp dụng migration và chạy DesktopLauncher mới; tải lại web.

## Kiểm thử

LostCardReissueIntegrationTest và EncryptedLostCardReissueIntegrationTest kiểm tra tài khoản/mật khẩu, số dư, nhiều kỳ vé, mã cũ, nguồn 0 chưa sử dụng, snapshot thiếu/thay đổi, quyền truy cập, khóa thao tác đang chờ và yêu cầu gửi lại. LostCardReissueServiceTest kiểm tra mất phản hồi chip/máy chủ và không ghi lại. LostCardRestoreChecks kiểm tra byte giao thức thực trên source applet, MAC, lịch vé, biên nhận bền và đổi PIN. card-replacement.spec.ts kiểm tra giao diện mới, tiếp tục sau tải lại, SĐT bắt buộc và chặn USER.
