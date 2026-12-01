# Kết quả triển khai giai đoạn 1 — 29/11/2026

**Trạng thái: đã triển khai mã nguồn; CHƯA ĐỦ BẰNG CHỨNG nghiệm thu JCIDE/PCSC.** Không đánh dấu giai đoạn 1 hoàn tất và chưa tạo tag `stage-1-demo`.

Cập nhật sau kết quả ban đầu: người dùng đã xác nhận kết nối JavaFX với simulator qua PC/SC, nhập PIN và hiển thị hồ sơ thành công. Ảnh trước thao tác kết nối cho thấy JAVACOS Virtual Contact Reader 0 và hai reader được tìm thấy; thành công PIN/hồ sơ là xác nhận qua trao đổi, chưa có log/ảnh kết quả chi tiết. Không còn coi NO_READER là blocker hiện tại và không suy ra các ca khóa/reset/gián đoạn đã đạt. Nền backend/web đã triển khai ở bước sau, xem tài liệu 12/13; chưa tích hợp dữ liệu G1 lên web và không thay đổi mức nghiệm thu G1.

## Kết quả đã chạy

| Kiểm tra | Kết quả thực tế | Bằng chứng/cách chạy lại |
| --- | --- | --- |
| Compile applet bằng compiler legacy, API 2.2.1; CAP conversion/verification | ĐẠT: 0 errors, 0 warnings | `tools/build-applet.ps1 -KitRoot C:/JavaCardKit`; CAP tại `card-applet/bin/vn/transport/card/javacard/card.cap` |
| Quy tắc applet trên harness | ĐẠT: 41 kiểm tra | `tools/test-applet.ps1`, dùng chính source TransportApplet với test doubles API |
| Desktop codec và CardClient | ĐẠT: 11 tests, 0 failures/errors/skipped | `tools/desktop.ps1 test`; XML/text trong `desktop-app/target/surefire-reports` |
| Đóng gói desktop và plugin khởi động | ĐẠT: Maven package; goal JavaFX chạy với skip để kiểm tra cấu hình/plugin | `desktop-app/target/desktop-app-1.0-SNAPSHOT.jar`; cửa sổ thực tế được kiểm tra riêng bằng UiSmoke |
| Khởi động JavaFX thực tế, nhánh không reader | ĐẠT: cửa sổ render, báo không reader, PIN rỗng/vô hiệu, event loop phản hồi | `tools/test-ui-no-reader.ps1`; ảnh `integration-tests/target/ui-no-reader.png` |
| Java console liệt kê PC/SC, lần chạy ban đầu | Lịch sử: danh sách rỗng, báo NO_READER; không phản ánh trạng thái sau khi người dùng thiết lập | `java -cp desktop-app/target/classes vn.transport.desktop.application.PcscProbe` |
| JavaFX kết nối/PIN/hồ sơ qua simulator | Người dùng xác nhận thành công sau cấu hình JCIDE | Chờ bổ sung ảnh/log phiên chạy và đối chiếu toàn bộ G1 |

Môi trường kiểm tra tự động ban đầu: Windows, JDK 21.0.6, Maven 3.9.11, JavaFX 21.0.2, JavaCardKit API/converter/verifier 2.2.1. File JCIDE: 2.0.1.70/ProductVersion 1.0.5.39. Sau đó ảnh người dùng cho thấy JAVACOS Virtual Contact Reader 0; chưa có log SELECT/PIN/hồ sơ hoặc cấu hình source JCIDE đầy đủ. Ghi lại môi trường thành công theo hướng dẫn `docs/09-huong-dan-chay-giai-doan-1.md`.

Harness kiểm tra SELECT không đi vào nghiệp vụ, PIN đúng/sai/khóa, PIN sai sau đúng, định dạng PIN, nhận dữ liệu thành từng phần, hủy quyền trên END_SESSION/deselect, header/CLA/INS/độ dài và tên UTF-8. Test doubles không mô phỏng EEPROM, APDU transport hoặc JCRE thật; thao tác deselect/select trong harness không thay thế bằng chứng reset thẻ.

Unit test desktop kiểm tra byte SELECT/READ_PROFILE, TLV hỏng/trùng/thiếu/lạ, UTF-8 lỗi và giới hạn byte, status không nhất quán; phản ánh SW sai PIN/khóa, xóa mảng PIN, không dựa cờ local để đọc, mất kết nối không gửi lại, SELECT lỗi đóng kết nối và END_SESSION.

## Ma trận nghiệm thu bắt buộc trên JCIDE

| Mã | Trạng thái JCIDE | Bằng chứng hiện có / phần còn cần |
| --- | --- | --- |
| G1-01 | Người dùng xác nhận luồng UI thành công; chờ hồ sơ nghiệm thu | Không còn NO_READER; cần log SELECT/GET_STATUS |
| G1-02 | CHƯA CHẠY | Harness từ chối trước PIN; cần APDU JCIDE |
| G1-03 | Người dùng xác nhận PIN và hiển thị hồ sơ thành công | Cần ghi tên/mã khớp applet và ảnh/log để đóng ca |
| G1-04 | CHƯA CHẠY | Harness khôi phục 5 lượt; cần OwnerPIN thật |
| G1-05 | CHƯA CHẠY | Harness khóa và từ chối PIN đúng; cần JCIDE |
| G1-06 | CHƯA CHẠY | Cần reset giữ EEPROM thật; không dùng cài lại |
| G1-07 | CHƯA CHẠY | Harness END_SESSION/deselect đạt; cần JCIDE |
| G1-08 | CHƯA CHẠY | Harness kiểm tra lỗi đạt; cần kết quả APDU thật |
| G1-09 | CHƯA CHẠY | Client giả lập lỗi/JavaFX không reader đạt; cần ngắt simulator khi đã kết nối |

## Việc còn lại để đóng mốc

1. Ghi lại cấu hình simulator/PCSC đã chạy thành công, source thực tế trong project JCIDE và cách khởi động lại.
2. Bổ sung SELECT/GET_STATUS từ APDU console và Java console, ảnh/log xác thực/đọc hồ sơ JavaFX.
3. Chạy toàn bộ G1-01..09, ghi phiên bản code/môi trường/trạng thái đầu/thao tác reset và log hoặc ảnh đã loại dữ liệu nhạy cảm theo mẫu `docs/07-kiem-thu-va-nghiem-thu.md`.
4. Đối chiếu các checklist nghiệm thu, giữ bản chạy được và mới tạo mốc `stage-1-demo`.

Ảnh/log trong `target` là sản phẩm build có thể tái tạo và bị `.gitignore` loại khỏi quản lý mã nguồn; cần lưu bản nghiệm thu thật vào nơi bàn giao khi hoàn tất.
