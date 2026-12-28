# Phát hành trực tiếp, không có hàng chờ

Website chỉ có nút **Phát hành thẻ**. Đã bỏ **Lưu để phát hành sau**, màn tiếp tục phiếu,
nút đối chiếu phát hành và liên kết mở lại phiếu từ chi tiết thẻ. URL cũ có `?request=`
được đưa về biểu mẫu mới, không tải hoặc chạy lại yêu cầu trước.

Nếu lỗi, biểu mẫu giữ thông tin đang nhập để sửa. Lần bấm tiếp theo tạo UUID yêu cầu mới;
không lưu yêu cầu phát hành trong browser storage hoặc URL. Danh sách thẻ mặc định chỉ
hiện thẻ đã phát hành. API hàng chờ phát hành trả danh sách rỗng.

Backend V17 thêm trạng thái FAILED cho lỗi chắc chắn xảy ra trước khi ghi thẻ, chẳng hạn
SELECT thất bại. Yêu cầu đã FAILED không thể được nhận hay xác nhận lại. Dữ liệu của lần
lỗi được giữ để tra cứu, không xóa ảnh hoặc lịch sử. Website gọi đóng lần thử bằng UUID
client khi lỗi; nếu backend đã xác nhận thẻ, giao diện hiện kết quả đó mà không ghi lần nữa.

Khi đã bắt đầu ghi và mất phản hồi, kết quả vẫn được giữ là UNKNOWN để không khẳng định
sai rằng thẻ chưa được ghi. Không tự gửi lại INITIALIZE. Nhật ký kỹ thuật được giữ riêng
tại `.local/issuance-attempts/<issuanceId>.sqlite` khi dùng cấu hình mặc định. Nó không nằm
trong hàng đợi chung và không chặn phát hành thẻ khác. Khả năng kiểm tra kỹ thuật vẫn
được giữ; giao diện không yêu cầu người dùng mở lại phiếu. Nạp tiền, vé và các nhật ký
khác không bị xóa hoặc bỏ cơ chế đối soát.

Một thẻ đã ghi thông tin vẫn không phải thẻ trống. Nếu lần trước mất phản hồi sau khi
ghi, yêu cầu mới không được ghi đè lên thẻ đó. Đọc lại trạng thái hoặc dùng đúng thẻ thử
trống trước khi phát hành mới; việc bỏ hàng chờ không reset thẻ.

Sau cập nhật, khởi động lại backend để áp dụng V17 và JavaFX/bridge để dùng nhật ký riêng.
Thay đổi này không yêu cầu thay CAP.

Nếu bản cũ còn lưu `ISSUE:WEB:` ở nhật ký chung, nó có thể chặn thao tác đổi PIN lần đầu
với thông báo “Có phiếu khác. Dùng đúng chức năng, nhân viên và backend để đối chiếu”.
Bản sửa chuyển các dòng PREPARING/RESERVED của luồng phát hành web cũ sang bảng
`retired_web_issuances` trong cùng SQLite. Toàn bộ UUID, nội dung định danh, trạng thái,
nhân viên, backend và quầy được giữ nguyên; chỉ giải phóng ô thao tác đang hoạt động sau
khi đã sao chép và đối chiếu đầy đủ trong một transaction. Khởi tạo phiên JavaFX và các
thao tác web/quầy áp dụng bước chuyển này. WRITE_STARTED, giao dịch tiền/vé và các cập
nhật khác không được chuyển hoặc xóa tự động.

Kiểm tra: WebWorkRequestIntegrationTest (đóng lỗi, quyền, giữ kết quả đã ghi),
IssuanceAttemptBridgeTest (SELECT lỗi không chặn yêu cầu mới, giữ bằng chứng khi mất phản
hồi INITIALIZE), và `e2e/first-use-issuance.spec.ts` (không còn hàng chờ, UUID mới, không
khôi phục URL cũ, xác nhận kết quả đã hoàn tất mà không ghi thêm).
