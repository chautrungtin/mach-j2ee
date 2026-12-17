# Tải đọc và ghi đồng thời

## Cách lặp lại

Từ thư mục gốc của dự án, dùng JDK 21 và Python 3.10 trở lên.

```sh
python3 checks/mixed.py Quan-ly-Du-An.jar --rounds 60
```

Công cụ khởi động một tiến trình Java riêng với bộ nhớ heap tối đa 512 MB. Máy chủ chỉ lắng nghe tại 127.0.0.1 trên cổng do hệ điều hành cấp. Hồ sơ demo dùng H2 lưu tệp trong thư mục tạm. Chế độ hai người xét duyệt được bật bằng `app.dual-approval=true`. Công cụ tạo tài khoản duyệt thử với mật khẩu ngẫu nhiên, tự thu hồi thư mục khi kết thúc và giữ nguyên dữ liệu của ứng dụng đang mở.

Nếu có kết quả ngoài dự kiến, quá trình dừng với mã thoát khác 0. Khi mọi đối chiếu đều đạt, chương trình in kết quả JSON gồm mã SHA-256 của JAR, số yêu cầu, độ trễ và trạng thái dữ liệu trước và sau khi khởi động lại.

## Kịch bản

Dùng 24 phiên đăng nhập riêng với bốn tài khoản thử. Mục tiêu là mỗi giây một đợt. Các phiên chờ nhau rồi gửi yêu cầu cùng lúc. Đợt sau chỉ bắt đầu khi yêu cầu chậm nhất của đợt trước hoàn tất. Có 60 đợt. Đây là phép đo theo đợt trên bộ dữ liệu mẫu ban đầu gồm 48 việc. Bài đo danh mục 10.000 việc trên PostgreSQL được mô tả riêng trong [biên bản kiểm định](Kiem-dinh.md).

| Phiên | Thao tác trong mỗi đợt | Điều kiện đạt |
|---|---|---|
| 12 phiên xem | Đọc tổng quan, trang việc theo dự án, việc ưu tiên cao, kế hoạch, tải nhân sự và hồ sơ. Mỗi nhóm có 2 lượt trong một đợt. | Chỉ thấy dự án được giao. Không lộ ngân sách, đơn giá, dự toán, khoản chi và nhật ký qua các trường đã kiểm tra. |
| 4 phiên quản trị | Cộng 0,25 giờ vào bốn việc khác nhau. | Cả bốn bản ghi tăng đúng một phiên bản và đúng số giờ. |
| 4 phiên thành viên | Cùng sửa một việc từ cùng phiên bản. | Một yêu cầu thành công. Ba yêu cầu còn lại nhận HTTP 409. Tổng giờ chỉ tăng một lần. |
| 2 phiên tài chính | Quản trị lập một khoản chi. Người duyệt độc lập duyệt khoản của đợt trước. | Khoản mới chờ duyệt, khoản cũ được duyệt đúng mã. Người lập thử tự duyệt trước khi đo và phải bị chặn. |
| 2 phiên thành viên | Mỗi phiên thêm một bình luận vào việc đang cập nhật. | Mỗi bình luận ghi đúng tài khoản, nhận trạng thái đã ghi sổ và xuất hiện sau khi đọc lại qua các trang. |

Các phép đọc đối chiếu đúng mã dự án, mã năm việc đầu, toàn bộ việc ưu tiên cao, tám mã việc trong kế hoạch và tập mã nhân sự theo quyền. Danh sách hồ sơ phải có ít nhất 13 dòng và từng dòng phải thuộc dự án. Bài kiểm tra từ chối kết quả rỗng khi bộ mẫu có dữ liệu.

## Ngưỡng kiểm tra

Trước lượt đo xác nhận, nhóm đặt mục tiêu p95 dưới 500 ms cho lần đọc, dưới 750 ms cho lần ghi thành công và dưới 750 ms cho phản hồi xung đột. Mọi mã HTTP ngoài dự kiến, cập nhật bị mất hoặc sai lệch dữ liệu sau khi khởi động lại đều làm ca kiểm tra thất bại. Đây là ngưỡng thử cục bộ.

Thời gian tính từ khi gửi yêu cầu HTTP đến khi nhận xong phần thân. Mẫu loại trừ khởi động, đăng nhập, nhập dữ liệu chuẩn bị, thao tác tự duyệt bị từ chối và truy vấn đối chiếu. Sau khi sắp thời gian tăng dần, phân vị p lấy phần tử thứ ⌈p × n⌉ với n là số mẫu của từng nhóm.

## Kết quả thực nghiệm

Ngày 18/12/2026, bản RC3 hoàn thành 60 đợt trong 59,02 giây tính từ đợt đầu đến phản hồi cuối cùng. Trong 1.440 yêu cầu có 1.080 phản hồi HTTP 200, 180 phản hồi HTTP 201 và 180 phản hồi HTTP 409 đúng kịch bản. Không có lỗi ngoài dự kiến.

| Nhóm | Số mẫu | p50 (ms) | p95 (ms) | p99 (ms) |
|---|---:|---:|---:|---:|
| Đọc | 720 | 11,80 | 19,69 | 29,59 |
| Ghi thành công | 540 | 13,66 | 22,33 | 44,53 |
| Từ chối phiên bản cũ | 180 | 12,95 | 23,84 | 65,28 |

Cả ba nhóm đều đạt ngưỡng. Trước và sau khi dừng có kiểm soát rồi khởi động lại JVM, cả năm việc đều có phiên bản 60 và tăng 15 giờ mỗi việc. Đối chiếu đủ 120 bình luận trên hai trang, 60 khoản đã duyệt và một khoản còn chờ. Tổng chi tăng đúng 9.001.770 đồng. Mã SHA-256 của JAR là `182160580b6d21cd86680949158ff8c4cab52c2706ef7541acd3eae7d2e81278`.

## Giới hạn

Hai lượt chạy cục bộ có thời gian chồng lấn một phần trên cùng máy, dùng hai thư mục tạm riêng. Bảng trên ghi lượt xác nhận với đầy đủ kiểm tra mã bản ghi. Cách chờ phiên chậm nhất ở mỗi đợt giới hạn tải khi máy chủ phản hồi chậm. Kết quả này không đo ngưỡng bão hòa, độ trễ trên mạng khách hàng, hiệu năng PostgreSQL hoặc khả năng phục hồi sau mất điện. Cần kiểm tra riêng các tình huống đó trên hạ tầng đích.
