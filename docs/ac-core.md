# Quản lý Dự Án · Tiêu chí nghiệm thu nghiệp vụ

Bộ `AcceptanceMatrixTest` có 1.187 ca. Mỗi mã CORE ứng với một kiểm thử JUnit độc lập. Mỗi ca gửi yêu cầu qua MockMvc, đối chiếu phản hồi với kết quả dự kiến rồi hoàn tác giao dịch. Các ca không dùng chung dữ liệu đã sửa. H2 chạy trong bộ nhớ với cấu hình tương thích PostgreSQL.

Chạy `./mvnw -Dtest=AcceptanceMatrixTest test` tại thư mục chứa `pom.xml`. Tệp `target/acceptance-core.json` chứa điều kiện ban đầu, các bước, đầu vào, kết quả mong đợi và kết quả quan sát của từng ca. Mã ca và thứ tự ổn định. Dữ liệu ngày của sáu dự án mẫu lấy theo ngày khởi tạo tại Việt Nam. Các mốc kiểm tra phân bổ giờ dùng lịch cố định tháng 6 năm 2025.

| Tiêu chí | Dải mã ca | Số ca | Nội dung |
|---|---|---:|---|
| AC-C01 | CORE-0001 đến CORE-0391 | 391 | Kiểu dữ liệu, miền giá trị và ràng buộc khi thêm |
| AC-C02 | CORE-0392 đến CORE-0427 | 36 | Mốc bắt đầu, kết thúc và lịch dự án |
| AC-C03 | CORE-0428 đến CORE-0469 | 42 | Phân quyền tạo, thay thế và xóa |
| AC-C04 | CORE-0470 đến CORE-0499 | 30 | Quyền sửa từng trường của công việc |
| AC-C05 | CORE-0500 đến CORE-0539 | 40 | Phiên bản và tính toàn vẹn của nhật ký |
| AC-C06 | CORE-0540 đến CORE-0627 | 88 | Đổi trạng thái và duyệt chi |
| AC-C07 | CORE-0628 đến CORE-0652 | 25 | Lưu mức rủi ro trong ma trận 5 × 5 |
| AC-C08 | CORE-0653 đến CORE-0948 | 296 | Truy vấn, lọc theo quyền và phân trang |
| AC-C09 | CORE-0949 đến CORE-0963 | 15 | Từ chối tham số truy vấn không hợp lệ |
| AC-C10 | CORE-0964 đến CORE-1187 | 224 | Phân bổ giờ theo tuần và chi phí nhân lực |

## AC-C01 · Thêm bản ghi

Quản trị viên lấy dòng đầu mỗi bảng trong bộ dữ liệu mẫu, bỏ id và version. Dự án mới dùng mã QA-ABC, lịch từ 01/01/2025 đến 31/12/2025. Khoản chi khởi tạo ở trạng thái PENDING. Mỗi lần chỉ thay trường đang xét. Yêu cầu hợp lệ nhận 201 và số dòng tăng một. Sai kiểu hoặc ngoài miền nhận 400. Trùng mã dự án hoặc vi phạm khóa ngoại nhận 409. Riêng khi tạo việc cho dự án không tồn tại, máy chủ trả 404 lúc đọc lịch. Mọi trường hợp bị từ chối đều phải giữ nguyên số dòng.

