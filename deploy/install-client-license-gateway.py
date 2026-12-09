"""Run as root on the existing orion host; no database changes or key disclosure."""
from pathlib import Path
import subprocess,json,os,shutil,datetime
site=Path('/etc/nginx/sites-enabled/yangguo.trade').resolve()
container='orion-cloud-api-1'
environment=json.loads(subprocess.check_output(['docker','inspect',container]))[0]['Config']['Env']
key=next(x.split('=',1)[1] for x in environment if x.startswith('CARD_LICENSE_API_KEY='))
if not key or any(c in key for c in '\n\r"\\$'):raise RuntimeError('Credential unavailable or unsupported')
backup=Path('/opt/orion-cloud/backups')/('license-gateway-'+datetime.datetime.now().strftime('%Y%m%d%H%M%S'))
backup.mkdir(parents=True);shutil.copy2(site,backup/'site.conf')
zone=Path('/etc/nginx/conf.d/orion-client-license-rate.conf');zone.write_text('limit_req_zone $binary_remote_addr zone=orion_license:10m rate=12r/m;\n')
locations=[]
for action in ('validate','activate'):
 locations.append('''location = /api/client-licenses/ACTION {
    limit_except POST { deny all; }
    limit_req zone=orion_license burst=6 nodelay;
    limit_req_status 429;
    client_max_body_size 2k;
    proxy_connect_timeout 5s;
    proxy_read_timeout 15s;
    proxy_set_header X-Card-License-Key "CREDENTIAL";
    proxy_set_header X-Forwarded-For $remote_addr;
    proxy_pass http://127.0.0.1:8083/api/card-licenses/ACTION;
    add_header Cache-Control "no-store" always;
}'''.replace('ACTION',action).replace('CREDENTIAL',key))
snippet=Path('/etc/nginx/snippets/orion-client-license.conf')
snippet.write_text('\n'.join(locations)+'\n');os.chmod(snippet,0o600)
text=site.read_text();line='    include /etc/nginx/snippets/orion-client-license.conf;\n'
if line not in text:
 pos=text.index('    server_name yangguo.trade;',text.index('listen 443'))+len('    server_name yangguo.trade;')
 text=text[:pos]+'\n'+line+text[pos:];site.write_text(text)
r=subprocess.run(['nginx','-t'],capture_output=True,text=True)
if r.returncode:
 shutil.copy2(backup/'site.conf',site);raise RuntimeError('nginx validation failed; original site restored')
subprocess.run(['systemctl','reload','nginx'],check=True)
print('HTTPS license gateway installed; original site backed up; credentials not disclosed.')
