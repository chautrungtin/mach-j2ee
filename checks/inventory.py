"""Offline, read-only inspection of a trusted local Spring Boot archive."""
import argparse
import hashlib
import io
import json
import re
import subprocess
from collections import Counter
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
CLASSES = 'BOOT-INF/classes/'
LIB = 'BOOT-INF/lib/'
SENSITIVE_NAME = re.compile(
    r'(^|/)(\.env(?:\..*)?|id_(rsa|ed25519)|credentials|secrets?|[^/]+\.(pem|p12|pfx|jks|key|pk8|crt|der|password|gcm|dump|db))($|/)', re.I)
PEM = re.compile(rb'-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----\s+[A-Za-z0-9+/=\r\n]{64,}')
PROD = {
    'server.ssl.enabled': 'true',
    'server.ssl.enabled-protocols': 'TLSv1.3,TLSv1.2',
    'server.ssl.client-auth': 'need',
    'server.ssl.key-store': 'file:${KH_TLS_STORE}',
    'server.ssl.key-store-password': '${KH_TLS_PASSWORD}',
    'server.ssl.key-store-type': 'PKCS12',
    'server.ssl.trust-store': 'file:${KH_TRUST_STORE}',
    'server.ssl.trust-store-password': '${KH_TRUST_PASSWORD}',
    'server.ssl.trust-store-type': 'PKCS12',
    'server.servlet.session.cookie.secure': 'true',
    'spring.sql.init.mode': 'never',
    'spring.datasource.url': ('jdbc:postgresql://${KH_DB_HOST}:5432/kehoach?sslmode=verify-full'
        '&sslrootcert=/run/secrets/ca.crt&sslcert=/run/secrets/client.crt&sslkey=/run/secrets/client.pk8'),
    'spring.datasource.username': 'kehoach_app',
    'spring.datasource.password': '${KH_DB_PASSWORD}',
    'app.dual-approval': 'true',
}
COMMON = {
    'server.servlet.session.cookie.http-only': 'true',
    'server.servlet.session.cookie.same-site': 'strict',
    'server.error.include-message': 'never',
}
DEMO = {
    'spring.profiles.default': 'demo',
    'server.address': '127.0.0.1',
    'spring.datasource.username': 'sa',
    'spring.datasource.password': '',
    'spring.datasource.url': 'jdbc:h2:file:./data/kehoach;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE',
}


def sha(data):
    return hashlib.sha256(data).hexdigest()


def properties(content):
    # Accept the repository's single-line properties syntax only.
    result = {}
    for line in content.decode('utf-8').splitlines():
        if not line.strip() or line.lstrip().startswith(('#', '!')):
            continue
        key, sep, value = line.partition('=')
        if (not sep or not re.fullmatch('[a-z0-9.-]+', key) or key in result or chr(92) in line):
            raise ValueError('Unsupported or duplicate configuration entry')
        result[key] = value
    return result


