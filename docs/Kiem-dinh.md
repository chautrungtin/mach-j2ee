# Quản lý Dự Án · Biên bản kiểm định kỹ thuật

## Phạm vi và cách đọc kết quả

Chạy `./mvnw test` với JDK 21. Các bộ kiểm thử dùng hồ sơ demo và cơ sở dữ liệu H2 trong bộ nhớ riêng. Báo cáo gốc nằm trong `target/surefire-reports`. Bảng liệt kê các bộ phục vụ rà soát độc lập. Các ca chức năng chuyên biệt khác có báo cáo riêng trong thư mục kết quả. Mỗi ca chỉ được tính đạt khi mọi đối chiếu trong ca đều đúng. Các phép thử tải và kết nối thật có quy trình riêng.

| Bộ kiểm thử | Phạm vi bằng chứng |
|---|---|
| AcceptanceMatrixTest | 1.187 ca về miền giá trị, lịch dự án, phân quyền từng trường, thay đổi trạng thái, sai phiên bản, tra cứu, phân trang, rủi ro và tải nhân sự. Xem [tiêu chí nghiệm thu](ac-core.md) và `target/acceptance-core.json`. |
| PortfolioTest | 13 ca tích hợp qua HTTP mô phỏng, gồm kiểm tra phiên, mã CSRF, ghi đồng thời từ cùng phiên bản, ràng buộc liên bảng, giới hạn quyền, lịch nghỉ, dự toán, duyệt chi và khóa kỳ. |
| SecurityReviewTest | 5 ca kiểm tra quyền đọc kế hoạch và hồ sơ giữa các dự án, người lập hồ sơ, quyền ghi giờ, phiếu còn chờ duyệt khi khóa sổ và khoảng lịch của đợt phát triển, mốc dự án. |
| AccountTest | 3 ca kiểm tra giới hạn đăng nhập sai, tự bảo vệ tài khoản quản trị, tạo tài khoản, đổi và đặt lại mật khẩu, thu hồi phiên và quyền dự án. |

Các ca dùng MockMvc đi qua bộ lọc và bộ điều khiển trong tiến trình Java. Kiểm tra xung đột dùng hai yêu cầu liên tiếp cùng phiên bản. Đã kiểm tra hai phiên ghi cùng lúc trên PostgreSQL. Cần kiểm tra tải ghi kéo dài trên hạ tầng tiếp nhận.

## Đối chiếu các vấn đề đã phát hiện

| Vấn đề ban đầu | Thay đổi và cách kiểm tra |
|---|---|
| Thành viên thấy mọi dự án và đơn giá | Gắn tài khoản với nhân sự và danh sách dự án. Dùng tài khoản member và viewer đối chiếu danh mục, việc ưu tiên, số lượng việc và kết quả tìm kiếm. Kiểm tra ngân sách, chi phí, nhật ký và đơn giá vắng mặt hoặc rỗng. |
| Thành viên sửa được việc của người khác | Đổi lần lượt 10 trường trên việc cá nhân, việc của đồng nghiệp và việc ngoài dự án. Chỉ trạng thái và giờ thực hiện của việc cá nhân được lưu. |
| Tài khoản dùng chung theo vai trò | Tạo tài khoản riêng, đăng nhập ở hai phiên, đổi mật khẩu và kiểm tra phiên cũ bị từ chối. Kiểm tra lại sau khi xóa quyền dự án và khóa tài khoản. |
| Tổng tiền có thể mất độ chính xác | Tạo 11 dự án gần trần ngân sách, đối chiếu tổng dạng chuỗi với phép cộng BigInteger. Chỉ tính khoản được duyệt. Khoản chờ duyệt chặn khóa kỳ. Khoản bị từ chối không làm tăng thực chi. |
| Đổi đơn giá làm thay đổi dự toán kỳ đã chốt | Khóa tháng 6/2025, đổi đơn giá từ 200.000 lên 250.000 đồng/giờ. Việc 40 giờ từ thứ Hai 30/06 đến thứ Sáu 04/07 phải có dự toán 8 × 200.000 + 32 × 250.000 = 9.600.000 đồng. |
| Không trừ ngày nghỉ | So sánh bảy ngày bắt đầu, tám độ dài công việc và bốn lịch nghỉ. Kiểm tra thêm trường hợp xóa ngày nghỉ để khôi phục năng lực tuần. |
| Nhật ký thiếu giá trị trước và sau | Kiểm tra giờ thực hiện của thành viên và trạng thái khoản chi trước và sau khi duyệt. Đối chiếu nhật ký không đổi khi lưu từ phiên bản cũ. Kiểm tra thông tin đăng nhập không xuất hiện trong nhật ký tài khoản. |
| Toàn bộ việc được tải về cùng một lần | Giới hạn danh mục ban đầu ở 100 việc. Danh sách riêng dùng con trỏ, mặc định 50, tối đa 200. So sánh dãy mã, thứ tự và con trỏ với danh sách tính độc lập trong Java. |

