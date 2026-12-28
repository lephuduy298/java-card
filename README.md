# Triển khai thẻ vé giao thông công cộng bằng Java Card

## Cấu hình chạy hiện tại: mã hóa, DB và tài khoản ban đầu

Chạy backend, web và JavaFX như bình thường. Backend mặc định bật `local-encrypted`, giữ thông tin `DB_*` ban đầu trên `transport_admin:3306` và tài khoản demo `admin` / `Admin@123456`. Không cần cấu hình profile hoặc dùng tài khoản DB mới. Giữ nguyên file khóa đang có; không chạy lại script xóa DB.

```powershell
./tools/backend.ps1 run
./tools/web.ps1 run
./tools/desktop.ps1 run
```

Mỗi lệnh ở một terminal; hoặc Run `TransportBackendApplication`, npm `start`, `DesktopLauncher` trong IDE. Website ở http://127.0.0.1:4200; backend8080; JavaFX bridge18768 tự khởi động VM thẻ mô phỏng riêng19225 và nạp CAP nếu chưa có VM, không kết nối phiên PC/SC JCIDE gốc. VM mới chứa thẻ chưa phát hành; phát hành thẻ mới trên web để dùng PIN. Xem [cách chạy](docs/65-chay-binh-thuong-ma-hoa-db-va-tai-khoan-cu.md) và [tự khởi động VM riêng](docs/66-tu-khoi-dong-vm-jcide-rieng.md). Các phần bên dưới ghi lại lịch sử phát triển; các mô tả mã hóa chưa triển khai/cổng bridge8765 không còn là cấu hình chạy mặc định hiện tại.

## Thông báo Android khi thẻ được sử dụng

App đã có [thông báo sử dụng thẻ](docs/51-thong-bao-su-dung-the-android.md) khi nạp tiền, mua vé hoặc quẹt tại trạm, kể cả thao tác từ web/quầy. Chế độ demo dùng dịch vụ theo dõi nền có thông báo thường trực; backend thêm V26, không cần thay CAP riêng cho thông báo.

## USER nạp tiền và mua vé trên web/Android

ADMIN có thể [cấp lại thẻ và khôi phục tài khoản cũ](docs/68-cap-lai-the-va-khoi-phuc-tai-khoan.md) tại trang Tài khoản. Thao tác giữ nguyên tài khoản, báo mất thẻ cũ và đổi liên kết; không tự chuyển số dư/vé sang thẻ mới.

Webadmin dùng chung màn hình ADMIN cho cả hai role; USER chỉ xem và thao tác với dữ liệu của mình. Xem [giao diện chung và phân quyền](docs/67-webadmin-dung-chung-admin-user.md).

Đã bổ sung nạp tiền mô phỏng trực tiếp vào thẻ và mua/gia hạn vé chỉ trừ ví cho USER trên cả web và Android, dùng backend điều phối bridge JavaFX đang kết nối JCIDE. Không có bước chờ cộng tiền. Xem [hướng dẫn sử dụng và kiểm thử](docs/50-user-nap-tien-va-mua-ve.md). Backend dùng thêm migration V25.

## Tài khoản hành khách theo số điện thoại

Đã có SĐT trên thẻ, tùy chọn cấp tài khoản khi phát hành trên web, cấp bổ sung trên web/quầy JavaFX, mã kích hoạt để khách tự đặt mật khẩu, khôi phục mật khẩu và đổi SĐT có xác nhận ghi thẻ. Xem [hướng dẫn đầy đủ](docs/49-su-dung-tai-khoan-the-theo-sdt.md). Backend áp dụng migration V24; tính năng SĐT/quầy cần CAP mới trên thẻ thử phù hợp.

## App Android hành khách

Đã có project [Transit Android](android-app/README.md) với sáu nhóm chức năng: tài khoản USER và đổi mật khẩu, thẻ cá nhân, số dư đồng bộ, vé tháng, lịch sử giao dịch và tra cứu vé/tuyến. Backend dùng chung tài khoản USER đã liên kết thẻ; các API bổ sung được mô tả trong [customer.openapi.yaml](api/customer.openapi.yaml).

Build APK: `./tools/android.ps1 build`. Cài/chạy trên emulator: `./tools/android.ps1 run -Device emulator-5554`. Điện thoại qua USB dùng thêm `-ReverseBackend` và chọn máy chủ `http://127.0.0.1:8080/` trong app. Mặc định emulator dùng `http://10.0.2.2:8080/`. Xem [hướng dẫn app bản đầu](docs/47-android-ban-dau.md).

## Luồng demo hiện tại — 21/12/2026

