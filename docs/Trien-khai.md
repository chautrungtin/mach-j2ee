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

Lệnh đầu phải trả thông tin phiên chưa đăng nhập, lệnh sau phải bị từ chối do thiếu chứng thư. Dùng trình duyệt thử nghiệm riêng, tin cậy CA công khai `portal.crt`, nhập `device.p12` bằng mật khẩu trong `device.password`. Mở [trang đăng nhập](https://localhost:8443), chọn chứng thư workstation. Hồ sơ prod chỉ khởi tạo một tài khoản quản trị, mật khẩu ngẫu nhiên lưu trong private/admin.password. Đổi mật khẩu ngay khi nhận, đăng nhập lại rồi tạo một quản trị viên khác để phê duyệt độc lập. Người tạo và người chỉnh sửa gần nhất không được xét duyệt khoản chi, phiếu giờ, thay đổi, chất lượng hay bàn giao do mình chuẩn bị. Hồ sơ demo cho phép trình diễn quy trình với một người. Giữ kín thư mục này vì có cả khóa ký CA. Chứng thư lá hết hạn sau 90 ngày.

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

## Nâng cấp từ 1.0.0-rc1

Sao lưu trước, dừng ứng dụng cũ và thử bản nâng cấp trên bản sao cô lập. Cấu hình Compose sử dụng biến KH_PORT, mặc định 8443. Dùng đúng tên dự án Compose của bản cài đặt. Với PostgreSQL đã khởi tạo, chạy lệnh sau từ thư mục gốc khi dịch vụ db đang hoạt động và ứng dụng đã dừng.

```sh
docker compose -f deploy/compose.yaml exec -T -u postgres db pg_dump -Fc kehoach > "$KH_KEYS/private/pre-1.1.dump"
./deploy/migrate.sh
docker compose -f deploy/compose.yaml up -d --build
```

Thủ tục chạy SQL theo giao dịch, không thay đổi mật khẩu DB cũ. Các khoản chi cũ mặc định đã duyệt. Dữ liệu cũ thiếu danh tính người lập, cần đối chiếu trước khi xét lại. Tài khoản dùng chung ngoài quản trị không tự chuyển thành tài khoản cá nhân. Tạo lại theo danh sách nhân viên đã xác nhận. Kiểm tra ngày đóng sổ, số dư, quyền dự án và khả năng đăng nhập. Muốn quay lại, phục hồi bản sao trước nâng cấp vào cơ sở dữ liệu riêng rồi chuyển cấu hình về bản cũ. Không dùng lệnh xóa volume để nâng cấp.

## Kiểm tra độc lập

Trên hệ thống QA mới, đặt KH_KEYS, KH_PORT và tên dự án Compose bắt đầu bằng machqa. Để tránh dùng nhầm dữ liệu, chỉ chạy các thao tác ghi ở môi trường dùng một lần. Không đặt đường dẫn khóa trong kho mã.

```sh
python3 checks/tls.py
python3 checks/postgres.py
KH_TEST_DB=ephemeral python3 checks/acceptance.py
python3 checks/restore.py machqa3
```

Kiểm thử chứng thư cần OpenSSL hỗ trợ tùy chọn -not_before và -not_after. Lệnh thử tạo chứng thư tạm với cùng khóa thiết bị để kiểm tra cấp lại, chưa thay khóa đang dùng của đơn vị. Kịch bản acceptance tạo hai phiên quản trị và dữ liệu thử, giữ lại dữ liệu để phục vụ đối chiếu. Kịch bản phục hồi chỉ xử lý bản sao đáng tin cậy do chính nó vừa tạo trong bộ nhớ. Nó tạo cơ sở dữ liệu mới tên restore kèm mã ngẫu nhiên và đối chiếu dấu kiểm theo dòng. Chạy lúc không có ghi đồng thời. Bản sao lưu thường kỳ cần được mã hóa và có chính sách lưu giữ riêng. Xem [pg_dump](https://www.postgresql.org/docs/17/app-pgdump.html) và [pg_restore](https://www.postgresql.org/docs/17/app-pgrestore.html).

## Luân chuyển chứng thư

1. Kiểm kê định danh thiết bị, máy chủ, người nhận, thời hạn và chuỗi cấp. Tách khóa CA khỏi máy chủ ứng dụng.
2. Cấp cặp khóa mới và chứng thư đúng tên máy, chứng thư ứng dụng kết nối DB phải có CN kehoach_app. Phân phối khóa riêng bằng kênh quản lý bí mật. Khi thay CA, duy trì cả CA cũ và mới trong khoảng chuyển tiếp đã được duyệt.
3. Trên bản sao triển khai, cập nhật cặp khóa PostgreSQL, PKCS12 của máy chủ, kho tin cậy và chứng thư thiết bị. Nạp lại dịch vụ theo quy trình vận hành. Kiểm tra xác thực hai đầu và xác nhận quyền truy cập.
4. Chuyển từng nhóm thiết bị, thu hồi chứng thư cũ, thử từ chối thiết bị đã thu hồi và lưu biên bản. Nếu thiết bị mới bị từ chối, trở lại bộ chứng thư còn hiệu lực theo kế hoạch khôi phục. Cấu hình hiện tại không tự quản lý danh sách thu hồi.

## Kết quả trên máy thử

Đã kiểm tra TLS 1.3 trên localhost, từ chối năm tình huống chứng thư, chấp nhận chứng thư cấp lại. Phục hồi bản sao vào cơ sở dữ liệu mới cùng máy chủ PostgreSQL và đối chiếu 21 bảng. Chưa diễn tập hỏng máy chủ, mất vùng lưu trữ, thu hồi thiết bị thật hoặc chuyển vùng phục vụ.
