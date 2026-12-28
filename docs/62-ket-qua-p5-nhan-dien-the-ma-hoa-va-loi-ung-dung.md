# P5 — nhận diện thẻ mã hóa và lỗi ứng dụng

Phạm vi được người dùng duyệt: P5 nhận diện thẻ mã hóa, xử lý lỗi trên ứng dụng và kiểm thử demo JCIDE. Giữ P2/P3/P4, PBKDF2 10.000 vòng và các payload nghiệp vụ. Không bổ sung phần mở rộng thẻ vật lý/mất điện/refresh, không migration DB/thẻ cũ và không tự cài CAP lên phiên JCIDE đang dùng.

## Thay đổi

Applet bổ sung lệnh công khai `80 21 00 00`, dữ liệu vào rỗng. Phản hồi5 byte: `featureSchema | recordFormat | ready | keyVersion | groups`. V1 yêu cầu schema1, format1 và groups7 (hồ sơ, ảnh, ví/vé/biên nhận). Thẻ trống trả `01 01 00 00 07`; thẻ đã phát hành, kể cả PIN bị khóa, trả `01 01 01 01 07`. Ready chỉ nói đã phát hành với storage v1, không cấp quyền đọc hoặc xác nhận toàn vẹn từng bản ghi. Nội dung thực vẫn phải qua quyền nghiệp vụ và kiểm MAC khi dùng.

`CardClient.connect()` thực hiện SELECT → GET_STATUS → GET_ENCRYPTED_STORAGE. Chỉ sau khi metadata mã hóa phù hợp với trạng thái thẻ mới trả kết nối thành công. Thiếu lệnh, phản hồi thiếu/thừa byte, schema/format/key không hỗ trợ, groups thiếu hoặc trạng thái ready không khớp đều bị từ chối trước PIN/lệnh ghi. Không lấy capability FF trong GET_STATUS cũ làm bằng chứng mã hóa, không fallback dùng CAP cũ như thẻ mã hóa. Kết nối lỗi đóng transport và xóa cache nhận diện; disconnect/reconnect cũng xóa thông tin thẻ trước. Cache chỉ chứa metadata phiên bản/trạng thái, không chứa PIN, K hoặc dữ liệu đã giải mã.

Đổi/reset PIN không đổi keyVersion vì vẫn dùng cùng K. Sau phát hành thành công trên phiên đã xác nhận hỗ trợ mã hóa, cache chuyển sang ready/keyVersion1. Không thêm APDU vào giữa một grant quản trị đang sống; probe chỉ ở bước kết nối trước nghiệp vụ.

| Tình huống | Loại lỗi ứng dụng | Xử lý |
| --- | --- | --- |
| CAP thiếu/tính năng không tương thích |STORAGE_UNSUPPORTED | Từ chối kết nối, yêu cầu CAP mã hóa tương thích cho demo |
|6984: bản ghi/gói khóa không hợp lệ |STORAGE_INVALID | Báo dữ liệu mã hóa không hợp lệ; dừng, không tự đọc/ghi hoặc thử PIN lại |
|6A81 trong xử lý lưu trữ |STORAGE_UNSUPPORTED | Báo phiên bản/thuật toán mã hóa chưa được hỗ trợ |
|6A84 trong xử lý lưu trữ |STORAGE_MEMORY | Báo JCIDE thiếu bộ nhớ; dừng thao tác |
|63Cx/6983 |WRONG_PIN/BLOCKED như cũ | Giữ số lần thử và trạng thái PIN khóa |
|6982 |AUTH_REQUIRED như cũ | Giữ cơ chế xác thực hiện có; không dùng loại này cho lỗi dữ liệu mã hóa |

Nhánh chẩn đoán OAEP/cấp quyền nạp tại INS84 giữ thông báo riêng đã có để chỉ đúng provider/bộ nhớ bị lỗi. Các mã lỗi nghiệp vụ khác giữ hợp đồng trước đó.

JavaFX hiển thị **“Đã kết nối thẻ mã hóa”** khi kết nối hợp lệ. Khi phát sinh lỗi storage, các handler giao diện hiện có nhận loại lỗi mới, đóng phiên khách và xóa dữ liệu đang hiển thị; không tô trường PIN như PIN sai. Bridge trả thông báo tiếng Việt qua response lỗi để web dùng luồng hiển thị hiện tại; không đổi API của web/backend. `AuthenticatedCardRead` chỉ thử lại AUTH_REQUIRED nên không thử lại lỗi storage. Sau lỗi đọc lại một thao tác đã ghi, chính sách journal hiện có vẫn giữ kết quả chưa xác nhận, không tự gửi lần ghi thứ hai hoặc báo có thể submit lại.

