from datetime import datetime
from pathlib import Path
import json, os, re, subprocess, sys, tempfile, zipfile

REPO = 'repos/carlos-emr/carlos/'
RUN = 47687942161
JOB = 146203649626
APP = 'd1cc82ef956294f55574feccf2845a8c198e0e18'
STEP = 'Analyze compiled project with SonarCloud'
MAX_BYTES = 128 * 1024 * 1024

def api(endpoint):
    return json.loads(subprocess.check_output(['gh','api',REPO+endpoint],stderr=subprocess.PIPE))

def stamp(line):
    m=re.match(r'^(\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d)',line)
    return m.group(1) if m else ''

def ranges(lines, step):
    start,end=step['started_at'][:19],step['completed_at'][:19]
    return [s for s in lines if start<=stamp(s)<=end]

def classify(lines):
    text='\n'.join(lines)
    classes=sorted(set(re.findall(r'\b(?:[a-zA-Z_$][a-zA-Z0-9_$]*\.)*([A-Z][A-Za-z0-9_$]*(?:Exception|Error))\b',text)))
    codes=sorted(set(re.findall(r'\b(401|403|408|429|502|503|504)\b',text)))
    conditions=[
        ('maven-central-rate-limit',r'(?is)(?:repo\.maven\.apache\.org|from/to central|central \().{0,400}(?:429|Too Many Requests)'),
        ('sonar-service-rate-limit',r'(?is)(?:sonarcloud\.io|sonar scanner).{0,250}(?:429|Too Many Requests)'),
        ('scanner-artifact-resolution',r'(?i)(?:PluginResolutionException|Could not resolve (?:plugin|artifact)|Plugin .{1,250}(?:could not be resolved|was not found)|Failed to read artifact descriptor)'),
        ('java-heap-exhausted',r'(?i)(?:java\.lang\.OutOfMemoryError|Java heap space|GC overhead limit exceeded)'),
        ('javascript-heap-exhausted',r'(?i)(?:JavaScript heap out of memory|Reached heap limit Allocation failed)'),
        ('service-authorization',r'(?i)(?:not authorized|insufficient privileges|HTTP (?:401|403)|status code (?:401|403))'),
        ('scanner-service-unavailable',r'(?i)(?:Bad Gateway|Service Unavailable|Gateway Timeout|status code (?:502|503|504))'),
        ('scanner-network-timeout',r'(?i)(?:connection timed out|Read timed out|SocketTimeoutException|request timed out)'),
        ('scanner-fork-exit-137',r'(?i)(?:exit (?:code|value) 137|killed process .{0,20}java)'),
        ('analysis-input-duplicated',r'(?i)(?:can.t be indexed twice|cannot be indexed twice|indexed twice)'),
        ('analysis-report-rejected',r'(?i)(?:failed to upload report|failed to submit analysis report|report is too large)'),
        ('quality-gate-failure',r'(?i)(?:QUALITY GATE STATUS:\s*(?:ERROR|FAILED)|Quality Gate failed)'),
        ('plugin-container-failure',r'(?i)(?:PluginContainerException|Unable to load the mojo|IncompatibleClassChangeError)'),
        ('disk-exhausted',r'(?i)(?:No space left on device|ENOSPC)'),
    ]
    reasons=[key for key,pat in conditions if re.search(pat,text)]
    signals={'buildFailure':bool(re.search(r'BUILD FAILURE|EXECUTION FAILURE|##\[error\]Process completed',text)),
             'scannerPlugin':bool(re.search(r'sonar-maven-plugin|SonarScanner for Maven',text)),
             'mavenCentral':bool(re.search(r'repo\.maven\.apache\.org|from/to central',text)),
             'httpCodes':codes,'diagnostics':reasons,'exceptionClasses':classes[:16]}
    return signals

def execute():
    run=api(f'actions/runs/{RUN}/attempts/1')
    job=api(f'actions/jobs/{JOB}')
    assert run['name']=='SonarCloud Analysis' and run['event']=='push' and run['head_sha']==APP and run['head_branch']=='release/2026.08'
    assert run['id']==RUN and run['run_attempt']==1 and run['conclusion']=='failure'
    assert job['run_id']==RUN and job['head_sha']==APP and job['conclusion']=='failure'
    failed,=[s for s in job['steps'] if s['conclusion']=='failure'];assert failed['name']==STEP
    assert next(s for s in job['steps'] if s['name']=='Build and test for SonarCloud')['conclusion']=='success'
    with tempfile.TemporaryDirectory(dir=os.environ['RUNNER_TEMP']) as work:
        archive=Path(work)/'original.zip'
        with archive.open('wb') as output:
            result=subprocess.run(['gh','api',REPO+f'actions/runs/{RUN}/attempts/1/logs'],stdout=output,stderr=subprocess.PIPE,timeout=100)
        if result.returncode:
            code=re.search(rb'HTTP ([45]\d\d)',result.stderr)
            print('Official attempt-log download failed',int(code[1]) if code else 'with no HTTP status')
            return 1
        assert 0<archive.stat().st_size<=MAX_BYTES and zipfile.is_zipfile(archive)
        with zipfile.ZipFile(archive) as z:
            step_number=failed['number']
            stepfiles=[e for e in z.infolist() if e.filename.rsplit('/',1)[-1].lower()==f'{step_number}_{STEP}.txt'.lower()]
            if stepfiles:
                info,=stepfiles
            else:
                info,=[e for e in z.infolist() if '/' not in e.filename and re.fullmatch(r'\d+_build and analyze\.txt',e.filename,re.I)]
            assert 0<info.file_size<=MAX_BYTES and not info.flag_bits & 1
            lines=z.read(info).decode('utf-8',errors='replace').splitlines()
            lines=ranges(lines,failed)
            assert lines
        signals=classify(lines)
    receipt={'release':APP,'run':RUN,'attempt':1,'job':JOB,'step':failed['number'],'examinedLines':len(lines),**signals}
    print('SONAR_FAILED_STEP',json.dumps(receipt,sort_keys=True))
    assert signals['buildFailure'] and signals['scannerPlugin']
    return 0 if signals['diagnostics'] else 1

if __name__=='__main__':
    raise SystemExit(execute())