JavaFX dùng [giao diện quầy tối giản](docs/31-giao-dien-quay-toi-gian.md): PIN ở giữa màn hình, menu bốn dịch vụ, bàn phím và thiết lập đầu đọc mở khi cần.

Website phát hành và nạp tiền qua bridge tự chạy cùng `DesktopLauncher`, không còn mã pairing hoặc tab Kết nối web. JavaFX luôn hiển thị ba tab Quầy dịch vụ / Trạm xe buýt / Trạm tàu điện. Quầy yêu cầu đọc thẻ và PIN trước khi hiện dịch vụ; hai trạm đọc ví/vé và xác nhận lượt đi không cần PIN. Mỗi tab sử dụng credential đúng vai trò, cùng hàng đợi và journal. Luồng trạm cần applet capability31 mới. Xem [hướng dẫn ba tab và trạm không PIN](docs/30-ba-tab-va-tram-khong-pin.md).


Xây dựng applet chạy trong JCIDE, ứng dụng desktop JavaFX tại quầy/trạm và website quản trị có backend/database trung tâm cho thẻ vé xe buýt và tàu điện. Giữ bốn giai đoạn Java Card: demo tối thiểu, nghiệp vụ, mã hóa dữ liệu và bảo mật giao dịch; bổ sung các mốc web W0..W3 gắn vào giai đoạn 2..4.

Repository hiện có applet protocol2/capability15, JavaFX phát hành/hồ sơ/ảnh/PIN/ví/vé, backend/MySQL intent và xác nhận, Angular chi tiết thẻ/giao dịch/báo cáo/đối chiếu/audit/CSV và quản trị tài khoản/thiết bị. Mốc1–6 đã có mã và kiểm thử tự động; nghiệm thu trực tiếp JCIDE/CAP, EEPROM/reset vẫn chờ. Xem [checklist trọn luồng27](docs/27-ve-luot-ve-thang-va-w2.md). AES/chữ ký và nhiều thẻ mô phỏng chưa triển khai.

Luồng phát hành hiện tại: **nhập hồ sơ/ảnh/PIN trên web → dịch vụ cục bộ ghi thẻ và xác nhận**. Trong IntelliJ **chỉ Run `vn.transport.desktop.ui.DesktopLauncher`**: JavaFX và cầu nối web tự khởi động cùng nhau. Website tự kết nối bridge; chọn reader và bấm Phát hành ngay từ web. PIN chỉ gửi đến127.0.0.1:8765, không qua backend/MySQL/journal. Xem [hướng dẫn23](docs/23-phat-hanh-truc-tiep-tren-web.md), [desktop thống nhất25](docs/25-desktop-thong-nhat.md) và [kết quả bridge24](docs/24-ket-qua-phat-hanh-web-va-pin.md).

Backend/Angular vẫn8080/4200, MySQL3306, schemaV8. V5 ảnh, V6 ví/nạp, V7 vé/trạng thái quản lý, V8 đối chiếu/audit. Applet vé mới protocol2/capability15; applet cũ3/7 vẫn đọc được nhưng thiếu nghiệp vụ mới. Dùng thẻ thử trống riêng cho bản mới; không cài lại thẻ gốc còn journal/UNKNOWN. Nạp/gia hạn ở quầy; qua trạm theo credential đúng tuyến; mọi PIN chỉ dùng cục bộ.

Ảnh tải lên web được xem trước khi chọn, hiển thị trong phiếu và trang chi tiết thẻ. Sau confirm ảnh, bản JPEG tối đa 2 KiB được lưu ở `card_photos` để xem lại; ảnh tạm vẫn xóa khỏi bảng tác nghiệp. Ảnh thay thế chỉ trở thành ảnh hiện tại sau khi xác nhận ghi thành công. Quyền xem ảnh theo phạm vi hồ sơ; AUDITOR không được xem ảnh. Ảnh cũ đã bị xóa trước V5 cần tải lại qua phiếu thay ảnh. Backend vẫn không nhận PIN.

[Nhiều thẻ mô phỏng và lưu trạng thái](docs/17-ke-hoach-quan-ly-nhieu-the-mo-phong.md) vẫn ở cuối G2, sau nghiệp vụ/W2 và trước mã hóa G3; chưa triển khai.

## Vé lượt, vé tháng và quản trị W2

Đã triển khai mốc4–6: JavaFX vé lượt/vé tháng, quầy/trạm theo vai trò, vé30 ngày và trả ví có xác nhận; web có giao dịch/báo cáo/đối chiếu/audit/CSV, tài khoản/thiết bị và trạng thái quản lý thẻ. Backend schemaV8; applet mới protocol2/capability15. Xem [checklist kiểm tra trọn luồng1–6](docs/27-ve-luot-ve-thang-va-w2.md). Các mô tả “chưa triển khai vé/W2” ở phần lịch sử bên dưới thuộc bản trước. Nghiệm thu JCIDE/CAP và mã hóa/chữ ký vẫn chưa hoàn tất.