## Đo tải đọc cục bộ

Mục tiêu kiểm tra là p95 dưới 500 ms và tỷ lệ lỗi dưới 1% cho mỗi đường dẫn. Bộ dữ liệu có 20 dự án, 100 nhân sự và 10.000 việc. Mỗi phiên đăng nhập riêng bằng tài khoản quản trị trong môi trường thử. Có 50 phiên cùng hoạt động. Mỗi phiên bắt đầu chu kỳ đọc mới sau 15 giây, lệch thời điểm với phiên kế tiếp 0,3 giây. Trong 15 phút có 3.000 lượt theo lịch trên mỗi đường dẫn. Đây là tải có giãn cách, không phải 50 yêu cầu phát cùng thời điểm.

Mỗi phiên bản chạy trong một dự án Compose riêng, PostgreSQL 17 riêng và chứng thư riêng. Hai đợt có thời gian chạy chồng lấn trên cùng máy. Công cụ tính thời gian từ khi bắt đầu yêu cầu HTTPS đến khi nhận hết nội dung phản hồi. Phân vị lấy trên các phản hồi thành công theo thứ tự tăng dần. Thống kê lỗi tính cả ngoại lệ truyền nhận và mã HTTP ngoài dự kiến. Không tính thời gian đăng nhập, dựng giao diện hay đọc JSON trên máy khách vào phân vị.

| Phiên bản và đường đọc | Lượt | Lỗi | p50 (ms) | p95 (ms) | p99 (ms) | Byte trung bình |
|---|---:|---:|---:|---:|---:|---:|
| Cũ · /api/data | 3.000 | 0 | 53,51 | 65,60 | 83,55 | 2.732.810 |
| Mới · /api/data | 3.000 | 0 | 11,20 | 17,12 | 21,21 | 46.849 |
| Mới · /api/tasks-page?limit=50 | 3.000 | 0 | 3,30 | 6,91 | 16,05 | 13.386 |

Đợt cũ bắt đầu lúc 23 giờ 46 phút 51 giây, đợt mới lúc 23 giờ 49 phút 47 giây ngày 17/12/2026 theo giờ Việt Nam. Bản mới đo tại mốc đã tích hợp phân trang và tài khoản, trước khi bổ sung màn hình điều lệ và báo cáo tuần. Hai phép đo không xác nhận khả năng chịu tải của mọi chức năng trong bản phát hành.

So sánh trực tiếp hai dòng `/api/data` để thấy chi phí tải danh mục ban đầu. Bản mới còn đọc một trang 50 việc riêng trong mỗi chu kỳ. So sánh thời gian cho một lần tải danh mục không thể suy ra chi phí tải toàn bộ 10.000 việc bằng nhiều trang. Kết quả chỉ áp dụng cho tải đọc và cấu hình máy đã chạy.

### Cách lặp lại

