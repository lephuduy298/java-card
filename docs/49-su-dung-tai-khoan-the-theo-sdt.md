# Sử dụng tài khoản hành khách theo SĐT

Đã triển khai luồng trong [kế hoạch tổng thể](48-ke-hoach-cap-tai-khoan-the-bang-sdt.md): SĐT trên chip/backend, cấp tài khoản trên web hoặc quầy, mã kích hoạt/khôi phục, đổi số và thu hồi phiên. Web và Android dùng chung USER, mật khẩu và liên kết thẻ hiện có.

## Chuẩn bị chạy

1. Build và khởi động lại backend theo cấu hình database đang dùng. Flyway tự áp dụng **V24** gồm các cột/bảng mới; không sửa hoặc repair migration cũ.
2. Build/cập nhật web và chạy lại DesktopLauncher để dùng bridge/codec/quầy mới.
3. Với thẻ thử mới cần lưu SĐT hoặc cấp tài khoản tại quầy, dùng CAP mới ở `card-applet/bin/vn/transport/card/javacard/card.cap`. Build bằng `./tools/build-applet.ps1 -KitRoot C:\JavaCardKit`.
4. Dùng [APK debug](../android-app/app/build/outputs/apk/debug/app-debug.apk) mới, giữ backend chạy và chọn đúng máy chủ như hướng dẫn Android hiện có.

Không tự cài lại CAP lên thẻ đang chứa ví/vé/dữ liệu. CAP cũ chưa có tính năng SĐT được báo chưa hỗ trợ; bổ sung SĐT và bằng chứng cấp tài khoản cần bản applet mới. Các lượt kiểm thử trong thay đổi này dùng database `transport_admin_test` trên 3308, thẻ nguồn mô phỏng riêng và emulator; không thực hiện migration lên database vận hành hoặc cài CAP vào thẻ đang dùng trong JCIDE.

## 1. Phát hành thẻ kèm tài khoản trên web

- Mở **Phát hành thẻ**, nhập họ tên, ngày sinh, đối tượng, SĐT và ảnh tùy chọn.
- Chọn **Cấp tài khoản ứng dụng** nếu khách có nhu cầu. SĐT luôn bắt buộc khi tạo thẻ, kể cả không chọn cấp tài khoản.
- Bấm **Phát hành thẻ**. Web tiếp tục dùng bridge để ghi và xác nhận thẻ; tài khoản chỉ được tạo sau trạng thái CONFIRMED.
- Phần kết quả hiển thị thẻ đã phát hành và khối **Tài khoản ứng dụng**. Cấp tự động có thể mất vài giây; công việc đã được lưu phía server nên không phụ thuộc việc giữ tab trình duyệt mở.
- Khi tài khoản vừa cấp chuyển sang chờ kích hoạt, màn kết quả tự tạo và hiển thị **mã kích hoạt 6 chữ số** ngay phía trên nút **Cấp mã kích hoạt mới**. Bàn giao SĐT và mã cho khách; không nhập mật khẩu thay khách.
- Làm mới tài khoản hoặc polling không tự cấp lại mã. Mã kích hoạt có đồng hồ đếm ngược theo thời điểm hết hạn máy chủ trả về, không tự ẩn sau 60 giây và không lưu trong browser storage. Hết 5 phút vẫn giữ mã trên màn hình, đánh dấu hết hạn; cấp mã mới sẽ bắt đầu lượt đếm mới. Nếu cần mã khác hoặc mất phản hồi cấp mã lần đầu, dùng **Cấp mã kích hoạt mới**. Vào lại chi tiết thẻ không tự sinh mã.

Nếu không chọn cấp tài khoản thì chỉ phát hành thẻ, vẫn phải nhập SĐT. SĐT đã thuộc tài khoản hoặc được giữ chỗ sẽ bị từ chối trước khi ghi thẻ, với thông báo “Số điện thoại đã được sử dụng.” PIN ban đầu 111111 và yêu cầu đổi PIN lần đầu giữ nguyên; PIN không phải mật khẩu tài khoản.

