# Build và chạy demo giai đoạn 1

Đây là hướng dẫn mốc G1. Source hiện hành là protocol 2, thẻ mới cần phát hành theo [tài liệu 15](15-phat-hanh-the-va-xem-tren-web.md); PIN/hồ sơ G1 có sẵn không còn là mặc định bản mới. Source cũ ở `card-applet/legacy-stage-1/TransportApplet.java`.

Mã nguồn giai đoạn 1 đã được triển khai: applet, PIN, hồ sơ mẫu, PC/SC console và JavaFX. Người dùng đã xác nhận JavaFX kết nối PC/SC, nhập PIN và đọc hồ sơ thành công sau khi thiết lập JCIDE. Kết quả NO_READER ban đầu là lịch sử, toàn bộ G1-01..09 chưa đủ bằng chứng nghiệm thu; xem [báo cáo kiểm thử](10-ket-qua-giai-doan-1.md). G1 vẫn chạy độc lập, không cần backend/DB; các thành phần đó dự kiến bổ sung từ W0/G2 theo [tài liệu 11](11-website-quan-tri-va-dong-bo.md).

## Công cụ

| Thành phần | Cấu hình đã build/kiểm tra |
| --- | --- |
| Desktop | JDK 21.0.6, Maven 3.9.11, JavaFX 21.0.2 |
| Applet | API, converter và verifier Java Card 2.2.1 trong JavaCardKit |
| Compiler applet | Compiler 1.6.0_39 trong `JDK/lib/tools.jar`, source 1.3/target 1.1; chạy trên JDK 21 |
| JCIDE tìm thấy trên máy | FileVersion 2.0.1.70, ProductVersion 1.0.5.39, build 2016-03-20 |
| PC/SC | Java Smart Card I/O; ảnh người dùng cho thấy JAVACOS Virtual Contact Reader 0; sau đó xác nhận kết nối/PIN/hồ sơ thành công |

Compiler/converter applet và desktop tách biệt. Không dùng `javac` 21 trực tiếp để tạo class cho CAP. VM 32-bit đi kèm kit gặp lỗi DLL relocation trên máy này; script dùng compiler cũ với `-proc:none`, bootclasspath `rt.jar` của kit và `--limit-modules` trên JDK 21 để tạo đúng class format. CAP đã chuyển đổi và verifier không báo lỗi.

Cần `java`, `javac`, `mvn` trong PATH. Nếu JAVA_HOME sai, `tools/desktop.ps1` lấy JDK từ `javac` trong PATH. Maven dùng cache `.m2` bên trong repository; lần chạy đầu cần Internet. Không đưa `.m2`, `target`, `bin` vào quản lý mã nguồn.

## 1. Build applet và kiểm thử nguồn

Tại thư mục gốc repository, chạy PowerShell:

```powershell
$env:JAVACARD_KIT_ROOT = 'C:\JavaCardKit' # thay bằng vị trí kit trên máy bạn
.\tools\build-applet.ps1
.\tools\test-applet.ps1
.\tools\desktop.ps1 test
```

CAP tạo tại `card-applet/bin/vn/transport/card/javacard/card.cap`. Kiểm thử applet dùng test doubles tách riêng trong `integration-tests/fixtures`, không được đóng gói vào CAP/desktop; không có chế độ thẻ giả trong ứng dụng chạy thật. Harness không chứng minh JCRE/EEPROM/reset của JCIDE.

## 2. Nạp applet trong JCIDE

Có thể dùng Build → Debug của JCIDE như `thuchanh1` thay cho script tạo CAP, sau khi cấu hình đúng source/package/AID/Java Card. Không bắt buộc build cả hai cách. Ghi lại đường dẫn file source mà JCIDE thực sự dùng; nếu đã copy sang project riêng phải cập nhật bản đó khi mã repository thay đổi.

1. Mở `card-applet/TransportCard.jcproj`. Nếu phiên bản JCIDE yêu cầu tạo project mới, tạo package `vn.transport.card`, thêm file `card-applet/src/main/java/vn/transport/card/TransportApplet.java`, dùng Java Card 2.2.1, compiler target 1.1. Source code chỉ dùng ASCII; tên tiếng Việt lưu bằng byte UTF-8.
2. Đặt package AID `F0 54 52 41 4E 01`, applet AID và instance AID `F0 54 52 41 4E 01 01`. Applet class `vn.transport.card.TransportApplet`, không cần install parameter. Các giá trị này lấy từ `protocol/stage-1.properties`; file project/debug là bản sao dành cho IDE.
3. Build bằng script trên, nạp CAP vào simulator theo công cụ load/install của bản JCIDE. Không chạy compiler hiện đại lên source rồi dùng class đó để convert.
4. Trong APDU Console của JCIDE gửi SELECT và GET_STATUS theo [vector giao thức](../protocol/examples/stage-1.md). Chỉ tiếp tục khi nhận lần lượt `9000` và `010105019000` trên applet vừa cài.
5. Giữ simulator chạy/debug và bật PC/SC virtual reader của bản JCIDE. Nếu chưa có driver, dùng bộ driver đi kèm JCIDE phù hợp Windows/kiến trúc máy và quy trình của nhà cung cấp. Việc phát hiện bản cài JCIDE không đồng nghĩa driver đã chạy. Repository không tự cài driver hệ thống.

