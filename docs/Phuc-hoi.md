# Diễn tập chuyển máy chủ và khôi phục dữ liệu

Ngày 18/12/2026, nhóm kiểm thử chạy [kịch bản phục hồi](../checks/recovery_drill.py) trên Docker Desktop cục bộ. Toàn bộ dữ liệu là dữ liệu giả. Cả ba phiên PostgreSQL dùng cùng máy vật lý. Kịch bản không cần dịch vụ đám mây hoặc cổng mạng mở.

## Kết quả một lần chạy

| Phép thử | Điểm bắt đầu và kết thúc | Kết quả |
|---|---|---|
| Nâng máy dự phòng | Từ lúc yêu cầu dừng máy chính đến khi PostgreSQL xác nhận nâng máy dự phòng thành công | 0,225 giây |
| Chuyển sang dự phòng và đối chiếu | Từ lúc yêu cầu dừng đột ngột máy chính đến khi ghi thành công sự kiện mới bằng vai trò ứng dụng trên máy dự phòng | 0,605 giây |
| Tạo bản sao | Từ lúc gọi pg_dump đến khi ghi xong tệp mã hóa trên máy chủ Docker | 0,227 giây, 223.820 byte |
| Sai khóa | Dùng một khóa ngẫu nhiên khác để giải mã | Bị từ chối, không trả dữ liệu rõ |
| Sai nội dung | Đảo một bit trong bản mã rồi giải mã | Bị từ chối, không trả dữ liệu rõ |
| Phục hồi độc lập | Từ lúc tạo PostgreSQL thứ ba đến khi phục hồi, đối chiếu, kiểm tra quyền và ghi thêm một sự kiện | 1,650 giây |
| So sánh dữ liệu | Toàn bộ 21 bảng, 21.119 dòng trước khi thử ghi thêm trên máy phục hồi | Trùng dấu kiểm SHA-256 |
| Dọn tài nguyên | Chỉ gỡ các container và ổ đĩa giao tiếp thuộc mã chạy | Hoàn tất |

Mốc thời gian trên máy thử là 00 giờ 12 phút 20 giây, giờ Việt Nam. Mã lần chạy là `khdr-9dc266ba3c3bd9de`. Ảnh Docker là `postgres:17-bookworm`, định danh `sha256:d37cf83f425854e3332fe14def56d7f1562ee512fe7b7888b9754e3b62d32a85`.

## Cách chạy lại

Dùng một máy có Python 3, Node.js và Docker cục bộ qua Unix socket. Lần đo sử dụng Node.js 26.7.0 và ảnh PostgreSQL đã có sẵn. Từ thư mục gốc của dự án, chạy hai lệnh sau.

```sh
docker image inspect postgres:17-bookworm --format '{{.Id}}'
python3 checks/recovery_drill.py
```

Nếu thiếu ảnh, tải trước bằng `docker pull postgres:17-bookworm`. Ghi lại định danh ảnh vì cùng một nhãn có thể trỏ tới bản cập nhật khác. Chương trình chỉ nhận diện Docker cục bộ và từ chối các biến ghi đè `DOCKER_HOST` hoặc `DOCKER_CONTEXT`. Kịch bản tự sinh tên tài nguyên riêng, không cần tài khoản ứng dụng, thư mục khóa hay bản sao do người dùng cung cấp. Giới hạn bộ nhớ mỗi container là 768 MiB. Máy chính và máy dự phòng chạy đồng thời, sau đó mới đến máy phục hồi.

Khi thành công, chương trình in một đối tượng JSON và kết thúc với mã 0. Giữ bản kết quả cùng bản mã nguồn đã kiểm thử. Nếu máy thử bị tắt đột ngột trước khi dọn xong, kiểm kê theo nhãn `vn.kehoach.drill` và đối chiếu mã lần chạy trước khi xử lý. Không dùng lệnh dọn toàn bộ Docker.

## Quy trình và bằng chứng

