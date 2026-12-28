# Kế hoạch tổng thể: thẻ có SĐT và tài khoản hành khách

Trạng thái: đã triển khai các luồng trong tài liệu này. Xem [hướng dẫn sử dụng và kiểm chứng](49-su-dung-tai-khoan-the-theo-sdt.md). Tài liệu dưới đây giữ thiết kế tổng thể để đối chiếu với mã.

## 1. Mục tiêu và phạm vi

- Thẻ lưu thêm SĐT trên chip; backend giữ bản hồ sơ đã xác nhận.
- USER mới dùng SĐT làm tên đăng nhập. Tài khoản và mật khẩu do backend quản lý, dùng chung cho Android và web hành khách.
- Phát hành thẻ trên web admin như dự án hiện tại; lựa chọn cấp tài khoản kèm thẻ là tùy chọn.
- Thẻ đã có có thể được cấp tài khoản bổ sung từ web hoặc quầy JavaFX sau xác thực khách.
- Khách nhận mã kích hoạt và tự đặt mật khẩu trên Android/web hành khách.
- Đổi SĐT trên web admin, đồng bộ chip/backend và tên đăng nhập của cùng tài khoản.
- Bao gồm cấp lại mã chờ kích hoạt, đổi mật khẩu, hỗ trợ quên mật khẩu trên web admin, trạng thái tài khoản và khôi phục thao tác lỗi.

Các mặc định triển khai: hỗ trợ số di động Việt Nam trước; cho phép thẻ không có SĐT nếu chưa cấp tài khoản; mã kích hoạt có hạn 24 giờ; đổi SĐT của tài khoản đã kích hoạt giữ nguyên mật khẩu và yêu cầu đăng nhập lại. Các tài khoản cũ tiếp tục được hỗ trợ.

## 2. Nền hiện tại đã đọc và cần kế thừa

| Nội dung hiện có | Tham chiếu |
| --- | --- |
| ADMIN nhập hồ sơ trên web, tạo yêu cầu phát hành, gọi bridge ghi thẻ và chấp nhận kết quả CONFIRMED | `admin-web/src/app/issuance-request.ts`, `issuance-request.html` |
| PIN khởi tạo 111111, phải đổi lần đầu; giao diện phát hành không có hàng chờ hoặc lưu để ghi sau | `docs/33-pin-mac-dinh-va-doi-pin-lan-dau.md`, `docs/38-phat-hanh-truc-tiep-khong-hang-cho.md` |
| Chỉnh sửa hồ sơ/ảnh trên web đi qua thao tác backend, bridge, bằng chứng ghi và xác nhận | `admin-web/src/app/maintenance.ts`, `desktop-app/src/main/java/vn/transport/desktop/bridge/CardActionBridge.java` |
| JavaFX là quầy tự phục vụ: nhập PIN, thông tin thẻ, nạp tiền, vé tháng, đổi PIN | `desktop-app/src/main/java/vn/transport/desktop/ui/TransportApp.java`, `docs/41-quay-tu-phuc-vu-nap-mo-phong-va-ve-bang-vi.md` |
| Quầy dùng credential thiết bị/ROLE_TERMINAL; không có phiên đăng nhập ADMIN tại giao diện quầy | `desktop-app/src/main/java/vn/transport/desktop/ui/DeviceSessionPane.java`, `backend/src/main/java/vn/transport/backend/issuance/TerminalCredentialFilter.java` |
| Web tạo tài khoản và liên kết thẻ thủ công; quan hệ hiện tại là tối đa một thẻ trên mỗi USER và một USER trên mỗi thẻ | `admin-web/src/app/users.ts`, `backend/src/main/java/vn/transport/backend/identity/UserCardsController.java`, migration V22 |
| Android dùng cùng USER/session với web; đã có đổi mật khẩu nhưng chưa có kích hoạt | `docs/46-admin-user-va-nen-tang-android.md`, `docs/47-android-ban-dau.md` |

