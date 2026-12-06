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

APP = "c8a036e344623c4f5dfed5c39c33e8030ff1f2a9"
HEAD = "d3d9967e9e777eadd6bf9c46d2f7513336dc59ee"
BASE = "d1cc82ef956294f55574feccf2845a8c198e0e18"
TEST = "1fd9c5f3c69f1ffa977d3d4500810964fa9a7e3e"
RUN = 47688834518
ROOT = "repos/carlos-emr/carlos/"
CASES = {"echart-two-patient-isolation", "echart-note-lifecycle"}
CLI_HASH = "1c5b5d8b0a0a8f13a99bdfc89c4b7f10107a2f0ebcb3218f1fd4941a04be9129"
PROVINCES = {"on", "bc"}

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
STANDARD_CHECKOUTS = {
    47687284187: "283542e1102683ce153a24ff7775cf00c82aab80",
    47687942184: BASE,
    47688452984: "53e92e73e1df1517278a6c0794d942f6d8deda33",
    RUN: APP,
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
    assert build["id"] == 146206424185
    a = api("actions/artifacts/" + str(int(os.environ["PACKAGE_ID"])))
    assert a["name"] == "pr-debs" and a["workflow_run"]["id"] == RUN and a["workflow_run"]["head_sha"] == HEAD and not a["expired"]
    listed=one(x for x in api(f"actions/runs/{RUN}/artifacts?per_page=100")["artifacts"] if x["name"]=="pr-debs" and build["started_at"]<=x["created_at"]<=build["completed_at"])
    assert a["id"]==listed["id"] and a["digest"]==listed["digest"]==os.environ["ARCHIVE_DIGEST"]
    assert re.fullmatch(r"sha256:[0-9a-f]{64}",a["digest"])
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


# Only these finished builds will be used as ordinary release and PR evidence.
ORDINARY = {
    47687284187: ("push", "283542e1102683ce153a24ff7775cf00c82aab80"),
    47687942184: ("push", BASE),
    47688452984: ("pull_request", "2867a48c10741c10525b0bc3643e95de294658c9"),
    RUN: ("pull_request", HEAD),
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
        if "consultation-fax-account-transport" in expected:
            transport=raw_source(tested, "scripts/consultation-fax-account-transport-playwright-checks.js").decode()
            recorder=raw_source(tested, "scripts/lib/installed-fault-events.js").decode()
            assert "startFaultObservation('fax-relay-refusal')" in transport and "'core.FaxSender': {role: 'fax-relay-refusal'" in recorder
            expected_roles["fax-relay-refusal"]=1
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
    elif kind=="native":
        runs={JAVA_RUN:{"java-test-reports":"tests","mariadb-dao-test-results":"MariaDB DAO integration tests"}}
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

JAVA_RUN = 47688834444

def native():
    run = api(f"actions/runs/{JAVA_RUN}")
    assert run["head_sha"] == HEAD and run["path"] == ".github/workflows/maven-project.yml" and run["event"] == "pull_request"
    jobs = api(f"actions/runs/{JAVA_RUN}/jobs?per_page=100")["jobs"]
    artifacts = api(f"actions/runs/{JAVA_RUN}/artifacts?per_page=100")["artifacts"]
    def from_job(name, job_name):
        j = one(v for v in jobs if v["name"] == job_name)
        a = one(v for v in artifacts if v["name"] == name and j["started_at"] <= v["created_at"] <= j["completed_at"])
        assert a["workflow_run"]["id"] == JAVA_RUN and a["workflow_run"]["head_sha"] == j["head_sha"] == HEAD
        assert not a["expired"] and re.fullmatch("sha256:[a-f0-9]{64}", a["digest"])
        return a,j
    java,j = from_job("java-test-reports","tests")
    maria,m = from_job("mariadb-dao-test-results","MariaDB DAO integration tests")
    root=evidence_dir()/str(JAVA_RUN)
    counts={"suites":0,"passed":0,"failed":0,"skipped":0}
    requested={"LogoutBroadcastFilterUnitTest", "SessionHeartbeat2ActionUnitTest", "ResponseSanitizationFilterUnitTest",
               "ResponseFilterLifecycleIntegrationTest", "PrivacyStatementStaticMetadataTomcatIntegrationTest",
               "StoredLabUploadIntegrationTest","LabMeasurementFilingConcurrencyIntegrationTest"}
    checked={}
    retired=False
    stored=False
    for file in sorted((root/java["name"]).rglob("TEST-*.xml")):
        assert file.is_file() and not file.is_symlink() and 0<file.stat().st_size<24*1024**2
        content=file.read_bytes()
        assert b"<!ENTITY" not in content and b"<!DOCTYPE" not in content
        report=ElementTree.fromstring(content)
        assert report.tag=="testsuite" and report.get("name")
        rows=report.findall(".//testcase")
        counts["suites"]+=1
        which=file.stem.rsplit(".",1)[-1]
        for row in rows:
            failed=row.find("failure") is not None or row.find("error") is not None
            skipped=row.find("skipped") is not None
            counts["failed" if failed else "skipped" if skipped else "passed"]+=1
        if which in requested and file.parent == root/java["name"]:
            assert which not in checked
            ok=all(not any(x.tag in ("failure","error","skipped") for x in row) for row in rows)
            checked[which]={"executed":len(rows),"allPassed":ok}
            if which=="LogoutBroadcastFilterUnitTest":
                retired=any(r.get("name","").removesuffix("()")=="shouldRetireHeartbeatRequests_whenAPageLeavesAndReturns" for r in rows)
            if which=="StoredLabUploadIntegrationTest":
                stored=any(r.get("name","").removesuffix("()")=="shouldFileOnlyTheCorrection_whenTwoStoredMessagesCommitConcurrently" for r in rows)
    assert counts["suites"]>3000 and counts["passed"]+counts["failed"]>45000 and set(checked)==requested
    assert retired and stored
    summary=one((root/maria["name"]).rglob("mariadb-dao-test-summary.txt"))
    assert 0 < summary.stat().st_size < 8*1024**2
    text=summary.read_text()
    assert text.startswith("MariaDB DAO integration results")
    data,_=json.JSONDecoder().raw_decode(text[text.index("{"):])
    schemas=data["counts"]
    assert set(schemas)=={"generated","flyway","bc-flyway"}
    assert all(isinstance(v["tests"],int) and v["tests"]>0 for v in schemas.values())
    legacy=one((root/maria["name"]).rglob("jacoco-mariadb-legacy-url.exec"))
    assert legacy.stat().st_size>0
    success_step=one(s for s in m["steps"] if s["name"]=="Verify DAO integration with packaged legacy JDBC URLs")
    ready=counts["failed"]==0 and all(v["allPassed"] for v in checked.values()) and all(v.get("failures")==0 and v.get("skipped")==0 for v in schemas.values()) and j["conclusion"]==m["conclusion"]==success_step["conclusion"]=="success"
    result=dict(head=HEAD,application=APP,javaRun=JAVA_RUN,nativeJob=j["id"],mariaJob=m["id"],
                javaArtifact=java["id"],javaDigest=java["digest"],mariaArtifact=maria["id"],mariaDigest=maria["digest"],
                junit=counts,focused=checked,schemas=schemas,legacyJdbc=success_step["conclusion"],ready=ready)
    print("SEALED_NATIVE",json.dumps(result,sort_keys=True),flush=True)
    if not ready:raise RuntimeError("The native archive includes a failing clinical or build requirement")



if __name__=="__main__":
    {"inputs":inputs,"packages":packages,"result":result,"seal":seal,"standards":standards,"native":native,"prepare":prepare}[sys.argv[1]]()
