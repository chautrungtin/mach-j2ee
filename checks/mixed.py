"""Local mixed workload with an isolated H2 store and a clean JVM restart."""
from argparse import ArgumentParser
from collections import Counter, defaultdict
from concurrent.futures import ThreadPoolExecutor
from contextlib import contextmanager
from datetime import date, timedelta
from hashlib import sha256
from http.client import HTTPConnection
from http.cookies import SimpleCookie
import json
import math
import os
from pathlib import Path
import re
import secrets
import subprocess
import tempfile
import threading
import time
from urllib.parse import urlencode


def check(condition, detail):
    if not condition:
        raise AssertionError(detail)


@contextmanager
def server(jar, root):
    # Do not inherit application settings, credentials or external data sources.
    env = {k: os.environ[k] for k in ('PATH', 'JAVA_HOME', 'LANG') if k in os.environ}
    env['HOME'] = str(root)
    log = root / 'server.log'
    with log.open('w') as output:
        proc = subprocess.Popen([
            'java', '-Xmx512m', '-Duser.home=' + str(root), '-jar', str(jar),
            '--spring.profiles.active=demo', '--server.address=127.0.0.1', '--server.port=0',
            '--app.dual-approval=true',
            '--spring.datasource.url=jdbc:h2:file:./qa;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE'
        ], cwd=root, env=env, stdout=output, stderr=subprocess.STDOUT)
        try:
            for _ in range(350):
                text = log.read_text()
                if proc.poll() is not None:
                    raise RuntimeError(text[-1700:])
                port = re.search(r'Tomcat started on port (\d+)', text)
                if port:
                    time.sleep(3)  # Let demo ApplicationRunner finish after the HTTP listener starts.
                    yield int(port[1])
                    break
                time.sleep(.1)
            else:
                raise TimeoutError('No loopback listener')
        finally:
            proc.terminate()
            try:
                proc.wait(15)
            except subprocess.TimeoutExpired:
                proc.kill()
                proc.wait()
                raise


class Session:
    def __init__(self, port, user, password='DuAn@2026'):
        self.conn = HTTPConnection('127.0.0.1', port, timeout=8)
        self.jar = SimpleCookie()
        self.token = ''
        self.token = self.call('/api/session')[1]['csrf']
        self.call('/login', 'POST', urlencode(dict(username=user, password=password)), 204)
        logged = self.call('/api/session')[1]
        check(logged['user'] == user, 'Mismatched session')
        self.token = logged['csrf']
        self.person = logged.get('personId')

    def call(self, url, method='GET', body=None, expected=200):
        headers = {'Cookie': self.jar.output(header='', sep=';').strip(), 'X-CSRF-TOKEN': self.token}
        if isinstance(body, dict):
            headers['Content-Type'] = 'application/json'
            body = json.dumps(body).encode()
        elif body is not None:
            headers['Content-Type'] = 'application/x-www-form-urlencoded'
        start = time.perf_counter()
        self.conn.request(method, url, body, headers)
        response = self.conn.getresponse()
        raw = response.read()
        ms = 1000 * (time.perf_counter()-start)
        if response.getheader('Set-Cookie'):
            self.jar.load(response.getheader('Set-Cookie'))
        if expected is not None:
            check(response.status == expected, (url, response.status, raw[:160]))
        return response.status, json.loads(raw or '{}'), ms