Ưu tiên mã hiện tại và tài liệu theo từng chức năng khi README còn mô tả lịch sử. Giữ journal và đối chiếu khi ghi thẻ; không đưa hàng chờ phát hành trở lại.

## 3. Phân chia màn hình và quyền

| Chức năng | Web admin | Quầy JavaFX | Android/web hành khách |
| --- | --- | --- | --- |
| Phát hành thẻ, nhập SĐT ban đầu | Có | Không | Không |
| Cấp tài khoản kèm phát hành | Có, tùy chọn | Không áp dụng | Không |
| Cấp bổ sung cho thẻ đã phát hành | Có | Có, đúng thẻ đã xác thực PIN | Không tự nhận thẻ bằng mã/SĐT |
| Cấp lại mã cho tài khoản chờ kích hoạt | Có | Có, xác thực lại theo phạm vi cấp mã | Nhập mã và kích hoạt |
| Đặt mật khẩu lần đầu | Không đặt thay khách | Không đặt thay khách | Có |
| Đổi SĐT đăng nhập | Có, xác minh và có thẻ tại đầu đọc | Không trong bản này | Không trong bản này |
| Đổi mật khẩu đang biết | Không xem mật khẩu | Không | Có |
| Khôi phục quên mật khẩu | Xác minh, cấp mã khôi phục | Không reset tài khoản đã kích hoạt | Dùng mã để tự đặt lại |
| Khóa/mở tài khoản, xử lý liên kết | Có | Không | Không |

Web dùng phiên ADMIN. Quầy có API thiết bị riêng cho tài khoản của đúng thẻ đang xác thực; không cấp quyền ADMIN hoặc gọi API quản trị chung từ JavaFX.

## 4. Quy tắc dữ liệu dùng chung

1. SĐT được chuẩn hóa ở backend; dự kiến lưu số di động Việt Nam dạng `0xxxxxxxxx`, chấp nhận đầu vào `+84...` và chuẩn hóa về cùng số. Các client dùng cùng quy tắc; không chỉ kiểm tra đủ mười chữ số mà bỏ qua định dạng hợp lệ.
2. Một SĐT chỉ dùng cho một tài khoản. Số liên hệ trùng giữa hồ sơ thẻ và xung đột tên đăng nhập là hai vấn đề riêng; không tự áp UNIQUE lên mọi số liên hệ của hồ sơ.
3. Một USER có tối đa một thẻ hiện tại; mỗi thẻ có tối đa một USER liên kết như hiện có.
4. `users.id` là danh tính ổn định. SĐT/username được phép đổi; cấp đổi SĐT không tạo tài khoản mới.
5. Chip lưu SĐT trong hồ sơ. Mật khẩu, mã kích hoạt, mã khôi phục và trạng thái tài khoản nằm ở backend; không lưu mật khẩu/mã rõ trên chip hoặc journal.
6. Chỉ dùng SĐT đã được xác nhận trên hồ sơ thẻ để cấp tài khoản. Không lấy dữ liệu đang nhập dở làm tên đăng nhập.
7. Không tự liên kết tài khoản/thẻ chỉ vì trùng SĐT. Trường hợp tài khoản đã tồn tại phải được xác minh và giải quyết liên kết trên web.
8. USER/ADMIN hiện có không bị tự đổi username, mật khẩu hoặc liên kết. Chuyển USER cũ sang tên đăng nhập SĐT cần lựa chọn riêng.
9. Không có SMS OTP trong bản đầu: SĐT là thông tin khách khai và được xử lý tại điểm dịch vụ; không đánh dấu đã xác minh sở hữu số qua SMS.

## 5. Toàn cảnh hành trình

