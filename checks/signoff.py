"""Detached ML-DSA-65 signature checks. Trust pins must come from outside the manifest."""
import argparse
from hashlib import sha256
import re
import subprocess
import sys
from pathlib import Path
from tempfile import TemporaryDirectory

# DER SubjectPublicKeyInfo: ML-DSA-65 OID 2.16.840.1.101.3.4.3.18, absent parameters.
SPKI = bytes.fromhex("308207b2300b0609608648016503040312038207a100")


class Rejected(ValueError):
    pass


def openssl(*args):
    return subprocess.run(["openssl", *map(str, args)], check=True, stdout=subprocess.PIPE,
                          stderr=subprocess.PIPE if "-verify" in args else None).stdout


def public(key, private=False):
    der = openssl("pkey", *([] if private else ["-pubin"]), "-in", key.resolve(strict=True),
                  "-pubout", "-outform", "DER")
    if len(der) != 1974 or not der.startswith(SPKI):
        raise Rejected("Yêu cầu khóa ML-DSA-65.")
    return der


def digest(data):
    return sha256(data).hexdigest()


def match(data, expected):
    if not re.fullmatch(r"[a-fA-F0-9]{64}", expected) or digest(data) != expected.lower():
        raise Rejected("SHA-256 không khớp.")


def snapshot(path, tmp, expected):
    content = path.read_bytes()
    if not content:
        raise Rejected("Tệp trống.")
    if expected is not None:
        match(content, expected)
    (tmp / "manifest").write_bytes(content)
    return digest(content)


def verify_one(tmp, der, signature):
    (tmp / "key.der").write_bytes(der)
    (tmp / "signature").write_bytes(signature)
    try:
        openssl("pkeyutl", "-verify", "-rawin", "-pubin", "-keyform", "DER",
                "-inkey", tmp / "key.der", "-in", tmp / "manifest", "-sigfile", tmp / "signature")
    except subprocess.CalledProcessError as err:
        raise Rejected("Xác minh chữ ký thất bại.") from err


def sign(manifest, private, output, expected=None):
    with TemporaryDirectory() as path:
        tmp = Path(path)
        checksum = snapshot(manifest, tmp, expected)
        der = public(private, private=True)
        signature = openssl("pkeyutl", "-sign", "-rawin", "-inkey", private.resolve(strict=True),
                            "-in", tmp / "manifest")
        verify_one(tmp, der, signature)
        with output.open("xb") as stream:
            stream.write(signature)
        return checksum


def verify(manifest, first, second, expected=None):
    with TemporaryDirectory() as path:
        tmp = Path(path)
        checksum = snapshot(manifest, tmp, expected)
        seen = set()
        for key, pin, signature in (first, second):
            der = public(key)
            match(der, pin)
            if der in seen:
                raise Rejected("Hai vai trò phải sử dụng hai khóa công khai khác nhau.")
            seen.add(der)
            verify_one(tmp, der, signature.read_bytes())
        return checksum


def selftest():
    with TemporaryDirectory() as path:
        tmp = Path(path)
        doc = tmp / "sample"
        doc.write_bytes(b'{"synthetic":true}')
        checksum = digest(doc.read_bytes())

        def sample(name):
            secret, key, sig = [tmp / (name + suffix) for suffix in (".priv", ".pub", ".sig")]
            openssl("genpkey", "-algorithm", "ML-DSA-65", "-out", secret)
            openssl("pkey", "-in", secret, "-pubout", "-out", key)
            sign(doc, secret, sig, checksum)
            return key, digest(public(key)), sig

        def reject(label, *args):
            try:
                verify(doc, *args)
            except Rejected:
                print("PASS", label)
            else:
                raise RuntimeError("Không chặn được trường hợp " + label)

        a, b = sample("a"), sample("b")
        verify(doc, a, b, checksum)
        print("PASS synthetic valid pair")
        reject("duplicate public key", a, a)
        reject("wrong pin", a, (b[0], a[1], b[2]))
        reject("wrong key for signature", a, (b[0], b[1], a[2]))
        reject("wrong manifest digest", a, b, "0"*64)
        doc.write_bytes(b'{"synthetic":false}')
        reject("tampered manifest", a, b)
        doc.write_bytes(b'{"synthetic":true}')
        data = b[2].read_bytes()
        b[2].write_bytes(data[:-1] + bytes([data[-1] ^ 1]))
        reject("tampered signature", a, b)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    modes = parser.add_subparsers(dest="action", required=True)
    modes.add_parser("selftest")
    modes.add_parser("fingerprint").add_argument("public", type=Path)
    signing = modes.add_parser("sign")
    signing.add_argument("manifest", type=Path)
    signing.add_argument("private", type=Path)
    signing.add_argument("output", type=Path)
    signing.add_argument("--digest")
    checking = modes.add_parser("verify")
    checking.add_argument("manifest", type=Path)
    checking.add_argument("--digest")
    for i in ("1", "2"):
        checking.add_argument("--key"+i, required=True, type=Path)
        checking.add_argument("--pin"+i, required=True)
        checking.add_argument("--sig"+i, required=True, type=Path)
    args = parser.parse_args()
    if args.action == "selftest":
        selftest()
    elif args.action == "fingerprint":
        print(digest(public(args.public)))
    elif args.action == "sign":
        print("SIGNED SHA-256", sign(args.manifest, args.private, args.output, args.digest))
    else:
        print("VERIFIED SHA-256", verify(args.manifest, (args.key1, args.pin1, args.sig1),
                                       (args.key2, args.pin2, args.sig2), args.digest))


if __name__ == "__main__":
    try:
        main()
    except (OSError, Rejected, subprocess.CalledProcessError) as error:
        print("FAIL", error, file=sys.stderr)
        sys.exit(1)