def workload(port, rounds):
    admin = Session(port, 'admin')
    reviewer = secrets.token_hex(15)
    admin.call('/api/accounts', 'POST', dict(username='reviewer', role='ADMIN', enabled=True,
               password=reviewer, projectIds=[]), 204)
    clients = ([Session(port, 'viewer') for _ in range(12)] +
               [Session(port, 'admin') for _ in range(4)] +
               [Session(port, 'member') for _ in range(4)] +
               [admin, Session(port, 'reviewer', reviewer), Session(port, 'member'), Session(port, 'member')])
    initial = admin.call('/api/data')[1]
    tasks = initial['tasks'][:5]
    project = tasks[0]['projectId']
    task_id = tasks[0]['id']
    expected_jobs = [t for t in initial['tasks'] if t['projectId']==project]
    all_ids = [t['id'] for t in expected_jobs]
    high_ids = [t['id'] for t in expected_jobs if t['priority']=='HIGH']
    people = {t['personId'] for t in expected_jobs}
    people.update(r['personId'] for r in initial['risks'] if r['projectId']==project)
    people.add(clients[0].person)
    check(len(all_ids)==8 and high_ids and None not in people,'demo fixture')
    monday = date.fromisoformat(tasks[0]['start'])
    monday -= timedelta(days=monday.weekday())
    reads = ['/api/data', f'/api/tasks-page?projectId={project}&limit=5', f'/api/plans/{project}',
             f'/api/workload?start={monday}', f'/api/pm?projectId={project}', '/api/tasks-page?priority=HIGH']

    def bill(i):
        return dict(title='Máy chủ QA '+str(i), projectId=project, category='Hạ tầng',
                    amount=150000+i, date=tasks[0]['start'])
    pending = admin.call('/api/costs', 'POST', bill(0), 201)[1]
    admin.call('/api/costs/'+str(pending['id']), 'PUT', dict(pending, status='APPROVED'), 409)
    durations = defaultdict(list)
    histogram = Counter()
    spent = int(initial['totals']['spent'])
    comments = set()
    bills = []
    barrier = threading.Barrier(len(clients), timeout=12)
    paths = Counter()

    def worker(i):
        if i < 12:
            path = reads[(i+tick) % len(reads)]
            args = path, 'GET', None, 200
        elif i < 20:
            job = tasks[i-11] if i < 16 else tasks[0]
            args = ('/api/tasks/'+str(job['id']), 'PUT', dict(job, spent=job['spent']+.25),
                    200 if i < 16 else None)
        elif i == 20:
            args = '/api/costs', 'POST', bill(tick+1), 201
        elif i == 21:
            args = '/api/costs/'+str(pending['id']), 'PUT', dict(pending, status='APPROVED'), 200
        else:
            note = dict(type='COMMENT', status='LOGGED', taskId=task_id, projectId=project,
                        personId=tasks[0]['personId'], start=tasks[0]['start'], title=f'QA-NOTE-{tick}-{i}')
            args = '/api/pm', 'POST', note, 201
        barrier.wait()
        return clients[i].call(*args)

    with ThreadPoolExecutor(max_workers=len(clients)) as pool:
        started = time.monotonic()
        for tick in range(rounds):
            time.sleep(max(0, started+tick-time.monotonic()))
            records = list(pool.map(worker, range(len(clients))))
            for i, (status, body, elapsed) in enumerate(records):
                histogram[status] += 1
                if i < 12:
                    path = reads[(i+tick) % len(reads)]
                    paths[path] += 1
                    if path == '/api/data':
                        check(not body['costs'] and not body['events'] and 'totals' not in body
                              and [p['id'] for p in body['projects']]==[project]
                              and 'budget' not in body['projects'][0]
                              and [t['id'] for t in body['tasks']]==all_ids, path)
                    elif path.startswith('/api/tasks-page'):
                        expected_ids = high_ids if 'priority=' in path else all_ids[:5]
                        check([item['id'] for item in body['items']]==expected_ids and
                              all(x['projectId']==project for x in body['items']),path)
                    elif path.startswith('/api/pm'):
                        check(len(body['items'])>=13 and body['total']>=13 and
                              all(x['projectId']==project for x in body['items']), path)
                    elif path.startswith('/api/plans'):
                        check('budget' not in body and len(body['items'])==8 and
                              sorted(t['id'] for t in body['items'])==all_ids, path)
                    elif path.startswith('/api/workload'):
                        check({x['personId'] for x in body}==people and
                              all('rate' not in x and 'estimate' not in x for x in body), path)
                key = 'reads' if i < 12 else 'conflicts' if status == 409 else 'writes'
                durations[key].append(elapsed)
            contested = records[16:20]
            check(sorted(r[0] for r in contested)==[200,409,409,409], ('race', tick))
            updated = [next(r[1] for r in contested if r[0]==200)] + [r[1] for r in records[12:16]]
            for old, new in zip(tasks, updated):
                check(new['id']==old['id'] and new['version']==old['version']+1 and
                      new['spent']==old['spent']+.25, ('lost update', tick))
            tasks = updated
            approved = records[21][1]
            check(approved['id']==pending['id'] and approved['status']=='APPROVED', 'approval')
            bills.append(approved)
            spent += approved['amount']
            pending = records[20][1]
            check(pending['status']=='PENDING', 'creation')
            for index in (22,23):
                note = records[index][1]
                check(note['author']=='member' and note['status']=='LOGGED','comment')
                comments.add(note['title'])
        duration = time.monotonic()-started
    check(histogram=={200:18*rounds, 201:3*rounds, 409:3*rounds},histogram)
    check(len(comments)==2*rounds,'comment count')

    def stats(samples):
        samples.sort()
        return {'n':len(samples), **{f'p{p}_ms':round(samples[math.ceil(len(samples)*p/100)-1],2)
                for p in (50,95,99)}}
    metrics = dict(sessions=len(clients), rounds=rounds, seconds=round(duration,2),
                   http=histogram, reads_by_path=paths, **{k:stats(v) for k,v in durations.items()})

    targets = dict(reads=500,writes=750,conflicts=750)
    metrics['p95_target_ms'] = targets
    for category, limit in targets.items():
        check(metrics[category]['p95_ms'] < limit,(category,'p95 above target',metrics[category]))
    def verify(session):
        data = session.call('/api/data')[1]
        current = {r['id']:r for r in data['tasks']}
        check(all(current[job['id']]==job for job in tasks), 'persisted jobs')
        actual = {r['id']:r for r in data['costs']}
        check(len(actual)==len(initial['costs'])+rounds+1, 'bill count')
        check(all(actual[b['id']]==b for b in bills+[pending]),'persisted costs')
        check(int(data['totals']['spent'])==spent, 'ledger mismatch')
        found = set()
        page = 0
        while True:
            response = session.call(f'/api/pm?projectId={project}&type=COMMENT&q=QA-NOTE-&size=100&page={page}')[1]
            found.update(item['title'] for item in response['items'])
            page += 1
            if page*100 >= response['total']:
                break
        check(found==comments and response['total']==len(comments), 'persisted comments')
        return dict(comment_count=len(comments), approved=len(bills), pending=1,
                    delta_spent=spent-int(initial['totals']['spent']),
                    task_versions=[current[job['id']]['version'] for job in tasks])
    metrics['before_restart'] = verify(admin)
    for client in clients:
        client.conn.close()
    return metrics, verify


if __name__ == '__main__':
    ap = ArgumentParser(description=__doc__)
    ap.add_argument('jar',type=Path)
    ap.add_argument('--rounds',type=int,default=60)
    args=ap.parse_args()
    check(1<=args.rounds<=300,'Choose 1–300 rounds')
    jar=args.jar.resolve(strict=True)
    digest=sha256(jar.read_bytes()).hexdigest()
    with tempfile.TemporaryDirectory(prefix='qa-mixed-') as temp:
        root=Path(temp)
        with server(jar,root) as port:
            metrics, verify=workload(port,args.rounds)
        check(sha256(jar.read_bytes()).hexdigest()==digest,'JAR changed')
        with server(jar,root) as port:
            metrics['after_restart']=verify(Session(port,'admin'))
        check(metrics['before_restart']==metrics['after_restart'],'restart')
        print(json.dumps(dict(sha256=digest,**metrics),indent=2))