```mermaid
flowchart TD
    A[Web admin: nhập hồ sơ và SĐT] --> B[Bridge ghi thẻ và xác nhận]
    B --> C{Cấp tài khoản kèm thẻ?}
    C -->|Có| D[Backend tạo USER chờ kích hoạt và liên kết]
    C -->|Không| E[Thẻ đã phát hành, chưa có tài khoản]
    E --> F[Web: cấp bổ sung]
    E --> G[Quầy: xác thực PIN và chọn Cấp tài khoản]
    F --> D
    G --> D
    D --> H[Bàn giao mã kích hoạt]
    H --> I[Android hoặc web: khách tự đặt mật khẩu]
    I --> J[Đăng nhập bằng SĐT và mật khẩu]
    J --> K[Web admin: xác minh và đổi SĐT nếu có yêu cầu]
    K --> L[Ghi thẻ, xác nhận, đổi tên đăng nhập và thu hồi phiên]
    L --> J
```

Chỉ đi từ bước ghi thẻ sang cấp tài khoản sau khi phát hành được xác nhận. Các trường hợp lỗi/xung đột được xử lý theo mục 13, không tự đi tiếp theo sơ đồ thành công.

## 6. Luồng A: phát hành thẻ mới trên web

1. ADMIN mở trang Phát hành thẻ, nhập họ tên, ngày sinh, đối tượng, SĐT và ảnh tùy chọn.
2. Hiển thị lựa chọn **Cấp tài khoản ứng dụng**; khi chọn, SĐT bắt buộc và giao diện thông báo SĐT sẽ là tên đăng nhập.
3. Backend kiểm tra dữ liệu/SĐT/xung đột trước khi ghi, lưu tùy chọn cấp tài khoản với UUID yêu cầu phát hành.
4. Web gọi bridge hiện có để ghi thẻ; bridge đọc lại và xác nhận cả SĐT theo phiên bản hồ sơ mới. PIN ban đầu và đổi PIN lần đầu giữ luồng hiện tại.
5. Khi thẻ CONFIRMED, backend mới xử lý yêu cầu cấp tài khoản đã lưu. Tạo USER chờ kích hoạt và liên kết thẻ trong cùng transaction database; gọi lại cùng yêu cầu không tạo trùng.
6. Màn hình kết quả tách rõ **Thẻ đã phát hành** và **Tài khoản: chưa chọn/chờ xử lý/chờ kích hoạt/cần xử lý lỗi**.
7. Nếu cấp tài khoản thành công, cho cấp mã kích hoạt để bàn giao. Nếu không chọn, hoàn tất phát hành chỉ thẻ; khách có thể cấp tài khoản sau.

Tiến độ cấp tài khoản lưu bền vững phía server và có thể tiếp tục sau khi backend/browser dừng. Đây là công việc cấp tài khoản cho thẻ đã xác nhận, không phải hàng chờ ghi thẻ và không được tự gửi lại INITIALIZE.

## 7. Luồng B: cấp bổ sung và sửa hồ sơ trên web

1. ADMIN mở chi tiết thẻ đã phát hành, xem khối **Tài khoản ứng dụng**.
2. Nếu thiếu SĐT, nhập và ghi cập nhật thẻ qua bridge trước. Nếu CAP chưa hỗ trợ thì hiển thị giới hạn và xử lý nâng cấp/chuyển đổi riêng.
3. Khi SĐT đã xác nhận, bấm **Cấp tài khoản ứng dụng**, kiểm tra thông tin rồi xác nhận. Dùng cùng dịch vụ cấp tài khoản với luồng A.
4. Nếu đã có tài khoản chờ kích hoạt, hiển thị trạng thái và nút **Cấp lại mã kích hoạt**. Nếu đã kích hoạt thì dẫn tới quản lý tài khoản, không hiện tạo tài khoản mới.
5. Nếu SĐT đã có tài khoản khác, dừng cấp tự động; xác minh và dùng nghiệp vụ liên kết tài khoản hiện có trên web, tuân thủ quan hệ một thẻ/một USER.

