"""Write an independent fixture to disposable localhost PostgreSQL, never real customer data."""
import urllib.request as u, urllib.parse, urllib.error, ssl, json, os, http.cookiejar, secrets, threading
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
if not __debug__ or os.getenv('KH_TEST_DB')!='ephemeral': raise SystemExit('Use a dedicated acceptance database')
keys=Path(os.environ['KH_KEYS'])/'private'
ctx=ssl.create_default_context(cafile=str(keys/'portal.crt'))
ctx.load_cert_chain(str(keys/'device.crt'),str(keys/'device.key'))
url='https://localhost:'+os.environ.get('KH_PORT','28443')
def session(name,password):
    client=u.build_opener(u.HTTPSHandler(context=ctx),u.HTTPCookieProcessor(http.cookiejar.CookieJar()))
    token=''
    def req(path,method='GET',data=None,status=200):
        typ='application/json'
        if type(data)==dict:data=json.dumps(data).encode()
        elif data:typ='application/x-www-form-urlencoded'
        try:r=client.open(u.Request(url+path,data=data,headers={'X-CSRF-TOKEN':token,'Content-Type':typ},method=method))
        except urllib.error.HTTPError as e:r=e
        assert r.status==status,(path,method,r.status,status)
        return json.loads(r.read() or b'{}') if status<400 else status
    token=req('/api/session')['csrf']
    req('/login','POST',urllib.parse.urlencode({'username':name,'password':password}).encode(),204)
    token=req('/api/session')['csrf']
    return req

suffix=secrets.token_hex(4)
a=session('admin',(keys/'admin.password').read_text().strip())
password=secrets.token_hex(20)
bname='review'+suffix
a('/api/accounts','POST',dict(username=bname,role='ADMIN',personId=None,enabled=True,projectIds=[],password=password),204)
b=session(bname,password)
p=a('/api/projects','POST',dict(name='Đối chiếu hệ thống',code='QC'+suffix.upper(),start='2026-01-01',end='2027-12-31',
    budget=350000000,status='ACTIVE',description='Thử nghiệm'),201)
pid=p['id']
submission=dict(projectId=pid,title='Đối chiếu báo cáo',purpose='So khớp số liệu',tool='Công cụ thử nội bộ',
    risk='HIGH',dataClass='INTERNAL',owner='Nhóm thử',criteria='Không lệch tổng',evidence='Biên bản thử',reference='Tổng kiểm soát')
a('/api/governance','POST',dict(submission,dataClass='RESTRICTED'),400)
item=a('/api/governance','POST',submission,201)
review='/api/governance/'+str(item['id'])+'/review'
form=dict(version=0,decision='APPROVED',note='Đối chiếu xong',evidence='Kiểm tra độc lập',criteriaMet=True,dataChecked=True,humanChecked=True)
a(review,'POST',form,403)
b(review,'POST',dict(form,dataChecked=False),400)
assert b(review,'POST',form)['status']=='APPROVED'
b(review,'POST',form,409)
a(review,'POST',dict(form,version=1,decision='SUSPENDED',note='Thay đổi phạm vi'))
record=b('/api/governance?projectId='+str(pid))[0]
assert record['version']==2 and record['status']=='SUSPENDED'
assert [x['actor'] for x in record['history']]==[bname,'admin']
print('governance review, data limits, independent approval, stale version, suspension passed')
barrier=threading.Barrier(2)
def worker(client):
    barrier.wait(5)
    try:
        client('/api/projects/'+str(pid),'PUT',dict(p,budget=380000000 if client==a else 390000000))
        return 200
    except AssertionError as err:
        if err.args[0][2]==409:return 409
        raise
with ThreadPoolExecutor(2) as pool:
    results=sorted(pool.map(worker,[a,b]))
    assert results==[200,409]
    print('concurrent update',results)
people=[a('/api/people','POST',dict(name='QA '+n,role='Kiểm thử',capacity=40,rate=200000),201)['id'] for n in ['An','Bình']]
ids=[a('/api/tasks','POST',dict(projectId=pid,personId=people[0],title='Việc '+n,start='2026-06-01',end='2026-06-05',
        hours=40,spent=2,status='DOING',priority='HIGH',description=''),201)['id'] for n in ['A','B']]
a('/api/charter/'+str(pid),'PUT',dict(version=0,purpose='Kiểm tra',inScope='Gói thử',outScope='Triển khai',successCriteria='Đủ dữ liệu',sponsor='Đội QA',
    packages=[dict(title='Kiểm tra liên kết',taskIds=ids,responsible=people[0],accountable=people[1],consulted=[],informed=[])]))
plan='/api/plans/'+str(pid)
a(plan+'/links','POST',dict(predecessor=ids[0],successor=ids[1],lag=2),201)
a(plan+'/baseline','POST',dict(label='Lần 1'),201)
assert a(plan)['finish']=='2026-06-12'
assert len(a('/api/charter/'+str(pid))['tasks'])==2
print('charter, project links, baseline passed')
entry=a('/api/pm','POST',dict(projectId=pid,personId=people[0],type='TIME',taskId=ids[0],title='Rà soát',start='2026-06-03',hours=7.5,status='PENDING'),201)
decision=dict(entry,status='APPROVED',resolution='Đối chiếu bảng công')
a('/api/pm/'+str(entry['id']),'PUT',decision,409)
b('/api/pm/'+str(entry['id']),'PUT',decision)
assert b('/api/pm?projectId='+str(pid))['items'][0]['status']=='APPROVED'
for i in range(20):
    cost=a('/api/costs','POST',dict(projectId=pid,title='Đối chiếu '+str(i),category='Hạ tầng',date='2026-06-01',amount=999999999999999),201)
    path='/api/costs/'+str(cost['id'])
    a(path,'PUT',dict(cost,status='APPROVED'),409)
    b(path,'PUT',dict(cost,status='APPROVED'))
report=a('/api/report/'+str(pid))
assert report['approved']==str(20*999999999999999),report['approved']
assert a('/api/workload?start=2026-06-01&projectId='+str(pid))
print('two-person approval and exact total',report['approved'])
a('/api/accounts/'+bname+'?version=0','DELETE',status=204)
b('/api/session',status=401)
a('/logout','POST',status=204)
print('revocation passed')
