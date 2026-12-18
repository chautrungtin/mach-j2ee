# Quản trị việc sử dụng AI trong dự án

Áp dụng cho cả việc phát triển ứng dụng và công việc do PM giám sát. Hồ sơ là sổ kiểm soát nội bộ. Ứng dụng không gửi nội dung tới mô hình, không gọi API tính phí và không tự động thi hành đề xuất. Khung tham khảo là [NIST AI RMF](https://www.nist.gov/itl/ai-risk-management-framework). Đây là quy trình của nhóm, chưa được chứng nhận.

## Trách nhiệm và bằng chứng

| Bước | Người chịu trách nhiệm | Bằng chứng bắt buộc | Khi không đạt |
|---|---|---|---|
| Xác định phạm vi | PM | Mã việc, dự án, người chịu trách nhiệm, công cụ và phiên bản, mục đích, giới hạn sử dụng | Dừng nếu chưa có chủ sở hữu |
| Phân loại | Chủ dữ liệu | Nguồn được phép, phân loại, xác nhận đã thay thông tin cá nhân bằng dữ liệu giả | Chặn dữ liệu hạn chế. Không đưa khóa hoặc nội dung thật vào trường mô tả |
| Đặt tiêu chí | Chủ nghiệp vụ | Đầu ra đúng, sai số cho phép, trường hợp biên và tình huống phải từ chối | Viết lại tiêu chí nếu không thể kiểm chứng |
| Thực hiện | Người lập | Mã bản thay đổi, kết quả thử, dấu kiểm của đầu ra, mã nguồn tham chiếu | Cách ly bản chưa đạt, không phát hành |
| Đối chứng | Người kiểm tra khác người lập | Chạy lại bằng dữ liệu có đáp án độc lập. Ghi sai khác, cách tái hiện và bằng chứng mới | Từ chối, liên kết hồ sơ mới với mã cũ |
| Quyết định | Người được ủy quyền | Xác nhận tiêu chí, dữ liệu, kiểm tra của con người và lý do quyết định | Thiếu bất cứ xác nhận nào đều chặn phê duyệt |
| Phát hành | Vận hành và người duyệt | Bản kê khai, hai chữ ký độc lập, phương án quay lui và bản sao đã thử | Không đưa lên môi trường thật khi thiếu chữ ký hoặc sai dấu kiểm |
| Theo dõi | PM và QC | Phiên bản đang dùng, nhật ký lỗi, ngày xem lại, kết quả kiểm tra sau thay đổi | Tạm dừng khi sai nguồn, sai dữ liệu, đổi mô hình hoặc phát hiện rò rỉ |

Một người có thể giữ nhiều trách nhiệm trong đồ án. Người lập không xét duyệt đề xuất của chính mình. Lớp ứng dụng so sánh tên tài khoản đã xác thực và yêu cầu quyền quản trị trên toàn tổ chức. Hai tài khoản riêng vẫn có thể do một người kiểm soát. Khi bàn giao phải đối chiếu danh tính ngoài hệ thống, quản lý riêng quyền cấp lại mật khẩu và giao hai khóa ký cho hai người khác nhau.

## Cách ghi trong ứng dụng

1. Đăng nhập quản trị, chọn **Quản trị AI** và đúng dự án. Ghi mã việc trong tiêu đề, công cụ kèm phiên bản, người phụ trách, mục đích, mức rủi ro, loại dữ liệu, tiêu chí kiểm tra, kết quả và tài liệu đối chứng. Chỉ lưu mã tham chiếu đến kho bằng chứng có phân quyền.
2. Chọn mức thấp cho định dạng văn bản công khai, trung bình cho tổng hợp tiến độ và cao cho thay đổi mã, tài chính, quyền hay bảo mật. Khi không chắc chắn, dùng mức cao. Dữ liệu hạn chế bị từ chối ở máy chủ. Phân loại do người nhập khai báo, hệ thống không tự phát hiện nội dung nhạy cảm.
3. Người thứ hai dùng tài khoản quản trị riêng. Đối chiếu lại bản gốc và bằng chứng. Khi duyệt phải đánh dấu đủ ba xác nhận. Với mức cao, yêu cầu thêm xác nhận của chuyên gia nghiệp vụ tại kho bằng chứng và hai chữ ký khi phát hành. Đây là bước kiểm soát ngoài giao diện.
4. Hồ sơ chờ chỉ nhận duyệt hoặc từ chối. Hồ sơ đã duyệt có thể tạm dừng ngay bởi quản trị viên. Hồ sơ đã từ chối hoặc tạm dừng được giữ nguyên. Khi chỉnh sửa, lập hồ sơ khác và ghi mã liên kết. Mỗi quyết định lưu người thực hiện, thời điểm, nội dung, kết quả xác nhận và bằng chứng. Gửi lại phiên bản cũ nhận HTTP 409.
5. Mỗi tuần rà soát các hồ sơ rủi ro cao, công việc còn chờ, các khoản bị từ chối và bằng chứng không còn truy cập được. Ghi biên bản vào hồ sơ cuộc họp. Lịch rà soát do PM thực hiện. Danh sách dùng tối đa 50 dòng mỗi trang, bộ lọc theo dự án, trạng thái, mức rủi ro và từ khóa. Các chỉ số đầu trang phản ánh cả dự án.

### Ví dụ đối chứng

Với việc kiểm tra tổng chi, người lập dùng 20 khoản giả lập có cùng giá trị 999.999.999.999.999 đồng. Người duyệt tính tổng độc lập, kiểm tra khoản chưa duyệt bị loại và xác nhận tổng chính xác 19.999.999.999.999.980 đồng. Lưu mã ca thử, dấu kiểm tệp và ngày chạy. Sai một đồng cũng phải từ chối. Đối với nội dung văn bản, đối chiếu từng số liệu, trích dẫn, điều kiện và đối tượng nhận với tài liệu nguồn.

## Sự cố và quy trình kiểm tra lại

- Nếu lộ dữ liệu hoặc phát hiện sai quyền, dừng sử dụng kết quả, tạm dừng hồ sơ, báo chủ dữ liệu, cô lập bản sao và thu hồi khóa bị ảnh hưởng theo quy trình đơn vị. Không chép bí mật vào nhật ký.
- Với lỗi kết quả, lưu đầu vào giả lập, bản mong đợi, bản thực tế và bước tái hiện. Giao người sửa riêng, thêm ca hồi quy và yêu cầu người khác kiểm tra. Không sửa lịch sử để che sai lệch.
- PM thống kê tỷ lệ duyệt lần đầu, số hồ sơ bị tạm dừng, tỷ lệ sai qua đối chứng và thời gian chờ. Mỗi chỉ số cần ghi mẫu số và kỳ đo. Không coi số lần duyệt là bằng chứng duy nhất về chất lượng.
- Khi hết thời hạn lưu giữ theo chính sách đơn vị, chủ dữ liệu phê duyệt xử lý cả kho bằng chứng và bản sao. Ứng dụng chưa tự động xóa theo lịch. Chỉ dùng dữ liệu thử cho đến khi có chính sách lưu giữ, phân quyền và phản ứng sự cố được xác nhận.

## Kiểm soát bản phát hành

Ngay cả khi tất cả kiểm thử đều qua, trạng thái của bản kê khai vẫn là PENDING_EXTERNAL_REVIEW. Xem [quy trình chạy lại](Kiem-tra-1.2.md) và [ký duyệt độc lập](Ky-duyet.md). Người kiểm tra đọc kết quả thô và chạy lại phần quan trọng trong môi trường sạch trước khi ký. Tập lệnh đối chiếu dấu kiểm không chứng minh danh tính người chạy hoặc tính trung thực của nguồn nhật ký.
