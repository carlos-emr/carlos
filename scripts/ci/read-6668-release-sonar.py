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
        try:
            errors=json.loads(e.read(6000)).get("errors",[])
            msg=" | ".join(" ".join(str(x.get("msg","")).split())[:170] for x in errors[:2])
        except (ValueError,TypeError,AttributeError):
            msg=""
        print("PUBLIC_API_STATUS",path,e.code,json.dumps(msg),flush=True)
        return {}
    except URLError as e:
        print("PUBLIC_API_UNAVAILABLE", path, type(e.reason).__name__, flush=True)
        return {}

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

def native_checkout():
    expected="96a49940f548c6248681f71b473ce3b87a7d2f3f"
    head="2957dd4e0da501d144dd034f057a2f9a3beb3b3d"
    rid=47695022744
    jid=146235449907
    top="repos/carlos-emr/carlos/"
    job=json.loads(subprocess.check_output(["gh","api",top+"actions/jobs/"+str(jid)]))
    assert (job["head_sha"],job["run_id"],job["conclusion"],job["name"])==(head,rid,"success","tests")
    checkout,=[s for s in job["steps"] if s["name"]=="Checkout code"]
    assert checkout["conclusion"]=="success"
    with tempfile.TemporaryFile() as out:
        subprocess.run(["gh","api",top+f"actions/jobs/{jid}/logs"],stdout=out,stderr=subprocess.PIPE,check=True,timeout=120)
        assert 0<out.tell()<768*1024**2
        out.seek(0)
        commits=[]
        waiting=False
        for b in out:
            # Only the native actions/checkout final SHA is read.
            s=b.decode("utf-8",errors="replace").strip()
            if not re.match(r"^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d",s):continue
            if not checkout["started_at"][:19]<=s[:19]<=checkout["completed_at"][:19]:continue
            if waiting:
                m=re.search(r"\b([0-9a-f]{40})\s*$",s)
                if m:commits.append(m[1])
            waiting="git log -1 --format=" in s
        assert commits==[expected],commits
        print("NATIVE_CHECKOUT_RECEIPT",json.dumps({"job":jid,"run":rid,"head":head,"checkout":commits,"result":"success"}),flush=True)

def check_public():
    ref=json.loads(subprocess.check_output(["gh","api",f"repos/carlos-emr/carlos/check-runs/{CHECK}"]))
    assert (ref["head_sha"],ref["conclusion"],ref["name"])==(COMMIT,"failure","SonarCloud Code Analysis")
    assert "C Reliability Rating on New Code" in ref["output"]["summary"]
    org="carlos-emr"
    endpoints={
       "analysis":("project_analyses/search",{"project":PROJECT,"branch":BRANCH,"organization":org,"ps":10}),
       "task":("ce/task",{"id":"AaJNKRTnYMAzh5NDWnL8","organization":org}),
       "component":("components/show",{"component":PROJECT,"branch":BRANCH}),
       "branches":("project_branches/list",{"project":PROJECT}),
       "gate":("qualitygates/project_status",{"projectKey":PROJECT,"branch":BRANCH}),
       "measures":("measures/component",{"component":PROJECT,"branch":BRANCH,"metricKeys":"alert_status,new_reliability_rating"}),
    }
    options={
       "classicNew":dict(componentKeys=PROJECT,branch=BRANCH,organization=org,types="BUG",resolved="false",sinceLeakPeriod="true"),
       "modernNew":dict(componentKeys=PROJECT,branch=BRANCH,organization=org,impactSoftwareQualities="RELIABILITY",resolved="false",inNewCodePeriod="true"),
       "classic":dict(componentKeys=PROJECT,branch=BRANCH,organization=org,types="BUG",resolved="false"),
    }
    def collect(name):
        if name in endpoints:
            path,pars=endpoints[name];return name,api(path,pars)
        allrows=[];total=None
        for page in range(1,6):
            x=api("issues/search",dict(options[name],ps=100,p=page))
            if "issues" not in x:return name,{"unavailable":True}
            size=x.get("paging",{}).get("total",x.get("total"))
            if type(size) is not int or size>500:return name,{"tooMany":size}
            if total is None:total=size
            if size!=total:return name,{"listChanged":True}
            allrows.extend(row(i) for i in x["issues"] if i.get("type")=="BUG" or any(j.get("softwareQuality")=="RELIABILITY" for j in i.get("impacts",[])))
            if page*100>=size:break
        return name,{"total":total,"rows":allrows}
    with ThreadPoolExecutor(max_workers=4) as pool:out=dict(pool.map(collect,list(endpoints)+list(options)))
    state=out["gate"].get("projectStatus",{})
    cond=[{"metric":v.get("metricKey"),"value":v.get("actualValue"),"threshold":v.get("errorThreshold")} for v in state.get("conditions",[]) if v.get("status")=="ERROR"]
    analyses=out["analysis"].get("analyses",[])[:5]
    branch=next((b for b in out["branches"].get("branches",[]) if b["name"]==BRANCH),{})
    task=out["task"].get("task",{})
    component=out["component"].get("component",{})
    ms=out["measures"].get("component",{}).get("measures",[])
    summary={"commit":COMMIT,"check":CHECK,"gate":state.get("status"),"failed":cond,"analyses":[{k:a.get(k) for k in ["key","date","revision"]} for a in analyses],
             "task":{k:task.get(k) for k in ["id","analysisId","status","branch","executedAt"]},"branchDate":branch.get("analysisDate"),"branchStatus":branch.get("status"),
             "component":{k:component.get(k) for k in ["key","branch","analysisDate","visibility","version"]},"measures":[{k:m.get(k) for k in ["metric","value","period"]} for m in ms]}
    print("BRANCH_QUALITY_METADATA",json.dumps(summary),flush=True)
    best={}
    for name in options:
        result=out[name]
        print("PUBLIC_QUERY_RESULT",name,json.dumps({k:v for k,v in result.items() if k!="rows"}),flush=True)
        for r in result.get("rows",[]):
            rowdata=best.setdefault(r["key"],dict(r,returnedBy=[]))
            rowdata["returnedBy"].append(name)
    for issue in sorted(best.values(),key=lambda v:(v["path"],v.get("line") or 0)):
        print("RELEASE_RELIABILITY",json.dumps(issue,sort_keys=True),flush=True)
    assert best,"The public service did not identify an open reliability finding for this project and branch"

if __name__=="__main__":
    import sys
    if sys.argv[1:]==["java-checkout"]: native_checkout()
    elif sys.argv[1:]==["branch-findings"]:check_public()
    else:raise ValueError("An explicit read-only operation is required")
