# Giai đoạn 3 mã hóa dữ liệu lưu trên thẻ

> Kế hoạch thực hiện G3 hiện tại nằm ở [tài liệu 51 — mã hóa dữ liệu trên thẻ cho demo](51-ke-hoach-ma-hoa-du-lieu-tren-the-demo.md). Phương án hiện tại dùng PIN bảo vệ gói khóa K, K mã hóa dữ liệu; đổi PIN chỉ bọc lại K và giữ các luồng không PIN hiện có. Các lựa chọn khóa dẫn xuất trực tiếp từ PIN/chuyển toàn bộ bản mã bên dưới là thiết kế trước điều chỉnh, không phải chỉ dẫn triển khai hiện tại. Chưa triển khai mã hóa vào mã chạy.

Mục tiêu là mọi thông tin nghiệp vụ của chủ thẻ được mã hóa trước khi ghi vào bộ nhớ bền vững, đồng thời giữ nguyên hành trình đã chạy ở giai đoạn 2. Phần khó nhất là đổi PIN và thay khóa mà không làm thẻ rơi vào trạng thái PIN mới đi cùng bản mã cũ.

Phạm vi câu trên là bộ nhớ bền vững **trên thẻ**. Bản mở rộng có database quản trị với bản sao hồ sơ tối thiểu có chủ đích, snapshot và lịch sử theo [tài liệu 11](11-website-quan-tri-va-dong-bo.md). AES từ PIN không tự bảo vệ MySQL/backup/SQLite. Không đồng bộ PIN, hash PIN, khóa AES, salt dùng để hỗ trợ đoán PIN hoặc buffer giải mã lên web. Luồng phiếu hiện tại ở [tài liệu21](21-phieu-tren-web-va-quay-javafx.md) cho phép chủ động upload ảnh tạm trên server để quầy ghi thẻ, xóa payload tác nghiệp sau confirm; không tự sao ảnh đọc từ thẻ; hồ sơ quản lý có quyền truy cập, thời hạn lưu và bảo vệ DB/backup riêng.

Thời gian dự kiến 7 đến 10 ngày làm việc. Không đưa mã hóa vào tất cả chức năng cùng lúc; bắt đầu bằng hồ sơ nhỏ, sau đó mở rộng ảnh và dữ liệu giao dịch.

## Điều kiện đầu vào

- [ ] Giai đoạn 2 đã ổn định và có bộ kiểm thử hồi quy.
- [ ] Hoàn tất mốc nhiều thẻ mô phỏng/lưu trạng thái ở cuối G2 theo [tài liệu 17](17-ke-hoach-quan-ly-nhieu-the-mo-phong.md), trước khi bắt đầu triển khai mã hóa; tách bằng chứng runtime mới và JCIDE.
- [ ] Đã thử AES, random, MAC/AEAD và phương án KDF trên JCIDE.
- [ ] Đã đo bộ nhớ đủ cho dữ liệu cũ, vùng staging và scratch buffer.
- [ ] Đã chọn định dạng bản mã có phiên bản và bộ thuật toán cụ thể.
- [ ] Đã thử OwnerPIN.update kết hợp transaction trên môi trường mục tiêu.
- [ ] MVP W0..W2 ổn định; chốt allowlist đồng bộ, bảo vệ DB/backup và kiểm soát log/export. Phần W3 về chữ ký hoàn tất ở G4.

## Bước 1 chốt thiết kế khóa

Để bám sát yêu cầu dùng khóa từ PIN, chọn phương án cơ sở: dẫn xuất các khóa riêng cho mã hóa và xác thực từ PIN cùng salt và tham số KDF. Thực hiện dẫn xuất trên thẻ sau khi OwnerPIN xác nhận đúng PIN; không lưu PIN dạng rõ trong ứng dụng hay tự lưu thêm một bản trong applet.

Đề xuất khảo sát PBKDF2-HMAC-SHA-256. Chốt số vòng lặp sau phép đo trên nền tảng thực tế, ghi rõ giá trị và lý do trong quyết định kỹ thuật. Không dùng PIN trực tiếp làm khóa, không thêm số 0 và không tự thay bằng một lần SHA-256 khi gặp lỗi hiệu năng. Nếu môi trường chưa đáp ứng, giải quyết khả năng thuật toán trước khi nghiệm thu giai đoạn.

Salt ngẫu nhiên riêng cho mỗi thẻ/đợt đổi PIN; đề xuất 16 byte. Salt và tham số KDF có thể lưu công khai vì cần cho dẫn xuất, nhưng không đưa dữ liệu cá nhân vào metadata công khai. Chỉ giữ khóa làm việc trong đối tượng/vùng tạm phù hợp và clear khi kết thúc phiên.

