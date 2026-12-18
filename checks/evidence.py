"""Bind reproducible release checks to exact source and output bytes, without signing for a reviewer."""
import hashlib
import json
from pathlib import Path
import sys
from xml.etree import ElementTree as XML

ROOT = Path(__file__).resolve().parents[1]
TARGET = ROOT/'target'
REPORT = TARGET/'evidence.json'
VERSION = XML.parse(ROOT/'pom.xml').findtext('./{*}version')


def require(ok, message):
    if not ok:
        raise SystemExit(message)


def fingerprint(path):
    require(path.is_file() and not path.is_symlink(), f'Missing or invalid file: {path.name}')
    return hashlib.sha256(path.read_bytes()).hexdigest()


def source():
    paths = [ROOT/name for name in ('pom.xml', 'Dockerfile', 'mvnw', 'mvnw.cmd', '.dockerignore')]
    for folder in ('src', 'deploy', 'checks', '.mvn'):
        paths.extend(p for p in (ROOT/folder).rglob('*') if p.is_file()
                     and '__pycache__' not in p.parts and p.name != '.DS_Store')
    return {str(p.relative_to(ROOT)): fingerprint(p) for p in sorted(paths)}


def build():
    reports = sorted((TARGET/'surefire-reports').glob('TEST-*.xml'))
    suites = {}
    for report in reports:
        suite = XML.parse(report).getroot()
        count = int(suite.get('tests'))
        require(count > 0 and count == len(suite.findall('testcase'))
                and all(int(suite.get(k)) == 0 for k in ('failures','errors','skipped')), report.name)
        require(suite.get('name') not in suites, 'Duplicate suite')
        suites[suite.get('name')] = count
    for expected, minimum in [('HybridTransportTest',20),('GovernanceTest',24),('AcceptanceMatrixTest',1187),
                              ('OrganizationAccessTest',17),('PmAcceptanceTest',400)]:
        require(sum(n for key,n in suites.items() if key.endswith('.'+expected)) >= minimum, expected)
    require(sum(suites.values()) >= 1827, 'Incomplete suite')
    files = [*reports, TARGET/('kehoach-'+VERSION+'.jar'), TARGET/'postgres.jar']
    required = {
        'governance':['PASS two separate','PASS evidence','PASS approval','PASS member'],
        'motion':['PASS motion'],
        'hybrid':['localhost TLSv1.3 X25519MLKEM768','db TLSv1.3 X25519MLKEM768',
                  'governance review','revocation passed','PASS prod session','Renewed client certificate accepted'],
        'browser':['validated 1440','validated 360','validated 680','role checks passed'],
        'signoff':['PASS'],
    }
    for name, checks in required.items():
        path = TARGET/(name+'.log')
        content = path.read_text()
        require(all(item in content for item in checks), name)
        if name == 'hybrid':
            for host in ('localhost','db'):
                for tls in ('-tls1_3','-tls1_2'):
                    require(f'{host} {tls} classical only refused' in content,'TLS fallback')
        files.append(path)
    restore = json.loads((TARGET/'recovery.json').read_text())
    require(restore['after']['tables']>=23 and restore['verified_sequences']>=10
            and all(restore[x] is True for x in ('tamper_rejected','wrong_key_rejected',
                                                'db_acl_checked','restored_write','cleanup')), 'Recovery drill')
    files.append(TARGET/'recovery.json')
    for key,jar in [('demo',TARGET/('kehoach-'+VERSION+'.jar')), ('prod',TARGET/'postgres.jar')]:
        path = TARGET/(key+'-inventory.json')
        inv = json.loads(path.read_text())
        require(inv['result']=='PASS' and inv['version']==VERSION and inv['sha256']==fingerprint(jar)
                and (key!='prod' or inv['postgresDriver']), key)
        files.append(path)
    sources = source()
    require(sources==json.loads((TARGET/'inputs.json').read_text()),'Source changed since start')
    return dict(version=VERSION,status='PENDING_EXTERNAL_REVIEW',tests=sum(suites.values()),
                suites=suites,inputs=sources,outputs={str(p.relative_to(ROOT)):fingerprint(p) for p in files})


if __name__ == '__main__':
    require(len(sys.argv)==2 and sys.argv[1] in ('begin','collect','verify'),'begin | collect | verify')
    if sys.argv[1]=='begin':
        for path in [REPORT,*[TARGET/(k+'.log') for k in ('governance','motion','browser','hybrid','signoff')]]:
            require(not path.exists(), 'Use a fresh build directory: '+path.name)
        TARGET.mkdir(exist_ok=True)
        (TARGET/'inputs.json').write_text(json.dumps(source(),sort_keys=True))
    else:
        current = build()
        if sys.argv[1]=='collect':
            with REPORT.open('x') as out:
                json.dump(current,out,indent=2,sort_keys=True)
        require(current==json.loads(REPORT.read_text()),'Evidence mismatch')
        print(current['status'],current['tests'],fingerprint(REPORT))
