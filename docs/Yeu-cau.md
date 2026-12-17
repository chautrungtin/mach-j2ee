# Yêu cầu nâng cấp và điều kiện nghiệm thu

Phiên bản 1.1.0-rc3. Mô hình vận hành gồm một đơn vị, nhiều dự án phát triển phần mềm và nhóm nhân sự dùng chung. PM có quyền quản trị. Tài khoản thành viên và người xem chỉ làm việc trong các dự án được phân công.

## Nghiên cứu hệ thống đang dùng trên thị trường

| Nguồn tài liệu của nhà cung cấp | Nghiệp vụ tham khảo | Cách áp dụng và giới hạn |
|---|---|---|
| [Jira · Sprints](https://support.atlassian.com/jira-software-cloud/docs/enable-sprints/) | Chọn việc để thực hiện trong khoảng thời gian đã xác định | Hồ sơ đợt phát triển liên kết danh sách việc. Một việc không thuộc đồng thời hai đợt đang mở. Chưa có biểu đồ giảm khối lượng theo ngày. |
| [Microsoft Project · Critical path](https://support.microsoft.com/en-us/project/manage-your-project-s-critical-path) | Tìm việc chi phối ngày kết thúc | Tính lịch tiến, lùi và ngày dự phòng. Hiện hỗ trợ liên kết hoàn thành trước, bắt đầu sau theo ngày lịch. |
| [Microsoft Project · Baseline](https://support.microsoft.com/en-us/project/create-or-update-a-baseline-or-an-interim-plan-in-project-desktop) | So sánh lịch hiện tại với kế hoạch đã duyệt | Bản gốc giữ giờ, ngày và danh sách việc, ngân sách, hạn dự án. Không khôi phục tự động. |
| [Asana · Project updates](https://help.asana.com/s/article/share-project-updates?language=en_US) | Nêu tình trạng, trở ngại, kết quả và mốc tới | Báo cáo tuần có dữ liệu trực tiếp, xuất ngoại tuyến. Hồ sơ cập nhật lưu nội dung theo lần báo cáo, chưa có gửi thư tự động. |
| [OpenProject · Time tracking](https://www.openproject.org/docs/user-guide/time-and-costs/time-tracking/) | Ghi nhận thời gian theo việc | Tách phiếu giờ đã duyệt và số giờ tự khai. Chặn duyệt quá 24 giờ mỗi người mỗi ngày. Không tự cộng chi phí lương vào sổ chi. |

## Ma trận yêu cầu

Mỗi hàng xác định một nhu cầu sử dụng và điều kiện đạt có thể kiểm tra. Các bộ AC mô tả sâu hơn từng trường và chuyển trạng thái. Sổ Excel ghi 1.715 ca có đầu vào và đầu ra cụ thể. Các kiểm thử hồi quy bổ sung có tên trong mã JUnit.

| Mã | Người dùng và thao tác | Điều kiện chấp nhận | Đối chiếu |
|---|---|---|---|
| YC01 | PM mở dự án | Mã duy nhất, lịch hợp lệ, chỉ nhận ngân sách nguyên đồng không âm. Từ chối thu hẹp lịch làm việc hoặc mốc nằm ngoài dự án. | AC-C01, AC-C02, SecurityReviewTest |
| YC02 | PM xác định phạm vi | Điều lệ bắt buộc đủ mục tiêu, nhà tài trợ, phạm vi vào và ra, tiêu chí thành công. Bản ghi cũ không ghi đè bản mới. | CharterTest |
| YC03 | PM giao gói công việc | Mỗi việc thuộc tối đa một gói cùng dự án. Người thực hiện và người chịu trách nhiệm cuối cùng khác nhau. Không giao hai vai trò cho cùng người trong một gói. | CharterTest |
| YC04 | Thành viên theo dõi việc | Tìm, lọc, phân trang, xem bảng, danh sách và tiến độ. Chỉ sửa giờ thực tế và trạng thái việc của mình. | AC-C03, C04, C08, C09 |
| YC05 | PM thay đổi lịch | Mọi tổ hợp phụ thuộc kiểm thử cho kết quả đúng. Ngăn vòng phụ thuộc. Sau khi chốt, đổi giờ không sửa bản cũ. | AC-L01 đến L03 |
| YC06 | Nhóm chạy sprint | Giới hạn thời gian trong dự án, không trùng việc giữa các đợt đang mở. Đóng đợt phải có kết luận. | AC-PM-01 đến 10 |
| YC07 | PM xử lý trở ngại | Tính điểm rủi ro bằng tích xác suất và tác động từ 1 đến 5. Vướng mắc thực tế có chủ trì và thời hạn, khi đóng phải ghi kết quả. | AC-C07, PmAcceptanceTest |
| YC08 | PM tổ chức họp và trao đổi | Lưu bên liên quan, hồ sơ họp, quyết định, cập nhật và bình luận. Không cho gắn việc khác dự án hay giả tác giả. | AC-PM-02, AC-PM-03, SecurityReviewTest |
| YC09 | PM kiểm soát thay đổi | Phải xét duyệt đúng nội dung đã gửi, có lý do, không sửa hồ sơ đã kết thúc. | PmAcceptanceTest, SteeringTest |
| YC10 | PM điều phối nhân lực | Giờ phân bổ theo ngày làm việc, trừ ngày nghỉ. Báo quá tải theo năng lực đã điều chỉnh. Kỳ đã khóa giữ đơn giá cũ. | AC-C10, PortfolioTest |
| YC11 | Thành viên ghi giờ | Chỉ gửi giờ của mình trên việc được giao. Chặn tổng giờ đã duyệt vượt 24 giờ. Phiếu chờ duyệt ngăn khóa kỳ. | SecurityReviewTest, PmAcceptanceTest |
| YC12 | PM kiểm soát ngân sách | Chỉ trừ chi đã duyệt. Không cho sửa trực tiếp khoản đã duyệt. Trong prod, người tạo và người sửa gần nhất không thể tự xét duyệt. | AC-C06, SteeringTest, checks/acceptance.py |
| YC13 | PM nghiệm thu và tổng kết | Hồ sơ chất lượng, sản phẩm bàn giao, bài học kinh nghiệm có người chủ trì, trạng thái và kết luận. | AC-PM-01 đến 10 |
| YC14 | PM lập báo cáo tuần | Lọc đúng cửa sổ bảy ngày. Xuất HTML và in PDF theo quyền. Chi phí không xuất hiện trong phản hồi của người xem. | AC-L04, checks/browser.cjs |
| YC15 | Quản trị cấp, thu hồi quyền | Thay quyền làm mất hiệu lực phiên cũ ở yêu cầu kế tiếp. Không tự hạ quyền hoặc khóa tài khoản quản trị đang dùng. | AccountTest, SecurityReviewTest |
| YC16 | Quản trị đối chiếu dữ liệu | Ghi phiên bản và trường nghiệp vụ trước, sau cùng giao dịch. Không ghi mật khẩu. Hai phiên sửa từ cùng phiên bản chỉ một lần thành công. | AC-C05, checks/acceptance.py |
| YC17 | Vận hành khôi phục dữ liệu | Chứng thư thiếu, sai hoặc hết hạn bị từ chối. Phục hồi sang CSDL riêng, khớp nội dung từng bảng và tổng chi. | checks/tls.py, checks/restore.py |
| YC18 | PM làm việc trên điện thoại | Điều hướng, mở thẻ và sửa qua biểu mẫu không bắt buộc kéo thả. Không tràn toàn trang ở chiều rộng 360 px. Bảng dài có vùng cuộn riêng. | checks/browser.cjs |

## Tài liệu chi tiết

[AC nghiệp vụ](ac-core.md) · [AC hồ sơ dự án](ac-pm.md) · [AC điều lệ](ac-charter.md) · [AC đường găng](ac-plans.md) · [Sổ kết quả](../So-kiem-thu.xlsx).

## Phần cần chốt theo đơn vị sử dụng

- Với tổ chức cần phân tách quyền, tách quản lý dự án, kế toán và quản trị tài khoản thành ba quyền độc lập. Tiêu chí là PM không thể tự cấp quyền kế toán và không đọc dữ liệu ngoài dự án phụ trách.
- Với hợp đồng tính tiền theo giờ, phải quyết định cách đối chiếu phiếu giờ và đơn giá với hóa đơn. Tiêu chí là một phiếu chỉ được đưa vào đúng một đợt thanh toán và lưu được lịch sử điều chỉnh.
- Với khách hàng có nhiều công ty độc lập, cần cô lập dữ liệu từng công ty, thử chéo toàn bộ API và kiểm tra quyền ở cấp cơ sở dữ liệu.
- Với nhu cầu triển khai rộng, cần thử chuyển đổi dự phòng, cơ chế thu hồi chứng thư, xác thực tập trung, thông báo, tệp đính kèm, kết nối kho mã và tự động hóa phát hành. Các mục này chưa được nghiệm thu.
