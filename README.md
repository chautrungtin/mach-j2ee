# Quản lý Dự Án

Ứng dụng Spring Boot cho nhóm phát triển phần mềm. Mỗi dự án có điều lệ, gói công việc, ma trận trách nhiệm, lịch, hồ sơ điều hành, sổ chi và báo cáo tuần.

**Đồ án J2EE · Bản 1.2.0-rc1 · 18/12/2026**

[Xem báo cáo 30 trang](Bao-cao-Quan-ly-Du-An.pdf) · [Tải PDF](https://github.com/chautrungtin/mach-j2ee/raw/refs/heads/main/Bao-cao-Quan-ly-Du-An.pdf) · [Tải toàn bộ mã nguồn và báo cáo (.zip)](https://github.com/chautrungtin/mach-j2ee/archive/refs/heads/main.zip)

## [Mở bản demo trên Render](https://quan-ly-du-an-j2ee.onrender.com/)

Không cần cài đặt hoặc nhập mật khẩu. Nếu máy chủ đang nghỉ, lần mở đầu tiên có thể mất hơn một phút.

1. Chọn **Quản trị** để xem đủ 12 phân hệ. Trong **Tổng quan**, tìm dự án **Cổng dịch vụ khách hàng**.
2. Mở **Công việc**, lọc theo dự án rồi xem các việc phụ thuộc nhau trong **Kế hoạch**. Vào **Nhân sự** để đối chiếu khối lượng công việc theo tuần.
3. Mở **Rủi ro**, **Chi phí** và **Báo cáo tuần** cho cùng dự án để so sánh số liệu.
4. Đăng xuất rồi chọn **Thành viên** hoặc **Chỉ xem** để so sánh phạm vi dự án và quyền xem chi phí.

**Bản trực tuyến chỉ cho phép đọc**, kể cả với vai trò Quản trị. Dữ liệu mẫu nằm trong bộ nhớ H2 và được tạo lại khi máy chủ khởi động. Để thử thêm, sửa, duyệt chi hoặc đổi mật khẩu, hãy chạy bản cục bộ bên dưới. Hướng dẫn kèm mã QR nằm ở trang 29 của báo cáo.

Render chạy [mã nguồn f61efa9](https://github.com/chautrungtin/mach-j2ee/tree/f61efa984d04008e4960735fdcea94381acd7d4c) với [Dockerfile.showcase](Dockerfile.showcase) và hai hồ sơ Spring `demo,showcase`. Cả 1.833 ca kiểm thử đều đạt khi triển khai, bao gồm kiểm tra chặn ghi trên bản trực tuyến.

![Tổng quan dự án](docs/tong-quan.png)

## Chạy thử trên máy

Cài JDK 21. Lần đầu cần mạng để Maven Wrapper tải thư viện từ Maven Central. Chế độ thực hành không cần Docker hay Node.js.

```sh
git clone https://github.com/chautrungtin/mach-j2ee.git
cd mach-j2ee
./mvnw clean verify
java -jar target/kehoach-1.2.0-rc1.jar
```

Windows dùng `mvnw.cmd clean verify`. Mở [ứng dụng trên máy](http://127.0.0.1:8186). Trong IntelliJ IDEA, mở thư mục chứa pom.xml, chọn JDK 21 rồi chạy **Quản lý Dự Án - Build, Test, Run** để Maven kiểm thử, đóng gói và khởi động ứng dụng. Thư mục làm việc quyết định vị trí lưu data/kehoach.mv.db. Dừng bằng Ctrl+C trước khi sao chép tệp H2. Khi nâng cấp hãy sao lưu trước. Dữ liệu thực hành gồm 6 dự án, 48 việc, 8 nhân sự và 13 loại hồ sơ dự án.

| Vai trò thực hành | Quyền |
|---|---|
| admin | Quản trị tài khoản, dự án, kế hoạch, nguồn lực, chi phí và phê duyệt |
| member | Đọc dự án được cấp, cập nhật trạng thái và giờ thực tế của việc mình làm, tạo phiếu giờ, bình luận và vướng mắc |
| viewer | Đọc trong phạm vi được cấp. Không có ngân sách, đơn giá, khoản chi hay nhật ký nội bộ |

Các nút đăng nhập nhanh dùng mật khẩu mẫu `DuAn@2026` khi khởi tạo. Chỉ dùng demo trên máy cá nhân với dữ liệu giả. Hồ sơ prod dùng PostgreSQL, chứng thư hai chiều, tài khoản quản trị khởi tạo riêng và quy tắc xét duyệt độc lập. Hãy tạo thêm quản trị viên thứ hai trước khi duyệt giao dịch.

## Kịch bản trình bày

1. Mở Cổng dịch vụ khách hàng trong Dự án. Xem mục tiêu, phạm vi và phân công RACI ở cuối trang Kế hoạch. Xem ai thực hiện, ai chịu trách nhiệm cuối cùng, ai cần được tham vấn và ai nhận thông tin.
2. Chốt một bản gốc. Thêm quan hệ phụ thuộc giữa hai việc. Đổi ngày hoặc giờ dự kiến và kiểm tra chênh lệch. Thử nối chiều ngược lại để kiểm tra ngăn vòng lặp.
3. Mở Công việc. Lọc việc theo ưu tiên và hạn, chuyển giữa bảng, danh sách và lịch. Kéo thẻ sang Chờ duyệt hoặc mở biểu mẫu để đổi trạng thái bằng bàn phím.
4. Tạo đợt phát triển, phiếu giờ, yêu cầu thay đổi và biên bản nghiệm thu trong Hồ sơ dự án. Xem xét và ghi lý do trước khi phê duyệt. Giờ đã duyệt và trường giờ thực tế trên thẻ là hai số liệu đối chiếu riêng.
5. Trong Nhân sự, thêm ngày nghỉ để kiểm tra năng lực theo tuần. Trong Rủi ro, mở ô 3 × 5 của Quản lý kho hàng để xem phương án mượn máy quét.
6. Kiểm tra khoản chi đã duyệt. Khóa kỳ lưu đơn giá, hạn chế sửa lịch và không thể hoàn tác trên giao diện. Chỉ thực hành khóa trên cơ sở dữ liệu riêng.
7. Báo cáo tuần dùng trạng thái hiện tại. Ngày đã chọn xác định danh sách quá hạn và cửa sổ bảy ngày sắp tới. Xuất HTML hoặc in PDF. Báo cáo quản trị có dữ liệu tài chính, chỉ chuyển đến người có quyền.

![Báo cáo điều hành](docs/bao-cao-tuan.png)

## Mã nguồn, kiểm thử và vận hành

- [Yêu cầu và đối chiếu thị trường](docs/Yeu-cau.md) · [Kiểm định](docs/Kiem-dinh.md) · [Sổ kiểm thử](So-kiem-thu.xlsx)
- [Nghiệp vụ chính](docs/ac-core.md) · [Hồ sơ dự án](docs/ac-pm.md) · [Điều lệ và trách nhiệm](docs/ac-charter.md) · [Lịch và đường găng](docs/ac-plans.md)
- [Thuyết minh kỹ thuật (HTML)](docs/bao-cao.html) · [Triển khai và phục hồi](docs/Trien-khai.md)
- [Java](src/main/java/vn/kehoach) · [Giao diện](src/main/resources/static) · [Kiểm thử JUnit](src/test/java/vn/kehoach) · [Kiểm tra thực địa](checks)
- Hệ thống dùng Java 21, Spring Boot 3.5.16, Spring MVC, Spring Security, Spring JDBC. Logo SVG nằm tại [logo.svg](src/main/resources/static/logo.svg). Biểu tượng giao diện từ [Lucide](src/main/resources/static/lucide-license.txt).

Bản 1.2.0-rc1 phục vụ một đơn vị. Tách cơ sở dữ liệu theo môi trường. Không dùng chung một phiên bản cho nhiều khách hàng độc lập. Các phép đo cục bộ không bảo đảm mức dịch vụ trên hạ tầng khác.

## Hồ sơ thử nghiệm RC3

Xem [kết quả và điều kiện nghiệm thu](docs/Kiem-dinh.md#cập-nhật-nghiệm-thu-rc3-ngày-18122026), [phân quyền](docs/Phan-quyen.md), [kiểm tra gói](docs/An-toan.md), [tải hỗn hợp](docs/Tai-hon-hop.md) và [chuyển dự phòng](docs/Phuc-hoi.md). Gói chạy trên lớp dùng H2. Gói PostgreSQL phải được tạo bằng Maven với `-Ppostgres` và chạy với hồ sơ Spring `prod` theo [quy trình triển khai](docs/Trien-khai.md).

## Phiên bản 1.2.0-rc1

Mở **Quản trị AI** bằng tài khoản quản trị và chọn dự án. Người lập không được tự xét duyệt, kể cả ở bản thực hành. Tạo thêm tài khoản quản trị thử và mở cửa sổ riêng cho người kiểm tra. Mọi dữ liệu trong bản thực hành phải là dữ liệu giả.

- [Quy trình kiểm soát và trách nhiệm](docs/Quan-tri-AI.md)
- [Kết quả kiểm tra, tái lập và triển khai TLS lai](docs/Kiem-tra-1.2.md)
- [Ký duyệt bản kê khai bằng hai khóa độc lập](docs/Ky-duyet.md)

Gói H2 mặc định chạy HTTP trên máy cá nhân. Chỉ cấu hình triển khai riêng prod,hybrid mới buộc trao đổi khóa lai trên cả hai kết nối.
