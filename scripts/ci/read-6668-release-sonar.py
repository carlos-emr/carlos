"""Read the published SonarCloud gate and its public reliability findings for #6668."""
from concurrent.futures import ThreadPoolExecutor
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import Request, urlopen
import json
import re
import subprocess
import tempfile
import zipfile

PROJECT = "carlos-emr_carlos"
BRANCH = "release/2026.08"
COMMIT = "fbaaa10358160cd246e257ec81c7c9a712899d05"
CHECK = 146245512302

def api(path, params):
    req = Request("https://sonarcloud.io/api/" + path + "?" + urlencode(params),
                  headers={"User-Agent": "CARLOS-release-evidence", "Accept": "application/json"})
    try:
        with urlopen(req, timeout=25) as r:
            b = r.read(4_000_001)
            if len(b) > 4_000_000:
                raise ValueError("Oversized Sonar metadata")
            return json.loads(b)
    except HTTPError as e:
        print("PUBLIC_API_STATUS", path, e.code, flush=True)
        return {}
    except URLError as e:
        print("PUBLIC_API_UNAVAILABLE", path, type(e.reason).__name__, flush=True)
        return {}

def analysis_list():
    return api("project_analyses/search",{"project": PROJECT, "branch": BRANCH,"ps":25}).get("analyses",[])

def row(issue):
    component=issue.get("component","")
    if not component.startswith(PROJECT+":"):
        raise ValueError("Unexpected issue component")
    path=component.split(":",1)[1]
    if not re.fullmatch(r"[A-Za-z0-9_.,@+() /$-]{1,500}",path) or path.startswith("/") or ".." in path.split("/"):
        raise ValueError("Invalid component path")
    result=dict(key=issue["key"],rule=issue["rule"],path=path,line=issue.get("line"),
                severity=issue.get("severity"),issueType=issue.get("type"),status=issue.get("issueStatus",issue.get("status")),
                creation=issue.get("creationDate"),impacts=issue.get("impacts",[]))
    assert re.fullmatch(r"[\w.-]{3,100}",result["key"]) and re.fullmatch(r"[\w.-]+:[\w.-]+",result["rule"])
    # These are analyzer messages, drawn from public source. Exclude control characters and long expressions.
    message=" ".join(issue.get("message","").split())
    result["message"]=message[:225]
    return result

def query(params):
    allrows=[]
    for page in range(1,6):
        data=api("issues/search",dict(componentKeys=PROJECT,branch=BRANCH,ps=100,p=page,**params))
        if not data or "issues" not in data:return None
        total=data.get("paging",{}).get("total",data.get("total"))
        if not isinstance(total,int) or total>500:raise ValueError("Issue scope is too large")
        allrows.extend(row(x) for x in data["issues"])
        if len(allrows)>=total:break
    assert len(allrows)==total and len({r["key"] for r in allrows})==total
    return allrows

def published_task():
    repo="repos/carlos-emr/carlos/"
    jid=146233918918
    run=47697528800
    j=json.loads(subprocess.check_output(["gh","api",repo+"actions/jobs/"+str(jid)]))
    assert (j["head_sha"],j["run_id"],j["conclusion"])==(COMMIT,run,"success")
    step,=[s for s in j["steps"] if s["name"]=="Analyze compiled project with SonarCloud"]
    assert step["conclusion"]=="success"
    with tempfile.TemporaryFile() as out:
        subprocess.run(["gh","api",repo+f"actions/runs/{run}/attempts/1/logs"],stdout=out,stderr=subprocess.PIPE,check=True,timeout=90)
        assert 0<out.tell()<128*1024**2
        out.seek(0)
        with zipfile.ZipFile(out) as z:
            top=[i for i in z.infolist() if "/" not in i.filename and re.fullmatch(r"\d+_build and analyze\.txt",i.filename,re.I)]
            if top:entry,=top
            else:entry,=[i for i in z.infolist() if i.filename.rsplit("/",1)[-1].lower()==f"{step['number']}_analyze compiled project with sonarcloud.txt"]
            assert 0<entry.file_size<128*1024**2
            text=z.read(entry).decode("utf-8",errors="replace")
        tasks=sorted(set(re.findall(r"sonarcloud\.io/api/ce/task\?id=([A-Za-z0-9_-]{8,110})",text,re.I)))
        published=bool(re.search(r"ANALYSIS SUCCESSFUL|Analysis report uploaded",text,re.I))
        print("SCAN_PUBLICATION", json.dumps(dict(commit=COMMIT,job=jid,confirmed=published,backgroundTasks=tasks)),flush=True)
        if len(tasks)!=1:return {}
        task=api("ce/task",{"id":tasks[0]}).get("task",{})
        if task:
            assert task["componentKey"]==PROJECT and task["status"]=="SUCCESS"
            if task.get("branch"):assert task["branch"]==BRANCH
        return task

