"""Restore a trusted, locally generated QA dump into a new database. Never overwrite a database."""
import os, re, subprocess, sys, time, hashlib
from pathlib import Path

if not __debug__: raise SystemExit('Do not disable verification with -O')
name=sys.argv[1]
if not re.fullmatch(r'machqa[a-z0-9]+',name) or os.getenv('DOCKER_HOST') or os.getenv('DOCKER_CONTEXT'):
    raise SystemExit('Require isolated machqa project and local Docker socket')
endpoint=subprocess.check_output(['docker','context','inspect','--format','{{.Endpoints.docker.Host}}'],text=True)
if not endpoint.startswith('unix://'): raise SystemExit('Local Docker socket required')
prefix=['docker','compose','-p',name,'-f','deploy/compose.yaml','exec','-T','-u','postgres','db']
def invoke(*cmd,data=None):
    return subprocess.run(prefix+list(cmd),input=data,stdout=subprocess.PIPE,check=True).stdout
def query(database,sql):
    return invoke('psql','-X','-qAt','-v','ON_ERROR_STOP=1','-d',database,'-c',sql).decode().strip()

started=time.monotonic()
target='restore_'+os.urandom(6).hex()
dump=invoke('pg_dump','-Fc','kehoach')
invoke('createdb','-T','template0',target)
query(target,f"REVOKE ALL ON DATABASE {target} FROM PUBLIC; GRANT CONNECT ON DATABASE {target} TO kehoach_app")
invoke('pg_restore','--no-owner','-e','-1','-d',target,data=dump)
print('restored',target,'elapsed_seconds',round(time.monotonic()-started,2))
def fingerprint(database):
    # Stable order over every column of every public table. Report counts only.
    return query(database,"""
        SELECT string_agg(format('SELECT %L, count(*), md5(coalesce(string_agg(md5(row_to_json(r)::text), '''' ORDER BY md5(row_to_json(r)::text)), '''')) FROM %I r',
                                tablename, tablename),' UNION ALL ' ORDER BY tablename)
        FROM pg_tables WHERE schemaname='public'
    """)
source=fingerprint('kehoach')
assert source==fingerprint(target)
a=query('kehoach',source)
b=query(target,source)
assert a==b
print('verified tables',len(a.splitlines()),'rows',sum(int(s.split('|')[1]) for s in a.splitlines()))
print('totals',query(target,"SELECT coalesce(sum(amount),0) FROM costs WHERE status='APPROVED'"))
print('backup SHA256',hashlib.sha256(dump).hexdigest())
print('application rights',query(target,"SELECT has_table_privilege('kehoach_app','events','INSERT'),has_table_privilege('kehoach_app','events','DELETE')"))

acl = '''SELECT has_database_privilege('kehoach_app',current_database(),'CONNECT'),
                has_database_privilege('kehoach_app',current_database(),'CREATE'),
                has_database_privilege('kehoach_app',current_database(),'TEMP'),
                EXISTS(SELECT FROM pg_database d, aclexplode(coalesce(d.datacl,acldefault('d',d.datdba))) a
                       WHERE datname=current_database() AND a.grantee=0),
                has_table_privilege('kehoach_app','events','INSERT'),
                has_table_privilege('kehoach_app','events','DELETE')'''
assert query('kehoach',acl)==query(target,acl)=='t|f|f|f|t|f'
print('database and audit permissions verified')
