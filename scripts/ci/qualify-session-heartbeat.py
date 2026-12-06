"""Verify the reviewed package and publish aggregate results from the original clinical workflow."""
from hashlib import sha256
from pathlib import Path
from xml.etree import ElementTree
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
    return json.loads(subprocess.check_output(["gh", "api", ROOT + endpoint], stderr=subprocess.PIPE))

def one(values):
    value, = values
    return value

def digest(path):
    import hashlib
    with path.open("rb") as handle:
        return hashlib.file_digest(handle, "sha256").hexdigest()

# The parent issue records the independently checked native producer checkouts.
# Push builds are pinned to their release commits. Match the provincial job logs
# to these pins when recording their outcomes.
COMPANION = "1cceef2b960f93cebc278f46ccf54b3be9885696"
PACKAGE = 16001734678
PACKAGE_DIGEST = "sha256:6b2e6b016e9f337e2c77a16cfca55db6226eb7f330587f225eb6ae47dc2753ce"
STANDARD_CHECKOUTS = {
    47676164054: "5191789c8281481ba95e0db81d5a5d5ad3b4689a",
    47678300949: "0755b3c69057c107d4342b52dde69b0ec06c4383",
    47678485428: BASE,
    47678684579: "61d4e11fd6c1b464e1c8823324add87d07ad3ff6",
    RUN: APP,
    47682521607: "95938e09659c9ce7fba9152d52c7fd56725699a7",
}

def evidence_dir():
    return Path(os.environ["RUNNER_TEMP"]) / "qualified-artifacts"

def inputs():
    run = api(f"actions/runs/{RUN}")
    assert run["event"] == "pull_request" and run["head_sha"] == HEAD
    assert [p["sha"] for p in api("git/commits/" + APP)["parents"]] == [BASE, HEAD]
    build = one(j for j in api(f"actions/runs/{RUN}/jobs?per_page=100")["jobs"] if j["name"] == "Source build with dependency locks")
    assert build["conclusion"] == "success"
    pins = json.loads(raw_source(APP, "docs/testing/release-2026.08-lifecycle-baselines.json"))["candidateCli"]
    assert pins["sha256"] == CLI_HASH and pins["sourceCommit"] == COMPANION
    assert build["id"] == 146183331113 and int(os.environ["PACKAGE_ID"]) == PACKAGE
    a = api("actions/artifacts/" + str(int(os.environ["PACKAGE_ID"])))
    assert a["name"] == "pr-debs" and a["workflow_run"]["id"] == RUN and a["workflow_run"]["head_sha"] == HEAD and not a["expired"]
    assert a["digest"] == os.environ["ARCHIVE_DIGEST"] == PACKAGE_DIGEST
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
    d["installedFilterSha256"]=(temp/"clinical-filter-sha").read_text().strip()
    assert re.fullmatch(r"[a-f0-9]{64}", d["installedFilterSha256"])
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
    # download-artifact was passed the exact IDs and digest-mismatch=error.
    # Only the verified members are visible here.
    directory=evidence_dir()/str(a["workflow_run"]["id"])/a["name"]
    item=one(directory.iterdir())
    assert item.name==filename and item.is_file() and not item.is_symlink() and 0<item.stat().st_size<100000
    return json.loads(item.read_bytes())

def seal():
    rid=int(os.environ["GITHUB_RUN_ID"]);qa=os.environ["GITHUB_SHA"]
    clinical = api(f"actions/runs/{rid}/artifacts?per_page=100")["artifacts"]
    errors=[]
    clinical_binding = None
    for prov in sorted(PROVINCES):
        a=one(x for x in clinical if x["name"]=="reviewed-two-patient-"+prov)
        assert a["workflow_run"]["id"]==rid and a["workflow_run"]["head_sha"]==qa
        d=archived(a,"clinical-result.json",1024*1024)
        assert (d["application"],d["originalClinicalCheckout"],d["head"],d["province"])==(APP,TEST,HEAD,prov)
        assert set(d["cases"])<=CASES and all(type(v) is bool for v in d["cases"].values())
        assert all(re.fullmatch("[a-f0-9]{64}",v) for v in d["packageHashes"].values())
        binding=(d["packageArtifact"],d["packageArchiveDigest"],d["packageHashes"],d["installedFilterSha256"])
        assert re.fullmatch(r"[a-f0-9]{64}", d["installedFilterSha256"])
        if clinical_binding is None:clinical_binding=binding
        else:assert clinical_binding==binding
        ready=d["runnerExit"]==d["auditExit"]==0 and d["installedSourceMatched"] and d["auditAccepted"] and set(d["cases"])==CASES and all(d["cases"].values())
        assert ready == d["ready"]
        if not ready:errors.append(prov)
        print("SEALED_CLINICAL", a["id"], a["digest"], json.dumps({k:d[k] for k in ("application","originalClinicalCheckout","province","cases","runnerExit","auditExit","installedFilterSha256","ready")},sort_keys=True),flush=True)
    assert not errors, errors

