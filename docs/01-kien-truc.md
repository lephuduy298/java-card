# Kiến trúc ứng dụng thẻ vé giao thông

Bốn thành phần là applet Java Card, desktop JavaFX, backend API và website quản trị. Hiện đã có luồng phát hành: applet protocol 2 lưu hồ sơ/PIN một lần, JavaFX journal + đọc lại, backend registry và Angular danh sách/chi tiết thẻ. Hồ sơ/ảnh/đổi PIN có receipt/revision trên applet và journal dùng chung. SchemaV4 hỗ trợ web chuẩn bị hồ sơ/ảnh. Luồng phát hành mới nhận cả PIN ở browser và ghi qua cầu nối cục bộ; PIN không qua backend, xem [tài liệu23](23-phat-hanh-truc-tiep-tren-web.md). Ảnh trong phiếu được giữ tạm trên backend và xóa nội dung khỏi bảng tác nghiệp sau confirm ảnh; không tự upload ảnh đọc từ thẻ. Lịch sử tiền/vé và outbox tài chính chưa triển khai. Thiết kế đích ở [tài liệu 11](11-website-quan-tri-va-dong-bo.md); cách chạy mới ở [tài liệu 15](15-phat-hanh-the-va-xem-tren-web.md).

## Luồng kết nối

```mermaid
flowchart TD
    UI[Giao diện JavaFX] --> APP[Dịch vụ nghiệp vụ desktop]
    APP --> CLIENT[CardClient và bộ mã hóa APDU]
    CLIENT --> TRANS[PcscTransport]
    TRANS --> READER[Đầu đọc ảo JCIDE]
    READER --> ROUTER[TransportApplet và bộ điều phối]
    ROUTER --> AUTH[PIN và kiểm tra quyền]
    AUTH --> DOMAIN[Hồ sơ Ví Vé Giao dịch]
    DOMAIN --> STORE[Bộ nhớ bền vững và mật mã]
    APP --> HISTORY[SQLite journal và outbox]
    APP --> API[Backend REST API]
    WEB[Website quản trị] --> API
    WEB --> BRIDGE[Cầu nối loopback LocalCardBridge]
    BRIDGE --> APP
    API --> DB[(MySQL trung tâm)]
```

PC/SC là đường kết nối mục tiêu, cần qua phép thử trong bước chuẩn bị. JavaFX không tự cung cấp chức năng smart card; việc đó thuộc Java Smart Card I/O.

## Cấu trúc dự kiến khi có mã nguồn

```text
public_transport_card/
  README.md
  docs/
  protocol/
    examples/
  card-applet/
    src/main/java/.../card/
      TransportApplet.java
      command/
      security/
      profile/
      wallet/
      ticket/
      storage/
  desktop-app/
    src/main/java/.../desktop/
      ui/
      application/
      card/client/
      card/codec/
      card/transport/
      security/
      persistence/
      model/
    src/main/resources/
  integration-tests/
  backend/                 # identity, security, system, issuance; Flyway V1/V2
  admin-web/               # Angular: login, overview, users chỉ đọc, roadmap và E2E
  api/                     # OpenAPI foundation và issuance; tiền/vé vẫn là thiết kế
  infra/                   # cấu hình môi trường mẫu
  tools/
    provisioning/
    demo/
```

Chỉ tạo lớp/module khi triển khai. Applet dùng toolchain Java Card riêng, desktop dùng Maven/JDK 21. Nền backend/web hiện dùng Spring Boot 3.5.16/JDK 21, Angular 21.2.26 (CLI/build 21.2.31), Node 22.16, TypeScript 5.9.3 và MySQL 9.1. Chi tiết phiên bản/giới hạn ở tài liệu 12. Backend dùng JDBC và Flyway cho nền identity; không mở API nghiệp vụ chưa triển khai. Không ép applet dùng compiler Java SE hiện đại.

## Trách nhiệm phía desktop

