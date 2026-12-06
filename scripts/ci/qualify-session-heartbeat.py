"""Verify the reviewed package and publish aggregate results from the original clinical workflow."""
from hashlib import sha256
from io import BytesIO
from pathlib import Path
from xml.etree import ElementTree
from zipfile import ZipFile
import json
import os
import re
import subprocess
import sys
import time

APP = "99c56137be32d927af4035dc453c2d21890eba37"
HEAD = "068055229aa5f69386f8a3cc6d9cebe968989888"
BASE = "ba61851c577634c02bef6d81acc90da7edbef48f"
TEST = "1fd9c5f3c69f1ffa977d3d4500810964fa9a7e3e"
RUN = 47681485197
MATRIX = 47676583867
MATRIX_SOURCE = "0c004a7c1b81653bc9d19ef3cf46857014d13bbc"
MATRIX_QA = "d163b326d3508cb6c84da92846e8b16affae4bb4"
ROOT = "repos/carlos-emr/carlos/"
CASES = {"echart-two-patient-isolation", "echart-note-lifecycle"}
CLI_HASH = "1c5b5d8b0a0a8f13a99bdfc89c4b7f10107a2f0ebcb3218f1fd4941a04be9129"
PROVINCES = {"on", "bc"}
ROLES = {"clean":None,"main":"2026.08.0-beta6","historical":"2026.08.0-beta5","previous":"2026.08.0-beta8"}
ASSERTIONS = {"ubuntu-systemd-prerequisite","pinned-installation","forced-first-login","unchanged-client-before","real-transition","clinical-cleanup-preserved","documents-cleanup-preserved","unchanged-client-after","candidate-application-bound","service-health","private-recovery-retained","dependency-contract","read-only-state-preserved"}

def api(endpoint):
    return json.loads(subprocess.check_output(["gh", "api", ROOT + endpoint]))

def one(values):
    value, = values
    return value

def digest(path):
    import hashlib
    with path.open("rb") as handle:
        return hashlib.file_digest(handle, "sha256").hexdigest()

def known_revision(job, sha):
    raw = subprocess.check_output(["gh","api",ROOT + "actions/jobs/" + str(job) + "/logs"])
    lines = raw.decode(errors="replace").splitlines()
    checkouts = []
    for index, line in enumerate(lines):
        if "git log -1 --format=" in line:
            for result in lines[index+1:index+4]:
                match = re.search(r"\b([0-9a-f]{40})$", result)
                if match:
                    checkouts.append(match[1])
                    break
    assert checkouts and checkouts[0] == sha
    return checkouts

def inputs():
    run = api(f"actions/runs/{RUN}")
    assert run["event"] == "pull_request" and run["head_sha"] == HEAD
    assert [p["sha"] for p in api("git/commits/" + APP)["parents"]] == [BASE, HEAD]
    build = one(j for j in api(f"actions/runs/{RUN}/jobs?per_page=100")["jobs"] if j["name"] == "Source build with dependency locks")
    assert build["conclusion"] == "success"
    known_revision(build["id"], APP)
    a = api("actions/artifacts/" + str(int(os.environ["PACKAGE_ID"])))
    assert a["name"] == "pr-debs" and a["workflow_run"]["id"] == RUN and a["workflow_run"]["head_sha"] == HEAD and not a["expired"]
    assert a["digest"] == os.environ["ARCHIVE_DIGEST"] and re.fullmatch("sha256:[0-9a-f]{64}", a["digest"])
    assert build["started_at"] <= a["created_at"] <= build["completed_at"]
    assert subprocess.check_output(["git","rev-parse","HEAD"], text=True).strip() == TEST

def packages():
    directory = Path(os.environ["DEBS_DIR"])
    values = {p.name: digest(p) for p in directory.glob("*.deb")}
    names = {"carlos-emr_2026.09.0~snapshot32_amd64.deb", "carlos-emr-drugref_2026.09.0~snapshot32_all.deb", "carlos-ctl_1.3.7_all.deb"}
    assert set(values) == names and values["carlos-ctl_1.3.7_all.deb"] == CLI_HASH
    (Path(os.environ["RUNNER_TEMP"])/"clinical-package-pins.json").write_text(json.dumps(values))

