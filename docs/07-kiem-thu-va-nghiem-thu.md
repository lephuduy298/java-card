# Kiểm thử và nghiệm thu sản phẩm

Mỗi giai đoạn phải có kết quả chạy thực tế trên JCIDE, không đánh dấu hoàn thành chỉ vì đã có code hoặc giao diện. Các ca dưới đây là kế hoạch; trạng thái mặc định là chưa chạy.

Ngoại lệ trạng thái đã có bằng chứng: phần nền backend/Angular/MySQL có kết quả riêng tại [tài liệu 13](13-ket-qua-nen-backend-va-website.md): 12 backend tests và 4 browser tests đạt. Kết quả này chỉ xác nhận nền identity/session/CSRF/RBAC/migration/giao diện, không đánh dấu các ca nghiệp vụ thẻ hoặc toàn bộ WEB-01..10 đã đạt.

## Các mức kiểm thử

| Mức | Kiểm tra | Khi thực hiện |
| --- | --- | --- |
| Đơn vị desktop | Codec, số tiền, ngày, mã lỗi và kiểm tra biên nhận | Khi logic đó được viết hoặc thay đổi |
| APDU applet | Luật PIN, quyền và nghiệp vụ không qua giao diện | Mỗi chức năng mới |
| Tích hợp | Java console/CardClient đến JCIDE qua PC/SC | Trước khi gắn giao diện và sau thay đổi giao thức |
| Toàn luồng | Thao tác bằng JavaFX từ phát hành đến sử dụng | Cuối mỗi giai đoạn |
| Bảo mật | Sửa bản tin, sai khóa, phát lại và sai quyền | Khi thêm AES/chữ ký và trước bàn giao |
| Gián đoạn | Reset, deselect, mất phản hồi, abort transaction | Khi có cập nhật nhiều trường hoặc chuyển khóa |
| Backend/DB | RBAC/scope, migration, idempotency, snapshot và báo cáo | W0..W3 theo giai đoạn |
| Web toàn luồng | Thẻ → JavaFX → outbox → API → DB → website | Nghiệm thu G2 và hồi quy G3/G4 |

Không viết test chỉ kiểm tra tên hàm hoặc sao chép công thức triển khai. Ưu tiên biên dữ liệu, quy tắc nghiệp vụ, tính nhất quán và các đường lỗi có hậu quả.

## Dữ liệu và môi trường thử

Tạo các bộ thẻ giả: bình thường, học sinh/sinh viên, người cao tuổi; thẻ thiếu tiền; vé tháng còn hạn/hết hạn/sai tuyến; thẻ gần khóa PIN. Không dùng ảnh hay hồ sơ thật để thử giai đoạn chưa mã hóa.

Mỗi lần chạy ghi phiên bản code, JCIDE, Java Card mục tiêu, JDK desktop, JavaFX, trạng thái đầu và loại thao tác khôi phục môi trường. Kiểm thử khóa PIN không được cài lại applet giữa các lần rồi kết luận reset làm mất khóa.

Phân biệt ba thao tác:

1. Reset/deselect nhưng giữ bộ nhớ bền vững.
2. Dừng rồi mở lại simulator, tùy cấu hình có hoặc không khôi phục bộ nhớ.
3. Xóa/cài lại applet, tạo một vòng đời dữ liệu mới.

Chỉ dùng thao tác 1 để kiểm tra các cam kết còn số dư, còn số lần thử và hủy phiên sau reset. Thao tác 2 cần mô tả riêng theo hành vi JCIDE thực tế.

## Ma trận truy vết yêu cầu

| Yêu cầu đề tài | Giai đoạn hoàn tất | Bằng chứng nghiệm thu |
| --- | --- | --- |
| Xác thực PIN và khóa sau 5 lần sai | 1 | PIN đúng/sai, khóa, reset không mở khóa |
| PIN có thể đổi | 2, hoàn thiện 3 | PIN cũ thất bại, PIN mới đọc đúng dữ liệu sau chuyển khóa |
| Hồ sơ đủ trường và ảnh | 2 | Đọc/sửa, UTF-8, truyền ảnh theo phần, phân quyền trường |
| Thông tin mã hóa AES với khóa từ PIN | 3 | KDF, bản mã, toàn vẹn, đổi PIN và kiểm tra vùng lưu |
| Nạp tiền | 2, bảo mật ở 4 | Giới hạn tiền, commit và chữ ký/quyền quầy |
| Gia hạn vé tháng | 2, bảo mật ở 4 | Khoảng ngày, tuyến, PIN và chữ ký quầy |
| Đi lại xe buýt và tàu điện | 2, bảo mật ở 4 | Cước từng tuyến, ưu tiên, vé tháng và PIN/chữ ký trạm |
| Mỗi nghiệp vụ yêu cầu PIN và RSA/ECC | 4 | Không tái dùng quyền PIN, sai khóa/chữ ký bị từ chối |
| Phần mềm máy tính | 1 đến 4 | JavaFX giao tiếp applet qua PC/SC, không thay thẻ bằng dữ liệu giao diện |
| Website quản trị và registry | W0..W2, trong G2 mở rộng | Danh sách/chi tiết thẻ, phiếu, lịch sử, dashboard, tài khoản/thiết bị và audit |
| Đồng bộ và chứng cứ trung tâm | W1/W2 ở G2, W3 ở G3/G4 | Journal bền vững, không trùng, snapshot không rollback, server verify receipt |