def inspect(jar, production):
    raw = jar.read_bytes()
    failures, libraries, majors = [], [], set()
    entries = 0
    demo_credentials = False

    def check(condition, description):
        if not condition:
            failures.append(description)

    def scan(archive, prefix=''):
        nonlocal entries, demo_credentials
        seen = set()
        for info in archive.infolist():
            if info.is_dir():
                continue
            name = info.filename
            check(name not in seen, 'Duplicate entry: '+prefix+name)
            seen.add(name)
            data = archive.read(info)
            entries += 1
            if not prefix and name.startswith(CLASSES) and b"DuAn@2026" in data:
                demo_credentials=True
            check(not SENSITIVE_NAME.search(name), 'Restricted filename: '+prefix+name)
            if name.endswith('.jar'):
                match = re.fullmatch(r'BOOT-INF/lib/(.+?)-(\d[\w.\-]*)\.jar', name)
                check(bool(match) and not prefix, 'Unexpected nested archive: '+prefix+name)
                if match and not prefix:
                    artifact, version = match.groups()
                    libraries.append(dict(artifact=artifact, version=version, sha256=sha(data), bytes=len(data)))
                    with ZipFile(io.BytesIO(data)) as nested:
                        scan(nested, name+'!/')
                continue
            check(not PEM.search(data), 'Private key material: '+prefix+name)
            if not prefix and name.startswith(CLASSES+'vn/kehoach/') and name.endswith('.class'):
                check(data[:4]==bytes.fromhex('cafebabe'), 'Invalid class: '+name)
                majors.add(int.from_bytes(data[6:8], 'big'))
            if not prefix and name.startswith(CLASSES) and not name.endswith('.class'):
                check(not re.search(rb'\$2[aby]\$\d{2}\$[./A-Za-z0-9]{53}', data),
                      'Embedded password hash: '+name)

    with ZipFile(io.BytesIO(raw)) as archive:
        scan(archive)
        manifest = dict(line.split(': ', 1) for line in archive.read('META-INF/MANIFEST.MF')
                        .decode().splitlines() if ': ' in line)
        common = properties(archive.read(CLASSES+'application.properties'))
        prod = properties(archive.read(CLASSES+'application-prod.properties'))
        config = {name for name in archive.namelist()
                  if re.search(r'(^|/)application[^/]*\.(properties|yaml|yml)$',name,re.I)}
        check(config == {CLASSES+'application.properties', CLASSES+'application-prod.properties', CLASSES+'application-hybrid.properties'},
              'Unexpected Spring configuration resource')
        hybrid = properties(archive.read(CLASSES+'application-hybrid.properties'))
        check(hybrid == {'server.ssl.enabled-protocols':'TLSv1.3',
                         'server.ssl.ciphers':'TLS_AES_256_GCM_SHA384,TLS_CHACHA20_POLY1305_SHA256'},
              'Unexpected hybrid TLS parameters')
        check(not (set(prod) - set(PROD) - {'server.address','spring.datasource.hikari.maximum-pool-size'}),
              'Unexpected production property')
        for key, value in {**COMMON, **PROD}.items():
            check(({**common, **prod}).get(key)==value, 'Unexpected production setting: '+key)
        for key, value in DEMO.items():
            check(common.get(key)==value, 'Unexpected demo setting: '+key)
        check(not any(k in common for k in ('spring.profiles.active','spring.config.import')),
              'Unexpected profile selection or imported configuration')
        check(manifest.get('Start-Class')=='vn.kehoach.KeHoachApplication', 'Unexpected application entry')
        check(manifest.get('Build-Jdk-Spec')=='21' and majors=={65}, 'Expected Java 21 application classes')
    names = Counter(lib['artifact'] for lib in libraries)
    check(all(count==1 for count in names.values()), 'Duplicate library version')
    for required in ('spring-boot','spring-security-core','spring-security-web','spring-jdbc','tomcat-embed-core'):
        check(required in names, 'Missing library: '+required)
    check('postgresql' in names if production else 'h2' in names, 'Expected database driver absent')
    runtime = subprocess.run(['java','-version'],capture_output=True,text=True,timeout=8,check=True)
    version = re.search(r'version "([^"]+)"',runtime.stderr+runtime.stdout)
    check(version and int(version[1].split('.')[0])>=21, 'Java runtime below 21 or unknown')
    return dict(result='FAIL' if failures else 'PASS', failures=failures, jar=jar.name,
        sha256=sha(raw), version=manifest.get('Implementation-Version'), buildJdk=manifest.get('Build-Jdk-Spec'),
        applicationClassMajors=sorted(majors), localJava=version[1] if version else None,
        requestedMode='postgres' if production else 'demo', postgresDriver='postgresql' in names,
        demoCredentialsBundled=demo_credentials, entriesInspected=entries, configChecks=2+len(PROD)+len(COMMON)+len(DEMO),
        libraryCount=len(libraries), libraries=sorted(libraries,key=lambda item:item['artifact']))


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('jar',type=Path,nargs='?',default=ROOT/'Quan-ly-Du-An.jar')
    parser.add_argument('--require-prod',action='store_true',help='Require PostgreSQL JDBC in the archive')
    args=parser.parse_args()
    result=inspect(args.jar,args.require_prod)
    print(json.dumps(result,indent=2))
    raise SystemExit(0 if result['result']=='PASS' else 1)