Tên menu và khả năng nạp project tùy bản JCIDE; các bước tương tác IDE/driver trên chưa được xác minh trong lần triển khai này. Không thay PC/SC bằng cổng TCP suy đoán. Nếu hệ thống không hỗ trợ driver cũ, cần xác minh transport được bản JCIDE đó hỗ trợ trước khi thay kiến trúc.

## 3. Chạy console PC/SC trước giao diện

```powershell
.\tools\desktop.ps1 probe
# Chọn đầu đọc có chỉ số khác nếu máy có nhiều reader:
.\tools\desktop.ps1 probe -Reader 0 -Profile
```

Console liệt kê tên đầu đọc, SELECT applet và đọc trạng thái. `-Profile` yêu cầu nhập PIN ẩn trong terminal rồi đọc hồ sơ và END_SESSION; không nhận PIN qua dòng lệnh, không ghi payload APDU. `NO_READER` nghĩa là Java chưa nhìn thấy reader, `NO_CARD` nghĩa là reader có nhưng chưa thấy simulator/card; SELECT lỗi có mã SW để kiểm tra AID/load/install. Console trả exit code khác 0 khi thất bại.

PIN giả **123456**, mã thẻ **DEMO000001**, tên **Nguyễn Văn An**. Đây là bộ dữ liệu công khai cho demo; không dùng PIN/hồ sơ cá nhân thật.

## 4. Chạy JavaFX

```powershell
.\tools\desktop.ps1 run
```

Chọn reader → Kết nối → nhập PIN → Xác thực và đọc hồ sơ → Kết thúc phiên. Dữ liệu hiển thị đến từ READ_PROFILE của thẻ. Tất cả giao tiếp và thăm dò trạng thái định kỳ 2 giây dùng một hàng đợi nền. Khi đang chờ APDU, các nút thao tác bị vô hiệu. PIN được xóa khỏi ô ngay khi gửi; mảng PIN do CardClient tiếp nhận được xóa trong finally. Chuỗi nội bộ của JavaFX/JVM không có cam kết xóa bộ nhớ vật lý.

Giao diện chỉ giữ hồ sơ trong bộ nhớ và xóa khi kết thúc phiên, ngắt kết nối, lỗi hoặc xác thực mới. Mất kết nối được phát hiện qua lỗi APDU hoặc lần thăm dò kế tiếp; thời gian lệnh PC/SC trả về phụ thuộc driver. Log chỉ ghi tên lệnh, thời gian, SW; không ghi PIN hoặc profile. Khóa PIN vô hiệu nút xác thực; không có thao tác mở khóa công khai.

## 5. Chạy nghiệm thu

Chạy G1-01 đến G1-09 theo `docs/03-giai-doan-1-demo.md`, lưu kết quả thực tế vào `docs/10-ket-qua-giai-doan-1.md`. Dùng một instance giả riêng cho ca khóa PIN.

- G1-01/02/03: SELECT; READ_PROFILE trước PIN trả `6982`; VERIFY đúng rồi READ_PROFILE khớp vector UTF-8.
- G1-04: PIN `000000` hai lần trả `63C4`, `63C3`; PIN `123456` trả `9000`; GET_STATUS còn 5.
- G1-05: Trên instance mới, sai 5 lần từ `63C4` đến `63C0`; PIN đúng sau đó trả `6983`. SELECT/GET_STATUS vẫn hoạt động.
- G1-06: Trên instance mới, sai 3 lần; reset thẻ giữ EEPROM, SELECT lại, còn 2. Không xóa/cài lại applet. Trên instance khóa, reset không được mở khóa.
- G1-07: VERIFY đúng, END_SESSION, READ_PROFILE bị từ chối; lặp lại bằng deselect/chọn applet khác rồi SELECT lại. Kiểm tra thêm PIN đúng rồi PIN sai không kế thừa quyền.
- G1-08: Gửi các vector lỗi CLA/INS/P1/length. PIN `12`, PIN rỗng hoặc PIN có chữ cái đều mất 1 lượt trên header hợp lệ. PIN đúng khôi phục 5 lượt nếu chưa khóa.
- G1-09: Khi đã có hồ sơ trên UI, tắt/tháo simulator trong lúc đọc hoặc chờ poll; cửa sổ vẫn phản hồi, hồ sơ bị xóa, trạng thái DISCONNECTED; bật lại rồi kết nối/xác thực lại. Không tự gửi lại VERIFY.

Nếu không có reader trên máy, có thể kiểm tra riêng cửa sổ và chụp ảnh bằng `.\tools\test-ui-no-reader.ps1` sau khi build desktop. Test này mở cửa sổ khoảng 4 giây rồi tự đóng; ảnh ở `integration-tests/target/ui-no-reader.png`. Không chạy test này khi đã bật reader vì nó kiểm tra riêng nhánh không có reader.

Phân biệt reset giữ persistent memory với restart simulator và xóa/cài lại applet. END_SESSION chỉ hủy quyền, không cấp lại lượt cho PIN sai. Cài lại tạo dữ liệu giả ban đầu, không phải chức năng khôi phục thẻ sản phẩm. Chỉ đặt mốc `stage-1-demo` sau khi có đủ bằng chứng JCIDE, chưa chuyển sang giai đoạn 2.
