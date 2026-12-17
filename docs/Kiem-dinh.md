# Kiểm định độc lập · Mạch

Phạm vi kiểm tra gồm mã Java, lược đồ SQL, cấu hình môi trường và logic các màn hình nghiệp vụ. Các yêu cầu nghiệm thu dưới đây phân biệt phần có thể kiểm tra tự động với phần cần thử trên hạ tầng thật.

## Kiểm tra hồi quy

Từ thư mục chứa pom.xml, chạy `./mvnw test` bằng JDK 21. Xem số ca, lỗi và thời gian trong `target/surefire-reports/vn.kehoach.PortfolioTest.txt`. Bộ kiểm tra chạy với hồ sơ demo, dùng H2 trong bộ nhớ tách khỏi dữ liệu trình diễn.

| Tình huống | Kết quả cần đạt |
|---|---|
| Chưa đăng nhập | Đọc dữ liệu trả 401 |
| Đăng nhập từ trình duyệt mô phỏng | Mã CSRF cũ mất tác dụng, đăng xuất bằng mã mới hủy phiên |
| Quản trị thiếu mã CSRF hoặc dùng mã sai | Tạo và xóa bị từ chối với 403 |
| Người xem | Đọc được danh mục, không thể tạo, sửa hay xóa trên cả năm nhóm dữ liệu |
| Thành viên | Sửa giờ đã làm, lưu đúng người trong nhật ký. Không sửa dự án, tạo hay xóa việc |
| Hai phiên cùng sửa một dự án | Lần ghi đầu tăng phiên bản. Cập nhật và xóa từ bản cũ trả 409, không phát sinh nhật ký giả |
| Nhập liệu sai | Từ chối tên trống, mã sai, ngày đảo ngược, ngân sách âm hoặc lẻ, trạng thái lạ, tuần vượt 168 giờ |
| Quan hệ giữa các bảng | Chặn việc ngoài lịch, thu hẹp lịch gây xung đột và xóa đối tượng đang được tham chiếu. Kiểm tra biên điểm rủi ro, số tiền |

MockMvc chạy qua bộ lọc và bộ điều khiển, không mở kết nối TLS. Hai lần ghi nối tiếp cùng phiên bản kiểm tra mất cập nhật, chưa tái hiện tranh chấp khóa trên hai kết nối PostgreSQL đồng thời.

## Quyết định trước khi vận hành

| Ưu tiên | Phát hiện và ảnh hưởng | Đơn vị xử lý và tiêu chí hoàn thành |
|---|---|---|
| P0 | Dữ liệu danh mục, đơn giá và chi phí dùng chung giữa các vai trò. Thành viên có thể sửa việc của người khác. | Nhóm nghiệp vụ xác định phạm vi theo dự án và quyền đọc tài chính. Nhóm máy chủ thêm thành viên dự án, ràng buộc quyền trên bản ghi và lọc dữ liệu trả về. Kiểm tra chéo hai dự án không có thành viên chung. |
| P0 | Tài khoản cấu hình theo vai trò chưa hỗ trợ vòng đời từng nhân viên. | Nhóm xác thực tích hợp danh bạ, giới hạn tần suất đăng nhập, thu hồi phiên khi nghỉ việc. Hai người cùng vai trò phải tạo hai dấu vết riêng. |
| P0 | Cấu hình chứng thư chưa xác nhận bằng môi trường đích. | Nhóm vận hành thử đủ hai chiều trên trình duyệt và PostgreSQL. Chứng thư đúng phải kết nối được. Thiếu chứng thư, sai CA, sai tên máy chủ hoặc hết hạn phải bị từ chối. Ghi biên bản xoay khóa và diễn tập phục hồi từ bản sao lưu. |
| P1 | Mỗi lần tải danh mục đọc toàn bộ năm bảng. Chỉ nhật ký giới hạn 100 dòng. Trình duyệt giữ cả dữ liệu và các thẻ hiển thị. | Nhóm API phân trang theo khóa, lọc theo dự án và ngày tại máy chủ. Nhóm giao diện chỉ dựng vùng đang xem. Đo trước và sau ở 10.000 việc, 50 người đồng thời trong 15 phút. Mục tiêu đề xuất p95 đọc dưới 500 ms, lỗi ngoài dự kiến dưới 1%. |
| P1 | Tổng tiền nhiều bản ghi có thể vượt giới hạn số nguyên an toàn của JavaScript. Đơn giá hiện tại thay đổi dự toán cũ. | Nhóm tài chính tính tổng chính xác tại máy chủ, lưu đơn giá theo kỳ. Đối chiếu 20 khoản chi sát trần với SUM của PostgreSQL và thử đổi đơn giá sau khi khóa kỳ. |
| P1 | Nhật ký có tên hành động nhưng thiếu giá trị trước và sau. | Nhóm dữ liệu bổ sung lịch sử biến động đã loại thông tin nhạy cảm, tách quyền lưu giữ. Khôi phục được ngân sách trước lần sửa gần nhất. |
| P2 | Lịch tuần chưa trừ ngày nghỉ. Kéo thả có thể bất tiện trên màn hình hẹp. | Nhóm giao diện bổ sung lịch nghỉ và kiểm tra đổi trạng thái qua biểu mẫu bằng bàn phím, điện thoại 360 px, chế độ phóng to 200%. |

P0 cần đóng trước khi tiếp nhận dữ liệu khách hàng. P1 cần hoàn thành trước khi mở rộng quy mô hoặc chốt số liệu tài chính. P2 đưa vào đợt cải tiến trải nghiệm tiếp theo. Các ngưỡng tải là mục tiêu nghiệm thu đề xuất, chưa có kết quả đo tương ứng.

## Kết quả thực hành trên máy phát triển

- Maven chạy 8 ca tích hợp thành công trên H2. Chrome ở chiều rộng 390 px và 1.440 px hiển thị bảy phân hệ trong khung trình duyệt. Thử đăng nhập, thêm và xóa dự án, lưu công việc thành công.
- Trên localhost, 10 luồng yêu cầu song song dùng chung phiên viewer đọc /api/data 200 lần với 48 công việc. Tất cả phản hồi chứa đủ số việc. Trung vị 5,83 ms, phân vị 95 là 9,34 ms, cao nhất 12,40 ms. Số đo tính cả nhận và giải mã JSON trên máy chạy dịch vụ. Chưa mô phỏng nhiều phiên hay độ trễ mạng thật.
- Docker Compose chạy PostgreSQL 17 và ứng dụng trong hai vùng chứa. HTTPS từ chối máy khách không có chứng thư. Với chứng thư hợp lệ, đăng nhập, đọc danh mục, thêm, đọc lại và xóa dự án rồi đăng xuất đều thành công. pg_stat_ssl ghi nhận 12 kết nối TLS 1.3 của kehoach_app với chứng thư cùng tên.
