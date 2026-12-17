# Mạch · Quản lý dự án công nghệ thông tin

Ứng dụng web cho nhóm triển khai nhiều dự án. Theo dõi tiến độ công việc, khả năng nhận việc theo tuần, chi phí và rủi ro từ một danh mục chung.

![Tổng quan](docs/tong-quan.png)

## Chạy trên máy cá nhân

Cài JDK 21. Lần đầu Maven Wrapper cần mạng để tải Maven và thư viện. Không cần cài Node hay máy chủ cơ sở dữ liệu cho chế độ thực hành.

```sh
git clone https://github.com/chautrungtin/mach-j2ee.git
cd mach-j2ee
./mvnw clean verify
java -jar target/kehoach-1.0.0-rc1.jar
```

Trên Windows dùng `mvnw.cmd clean verify`. Mở [Mạch trên máy này](http://127.0.0.1:8186), chọn vai trò để vào dữ liệu mẫu. Dừng ứng dụng bằng Ctrl+C. Lần chạy tiếp theo tại cùng thư mục sẽ đọc lại tệp H2 trong data. Khi nhập dữ liệu thực hành mới, nên sao lưu thư mục này lúc ứng dụng đã tắt.

| Nút đăng nhập | Tài khoản mẫu | Quyền trong danh mục chung |
|---|---|---|
| Quản trị | admin | Xem, tạo, sửa, xóa nghiệp vụ |
| Thành viên | member | Xem danh mục và sửa công việc |
| Chỉ xem | viewer | Xem và xuất CSV |

Mật khẩu mẫu dùng chung là `DuAn@2026`. Chỉ sử dụng chế độ demo trên localhost với dữ liệu giả lập. Cả ba vai trò đọc được đơn giá và kinh phí. Chưa tách quyền theo dự án.

## Kịch bản trình bày

1. Xem 6 dự án, 48 công việc và 8 nhân sự. Mở Cổng dịch vụ khách hàng. Năm trong tám việc đã xong, tương ứng 63% sau khi làm tròn.
2. Mở bảng Công việc, chuyển sang danh sách hoặc tiến độ hai tuần. Kéo thẻ sang Chờ duyệt. Trên điện thoại có thể mở thẻ để đổi trạng thái. Lưu số giờ thực tế.
3. Chọn Nhân sự và chuyển tuần để so lịch toàn nhóm. So tổng giờ phân bổ trên mọi dự án với số giờ mỗi người có thể làm.
4. Trong Rủi ro, chọn ô 3 × 5 của dự án Quản lý kho hàng. Xem phương án mượn máy quét và người xử lý.
5. Mở Chi phí, đối chiếu hai khoản của Cổng dịch vụ khách hàng, tổng 18 triệu trên ngân sách 320 triệu. Xuất CSV. Chi phí nhân sự ước tính được trình bày riêng.
6. Kiểm tra Nhật ký. Mở cùng một công việc trong hai cửa sổ, sửa và lưu ở cửa sổ thứ nhất, sau đó lưu cửa sổ thứ hai để kiểm tra cảnh báo xung đột phiên bản.

![Bảng công việc](docs/cong-viec.png)

## Kiến trúc và kiểm tra

- Java 21, Spring Boot 3.5.16, Spring MVC, Spring Security và Spring JDBC. Giao diện HTML, CSS và JavaScript dùng chung nguồn với REST API. Biểu tượng trích từ [Lucide](src/main/resources/static/lucide-license.txt).
- [Tầng nghiệp vụ](src/main/java/vn/kehoach/domain) gồm bộ điều khiển HTTP, dịch vụ giao dịch, các bản ghi đầu vào và lớp truy cập SQL. [Lược đồ](src/main/resources/schema.sql) chứa năm bảng nghiệp vụ và nhật ký. Dữ liệu thay đổi cùng nhật ký trong một giao dịch.
- [Kiểm thử tích hợp](src/test/java/vn/kehoach/PortfolioTest.java) chạy với H2 trong bộ nhớ bằng `./mvnw test`. [Kết quả và kế hoạch nâng cấp](docs/Kiem-dinh.md).
- [Chạy thử PostgreSQL 17 với TLS hai chiều](docs/Trien-khai.md). Sau khi hệ thống Docker sẵn sàng, có thể chạy `python3 checks/postgres.py` trong cùng phiên có KH_KEYS. Chỉ chạy ở môi trường nghiệm thu. Phép thử tạo rồi xóa một dự án và để lại nhật ký.
- Để tăng số máy ứng dụng cần chia sẻ phiên hoặc định tuyến theo phiên, kiểm soát tổng số kết nối PostgreSQL, phân trang API và kiểm tra tải. Bản này phục vụ học tập và nghiệm thu nội bộ.