def result():
    temp = Path(os.environ["RUNNER_TEMP"])
    log = Path(os.environ["LOG_DIR"])
    province = os.environ["CARLOS_PROVINCE"]
    assert province in PROVINCES
    d = {"application":APP,"head":HEAD,"originalClinicalCheckout":TEST,"province":province,"buildRun":RUN,
         "packageArtifact":int(os.environ["PACKAGE_ID"]),"packageArchiveDigest":os.environ["ARCHIVE_DIGEST"],
         "packageHashes":json.loads((temp/"clinical-package-pins.json").read_text()),"ready":False}
    d["installedSourceMatched"] = (temp/"installed-source-verified").is_file()
    d["runnerExit"], d["auditExit"] = int((log/"runner-exit").read_text()), int((log/"audit-exit").read_text())
    reports = list(log.glob("suite-*.xml"));d["cases"] = {}
    if len(reports)==1:
        report=reports[0]; assert report.stat().st_size < 250000
        contents=report.read_bytes(); assert b"<!DOCTYPE" not in contents and b"<!ENTITY" not in contents
        d["junitSha256"]=sha256(contents).hexdigest()
        for case in ElementTree.fromstring(contents).iter("testcase"):
            name=case.get("name");assert name in CASES and name not in d["cases"] and case.get("classname")=="playwright-suite"
            d["cases"][name] = not any(tag.tag in ("error","failure","skipped") for tag in case)
    audit=(log/"private-audit.log").read_text(errors="replace")
    d["auditAccepted"]=bool(re.search(r"^PASS server log audit: no unexplained",audit,re.M)) and not re.search(r"^UNKNOWN\s+",audit,re.M)
    d["ready"] = d["installedSourceMatched"] and d["runnerExit"]==d["auditExit"]==0 and set(d["cases"])==CASES and all(d["cases"].values()) and d["auditAccepted"]
    (temp/"clinical-result.json").write_text(json.dumps(d,sort_keys=True,indent=2)+"\n")
    print("CLINICAL_RESULT",json.dumps(d,sort_keys=True))
    raise SystemExit(0 if d["ready"] else 1)

def archived(a, filename, limit):
    assert not a["expired"] and 0 < a["size_in_bytes"] <= limit
    raw=subprocess.check_output(["gh","api",ROOT+f"actions/artifacts/{a['id']}/zip"])
    assert len(raw)==a["size_in_bytes"] and "sha256:"+sha256(raw).hexdigest()==a["digest"]
    with ZipFile(BytesIO(raw)) as archive:
        item=one(archive.infolist());assert item.filename==filename and item.file_size<100000
        return json.loads(archive.read(item))

