"""Compare the application deployed by the two heartbeat candidates."""
from hashlib import sha256, file_digest
from pathlib import Path
import json
import os
import re
import subprocess
import sys

ROOT = 'repos/carlos-emr/carlos/'
OLD = ('c8a036e344623c4f5dfed5c39c33e8030ff1f2a9', 'd3d9967e9e777eadd6bf9c46d2f7513336dc59ee', 47688834518, 146206424185, 16005261893,
       'sha256:9bd1f59abc07e0b29fb9db8a44d0e7097f0c5bf61eafb0bcbcc8926353ec7302')
NEW = ('96a49940f548c6248681f71b473ce3b87a7d2f3f', '2957dd4e0da501d144dd034f057a2f9a3beb3b3d', 47695023053, 146225923785)
BASE = 'd1cc82ef956294f55574feccf2845a8c198e0e18'
CLI = '1c5b5d8b0a0a8f13a99bdfc89c4b7f10107a2f0ebcb3218f1fd4941a04be9129'
FILTER = 'WEB-INF/classes/io/github/carlos_emr/carlos/app/LogoutBroadcastFilter.class'
PRIOR_FILTER = '2babe1abfc62abd381f0b7129ef8371e8247e61b9a57f6d7f26e325ba082187b'
SUB = Path('usr/share/carlos-emr/webapp/carlos')
NAMES = {'carlos-ctl_1.3.7_all.deb', 'carlos-emr_2026.09.0~snapshot32_amd64.deb','carlos-emr-drugref_2026.09.0~snapshot32_all.deb'}

def api(s):
    return json.loads(subprocess.check_output(['gh','api',ROOT+s],stderr=subprocess.PIPE))

def checksum(path):
    with path.open('rb') as stream:
        return file_digest(stream,'sha256').hexdigest()

def bind(data):
    tested,head,run,jid,aid,expected=data
    info=api(f'actions/runs/{run}')
    assert info['event']=='pull_request' and info['head_sha']==head and info['name']=='Debian build and installed smoke'
    merged=api('git/commits/'+tested)
    assert [p['sha'] for p in merged['parents']]==[BASE,head]
    build=api(f'actions/jobs/{jid}')
    assert build['run_id']==run and build['head_sha']==head and build['conclusion']=='success' and build['name']=='Source build with dependency locks'
    a,=[v for v in api(f'actions/runs/{run}/artifacts?per_page=100')['artifacts'] if v['name']=='pr-debs']
    assert a['id']==aid and a['digest']==expected and re.fullmatch('sha256:[a-f0-9]{64}',expected)
    assert not a['expired'] and a['workflow_run']['head_sha']==head and a['workflow_run']['id']==run and build['started_at']<=a['created_at']<=build['completed_at']
    tree=api('git/trees/'+merged['tree']['sha'])['tree']
    return {v['path']:v['sha'] for v in tree if v['path'] in ('src','debian','pom.xml')}

def deployed(webroot):
    suffixes={'.class','.jsp','.jspf','.jspx','.js','.mjs'}
    manifest={}
    for entry in webroot.rglob('*'):
        if entry.suffix.lower() not in suffixes:continue
        key=entry.relative_to(webroot).as_posix()
        if entry.is_symlink():manifest[key]='symlink:'+os.readlink(entry)
        elif entry.is_file():manifest[key]=checksum(entry)
    return manifest

def main():
    new=(*NEW,int(os.environ['PACKAGE_ID']),os.environ['ARCHIVE_DIGEST'])
    src=bind(OLD)
    assert set(src)=={'src','debian','pom.xml'} and bind(new)==src
    temp=Path(os.environ['RUNNER_TEMP'])
    manifests=[];debs=[];stamp=[]
    for label in ('old','fixed'):
        pack=temp/'heartbeat-archives'/label
        assert {v.name for v in pack.glob('*.deb')}==NAMES
        subprocess.run(['sha256sum','--strict','-c','SHA256SUMS'],cwd=pack,check=True)
        hashes={v.name:checksum(v) for v in pack.glob('*.deb')}
        assert hashes['carlos-ctl_1.3.7_all.deb']==CLI
        debs.append(hashes)
        directory=temp/'heartbeat-payload'/label
        directory.mkdir(parents=True,exist_ok=True)
        target,=pack.glob('carlos-emr_*_amd64.deb')
        subprocess.run(['dpkg-deb','-x',str(target),str(directory)],check=True)
        web=directory/SUB;manifest=deployed(web);manifests.append(manifest)
        stamp.append(checksum(web/'WEB-INF/classes/carlos-build.properties'))
    before,after=manifests
    counts={key:sum(name.endswith(exts) for name in after) for key,exts in [('classes',('.class',)),('jsp',('.jsp','.jspx','.jspf')),('javascript',('.js','.mjs'))]}
    assert counts['classes']>100 and counts['jsp']>100 and counts['javascript']>50
    changed=sum(before.get(p)!=after.get(p) for p in set(before)|set(after))
    receipt=dict(prior=OLD[0],candidate=NEW[0],oldArchive=OLD[4],newArchive=new[4],oldArchiveDigest=OLD[5],newArchiveDigest=new[5],
                 codeFileCounts=counts,changedCodeFiles=changed,oldFilter=before.get(FILTER),newFilter=after.get(FILTER),buildStampHashes=stamp,
                 oldPackageHashes=debs[0],newPackageHashes=debs[1],sourceTrees=src)
    print('DEPLOYED_CODE_COMPARISON',json.dumps(receipt,sort_keys=True),flush=True)
    assert not changed and before[FILTER]==after[FILTER]==PRIOR_FILTER

if __name__=='__main__':
    main()