| Thành phần | Trách nhiệm | Không nên làm |
| --- | --- | --- |
| ui | Nhận thao tác, nhập PIN, hiển thị dữ liệu và lỗi | Tự ghép byte APDU hoặc tự cập nhật số dư |
| application | Điều phối quy trình hồ sơ, nạp tiền, đi lại | Truy cập trực tiếp bộ nhớ mô phỏng |
| CardClient | Cung cấp verifyPin, readProfile, topUp và các thao tác khác | Phụ thuộc JavaFX |
| codec | Encode/decode trường dữ liệu, TLV và mã lỗi | Quyết định quyền hoặc cước |
| CardTransport | Kết nối, SELECT, transmit, disconnect | Tự gửi lại lệnh thay đổi dữ liệu khi timeout |
| security | Khóa thiết bị, ký yêu cầu, kiểm tra chứng thực và biên nhận thẻ | Giữ khóa riêng của thẻ |
| persistence | SQLite journal/outbox bền vững và lịch sử đã lọc trường | Là nguồn quyết định số dư hoặc lưu PIN |
| api / sync | Xác thực HTTP, gửi sự kiện idempotent, nhận ACK, xử lý conflict | Retry APDU tài chính hoặc coi HTTP 200 là thẻ thành công |

CardTransport hiện chỉ có PcscTransport trong luồng chạy chính. Cuối G2, sau nghiệp vụ/W2 và trước G3, sẽ khảo sát thêm runtime và transport cho nhiều thẻ mô phỏng có lưu trạng thái; giữ PC/SC cho JCIDE. jCardSim là ứng viên chưa chốt, phải vượt phép thử lưu/khôi phục PIN/tries và chạy đúng applet trước khi tích hợp. Thiết kế, ranh giới dữ liệu và tiêu chí ở [kế hoạch 17](17-ke-hoach-quan-ly-nhieu-the-mo-phong.md). Transport giả hiện có chỉ phục vụ kiểm thử, không thay nghiệm thu runtime.

Gửi APDU trên một hàng đợi nền, không chặn luồng JavaFX và không gửi hai nghiệp vụ đồng thời vào cùng thẻ. Khi mất kết nối, chuyển giao diện về trạng thái cần kết nối/xác thực lại. Timeout giao dịch là trạng thái chưa rõ kết quả, không mặc định thất bại.

## Trách nhiệm phía applet

| Thành phần | Trách nhiệm |
| --- | --- |
| TransportApplet | Lifecycle, nhận APDU, điều phối, chuyển lỗi thành status word |
| command | Kiểm tra cấu trúc và độ dài trước khi đọc buffer |
| security | OwnerPIN, xác thực một lần, challenge, quyền thiết bị và thuật toán |
| profile | Quyền sửa trường dữ liệu, hồ sơ và ảnh |
| wallet | Giới hạn số tiền, cộng/trừ có kiểm tra tràn |
| ticket | Hiệu lực, tuyến, loại vé và bảng cước nhỏ |
| storage | Vùng dữ liệu, giao dịch nguyên tử, vùng staging và kết quả gần nhất |

Giữ applet gọn: cấp phát trước bộ đệm và đối tượng mật mã cần dùng; tránh tạo đối tượng mỗi APDU. Không dùng JavaFX, JDBC, JSON framework hoặc DTO Java SE trong applet. Chỉ chia sẻ hằng số giao thức nếu mã nguồn đó tương thích compiler Java Card; đặc tả byte là hợp đồng chính.

## Nguồn dữ liệu chính

| Dữ liệu | Nơi quyết định |
| --- | --- |
| Hồ sơ, ảnh, loại vé, hạn sử dụng | Thẻ |
| Số dư, bộ đếm giao dịch, kết quả commit | Thẻ |
| PIN và số lần thử | Thẻ |
| Khóa riêng của thẻ | Thẻ |
| Quyền và khóa công khai thiết bị | Thẻ, được cấp khi phát hành |
| Bảng giá nhỏ của bản demo | Thẻ; desktop chỉ có bản hiển thị |
| Danh mục tên tuyến, trạm và phiên bản cấu hình | Backend quản lý; desktop dùng bản tương thích với cấu hình đã cấp vào thẻ |
| Khóa riêng quầy/trạm | Kho khóa desktop, tách danh tính và vai trò |
| Lịch sử dài hạn | Backend/MySQL; desktop giữ journal/outbox để phục hồi |
| Danh sách thẻ, tài khoản, thiết bị, trạng thái quản lý | Backend; tách khỏi khóa PIN/lifecycle thực trên thẻ |
| Số dư/vé trên website | Snapshot từ thẻ có counter/version/thời điểm, không có quyền sửa tay |