def seal():
    rid=int(os.environ["GITHUB_RUN_ID"]);qa=os.environ["GITHUB_SHA"]
    clinical = api(f"actions/runs/{rid}/artifacts?per_page=100")["artifacts"]
    errors=[]
    for prov in sorted(PROVINCES):
        a=one(x for x in clinical if x["name"]=="reviewed-two-patient-"+prov)
        assert a["workflow_run"]["id"]==rid and a["workflow_run"]["head_sha"]==qa
        d=archived(a,"clinical-result.json",1024*1024)
        assert (d["application"],d["originalClinicalCheckout"],d["head"],d["province"])==(APP,TEST,HEAD,prov)
        assert set(d["cases"])<=CASES and all(type(v) is bool for v in d["cases"].values())
        assert all(re.fullmatch("[a-f0-9]{64}",v) for v in d["packageHashes"].values())
        ready=d["runnerExit"]==d["auditExit"]==0 and d["installedSourceMatched"] and d["auditAccepted"] and set(d["cases"])==CASES and all(d["cases"].values())
        assert ready == d["ready"]
        if not ready:errors.append(prov)
        print("SEALED_CLINICAL", a["id"], a["digest"], json.dumps({k:d[k] for k in ("application","originalClinicalCheckout","province","cases","runnerExit","auditExit","ready")},sort_keys=True),flush=True)
    deadline=time.monotonic()+3600
    while True:
        matrix=api(f"actions/runs/{MATRIX}")
        assert matrix["head_sha"]==MATRIX_QA and matrix["event"]=="workflow_dispatch"
        if matrix["status"]=="completed":break
        if time.monotonic()>=deadline:raise RuntimeError("Registered lifecycle run is still pending")
        time.sleep(60)
    jobs=api(f"actions/runs/{MATRIX}/jobs?per_page=100")["jobs"]
    artifacts=api(f"actions/runs/{MATRIX}/artifacts?per_page=100")["artifacts"]
    shared=None
    for prov in sorted(PROVINCES):
        for role,tag in ROLES.items():
            job=one(j for j in jobs if j["name"]==f"Ubuntu 26.04 lifecycle ({prov.upper()}, {role})")
            a=one(x for x in artifacts if x["name"]==f"lifecycle-{prov.upper()}-{role}" and job["started_at"]<=x["created_at"]<=job["completed_at"])
            assert a["workflow_run"]["head_sha"]==MATRIX_QA and a["workflow_run"]["id"]==MATRIX
            assert known_revision(job["id"],MATRIX_SOURCE)==[MATRIX_SOURCE,MATRIX_QA]
            d=archived(a,"public-lifecycle.json",2*1024*1024)
            assert (d["applicationCommit"],d["province"],d["role"],d["predecessor"])==(MATRIX_SOURCE,prov.upper(),role,tag)
            assert (job["conclusion"]=="success")==d["passed"]
            row={k:d[k] for k in ("applicationCommit","province","role","predecessor","passed")}
            if d["passed"]:
                assert set(d["assertions"])==ASSERTIONS and all(v is True for v in d["assertions"].values())
                for key in ("packageSha256","warSha256","installedContentSha256","initialContentSha256","receiptSha256","cellSha256"):
                    assert re.fullmatch("[0-9a-f]{64}",d[key])
                assert re.fullmatch("sha256:[0-9a-f]{64}",d["image"])
                for key in ("initialPackageHashes","targetPackageHashes"):
                    assert set(d[key])=={"emr","drugref","ctl"} and all(re.fullmatch("[0-9a-f]{64}",v) for v in d[key].values())
                assert d["targetPackageHashes"]["emr"]==d["packageSha256"] and d["targetPackageHashes"]["ctl"]==CLI_HASH
                cli={"clean":"1.3.7","main":"1.3.1","historical":"1.3.0","previous":"1.3.5"}[role]
                assert d["predecessorCli"]==cli
                if role=="clean":assert d["initialPackageHashes"]==d["targetPackageHashes"] and d["initialContentSha256"]==d["installedContentSha256"]
                else:
                    pub=api("releases/tags/"+tag)
                    for kind,start in {"emr":"carlos-emr_","drugref":"carlos-emr-drugref_","ctl":"carlos-ctl_"}.items():
                        assert "sha256:"+d["initialPackageHashes"][kind]==one(x["digest"] for x in pub["assets"] if x["name"].startswith(start) and x["name"].endswith(".deb"))
                binding={k:d[k] for k in ("image","warSha256","targetPackageHashes","installedContentSha256")}
                if shared is None:shared=binding
                else:assert binding==shared
                row.update(binding);row.update(assertions=len(d["assertions"]),predecessorCli=cli,receiptSha256=d["receiptSha256"])
            else:errors.append(prov+"-"+role)
            print("SEALED_LIFECYCLE", a["id"], a["digest"], job["id"], json.dumps(row,sort_keys=True),flush=True)
    assert matrix["conclusion"]=="success" and not errors, errors

if __name__=="__main__":
    {"inputs":inputs,"packages":packages,"result":result,"seal":seal}[sys.argv[1]]()
