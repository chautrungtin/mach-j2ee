# Hồ sơ dự án · Tiêu chí nghiệm thu

Bộ `PmAcceptanceTest` gồm 400 ca có mã từ PM-0001 đến PM-0400. Bộ kiểm thử tạo dữ liệu thực hành trong H2, gửi yêu cầu qua MockMvc và hoàn tác từng giao dịch sau khi đối chiếu. Mỗi ca ghi kết quả riêng. Các ca lặp theo loại hồ sơ kiểm tra cùng một quy tắc với cấu trúc dữ liệu và quy trình của từng loại.

Chạy `./mvnw -Dtest=PmAcceptanceTest test` tại thư mục chứa `pom.xml`. Tệp `target/acceptance-pm.json` lưu đầu vào, kết quả dự kiến, kết quả quan sát và trạng thái PASS hoặc FAIL. Lọc theo trường `ac` để tra cứu từng nhóm. Ngày bắt đầu dự án CS thay đổi theo ngày khởi tạo dữ liệu thực hành.

| Tiêu chí | Số ca | Điều kiện đạt |
|---|---:|---|
| AC-PM-01 | 13 | Tạo đủ 13 loại hồ sơ. Dự án, chủ trì, tác giả, tên, ngày, trạng thái đầu và phiên bản 0 khớp với dữ liệu nhập và phiên đăng nhập. |
| AC-PM-02 | 127 | Từ chối hồ sơ thiếu thông tin bắt buộc, sai ngày, giả tác giả, sai liên kết hoặc dùng trường ngoài quy trình. |
| AC-PM-03 | 86 | Kiểm soát đọc, thêm, sửa, xóa theo vai trò và phạm vi dự án. Từ chối truy cập ẩn danh và ghi dữ liệu thiếu mã chống giả mạo. |
| AC-PM-04 | 15 | Nhật ký ghi tác giả và trạng thái khi tạo, thể hiện thay đổi khi phê duyệt. Thao tác xung đột không phát sinh sự kiện mới. |
| AC-PM-05 | 34 | Chặn sửa, mở lại và xóa hồ sơ đã ghi sổ, đóng, duyệt hoặc từ chối. |
| AC-PM-06 | 44 | Chỉ cập nhật và xóa đúng phiên bản. Bảo vệ mã, loại hồ sơ, dự án và tác giả. |
| AC-PM-07 | 52 | Từ chối chuyển trạng thái trái quy trình. Yêu cầu kết quả hoặc lý do, giữ nguyên nội dung được duyệt. |
| AC-PM-08 | 7 | Không thu hẹp lịch dự án vượt mốc hoặc đợt phát triển. Không xếp trùng công việc vào hai đợt mở. Kiểm tra liên kết khi tìm, sửa và xóa. |
| AC-PM-09 | 10 | Kiểm tra giao việc, trần 24 giờ mỗi người mỗi ngày trên toàn bộ dự án, kỳ khóa sổ, ngày cũ và ngày mới. Duyệt phiếu không tự cộng lại số giờ trên công việc. |
| AC-PM-10 | 12 | Kiểm tra tham số truy vấn, ký tự đặc biệt, phối hợp bộ lọc, thứ tự phân trang, trang rỗng và dự án không tồn tại. |

## Quy tắc xử lý

| Loại hồ sơ | Khi tạo | Kết thúc |
|---|---|---|
| Mốc dự án, đợt phát triển, vướng mắc, bên liên quan, cuộc họp, bài học kinh nghiệm | Mở | Đóng và ghi kết quả |
| Thay đổi, kiểm soát chất lượng, sản phẩm bàn giao, phiếu ghi giờ | Chờ duyệt | Duyệt hoặc từ chối, kèm lý do |
| Quyết định, báo cáo tiến độ, bình luận | Ghi sổ | Muốn đính chính phải lập bản ghi mới |

Quản trị viên xử lý hồ sơ. Thành viên được thêm vướng mắc, bình luận và phiếu ghi giờ đứng tên mình trong dự án được phân công. Thành viên chỉ ghi giờ cho việc mình phụ trách. Người chỉ xem được tra cứu trong dự án đã cấp quyền. Hồ sơ demo cho phép quản trị viên duyệt phiếu do mình nhập để thực hành. Trong prod, người lập và người chỉnh sửa nội dung gần nhất không thể tự xét duyệt. Quy tắc được kiểm tra tại SteeringTest và checks/acceptance.py.

Mỗi đợt phát triển liên kết tối đa 200 công việc cùng dự án. Khi đóng đợt, liên kết cũ vẫn được giữ để tra cứu. Công việc có thể chuyển sang đợt mới. Phiếu ghi giờ là chứng từ đối chiếu độc lập. Chỉ số giờ thực hiện của công việc vẫn lấy từ trường `spent`. Khi khóa sổ, phải xử lý hết các phiếu chờ duyệt trong kỳ.

## Phạm vi kiểm chứng

Bộ ca này kiểm tra tầng HTTP, phân quyền ứng dụng, xử lý nghiệp vụ và truy vấn H2 theo chế độ tương thích PostgreSQL. Vai trò được cấp trong ngữ cảnh kiểm thử. Việc xác thực tài khoản thật, bắt tay chứng thư, cạnh tranh giữa nhiều phiên PostgreSQL, tải đồng thời và tương tác trực tiếp trên trình duyệt cần có kết quả kiểm thử riêng.
