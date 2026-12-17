import urllib.request as u, urllib.parse, ssl, json, http.cookiejar, os
from pathlib import Path
keys=Path(os.environ['KH_KEYS'])/'private'
ctx=ssl.create_default_context(cafile=str(keys/'portal.crt'))
url='https://localhost:'+os.getenv('KH_PORT','8443')
try:
 u.urlopen(url+'/api/session',context=ctx)
 raise AssertionError('missing client cert accepted')
except (ssl.SSLError,u.URLError,ConnectionError) as e:
 print('without certificate',str(e)[:140])
ctx.load_cert_chain(str(keys/'device.crt'),str(keys/'device.key'))
client=u.build_opener(u.HTTPSHandler(context=ctx),u.HTTPCookieProcessor(http.cookiejar.CookieJar()))
token=''
def req(path,method='GET',data=None):
 typ='application/json'
 if type(data)==dict:data=json.dumps(data).encode()
 elif data:typ='application/x-www-form-urlencoded'
 r=client.open(u.Request(url+path,data=data,headers={'X-CSRF-TOKEN':token,'Content-Type':typ},method=method))
 print(path,r.status)
 return json.loads(r.read() or b'{}')
token=req('/api/session')['csrf']
req('/login','POST',urllib.parse.urlencode({'username':'admin','password':(keys/'admin.password').read_text().strip()}).encode())
token=req('/api/session')['csrf']
req('/api/data')
p=req('/api/projects','POST',dict(name='Nghiệm thu',code='QC'+os.urandom(6).hex().upper(),description='',budget=400000,start='2026-11-01',end='2027-02-01',status='ACTIVE'))
assert p in req('/api/data')['projects']
req('/api/projects/'+str(p['id'])+'?version=0','DELETE')
req('/logout','POST')