## Kiểm thử

Trước triển khai, test mới thất bại đúng vì client chấp nhận CAP thiếu feature và không ánh xạ6984 (`client-red.log`), applet chưa hỗ trợ INS21 (`applet-red.log`). Bản cuối đã đạt:

| Nhóm | Kết quả |
| --- | --- |
| Desktop |**167/167**, không fail/error/skip; gồm kiểm thẻ trống/đã phát hành/khóa PIN, legacy CAP, schema/format/key/groups/trạng thái sai, phản hồi ngắn/dài/rỗng, cache sau reconnect, lỗi storage và PIN clearing |
| Bridge HTTP | CAP cũ bị từ chối trước VERIFY/write; lỗi6984 khi readback được trả đúng thông báo, giữ một lần ghi và không cho submit lại mù |
| Applet nguồn | Toàn bộ P2/P3/P4 và feature P5 đạt; query không cấp quyền PIN, không reset retry count và không mở khóa PIN đã khóa |
| Native JCIDE | Feature21 trống/đã phát hành đúng byte layout, input không rỗng bị từ chối; hành trình P4 và đối chiếu JCA vẫn đạt, số dư cuối277.000 |
| RAM native |**112 byte** trống, không thêm provider/key/buffer transient |
| JavaFX thật |**3 ca đạt**: EncryptedStorageUiSmoke, CustomerSessionUiSmoke, PinChangeUiSmoke; nhãn mã hóa hiển thị, lỗi storage xóa view, không retry/write, không đánh dấu PIN sai |
| API → MySQL thử → bridge → applet nguồn | Phát hành, hồ sơ/ảnh, PIN, tiền/vé, trạm, quyền/UUID và các hồi quy hiện có đạt; connect thực sự gọi feature mới |
| Browser ADMIN/USER |**2/2** với API thật đạt |
| Backend/MySQL thử |**89/89**, không fail/error/skip |
| CAP kit2.2.1 |**0 lỗi,0 cảnh báo**; nguồn Maven/JCIDE đồng bộ |

Các transport fake của test nghiệp vụ cũ được bổ sung phản hồi feature tương thích; các ca từ chối P5 dùng wire riêng với phản hồi tường minh, tránh fixture mặc định che lỗi. Một kỳ vọng test bridge ban đầu cho rằng lỗi readback xảy ra trước ghi; đã sửa đúng tình huống: ghi một lần, readback lỗi, không ghi lại. PinChangeUiSmoke cũ dùng role OPERATOR đã lỗi thời so với BackendClient.login hiện tại; chỉ sửa role giả thành ADMIN và chạy lại cả3 ca JavaFX thành công, không đổi chính sách quyền sản phẩm.

Review chỉ đọc không phát hiện lỗi chặn về probe, quyền, cache hoặc retry. Không sửa thuật toán, ví/vé, cơ chế journal, backend hay Android trong P5. Web dùng thông báo bridge hiện có; chưa chạy Android instrumentation và không coi đó là điều kiện mới cho demo JCIDE.

## Chạy lại và bằng chứng

```powershell
./tools/test-applet.ps1
./tools/desktop.ps1 test
./tools/test-native-storage-crypto.ps1 -FinancialDemo
./tools/test-customer-ui.ps1 -Cases @('EncryptedStorageUiSmoke','CustomerSessionUiSmoke','PinChangeUiSmoke')
./tools/test-encrypted-end-to-end.ps1
./tools/build-applet.ps1 -KitRoot C:/JavaCardKit
```

Log trong `.local/plan54/p5/`: `client-red.log`, `applet-red.log`, `desktop.log`, `applet.log`, `native.log`, `javafx.log`, `backend.log`, `end-to-end.log`, `cap-build.log`, `workspace-verification.log`. VM native thử dùng cổng riêng rồi tự dừng. JavaFX dùng fixture nguồn/server riêng; API/browser dùng DB thử3311. Phiên JCIDE hiện tại, PC/SC reader, database và cấu hình các app đang dùng được giữ nguyên.

P5 hoàn tất phạm vi nhận diện thẻ mã hóa và lỗi ứng dụng cho demo. Thẻ chưa có feature21 phải dùng CAP mới trước khi chạy ứng dụng đã kiểm tra P5; lượt triển khai này chỉ build CAP, không tự cài thay phiên đang có dữ liệu. Công việc giữ trên nhánh `feature-v1`, không commit/stash/revert các thay đổi có sẵn.
