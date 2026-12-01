# Kết quả chuyển chuẩn bị phiếu lên web, ghi thẻ tại quầy

Ngày01/12/2026. Đã chuyển giao diện theo đề xuất được người dùng yêu cầu: website nhập hồ sơ/chọn ảnh; JavaFX nhận phiếu, ghi thẻ, đọc lại và đổi PIN cục bộ. Hướng dẫn hiện tại ở [tài liệu21](21-phieu-tren-web-va-quay-javafx.md).

## Thay đổi chính

- FlywayV4: terminal của phiếu phát hành có thể chưa được gán; source WEB/TERMINAL, digest ảnh và ID nghiệp vụ ảnh ban đầu. Hai bảng payload ảnh tạm có FK đến phiếu.
- Web chuẩn bị phát hành có ảnh tùy chọn, tạo phiếu sửa hồ sơ/thay ảnh, giữ payload/mã request cho retry trong bộ nhớ trang. Không có ô PIN.
- Backend kiểm tra tên/ngày sinh/ưu tiên/định dạng ảnh; chuẩn bị JPEG nhỏ tối đa2KiB, giới hạn nguồn2MB/4 triệu điểm ảnh. Phiếu bất biến/idempotent gồm digest ảnh; cùng nhân viên nhận và khóa vào terminal đầu tiên.
- JavaFX không còn ô sửa hồ sơ hoặc nút chọn ảnh. Quầy tải danh sách/UUID, xem nội dung và ghi đúng dữ liệu từ backend. Đổi PIN vẫn trực tiếp tại quầy.
- Phát hành có ảnh dùng hai commit độc lập: INITIALIZE hồ sơ, sau đó PHOTO. Xác nhận hồ sơ tạo phiếu PHOTO trong transaction DB; journal tiếp tục phần ảnh. CONFIRMED hồ sơ không có nghĩa ảnh đã xong.
- Ảnh tạm chuyển sang phiếu PHOTO và xóa nội dung tác nghiệp khi confirm ảnh, trong cùng transaction. Chỉ endpoint terminal đã nhận phiếu mới trả payload, không cung cấp gallery ảnh chủ thẻ từ server.
- Không thay đổi TransportApplet/APDU trong đợt này. Giữ CAP và phiên JCIDE đã hỗ trợ các lệnh ở đợt19; không cần cài lại chỉ vì chuyển giao diện.

## Kiểm tra đã thực hiện

| Lớp | Kết quả |
| --- | --- |
| Backend/MySQL test3307 | 32 tests đạt, gồm5 tests mới: phiếu bất biến/replay trước và sau claim, scope, ảnh lỗi/quá lớn, tách ảnh ban đầu, xóa payload sau confirm; V4 migrate từ V3 |
| Desktop JUnit | 16 tests đạt |
| Tích hợp nguồn applet + HTTP/MySQL | Hồi quy phát hành và maintenance cũ đạt; luồng mới phát hành có ảnh, ảnh thay mới từ web, hồ sơ web, PIN cục bộ và danh sách quầy đạt |
| Phục hồi luồng mới | Mất INITIALIZE ACK, đóng/mở journal rồi đối chiếu và tiếp tục ảnh; mất PHOTO commit ACK; mất HTTP ACK sau confirm hồ sơ đã tạo phiếu ảnh; không lặp INITIALIZE/COMMIT ảnh |
| Phiếu do browser tạo | Java integration nhận đúng UUID của browser, ghi/đọc lại tên/mã/ảnh trên applet nguồn và hoàn tất phiếu |
| JavaFX controls thực | Đăng nhập → tải UUID → xem phiếu chỉ đọc → PIN ban đầu/ghi thẻ và ảnh; nhận phiếu sửa hồ sơ → đổi PIN → đọc PIN mới; không còn control nhập hồ sơ/chọn ảnh |
| Angular production | Build đạt, khoảng356kB trước gzip |
| Browser | 9 ca đạt trong lần chạy cuối: đăng nhập/quyền/reload/mobile, danh sách/chi tiết, tách hồ sơ hiện tại và đề nghị; tạo phát hành có ảnh, tạo thay ảnh và retry cùng payload sau mất ACK |

Các kết quả nguồn applet dùng API doubles, không chứng minh EEPROM/commit buffer/reset của JCIDE hoặc thẻ thật. Database thử là transport_admin_test3307; backend8081, Angular4201. Database3306 của người dùng không được migrate bởi kiểm thử này. Khi chạy bằng IDE, backend sẽ tự migrate V4 trên cấu hình3306 hiện có.

Artifact local bỏ qua trong repository: `.local/web-flow-backend-tests.log`, `.local/web-flow-desktop-tests.log`, `.local/web-flow-e2e.log`, `integration-tests/target/web-work-e2e/result.json`, `integration-tests/target/web-browser-request.json`, `integration-tests/target/web-work-e2e/browser-completed.json`, các ảnh UI trong `integration-tests/target/` và `admin-web/test-results/`.

## Giới hạn

- Chưa nghiệm thu luồng mới trên JCIDE/PCSC của người dùng. Applet không đổi trong đợt này, nhưng lỗi vận hành/bộ nhớ thực vẫn phải kiểm tra.
- Một phiếu đang chờ/máy; một phiếu cập nhật chưa confirm/thẻ. Chưa chuyển nhân viên/terminal, hủy, tự hết hạn hoặc giải quyết upload dở không có receipt. Giữ journal và thẻ gốc khi lỗi.
- Ảnh ở phiếu chưa xử lý được giữ để phục hồi, chưa có TTL. Xóa khỏi bảng tác nghiệp không chứng minh xóa khỏi log/backup. Chỉ dùng dữ liệu giả trong demo.
- Browser giữ payload retry trong RAM trang; reload phải đối chiếu danh sách trước khi tạo lại. API legacy terminal vẫn giữ cho tương thích, không còn nút nhập hồ sơ/ảnh trên UI chính.
- G2 vẫn TERMINAL_REPORTED; chưa AES/chữ ký, ví/vé hoặc nhiều thẻ/lưu trạng thái. Mốc nhiều thẻ vẫn cuốiG2 trướcG3, không đưa vào đợt này.