## Phát hành thẻ và xem trên web

Run backend/Angular bằng IDE như trước. Desktop: Run `vn.transport.desktop.ui.DesktopLauncher` với JDK21, working directory trong checkout, giữ credential/journal hiện có và JCIDE đang chạy. Website → Danh sách thẻ → Chuẩn bị phát hành → chọn reader cục bộ → nhập hồ sơ/ảnh/PIN → Phát hành ngay từ web. Nếu mất phản hồi, giữ thẻ gốc và dùng Đối chiếu kết quả, không tạo phiếu mới. Xem [tài liệu23](docs/23-phat-hanh-truc-tiep-tren-web.md).

Không cài lại thẻ gốc đang chờ đối chiếu. Journal giữ tiến độ trong `.local/issuance-journal.sqlite`, không có PIN/password/profile bản rõ. Credential HTTP quầy ở `.local/terminal-credentials.properties` là file riêng tư, không đưa lên web hoặc repository.

## Chạy nền website và backend

Cách chạy chính: [Run/Debug bằng IDE và MySQL có sẵn cổng 3306](docs/14-chay-bang-ide-va-mysql-3306.md). Cấu hình kết nối DB, Run TransportBackendApplication; Angular bấm Run script `start` trong package.json. Schema `transport_admin` phải có trước; Flyway tự tạo/migrate bảng, giữ account đã có. Backend khởi tạo `admin` / `Admin@123456` nếu username chưa tồn tại. JavaFX Run `vn.transport.desktop.ui.DesktopLauncher` với working directory trong checkout.

