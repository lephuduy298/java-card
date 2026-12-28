# Transit Android bản đầu

## Các phần đã triển khai

App `android-app` viết bằng Kotlin/Jetpack Compose, bốn tab Trang chủ, Giao dịch, Vé & tuyến, Tài khoản. Dùng chung backend Spring Boot ở 8080 và USER trên website, không tạo database hoặc hệ thống tài khoản riêng cho Android.

| Chức năng | Hành vi |
| --- | --- |
| Tài khoản | Đăng nhập USER, giữ cookie phiên an toàn, khôi phục phiên còn hiệu lực, đăng xuất, đổi mật khẩu tài khoản |
| Thẻ của tôi | Mã thẻ, chủ thẻ, ngày sinh, đối tượng và trạng thái quản lý; tài khoản chưa liên kết có hướng dẫn tới quầy |
| Số dư | Số dư snapshot đã xác nhận, thời điểm đồng bộ theo Việt Nam, ẩn/hiện và làm mới; không biến dữ liệu null thành 0 |
| Vé tháng | Xem từng kỳ BUS/MET/ALL, ngày hiệu lực, trạng thái hiện tại/sắp tới/hết hạn do server tính, lọc trạng thái |
| Lịch sử | Nạp, vé tháng, di chuyển; lọc loại/ngày, phân trang và chi tiết số tiền, số dư trước/sau, phương thức thanh toán, thời điểm xác nhận |
| Vé và tuyến | Giá gốc, ưu đãi cá nhân từ hồ sơ thẻ đã xác nhận, giá sau ưu đãi, mã tuyến, tên tuyến và trạm; tìm tuyến/trạm |

## API bổ sung

API gốc dùng lại: GET `/api/v1/auth/csrf`, POST `/api/v1/auth/login`, GET `/api/v1/me`, POST `/api/v1/auth/logout`, GET `/api/v1/customer/card`.

API mới:

- GET `/api/v1/customer/transactions?page=0&size=20&kind=TOP_UP&from=2026-12-01&to=2026-12-23`.
- GET `/api/v1/customer/transactions/{TOP_UP|RENEW|TRIP}/{id}`.
- GET `/api/v1/customer/passes`.
- GET `/api/v1/customer/catalog`.
- POST `/api/v1/customer/password`, JSON `currentPassword`, `newPassword`, cookie và CSRF.

Mỗi API xác định thẻ từ tài khoản đang đăng nhập. Không có tham số cho phép USER lựa chọn thẻ khác. Chi tiết giao dịch thẻ khác trả 404. Lịch sử dùng allowlist cột, không đưa ra tên nhân viên, khóa, chứng cứ cấp quyền hoặc nội dung nội bộ. Khoảng ngày bao gồm hai đầu theo Asia/Ho_Chi_Minh. Vé tháng thu tiền mặt có số tiền riêng, không được suy ra bằng chênh lệch số dư.

Đổi mật khẩu kiểm tra mật khẩu hiện tại, kiểm tra độ dài và giới hạn UTF-8, không cho dùng lại mật khẩu hiện tại, có giới hạn số lần thử. Sau thành công tăng auth_version, hủy phiên hiện tại và yêu cầu đăng nhập lại trên mọi thiết bị. Không thay đổi PIN thẻ.

Không cần migration database mới ngoài V22/V23 đã chuẩn bị. Xem [hợp đồng đầy đủ](../api/customer.openapi.yaml).

## Build và kết nối

Mở `android-app` bằng Android Studio. SDK path cục bộ nằm trong local.properties được Git bỏ qua. Cấu hình hiện dùng compileSdk 37.0, minSdk 26, Gradle wrapper 9.4.1, AGP 9.1.1 và JDK 17/21. Các phiên bản được khóa trong Gradle, không dùng dependency động.

```powershell
./tools/android.ps1 build
./tools/android.ps1 test
./tools/android.ps1 run -Device emulator-5554
```

File cài đặt: `android-app/app/build/outputs/apk/debug/app-debug.apk`.

Backend phải chạy trên máy tính. Emulator dùng `http://10.0.2.2:8080/`. Điện thoại USB có thể dùng ADB reverse:

```powershell
./tools/android.ps1 run -Device <serial> -ReverseBackend
```

Sau đó vào Kết nối máy chủ trên màn hình đăng nhập và chọn `http://127.0.0.1:8080/`. Android 17 có thể yêu cầu quyền mạng cục bộ cho bản debug. Bản release chỉ cho HTTPS, cần tên miền máy chủ thật và khóa ký phát hành trước khi phân phối.

Admin tạo USER và liên kết thẻ tại website. Không nhúng username/password, khóa quầy hoặc PIN vào APK. Debug cho phép đổi server để test; đổi server xóa cookie đăng nhập trước đó. Tài khoản quên mật khẩu cần liên hệ đơn vị vận hành; chưa triển khai khôi phục công khai hay đăng ký tự do.

## Kiểm thử và artifact

- Backend: 182 ca hồi quy, trong đó 15 ca CustomerAccessIntegrationTest kiểm tra API USER, lịch sử, ngày lọc, ưu đãi, kỳ vé và đổi mật khẩu/thu hồi phiên.
- Unit Android: TransitApiTest kiểm tra session rotation, CSRF, khôi phục cookie, giới hạn cookie theo origin, hết hạn, dữ liệu null, lịch sử/phân trang và đổi mật khẩu.
- Thiết bị: TransitUiTest chạy giao diện trên Android emulator. BackendEndToEndTest là luồng opt-in sử dụng backend riêng 8082 và fixture trong MySQL kiểm thử riêng 3308; không tạo người dùng giả trong database vận hành.
- Ảnh nghiệm thu end-to-end được ghi ở `/sdcard/Download/transit-acceptance/` trong emulator và có thể lấy bằng adb pull.

App lấy dữ liệu đồng bộ. NFC, nạp tiền, mua vé từ app, thanh toán online, thông báo đẩy và báo mất không thuộc sáu chức năng của bản này.