Khối tài khoản đặt ngay trong chi tiết/chỉnh sửa thẻ nhưng có thao tác và kết quả riêng. Sửa tên/ngày sinh/ảnh không tự cấp tài khoản, reset mật khẩu hoặc đổi SĐT đăng nhập. Cấp tài khoản từ hồ sơ đã xác nhận không bắt buộc đầu đọc; ghi SĐT lên chip mới cần đầu đọc/bridge.

## 8. Luồng C: cấp tài khoản tại quầy JavaFX

1. Khách đưa thẻ, nhập PIN. Nếu thẻ yêu cầu đổi PIN lần đầu thì hoàn tất bước đó trước.
2. Menu hiện có thêm dịch vụ thứ năm **Cấp tài khoản ứng dụng**.
3. Quầy kiểm tra đúng thẻ trong phiên, trạng thái sử dụng và khả năng CAP; đọc SĐT từ thẻ và đối chiếu bản đã xác nhận ở backend.
4. Hiển thị họ tên, mã thẻ, SĐT đăng nhập, trạng thái tài khoản. Khách kiểm tra rồi bấm **Xác nhận cấp tài khoản**; không nhập SĐT thay thế ở màn hình này.
5. Quầy thực hiện xác thực riêng cho yêu cầu cấp; backend kiểm chứng và tạo/liên kết USER chờ kích hoạt theo cùng quy tắc với web.
6. Quầy hiển thị SĐT và mã kích hoạt sau khi cấp mã thành công. QR là tùy chọn trình bày sau, không bắt buộc để hoàn thành bản đầu.
7. Khách ghi lại mã rồi chọn **Hoàn tất**. Rút/đổi thẻ, hết phiên hoặc hết thời gian hiển thị phải xóa mã và thông tin riêng khỏi màn hình/bộ nhớ tạm.

| Trạng thái tại quầy | Xử lý |
| --- | --- |
| Đủ điều kiện, chưa có tài khoản | Cho xác nhận cấp |
| Thiếu/sai SĐT hoặc chip/backend không khớp | Hướng dẫn cập nhật hồ sơ trên web trước |
| CAP không hỗ trợ | Hướng dẫn xử lý trên web; không tự cài lại CAP |
| Đã cấp, chờ kích hoạt, khớp thẻ/SĐT | Cho cấp lại mã có xác nhận và xác thực mới; không tạo USER mới |
| Đã kích hoạt | Thông báo đã có tài khoản và hướng dẫn đăng nhập |
| SĐT trùng tài khoản khác/liên kết không khớp | Hướng dẫn xác minh trên web; không tự chuyển liên kết |
| Thẻ chưa xác nhận, bị khóa hoặc không được phép sử dụng | Dừng cấp và xử lý trạng thái thẻ trước |
| Mất phản hồi | Kiểm tra cùng UUID; không tự tạo lại tài khoản hoặc xoay mã khi polling |

## 9. Luồng D: kích hoạt và đăng nhập

1. Android và web hành khách thêm **Kích hoạt tài khoản** bên cạnh đăng nhập.
2. Khách nhập SĐT, mã kích hoạt, mật khẩu mới và xác nhận mật khẩu.
3. Backend kiểm tra tài khoản đang chờ kích hoạt, mã đúng mục đích/đúng tài khoản/còn hạn/chưa dùng và giới hạn thử.
4. Thành công: lưu mật khẩu qua PasswordEncoder hiện có, đánh dấu kích hoạt và tiêu thụ mã trong cùng transaction; quay về đăng nhập.
5. Khách đăng nhập bằng SĐT và mật khẩu đã đặt, dùng cùng USER/session và quyền truy cập thẻ hiện có.
6. Mã sai/hết hạn/đã dùng được báo phù hợp; hướng dẫn cấp mã mới qua web hoặc quầy. Cấp lại mã hủy mã cũ nhưng giữ cùng tài khoản/thẻ.

