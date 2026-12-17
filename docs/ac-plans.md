# Lịch phụ thuộc và phiên bản kế hoạch

## AC-L01 · Lịch sớm và dự phòng

128 ca PLAN-001 đến PLAN-128 xét toàn bộ 64 tập cạnh có hướng theo thứ tự A, B, C, D trên hai lịch. Ngày J là 28/02/2028, đi qua ngày nhuận. Thời lượng gồm cả hai đầu mốc, lần lượt hai, một, bốn, ba ngày. Lịch đầu cho cả bốn việc bắt đầu tại J và không có ngày chờ. Lịch sau đặt ngày bắt đầu tại J, J+3, J+1 và J+6. Sáu cặp AB, AC, AD, BC, BD, CD lần lượt có 1, 2, 3, 1, 2, 3 ngày chờ bổ sung.

- Với mỗi cạnh, ngày bắt đầu sớm nhất của việc sau bằng ngày kết thúc dự kiến của việc trước cộng một ngày và thời gian chờ. Nếu có nhiều điều kiện, lấy mốc muộn nhất, kể cả ngày bắt đầu đã đặt.
- Lịch kết thúc khi việc cuối cùng kết thúc. Dự phòng là số ngày có thể trì hoãn việc mà không làm trễ mốc chung. Dự phòng bằng 0 xác định việc trên đường găng.
- Bộ kiểm tra liệt kê mọi đường đi, lần lượt trì hoãn từng nút để tìm ngưỡng làm đổi ngày kết thúc. Thuật toán nghiệp vụ sắp thứ tự tô pô rồi tính tiến và lùi. So khớp ngày kết thúc, thời lượng và số ngày dự phòng từng việc giữa hai cách tính.
- Chạy `./mvnw -Dtest=CriticalPathTest test`. Các ca có mã được ghi vào target/acceptance-plans.json. Hai kiểm thử bổ sung xét chu trình, nút lạ, danh sách rỗng và giới hạn chờ 0–365 ngày.

## AC-L02 · Dữ liệu đã chốt

Chỉ quản trị được chốt. Tên không rỗng và duy nhất trong dự án. Lưu ngày kết thúc dự án, ngân sách, mã việc, tiêu đề, lịch và số giờ tại thời điểm chốt. Khi thay đổi giờ, chênh lệch bằng giá trị mới trừ giá trị đã chốt. Việc bỏ đi vẫn xuất hiện trong danh sách so sánh. Không sao chép quan hệ phụ thuộc vào bản gốc. Bản gốc không phải bản sao lưu toàn dự án.

## AC-L03 · Toàn vẹn liên kết

Từ chối liên kết nối hai dự án, tự nối, vòng lặp và liên kết trùng. Khi xóa phải khớp cả hai đầu và số ngày chờ. Việc thuộc gói, đợt hoặc có quan hệ tham chiếu không được xóa trực tiếp. Thử ở SteeringTest và SecurityReviewTest.

## AC-L04 · Báo cáo quản lý

Ngày bắt đầu cửa sổ báo cáo thuộc tuần đang xét. Hạn trước ngày này được tính quá hạn nếu chưa hoàn tất. Hạn sau sáu ngày vẫn thuộc cửa sổ. Báo cáo chỉ cho người trong dự án. Không gửi ngân sách, chi đã duyệt, chi chờ duyệt hoặc số tiền của bản gốc cho vai trò ngoài quản trị. Bảng tổng hợp dựa trên toàn bộ việc trong dự án, danh sách ưu tiên lấy tối đa mười dòng mỗi nhóm.