1. Chuẩn bị chứng thư ngoài kho mã theo [hướng dẫn triển khai](Trien-khai.md). Dùng volume mới và tên dự án Compose riêng bắt đầu bằng `machqa`. Nếu máy đang chạy dịch vụ khác ở cổng 8443, không dùng lại cổng đó.
2. Tại thư mục gốc, đặt biến KH_KEYS cho bộ chứng thư thử, chạy `docker compose -p machqa2 -f deploy/compose.yaml up -d --build`. Chờ dịch vụ sẵn sàng. Tài khoản quản trị được khởi tạo tự động.
3. Chạy `python3 checks/load.py machqa2 --seed --minutes 15`. Công cụ chỉ kết nối HTTPS với địa chỉ 127.0.0.1, dùng Python chuẩn và nạp dữ liệu qua psql trong container. Tùy chọn `--seed` yêu cầu bảng dự án và nhân sự trống. Khi đo lại trên cùng bộ dữ liệu, bỏ tùy chọn này.
4. Để đo bản cũ, dùng mã nguồn và lược đồ của phiên bản trước nâng cấp trong thư mục tách biệt. Sao chép cùng công cụ đo, đổi ánh xạ cổng ứng dụng thành `127.0.0.1:18443:8186`, tạo bộ chứng thư khác và đặt tên dự án riêng. Chạy `python3 checks/load.py machqaold --old --port 18443 --seed --minutes 15` nếu tên dự án là machqaold.
5. Lưu các dòng JSON đầu ra. Ghi nhận thêm phiên bản phần mềm, tài nguyên máy và các tác vụ chạy cùng lúc trước khi đưa kết quả vào hồ sơ nghiệm thu. Dừng từng môi trường bằng lệnh Compose có đúng tên dự án và đúng tệp cấu hình đã dùng.

## Việc cần xác minh trên hạ tầng tiếp nhận

| Mức | Phụ trách | Điều kiện kết thúc |
|---|---|---|
| P0 | Vận hành và an toàn thông tin | Cấp chứng thư theo tên miền, kiểm tra chứng thư hết hạn, sai CA, sai tên máy chủ và thu hồi thiết bị. Khôi phục bản sao lưu mã hóa trên máy đích, đối chiếu số dòng và số dư. |
| P0 | Quản lý dự án và tài chính | Người phụ trách xác nhận chính sách đọc ngân sách và xét duyệt. Bản prod áp dụng kiểm soát hai người. Cần cấp tài khoản cho hai người độc lập và xác nhận không dùng chung mật khẩu. |
| P1 | Nhóm máy chủ và dữ liệu | Đo tải ghi, quan sát thời gian chờ khóa sổ và xung đột khi nhiều người sửa lịch. Thử khởi động lại dịch vụ lúc có giao dịch. Ghi nhận tính toàn vẹn và thời gian phục hồi. |
| P1 | Nhóm giao diện | Đối chiếu đơn giá và tổng tiền lớn trên màn hình và tệp xuất. Kiểm tra bàn phím, điện thoại 360 px, phóng to 200% và thiết bị cảm ứng với bộ dữ liệu thật. |
| P2 | Nhóm nền tảng | Trước khi tăng số máy chủ, kiểm tra kho phiên chung, chuyển phiên giữa máy và giới hạn kết nối PostgreSQL. Đánh giá phân trang riêng cho chi phí và nhân sự nếu số dòng tiếp tục tăng. |

P0 cần xác nhận trước khi nhận dữ liệu khách hàng. P1 cần hoàn tất trước khi ký cam kết dịch vụ. P2 phục vụ kế hoạch mở rộng.

## Kết quả nghiệm thu trên máy phát triển

