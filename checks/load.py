"""Local PostgreSQL acceptance run. KH_KEYS must point to an isolated QA kit.
python3 checks/load.py machqa2 --seed --minutes 15
Use --old --port 18443 on the previous version. Redirect stdout to save JSONL.
"""
from argparse import ArgumentParser
from concurrent.futures import ThreadPoolExecutor
from http.client import HTTPSConnection
from http.cookies import SimpleCookie
import json, math, os, re, ssl, subprocess, sys, threading, time
from pathlib import Path
from urllib.parse import urlencode

fixture = """
BEGIN;
DO $$
BEGIN
 IF EXISTS (SELECT 1 FROM projects) OR EXISTS (SELECT 1 FROM people)
 THEN RAISE EXCEPTION 'Require fresh QA volume'; END IF;
END $$;
INSERT INTO projects(name,code,start_date,end_date,budget,status,description)
 SELECT 'Dự án '||i, 'QA'||i, '2026-01-01', '2027-12-31', 90000000, 'ACTIVE', ''
 FROM generate_series(1,20) i;
INSERT INTO people(name,job_role,capacity,rate)
 SELECT 'Nhân sự '||i, 'Kiểm thử', 40, 180000 FROM generate_series(1,100) i;
WITH p AS (SELECT id,row_number() OVER(ORDER BY id)-1 idx FROM projects),
     u AS (SELECT id,row_number() OVER(ORDER BY id)-1 idx FROM people)
INSERT INTO tasks(project_id,title,person_id,start_date,end_date,status,priority,hours,spent,description)
 SELECT p.id, 'Kiểm thử chức năng '||i, u.id, DATE '2026-01-01'+i%700,
 DATE '2026-01-05'+i%700, (ARRAY['DOING','DONE','TODO','REVIEW'])[1+i/20%4],
 'MEDIUM',16,8,'Đối chiếu kết quả với biên bản nghiệm thu.'
 FROM generate_series(0,9999) i JOIN p ON i%20=p.idx JOIN u ON i%100=u.idx;
ANALYZE tasks;
COMMIT;
"""

def run():
    ap = ArgumentParser(description=__doc__)
    ap.add_argument('project')
    ap.add_argument('--port', type=int, default=8443, choices=(8443,18443))
    ap.add_argument('--seed', action='store_true')
    ap.add_argument('--old', action='store_true')
    ap.add_argument('--minutes', type=float, default=15)
    ap.add_argument('--users', type=int, default=50)
    ap.add_argument('--pace', type=float, default=15)
    args = ap.parse_args()
    if not re.fullmatch('machqa[a-z0-9]+', args.project) or not (1 <= args.users <= 50 and
           1 <= args.pace <= 60 and 0 < args.minutes <= 15):
        ap.error('Expected isolated machqa project, 1–50 sessions and 1–60s pace for at most 15 min')
    keys = Path(os.environ['KH_KEYS'])/'private'
    ctx = ssl.create_default_context(cafile=str(keys/'portal.crt'))
    ctx.load_cert_chain(str(keys/'device.crt'),str(keys/'device.key'))
    auth = urlencode(dict(username='admin',password=(keys/'admin.password').read_text().strip()))
    endpoints = ['/api/data'] + ([] if args.old else ['/api/tasks-page?limit=50'])
    if args.seed:
        if os.environ.get('DOCKER_HOST') or os.environ.get('DOCKER_CONTEXT'):
            sys.exit('Use local default Docker context')
        target = subprocess.check_output(['docker','context','inspect','--format','{{.Endpoints.docker.Host}}'],text=True)
        if not target.startswith('unix://'):
            sys.exit('Local Unix socket required')
        subprocess.run(['docker','compose','-p',args.project,'-f','deploy/compose.yaml',
                        'exec','-T','-u','postgres','db','psql','-X','-v','ON_ERROR_STOP=1','-d','kehoach'],
                        input=fixture,text=True,stdout=sys.stderr,check=True)

    def login():
        conn = HTTPSConnection('127.0.0.1',args.port,timeout=12,context=ctx)
        cookies = SimpleCookie()
        token = ''
        def request(path,body=None):
            headers = {'Cookie':cookies.output(header='',sep=';').strip(),
                       'X-CSRF-TOKEN':token,'Content-Type':'application/x-www-form-urlencoded'}
            conn.request('POST' if body else 'GET',path,body,headers)
            response = conn.getresponse()
            raw = response.read()
            if response.status not in (200,204):
                raise RuntimeError(path+' HTTP '+str(response.status))
            if response.getheader('Set-Cookie'):
                cookies.load(response.getheader('Set-Cookie'))
            return raw
        token = json.loads(request('/api/session'))['csrf']
        request('/login',auth)
        token = json.loads(request('/api/session'))['csrf']
        return request

    sessions = []
    for i in range(args.users):
        if i:
            time.sleep(.7)
        sessions.append(login())
        if not i:
            data = json.loads(sessions[0](endpoints[0]))
            count = len(data['tasks']) if args.old else sum(t['count'] for t in data['taskCounts'])
            if count != 10000:
                sys.exit(f'Expected 10000 tasks, found {count}')
            if not args.old and len(json.loads(sessions[0](endpoints[1]))['items']) != 50:
                sys.exit('Page mismatch')
    clock = time.monotonic
    start = clock()
    results = {url:[] for url in endpoints}
    print(json.dumps(dict(**vars(args),count=count,started=time.strftime('%FT%T%z'))),flush=True)

    def worker(pair):
        index, request = pair
        due = start + index * args.pace / args.users
        while due < start + 60*args.minutes:
            time.sleep(max(0, due-clock()))
            for url in endpoints:
                begin = clock()
                try:
                    size = len(request(url))
                    results[url].append((1000*(clock()-begin),size))
                except Exception as exc:
                    results[url].append((None,0))
                    print(type(exc).__name__,url,file=sys.stderr)
            due += args.pace
        request('/logout','x=1')
    with ThreadPoolExecutor(args.users) as pool:
        list(pool.map(worker,enumerate(sessions)))
    for url, rows in results.items():
        latencies = sorted(t for t,_ in rows if t is not None)
        n = len(latencies)
        def pct(p):
            return round(latencies[math.ceil(n*p)-1],2) if n else None
        print(json.dumps(dict(url=url,requests=len(rows),errors=len(rows)-n,p50_ms=pct(.50),
              p95_ms=pct(.95),p99_ms=pct(.99),avg_bytes=sum(size for _,size in rows)//max(1,n))),flush=True)

if __name__ == '__main__':
    run()
