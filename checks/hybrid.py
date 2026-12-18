"""Read-only. Probe only a local hybrid deployment with test PKI and temporary loopback DB mapping."""
import os
from pathlib import Path
import subprocess

keys = Path(os.environ['KH_KEYS']) / 'private'
group = 'X25519MLKEM768'
for port,host,ca,identity in [
    (int(os.environ['KH_PORT']), 'localhost','portal','device'),
    (int(os.environ['KH_DB_TEST_PORT']), 'db','storage','jdbc')
]:
    def handshake(tls, named):
        cmd = ['openssl','s_client','-brief','-connect',f'127.0.0.1:{port}',
               '-servername',host,'-verify_hostname',host,'-verify_return_error',
               '-CAfile',ca+'.crt','-cert',identity+'.crt','-key',identity+'.key',
               tls,'-groups',named]
        if host == 'db':
            cmd.extend(['-starttls','postgres'])
        result = subprocess.run(cmd,cwd=keys,input=b'',stdout=subprocess.PIPE,
                                stderr=subprocess.STDOUT,timeout=10)
        return result.returncode,result.stdout.decode(errors='replace')
    def positive():
        rc,out = handshake('-tls1_3',group)
        if rc or not all(s in out for s in ('Verification: OK','Protocol version: TLSv1.3',
                                             'Negotiated TLS1.3 group: '+group)):
            raise RuntimeError(out[:700])
        print(host,'TLSv1.3',group,next(s for s in out.splitlines() if 'Ciphersuite:' in s))
    positive()
    for protocol in ('-tls1_3','-tls1_2'):
        rc,out = handshake(protocol,'X25519')
        if not rc or 'CONNECTION ESTABLISHED' in out or not any(s in out.lower() for s in
                             ['alert handshake failure','alert protocol version','alert illegal parameter','alert unexpected message']):
            raise RuntimeError('Expected a TLS rejection: '+out[:500])
        print(host,protocol,'classical only refused')
    positive()