## Danh sách ca kiểm thử tổng hợp

### PIN và hồ sơ

- [ ] PIN đúng, sai từng lần và lần khóa cuối.
- [ ] PIN đúng đặt lại số lượt; PIN đúng sau khi khóa vẫn không mở thẻ.
- [ ] PIN sai sau một lần đúng không kế thừa quyền của lần đúng.
- [ ] Dữ liệu PIN sai định dạng có hành vi đúng đặc tả, không phát sinh oracle miễn phí.
- [ ] Reset/END_SESSION/deselect hủy quyền xem và quyền giao dịch.
- [ ] Tên UTF-8 chạm giới hạn byte; ngày sinh sai; mã ưu tiên ngoài danh mục.
- [ ] Chủ thẻ không tự đổi đối tượng ưu tiên hoặc mã thẻ bất biến.
- [ ] Ảnh thiếu phần, vượt dung lượng, sai offset và khác phiên bản không làm hỏng ảnh cũ.

### Ví và vé

- [ ] Nạp 0, số tiền không hợp lệ, sát trần và vượt trần.
- [ ] Cộng tiền không tràn số; thiếu tiền không trừ âm.
- [ ] Cùng tuyến có đúng mức ưu tiên; miễn phí vẫn ghi lượt.
- [ ] Vé tháng ở ngày đầu, ngày cuối, trước hiệu lực và sau hết hạn.
- [ ] Vé còn hạn nhưng ngoài phạm vi tuyến không được dùng.
- [ ] Vé không hợp lệ không tự chuyển sang trừ ví khi chưa xác nhận.
- [ ] Gia hạn vé còn hạn và hết hạn theo đúng quy tắc đã chốt.
- [ ] Gửi lại giao dịch không cộng/trừ hoặc gia hạn lần hai.

### Mã hóa và đổi PIN

- [ ] Mã hóa/giải mã có vector kiểm tra cho bộ thuật toán đã chọn.
- [ ] Sửa ciphertext/tag/metadata hoặc ghép phần ảnh bị từ chối.
- [ ] Đổi PIN giữ đúng hồ sơ, ảnh, tiền, vé, counter và kết quả gần nhất.
- [ ] Ngắt trước và sau điểm commit chuyển khóa cho trạng thái nhất quán.
- [ ] Không có bản rõ song song trong vùng lưu nghiệp vụ.
- [ ] PIN, private key, khóa dẫn xuất và dump plaintext không xuất hiện trong log/SQLite/DB/CSV; trường quản trị có chủ đích chỉ lưu/xuất theo allowlist và quyền tài liệu 11.

### Chữ ký và giao dịch

- [ ] Thiết bị lạ, khóa sai, vai trò sai hoặc thẻ đích sai bị từ chối.
- [ ] Thay từng trường đã ký làm yêu cầu không còn hợp lệ.
- [ ] Challenge cũ, sai counter, request cũ sau reset bị từ chối.
- [ ] Cùng mã giao dịch nhưng khác payload bị từ chối.
- [ ] Envelope thiếu phần hoặc quá giới hạn không được thực thi.
- [ ] Sau mỗi giao dịch cần PIN mới; sửa payload sau PIN làm quyền hết hiệu lực.
- [ ] Lệnh nghiệp vụ trực tiếp không bỏ qua chữ ký ở bản cuối.
- [ ] Biên nhận giả hoặc bị sửa không được desktop xác nhận thành công.

### Mất phản hồi và phục hồi

- [ ] Trước commit: trạng thái cũ giữ nguyên.
- [ ] Sau commit nhưng trước trả phản hồi: truy vấn trả đúng kết quả đã lưu.
- [ ] Lỗi ký biên nhận sau commit không dẫn đến tự thực hiện lại giao dịch.
- [ ] Kết quả cũ bị thay thế: báo không còn lưu, không giả định chưa thực hiện.
- [ ] Desktop xử lý PENDING/UNKNOWN và không tự gửi lại với transactionId mới.