def lifecycle():
    errors=[]
    deadline=time.monotonic()+4200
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
            assert job["run_id"] == MATRIX and job["head_sha"] == MATRIX_QA
            if job["conclusion"] == "success":
                for name in ("Verify inputs and install the checkout's locked browser","Run the release controller on the original candidate and published predecessor","Verify and retain only aggregate results"):
                    assert one(v["conclusion"] for v in job["steps"] if v["name"]==name)=="success"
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

# Only these finished builds will be used as ordinary release and PR evidence.
ORDINARY = {
    47676164054: ("pull_request", "0c004a7c1b81653bc9d19ef3cf46857014d13bbc"),
    47678300949: ("push", "0755b3c69057c107d4342b52dde69b0ec06c4383"),
    47678485428: ("push", BASE),
    47678684579: ("pull_request", "46252d523fc137656112a5e8c149e5fb6efc8110"),
    RUN: ("pull_request", HEAD),
    47682521607: ("push", "95938e09659c9ce7fba9152d52c7fd56725699a7"),
}

def raw_source(commit, path):
    return subprocess.check_output(["gh", "api", "-H", "Accept: application/vnd.github.raw+json",
                                    ROOT + "contents/" + path + "?ref=" + commit],
                                   stderr=subprocess.PIPE)

def standard_run(rid, run):
    event, head = ORDINARY[rid]
    assert (run["event"], run["head_sha"], run["name"]) == (event, head, "Debian build and installed smoke")
    assert event != "push" or run["head_branch"] == "release/2026.08"
    jobs = api(f"actions/runs/{rid}/jobs?per_page=100")["jobs"]
    build = one(j for j in jobs if j["name"] == "Source build with dependency locks")
    assert build["conclusion"] == "success"
    tested = STANDARD_CHECKOUTS[rid]
    assert build["run_id"] == rid and build["head_sha"] == head
    pins = json.loads(raw_source(tested, "docs/testing/release-2026.08-lifecycle-baselines.json"))["candidateCli"]
    assert pins["sourceCommit"] == COMPANION and pins["sha256"] == CLI_HASH
    if event == "push":
        assert tested == head
    else:
        parents = api("git/commits/" + tested)["parents"]
        assert len(parents) == 2 and parents[1]["sha"] == head
    assert ElementTree.fromstring(raw_source(tested, "pom.xml")).findtext("{*}version") == "2026.08.0-beta11-SNAPSHOT"
    workflow = raw_source(tested, ".github/workflows/package-smoke.yml").decode()
    assert "ubuntu:26.04@sha256:" in workflow and "dpkg-buildpackage" in workflow and "audit --fault-receipts" in workflow
    conditional = '          if [[ "$CARLOS_PROVINCE" == on ]]; then\n            cpp_checks+=(--only provider-preferences-cpp-dx)\n          fi'
    assert workflow.count(conditional) == 1
    artifacts = api(f"actions/runs/{rid}/artifacts?per_page=100")["artifacts"]
    def owned(name, job):
        a = one(x for x in artifacts if x["name"] == name and job["started_at"] <= x["created_at"] <= job["completed_at"])
        assert (a["workflow_run"]["head_sha"], a["workflow_run"]["id"]) == (head, rid)
        assert not a["expired"] and re.fullmatch(r"sha256:[a-f0-9]{64}", a["digest"])
        return a
    deb = owned("pr-debs", build)
    issues = []
    for province in sorted(PROVINCES):
        job = one(j for j in jobs if j["name"] == f"Ubuntu 26.04 installed smoke ({province})")
        assert job["run_id"]==rid and job["head_sha"]==head
        a = owned("package-smoke-" + province, job)
        assert 0 < a["size_in_bytes"] <= 8 * 1024 * 1024
        directory = evidence_dir()/str(rid)/a["name"]
        def member(pattern):
            entry=one(p for p in directory.rglob("*") if re.fullmatch(pattern,p.name))
            assert entry.is_file() and not entry.is_symlink() and 0<entry.stat().st_size<=1024*1024
            return entry.read_bytes()
        report=member(r"suite-.+\.xml")
        audit_exit=json.loads(member(r"server-error-audit-exit\.json"))["exit"]
        audit=member(r"server-error-audit\.log")
        expected = re.findall(r"--only ([a-z0-9-]+)", workflow if province == "on" else workflow.replace(conditional, ""))
        assert 10 <= len(expected) == len(set(expected)) <= 100
        assert b"<!DOCTYPE" not in report and b"<!ENTITY" not in report
        root = ElementTree.fromstring(report)
        suite = one(root.findall("testsuite"))
        assert root.tag == "testsuites" and suite.get("name") == "carlos-playwright-suite"
        rows = list(suite.iter("testcase"))
        actual = [r.get("name") for r in rows]
        assert all(r.get("classname") == "playwright-suite" for r in rows)
        assert len(actual) == len(set(actual)) == int(suite.get("tests"))
        assert set(actual) <= set(expected)
        failed = sorted(r.get("name") for r in rows if any(c.tag in ("failure", "skipped", "error") for c in r))
        missing = sorted(set(expected) - set(actual))
        audit_text = audit.decode()
        known = re.findall(r"^KNOWN\s+(\d+)\s+owned request ([a-z-]+)$", audit_text, re.M)
        roles = {label:int(count) for count,label in known}
        expected_roles = {"cpp-rollback": 1, **{"invalid-cml-" + s:4 for s in ("parser","fallback","upload","handler")}}
        audit_ok = (audit_exit == 0 and len(known) == len(roles) and roles == expected_roles and
                    bool(re.search(r"^PASS server log audit: no unexplained", audit_text, re.M)) and
                    not re.search(r"^UNKNOWN\s", audit_text, re.M))
        passed = not failed and not missing and audit_ok and job["conclusion"] == "success"
        if not passed:
            issues.append(province)
        result = dict(run=rid, event=event, head=head, tested=tested, province=province, job=job["id"],
                       packageArchive=deb["id"], packageDigest=deb["digest"],
                       provinceArchive=a["id"], provinceDigest=a["digest"],
                       selected=len(expected), passedCases=len(actual)-len(failed), failedCases=failed, missingCases=missing,
                       junitDigest=sha256(report).hexdigest(), auditDigest=sha256(audit).hexdigest(),
                       auditExit=audit_exit, auditAccepted=audit_ok, correlatedEvents=sum(roles.values()), ready=passed)
        print("SEALED_PACKAGE", json.dumps(result, sort_keys=True), flush=True)
    assert run["conclusion"] == "success" and not issues, (rid, issues)

