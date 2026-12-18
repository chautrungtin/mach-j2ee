# Ký duyệt bản phát hành bằng hai khóa độc lập

**Trạng thái hiện tại** — đã thử công cụ bằng dữ liệu giả lập và hai khóa tạm. Chưa có người ký duyệt bản phát hành này. Không dùng kết quả tự kiểm tra làm bằng chứng nghiệm thu của khách hàng.

Công cụ chạy ngoại tuyến bằng Python 3 và OpenSSL 3.6 có hỗ trợ [ML-DSA-65](https://docs.openssl.org/3.6/man7/EVP_SIGNATURE-ML-DSA/). Chữ ký tách rời áp dụng lên toàn bộ byte của một tệp kê khai thông qua [openssl pkeyutl](https://docs.openssl.org/3.6/man1/openssl-pkeyutl/). Mỗi người giữ một khóa riêng. Người xác minh cần hai khóa công khai, hai dấu vân tay được tin cậy từ trước và hai tệp chữ ký.

## 1. Kiểm tra công cụ

Chạy từ thư mục có `pom.xml`.

```sh
openssl version
python3 checks/signoff.py selftest
```

Trên OpenSSL 3.6.3, cả bảy ca đã đạt. Cặp chữ ký đúng được chấp nhận. Sáu trường hợp bị từ chối gồm dùng trùng khóa, dấu vân tay sai, khóa không khớp chữ ký, SHA-256 sai, bản kê khai bị sửa và chữ ký bị sửa. Thư mục tạm chứa khóa thử được dọn sau khi chạy.

## 2. Xác lập danh tính và khóa trước khi phát hành

Đơn vị vận hành chỉ định hai người độc lập, ví dụ trưởng nhóm kỹ thuật và đại diện nghiệm thu. Mỗi người tạo khóa trên máy do mình kiểm soát. Nếu đơn vị đã cấp khóa ML-DSA-65 tương thích thì dùng khóa đó. Ví dụ sau dành cho thư mục mới, ngoài kho mã và thư mục đồng bộ.

```sh
umask 077
KEYDIR="$HOME/khoa-phat-hanh-01"
mkdir -m 700 "$KEYDIR" &&
openssl genpkey -algorithm ML-DSA-65 -aes-256-cbc -out "$KEYDIR/private.pem" &&
openssl pkey -in "$KEYDIR/private.pem" -pubout -out "$KEYDIR/public.pem"
python3 checks/signoff.py fingerprint "$KEYDIR/public.pem"
```

Nhập mật khẩu khi OpenSSL yêu cầu. Không đưa mật khẩu vào dòng lệnh. Chỉ chuyển khóa công khai. Xác nhận dấu vân tay gồm 64 ký tự hex qua kênh đã xác thực độc lập với nơi chuyển bản phát hành. Dấu vân tay được tính bằng SHA-256 trên dạng DER của SubjectPublicKeyInfo. Lưu danh tính, vai trò, dấu vân tay, ngày hiệu lực và tình trạng thu hồi trong sổ khóa do bên xác minh quản lý.

## 3. Xét duyệt và ký riêng

Chốt `target/evidence.json` sau khi hoàn tất kiểm thử. Mỗi người kiểm tra phiên bản, phạm vi kiểm thử và các rủi ro tồn đọng, rồi tính lại mã băm của từng tệp được kê khai để đối chiếu. Xác nhận SHA-256 của chính bản kê khai và mã phát hành qua kênh phê duyệt. Giữ nguyên tệp gốc, kể cả dấu cách và xuống dòng.

```sh
shasum -a 256 target/evidence.json
python3 checks/signoff.py sign target/evidence.json "$KEYDIR/private.pem" ky-thuat.sig \
  --digest "${MANIFEST_SHA256:?Cần mã băm đã đối chiếu}"
```

Người thứ hai chạy riêng trên máy của họ, dùng khóa riêng của họ và tên đầu ra `nghiem-thu.sig`. OpenSSL có thể hỏi mật khẩu hai lần để đọc khóa công khai và ký. Công cụ xác minh chữ ký vừa tạo trước khi ghi, đồng thời từ chối ghi đè tệp đã có. Nếu có thay đổi nội dung bàn giao, lập bản kê khai mới và xin ký lại cả hai chữ ký.

## 4. Xác minh tại nơi nhận

Đặt `TRUST` là đường dẫn tới thư mục khóa công khai đã được duyệt. Lấy `PIN_KY_THUAT` và `PIN_NGHIEM_THU` từ sổ khóa độc lập. Không lấy các giá trị tin cậy này từ chính bản kê khai hoặc tự tính lại từ khóa do người chuyển gói gửi kèm.

```sh
python3 checks/signoff.py verify target/evidence.json \
  --key1 "${TRUST:?Thiếu thư mục khóa}/ky-thuat.pem" --pin1 "${PIN_KY_THUAT:?Thiếu dấu vân tay}" --sig1 ky-thuat.sig \
  --key2 "$TRUST/nghiem-thu.pem" --pin2 "${PIN_NGHIEM_THU:?Thiếu dấu vân tay}" --sig2 nghiem-thu.sig \
  --digest "${MANIFEST_SHA256:?Thiếu mã băm bản kê khai}"
```

Chỉ tiếp tục khi lệnh trả mã 0 và in `VERIFIED SHA-256` kèm mã băm đúng. Tính lại mã băm của từng hiện vật trong gói nhận được, kiểm tra tệp thiếu hoặc thừa và đối chiếu với bản kê khai đã xác minh. Nếu có bất kỳ sai lệch nào, dừng bàn giao và yêu cầu phát hành lại.

Công cụ chỉ xác minh chữ ký của tệp được truyền vào. Người vận hành chịu trách nhiệm đối chiếu nội dung các tệp được tham chiếu, danh tính người ký, quyền ký, hiệu lực khóa và mã phiên bản hiện hành. Hai khóa khác nhau không tự chứng minh có hai người độc lập. Công cụ không cung cấp dấu thời gian tin cậy hoặc xác minh thu hồi trực tuyến.