Giữ chính sách hiện có: mật khẩu ít nhất 12 ký tự, tối đa 72 byte UTF-8; PIN thẻ và mật khẩu ứng dụng độc lập. Mã dùng một lần, dự kiến hạn 24 giờ, giới hạn thử và chỉ lưu giá trị kiểm chứng; mã rõ chỉ xuất hiện lúc bàn giao, không vào log/journal/URL. Mã hết hạn không xóa tài khoản hoặc thẻ. Tài khoản chờ kích hoạt không được đăng nhập vào API dữ liệu hành khách bằng mã kích hoạt.

## 10. Luồng E: sử dụng, đổi mật khẩu và hỗ trợ tài khoản

- Sử dụng Android/web theo chức năng hiện có: thẻ liên kết, số dư đồng bộ, vé, lịch sử và tra cứu. Backend xác định thẻ từ tài khoản đã xác thực, không từ SĐT/card ID do client tự chọn.
- Đổi mật khẩu khi còn nhớ: nhập mật khẩu hiện tại và mật khẩu mới; thành công thu hồi mọi phiên, yêu cầu đăng nhập lại. Không thay PIN hay dữ liệu thẻ.
- Quên mật khẩu: ADMIN xác minh khách trên web, cấp mã khôi phục dành riêng cho tài khoản đã kích hoạt. Khách nhập SĐT, mã và mật khẩu mới trên Android/web. Cấp mã không tự đổi mật khẩu hoặc khóa tài khoản; chỉ khi đặt lại thành công mới thay mật khẩu, tiêu thụ mã và thu hồi các phiên/mã khôi phục khác.
- Mã khôi phục và mã kích hoạt phải phân biệt mục đích, không dùng thay nhau. Cấp mới/hủy mã có trạng thái riêng; quầy trong bản này không đặt lại tài khoản đã kích hoạt chỉ bằng PIN thẻ.
- Khóa/mở tài khoản từ web giữ liên kết và dữ liệu; khóa thu hồi phiên, mở lại không khôi phục cookie cũ. Không tự suy khóa tài khoản đồng nghĩa khóa thẻ vật lý hoặc ngược lại.
- Tài khoản có trạng thái đang ngưng không được tự mở lại thông qua cấp mã, đổi SĐT hoặc thử cấp tài khoản lần nữa.

## 11. Luồng F: đổi SĐT trên web admin

1. ADMIN xác minh chủ thẻ, mở **Chi tiết thẻ → Đổi số điện thoại**. Yêu cầu đúng thẻ có mặt tại đầu đọc, nhập số mới và lý do; không phụ thuộc OTP số cũ để hỗ trợ mất SIM. Quy trình xác minh khách của đơn vị vận hành cần được thống nhất trước triển khai.
2. Chuẩn hóa số mới. Nếu tương đương số hiện tại thì không tạo thao tác ghi hoặc thu hồi phiên.
3. Kiểm tra số mới có thuộc tài khoản khác không. Nếu trùng thì dừng; không tự hợp nhất tài khoản/chuyển thẻ.
4. Tạo yêu cầu có UUID, số cũ/mới, ID tài khoản, thẻ, revision; giữ chỗ số mới và chặn thao tác cấp tài khoản/đổi số cạnh tranh trên cùng thẻ/tài khoản. Không giữ transaction database trong lúc chờ đầu đọc.
5. Bridge ghi SĐT mới và xác nhận đúng nội dung/thẻ/revision. Bảo toàn họ tên, ngày sinh, đối tượng và ảnh.
6. Sau bằng chứng hợp lệ, backend cập nhật snapshot, SĐT/username áp dụng, tăng auth_version, vô hiệu mã/thử thách cũ và hoàn tất yêu cầu trong cùng transaction.
7. Hiển thị SĐT đăng nhập mới; khách đăng nhập lại. Quầy đang mở thông tin cũ cần làm mới/kết thúc phiên trước thao tác tài khoản tiếp theo.