- Build 1.1.0-rc2 với Java 21 và Maven, chạy lại trong Docker. 1.766 kiểm thử đạt, không bỏ qua. Trong đó 1.715 ca có ID và kết quả trong sổ Excel. Ngoài các lớp nêu trên, PmAcceptanceTest có 400 ca, CriticalPathTest 130, CharterTest 23 và SteeringTest 5.
- Chrome hiển thị 11 màn hình ở 1.440 × 960, 360 × 800 và 680 × 385 px, không bị tràn ngang toàn trang. Đã chạy các luồng thêm, xóa, duyệt, chốt lịch, tạo và gỡ phụ thuộc, lọc đường găng, khóa kỳ, phân quyền ba vai trò. Khung nhìn 680 px mô phỏng phóng đại, không thay thế thiết bị thật.
- Hai quản trị viên cùng sửa ngân sách ở một phiên bản. Một lần ghi nhận HTTP 200, một lần nhận 409. Phiên của người bị vô hiệu hóa nhận 401. Đã kiểm tra chặn tự duyệt và duyệt hợp lệ bởi người thứ hai trên phiếu giờ và 20 khoản chi.
- Năm phép thử chứng thư không hợp lệ bị từ chối, chứng thư đúng và chứng thư cấp lại được chấp nhận. Phục hồi sang cơ sở dữ liệu mới cùng máy chủ PostgreSQL, đối chiếu đủ 96 dòng trong 21 bảng và tổng 19.999.999.999.999.980 đồng. Việc này chưa kiểm chứng hỏng máy vật lý, chuyển vùng hay thu hồi khóa ngoài thực địa.
- Kiểm tra giao diện bằng Playwright và Chrome đã cài. Đặt KH_UI_PORT=8186 rồi chạy node checks/browser.cjs. Chỉ đặt KH_TEST_DB=ephemeral khi dùng cơ sở dữ liệu mẫu tách biệt vì chế độ này tạo bản gốc và khóa kỳ thử.

## Cập nhật nghiệm thu RC3 ngày 18/12/2026

Các số liệu RC2 ở trên là mốc đối chiếu. RC3 đạt 1.783 kiểm thử Maven trên máy và trong Docker, gồm 17 ca OrganizationAccessTest mới. Kiểm tra lại 11 màn hình ở ba kích thước, từng vai trò, khóa kỳ, đường găng và liên kết. Kiểm tra lại bản phục hồi 96 dòng với cả quyền cơ sở dữ liệu và bảng sự kiện.

| Hạng mục | Bằng chứng | Điều kiện còn thiếu để đưa vào vận hành |
|---|---|---|
| An toàn ứng dụng | [Kiểm kê hai gói và kiểm tra phiên](An-toan.md) | Đơn vị độc lập đánh giá đúng bản triển khai, đối chiếu lỗ hổng và giấy phép, thử thu hồi chứng thư và xác nhận khắc phục |
| Tải hỗn hợp | [1.440 yêu cầu, không có lỗi ngoài dự kiến](Tai-hon-hop.md) | Đo PostgreSQL với dữ liệu, mạng, thời lượng và mức tải được bên sử dụng xác nhận |
| Chuyển dự phòng | [Đối chiếu trước lần ghi mới](Phuc-hoi.md) | Máy chủ khác, chuyển kết nối ứng dụng và đo thời gian phục hồi đến khi người dùng ghi được |
| Sao lưu mã hóa | [21 bảng và 9 bộ đếm](Phuc-hoi.md) | Lưu bản sao ngoài máy nguồn, quản lý khóa riêng và diễn tập mất máy |
| Phân quyền | [Ma trận và kịch bản](Phan-quyen.md) | Người phụ trách nghiệp vụ, tài chính và vận hành ký xác nhận phạm vi thực tế |

Quyết định hiện tại cho phép trình diễn và thử nghiệm với dữ liệu giả. Chưa phê duyệt tiếp nhận dữ liệu thật. Người nghiệm thu phải ghi phiên bản, môi trường, tiêu chí, bằng chứng, sai lệch, người xử lý và kết quả thử lại cho từng dòng trước khi ra quyết định.
