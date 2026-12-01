# Kết quả phát hành web với PIN qua cầu nối cục bộ

> Cập nhật02/12/2026: đã gom bridge vào DesktopLauncher và hiển thị mã ở tab Kết nối web; xem [tài liệu25](25-desktop-thong-nhat.md). Các kết quả và mô tả launcher riêng bên dưới là lịch sử đợt bridge đầu tiên.


Ngày01/12/2026. Đã triển khai hướng dẫn [tài liệu23](23-phat-hanh-truc-tiep-tren-web.md). Không sửa applet, không thêm migration sauV4.

## Đã triển khai

- `LocalBridgeLauncher`: main Java thường chạy từ IntelliJ, không mở cửa sổ JavaFX; cổng127.0.0.1:8765, credential quầy và SQLite journal hiện có, mã kết nối mới mỗi lần Run.
- `LocalCardBridge`: Origin/Host/pairing bắt buộc, CORS hẹp, body tối đa4096 byte, PIN6 số, một thao tác thẻ tại một thời điểm. Đọc reader, thực hiện phát hành hoặc đối chiếu, giải phóng kết nối và xóa buffer tự quản lý.
- Backend `/api/v1/bridge/grants`: session+CSRF+quyền nhân viên; grantRAM5 phút gắn phiếu/creator/terminal. Filter yêu cầu credential terminal, kiểm tra phiên web/tài khoản và allowlist đường dẫn trước khi bỏ qua CSRF cho HTTP service dùng grant; không bỏ CSRF chung.
- Grant chỉ cho phiếu phát hành đó và phiếu ảnh ban đầu do backend liên kết, không cho admin API/danh sách thẻ/ghi thẻ khác. Không nhận PIN ở API backend.
- Web có kết nối cục bộ, chọn reader, PIN/xác nhận, phát hành trực tiếp và đối chiếu. Xóa PIN sau lần thử, không lưu PIN/token vào browser storage; URL chỉ giữ UUID phiếu để quay lại. Luồng tạo phiếu rồi ghi sau vẫn được giữ.

## Bằng chứng

| Kiểm tra | Kết quả |
| --- | --- |
| Backend MySQL test3307 | 36 tests đạt: gồm4 tests mới cho đúng scope/quầy, chặn route ngoài grant, session invalidation/disable/key sai/revoke và CSRF/không nhận PIN |
| Desktop | 19 tests đạt: gồm3 tests HTTP loopback về Origin, pairing, CORS, dữ liệu quá lớn, PIN lỗi/field lạ không chạm APDU |
| Applet-source integration cũ | Phát hành/hồ sơ/ảnh/PIN và luồng web-quầy cũ tiếp tục đạt; mất ACK và journal phục hồi |
| Trình duyệt thật → cầu nối → applet-source → backend/MySQL | Nhập PIN trên web, ghi hồ sơ và ảnh: đúng1 INITIALIZE và1 PHOTO COMMIT; xác nhận backend; các POST backend không có field PIN |
| Mất phản hồi cầu nối | Thẻ đã commit, browser nhận lỗi và xóa PIN; đối chiếu đúng thẻ hoàn tất, không thêm INITIALIZE/PHOTO COMMIT hoặc VERIFY_PIN |
| Hồi quy trình duyệt | 11 ca đạt trong lần chạy cuối: nền, phiếu cũ, ảnh và hai ca bridge; không bỏ qua ca nào khi bật fixture flags |
| Reload/mobile | PIN/mã kết nối không tự khôi phục, UUID phiếu còn; màn hình390px không tràn ngang |
| Angular production | Build đạt, khoảng366kB trước gzip |

Bridge fixture chỉ dùng thẻ chạy nguồn applet với API doubles, không phải JCIDE và không chứng minh EEPROM/transaction/reset trên nền tảng thật. Các fixture reader A/B/C tồn tại riêng cho kiểm thử, không phải tính năng nhiều thẻ mới của sản phẩm. Fixture chỉ cho origin4201 và dùng mã thử công khai; launcher sản phẩm sinh mã ngẫu nhiên và chỉ cho4200.

MySQL thử schema transport_admin_test3307, backend8081, Angular4201; không migrate database3306 của người dùng. Dịch vụ thử được dừng sau nghiệm thu. Khi dùng IDE vẫn MySQL3306/backend8080/Angular4200 và bridge8765.

Artifact local: `.local/bridge-backend-tests.log`, `.local/bridge-desktop-tests.log`, `.local/bridge-regression-e2e.log`, `.local/bridge-fixture.log`, `integration-tests/target/bridge-counters.json`, `admin-web/test-results/local-web-issued.png`. PIN không được ghi vào artifact đếm APDU; ảnh chụp đã che mã kết nối và không hiển thị PIN.

## Giới hạn còn lại

Chưa chạy cầu nối mới với PCSC/JCIDE trên máy người dùng. Cần thử một thẻ trống trên bản applet maintenance hiện tại, kiểm tra cả ảnh và phiếu confirm. Không cần Build/Debug applet chỉ vì thay đổi cầu nối; tránh mất phiên thẻ cũ.

Grant chỉ ở RAM: backend restart làm grant mất hiệu lực, cần đăng nhập/cấp lại nhưng giữ journal/thẻ để đối chiếu. Stop bridge đổi mã kết nối; không xóa journal. Một máy/một tác vụ thẻ, không dùng cùng lúc DesktopLauncher và bridge để điều khiển cùng card/journal. Chưa có cơ chế hủy phiếu UNKNOWN hoặc chữa mất trạng thái simulator; tài liệu23 nêu giới hạn.

Chưa có TLS loopback, origin public, triển khai service Windows tự khởi động, điều khiển từ xa, ví/vé hoặc AES/chữ ký. Không nâng mức chứng cứ lên RECEIPT_VERIFIED; đây vẫn G2 TERMINAL_REPORTED.