| Tài khoản hiện tại | Sau đổi SĐT thành công |
| --- | --- |
| Chưa cấp | Chỉ đổi SĐT trên thẻ/backend, không tự cấp tài khoản |
| Chờ kích hoạt | Giữ ID/liên kết, đổi SĐT đăng nhập, hủy mã cũ; cho cấp mã mới |
| Đã kích hoạt | Giữ ID/liên kết/mật khẩu/trạng thái; thu hồi phiên cũ; đăng nhập bằng số mới và mật khẩu cũ, không bắt kích hoạt lại |
| Đang ngưng | Không tự mở lại tài khoản |
| USER cũ có username không phải SĐT | Không tự đổi username; chuyển sang đăng nhập SĐT là lựa chọn riêng có xác nhận |

Giữ nguyên thẻ, số dư, vé, lịch sử và PIN. Không viết lại tên đăng nhập trong audit/giao dịch lịch sử. Quên mật khẩu dùng luồng E riêng. Số cũ chỉ được tái sử dụng theo quy trình quản trị sau khi thay đổi hoàn tất; không tự gán dữ liệu thẻ cũ theo số đã tái sử dụng.

## 12. Trạng thái cần hiển thị

| Đối tượng | Trạng thái và ý nghĩa |
| --- | --- |
| Thẻ | Tiếp tục dùng trạng thái phát hành hiện có; chỉ cấp tài khoản sau CONFIRMED |
| Khối tài khoản trên thẻ | Chưa cấp; đang xử lý cấp; chờ kích hoạt; đang sử dụng; đang ngưng; cần xử lý xung đột/lỗi |
| Mã kích hoạt/khôi phục | Còn hiệu lực; hết hạn; đã dùng; bị hủy. Trạng thái mã tách khỏi trạng thái tài khoản |
| Đổi SĐT | Đang chuẩn bị; đang ghi; chờ xác nhận; thành công; thất bại chắc chắn trước ghi; đã hủy trước ghi |

Chưa cấp là trạng thái của khối thông tin trên thẻ, chưa có bản ghi USER. Đang ngưng là trạng thái quản trị độc lập với đã/chưa kích hoạt. UI hiển thị rõ kết quả thẻ và tài khoản, không gộp thành một thông báo thành công chung.

## 13. Lỗi, thử lại và cạnh tranh

| Tình huống | Cách xử lý bắt buộc |
| --- | --- |
| Phát hành thẻ thành công, cấp tài khoản lỗi | Giữ kết quả thẻ; thử lại riêng bước tài khoản |
| Thẻ FAILED/UNKNOWN | Chưa cấp tài khoản; chỉ tiếp tục khi có kết quả xác nhận |
| Web/quầy cấp đồng thời | Ràng buộc duy nhất và transaction tạo USER/liên kết; trả về trạng thái đúng thẻ, không tạo hai tài khoản |
| Đã tạo tài khoản nhưng chưa nhận mã | Đọc trạng thái; cấp mã mới có chủ ý sau xác thực, không cần lưu mã rõ để phát lại |
| Hủy trước ghi hoặc có bằng chứng chắc chắn chưa ghi | Giữ dữ liệu cũ, hủy yêu cầu và giải phóng số đã giữ chỗ |
| Đã bắt đầu ghi SĐT nhưng mất phản hồi | Giữ UUID/journal/giữ chỗ số, chuyển chờ đối chiếu; không tự hủy, ghi lại hoặc giải phóng chỉ vì hết thời gian |
| Chip đã đổi số nhưng backend chưa xong | Hoàn tất cùng yêu cầu bằng bằng chứng gốc; chưa báo thành công; không tự ghi ngược số cũ |
| Backend xong nhưng UI mất phản hồi | Tra cùng UUID trả kết quả đã lưu; không lặp ghi hoặc tăng auth_version lần nữa |
| Rút/đổi thẻ sau khi gửi yêu cầu | Xóa dữ liệu khỏi màn hình, chặn thao tác mới; vẫn kiểm tra kết quả đã gửi, không coi rút thẻ là hủy server |
| Mã hết hạn/đã dùng/cấp lại | Báo trạng thái, giữ tài khoản/thẻ; mã mới vô hiệu mã cũ |