| Dữ liệu | Miền hợp lệ |
|---|---|
| Dự án | Tên từ 1 đến 160 ký tự. Mã duy nhất từ 1 đến 24 ký tự trong tập A–Z, 0–9, dấu gạch dưới và gạch ngang. Ngân sách nguyên từ 0 đến 999.999.999.999.999 đồng. |
| Nhân sự | Tên tối đa 120, chức danh tối đa 100 ký tự, bắt buộc có nội dung. Năng lực từ 0 đến 168 giờ mỗi tuần, tối đa hai chữ số thập phân. Đơn giá nguyên từ 0 đến 999.999.999 đồng. |
| Công việc | Tiêu đề từ 1 đến 240 ký tự. Giờ dự kiến và đã làm từ 0 đến 99.999,99, tối đa hai chữ số thập phân. Ưu tiên LOW, MEDIUM hoặc HIGH. |
| Rủi ro | Tiêu đề từ 1 đến 240 ký tự. Xác suất và tác động là số nguyên từ 1 đến 5. |
| Khoản chi | Tiêu đề từ 1 đến 240, danh mục từ 1 đến 100 ký tự. Số tiền nguyên từ 1 đến 999.999.999.999.999 đồng. |
| Trường chung | Mô tả dự án, mô tả việc và phương án ứng phó có thể để trống, tối đa 4.000 ký tự. Mã tham chiếu là số nguyên dương. Ngày hợp lệ theo lịch, định dạng YYYY-MM-DD. |

Chuỗi chỉ chứa khoảng trắng không thỏa trường bắt buộc. Trường ngoài cấu trúc yêu cầu phải bị từ chối. Tên trạng thái phải đúng chữ hoa như trong AC-C06. Ca có chuỗi dài mô tả ký tự và số lần lặp để có thể tái tạo mà không phải sao chép hàng nghìn ký tự.

## AC-C02 · Ràng buộc lịch

Gọi A và B là ngày đầu, ngày cuối dự án CS. Đối chiếu mọi cặp ngày trong sáu mốc A−1, A, A+1, B−1, B và B+1 ngày. Chấp nhận khi A ≤ ngày bắt đầu việc ≤ ngày kết thúc việc ≤ B. Cho phép việc diễn ra trong một ngày. Yêu cầu hợp lệ trả 201, các trường hợp khác trả 400.

## AC-C03 và AC-C04 · Phân quyền

Mỗi yêu cầu dùng tài khoản mô phỏng đúng vai trò và mã CSRF hợp lệ. Người xem chỉ đọc. Thành viên chỉ sửa việc mình phụ trách trong dự án đã được cấp quyền. Cả hai vai trò không thể thêm hoặc xóa. Người quản trị có quyền ghi trên cả năm nhóm dữ liệu, nhưng không xóa được dự án hoặc nhân sự đang có liên kết. Phản hồi thành công là 201 khi tạo, 200 khi thay thế và 204 khi xóa. Thiếu quyền trả 403. Xung đột liên kết trả 409.

Thành viên member được thay đổi từng trường status và spent trên việc đầu tiên của dự án CS. Các trường còn lại gồm tiêu đề, nhân sự, dự án, ngày đầu, ngày cuối, mô tả, ưu tiên và giờ dự kiến phải giữ nguyên. Việc thứ hai thuộc đồng nghiệp cùng dự án. Việc thứ chín thuộc dự án khác. Cả hai trường hợp đều phải từ chối thay đổi trên cả mười trường. Sau mỗi yêu cầu, quản trị viên đọc lại phiên bản. Phiên bản chỉ tăng khi lưu thành công.

## AC-C05 · Kiểm soát phiên bản

Trên mỗi bảng nghiệp vụ, bản gốc có version bằng 0. PUT bỏ trường này, gửi null, số âm, số lẻ, chuỗi hoặc giá trị logic phải trả 400. Nếu gửi số nguyên không trùng phiên bản hiện tại, máy chủ trả 409. Đọc lại toàn bộ nhật ký hiển thị và so với thời điểm trước yêu cầu để phát hiện sự kiện ghi sai.

## AC-C06 · Chuyển trạng thái

Quản trị viên có thể chuyển giữa các trạng thái của cùng loại bản ghi. Mỗi lần lưu hợp lệ tăng phiên bản đúng một đơn vị, kể cả khi lưu lại trạng thái hiện tại.