Nếu cấp tài khoản lỗi sau khi đã có thẻ, kết quả thẻ vẫn được giữ. Dùng nút cấp tài khoản tại chính thẻ đó sau khi xử lý lỗi, không phát hành lại thẻ.

## 2. Cấp bổ sung trên web

Vào **Danh sách thẻ → Chi tiết thẻ → Tài khoản ứng dụng**.

- Có SĐT đã xác nhận, chưa có tài khoản: bấm **Cấp tài khoản ứng dụng**.
- Chưa có SĐT: bấm **Bổ sung số điện thoại**, xác minh khách, chọn đúng đầu đọc và ghi SĐT trước.
- Chờ kích hoạt: bấm **Cấp mã kích hoạt mới** để tạo và hiển thị mã ngay; mã cũ hết hiệu lực.
- Đang sử dụng: hiển thị tài khoản hiện tại và chức năng hỗ trợ khôi phục.
- SĐT đã thuộc tài khoản khác: dừng cấp tự động. ADMIN xác minh và xử lý liên kết hiện có, không tự chuyển thẻ theo số trùng.

Một USER chỉ có một thẻ hiện tại, một thẻ chỉ có một USER. Khối tài khoản nằm trong chi tiết thẻ; trang **Tài khoản** vẫn dùng để quản lý tập trung và mở thẻ liên kết. Các tài khoản tạo thủ công trước đây tiếp tục đăng nhập theo cách cũ.

Khi mất thẻ, ADMIN tìm thẻ bằng SĐT trong **Danh sách thẻ**, xác minh chủ thẻ, báo mất rồi chọn **Cấp lại thẻ** ngay trong chi tiết thẻ báo mất. Hệ thống ghi thẻ trắng mới, khôi phục số dư và các kỳ vé chưa hết hạn từ dữ liệu đã đồng bộ, sau đó mới chuyển liên kết sang chính tài khoản cũ. Không dùng lại luồng cấp lại tại Tài khoản và không nhập mã thẻ đã phát hành riêng. Nếu quên mật khẩu, cấp mã khôi phục tại thẻ mới. Xem [luồng cấp lại thẻ](68-cap-lai-the-va-khoi-phuc-tai-khoan.md).

## 3. Cấp tài khoản tại quầy JavaFX

1. Khách đưa thẻ và nhập PIN. Nếu có yêu cầu đổi PIN lần đầu thì hoàn tất trước.
2. Chọn dịch vụ thứ năm **Cấp tài khoản ứng dụng**.
3. Kiểm tra họ tên, mã thẻ và SĐT vừa đọc từ thẻ. Quầy đối chiếu SĐT với hồ sơ backend; không nhập số khác tại màn hình này.
4. Bấm **Xác nhận cấp tài khoản**. Backend chỉ tạo/liên kết sau khi kiểm chứng bằng chứng của đúng thẻ đã xác thực PIN.
5. Khi chờ kích hoạt, bấm **Cấp mã kích hoạt**, đồng ý việc hủy mã cũ nếu có, rồi ghi lại mã.
6. Bấm **Hoàn tất** để kết thúc phiên. Mã trên màn hình có đồng hồ đếm ngược 5 phút, không tự ẩn khi hết giờ; mã bị xóa khi hoàn tất, rút/đổi thẻ hoặc hết phiên.

Quầy không đăng nhập ADMIN, không phát hành thẻ, đổi SĐT hoặc reset tài khoản đã kích hoạt. Thiếu/sai SĐT, tài khoản bị ngưng, thẻ không được phép sử dụng hoặc có xung đột liên kết đều cần xử lý trên web.

![Quầy cấp tài khoản với dữ liệu kiểm thử](../integration-tests/target/account-enrollment-counter.png)

## 4. Kích hoạt trên Android hoặc web hành khách