def select(runs):
    deadline = time.monotonic()+4200
    pending = set(runs)
    while pending:
        for rid in tuple(pending):
            run = api(f"actions/runs/{rid}")
            if run["status"] == "completed" or rid == int(os.environ["GITHUB_RUN_ID"]):
                pending.remove(rid)
        if not pending:
            break
        if time.monotonic()>=deadline:
            raise RuntimeError(f"Required runs are still active {sorted(pending)}")
        time.sleep(60)
    with Path(os.environ["GITHUB_OUTPUT"]).open("a") as out:
        for rid, names in runs.items():
            arts=api(f"actions/runs/{rid}/artifacts?per_page=100")["artifacts"]
            jobs=api(f"actions/runs/{rid}/jobs?per_page=100")["jobs"]
            ids=[]
            for name, job_name in names.items():
                j=one(j for j in jobs if j["name"]==job_name)
                assert j["status"]=="completed" and j["run_id"]==rid
                a=one(x for x in arts if x["name"]==name and j["started_at"]<=x["created_at"]<=j["completed_at"])
                assert a["workflow_run"]["id"]==rid and a["workflow_run"]["head_sha"]==j["head_sha"]
                assert not a["expired"] and re.fullmatch("sha256:[0-9a-f]{64}",a["digest"])
                ids.append(str(a["id"]))
            print("run_"+str(rid)+"="+",".join(ids),file=out)
            if rid==int(os.environ["GITHUB_RUN_ID"]):print("current="+",".join(ids),file=out)

def prepare():
    kind=sys.argv[2]
    if kind=="clinical":
        rid=int(os.environ["GITHUB_RUN_ID"])
        runs={rid:{"reviewed-two-patient-"+p:f"Installed original clinical workflow ({p})" for p in sorted(PROVINCES)}}
    elif kind=="lifecycle":
        runs={MATRIX:{f"lifecycle-{p.upper()}-{role}":f"Ubuntu 26.04 lifecycle ({p.upper()}, {role})" for p in sorted(PROVINCES) for role in ROLES}}
    else:
        assert kind=="standards"
        runs={rid:{"package-smoke-"+p:f"Ubuntu 26.04 installed smoke ({p})" for p in sorted(PROVINCES)} for rid in ORDINARY}
    select(runs)

def standards():
    failures=[]
    for rid in ORDINARY:
        try:
            standard_run(rid, api(f"actions/runs/{rid}"))
        except Exception as error:
            failures.append(rid)
            import traceback
            trace=traceback.extract_tb(error.__traceback__)[-1]
            print("STANDARD_VERIFICATION_FAILED",rid,type(error).__name__,trace.lineno,flush=True)
    if failures:raise RuntimeError(f"Unverified standard runs {failures}")

if __name__=="__main__":
    {"inputs":inputs,"packages":packages,"result":result,"seal":seal,"standards":standards,"lifecycle":lifecycle,"prepare":prepare}[sys.argv[1]]()
