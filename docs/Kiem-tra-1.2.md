# Kiểm tra bản 1.2.0-rc1

## Kết quả ngày 18/12/2026

| Phạm vi | Bằng chứng | Giới hạn |
|---|---|---|
| Build | Qua MCP của IntelliJ IDEA 2025.3 và trong Docker, mỗi môi trường đạt 1.832 kiểm thử, 0 lỗi, 0 bỏ qua. Trong đó 29 ca về quản trị và 20 ca về cấu hình truyền tin | Không cộng hai lần cùng bộ kiểm thử. Sổ Excel hiện có 1.715 ca của các phân hệ trước |
| Giao diện | 11 màn hình cũ và màn hình Quản trị AI, ba kích thước. Kiểm tra bàn phím, phản hồi muộn, gửi lặp, cuộn ngang và tùy chọn giảm chuyển động | Chrome trên máy kiểm thử, chưa bao phủ thiết bị thật |
| Quy trình | Hai phiên quản trị, kiểm tra tự duyệt, sai phiên bản, phân quyền đọc, lưu lịch sử và tạm dừng. Đối chiếu trên H2 và PostgreSQL 18 | Tách tài khoản chưa chứng minh tách người vận hành |
| Trao đổi khóa | Temurin 25.0.5.1, PostgreSQL 18 trixie và OpenSSL 3.6.3. Hai đầu HTTPS và PostgreSQL chấp nhận TLS 1.3 X25519MLKEM768 với TLS_AES_256_GCM_SHA384. Kết nối chỉ hỗ trợ X25519 ở TLS 1.3 và TLS 1.2 đều thất bại | Chứng thư RSA vẫn là chữ ký cổ điển. Chưa đo tương thích với thiết bị khách hàng |
| Phục hồi | Cụm thử PostgreSQL 17, dự phòng và kiểm tra 0,585 giây. Phục hồi và đối chiếu 1,681 giây. Khớp 21.121 dòng, 23 bảng và 10 bộ đếm. Tệp sai khóa hoặc bị sửa bị từ chối | Ba phiên cùng máy vật lý, chưa mô phỏng chuyển dịch vụ web |
| Tải | 24 phiên trên H2 với 60 đợt. 720 lượt đọc p95 23,34 ms. 540 lần ghi p95 25,47 ms. 180 xung đột chủ đích p95 25,44 ms. Dữ liệu khớp sau khởi động lại | Không dùng số đo làm cam kết cho PostgreSQL |
| Kiểm kê và ký | Kiểm tra cả gói thực hành và PostgreSQL. Bảy phép thử chữ ký ML-DSA-65 bằng khóa tạm đạt | Chưa có chữ ký thật, chưa có kiểm định CVE và giấy phép độc lập |

Bản kê khai được tạo trên máy kiểm thử, định danh SHA-256 `3e0ef7728931c1811cc1392d7f94a81534ce93c8b9d7ded86d99d1bc057e5ebd`. Tệp và khóa người ký cần được quản lý ngoài kho công khai. Mỗi lần dựng lại có thể sinh dấu kiểm khác. Trạng thái hiện tại chờ duyệt độc lập.

## Dựng lại trong thư mục mới

Sử dụng JDK 21, Maven Wrapper, OpenSSL 3.6, Python 3 có hỗ trợ TLS lai, Chrome, Node với Playwright và Docker cục bộ. Chỉ dùng dữ liệu thử. Chuẩn bị trước các ảnh cần thiết, gồm postgres:17-bookworm dùng riêng cho diễn tập. Không xóa target của thư mục đang có bằng chứng. Các lệnh sau dùng Bash hoặc Zsh từ một bản sao mới của kho mã.

```sh
set -e
python3 checks/evidence.py begin
./mvnw verify
python3 checks/inventory.py target/kehoach-1.2.0-rc1.jar >target/demo-inventory.json
python3 checks/signoff.py selftest >target/signoff.log
python3 checks/recovery_drill.py >target/recovery.json
export KH_TEST_DB=ephemeral KH_UI_PORT=18191
java -jar target/kehoach-1.2.0-rc1.jar --server.port=18191 '--spring.datasource.url=jdbc:h2:mem:isolated;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1' >target/ui-server.log 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true' EXIT
sleep 8
for suite in motion governance browser; do node checks/$suite.cjs >target/$suite.log 2>&1; done
kill "$pid"
trap - EXIT
```

## Cấu hình truyền tin lai

Giữ môi trường PG17 hiện có tách biệt. Bộ ghép `deploy/hybrid.yaml` dùng volume PG18 riêng, Java 25 với nhà cung cấp hỗ trợ nhóm lai và hồ sơ prod,hybrid. Không trỏ PG18 trực tiếp vào vùng dữ liệu PG17. Dùng sao lưu và di chuyển logic có đối chiếu nếu chuyển phiên bản. Khi nâng cấp một cụm hybrid đã có dữ liệu, sao lưu, dừng ứng dụng rồi đặt KH_HYBRID=1 trước khi chạy deploy/migrate.sh. Kiểm tra đúng COMPOSE_PROJECT_NAME.

Chỉ trong phép thử máy cục bộ, tạo thêm tệp ánh xạ cổng DB vào loopback để đo bằng OpenSSL. Không ghép tệp này khi triển khai. Kiểm tra các cổng chưa có dịch vụ khác sử dụng. Dùng thư mục khóa mới trên ổ đĩa bảo vệ, ngoài kho Git.

```sh
export KH_KEYS="$HOME/kehoach-qa-$(date +%s)" KH_PORT=38443 KH_DB_TEST_PORT=35432
export KH_TEST_DB=ephemeral COMPOSE_PROJECT_NAME=machqahybtest
export COMPOSE_FILE=deploy/compose.yaml:deploy/hybrid.yaml:target/qa-db-port.yaml
cat >target/qa-db-port.yaml <<'YAML'
services:
  db:
    networks: [backend, edge]
    ports: ["127.0.0.1:35432:5432"]
YAML
./deploy/bootstrap.sh
docker compose up -d --build
docker compose cp app:/opt/kehoach/app.jar target/postgres.jar
python3 checks/inventory.py --require-prod target/postgres.jar >target/prod-inventory.json
sleep 8
(
 python3 checks/hybrid.py &&
 python3 checks/tls.py &&
 python3 checks/release.py &&
 python3 checks/acceptance.py
) >target/hybrid.log 2>&1
docker compose stop
python3 checks/evidence.py collect
python3 checks/evidence.py verify
```

Dừng và xem nhật ký nếu một lệnh lỗi. Sau khi kiểm tra, giữ riêng biên bản, thu hồi khóa và dữ liệu thử theo quy trình quản lý bí mật. Chạy kiểm tra hỗn hợp riêng bằng `python3 checks/mixed.py target/kehoach-1.2.0-rc1.jar --rounds 60`. Tài liệu, kết quả tải và trạng thái ký thật nằm ngoài bản kê khai tự động. Xem [ký duyệt](Ky-duyet.md) và [quy trình quản trị](Quan-tri-AI.md).

Cơ sở kỹ thuật gồm [các nhóm TLS của PostgreSQL 18](https://www.postgresql.org/docs/18/runtime-config-connection.html), [JSSE](https://docs.oracle.com/en/java/javase/25/security/java-secure-socket-extension-jsse-reference-guide.html), [ML-KEM](https://csrc.nist.gov/pubs/fips/203/final) và [ML-DSA](https://csrc.nist.gov/pubs/fips/204/final). Ứng dụng dùng các thư viện triển khai sẵn và không tự cài đặt thuật toán mật mã.
