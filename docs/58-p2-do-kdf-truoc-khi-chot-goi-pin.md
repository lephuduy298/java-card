# P2 — đo KDF trước khi chốt tham số gói PIN

Cập nhật: sau quyết định10.000 vòng, P2 đã được triển khai và kiểm thử; xem [báo cáo59](59-ket-qua-p2-goi-khoa-k-va-pin.md). Nội dung bên dưới ghi lại bước đo/chốt trước triển khai.

Ngày 25/12/2026. Người dùng cho phép triển khai P2 gói K/PIN và kiểm thử, đồng thời yêu cầu mọi thay đổi ngoài kế hoạch phải chốt trước. Khi được hỏi về tham số chưa quyết định ở P1, người dùng chọn: **đo thêm rồi đề xuất mức phù hợp trước khi chốt**. Vì vậy chưa cố định tham số hoặc sửa luồng PIN của applet nghiệp vụ.

## Kết quả đo

Chạy từng lượt trên VM JCIDE native thử mới bằng `tools/test-native-storage-crypto.ps1 -StorageBudget -StorageRounds N`. Mỗi VM tự dừng sau kiểm tra; giữ nguyên phiên JCIDE, reader PC/SC và database đang dùng.

| PBKDF2-HMAC-SHA-256, đầu ra32 | Thời gian yêu cầu KDF | RAM transient còn |
| --- | ---: | ---: |
| 10.000 vòng | 174 ms | 125 byte |
| 20.000 vòng | 309 ms | 125 byte |
| 30.000 vòng | 466 ms | 125 byte |

Đây là ba lượt benchmark đơn trên simulator hiện tại, không phải percentile hoặc kết quả trên thẻ vật lý. Mỗi lượt đều so sánh đủ32 byte kết quả với JCA độc lập. Các ca budget còn lại đều đạt: CBC/JCA, CMAC/vector, record256/MAC streaming264, giữ canary13 buffer, dọn input/MAC sau lỗi, thử lại thành công, cấp9392 byte payload EEPROM, OwnerPIN/root/pointer rollback và clear working key khi reselect. Không phát sinh thêm footprint RAM so với P1.

## Đề xuất ban đầu và quyết định đã chốt

**30.000 vòng cho bản demo trên môi trường đã đo.** Lý do là thời gian dẫn xuất đo được khoảng0,47 giây, tăng công việc KDF so với mức10.000 trong khi không tăng RAM đo được. Đây là quyết định theo độ trễ demo, không phải đánh giá độ khó phá mã hoặc chứng nhận độ mạnh của PIN sáu số. Thời gian toàn bộ đổi/reset PIN còn gồm các bước khác; chưa lấy0,47 giây làm cam kết cho toàn thao tác.

Người dùng sau đó đã chốt rõ: **"chỉ là demo thôi chỉ cần 10000"**. Quyết định có hiệu lực cho P2: **10.000 vòng**, đầu ra32 byte, salt ngẫu nhiên16 byte; trường rounds u32 trong PIN envelope là `00 00 27 10`, system envelope là zero. Đề xuất30.000 phía trên không được áp dụng. Không thay thuật toán CBC/CMAC, key separation, hai envelope hay bố trí RAM của P1. Phần triển khai helper sản phẩm, tạo/mở hai envelope, đổi/reset PIN, lifecycle và kiểm thử tích hợp vẫn thuộc P2; chưa đánh dấu hoàn thành chỉ vì đã chốt KDF.

## Tệp thay đổi và bằng chứng

Chỉ thay bộ thử: helper chẩn đoán nhận số vòng, runner JCA dùng đúng số vòng và script có tham số `StorageRounds` (mặc định10.000 như P1). Giới hạn1..30.000 hiện là giới hạn bộ benchmark dùng short, không phải chính sách cho sản phẩm hoặc giới hạn của định dạng envelope u32. Không sửa hai cây nguồn applet nghiệp vụ, backend, UI, database hoặc CAP của phiên JCIDE hiện tại.

Log: `.local/plan54/p2/kdf-10000.log`, `kdf-20000.log`, `kdf-30000.log`. Tất cả có dòng PASS cuối; converter0 lỗi0 cảnh báo. Kiểm tra hash nguồn và dừng VM thử lưu ở `.local/plan54/p2/workspace-verification.log`.
