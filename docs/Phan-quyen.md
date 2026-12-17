# Phân quyền trong tổ chức

Bản triển khai phục vụ một tổ chức trên một cơ sở dữ liệu. Mỗi tài khoản có một vai trò. Quản trị viên có quyền trên toàn tổ chức. Thành viên và người chỉ xem chỉ được truy cập các dự án đã cấp qua mục **Tài khoản**. Tài khoản chưa được cấp dự án sẽ có danh mục dự án trống. Phân công thực hiện công việc hoặc giao vai trò trong điều lệ không tự cấp quyền truy cập.

## Ma trận quyền

| Chức năng | Quản trị viên (ADMIN) | Thành viên (MEMBER) | Chỉ xem (VIEWER) |
|---|---|---|---|
| Danh mục, bảng việc, rủi ro, báo cáo | Tất cả dự án | Đọc trong phạm vi | Đọc trong phạm vi |
| Tạo, xóa dự án, công việc, rủi ro | Có, theo ràng buộc dữ liệu | Không | Không |
| Sửa công việc | Toàn bộ trường hợp lệ | Trạng thái và giờ thực hiện của việc giao cho chính mình | Không |
| Điều lệ, gói công việc, phân công, đường găng, kế hoạch gốc | Xem và quản lý | Đọc trong phạm vi | Đọc trong phạm vi |
| Hồ sơ dự án | Quản lý theo quy trình | Đọc trong phạm vi | Đọc trong phạm vi |
| Ghi vướng mắc, bình luận, phiếu giờ | Có | Chỉ tạo đứng tên mình. Phiếu giờ phải gắn với việc của mình | Không |
| Phân bổ giờ làm, lịch nghỉ | Quản lý nhân sự, năng lực và lịch | Xem nhân sự liên quan. Ẩn lý do nghỉ cá nhân | Như thành viên |
| Ngân sách, chi phí, đơn giá, khóa sổ | Có | Không | Không |
| Duyệt hoặc từ chối hồ sơ và chi phí | Có, theo quy tắc bên dưới | Không | Không |
| Nhật ký và quản trị tài khoản | Có | Không | Không |
| Đổi mật khẩu cá nhân | Nhập mật khẩu hiện tại | Nhập mật khẩu hiện tại | Nhập mật khẩu hiện tại |

**Phê duyệt độc lập.** Với cấu hình `prod`, `app.dual-approval=true` chặn tác giả và người sửa nội dung gần nhất duyệt hoặc từ chối khoản chi, yêu cầu thay đổi, điểm kiểm soát chất lượng, sản phẩm bàn giao và phiếu ghi giờ. Cần bố trí thêm quản trị viên đủ điều kiện xét duyệt. Nếu người tạo và người sửa cuối là hai quản trị viên khác nhau, cần người thứ ba. Cấu hình `demo` mặc định cho phép một người thực hành toàn bộ quy trình. Trước khi chuyển dữ liệu cũ sang vận hành, đối chiếu các trường nguồn gốc còn thiếu để bảo đảm xác định được người lập và người sửa.

**Tài khoản và phạm vi.** Một nhân sự có tối đa một tài khoản liên kết, kể cả khi tài khoản bị khóa. Quản trị viên không thể khóa mình, hạ vai trò của mình hoặc dùng chức năng đặt lại mật khẩu để bỏ qua bước xác nhận mật khẩu cá nhân. Việc đổi mật khẩu, vai trò, nhân sự hoặc danh sách dự án làm tăng phiên bản tài khoản. Máy chủ kiểm tra phiên bản, trạng thái hoạt động, vai trò và mã nhân sự ở yêu cầu tiếp theo. Thao tác đã bắt đầu trước khi thu hồi vẫn có thể hoàn tất.

**Bảo vệ dữ liệu.** Các trường tài chính được loại khỏi phản hồi trả cho người không có quyền. Tên gọi, bình luận, báo cáo và các trường văn bản tự do vẫn hiển thị cho người được xem dự án. Tránh ghi thông tin tài chính nhạy cảm vào những trường này. Khi phục vụ nhiều tổ chức độc lập, phải tách bản triển khai và cơ sở dữ liệu. Hệ thống hiện chưa có cơ chế cô lập nhiều tổ chức dùng chung lược đồ.

