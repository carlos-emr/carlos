#!/bin/bash
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
umask 077
test "$#" = 1 && [[ "$1" =~ ^(ON|BC)$ ]]
test "$(id -u)" = 0
. /etc/os-release
test "$ID" = ubuntu && test "$VERSION_ID" = 26.04 && test "$(cat /proc/1/comm)" = systemd
test "$(cat /proc/sys/kernel/apparmor_restrict_unprivileged_userns)" = 1
test -r /sys/kernel/security/apparmor/profiles
test ! -e /etc/carlos-emr
if grep -q '^carlos-emr-chromium ' /sys/kernel/security/apparmor/profiles; then exit 1; fi
install -d -m 700 /qualification /opt/qualification
install -m 0644 /etc/ssl/certs/ca-certificates.crt /session-ca.pem
export DEBIAN_FRONTEND=noninteractive
apt-get -o APT::Update::Error-Mode=any update -q
apt-get install -y --no-install-recommends git ca-certificates curl openssl python3-venv gawk libxml2-utils mariadb-client poppler-utils
tar -xzf /home/ubuntu/node.tgz -C /usr/local
test "$(node --version)" = v22.23.5
git init -q /source
cd /source
git fetch --quiet --depth 1 https://github.com/carlos-emr/carlos.git 91ff0b4d243e466d5cd947362cd6e20ef342b1f7
git checkout --quiet --detach FETCH_HEAD
test "$(git rev-parse HEAD)" = 91ff0b4d243e466d5cd947362cd6e20ef342b1f7
npm ci --no-audit --no-fund
npx --no-install playwright install --no-shell chromium
browser=$(node -p 'require("node:path").dirname(require("playwright").chromium.executablePath())')
test -x "$browser/chrome"
ln -s "$browser" /browser
python3 -m venv /opt/qualification/venv
/opt/qualification/venv/bin/pip install --require-hashes -r scripts/ci/requirements.txt
export PATH="/opt/qualification/venv/bin:$PATH" PYTHONDONTWRITEBYTECODE=1
export CARLOS_DISPOSABLE_HOST=true EXCLUSIVE=1
export CARLOS_SUITE_PROVINCE="$1" PYTHONPATH=/source/scripts/ci
python3 - <<'PY'
from pathlib import Path
import hashlib, json, os
import release_verification as gate
w=Path('/home/ubuntu')
original=json.loads((w/'input-digests.json').read_text())
assert set(original)=={'emr','drugref','ctl','war'}
def row(key):
    name='candidate.war' if key=='war' else key+'.deb'
    path=w/name;actual=gate.digest(path)
    assert actual==original[key]
    return {'path':str(path),'sha256':actual}
source=gate.source_identity()
assert source['clean'] and source['commit']=='91ff0b4d243e466d5cd947362cd6e20ef342b1f7'
info={'schemaVersion':1,'role':'clean','profile':os.environ['CARLOS_SUITE_PROVINCE'],'war':row('war'),'source':source,
      'target':{k:row(k) for k in ('emr','drugref','ctl')}}
gate.write_json(Path('/qualification/context.json'),info)
PY
status=0
python3 scripts/ci/run-package-lifecycle-cell.py --context /qualification/context.json >/qualification/controller.log 2>&1 || status=$?
python3 - <<'PY'
import json,os,pathlib,re,subprocess
from defusedxml import ElementTree
from package_lifecycle import CELL_ASSERTIONS
w=pathlib.Path('/qualification')
d=json.loads((w/'cell.json').read_text())
assert d['profile']==os.environ['CARLOS_SUITE_PROVINCE'] and d['role']=='clean'
a=d['assertions'];assert set(a)==CELL_ASSERTIONS and all(type(x) is bool for x in a.values())
kernel=pathlib.Path('/sys/kernel/security/apparmor/profiles').read_text()
info={'province':d['profile'],'role':'clean','applicationCommit':d['source']['commit'],'nativeUbuntu':'26.04',
      'restrictedBefore':True,'profileBefore':False,'restrictedAfter':pathlib.Path('/proc/sys/kernel/apparmor_restrict_unprivileged_userns').read_text().strip()=='1',
      'profileAfter':any(line.startswith('carlos-emr-chromium ') for line in kernel.splitlines()),
      'rendererRunning':subprocess.run(['systemctl','is-active','--quiet','carlos-emr-render-browser']).returncode==0,
      'assertions':a}
reason=d.get('failureReason','')
if re.fullmatch(r'Lifecycle phase failed: [a-z][a-z0-9-]{0,70}',reason):info['phase']=reason.split(': ')[1]
info['nativeHealthPassed']=subprocess.run(['carlos-ctl','check'], stdout=subprocess.DEVNULL,
    stderr=subprocess.DEVNULL, timeout=180).returncode==0
suite=json.loads(pathlib.Path('scripts/playwright-suite.json').read_text())['checks']
allowed={x['name'] for x in suite if 'smoke' in x['tiers']}
checks={}
report=w/'client-after.xml'
if report.is_file():
    assert report.stat().st_size<4*1024*1024
    for case in ElementTree.parse(report).iter('testcase'):
        name=case.get('name')
        assert name in allowed and name not in checks and case.get('classname')=='playwright-suite'
        checks[name]=all(case.find(tag) is None for tag in ('failure','error','skipped'))
info['afterBrowser']=checks
if checks.get('error-sanitization') is False:
    import ast
    text=(w/'client-after.log').read_text(errors='replace')
    assert len(text)<8*1024*1024
    paths=['scripts/ci/run-installed-error-sanitization.py','scripts/ci/installed_front_door.py',
           'scripts/error-sanitization-playwright-checks.js','scripts/lib/playwright-harness.js']
    frames=set()
    for source in paths:
        path=pathlib.Path(source)
        lines=path.read_text().splitlines()
        pattern=re.escape(path.name)+r'(?::|", line )(\d{1,5})'
        for index in re.findall(pattern,text):
            if 1<=int(index)<=len(lines):frames.add((source,int(index)))
        if path.suffix=='.py':
            for node in ast.walk(ast.parse(path.read_text())):
                if isinstance(node,ast.Raise) and isinstance(node.exc,ast.Call) and node.exc.args:
                    message=node.exc.args[0]
                    if isinstance(message,ast.Constant) and isinstance(message.value,str) and len(message.value)>18 and message.value in text:
                        frames.add((source,node.lineno))
        else:
            for index,line in enumerate(lines,1):
                for message in re.findall(r"""['"]([^'"\n]{24,170})['"]""",line):
                    if message in text and ' ' in message:frames.add((source,index))
    info['diagnosticSourceLines']=sorted(frames)
    categories={'missing-file':'FileNotFoundError','permission-denied':'PermissionError','readiness-deadline':'readiness deadline',
        'compiler-error':'javac:','missing-module':'ModuleNotFoundError','command-failure':'CalledProcessError',
        'timeout':'TimeoutError','runtime-error':'RuntimeError','access-denied':'Permission denied'}
    info['diagnosticCategories']=[k for k,value in categories.items() if value in text]
(w/'public.json').write_text(json.dumps(info))
PY
exit "$status"
