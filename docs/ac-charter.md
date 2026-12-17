# Điều lệ dự án, phân rã công việc và phân công trách nhiệm

Trong **Kế hoạch**, chọn dự án rồi mở mục **Điều lệ dự án** bên dưới lịch dự kiến. Quản trị viên có thể thêm điều lệ trước khi lập danh sách công việc. Mỗi lần lưu bao gồm nội dung điều lệ, danh sách gói và phân công. Nếu phiên bản trên máy chủ đã thay đổi, hãy sao chép nội dung cần giữ, tải lại trang rồi đối chiếu trước khi lưu.

## Quy tắc nghiệp vụ

- Điều lệ ghi mục tiêu kinh doanh, nhà tài trợ, phạm vi thực hiện, phạm vi loại trừ và tiêu chí thành công có thể kiểm tra khi nghiệm thu.
- Cấu trúc phân rã công việc (WBS) có hai cấp dưới dự án, gồm gói và công việc. Số thứ tự hiển thị theo vị trí gói và mã công việc. Sau khi đổi nhóm, số hiển thị có thể thay đổi. Mã công việc trong cơ sở dữ liệu giữ nguyên.
- Mỗi công việc thuộc tối đa một gói cùng dự án. Khi việc chưa phân nhóm, tổng số đã xếp gói nhỏ hơn tổng số công việc. Muốn xóa công việc đang thuộc gói, hãy gỡ liên kết rồi lưu điều lệ trước.
- Mỗi gói có một người thực hiện (R), một người chịu trách nhiệm cuối cùng (A), danh sách người được tham vấn (C) và người nhận thông tin (I). Danh sách C và I có thể để trống. Mỗi người chỉ giữ một vai trò trong một gói. Vai trò ở cấp gói không thay đổi người được giao từng công việc hay tự cấp quyền đăng nhập.
- Giới hạn hiện tại là 100 gói, 500 việc mỗi gói và tổng cộng 5.000 việc trong một điều lệ. Mỗi danh sách tham vấn hoặc nhận thông tin chứa tối đa 100 người.
- Hệ thống lưu nội dung hiện hành, ghi người sửa, thời điểm và số phiên bản trong nhật ký. Chưa có chức năng phục hồi nội dung điều lệ cũ từ nhật ký.

## Kiểm thử tích hợp

Chạy `./mvnw -Dtest=CharterTest test` tại thư mục chứa `pom.xml`. Bộ kiểm thử dùng MockMvc và H2. Mỗi ca khôi phục dữ liệu sau khi chạy. Dự án CS có hai gói, tám công việc, mỗi gói đủ bốn vai trò.

| Mã | Số ca | Điều kiện đạt |
|---|---:|---|
| AC-CH-01 | 3 | Thành viên và người chỉ xem đọc đúng phạm vi dự án, không được phép sửa. Chặn đọc ẩn danh và ghi thiếu mã chống giả mạo. |
| AC-CH-02 | 2 | Lần lưu đầu tiên tạo phiên bản 1. Di chuyển việc giữa hai gói, bảo toàn số liên kết, ghi nhật ký và từ chối phiên bản cũ. |
| AC-CH-03 | 4 | Chặn công việc ngoài dự án, công việc bị xếp hai lần, tên gói trùng và nhân sự không tồn tại. Bản ghi không hợp lệ không làm mất liên kết. |
| AC-CH-04 | 5 | Cả năm trường nội dung điều lệ đều bắt buộc và không được chỉ chứa khoảng trắng. |
| AC-CH-05 | 6 | Kiểm tra tên gói, danh sách việc và bốn trường phân công. |
| AC-CH-06 | 3 | Người thực hiện không đồng thời chịu trách nhiệm cuối cùng, tham vấn hoặc nhận thông tin trong cùng gói. |

## Giao tiếp

`GET /api/charter/{projectId}` trả về điều lệ, thông tin tối thiểu của các công việc đã xếp gói, tên người đã phân công và tổng số việc. Dự án chưa có điều lệ nhận phiên bản 0.

`PUT /api/charter/{projectId}` nhận đối tượng `charter` từ kết quả đọc, bao gồm phiên bản. Giao dịch khóa dòng dự án, so sánh phiên bản, kiểm tra toàn bộ liên kết rồi lưu các bảng `charters`, `work_packages`, `package_tasks`, `package_roles` và nhật ký. Yêu cầu sai dữ liệu nhận HTTP 400, xung đột phiên bản nhận HTTP 409.
