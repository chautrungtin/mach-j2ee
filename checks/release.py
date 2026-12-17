"""Read-only assurance checks on a dedicated local production-profile instance."""
import json
import os
import ssl
from http.client import HTTPSConnection
from pathlib import Path

if not __debug__ or os.getenv('KH_TEST_DB') != 'ephemeral':
    raise SystemExit('Use python without -O on an ephemeral local environment.')
keys = Path(os.environ['KH_KEYS']) / 'private'
context = ssl.create_default_context(cafile=str(keys / 'portal.crt'))
context.load_cert_chain(str(keys / 'device.crt'), str(keys / 'device.key'))
connection = HTTPSConnection('localhost', int(os.environ['KH_PORT']), context=context, timeout=10)
try:
    connection.request('GET', '/api/session')
    response = connection.getresponse()
    assert response.status == 200
    info = json.loads(response.read())
    assert info['demo'] is False and info['user'] == '' and info['csrf']
    cookie = response.getheader('Set-Cookie', '').lower()
    for flag in ('secure', 'httponly', 'samesite=strict'):
        assert flag in [part.strip() for part in cookie.split(';')], flag
    for header, expected in {
        'Strict-Transport-Security': 'max-age=',
        'Content-Security-Policy': "frame-ancestors 'none'",
        'Cache-Control': 'no-store',
        'X-Content-Type-Options': 'nosniff',
        'X-Frame-Options': 'DENY',
    }.items():
        assert expected in response.getheader(header, ''), header
    print('PASS prod session, CSRF token, cookie policy and response headers')
    for route in ('data', 'tasks-page', 'pm', 'workload', 'report/1', 'charter/1', 'plans/1', 'accounts'):
        connection.request('GET', '/api/' + route)
        response = connection.getresponse()
        response.read()
        assert response.status == 401, (route, response.status)
    print('PASS anonymous access denied on eight routes')
finally:
    connection.close()