1. Kịch bản tạo máy chính với vùng dữ liệu tạm trong bộ nhớ, nạp lược đồ hiện tại và quyền ứng dụng. Vai trò thử nghiệm không có mật khẩu dùng qua mạng. Dữ liệu gồm 20.000 công việc, 100 nhân sự, 1.000 khoản đã duyệt và các hồ sơ liên quan. Mọi bảng đều có dữ liệu.
2. PostgreSQL dự phòng nhận bản sao vật lý bằng `pg_basebackup`, sau đó nhận nhật ký giao dịch qua Unix socket dùng chung. Mỗi container đặt mạng ở chế độ `none`. Kịch bản chờ trạng thái truyền đồng bộ, ghi dấu mốc với `synchronous_commit=remote_apply`, rồi đối chiếu 21.118 dòng trên cả hai máy.
3. Kịch bản gửi tín hiệu dừng đột ngột tới đúng container chính. Chỉ sau khi Docker xác nhận máy này đã ngừng, kịch bản mới gọi `pg_promote`. Ngay sau khi nâng máy, kịch bản so sánh toàn bộ dữ liệu với dấu kiểm trước sự cố. Chỉ khi trùng khớp, chương trình mới ghi thêm một sự kiện bằng vai trò `kehoach_app`. Dấu mốc cũ vẫn hiện diện. Số dòng tăng đúng một.
4. Từ máy vừa được nâng thành máy chính, chương trình tạo bản sao logic dạng tùy chỉnh bằng `pg_dump -Fc`. Node.js mã hóa bằng AES-256-GCM với khóa ngẫu nhiên 32 byte, giá trị khởi tạo 12 byte và thẻ xác thực 16 byte. Máy chủ Docker chỉ ghi tệp đã mã hóa vào thư mục tạm riêng bên ngoài các container. Khóa nằm trong bộ nhớ của tiến trình thử nghiệm, không xuất ra tệp hay tham số dòng lệnh. Hai phép thử âm phải thất bại trước khi tiếp tục.
5. Chương trình gỡ cả hai PostgreSQL ban đầu trước khi tạo phiên mới. Nó tạo lại vai trò dịch vụ, thu hồi toàn bộ quyền trên cơ sở dữ liệu của `PUBLIC` và cấp riêng quyền `CONNECT` cho `kehoach_app`. Sau đó, chương trình giải mã tệp, xác thực thành công rồi mới chuyển kết quả cho `pg_restore`. Phục hồi diễn ra trong một giao dịch và dừng nếu lỗi.
6. Với từng bảng, bước kiểm tra tuần tự hóa toàn bộ cột của mỗi dòng, sắp xếp xác định, đếm dòng và tính SHA-256. Dấu kiểm tổng hợp bao gồm tên bảng, số dòng và dấu kiểm từng bảng. Chương trình cũng xác nhận tổng chi đã duyệt là 100.000.000 đồng, tài khoản ứng dụng được thêm nhưng không được xóa sự kiện, và mã tự tăng tiếp tục hoạt động khi ghi thử.
7. Trước và sau phục hồi, chương trình xác minh quyền trên cơ sở dữ liệu. `PUBLIC` không có quyền, `kehoach_app` có `CONNECT` và không có `CREATE` hoặc `TEMP`. Trước lần ghi thử trên máy phục hồi, tên, giá trị mới nhất và cờ đã sử dụng của cả 9 bộ đếm tự tăng trùng với trạng thái ngay trước khi sao lưu. So sánh bộ đếm giữa nguồn sao lưu và bản phục hồi logic, vì quá trình nâng máy dự phòng có thể bỏ qua các số đã đặt trước.
8. Sau khi kiểm tra, chương trình xóa tệp mã hóa tạm và các tài nguyên do chính lần chạy tạo ra. Chỉ khi dọn xong mới in `cleanup: true` trong kết quả.

| Thời điểm | SHA-256 tổng hợp dữ liệu |
|---|---|
| Trước sự cố, hai máy trùng nhau | `718f52a4139ab38086e229a90db1d34b580c843aa2378e6e4a67dae8a22ec2fd` |
| Sau lần ghi trên máy dự phòng, bản phục hồi trùng nguồn | `86d4927a45e9e031b98a63a4f7e453bd9c823a0565f8c5626d44215009f1bca4` |

Hai số đo 0,225 và 0,605 giây có cùng thời điểm bắt đầu. Số đo thứ hai đã bao gồm thời gian nâng máy. Hai dấu kiểm khác nhau do có thêm một sự kiện sau chuyển đổi. Dấu kiểm giữa các lần chạy mới cũng có thể khác do thời gian ghi sự kiện. Tiêu chí đạt là dữ liệu nguồn và đích trùng nhau trong cùng lần đo.

## Giới hạn và việc cần làm trước khi vận hành

- Bản sao nằm ngoài phiên PostgreSQL nhưng vẫn trên cùng máy vật lý. Dữ liệu và khóa thử nghiệm đều tạm thời. Chưa kiểm tra mất máy, mất vùng lưu trữ, khôi phục sau mất khóa hay sao lưu dài hạn.
- Thời gian chuyển đổi chỉ đo ở lớp cơ sở dữ liệu. Kịch bản biết chính xác thời điểm tạo sự cố. Chưa đo thời gian phát hiện lỗi, chuyển địa chỉ kết nối, tạo lại phiên JDBC, đăng nhập hay khôi phục giao dịch web. Bản triển khai Compose hiện tại không tự tạo máy dự phòng.
- Dữ liệu đứng yên khi đối chiếu. Một giao dịch đánh dấu được đợi áp dụng đồng bộ, chưa có phép đo mất dữ liệu dưới tải đồng thời. Thời gian trên không phải cam kết dịch vụ.
- Kiểm tra SHA-256 bao phủ dữ liệu bảng. Quyền được kiểm tra có chọn lọc. Bài thử không kiểm tra toàn bộ định nghĩa đối tượng, chứng thư, thông tin đăng nhập thật hay sao lưu theo từng thời điểm.
- Kịch bản giữ bản sao trong bộ nhớ để diễn tập với tập dữ liệu nhỏ. Trước vận hành cần quy trình sao lưu theo luồng, lưu khóa tách biệt, lưu bản sao ở vùng độc lập, theo dõi tuổi bản sao và thử phục hồi định kỳ.
- Khi nghiệm thu trên hạ tầng đích, cần cô lập máy chính cũ trước khi nâng máy dự phòng, kiểm tra khả năng ghi qua ứng dụng, đối chiếu giao dịch đã xác nhận, cấu hình lại máy dự phòng và diễn tập chuyển ngược. Chỉ chốt mục tiêu thời gian phục hồi và mức mất dữ liệu cho phép sau khi đo lặp lại ở quy mô sử dụng thực tế.
