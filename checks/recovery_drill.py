"""Throwaway PostgreSQL failover + authenticated off-instance backup drill.
No user-supplied connection, mount, name or input archive is accepted.
"""
from pathlib import Path
from datetime import datetime, timezone
import hashlib
import json
import os
import secrets
import subprocess as sp
import tempfile
import time

ROOT = Path(__file__).resolve().parents[1]
IMAGE = 'postgres:17-bookworm'
RUN = 'khdr-' + secrets.token_hex(8)
LABEL = 'vn.kehoach.drill=' + RUN
SOCKET = RUN + '-socket'
nodes = {}


def require(test, message):
    if not test:
        raise RuntimeError(message)


def docker(*args, data=None, timeout=90):
    return sp.run(['docker', *args], input=data, stdout=sp.PIPE,
                  timeout=timeout, check=True).stdout


def start(node):
    flags = ['run', '--pull=never', '-d', '--label', LABEL, '--name', RUN+'-'+node,
             '--network', 'none', '--memory=768m',
             '--tmpfs', '/var/lib/postgresql/data:uid=999,gid=999,mode=0700,size=384m']
    settings = ['-c', 'listen_addresses=', '-c', 'shared_buffers=32MB']
    if node == 'standby':
        args = ['-v', SOCKET+':/source:ro', '--user', 'postgres', '--entrypoint', 'sh',
                IMAGE, '-ec', '''
                  pg_basebackup -h /source -U postgres -D "$PGDATA" -R -X stream -c fast
                  exec postgres "$@"
                ''', 'init', *settings]
    else:
        if node == 'primary':
            flags.extend(['-v', SOCKET+':/var/run/postgresql'])
        # The temporary init password is generated inside the isolated container.
        args = ['-e', 'POSTGRES_DB=kehoach', '--entrypoint', 'bash', IMAGE, '-ec',
                'export POSTGRES_PASSWORD="$(head -c 32 /dev/urandom | base64)"\n'
                'exec docker-entrypoint.sh postgres "$@"', 'init', *settings]
    nodes[node] = docker(*flags, *args).decode().strip()
    try:
        wait_for(node, 'SELECT pg_is_in_recovery()', 't' if node == 'standby' else 'f')
    except Exception:
        print(docker('logs', '--tail', '10', nodes[node]).decode())
        raise


def execute(node, *cmd, data=None):
    return docker('exec', '-i', '--user', 'postgres', nodes[node], *cmd, data=data)


def sql(node, command):
    return execute(node, 'psql', '-XqAt', '-v', 'ON_ERROR_STOP=1',
                   '-d', 'kehoach', data=command.encode()).decode().strip()


def wait_for(node, statement, expected):
    until = time.monotonic()+45
    while time.monotonic() < until:
        cmd = ['docker', 'exec', '-u', 'postgres', nodes[node], 'sh', '-ec',
               'grep -qx postgres /proc/1/comm && exec psql -XqAt -d kehoach -c "$1"',
               'ready', statement]
        result = sp.run(cmd, stdout=sp.PIPE, stderr=sp.PIPE, timeout=8)
        if result.returncode == 0 and result.stdout.decode().strip() == expected:
            return
        time.sleep(.25)
    raise RuntimeError('Readiness timeout: '+node+' '+statement)