## Quy trình nghiệm thu

Dùng môi trường thử nghiệm riêng với hai dự án A, B và các tài khoản cá nhân. Hãy lưu kết quả theo mã kiểm tra, thời điểm, vai trò, phản hồi và thay đổi trong nhật ký. Loại bỏ mật khẩu, chứng thư riêng, cookie phiên và mã chống giả mạo khỏi bằng chứng.

| Mã | Thao tác | Kết quả cần đạt |
|---|---|---|
| PQ-01 | Chưa đăng nhập, mở dữ liệu. Sau đó đăng nhập và gửi thao tác ghi thiếu mã CSRF. | Dữ liệu trả 401. Yêu cầu ghi trả 403. |
| PQ-02 | Cấp A cho thành viên và người chỉ xem. Mở kế hoạch, hồ sơ, điều lệ, báo cáo và tải nhân sự của A rồi B. | A trả 200, B trả 403. Lọc danh sách việc theo B trả danh sách rỗng. |
| PQ-03 | Từ hai vai trò giới hạn, kiểm tra dữ liệu tổng quan, báo cáo, tải nhân sự và kế hoạch gốc. | Không có ngân sách, đơn giá, dự toán hoặc chi tiết chi phí. Danh sách nhật ký trống. |
| PQ-04 | Thành viên đổi giờ và trạng thái việc của mình, sửa tiêu đề, sửa việc đồng nghiệp. Người chỉ xem thử sửa. | Chỉ lần cập nhật giờ và trạng thái việc của chính thành viên được lưu. |
| PQ-05 | Quản trị viên thu hồi dự án A trong khi tài khoản đang đăng nhập trên trình duyệt khác. | Yêu cầu kế tiếp của phiên cũ bị từ chối. Đăng nhập lại không thấy A. |
| PQ-06 | Thử đặt lại mật khẩu quản trị viên đang đăng nhập qua chức năng quản lý tài khoản, sau đó dùng mục Đổi mật khẩu. | Bước đầu trả 400. Đổi mật khẩu cá nhân yêu cầu mật khẩu hiện tại và thu hồi các phiên cũ. |
| PQ-07 | Bật phê duyệt độc lập. Người lập và người sửa cuối thử duyệt, sau đó giao người thứ ba xét duyệt. | Hai người đầu nhận 409. Quản trị viên độc lập duyệt được nếu dữ liệu hợp lệ và kỳ đang mở. |
| PQ-08 | Khóa tài khoản đang đăng nhập. Thử đăng nhập lại. | Phiên cũ mất quyền và đăng nhập mới bị từ chối. Nhật ký không chứa mật khẩu hoặc mã băm. |
| PQ-09 | Trên dữ liệu thử, thay liên kết nhân sự hoặc vai trò ngoài giao diện, giữ nguyên phiên bản. | Phiên cũ bị thu hồi ở yêu cầu tiếp theo. |
| PQ-10 | Trong bộ kiểm thử, dùng vai trò chưa được khai báo và gọi trực tiếp dịch vụ tài khoản bằng quyền thành viên. | Các yêu cầu đều bị từ chối và vai trò trong cơ sở dữ liệu giữ nguyên. |

## Thực thi tự động

Chạy `./mvnw -o test` tại thư mục dự án khi phụ thuộc Maven đã được tải. Đọc kết quả từng lớp trong `target/surefire-reports`. Bộ `OrganizationAccessTest` bao gồm kiểm tra phiên đăng nhập thật trên MockMvc và kiểm tra vai trò mô phỏng. Các lớp `AccountTest`, `SecurityReviewTest`, `SteeringTest`, `AcceptanceMatrixTest` và `PmAcceptanceTest` kiểm tra bổ sung phân công, giới hạn đăng nhập và phân tách người xét duyệt. Khi nghiệm thu triển khai, lặp lại quy trình trên PostgreSQL với chứng thư thiết bị và nhiều phiên ứng dụng.
