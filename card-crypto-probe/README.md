# Bộ thử M0 cho mã hóa lưu trữ

Project chẩn đoán độc lập, không tham chiếu `TransportApplet` và chỉ dùng dữ liệu test công khai. Đã chuẩn bị để người dùng chạy trong phiên JCIDE thử riêng; script không tự cài CAP hoặc dừng phiên đang dùng.

- Project JCIDE: [StorageCryptoProbe.jcproj](StorageCryptoProbe.jcproj).
- Package AID: `F05452414E7E01`.
- Applet AID: `F05452414E7E0101`, khác AID của thẻ giao thông.
- CAP sau build: `bin/vn/transport/probe/javacard/probe.cap`.

Chạy từ thư mục gốc repository:

```powershell
./tools/test-storage-crypto.ps1 source
./tools/test-storage-crypto.ps1 build -KitRoot C:/JavaCardKit
```

Sau khi bạn chuẩn bị phiên JCIDE thử tách biệt, mở project này, Build bằng F7, chạy bằng Ctrl+F8 và bật PC/SC. Chỉ thực hiện trong môi trường thử riêng; không dừng/restart hoặc thay CAP của phiên TransportCard đang cần giữ. Bộ công cụ này không tự tạo một simulator độc lập và không khẳng định hai simulator JCIDE có thể chạy song song trên cùng cấu hình.

Sau đó chọn đúng reader của phiên thử:

```powershell
./tools/test-storage-crypto.ps1 probe -Reader 0 -TestCard -BenchmarkRounds 100
```

`100` chỉ là số vòng đo thử trên dữ liệu công khai, chưa phải tham số KDF của sản phẩm. Kết quả ở `.local/storage-crypto-probe/native-result.txt`. Không chạy lệnh `probe` trước khi chuẩn bị đúng phiên thử.

Xem [kết quả hiện tại, bảng giải thích lỗi và hướng dẫn đầy đủ](../docs/52-ket-qua-m0-ma-hoa-va-chay-bo-thu.md). M0 chưa hoàn tất cho đến khi có bằng chứng runtime, thời gian KDF và ngân sách bộ nhớ.
