# Thông báo sử dụng thẻ trên Android

## Cách dùng

1. Dùng backend có migration V26 và cài đè APK Android mới. Giữ JavaFX/JCIDE hoạt động như luồng hiện tại; không cần sửa hoặc nạp lại CAP cho chức năng thông báo.
2. Đăng nhập tài khoản USER có thẻ liên kết. Cho phép **Thông báo** khi Android hỏi. Nếu trước đó đã từ chối, mở biểu tượng chuông → **Thông báo sử dụng thẻ** tại Tài khoản để cấp lại quyền trong cài đặt hệ thống.
3. Khi bật, Android hiển thị thông báo thường trực **Transit đang theo dõi thẻ**. Có thể chuyển sang ứng dụng khác và dùng thẻ tại web, quầy hoặc trạm.
4. Sau khi backend xác nhận giao dịch, điện thoại thông báo nạp tiền, mua/gia hạn vé hoặc lượt quẹt tại trạm. Nội dung có kết quả, số tiền và số dư. Lượt đi bằng vé tháng vẫn thông báo dù không trừ ví. Bước kiểm tra chưa có vé, vé hết hạn, sai tuyến hoặc chưa đến ngày hiệu lực chỉ yêu cầu khách đồng ý trả bằng ví, không phát thông báo thất bại. Sau khi khách chọn trả bằng ví, kết quả thanh toán mới được thông báo; không đủ tiền vẫn báo thất bại và lý do.
5. Bấm thông báo để mở Lịch sử giao dịch. Khi app đang mở, sự kiện mới cũng làm mới dữ liệu thẻ; khi quay lại app, số dư/vé được tải lại.
6. Tắt trong Tài khoản hoặc dùng **Tắt theo dõi** trên thông báo thường trực. Đăng xuất, đổi server hoặc phiên bị thu hồi sẽ dừng theo dõi và xóa thông báo của phiên đó.

Đây là chế độ demo được chọn, dùng foreground service kiểm tra API khoảng 3 giây/lần, không dùng Firebase. Khi mất mạng, giữ mốc đã nhận và giãn lần thử lại tới 30 giây. Android có thể trì hoãn mạng theo trạng thái thiết bị. Đóng cưỡng bức ứng dụng sẽ dừng theo dõi; mở ứng dụng và đăng nhập/bật lại để tiếp tục.

Android 15 trở lên giới hạn thời gian `dataSync` foreground service chạy nền (thông thường tổng 6 giờ/24 giờ); app xử lý `onTimeout` bằng cách dừng, không tự khởi động lại lén ở nền. Mở app để tiếp tục phiên theo dõi khi hệ thống cho phép. Xem [quy định timeout của Android](https://developer.android.com/develop/background-work/services/fgs/timeout) và [quyền thông báo](https://developer.android.com/develop/ui/views/notifications/notification-permission).

## Luồng dữ liệu

`Biên nhận thẻ → xác nhận giao dịch backend + card_usage_events trong cùng transaction → GET /api/v1/customer/card-events → dịch vụ theo dõi Android → thông báo hệ thống`.

V26 chỉ thêm bảng sự kiện, không thay đổi cách giữ tiền/vé. Chỉ phát sự kiện sau biên nhận hợp lệ; không phát khi đọc thẻ, mở trang, chuẩn bị phiếu hoặc mất kết nối trước ghi. Đối chiếu cùng UUID không tạo thêm sự kiện. Nếu transaction tài chính rollback thì sự kiện cũng rollback. Biên nhận kiểm tra vé cần xác nhận trả ví vẫn giữ trong dữ liệu đối soát và cập nhật counter, nhưng không tạo card_usage_events. API lịch sử giao dịch hành khách cũng bỏ các bước kiểm tra này trước khi đếm tổng và phân trang, áp dụng cả dữ liệu cũ. Các lượt đi thành công 0đ và các lần thanh toán thất bại thật sự vẫn hiển thị. Counter thông báo có thể có khoảng trống; lần thanh toán tiếp theo vẫn được nhận đúng một lần.

Sự kiện gắn với user đang liên kết lúc xác nhận và chỉ được đọc khi thẻ đó còn liên kết với user. Feed dùng bộ đếm ví của từng thẻ làm cursor: các xác nhận trên cùng thẻ đã có khóa/đối chiếu counter, nên không bỏ sót do ID toàn hệ thống commit khác thứ tự. Đổi thẻ sẽ thiết lập lại cursor; chủ mới không nhận thông báo của chủ cũ.

Lần bật đầu tiên lấy mốc hiện tại để không phát lại toàn bộ lịch sử. Sau đó cursor được lưu theo server/tài khoản/thẻ, cập nhật sau khi đăng thông báo. ID thông báo ổn định và `onlyAlertOnce` giảm phát lại khi tiến trình bị ngắt giữa đăng thông báo và lưu mốc.

Android dùng phiên đăng nhập đã có, không lưu mật khẩu/PIN mới. Client nền chỉ GET và không được ghi/xóa cookie của client giao diện, tránh phản hồi cũ xóa phiên vừa đăng nhập. Khóa đồng bộ trong app kiểm tra generation tài khoản trước khi phát thông báo; đăng xuất/đổi tài khoản chặn mọi phản hồi nền đến muộn. Trên màn hình khóa dùng nội dung công khai tối giản, không hiển thị số tiền trong public version.

## Kiểm chứng

- Backend: feed theo chủ thẻ, baseline, phân trang, nhận biên nhận đúng một lần, rollback, đổi chủ, lượt đi vé tháng và kết quả từ chối.
- JVM Android: cursor, kiểm tra account/card, gián đoạn lúc giao thông báo, client cookie chỉ đọc, nội dung nạp/mua/quẹt/từ chối, request API chỉ đọc.
- Android instrumentation: thông báo thật khi app ở nền, không tạo thông báo thứ hai cho cùng sự kiện, public/private content, logout xóa thông báo và phản hồi tài khoản cũ bị chặn; nút bật/tắt trong giao diện.
- `tools/test-customer-purchases.ps1`: backend/MySQL/bridge thật với applet nguồn riêng trên DB test 3308, kiểm tra mỗi biên nhận tạo đúng một sự kiện dù mất phản hồi và đối chiếu.

Các bài test này không phát giao dịch lên thẻ JCIDE hiện tại của người dùng. Kiểm thử nguồn applet không thay nghiệm thu CAP/JCIDE.
