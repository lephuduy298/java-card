# Triển khai thẻ vé giao thông công cộng bằng Java Card

Xây dựng applet chạy trong JCIDE, ứng dụng desktop JavaFX tại quầy/trạm và website quản trị có backend/database trung tâm cho thẻ vé xe buýt và tàu điện. Giữ bốn giai đoạn Java Card: demo tối thiểu, nghiệp vụ, mã hóa dữ liệu và bảo mật giao dịch; bổ sung các mốc web W0..W3 gắn vào giai đoạn 2..4.

Repository hiện có applet protocol 2, JavaFX phát hành một lần, backend/MySQL nhận xác nhận và Angular danh sách/chi tiết thẻ. Luồng phát hành và phục hồi đã qua kiểm thử source harness + HTTP/MySQL/JavaFX/browser; người dùng xác nhận phát hành/đọc thẻ thành công nhưng chưa có đầy đủ bằng chứng nghiệm thu protocol 2 và phục hồi trên JCIDE. Luồng G1 trước đó đã được người dùng xác nhận, source G1 lưu ở `card-applet/legacy-stage-1`. Hồ sơ/ảnh/đổi PIN đã có mã mở rộng và kiểm thử tự động; ví/vé và giao dịch tài chính vẫn chưa triển khai.

Luồng phát hành hiện tại: **nhập hồ sơ/ảnh/PIN trên web → dịch vụ cục bộ ghi thẻ và xác nhận**. Trong IntelliJ **chỉ Run `vn.transport.desktop.ui.DesktopLauncher`**: JavaFX và cầu nối web tự khởi động cùng nhau. Mở tab Kết nối web, bấm Sao chép mã kết nối rồi dán vào web, chọn reader và bấm Phát hành ngay từ web. PIN chỉ gửi đến127.0.0.1:8765, không qua backend/MySQL/journal. Xem [hướng dẫn23](docs/23-phat-hanh-truc-tiep-tren-web.md), [desktop thống nhất25](docs/25-desktop-thong-nhat.md) và [kết quả bridge24](docs/24-ket-qua-phat-hanh-web-va-pin.md).

Backend/Angular vẫn8080/4200, MySQL3306, schemaV4; không thêm migration hoặc sửa applet ở đợt cầu nối này. Giữ JCIDE chạy bản maintenance hiện tại, không Debug/cài lại chỉ vì đổi giao diện. Luồng [web chuẩn bị → quầy JavaFX ghi](docs/21-phieu-tren-web-va-quay-javafx.md) vẫn giữ cho tương thích; đọc/sửa hồ sơ/ảnh và đổi PIN chưa chuyển qua bridge.

Ảnh chủ động tải lên web được giữ tạm để ghi thẻ, xóa khỏi bảng tác nghiệp sau confirm ảnh. Backend vẫn không nhận PIN.

[Nhiều thẻ mô phỏng và lưu trạng thái](docs/17-ke-hoach-quan-ly-nhieu-the-mo-phong.md) vẫn ở cuối G2, sau nghiệp vụ/W2 và trước mã hóa G3; chưa triển khai.

## Phát hành thẻ và xem trên web

Run backend/Angular bằng IDE như trước. Desktop: Run `vn.transport.desktop.ui.DesktopLauncher` với JDK21, working directory trong checkout, giữ credential/journal hiện có và JCIDE đang chạy. Website → Danh sách thẻ → Chuẩn bị phát hành → kết nối reader → nhập hồ sơ/ảnh/PIN → Phát hành ngay từ web. Nếu mất phản hồi, giữ thẻ gốc và dùng Đối chiếu kết quả, không tạo phiếu mới. Xem [tài liệu23](docs/23-phat-hanh-truc-tiep-tren-web.md).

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

Mốc tiếp theo: nghiệm thu phát hành web → cầu nối → JCIDE theo tài liệu23/24, sau đó ví/vé và W2; nhiều thẻ/lưu trạng thái ở tài liệu 17 thực hiện gần cuối G2, ngay trước G3. Tiếp tục bổ sung bằng chứng JCIDE trong từng mốc. Luồng phát hành mới là phần đầu của G2/W1, chưa phải G2 hoàn chỉnh.
