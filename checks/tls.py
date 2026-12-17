"""Verify mTLS on the local acceptance environment without changing system trust."""
import os, ssl, socket, tempfile, subprocess
from pathlib import Path
from http.client import HTTPSConnection

kit=Path(os.environ['KH_KEYS'])/'private'
port=int(os.environ.get('KH_PORT','8443'))

def request(identity, trust='portal.crt', hostname='localhost'):
    ctx=ssl.create_default_context(cafile=str(kit/trust))
    if identity:
        ctx.load_cert_chain(str(identity),str(kit/'device.key'))
    with socket.create_connection(('127.0.0.1',port),timeout=6) as sock:
        with ctx.wrap_socket(sock,server_hostname=hostname) as channel:
            channel.sendall(b'GET /api/session HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n')
            block=channel.recv(512)
            if not block: raise ConnectionResetError()
            if b' 200 ' not in block.splitlines()[0]: raise RuntimeError('Unexpected response')
            return channel.version()

def rejected(name,**kwargs):
    try: request(**kwargs)
    except (ssl.SSLError,ConnectionResetError) as exc:
        print(name,'rejected',getattr(exc,'reason','peer closed'))
    else: raise AssertionError('Invalid certificate accepted: '+name)

valid=kit/'device.crt'
print('accepted',request(valid))
rejected('Missing client certificate',identity=None)
rejected('Untrusted server issuer',identity=valid,trust='storage.crt')
rejected('Wrong hostname',identity=valid,hostname='unmatched.invalid')
with tempfile.TemporaryDirectory() as tmp:
    def issue(ca,days,name):
        output=Path(tmp)/(name+'.crt')
        subprocess.run(['openssl','x509','-req','-in',str(kit/'device.csr'),'-CA',str(kit/(ca+'.crt')),
            '-CAkey',str(kit/(ca+'.key')),'-set_serial','0x'+os.urandom(16).hex(),
            '-extfile',str(kit/'device.ext'),*(['-days',str(days)] if days>0 else ['-not_before','20180101000000Z','-not_after','20190101000000Z']),'-out',str(output)],check=True)
        return output
    rejected('Untrusted client issuer',identity=issue('storage',1,'foreign'))
    rejected('Expired client',identity=issue('portal',-1,'expired'))
    assert request(issue('portal',10,'renewed'))
    print('Renewed client certificate accepted')