Website không tự gửi APDU hoặc đọc private key. Form phát hành nhận PIN và chuyển trực tiếp tới LocalCardBridge trên máy đó; backend không nhận PIN. Dịch vụ cục bộ nằm trong cùng ứng dụng DesktopLauncher, dùng chung CardClient/CardTaskQueue và journal với JavaFX; hàng đợi khóa cả workflow, xem [tài liệu23](23-phat-hanh-truc-tiep-tren-web.md). Backend không có distributed transaction với thẻ: intent → journal → APDU → outbox → ACK là các bước tách biệt. MVP yêu cầu online trước thao tác ghi; lỗi sau commit giữ kết quả chờ đồng bộ. Một UNKNOWN chưa đối chiếu chặn nghiệp vụ ghi tiếp theo trên cùng thẻ. Giai đoạn 2 sự kiện là terminal báo cáo; giai đoạn 4 backend tự verify biên nhận bằng khóa đã pin qua phát hành tin cậy.

Website sửa registry trực tiếp theo quyền; sửa dữ liệu nghiệp vụ tạo phiếu chờ quầy thực hiện khi có thẻ/PIN. Bảng giá trên web chỉ đọc phiên bản demo trong MVP, thay đổi phải có luồng phân phối/xác nhận riêng sau MVP. Snapshot nhận về muộn không được làm giảm counter/version đã ghi nhận. Chi tiết schema, API và phân quyền ở tài liệu 11.

Mã thẻ nghiệp vụ thuộc hồ sơ mã hóa. Nếu giao thức cần định danh trước PIN, dùng cardHandle ngẫu nhiên riêng, không công khai tên, ngày sinh hoặc mã thẻ nghiệp vụ. Public key và metadata kỹ thuật cần thiết cho xác thực không được coi là hồ sơ cá nhân để hiển thị tự do.

## Ranh giới bảo mật

Máy tính và JCIDE cùng chạy trên một máy trong demo. Việc tách khóa chủ thể mô phỏng được phân quyền ở cấp giao thức, không chứng minh chống lại người kiểm soát toàn bộ máy tính.

Backend và browser là ranh giới tin cậy bổ sung: kiểm tra RBAC/scope ở API, session web và credential desktop tách biệt, giới hạn trường đồng bộ. MySQL có dữ liệu quản trị và bản sao hồ sơ tối thiểu có chủ đích; AES trên thẻ không tự bảo vệ DB/backup. Không lưu PIN/hash PIN hoặc private key lên server. Báo mất ở backend chỉ ngăn cấp intent mới cho terminal tuân thủ, không khóa vật lý tức thời.

Mã hóa lưu trữ bảo vệ dữ liệu nằm trong bộ nhớ; chữ ký bảo vệ nguồn gốc và nội dung yêu cầu. Hai cơ chế này không tự bảo mật PIN trong APDU. Bản demo cơ sở giả định đường PC/SC cục bộ được tin cậy; nếu cần chống nghe lén đường truyền, bổ sung thiết kế kênh bảo mật trước khi tuyên bố đạt yêu cầu đó.

Thời gian được ký chứng minh thiết bị đã cung cấp thời gian đó, không chứng minh đồng hồ thiết bị chính xác. Nguồn thời gian của quầy/trạm nằm trong phạm vi tin cậy của đồ án.

## Cập nhật nguyên tử

Số dư, bộ đếm và kết quả giao dịch nhỏ được commit cùng nhau trong transaction sau khi xác thực đầy đủ. Không đặt toàn bộ ảnh trong transaction lớn. Hồ sơ và ảnh dùng vùng staging; chỉ chuyển con trỏ phiên bản sau khi dữ liệu mới hoàn chỉnh.

Các buffer tạm và cờ phiên dùng vùng transient phù hợp; khóa tạm được clear khi kết thúc phiên. Thiết kế phải kiểm tra riêng hành vi reset, deselect và cài lại applet.

Oracle mô tả transient và commit buffer trong [JCSystem](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacard/framework/JCSystem.html). API thực tế vẫn theo phiên bản JCIDE đã chốt.