def main():
    gh="repos/carlos-emr/carlos/check-runs/"+str(CHECK)
    check=json.loads(subprocess.check_output(["gh","api",gh]))
    assert check["head_sha"]==COMMIT and check["conclusion"]=="failure" and check["name"]=="SonarCloud Code Analysis"
    assert "C Reliability Rating on New Code" in check["output"]["summary"]
    task=published_task()
    before=analysis_list()
    if not before:
        raise RuntimeError("The public service did not return any branch analyses")
    matches=[r for r in before if r.get("revision")==COMMIT]
    if not matches and task.get("analysisId"):
        matches=[r for r in before if r["key"]==task["analysisId"]]
    if not matches:
        print("PUBLISHED_REVISIONS",json.dumps([(str(r.get("revision",""))[:40],r.get("date")) for r in before[:6]]),flush=True)
        raise RuntimeError("The public analysis could not be bound to the GitHub commit")
    result=matches[0]
    if task.get("analysisId"):assert result["key"]==task["analysisId"]
    assert re.fullmatch(r"[\w.-]{3,100}",result["key"])
    gate=api("qualitygates/project_status",{"analysisId":result["key"]}).get("projectStatus",{})
    failures=[{"metric":c["metricKey"],"actual":c.get("actualValue"),"threshold":c.get("errorThreshold")}
              for c in gate.get("conditions",[]) if c["status"]=="ERROR"]
    print("PUBLISHED_GATE",json.dumps(dict(sha=COMMIT,analysis=result["key"],date=result["date"],status=gate.get("status"),failed=failures)),flush=True)
    assert gate.get("status")=="ERROR" and any(c["metric"] in ("new_reliability_rating","new_software_quality_reliability_rating") and c["actual"] in ("3","3.0") for c in failures)
    if before[0]["key"]!=result["key"]:raise RuntimeError("The public branch issue list already describes a later analysis")
    queries=[{"issueStatuses":"OPEN,CONFIRMED","types":"BUG","sinceLeakPeriod":"true"},
             {"issueStatuses":"OPEN,CONFIRMED","impactSoftwareQualities":"RELIABILITY","inNewCodePeriod":"true"}]
    with ThreadPoolExecutor(max_workers=2) as pool:
        observed=list(pool.map(query,queries))
    after=analysis_list()
    assert after and after[0]["key"]==result["key"]
    unique={}
    for i,rs in enumerate(observed):
        print("RELIABILITY_QUERY",i,len(rs) if rs is not None else "unavailable",flush=True)
        if rs is None:continue
        for r in rs:
            if r["issueType"]=="BUG" or any(x.get("softwareQuality")=="RELIABILITY" for x in r["impacts"]):
                unique[r["key"]]=r
    assert unique,"No open reliability finding corroborated the failing condition"
    for r in sorted(unique.values(),key=lambda k:(k["path"],k.get("line") or 0,k["rule"])):
        print("RELEASE_RELIABILITY",json.dumps(r,sort_keys=True),flush=True)

if __name__=="__main__":
    main()

