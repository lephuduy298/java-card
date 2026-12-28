# Tự khởi động VM JCIDE riêng khi chạy JavaFX

## Nguyên nhân và sửa lỗi

Sau khi người dùng mở lại dự án, VM19225 của phiên demo trước không còn chạy. JCIDE đang mở dùng cổng57653 và là phiên cần giữ nguyên. Cấu hình cũ chỉ trỏ JavaFX tới19225 mà chưa khởi động VM, nên báo không kết nối được.

Đã bổ sung `NativeDemoBootstrap` gọi `tools/native-demo.ps1` trước kết nối native đầu tiên. Cơ chế nằm trong transport nên cả Run `DesktopLauncher` bằng IDE và `tools/desktop.ps1 run` đều đi qua cùng đường xử lý.

1. Nếu19225 đang có VM thuộc dự án, xác nhận PID, thời điểm khởi động, executable và tham số cổng; dùng lại, không gửi reset hay nạp lại CAP từ helper.
2. Nếu chưa có VM, kiểm tra cổng phụ trống, dependency GP local có đúng checksum, compiler và production CAP hợp lệ; tạo VM trong thư mục riêng `.local/native-demo/vm/<uuid>`.
3. Nạp package/app AID hiện tại vào **VM mới còn trống**, không xóa applet cũ hoặc cài đè thẻ. Kiểm tra SELECT và feature mã hóa `[1,1,0,0,7]`, dùng Le256 theo adapter T=0 của dự án.
4. Đánh dấu VM ready rồi JavaFX mới kết nối. Named mutex ngăn hai helper khởi tạo đồng thời. Khi cổng thuộc tiến trình không xác định, helper dừng và ghi log thay vì can thiệp.

Helper không kết nối MySQL, không tạo tài khoản, không xóa DB, không gọi PC/SC và không động vào VM từ GUI JCIDE hiện tại. Khi đường truyền mất, transport đóng socket lỗi và dừng thao tác; không tự gửi lại lệnh ghi tài chính.

## Cách sử dụng

Run JavaFX như trước. Không cần khởi động VM19225 bằng tay. Có thể kiểm tra helper riêng bằng:

```powershell
./tools/native-demo.ps1
```

VM mới có **thẻ chưa phát hành**. Mở http://127.0.0.1:4200, đăng nhập bằng tài khoản ban đầu, phát hành thẻ qua reader `JCIDE transport_admin (isolated TCP)`. Sau đó đổi PIN lần đầu theo luồng ứng dụng. Không dùng PIN hoặc mã thẻ từ VM cũ để suy ra trạng thái của VM trống mới.

Không khôi phục nội dung thẻ từ DB và không thêm tính năng lưu/phục hồi snapshot. Những bản ghi DB của thẻ trước được giữ nguyên; không có thao tác đồng bộ cưỡng bức hoặc đặt lại số dư.

## Nghiệm thu

- Desktop **169 tests PASS** sau thay đổi, gồm giới hạn reader/cổng native.
- Chạy lệnh bình thường `tools/desktop.ps1 run` khi không có listener19225: helper tự tạo VM, nạp production CAP, kiểm tra feature blank và báo ready. JavaFX SELECT/GET_STATUS đều SW9000.
- Kiểm tra khởi động lạnh lần cuối trên VM thử trống được xác nhận trước khi dừng; lần này auto-provision hoàn tất trực tiếp. Chỉ VM thử do tác vụ tạo ra được dừng trong kiểm thử; không có dữ liệu thẻ đã phát hành bị xóa.
- Chạy helper lần nữa trong khi JavaFX đang kết nối: trả về dùng lại VM, PID không đổi, không reset/nạp CAP.
- JCIDE19372 và native23856 (cổng57653) giữ nguyên PID và thời điểm khởi động so với trước sửa.
- Backend và DB không khởi động lại hoặc thay cấu hình trong tác vụ này. Không thực hiện phát hành hoặc thay đổi dữ liệu MySQL để kiểm thử lỗi khởi động.

Bằng chứng trong `.local/native-demo/`: `desktop-tests.log`, `state.json`, `provision.log`, `desktop-cold.err.log`, `reuse.log`, `preserved-before-fix.json`, `acceptance.json`.

Log chuẩn bị đầu tiên giữ lại trong `bootstrap.log`: đã sửa lỗi import loader và điều chỉnh Le của phép kiểm tra feature về256 theo adapter T=0 đã có. CAP của VM đầu tiên được kiểm tra lại bằng SELECT/feature, không cài đè. Kết quả nghiệm thu khởi động lạnh cuối nằm trong provision/desktop-cold logs.

Nếu khởi động không thành công, xem `.local/native-demo/bootstrap.log` và `provision.log`. Các lỗi về cổng/chủ sở hữu hoặc CAP thiếu không dẫn đến việc dùng phiên JCIDE gốc thay thế.

## Chạy từ IDE khi máy chưa cài PowerShell 7

Không gọi cố định `pwsh.exe`: PATH của IDE có thể khác PATH môi trường Codex. Trên máy này PowerShell 7 nằm trong runtime riêng của Codex; PATH người dùng/máy không có `pwsh.exe`. Khi Java không tạo được tiến trình helper, log cũ có thể vẫn giữ thời gian từ phiên trước.

`NativeDemoBootstrap` tìm PowerShell 7 trong thư mục cài chuẩn và PATH của Java; nếu không có thì dùng đường dẫn tuyệt đối tới Windows PowerShell trong `SystemRoot`. Helper đọc JSON tương thích cả Windows PowerShell 5.1 và PowerShell 7, giữ nguyên timestamp dùng kiểm tra chủ sở hữu VM. Thông tin host, thời gian bắt đầu và lỗi tạo/chạy helper được ghi nối vào `bootstrap.log`.

`NativeDemoBootstrapTest` kiểm tra môi trường IDE không có pwsh, đường dẫn cài tùy chỉnh, thiếu host, và phân tích helper/đọc timestamp bằng Windows PowerShell thật. Kiểm thử này không khởi động VM, không nạp CAP hoặc tác động tới dữ liệu thẻ. Cần mở lại JavaFX để nạp lớp Java đã biên dịch mới.
