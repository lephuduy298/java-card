# Transit Android

App hành khách viết bằng Kotlin, Jetpack Compose và Material 3. Android 8.0 trở lên. Project hiện dùng AGP 9.1.1, Gradle wrapper 9.4.1, JDK 17/21 và Android SDK Platform 37.0; không cần plugin kotlin-android vì AGP đã có Kotlin tích hợp.

## Kích hoạt và khôi phục

Tài khoản cấp theo SĐT có trạng thái chờ kích hoạt. Chọn **Kích hoạt tài khoản**, nhập SĐT/mã được cấp trên web hoặc quầy rồi tự đặt mật khẩu. Chọn **Có mã khôi phục** nếu nhân viên đã xác minh và cấp mã đặt lại mật khẩu. Hai loại mã không dùng thay nhau; mã kích hoạt có hạn 5 phút, mã khôi phục có hạn 24 giờ và đều dùng một lần. Đổi SĐT trên web thu hồi phiên; tài khoản SĐT đăng nhập lại bằng số mới và mật khẩu hiện tại. USER cũ vẫn dùng tên đăng nhập cũ nếu chưa chọn chuyển đổi. Xem [luồng đầy đủ](../docs/49-su-dung-tai-khoan-the-theo-sdt.md).

## Chức năng

Đã có [thông báo sử dụng thẻ](../docs/51-thong-bao-su-dung-the-android.md) khi nạp tiền, mua vé và quẹt tại trạm. Bật/tắt bằng biểu tượng chuông hoặc tại Tài khoản. Chế độ demo có foreground service/thông báo thường trực, kiểm tra khoảng 3 giây/lần khi Android cho phép, và dừng khi đăng xuất/phiên hết hiệu lực. Backend cần V26.

USER đã có **Nạp tiền mô phỏng** và **Mua/gia hạn vé bằng ví** từ Trang chủ. Giao dịch được ghi trực tiếp vào thẻ JCIDE qua backend → bridge JavaFX trên máy tính, hoàn tất sau biên nhận xác thực. Không có trả tiền mặt hoặc bước chờ cộng tiền. Xem [luồng sử dụng](../docs/50-user-nap-tien-va-mua-ve.md).

1. Đăng nhập USER, khôi phục phiên còn hiệu lực, đăng xuất và đổi mật khẩu tài khoản.
2. Xem thẻ liên kết, chủ thẻ, ngày sinh, đối tượng ưu đãi và trạng thái.
3. Xem số dư đã đồng bộ, thời điểm cập nhật, ẩn/hiện số dư và làm mới.
4. Xem tất cả kỳ vé tháng; lọc đang hiệu lực, sắp hiệu lực, hết hạn. Ngày/trạng thái do backend tính tại Việt Nam.
5. Lịch sử nạp tiền, mua vé tháng và di chuyển: lọc loại/ngày, phân trang, chi tiết số tiền, số dư trước/sau và trạng thái.
6. Tra cứu vé tháng, ưu đãi cá nhân, tuyến và trạm. Không có thẻ liên kết vẫn tra cứu được giá gốc.

Thanh điều hướng: Trang chủ, Giao dịch, Vé & tuyến, Tài khoản. Dữ liệu lấy từ backend, không đọc NFC. Mật khẩu tài khoản độc lập với PIN thẻ.

## Mở và build

1. Mở thư mục `android-app` trong Android Studio.
2. Cấu hình SDK qua Android Studio hoặc tạo `local.properties` với `sdk.dir` trỏ tới SDK trên máy. Tệp này được Git bỏ qua.
3. Dùng JDK 17 trở lên, ưu tiên JDK 21 đang có trong dự án.
4. Chạy:

```powershell
cd android-app
./gradlew.bat :app:assembleDebug
```

Hoặc từ thư mục gốc:

```powershell
./tools/android.ps1 build
./tools/android.ps1 test
./tools/android.ps1 run -Device emulator-5554
```

APK nằm tại `android-app/app/build/outputs/apk/debug/app-debug.apk`.

## Kết nối backend

Backend cần có API trong `api/customer.openapi.yaml`; giữ backend chạy trong lúc dùng app.