Nếu JCIDE không cho ngắt ở điểm ghi cụ thể, dùng điểm lỗi được kiểm soát trong bản thử và kiểm tra abort/khôi phục, sau đó loại bỏ các lệnh gây lỗi khỏi bản cuối. Ghi rõ mức bằng chứng; thử lỗi mô phỏng không tương đương kiểm định mất nguồn trên chip thật.

### Website, database và đồng bộ

Chạy WEB-01..WEB-10 trong [kế hoạch website](11-website-quan-tri-va-dong-bo.md) theo W0..W3. Chưa đánh dấu các ca này đã đạt. Bằng chứng cần có API trực tiếp sai quyền, sync trùng/khác digest, event về muộn, crash desktop trước/sau commit, restart giữ outbox, backend ngừng trước intent và trước ACK, phiếu chưa thực thi, snapshot có thời điểm và báo cáo đúng loại tiền/lượt. G2 chỉ có terminal báo cáo; G4 mới kiểm chứng chữ ký tại server.

Chạy migration/seed trên DB sạch, backup/restore trên DB thử, không dùng hồ sơ thật. Ghi phiên bản backend/frontend/schema API/migration, terminal identity, transactionId/eventId, counter và mức chứng cứ. Không dùng SQL sửa số dư để “khớp” rồi kết luận đồng bộ đạt. Không tuyên bố trạng thái LOST trên server là khóa OwnerPIN trên thẻ.

## Mẫu ghi nhận kết quả

```text
Mã ca kiểm thử:
Phiên bản và môi trường:
Trạng thái đầu:
Các bước thực hiện:
Kết quả mong đợi:
Kết quả thực tế:
Trạng thái: CHƯA CHẠY / ĐẠT / KHÔNG ĐẠT / CHƯA ĐỦ BẰNG CHỨNG
Bằng chứng: log đã che dữ liệu, ảnh màn hình hoặc file kết quả
Lỗi liên quan và cách chạy lại:
```

## Kịch bản bảo vệ khoảng 10 đến 15 phút

1. Giới thiệu applet, desktop và đầu đọc ảo; nêu phạm vi mô phỏng.
2. Phát hành thẻ giả và đọc hồ sơ sau PIN.
3. Sửa tên/ảnh, đổi PIN; chứng minh PIN mới đọc đúng dữ liệu.
4. Quầy nạp 100.000 đồng bằng PIN và yêu cầu có chữ ký.
5. Đi xe buýt B01 rồi tàu điện M01; đối chiếu số dư theo đối tượng.
6. Gia hạn vé tháng, qua tuyến hợp lệ không trừ ví.
7. Thử vai trò trạm nạp tiền, sửa chữ ký và phát lại yêu cầu; thẻ từ chối.
8. Mô phỏng mất phản hồi sau commit; tra cứu kết quả và chứng minh không trừ lần hai.
9. Dùng thẻ thử riêng để nhập sai PIN 5 lần và chứng minh khóa sau reset.
10. Mở website: danh sách thẻ/chi tiết, tiền nạp và cước tách riêng, số dư/vé quan sát có thời điểm, audit và quyền người xem.
11. Tắt backend sau một commit có kiểm soát, cho thấy outbox còn qua restart; bật lại, gửi lại HTTP và chứng minh DB/báo cáo không nhân đôi. Dùng kịch bản rút gọn hoặc video dự phòng nếu vượt 15 phút.

Chuẩn bị thẻ/ảnh chụp trạng thái mô phỏng riêng cho ca khóa PIN; không dùng chính thẻ cần cho toàn bộ demo rồi làm mất khả năng thao tác tiếp.

## Hồ sơ bàn giao cuối

- [ ] Mã nguồn, cấu hình mẫu và cách build từng chương trình.
- [ ] Phiên bản JCIDE/JDK/JavaFX, hướng dẫn PC/SC và thứ tự khởi động.
- [ ] Script/công cụ phát hành với dữ liệu giả và cách tạo khóa demo.
- [ ] Đặc tả APDU, dữ liệu, thuật toán, quyền và giả định bảo mật.
- [ ] Kết quả kiểm thử, lỗi còn lại và giới hạn mô phỏng.
- [ ] Ứng dụng desktop chạy được, video và kịch bản bảo vệ.
- [ ] Không có PIN thật, khóa riêng thật hay hồ sơ cá nhân thật trong repository.
- [ ] Backend/web, DB migration/seed, OpenAPI, SQLite journal/outbox, cấu hình mẫu và thứ tự khởi động đầy đủ.
- [ ] Báo cáo WEB-01..10, quyền quản trị, bảo vệ DB/backup, giới hạn đồng bộ và mức xác minh chứng cứ.