def fixture():
    source = ROOT/'src/main/resources'
    deploy = ROOT/'deploy'
    setup = [source/(file+'.sql') for file in ('schema', 'upgrade', 'accounts', 'pm', 'plans', 'charter', 'governance')]
    setup += [deploy/(file+'-grants.sql') for file in ('upgrade', 'accounts', 'pm', 'plans', 'charter', 'governance')]
    # Use deployed grants, replacing only the password-file directive with a disabled password.
    permissions = (deploy/'permissions.sql').read_text()
    permissions = '\n'.join(line for line in permissions.splitlines() if not line.startswith(r'\set db_pass'))
    permissions = permissions.replace("PASSWORD :'db_pass'", 'PASSWORD NULL')
    scripts = [p.read_text() for p in setup]
    scripts.insert(7, permissions)
    sql('primary', '\n'.join(scripts)+"""
      INSERT INTO projects(name,code,start_date,end_date,budget,status,description)
        VALUES ('Dự án kiểm tra','DR01','2026-01-01','2026-12-31',500000000,'ACTIVE','Nội bộ');
      INSERT INTO people(name,job_role,capacity,rate)
        SELECT 'Thành viên '||i,'Kiểm thử',40,100000 FROM generate_series(1,100) i;
      INSERT INTO tasks(project_id,title,person_id,start_date,end_date,status,priority,hours,spent,description)
        SELECT 1,'Việc '||i,(i-1)%100+1,'2026-01-01','2026-12-31','DOING','HIGH',8,2,'Nội dung '||i
        FROM generate_series(1,20000) i;
      INSERT INTO costs(project_id,title,amount,incurred_on,category,status)
        SELECT 1,'Khoản chi '||i,100000,'2026-10-01','Thiết bị','APPROVED' FROM generate_series(1,1000) i;
      INSERT INTO risks(project_id,title,person_id,probability,impact,response,status)
        VALUES (1,'Trễ hạn',1,4,4,'Điều chỉnh lịch','OPEN');
      INSERT INTO holidays(off_date,title) VALUES ('2026-01-01','Năm mới');
      INSERT INTO rate_periods VALUES (1,'2026-06-30',100000);
      INSERT INTO accounts(username,password_hash,user_role,person_id,enabled)
        VALUES ('qa','disabled','MEMBER',1,false);
      INSERT INTO project_members VALUES ('qa',1);
      INSERT INTO auth_limits VALUES ('test',0,0);
      INSERT INTO pm_records(project_id,entry_type,title,description,person_id,start_date,end_date,status,resolution,author)
        VALUES (1,'SPRINT','Đợt đầu','Chạy thử',1,'2026-01-01','2026-01-31','OPEN','','qa');
      INSERT INTO pm_sprint_tasks VALUES (1,1,1);
      INSERT INTO task_links VALUES (1,1,2,1);
      INSERT INTO baselines(project_id,label,actor,end_date,budget) VALUES (1,'Bản đầu','qa','2026-12-31',500000000);
      INSERT INTO baseline_tasks VALUES (1,1,'Việc 1','2026-01-01','2026-12-31',8);
      INSERT INTO charters VALUES (1,1,'Mục tiêu','Trong dự án','Bên ngoài','Hoàn thành','Ban điều hành');
      INSERT INTO governance_submissions(project_id,version,title,purpose,tool_name,risk_level,data_class,
        owner_name,criteria,evidence,reference_text,created_by,status)
        VALUES(1,1,'Hồ sơ thử','Tổng hợp','Thử','LOW','PUBLIC','QA','Chính xác','Kết quả','Mẫu','qa','APPROVED');
      INSERT INTO governance_reviews(submission_id,revision,actor,decision,review_note,evidence,criteria_met,data_checked,human_checked)
        VALUES(1,1,'reviewer','APPROVED','Đã đối chiếu','Biên bản',true,true,true);
      INSERT INTO work_packages VALUES (1,1,'Gói đầu');
      INSERT INTO package_tasks VALUES (1,1,1);
      INSERT INTO package_roles VALUES (1,1,1,'A');
    """)


