#!/bin/sh
# Generate one isolated acceptance environment. Never overwrite existing material.
set -eu
umask 077
: "${KH_KEYS:?Specify absolute key directory}"
case "$KH_KEYS" in /*) ;; *) echo "KH_KEYS phải là đường dẫn tuyệt đối." >&2; exit 1;; esac
for tool in openssl keytool htpasswd; do command -v "$tool" >/dev/null; done
mkdir "$KH_KEYS"
cd "$KH_KEYS"
mkdir db app app/config private
cd private

make_ca() {
    openssl req -new -x509 -newkey rsa:3072 -nodes -days 365 -sha256 \
        -keyout "$1.key" -out "$1.crt" -subj "/CN=KeHoach-$1" \
        -addext "basicConstraints=critical,CA:TRUE,pathlen:0" \
        -addext "keyUsage=critical,keyCertSign,cRLSign"
}
issue() {
    openssl req -new -newkey rsa:2048 -nodes -keyout "$1.key" -out "$1.csr" -subj "/CN=$2"
    printf 'basicConstraints=critical,CA:FALSE\nkeyUsage=critical,digitalSignature,keyEncipherment\nextendedKeyUsage=%s\nsubjectAltName=%s\n' "$3" "$4" > "$1.ext"
    openssl x509 -req -in "$1.csr" -CA "$5.crt" -CAkey "$5.key" -CAcreateserial \
        -out "$1.crt" -days 90 -sha256 -extfile "$1.ext"
    openssl verify -CAfile "$5.crt" "$1.crt"
}
make_ca storage
make_ca portal
issue postgres db serverAuth DNS:db storage
issue jdbc kehoach_app clientAuth DNS:app storage
issue web localhost serverAuth DNS:localhost,IP:127.0.0.1 portal
issue device workstation clientAuth DNS:workstation portal
cp storage.crt ../db/ca.crt
cp postgres.key ../db/server.key
cp postgres.crt ../db/server.crt
cp storage.crt ../app/ca.crt
cp jdbc.crt ../app/client.crt
openssl pkcs8 -topk8 -inform PEM -outform DER -in jdbc.key -out ../app/client.pk8 -nocrypt
openssl rand -hex 32 > ../db/root.password
openssl rand -hex 32 > ../db/app.password
printf "%s" "$(cat ../db/app.password)" > ../app/config/KH_DB_PASSWORD
printf "%s" "$(openssl rand -hex 24)" > ../app/config/KH_TLS_PASSWORD
printf "%s" "$(openssl rand -hex 24)" > ../app/config/KH_TRUST_PASSWORD
openssl rand -hex 24 > device.password
openssl pkcs12 -export -in web.crt -inkey web.key -certfile portal.crt \
    -out ../app/server.p12 -passout file:../app/config/KH_TLS_PASSWORD
openssl pkcs12 -export -in device.crt -inkey device.key -certfile portal.crt \
    -out device.p12 -passout file:device.password
keytool -importcert -noprompt -keystore ../app/trust.p12 -storetype PKCS12 -alias portal \
    -file portal.crt -storepass:file ../app/config/KH_TRUST_PASSWORD

for role in ADMIN MEMBER VIEWER; do
    login=$(printf '%s' "$role" | tr 'A-Z' 'a-z')
    printf '%s' "$login" > "../app/config/KH_${role}_USER"
    openssl rand -hex 18 > "$login.password"
    entry=$(htpasswd -niB -C 12 "$login" < "$login.password")
    hash=${entry#*:}
    test "${#hash}" = 60
    printf '%s' "$hash" > "../app/config/KH_${role}_HASH"
done