Mỗi lần thử lại thuộc cùng thao tác dùng cùng UUID. Không replay lệnh ghi khi chưa rõ kết quả. Đối chiếu là cơ chế kỹ thuật của thao tác, không phải khôi phục hàng chờ phát hành cũ.

## 14. Công việc kỹ thuật theo thành phần

### Applet và protocol

- Thêm SĐT vào lưu trữ, phát hành, đọc hồ sơ, cập nhật và dữ liệu/bằng chứng xác nhận; bảo toàn các trường khác khi sửa tại quầy.
- Bổ sung bằng chứng từ thẻ cho cấp tài khoản/cấp lại mã sau xác thực PIN, gắn đúng mục đích, thử thách một lần, UUID, thiết bị, thẻ và SĐT.
- Client hiện chỉ chấp nhận TLV tag 1–4 và hai/bốn trường; cần sửa cả codec. Capability hiện là một byte, có CAP dùng đủ 255: chốt cơ chế phiên bản/nhận diện khả năng mới, không mặc định thêm bit 256.
- Giữ hai bản nguồn applet cho Maven/JCIDE đồng nhất theo công cụ build. Không cài lại CAP lên thẻ có dữ liệu; kế hoạch chuyển đổi/nâng cấp thẻ cũ phải riêng và được nghiệm thu.

### Desktop, bridge và API thiết bị

- Mở rộng Profile, Issuance, CardOperation, codec, BackendClient, readback và journal cần thiết; cả đường PROFILE dùng PIN lẫn đường backend cấp quyền.
- Thêm màn hình cấp tài khoản trong phiên khách; kiểm tra đổi/rút thẻ và xóa thông tin bàn giao đúng lúc.
- Nhóm API dự kiến `/api/v1/terminal/account-enrollments`; chỉ QUAY_DICH_VU được cấp quyền, trạm bus/metro bị từ chối. Cập nhật allowlist cụ thể, không mở toàn bộ API quản trị.
- PIN hiện là trạng thái cục bộ, backend chưa có bằng chứng khách cho nghiệp vụ này. Không tin cờ pinVerified hoặc credential thiết bị đơn lẻ; cần kiểm chứng bằng chứng chuyên biệt của thẻ. Không gửi PIN lên backend, không dùng lại bằng chứng nạp tiền/sửa hồ sơ.
- Backend tự xác định USER, role và SĐT theo phạm vi đã xác thực; không nhận role ADMIN, mật khẩu, SĐT thay thế hoặc userId tùy ý từ quầy.

### Backend, database và phiên

- Dùng lại users/user_cards. Migration mới bổ sung SĐT hồ sơ/yêu cầu, vòng đời kích hoạt, mã/thử thách, tiến độ cấp tài khoản và yêu cầu/giữ chỗ đổi số; không sửa migration đã áp dụng.
- Một dịch vụ cấp tài khoản dùng chung cho web và quầy, các điểm vào phân quyền riêng. Có trạng thái bền vững cho phần công việc sau CONFIRMED.
- Principal/phiên cần gắn với users.id bất biến. UserStore/AccountAccessFilter hiện tra bằng username và auth_version: sửa trước khi cho đổi/tái sử dụng số để cookie cũ không nhận nhầm tài khoản mới cùng username/version. Cập nhật /me và phân giải chủ thẻ theo ID.
- API kích hoạt/khôi phục trước đăng nhập chỉ có phạm vi đặt mật khẩu và bảo vệ CSRF/throttle phù hợp; không cấp quyền đọc dữ liệu bằng mã.
- Audit nguồn WEB/COUNTER, actor/thiết bị, ID tài khoản/thẻ, UUID, lý do và kết quả; không log PIN/mật khẩu/mã rõ. Hạn chế hiển thị SĐT đầy đủ trong log kỹ thuật.

