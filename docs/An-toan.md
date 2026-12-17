# Kiểm kê gói phát hành

Ngày 18/12/2026, tập lệnh `checks/inventory.py` đọc trực tiếp gói `Quan-ly-Du-An.jar` phiên bản 1.1.0-rc3. Tập lệnh chạy ngoại tuyến, không khởi động ứng dụng và không kết nối cơ sở dữ liệu.

| Nội dung | Kết quả quan sát |
|---|---|
| SHA-256 của gói | `182160580b6d21cd86680949158ff8c4cab52c2706ef7541acd3eae7d2e81278` |
| Môi trường Java | JDK đóng gói 21, lớp ứng dụng phiên bản 65, máy kiểm tra dùng Java 21.0.8 |
| Phụ thuộc | 42 thư viện trong BOOT-INF/lib. Mỗi dòng kiểm kê có tên, phiên bản suy ra từ tên tệp, số byte và SHA-256 |
| Phạm vi đọc | 17.172 mục, gồm tệp ứng dụng và nội dung các thư viện lồng bên trong |
| Tệp nhạy cảm | Không phát hiện tên tệp bị chặn, khối khóa riêng PEM theo mẫu hoặc chuỗi băm bcrypt trong tài nguyên ứng dụng ngoài lớp Java |
| Cấu hình | Đối chiếu 23 giá trị có trong gói, bao gồm mTLS, xác thực tên máy chủ PostgreSQL, tham chiếu bí mật, thuộc tính cookie, phê duyệt độc lập và địa chỉ chạy thử |
| Chế độ thực hành | Đạt. Gói chứa H2 và thông tin đăng nhập mẫu công khai cho lớp học |
| Yêu cầu trình điều khiển PostgreSQL | Không đạt trên JAR thực hành. Tập lệnh trả mã thoát 1 khi thêm `--require-prod` |

## Chạy lại

Từ thư mục chứa `pom.xml`, dùng Python 3 và Java 21. Chỉ kiểm tra gói tin cậy do nhóm đóng gói.

```sh
mkdir -p target
python3 checks/inventory.py Quan-ly-Du-An.jar > target/inventory.json
python3 checks/inventory.py --require-prod Quan-ly-Du-An.jar > target/inventory-require-prod.json
```

Lệnh thứ hai là phép kiểm tra âm đối với JAR nộp trên lớp. Để kiểm tra gói dùng PostgreSQL, đóng gói với hồ sơ Maven `-Ppostgres`, truyền đường dẫn đến JAR vừa tạo cùng cờ `--require-prod`. Khi chạy phải kích hoạt hồ sơ Spring `prod` và cung cấp chứng thư, kho tin cậy cùng bí mật riêng theo [hướng dẫn triển khai](Trien-khai.md). Không đưa hồ sơ thực hành lên mạng dùng chung.

## Giới hạn bằng chứng

- Khi thiếu cấu hình bảo vệ bắt buộc, sai giá trị đối chiếu, thiếu thư viện bắt buộc hoặc gặp tài nguyên bị cấm, tập lệnh trả mã thoát khác 0. Đây là đối chiếu tĩnh trên nội dung gói. Biến môi trường, tham số dòng lệnh và tệp cấu hình bên ngoài có thể thay đổi hành vi khi khởi động.
- Mẫu nhận diện chỉ bao phủ một số định dạng tên tệp, khóa PEM và chuỗi băm. Mật khẩu mẫu được ghi nhận riêng. Không dùng mật khẩu mẫu cho tài khoản vận hành.
- Dấu vân tay SHA-256 cho phép so sánh hai bản sao. Để xác thực nguồn phát hành, cần đối chiếu với giá trị từ kênh phân phối đã xác minh.
- Đợt kiểm kê này không tra cứu dữ liệu lỗ hổng CVE, xác minh chữ ký nhà cung cấp hay đánh giá giấy phép. Trước khi bàn giao, cần kiểm tra riêng đúng gói và hình ảnh triển khai được chọn, kiểm tra việc từ chối kết nối khi thiếu chứng thư và xác thực quyền trên máy chủ đích.

## Đối chiếu bản triển khai RC3

Đã trích gói ứng dụng từ chính vùng chứa vừa chạy nghiệm thu, dùng lệnh `python3 checks/inventory.py --require-prod Quan-ly-Du-An-PostgreSQL.jar`. Kết quả đạt 23 đối chiếu cấu hình, có trình điều khiển PostgreSQL, 43 thư viện và 17.664 mục. SHA-256 của gói này là `989aee7c32e69e12a02dc965030fcfc6676e971ed80320cd10306dad5527d2c0`. Gói vẫn chứa mã khởi tạo demo. Dockerfile bắt buộc chạy với prod trong lệnh khởi động mặc định. Nếu chạy JAR riêng phải chỉ rõ `--spring.profiles.active=prod` và cấp cấu hình tương ứng.

Chạy `KH_TEST_DB=ephemeral python3 checks/release.py` với KH_KEYS và KH_PORT của môi trường thử. Phiên bản RC3 đã vượt kiểm tra trạng thái prod, mã CSRF, ba thuộc tính cookie, năm tiêu đề HTTP và tám đường dẫn yêu cầu đăng nhập. Đã chạy lại các phép thử TLS, phê duyệt và thu hồi phiên trong môi trường PostgreSQL 17. Đối chiếu tham khảo [OWASP ASVS](https://owasp.org/www-project-application-security-verification-standard/) và [Spring Security CSRF](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html). Phạm vi trên chưa đủ để kết luận tuân thủ toàn bộ ASVS.