- Dự án có ACTIVE, PAUSED và DONE.
- Công việc có TODO, DOING, REVIEW và DONE.
- Rủi ro có OPEN, MITIGATING và CLOSED.
- Khoản chi khởi tạo ở PENDING. Để duyệt hoặc từ chối, chuyển sang APPROVED hoặc REJECTED mà không sửa nội dung. Muốn đổi giữa hai kết quả xét duyệt phải đưa về PENDING trước. Chỉ được sửa tiêu đề, ngày, danh mục, số tiền hoặc dự án khi cả trạng thái trước và sau đều là PENDING. Yêu cầu vi phạm trả 409 và giữ nguyên phiên bản.

## AC-C07 · Mức rủi ro

Tạo đủ 25 cặp xác suất và tác động. Đọc lại cả hai thành phần để phân biệt các ô có cùng tích, sau đó tính lại điểm bằng xác suất nhân tác động. Khoảng điểm từ 1 đến 25. Phép thử xác nhận dữ liệu API dùng để dựng ma trận. Màu và thao tác chọn ô cần được kiểm tra trên giao diện.

## AC-C08 và AC-C09 · Danh sách việc

Dữ liệu ban đầu có 48 việc chia đều cho sáu dự án. Quản trị viên thấy toàn bộ, member và viewer chỉ thấy dự án CS. Tính danh sách dự kiến từ bộ mẫu đã đọc bằng quyền quản trị, áp dụng quyền rồi lọc trong Java độc lập với câu SQL. So sánh chính xác cả thứ tự mã và trường next.

- Trả các mã lớn hơn after theo thứ tự tăng, tối đa limit dòng. Nếu còn dòng tiếp theo, next bằng mã cuối của trang hiện tại. Nếu đã hết, next bằng null.
- Trạng thái, mức ưu tiên, dự án, người phụ trách và quyền truy cập phải đồng thời thỏa điều kiện. Tìm theo tiêu đề không phân biệt chữ hoa, chữ thường. Dấu gạch dưới và dấu chấm than là ký tự tìm kiếm thông thường.
- Lịch có giao nhau nếu ngày đầu việc không muộn hơn ngày cuối lọc và ngày cuối việc không sớm hơn ngày đầu lọc. Kiểm tra khoảng 1, 7, 14 và 31 ngày.
- Việc quá hạn có hạn trước hôm nay và chưa hoàn tất. Việc sắp đến hạn có hạn từ hôm nay đến hết ngày thứ sáu sau hôm nay, loại việc đã xong.
- Tham số after phải là số nguyên không âm. Limit từ 1 đến 200. Chuỗi tìm kiếm tối đa 200 ký tự. Ngày không hợp lệ, khoảng thời gian đảo ngược và tham số sai kiểu đều phải trả 400.

## AC-C10 · Thời gian và đơn giá

Tuần cần kiểm tra bắt đầu thứ Hai ngày 02/06/2025. Mỗi ca tạo một nhân sự có 40 giờ mỗi tuần, đơn giá 210.000 đồng mỗi giờ và một việc dự kiến 30 giờ. Thử đủ bảy ngày bắt đầu, tám độ dài 1, 2, 5, 7, 8, 10, 14 và 21 ngày cùng bốn lịch nghỉ. Bốn lịch gồm không nghỉ, nghỉ chung thứ Hai, nghỉ cá nhân thứ Sáu và nghỉ cá nhân vào ngày 05/06 cùng 09/06.

Đếm trực tiếp các ngày từ thứ Hai đến thứ Sáu sau khi trừ lịch nghỉ. Năng lực tuần bằng 8 giờ nhân số ngày có thể làm việc. Số giờ phân bổ bằng 30 nhân tỷ lệ ngày làm việc trong tuần trên tổng ngày làm việc của công việc. Nếu không có ngày làm việc nào trong khoảng giao việc, tính toàn bộ 30 giờ vào ngày bắt đầu để hiển thị quá tải. Dự toán làm tròn đến đồng sau khi nhân đơn giá với số giờ chưa làm tròn. So sánh năng lực, giờ phân bổ ở bốn chữ số thập phân, số việc thực nhận và dự toán.