### Web, Android và hợp đồng

- Web admin: SĐT và tùy chọn cấp khi phát hành, khối tài khoản ở chi tiết/chỉnh sửa, đổi SĐT riêng, cấp mã/khôi phục và quản lý trạng thái.
- Android/web hành khách: kích hoạt, dùng mã khôi phục, hướng dẫn SĐT đăng nhập mới, xử lý phiên bị thu hồi; giữ đăng nhập USER cũ và đổi mật khẩu hiện có.
- Cập nhật OpenAPI issuance, maintenance, customer, activation/recovery, terminal enrollment, đổi SĐT và tài liệu protocol.

Nguyên tắc mã đặt mật khẩu tham chiếu [OWASP Forgot Password Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Forgot_Password_Cheat_Sheet.html): mã ngẫu nhiên, bảo quản phù hợp, một lần, có hạn và giới hạn thử. Các cơ chế được kiểm thử theo hướng dẫn sử dụng; xác minh khách tại điểm dịch vụ vẫn là quy trình vận hành.

## 15. Thứ tự triển khai và điều kiện nghiệm thu

| Mốc | Sản phẩm có thể kiểm tra | Ca kiểm tra chính |
| --- | --- | --- |
| 1. Chốt hợp đồng | SĐT, phiên bản hồ sơ, bằng chứng quầy, trạng thái, API và màn hình | Bao phủ các nhánh web/quầy/đổi số/khôi phục; thống nhất xác minh khách và tái sử dụng số |
| 2. Nền danh tính và dữ liệu | Migration, ID phiên ổn định, schema yêu cầu và giữ chỗ | USER/ADMIN cũ, đổi username, cookie cũ và số tái sử dụng |
| 3. SĐT và bằng chứng trên thẻ | Ghi/đọc/cập nhật, readback, journal và xác thực quầy | Độ dài biên, giữ SĐT khi sửa tên, mất phản hồi, CAP cũ, bằng chứng sai/hết hạn/dùng lại/sai thẻ/thiết bị |
| 4. Dịch vụ tài khoản | Cấp/liên kết, kích hoạt, mã và khôi phục dùng chung | UUID lặp, cạnh tranh web/quầy, quyền thiết bị, chưa kích hoạt, rollback tạo/liên kết, tiến trình dừng |
| 5. Web admin | Phát hành tùy chọn, cấp bổ sung, đổi số, quản lý mã | Thẻ thành công/tài khoản lỗi, SĐT trùng, đổi số đang ghi, tải lại trang, giữ mật khẩu/liên kết |
| 6. Quầy JavaFX | Dịch vụ thứ năm và bàn giao mã | PIN đầu phiên, thiếu SĐT, đã có tài khoản, mã mới, đổi/rút thẻ, xóa màn hình, mất mạng |
| 7. Android/web hành khách | Kích hoạt, khôi phục, đăng nhập số mới | Mã sai/hết hạn/đã dùng, cấp lại, mật khẩu, thu hồi phiên, cách ly hai chủ thẻ |
| 8. Nghiệm thu đầy đủ | Các hành trình A–F trên web + bridge/quầy/JCIDE + Android | Cấp cùng thẻ; cấp sau ở web/quầy; kích hoạt; đổi số; khôi phục; không hồi quy PIN/ví/vé/lịch sử |

Hoàn tất khi cả ba cách cấp tài khoản (kèm phát hành, cấp bổ sung trên web, cấp tại quầy) dùng chung quy tắc và đúng chủ thẻ; SĐT đọc lại từ chip khớp backend; khách kích hoạt được; đổi số/khôi phục không mất liên kết hoặc dữ liệu; lỗi và thử lại không tạo trùng hay ghi lại thẻ.