- Emulator Android Studio: địa chỉ mặc định bản debug là `http://10.0.2.2:8080/`.
- Android 17 trở lên: khi kết nối IP nội bộ, bản debug yêu cầu quyền **Mạng cục bộ / Thiết bị ở gần**. Cho phép để truy cập backend trên máy tính. Quyền này chỉ khai báo trong manifest debug; bản release dùng backend HTTPS công khai.
- Điện thoại USB: bật USB debugging, cấp quyền máy tính rồi chạy `./tools/android.ps1 run -Device <serial> -ReverseBackend`. Trong màn hình đăng nhập chọn **Kết nối máy chủ** và nhập `http://127.0.0.1:8080/`.
- Điện thoại qua Wi-Fi: backend cần lắng nghe IP LAN hoặc địa chỉ truy cập phù hợp, firewall cho phép cổng ứng dụng. Đổi địa chỉ trong **Kết nối máy chủ**; localhost trên điện thoại không trỏ tới máy tính.
- Bản release chỉ cho HTTPS. Trước khi phân phối, thay DEFAULT_SERVER_URL trong app/build.gradle.kts bằng tên miền thật hoặc cấu hình tên miền trong màn hình đăng nhập, và ký APK/AAB bằng khóa phát hành của đơn vị. Không phân phối bản debug như bản production.

App không dùng tài khoản ADMIN. Tạo USER và liên kết mã thẻ tại trang quản trị **Tài khoản**. Có thể cấp tài khoản theo SĐT tại web hoặc quầy sau xác thực thẻ. App không tự nhận quyền sở hữu từ mã thẻ; USER không gọi API quản trị hay API quầy.

## Phiên đăng nhập

Giữ session cookie `TRANSPORT_SESSION`; lấy lại CSRF sau đăng nhập. Cookie được bảo vệ bằng khóa Android Keystore, chỉ gửi tới đúng origin của backend. Không lưu mật khẩu/PIN, không backup dữ liệu tài khoản. Khi mở lại app, kiểm tra phiên bằng `/api/v1/me`; session server hết hạn sau 30 phút không hoạt động theo cấu hình hiện tại. Đổi mật khẩu thành công thu hồi mọi phiên và yêu cầu đăng nhập lại. Đổi server xóa phiên cũ.

Mất mạng hoặc tải lỗi có thông báo và nút thử lại; không hiển thị snapshot cũ như số dư vừa cập nhật. Số dư chưa có dữ liệu khác với số dư bằng 0. Tài khoản chưa liên kết có hướng dẫn tới quầy.

## Kiểm thử

```powershell
./gradlew.bat :app:testDebugUnitTest :app:lintDebug
./gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=vn.transport.mobile.TransitUiTest'
```

`TransitApiTest`: session/CSRF, cookie theo origin, khôi phục phiên, hết hạn, mật khẩu, phân trang và dữ liệu null.

`TransitUiTest`: giao diện đăng nhập, số dư, thẻ chưa liên kết, lịch sử, vé/tuyến, xác nhận đăng xuất.

`BackendEndToEndTest` là kiểm thử opt-in trên backend riêng ở 8082 và schema `transport_admin_test` ở 3308. `integration-tests/AndroidAppFixture.java` chỉ chấp nhận đúng database kiểm thử này; tạo USER `android_demo` với mật khẩu thử cố định `Android-demo-password-2026`, không phải tài khoản sử dụng thật. Cần reset fixture trước mỗi lượt vì bài test đổi mật khẩu. Ảnh nghiệm thu được lưu tại `/sdcard/Download/transit-acceptance/` trên emulator. Sau khi chạy fixture và backend test:

```powershell
./gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=vn.transport.mobile.BackendEndToEndTest' '-Pandroid.testInstrumentationRunnerArguments.transitE2e=true'
```

Không chạy fixture hoặc kiểm thử đổi mật khẩu trên database vận hành.

Sau nghiệm thu, chạy cùng classpath với `AndroidAppFixture --clean` để xóa riêng dữ liệu `android_fixture`/`android_demo` khỏi schema kiểm thử, tránh ảnh hưởng các phép đếm của backend integration test sau đó.