def verify(node):
    # Serialize every table, every column, including nulls. Both clusters use the same PG image.
    statements = sql(node, """
        SELECT format('SELECT %L, count(*), encode(sha256(convert_to(coalesce(string_agg(txt,chr(10) ORDER BY txt COLLATE "C"),''''),''UTF8'')),''hex'')
        FROM (SELECT row_to_json(r)::text txt FROM public.%I r) records;',tablename,tablename)
        FROM pg_tables WHERE schemaname='public' ORDER BY tablename;
    """)
    manifest = sql(node, statements)
    counts = [int(row.split('|')[1]) for row in manifest.splitlines()]
    require(len(counts) >= 23 and min(counts) > 0, 'Missing fixture or empty table')
    checks = sql(node, """
        SELECT count(*) FROM tasks;
        SELECT sum(amount) FROM costs WHERE status='APPROVED';
        SELECT has_table_privilege('kehoach_app','events','INSERT'),
               has_table_privilege('kehoach_app','events','DELETE');
        SELECT count(*) FROM events WHERE action='before-failure';
        SELECT count(*) FROM pg_database, LATERAL aclexplode(coalesce(datacl,acldefault('d',datdba))) acl
          WHERE datname='kehoach' AND acl.grantee=0;
        SELECT has_database_privilege('kehoach_app','kehoach','CONNECT'),
               has_database_privilege('kehoach_app','kehoach','CREATE'),
               has_database_privilege('kehoach_app','kehoach','TEMP');
    """)
    require(checks == '20000\n100000000\nt|f\n1\n0\nt|f|f', 'Unexpected business totals or grants: '+checks)
    return dict(tables=len(counts), rows=sum(counts),
                sha256=hashlib.sha256(manifest.encode()).hexdigest())


def sequence_state(node):
    # Physical promotion can skip reserved values. Only compare dump source with logical restore.
    statements = sql(node, """
        SELECT format('SELECT %L,last_value,is_called FROM public.%I;',sequencename,sequencename)
        FROM pg_sequences WHERE schemaname='public' ORDER BY sequencename;
    """)
    require(bool(statements), 'Missing sequence metadata')
    return sql(node, statements)


# No secrets are passed as command arguments. Node authenticates before stdout is released.
CRYPTO = """
const crypto=require('node:crypto'), fs=require('node:fs')
const data=fs.readFileSync(0), key=data.subarray(0,32), blob=data.subarray(32)
if(process.argv[1]==='seal'){
  const iv=crypto.randomBytes(12), cipher=crypto.createCipheriv('aes-256-gcm',key,iv)
  const ciphertext=Buffer.concat([cipher.update(blob),cipher.final()])
  process.stdout.write(Buffer.concat([iv,cipher.getAuthTag(),ciphertext]))
}else{
  const decipher=crypto.createDecipheriv('aes-256-gcm',key,blob.subarray(0,12))
  decipher.setAuthTag(blob.subarray(12,28))
  try{process.stdout.write(Buffer.concat([decipher.update(blob.subarray(28)),decipher.final()]))}
  catch{process.exitCode=2}
}
"""


def transform(key, mode, payload, reject=False):
    result = sp.run(['node', '-e', CRYPTO, mode], input=key+payload, stdout=sp.PIPE,
                    timeout=30)
    if reject:
        require(result.returncode == 2 and not result.stdout, 'Authentication failure not enforced')
    else:
        result.check_returncode()
        return result.stdout


def remove(node):
    # Only IDs returned by this process, and only containers with the random ownership label.
    cid = nodes[node]
    label = docker('inspect','--format','{{index .Config.Labels "vn.kehoach.drill"}}',cid)
    require(label.decode().strip() == RUN, 'Unexpected ownership')
    docker('rm', '-f', '-v', cid)
    del nodes[node]