PIN 6 chữ số có không gian nhỏ. Giới hạn 5 lần bảo vệ việc thử qua API thẻ; nó không chứng minh chống dò offline nếu kẻ tấn công lấy được bản mã cùng metadata. Ghi đúng giới hạn này trong báo cáo. [NIST SP 800-132 về dẫn xuất khóa từ mật khẩu](https://csrc.nist.gov/pubs/sp/800/132/final).

Phương án khóa dữ liệu ngẫu nhiên được bọc bởi khóa từ PIN chỉ dùng nếu đã thống nhất với giảng viên. Kế hoạch cơ sở không phụ thuộc vào cách hiểu đó của đề bài.

## Bước 2 chốt định dạng bản mã

Ưu tiên một chế độ mã hóa có xác thực nếu JCIDE hỗ trợ và đã có phép thử. Nếu không, khảo sát AES-CBC với padding được đặc tả và cơ chế Encrypt-then-MAC dùng khóa tách riêng. Chỉ chọn một bộ thuật toán cho bản triển khai đầu.

```text
formatVersion | recordType | recordVersion | plaintextLength
algorithmId | ivOrNonce | ciphertextLength | ciphertext | tagOrMac
```

MAC/tag phải ràng buộc metadata có ý nghĩa, loại bản ghi và phiên bản. Kiểm tra tính toàn vẹn trước khi sử dụng plaintext. IV của CBC phải mới và không dự đoán được; nonce của chế độ yêu cầu duy nhất không được lặp với cùng khóa. Cách tạo và lưu phải được kiểm thử qua reset, không dựa vào bộ đếm transient đơn thuần.

Ảnh chia thành bản ghi nhỏ để mã hóa theo phần; mỗi phần ràng buộc cardHandle, phiên bản ảnh, chỉ số phần và tổng số phần. Không cho ghép phần từ hai ảnh khác nhau thành một ảnh được coi là hợp lệ.

## Bước 3 phân vùng dữ liệu

| Vùng | Nội dung và cách bảo vệ |
| --- | --- |
| Metadata kỹ thuật | Lifecycle, phiên bản, salt/KDF, con trỏ active bank; không chứa hồ sơ |
| Hồ sơ và ảnh | Bản ghi mã hóa, có phiên bản và staging |
| Ví và vé | Bản ghi nhỏ mã hóa; cập nhật ciphertext, IV/tag và trạng thái liên quan trong transaction |
| Kết quả giao dịch | Bản ghi mã hóa đủ để tái tạo kết quả sau timeout |
| Khóa riêng thẻ | Đối tượng khóa riêng của nền tảng; không xuất qua APDU |
| Scratch | Buffer transient, không dùng vùng persistent làm kho plaintext tạm |

Nếu bản ghi ví/vé mã hóa vượt commit buffer, dùng slot cũ/mới và commit con trỏ cùng counter/kết quả, thay vì cố mở transaction lớn. Chỉ coi số dư, counter và kết quả đã thay khi con trỏ mới đã commit.

## Bước 4 triển khai theo từng loại dữ liệu

1. Tạo giao diện nội bộ ProfileStore để tách logic nghiệp vụ khỏi cách lưu.
2. Mã hóa một hồ sơ nhỏ; kiểm tra đọc đúng và từ chối bản mã bị sửa.
3. Áp dụng cho cập nhật hồ sơ và dữ liệu ưu tiên.
4. Mã hóa ảnh theo phần; đọc/ghi từng phần qua buffer có giới hạn.
5. Chuyển ví, vé và kết quả giao dịch sang bản ghi mã hóa.
6. Chạy lại hành trình giai đoạn 2 sau mỗi nhóm thay đổi.

Không giữ một bản rõ song song để tiện đọc. Với dữ liệu thử cũ, có thể phát hành lại applet ở định dạng mới thay vì viết công cụ migration. Phải xóa dữ liệu rõ cũ, vùng staging cũ và file dump thử nghiệm trước khi nghiệm thu.

Quy tắc không giữ bản rõ song song áp dụng vùng nghiệp vụ trên thẻ; không nhầm với bản sao quản trị đã được thiết kế riêng. Phát hành lại dữ liệu giả phải có cardHandle/vòng đời mới trong registry, giữ lịch sử cũ và không reset snapshot/counter của cùng handle. Đổi PIN không gửi sự kiện chứa PIN hoặc khóa lên server.

## Bước 5 đổi PIN và chuyển khóa

Chọn hai bank dữ liệu nghiệp vụ cho quá trình chuyển khóa. Bank không hoạt động dùng để dựng bản mới, không được phục vụ đọc/ghi thông thường.

1. Xác thực PIN cũ và kiểm tra PIN mới.
2. Chặn nghiệp vụ khác trong khi chuyển khóa để số dư/vé không thay đổi giữa hai bản.
3. Tạo salt mới, dẫn xuất khóa mới trong RAM.
4. Đọc từng bản ghi từ bank đang hoạt động, kiểm tra MAC/tag, giải mã và mã hóa vào bank còn lại.
5. Kiểm tra bank mới đầy đủ, đúng phiên bản và có thể giải mã bằng khóa mới.
6. Trong một transaction nhỏ, gọi OwnerPIN.update cho PIN mới và chuyển metadata gồm active bank, salt và phiên bản khóa sang bản mới.
7. Commit, clear khóa/cờ phiên và yêu cầu nhập lại PIN mới.
8. Sau commit, vô hiệu hóa và xóa bank cũ theo quy trình; không có đường tự động quay về PIN hoặc số dư cũ.

OwnerPIN.check và OwnerPIN.update có ngữ nghĩa transaction khác nhau: cập nhật do trình PIN không rollback, nhưng update PIN mới phải dùng transaction khi transaction đang mở. Cần kiểm tra đúng phiên bản mục tiêu. [Oracle OwnerPIN](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacard/framework/OwnerPIN.html).

Nếu mất phiên trước bước commit, vẫn dùng PIN và bank cũ; bank đang dựng không được tự trở thành active. Nếu mất phản hồi sau commit, dùng PIN mới; UI phải giải thích trạng thái chưa rõ và không tự thử cả hai PIN vì có thể làm giảm số lần thử.

Mỗi APDU chuyển khóa phải kiểm tra ngữ cảnh; nếu thao tác cần nhiều APDU, reset/deselect hủy công việc đang dựng và giữ bank đang active. Việc kiểm tra các điểm ngắt phải bao gồm cả trước và sau transaction nhỏ.

## Bước 6 kiểm tra lưu trữ và bộ nhớ tạm

- [ ] Không lưu khóa AES dẫn xuất lâu dài để bỏ qua PIN.
- [ ] Không gọi APIs non-atomic để sửa trực tiếp metadata đang active bên trong luồng được kỳ vọng nguyên tử.
- [ ] Không ghi PIN, plaintext, khóa hoặc buffer giải mã vào log APDU/file debug.
- [ ] Buffer nhạy cảm được xóa khi hoàn tất, lỗi, END_SESSION và deselect; hành vi reset được thử riêng.
- [ ] Ảnh và hồ sơ cũ không còn đọc được qua API sau thay phiên bản.
- [ ] Đổi PIN không phục hồi lại snapshot số dư hay vé đã cũ.
- [ ] DB/outbox/log/CSV không chứa PIN/khóa/dump giải mã; chỉ trường quản trị được cho phép có thể xuất hiện theo quyền.
- [ ] Thử hồi quy web/đồng bộ sau đổi PIN và chuyển định dạng; snapshot cũ không ghi đè bản mới.

## Kiểm thử và nghiệm thu

| Mã | Tình huống | Kết quả mong đợi |
| --- | --- | --- |
| G3-01 | Lưu rồi đọc hồ sơ/ảnh | Khớp dữ liệu gốc |
| G3-02 | Cùng dữ liệu được cập nhật lại | IV/nonce tuân thủ quy tắc, không tái dùng sai |
| G3-03 | Sửa ciphertext, tag, loại hoặc phiên bản | Từ chối, không trả plaintext |
| G3-04 | Ghép phần ảnh khác phiên bản | Từ chối |
| G3-05 | Đổi PIN rồi đọc toàn bộ dữ liệu | Khớp; PIN cũ thất bại |
| G3-06 | Ngắt trước commit đổi PIN | PIN cũ và dữ liệu cũ còn nhất quán |
| G3-07 | Ngắt sau commit đổi PIN | PIN mới và dữ liệu mới nhất quán |
| G3-08 | Nạp/đi lại rồi đổi PIN | Giữ đúng số dư, vé và counter mới nhất |
| G3-09 | Xem vùng dữ liệu qua công cụ debug phù hợp | Không thấy hồ sơ/ảnh/ví dạng rõ trong các vùng lưu thuộc phạm vi mã hóa |

Kiểm tra vùng nhớ là bằng chứng hỗ trợ; không tuyên bố chống phân tích vật lý hoặc mọi dạng dump của simulator. Điều kiện bàn giao là stage-3-encrypted-storage chạy được, các ca trên có kết quả, bộ thuật toán được chốt và toàn bộ nghiệp vụ giai đoạn 2 vẫn đạt.
