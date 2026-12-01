# Kế hoạch cuối G2: nhiều thẻ mô phỏng và lưu trạng thái

Ngày lập/cập nhật: 01/12/2026. Theo điều chỉnh của người dùng, mốc này thực hiện cuối G2, sau hồ sơ/ảnh/đổi PIN, ví/vé và W2, ngay trước mã hóa G3. Không triển khai ngay. Bước tiếp theo theo lộ trình cũ ở [tài liệu 18](18-ke-hoach-ho-so-anh-va-doi-pin.md). Tài liệu này là kế hoạch, chưa phải chức năng đã triển khai.

## Hiện trạng và mục tiêu

Người dùng đã xác nhận phát hành và đọc hồ sơ qua JavaFX thành công, sau đó phát hành/đọc một thẻ khác thành công. Khi mở lại JCIDE/Debug, thẻ đang kết nối trả `02 00 05 03 9000`: protocol 2, chưa phát hành. Điều này chưa xác định chính xác thao tác đã làm mất trạng thái. Chưa có bằng chứng lưu/khôi phục thẻ qua lần đóng JCIDE hoặc nghiệm thu đầy đủ lỗi gián đoạn.

Phát hành ghi vào thẻ trống đang kết nối, không tạo thẻ mới trong JCIDE. Một thẻ đã phát hành phải tiếp tục từ chối INITIALIZE. Số 0/1 của reader không phải số thứ tự thẻ; chọn bản ghi trên website không thay thẻ trong đầu đọc.

Mục tiêu của mốc này:

- Tạo nhiều thẻ mô phỏng trống, mỗi thẻ có trạng thái độc lập.
- Chọn thẻ đưa vào đầu đọc mô phỏng, phát hành bằng luồng hiện có, đổi sang thẻ khác rồi đọc lại đúng thẻ cũ.
- Đóng/mở ứng dụng vẫn giữ định danh, hồ sơ, PIN và số lần thử PIN; phiên xác thực phải bị xóa.
- Phân biệt rõ môi trường mô phỏng lưu trên máy và JCIDE/PCSC; tiếp tục chạy bằng nút Run trong IntelliJ.
- Giữ registry MySQL, API phát hành, quy tắc journal và quyền website hiện có.

## Quyết định kiến trúc và phần cần khảo sát

Giữ `PcscTransport` cho JCIDE. Bổ sung một triển khai `CardTransport` cho môi trường nhiều thẻ mô phỏng nếu phép thử kỹ thuật đạt. `CardClient` và `IssuanceService` tiếp tục gửi APDU qua cùng hợp đồng; giao diện không trực tiếp sửa hồ sơ/PIN bên trong thẻ.

Ưu tiên khảo sát runtime Java Card chạy nguồn applet hiện có, hỗ trợ lưu/khôi phục trạng thái. jCardSim là ứng viên cần kiểm chứng, chưa được chọn phiên bản hoặc thêm dependency. Không mặc định mọi bản jCardSim hỗ trợ persistence. Không viết bản giả trả GET_STATUS/READ_PROFILE theo dữ liệu DB để thay cho applet.

```text
JavaFX → CardClient → CardTransport
                       ├─ PcscTransport → JCIDE → TransportApplet
                       └─ transport mới → runtime mô phỏng → TransportApplet
                                               └─ kho trạng thái từng thẻ trên máy
JavaFX → IssuanceService → backend Java → MySQL ← Angular
```

Thông tin kỹ thuật tham khảo:

- [JavaCardOS trả lời về trạng thái JCIDE](https://javacardos.com/javacardforum/viewtopic.php?t=551): giữ khi phiên còn chạy, Terminate rồi khởi động lại sẽ xóa. Trả lời từ 2016; cần ghi phiên bản JCIDE thực tế trước khi kết luận khả năng của bản đang dùng.
- [Mã nguồn Simulator của jCardSim](https://github.com/licel/jcardsim/blob/master/src/main/java/com/licel/jcardsim/base/Simulator.java): có runtime riêng cho các simulator độc lập. Điều đó chưa chứng minh lưu trạng thái qua lần đóng tiến trình.

Nếu chưa tìm được runtime đáp ứng lưu OwnerPIN, transient và commit đúng yêu cầu, dừng phần giao diện phụ thuộc và ghi kết quả khảo sát/phương án thay thế. Không giảm yêu cầu thành ghi lại INITIALIZE kèm PIN để tái tạo thẻ, không thêm lệnh export PIN hoặc factory reset vào applet thật.

## Các bước triển khai

| Bước | Công việc và sản phẩm | Điều kiện chuyển bước | Ước lượng |
| --- | --- | --- | --- |
| M1 — thử nền tảng | Ghi phiên bản JCIDE; thử khả năng lưu nếu có tài liệu; dựng runtime ứng viên chạy nguồn TransportApplet, hai thẻ độc lập và lưu/khôi phục | Đóng hẳn tiến trình rồi mở lại giữ identity/profile/PIN/tries; không giữ quyền xác thực; ghi rõ giới hạn transaction | 1–2 ngày |
| M2 — kho thẻ và transport | Catalog local, tạo thẻ trống, gắn/tháo, lưu bền vững từng thẻ, khóa truy cập đồng thời, kiểm tra phiên bản | Thẻ A/B không lẫn dữ liệu; lỗi lưu không trả thành công; không tự tạo thẻ trống khi file hỏng | 2–3 ngày |
| M3 — giao diện JavaFX | Chọn môi trường, tab quản lý thẻ mô phỏng, tạo/chọn/gắn/tháo, trạng thái lưu, cải thiện nút phát hành/đọc | Dùng hoàn toàn bằng IDE và giao diện; chỉ một thẻ gắn tại một thời điểm | 1–2 ngày |
| M4 — tích hợp phát hành và phục hồi | Dùng nguyên API reserve/initialize/readback/confirm, ràng buộc journal với môi trường/thẻ local, kiểm tra nhầm thẻ trước PIN | Phát hành A/B lên cùng backend; phục hồi đúng phiếu; không gửi lại INITIALIZE sau WRITE_STARTED | 1–2 ngày |
| M5 — nghiệm thu và tài liệu | Kiểm thử nhiều thẻ, restart/crash, journal, hồi quy PCSC; hướng dẫn IDE và dữ liệu demo | Đạt các ca bắt buộc bên dưới và lưu bằng chứng; cập nhật giới hạn còn lại | 1–2 ngày |

Tổng sơ bộ 6–11 ngày làm việc tập trung, ước lượng lại sau M1; là phạm vi tăng thêm so với lộ trình cũ. Chưa cam kết thư viện hoặc cơ chế lưu trước phép thử. Nghiệp vụ ví/vé được triển khai trước mốc này trên JCIDE hiện tại; khi bắt đầu M1 phải mở rộng phép thử và persistence cho toàn bộ trạng thái G2 đã có, gồm ví/vé, counter và kết quả giao dịch, ngoài hồ sơ/PIN.

## Chức năng JavaFX đề xuất

1. **Chọn môi trường:** JCIDE/PCSC hoặc bộ thẻ mô phỏng cục bộ. Mỗi môi trường có hướng dẫn và trạng thái rõ ràng.
2. **Danh sách thẻ mô phỏng:** tên gợi nhớ, localCardId, trạng thái chưa phát hành/đã phát hành/khóa PIN/không đọc được, lần lưu gần nhất. Mã thẻ nghiệp vụ lấy sau khi phát hành; không dùng tên gợi nhớ làm định danh bảo mật.
3. **Tạo thẻ trống:** tạo một bộ nhớ thẻ độc lập, chưa có PIN/hồ sơ, không tạo bản ghi trên backend cho đến khi phát hành.
4. **Gắn/tháo thẻ:** một thẻ tại một thời điểm; muốn gắn B phải kết thúc phiên A và xóa PIN/hồ sơ khỏi màn hình. Chặn chuyển khi đang xử lý APDU hoặc chưa hoàn thành lưu bền vững.
5. **Phát hành:** tiếp tục dùng tab hiện có. Thẻ ACTIVE không được phát hành lại; thông báo yêu cầu tháo thẻ hiện tại và gắn thẻ trống.
6. **Đọc và xác thực:** nút bật theo lifecycle thật của applet; hiển thị rõ lý do bị khóa và xóa thông báo “Đang xử lý” khi tác vụ hoàn tất.
7. **Phục hồi:** giữ nút đối chiếu phiếu; chọn đúng thẻ không tự xác thực, không tự ghi lại INITIALIZE.

MVP không có nhân bản thẻ đã phát hành, xóa thẻ hoặc nhập snapshot tùy ý. Sao chép/khôi phục bản cũ có thể nhân đôi định danh hoặc lùi bộ đếm; cần thiết kế riêng trước khi bổ sung, nhất là khi có ví/vé.

## Dữ liệu và tính bền vững

- Dự kiến đặt catalog/trạng thái dưới `.local/simulator-cards/`, tách khỏi MySQL và `.local/issuance-journal.sqlite`. Chốt định dạng/schema sau M1.
- `localCardId` là UUID quản lý file trên máy; `cardHandle`, `cardCode`, `issuanceId` vẫn do backend cấp khi phát hành. Không dùng localCardId để thay kiểm tra GET_IDENTITY.
- Catalog chỉ giữ metadata kỹ thuật, tên gợi nhớ và liên kết file; không sao PIN, khóa hoặc toàn bộ bộ nhớ thẻ vào backend, log hay journal.
- Snapshot runtime có thể chứa dữ liệu nhạy cảm của thẻ, bao gồm trạng thái nội bộ OwnerPIN. Phải hạn chế quyền truy cập file, loại khỏi repository, không quảng bá như bảo vệ phần cứng; chỉ dùng dữ liệu giả trong mốc này.
- Các thay đổi bền vững, kể cả giảm tries sau PIN sai, phải được lưu trước khi trả phản hồi APDU cho ứng dụng. Không chỉ lưu lúc đóng cửa sổ.
- Thiết kế ghi nguyên tử/checksum/schema version, khóa một tiến trình sở hữu kho và cách phát hiện crash. Nếu không xác định được commit, báo kết quả chưa rõ và giữ journal; không trả thành công giả hoặc tự khởi tạo thẻ trống.
- Sau mở lại, reset/deselect phải xóa quyền xác thực và vùng transient đúng ngữ nghĩa runtime. PIN_BLOCKED và số tries còn lại phải tồn tại.
- Không phục hồi thẻ bị mất bằng cách lấy hồ sơ trên website và ghi lại cùng định danh. Thẻ JCIDE đã mất trạng thái không tự trở thành thẻ của môi trường mới.

Journal hiện chỉ có một phiếu chờ trên máy. MVP giữ giới hạn này: không bắt đầu phiếu khác khi chưa xử lý phiếu chờ; cho phép chọn thẻ gốc để đối chiếu khi không có tác vụ đang chạy. Bổ sung binding môi trường/localCardId khi có thể, có quy tắc đọc journal cũ và vẫn kiểm tra handle + issuanceId từ applet trước PIN. Không gán lại phiếu WRITE_STARTED cho một thẻ trống mới.

## Backend và Angular

Không cần tạo database mới hoặc đổi MySQL 3306. Registry tiếp tục chứa nhiều thẻ và Angular tra cứu như hiện có. Bộ chọn thẻ gắn vào đầu đọc nằm ở JavaFX; danh sách trên web không điều khiển bộ nhớ simulator.

MVP không thêm trạng thái “đang cắm thẻ” trên web vì backend chưa có kênh xác nhận sự hiện diện. Bản ghi CONFIRMED của thẻ JCIDE cũ vẫn là lịch sử phát hành, không chứng minh thẻ đó còn tồn tại. Không xóa bản ghi cũ khi mất trạng thái local. Quy trình báo mất/hủy/cấp thay thế thuộc W2, chưa nằm trong mốc này.

## Ca nghiệm thu bắt buộc

| Mã | Ca thử | Kết quả mong đợi |
| --- | --- | --- |
| M-01 | Tạo thẻ A, phát hành, xác thực và đọc | Hồ sơ/định danh khớp phiếu; backend có đúng một bản ghi CONFIRMED |
| M-02 | Bấm phát hành lại khi A đang ACTIVE | Từ chối, dữ liệu A không đổi, không tạo phiếu dư |
| M-03 | Tháo A, tạo/gắn B, phát hành B | Định danh khác A; hai hồ sơ độc lập |
| M-04 | Gắn lại A sau khi đọc B | Xóa hiển thị/quyền của B; yêu cầu PIN A và đọc đúng A |
| M-05 | Đóng hẳn rồi Run lại desktop/runtime | A/B giữ identity/profile/PIN; không gửi INITIALIZE để phục hồi; không tự tạo bản ghi mới |
| M-06 | PIN sai một lần rồi đóng/mở | Tries không hồi về 5; PIN của B không được dùng để xác thực A |
| M-07 | Khóa PIN bằng đủ số lần sai rồi mở lại | Trạng thái khóa vẫn còn; tạo thẻ khác không mở khóa thẻ cũ |
| M-08 | Ngắt tiến trình tại ranh giới ghi/ACK | Snapshot cũ hoặc mới nhất quán; journal giữ kết quả chưa rõ, không ghi lại INITIALIZE |
| M-09 | Đối chiếu với thẻ khác hoặc thẻ trống | Không gửi PIN nhầm, không xác nhận sai, không xóa phiếu chờ |
| M-10 | Kho hỏng, phiên bản lạ, hai tiến trình mở cùng kho | Báo lỗi/chặn ghi có giải thích; không silently tạo thẻ mới hoặc ghi đè |
| M-11 | Dùng JCIDE/PCSC như trước | SELECT/status/PIN/read/issuance còn hoạt động; không nhầm thành kho thẻ local |
| M-12 | Lưu/mở lại thẻ đã có nghiệp vụ G2 | Giữ hồ sơ/ảnh/PIN, số dư, vé/hạn vé, counter và kết quả gần nhất; không lùi số dư/counter hoặc làm lại giao dịch đã commit |

Source harness hiện có không chứng minh M-05..M-10. Phải chạy với runtime thực đã chọn, bao gồm mở tiến trình mới và các điểm dừng gây lỗi có kiểm soát; tách kết quả khỏi nghiệm thu JCIDE.

## Chuẩn bị và thứ tự sau mốc này

Người dùng chưa cần cài thêm thư viện hoặc tạo DB. Khi bắt đầu M1, ghi phiên bản JCIDE/kit, source project đang chạy và khả năng Run JDK 21 trong IntelliJ; dependency sẽ được khóa sau phép thử. Giữ credential quầy, journal và cấu hình MySQL hiện có; không đưa PIN/password vào tài liệu. Chuẩn bị tối thiểu hai bộ hồ sơ giả và ghi riêng mã thẻ để đối chiếu.

Thứ tự cập nhật: hồ sơ/ảnh và đổi PIN → ví/nạp tiền/vé lượt → vé tháng/liên tuyến → W2 quản trị/đối chiếu → M1 → M2 → M3 → M4 → M5 → mã hóa G3 → bảo mật G4/W3. Giữ thử khả năng mật mã sớm theo lộ trình gốc. Mốc nhiều thẻ không thay thế AES, chữ ký hoặc nghiệm thu applet trên JCIDE.
