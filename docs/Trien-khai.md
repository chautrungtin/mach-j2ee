# Triển khai thử trên PostgreSQL 17

Môi trường nghiệm thu chạy trên một máy. Trình duyệt xác thực máy chủ HTTPS qua CA `portal`. Máy chủ yêu cầu chứng thư thiết bị, sau đó kiểm tra tài khoản và mật khẩu. Ứng dụng xác thực tên máy chủ `db` theo [hướng dẫn pgJDBC](https://jdbc.postgresql.org/documentation/ssl/). PostgreSQL yêu cầu đồng thời SCRAM-SHA-256 và chứng thư có CN trùng tên tài khoản `kehoach_app` do CA `storage` cấp. Xem [cách PostgreSQL kiểm tra chứng thư](https://www.postgresql.org/docs/current/auth-cert.html) và [tùy chọn clientcert của pg_hba.conf](https://www.postgresql.org/docs/current/auth-pg-hba-conf.html).

## Khởi tạo một lần

Cần Docker Compose v2, OpenSSL 3, keytool của JDK 21 và htpasswd hỗ trợ bcrypt. Chạy từ thư mục chứa pom.xml. Chọn một đường dẫn mới, ngoài kho mã, trên ổ đĩa mã hóa.

```sh
export KH_KEYS="$HOME/kehoach-acceptance"
./deploy/bootstrap.sh
docker compose -f deploy/compose.yaml config --quiet
docker compose -f deploy/compose.yaml up -d --build
docker compose -f deploy/compose.yaml ps -a
```

Dịch vụ `keys` kết thúc với mã 0 sau khi chép bí mật vào hai volume riêng. PostgreSQL chỉ tham gia mạng nội bộ. Cổng HTTPS chỉ lắng nghe trên máy cục bộ. Ứng dụng chạy hồ sơ `prod`, khởi tạo cơ sở dữ liệu trống. SQL trong thư mục khởi tạo chỉ có hiệu lực khi volume dữ liệu còn trống.

## Kiểm tra kết nối

```sh
cd "$KH_KEYS/private"
curl --fail --cacert portal.crt --cert device.crt --key device.key https://localhost:8443/api/session
curl --fail --cacert portal.crt https://localhost:8443/api/session
```

Lệnh đầu phải trả thông tin phiên chưa đăng nhập, lệnh sau phải bị từ chối do thiếu chứng thư. Dùng trình duyệt thử nghiệm riêng, tin cậy CA công khai `portal.crt`, nhập `device.p12` bằng mật khẩu trong `device.password`. Mở [trang đăng nhập](https://localhost:8443), chọn chứng thư workstation. Các tài khoản admin, member và viewer có mật khẩu ngẫu nhiên trong tệp cùng tên đuôi `.password` ở thư mục private. Giữ kín thư mục này vì có cả khóa ký CA. Chứng thư lá hết hạn sau 90 ngày.

Tạo dự án thử rồi kiểm tra kênh kết nối ở thư mục gốc dự án.

```sh
docker compose -f deploy/compose.yaml exec -u postgres db psql -d kehoach -c \
  "SELECT usename, ssl, version, client_dn FROM pg_stat_ssl JOIN pg_stat_activity USING(pid) WHERE usename='kehoach_app'"
```

Mọi dòng phải có ssl bằng t và client_dn chứa CN=kehoach_app. Thử từ chối đăng nhập sai mật khẩu, kiểm tra quyền ba vai trò, đổi phiên bản bản ghi đồng thời, khởi động lại rồi đối chiếu dữ liệu. Tài khoản dịch vụ chỉ có quyền đọc và thêm với bảng events.

## Vận hành

- Đặt lại KH_KEYS trỏ đúng thư mục cũ cho mỗi phiên dòng lệnh. Dùng `docker compose -f deploy/compose.yaml down` để dừng và giữ dữ liệu. Không thêm tùy chọn xóa volume.
- Trước nâng cấp, sao lưu bằng `docker compose -f deploy/compose.yaml exec -T -u postgres db pg_dump -Fc kehoach > ban-sao.dump` tại vị trí được bảo vệ. Mã hóa bản sao và thử khôi phục vào máy cô lập với các vai trò tương ứng. Chạy migration có đánh phiên bản bằng quyền quản trị. Thay tệp mật khẩu trên đĩa sẽ không tự đổi mật khẩu trong PostgreSQL đã khởi tạo.
- Trước khi mở cho khách hàng, cấp chứng thư theo tên miền và từng thiết bị qua hạ tầng khóa công khai của đơn vị, thiết lập thu hồi, luân chuyển khóa và đưa bí mật vào kho chuyên dụng. Xóa thông tin ban đầu sau khi bàn giao an toàn và thay mật khẩu. Kiểm soát cả quyền quản trị Docker, volume bí mật và bản sao lưu.
- Mỗi phiên bản ứng dụng dùng tối đa 12 kết nối. Khi tăng số bản chạy, tính tổng hạn mức, chừa kết nối cho vận hành, bổ sung lưu phiên dùng chung và bộ cân bằng tải chuyển tiếp TLS. Chạy đo tải và diễn tập chuyển đổi dự phòng trước khi cam kết mức dịch vụ.

Đã kiểm tra cấu hình Compose và khởi tạo chứng thư cục bộ. Cần chạy toàn bộ kiểm tra kết nối trên máy có Docker hoạt động trước khi ký nghiệm thu.