Mở [website cục bộ](http://127.0.0.1:4200). Backend ở 8080; tài khoản mới mặc định `admin` / `Admin@123456` chỉ dành demo localhost. Nếu có BOOTSTRAP_ADMIN_USERNAME/PASSWORD override thì dùng giá trị bạn cấu hình; tài khoản có sẵn không bị đổi password/quyền. Có thể tắt initializer bằng BOOTSTRAP_ADMIN_ENABLED=false. PIN thẻ không phải password website.

[Stack script riêng 3307](docs/12-chay-backend-va-website.md) vẫn là lựa chọn thử nghiệm độc lập, không phải cách bắt buộc. Dữ liệu/password ở `.local/local-stack.json` thuộc instance 3307 cũ, không tự chuyển sang 3306. Xem [kết quả kiểm thử nền trên 3307](docs/13-ket-qua-nen-backend-va-website.md) và [OpenAPI hiện có](api/foundation.openapi.yaml). Chưa xác minh kết nối vào MySQL 3306 của người dùng.

## Kế hoạch website quản trị

Đọc [phạm vi chức năng, kiến trúc, database, API, đồng bộ và lộ trình W0..W3](docs/11-website-quan-tri-va-dong-bo.md). Website sẽ mở rộng danh sách thẻ, lịch sử, báo cáo, thiết bị, phiếu và audit. Nền đã khóa Spring Boot 3.5.16/JDK 21, Angular 21.2.26 với CLI/build 21.2.31, TypeScript 5.9.3, MySQL 9.1 cục bộ. JavaFX đã có journal phát hành; outbox tài chính vẫn là công việc G2/W1 tiếp theo.

Thẻ quyết định số dư/vé; backend quyết định registry và quyền quản trị. Database giữ snapshot có thời điểm, không phải số dư tức thời của thẻ. Web không đọc PC/SC, đặt số dư hoặc mở khóa PIN. MVP yêu cầu backend online trước thao tác ghi thẻ; mất mạng sau commit được xử lý bằng journal/outbox và đối chiếu.

## Chạy giai đoạn 1

Đọc [hướng dẫn build, nạp applet và chạy demo](docs/09-huong-dan-chay-giai-doan-1.md), [giao thức byte và APDU mẫu](protocol/examples/stage-1.md), [kết quả kiểm thử và phần còn chờ nghiệm thu](docs/10-ket-qua-giai-doan-1.md).

```powershell
$env:JAVACARD_KIT_ROOT = 'C:\JavaCardKit' # thay bằng vị trí kit của bạn
.\tools\build-applet.ps1
.\tools\test-applet.ps1
.\tools\desktop.ps1 test
# Sau khi nạp CAP, khởi động simulator và bật PC/SC reader trong JCIDE:
.\tools\desktop.ps1 probe
.\tools\desktop.ps1 run
```

Desktop dùng JDK 21, JavaFX 21.0.2 và Maven; applet dùng compiler/API/converter riêng của kit Java Card 2.2.1. PIN demo công khai `123456`, mã `DEMO000001`, tên `Nguyễn Văn An`. Hồ sơ chưa có AES; chỉ dùng dữ liệu giả.

## Phương án đã chọn

| Nội dung | Phương án |
| --- | --- |
| Môi trường thẻ | JCIDE trên Windows, chưa có thẻ thật |
| Ứng dụng máy tính | JavaFX |
| Kết nối | Java Smart Card I/O qua PC/SC ảo của JCIDE |
| Nguồn dữ liệu chính | Thẻ quyết định trạng thái nghiệp vụ; backend quản lý registry, quyền và lịch sử trung tâm |
| Lưu trữ máy tính | SQLite journal/outbox bắt buộc khi triển khai đồng bộ giai đoạn 2; G1 chưa dùng |
| Mật mã lưu trữ | AES với khóa dẫn xuất từ PIN; chốt bộ thuật toán sau thử nghiệm khả năng JCIDE |
| Mật mã khóa công khai | Chọn RSA hoặc ECC theo kết quả thử nghiệm, chỉ triển khai một phương án |
| Backend và website | Nền Java/Angular/MySQL đã chạy cục bộ; nghiệp vụ quản trị thẻ và đồng bộ chờ W1/W2 |

PC/SC ảo, phiên bản Java Card và khả năng mật mã phải được xác minh trên bản JCIDE thực tế trước khi khóa cấu hình phát triển.

## Đọc và thực hiện theo thứ tự

| Thứ tự | Tài liệu | Kết quả cần đạt |
| --- | --- | --- |
| 0 | [Chuẩn bị và chốt nghiệp vụ](docs/00-chuan-bi-va-nghiep-vu.md) | Chốt quy tắc, chạy thử kết nối và mật mã |
| 1 | [Kiến trúc dự án](docs/01-kien-truc.md) | Hiểu trách nhiệm từng phần và nơi lưu dữ liệu |
| 2 | [Giao thức và mô hình dữ liệu](docs/02-giao-thuc-va-du-lieu.md) | Có hợp đồng giao tiếp để hai phía triển khai đồng bộ |
| 3 | [Giai đoạn 1 làm demo tối thiểu](docs/03-giai-doan-1-demo.md) | JavaFX xác thực PIN và đọc hồ sơ từ JCIDE |
| 4 | [Giai đoạn 2 hoàn thiện nghiệp vụ](docs/04-giai-doan-2-nghiep-vu.md) | Toàn bộ hành trình sử dụng thẻ chạy được |
| 5 | [Giai đoạn 3 mã hóa dữ liệu](docs/05-giai-doan-3-ma-hoa.md) | Lưu hồ sơ mã hóa và đổi PIN an toàn |
| 6 | [Giai đoạn 4 bảo mật và hoàn thiện](docs/06-giai-doan-4-hoan-thien.md) | PIN và chữ ký cho từng nghiệp vụ, chống phát lại, xử lý gián đoạn |
| 7 | [Kiểm thử và nghiệm thu](docs/07-kiem-thu-va-nghiem-thu.md) | Có bằng chứng hoạt động và kịch bản bảo vệ |
| 8 | [Tiến độ và quyết định kỹ thuật](docs/08-tien-do-va-quyet-dinh.md) | Theo dõi việc cần làm và các điểm chưa chốt |
| Bổ sung trước G2 | [Website quản trị và đồng bộ](docs/11-website-quan-tri-va-dong-bo.md) | Chốt phạm vi web, dữ liệu, quyền, API và mốc W0..W3 |

## Cách làm việc

1. Hoàn thành điều kiện đầu vào của một giai đoạn rồi mới triển khai.
2. Làm applet và thử APDU trước, sau đó kết nối lớp nghiệp vụ và giao diện.
3. Mỗi tính năng có cả ca thành công và ca từ chối quan trọng.
4. Cuối giai đoạn, giữ một bản chạy được cùng hướng dẫn và bằng chứng kiểm thử.
5. Giai đoạn 1 và 2 dùng dữ liệu giả. Giai đoạn 4 là phần bắt buộc để đủ yêu cầu đề tài, không phải phần mở rộng tùy chọn.

Mốc tiếp theo: kiểm tra trọn luồng1–6 theo tài liệu27 trên JCIDE, bổ sung bằng chứng reset/EEPROM và nhiều thẻ/lưu trạng thái cuốiG2; sau đó mã hóaG3 và bảo mật giao dịchG4.