- Android: chọn **Kích hoạt tài khoản** ở màn hình đăng nhập.
- Web: chọn liên kết **Kích hoạt tài khoản**, địa chỉ `/activate`.
- Nhập SĐT, mã kích hoạt 6 chữ số, mật khẩu mới và xác nhận mật khẩu. Mã khôi phục mật khẩu cấp mới cũng gồm 6 chữ số (có thể bắt đầu bằng 0). Mã kích hoạt/khôi phục 24 ký tự đã cấp trước bản cập nhật vẫn dùng được đến khi hết hạn hoặc bị cấp lại.
- Mật khẩu ít nhất 8 ký tự, tối đa 72 byte UTF-8. Thành công thì quay về đăng nhập bằng tài khoản của khách; không tự đăng nhập bằng mã.

Mã kích hoạt có hạn **5 phút** kể từ khi cấp; mã khôi phục mật khẩu có hạn **24 giờ**. Cả hai dùng một lần. Mã kích hoạt cũ cũng không được dùng sau 5 phút kể từ lúc tạo dù thời hạn lưu trước đây dài hơn. Cấp mã mới hủy mã cũ. Mã hết hạn/đã dùng không xóa tài khoản hay thẻ; xin mã mới trên web hoặc tại quầy sau xác thực. Backend chỉ lưu giá trị kiểm chứng, không lưu mã rõ hoặc mật khẩu rõ.

SĐT dạng `+84...` được chuẩn hóa về dạng `0xxxxxxxxx`. Chưa tích hợp SMS OTP; số được khai tại điểm dịch vụ không được đánh dấu là đã xác minh sở hữu qua SMS.

## 5. Đổi SĐT

Chỉ ADMIN thực hiện từ **Chi tiết thẻ → Tài khoản ứng dụng → Đổi số điện thoại**.

1. Xác minh khách, đặt đúng thẻ tại đầu đọc rồi bấm **Đọc thẻ**. Chỉ nhập SĐT mới, không cần nhập lý do. Hệ thống tự ghi mô tả thao tác vào lịch sử.
2. Số mới được kiểm tra và giữ chỗ trước khi ghi. Tạo tài khoản thủ công trên web cũng không được chiếm số đang dành cho yêu cầu đổi.
3. Khi báo đã đọc đúng thẻ, bấm **Xác nhận ghi SĐT lên thẻ**. Hệ thống đọc lại mã định danh trước khi tạo yêu cầu và kiểm tra thẻ trong phiên ghi. Thẻ khác với thẻ đang mở bị từ chối; thay thẻ sau khi đọc không cho phép ghi nhầm. Snapshot và tên đăng nhập chỉ đổi sau bằng chứng ghi hợp lệ; tài khoản không bị tạo lại.
4. Giữ mật khẩu, liên kết thẻ, ví, vé, lịch sử và PIN. Thu hồi phiên cũ; khách đăng nhập lại bằng số mới và mật khẩu hiện tại nếu tài khoản dùng SĐT để đăng nhập.

Tài khoản chờ kích hoạt vẫn chờ kích hoạt nhưng mã cũ hết hiệu lực; cấp mã mới để bàn giao. Tài khoản đang ngưng không tự được mở lại. Số mới trùng tài khoản khác bị từ chối; số cũ không tự được giải phóng để gán cho người khác.

Với USER cũ còn tên đăng nhập chữ, số liên hệ được cập nhật nhưng username được giữ. Chỉ tích **Chuyển tên đăng nhập hiện tại sang SĐT mới** nếu khách đồng ý chuyển sang đăng nhập bằng SĐT. Có thể xác minh lại số đã nằm trên thẻ để liên kết SĐT cho tài khoản cũ; vẫn cần xác nhận thẻ và bằng chứng cập nhật. Tài khoản SĐT đã đồng bộ nhập lại cùng số chỉ nhận thông báo không thay đổi, không ghi lại thẻ.

Nếu mất phản hồi, giữ thẻ trên đầu đọc, bấm **Đọc thẻ** rồi dùng **Kiểm tra kết quả đổi số** để hệ thống đối chiếu. Yêu cầu chắc chắn chưa ghi được hủy và có thể nhập lại; yêu cầu đã bắt đầu ghi giữ UUID/journal và không tự ghi ngược hoặc giải phóng số do hết thời gian.

## 6. Đổi và khôi phục mật khẩu