def drill():
    start('primary')
    fixture()
    start('standby')
    sql('primary', "ALTER SYSTEM SET synchronous_standby_names = '*'; SELECT pg_reload_conf();")
    wait_for('primary',"SELECT sync_state FROM pg_stat_replication WHERE state='streaming'",'sync')
    sql('primary', """
        SET synchronous_commit='remote_apply';
        SET ROLE kehoach_app;
        INSERT INTO events(actor,action,entity_type,entity_id) VALUES ('qa','before-failure','projects',1);
    """)
    baseline=verify('primary')
    require(verify('standby') == baseline, 'Streaming copy mismatch')
    started=time.monotonic()
    docker('kill','--signal=KILL',nodes['primary'])
    require(docker('inspect','--format','{{.State.Running}}',nodes['primary']).strip()==b'false',
            'Primary is not fenced')
    require(sql('standby','SELECT pg_promote(true,30)')=='t','Promotion failed')
    promoted=time.monotonic()-started
    require(verify('standby') == baseline, 'Promotion changed baseline data')
    marker=sql('standby',"""
        SET ROLE kehoach_app;
        INSERT INTO events(actor,action,entity_type,entity_id)
          VALUES ('qa','after-failure','projects',1) RETURNING id;
    """)
    require(int(marker)>1,'Write unavailable')
    promotion=time.monotonic()-started
    expected=verify('standby')
    sequences=sequence_state('standby')
    require(expected['rows']==baseline['rows']+1,'Missing marker')
    with tempfile.TemporaryDirectory(prefix=RUN+'-') as path:
        archive=Path(path)/'synthetic.dump.gcm'
        key=secrets.token_bytes(32)
        started=time.monotonic()
        archive.write_bytes(transform(key,'seal',execute('standby','pg_dump','-Fc','kehoach')))
        backup=time.monotonic()-started
        raw=archive.read_bytes()
        transform(key,'open',raw[:-1]+bytes([raw[-1]^1]),True)
        transform(secrets.token_bytes(32),'open',raw,True)
        remove('standby')
        remove('primary')
        started=time.monotonic()
        start('restore')
        sql('restore',"""
            CREATE ROLE kehoach_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD NULL;
            REVOKE ALL ON DATABASE kehoach FROM PUBLIC;
            GRANT CONNECT ON DATABASE kehoach TO kehoach_app;
        """)
        execute('restore','pg_restore','--no-owner','-e','-1','-d','kehoach',
                data=transform(key,'open',archive.read_bytes()))
        actual=verify('restore')
        require(expected==actual,'Restore mismatch')
        require(sequence_state('restore')==sequences,'Sequence state mismatch')
        next_id=sql('restore',"""
            SET ROLE kehoach_app;
            INSERT INTO events(actor,action,entity_type,entity_id)
              VALUES ('qa','after-restore','projects',1) RETURNING id;
        """)
        require(int(next_id)>int(marker),'Restore not writable')
        return dict(utc=datetime.now(timezone.utc).isoformat(),run=RUN,containers=3,
                    promotion_seconds=round(promoted,3),
                    failover_and_validation_seconds=round(promotion,3),backup_seconds=round(backup,3),
                    restore_and_verify_seconds=round(time.monotonic()-started,3),
                    encrypted_bytes=len(raw),wrong_key_rejected=True,tamper_rejected=True,
                    before=baseline,after=actual,restored_write=True,
                    verified_sequences=len(sequences.splitlines()),db_acl_checked=True)


if __name__=='__main__':
    require(not any(os.getenv(k) for k in ('DOCKER_HOST','DOCKER_CONTEXT')), 'Local Docker only')
    endpoint=docker('context','inspect','--format','{{.Endpoints.docker.Host}}')
    require(endpoint.startswith(b'unix://'),'A local Docker socket is required')
    image=docker('image','inspect','--format','{{.Id}}',IMAGE).decode().strip()
    docker('volume','create','--label',LABEL,SOCKET)
    try:
        result=drill()
    finally:
        for name in list(nodes):
            remove(name)
        owner=docker('volume','inspect','--format','{{index .Labels "vn.kehoach.drill"}}',SOCKET)
        require(owner.decode().strip()==RUN,'Unexpected socket volume owner')
        docker('volume','rm',SOCKET)
    print(json.dumps(dict(result,image=image,cleanup=True),indent=2))