- Còn nhớ mật khẩu: dùng **Đổi mật khẩu** hiện có. Thành công thu hồi các phiên và yêu cầu đăng nhập lại; không đổi PIN thẻ.
- Quên mật khẩu: ADMIN xác minh khách, mở đúng thẻ và chọn **Cấp mã khôi phục mật khẩu**, xác nhận cấp mã. Quầy tự phục vụ không có quyền này cho tài khoản đã kích hoạt.
- Khách chọn **Có mã khôi phục** trên Android hoặc **Có mã khôi phục mật khẩu** trên web (`/activate?purpose=RESET`), nhập SĐT/mã rồi tự đặt lại.
- Cấp mã khôi phục chưa đổi mật khẩu hoặc kết thúc phiên. Chỉ khi đặt lại thành công mới thay mật khẩu, thu hồi phiên và mã khôi phục còn lại. Mã kích hoạt không dùng thay mã khôi phục.
- Tài khoản cũ cần có SĐT liên kết đã xác minh trước khi cấp mã; có thể dùng thao tác xác minh/chuyển số ở mục 5.

## 7. Kiểm chứng và hợp đồng

- [API tài khoản theo SĐT](../api/phone-accounts.openapi.yaml).
- [Protocol SĐT và bằng chứng cấp tài khoản](../protocol/phone-accounts.md).
- Backend integration trên MySQL kiểm thử: cấp lặp, xung đột số/liên kết, kích hoạt/khôi phục, mã hết hạn/dùng lại, đổi SĐT, danh tính phiên bất biến, đổi tài khoản cũ và quyền thiết bị.
- Source applet/bridge: ghi/đọc SĐT, giữ SĐT khi sửa kiểu cũ, bằng chứng ràng buộc thẻ/SĐT/PIN, cập nhật quản trị và khôi phục mất ACK không ghi lần hai.
- JavaFX: cấp tài khoản từ dịch vụ thứ năm, xác nhận mã, kết thúc xóa mã/phiên; hồi quy PIN, hồ sơ, ví và vé.
- Android: unit/lint/build và kiểm thử giao diện kích hoạt/khôi phục trên Pixel 9, cùng màn hành khách cũ.
- Trình duyệt: phát hành có/không tài khoản, cấp bổ sung, mã cần xác nhận, kích hoạt công khai, đổi số sau xác nhận thẻ, mất phản hồi trước ghi và hồi quy các màn cũ.

Các test nguồn dùng behavioral doubles/JCA, không được coi là bằng chứng nghiệm thu EEPROM/reset thực tế trên JCIDE hoặc thẻ vật lý. CAP đã được build bằng converter Java Card 2.2.1; không tự nạp vào thẻ đang dùng.

Kết quả xác nhận của lượt triển khai:

| Nhóm | Kết quả |
| --- | --- |
| Backend/MySQL test 3308 | 198 test qua; đóng gói thành công |
| Desktop | 159 test qua; đóng gói thành công |
| Trình duyệt | 68 ca của bộ đầy đủ qua, 10 ca opt-in bỏ qua; lượt cuối 11 ca tài khoản/ảnh qua, gồm ca mất phản hồi chuẩn bị đổi số mới bổ sung |
| JavaFX | 4 smoke case qua: cấp tài khoản, dịch vụ quầy, phiên khách và đổi PIN lần đầu |
| Android | 13 unit test qua, lint/build qua; 8 UI test trên Pixel 9 qua |
| Applet/bridge | Bộ source APDU và integration bridge/quản trị/vé/SĐT qua |
| CAP | Converter Java Card 2.2.1: 0 lỗi, 0 cảnh báo |
| Hợp đồng và tệp | Sáu OpenAPI YAML parse được; hai bản nguồn applet giống nhau; git diff --check qua |

Backend và Angular riêng dùng trong kiểm thử (8091/4201) cùng ADMIN tạm đã được dọn sau kiểm thử. Các ứng dụng vận hành và thẻ hiện tại cần được chạy/nạp theo phần Chuẩn bị chạy, không có thao tác tự nạp CAP hoặc chuyển dữ liệu thẻ cũ.
