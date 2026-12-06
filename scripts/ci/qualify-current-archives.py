"""Verify selected release cases and their archived native, database and provincial results."""
from hashlib import sha256
from pathlib import Path
from xml.etree import ElementTree
import json
import os
import re
import subprocess
import sys
import time

APP = "96a49940f548c6248681f71b473ce3b87a7d2f3f"
HEAD = "2957dd4e0da501d144dd034f057a2f9a3beb3b3d"
BASE = "d1cc82ef956294f55574feccf2845a8c198e0e18"
RUN = 47695023053
ROOT = "repos/carlos-emr/carlos/"
CLI_HASH = "1c5b5d8b0a0a8f13a99bdfc89c4b7f10107a2f0ebcb3218f1fd4941a04be9129"
PROVINCES = {"on", "bc"}

def api(endpoint):
    return json.loads(subprocess.check_output(["gh", "api", ROOT + endpoint], stderr=subprocess.PIPE))

def one(values):
    value, = values
    return value

COMPANION = "1cceef2b960f93cebc278f46ccf54b3be9885696"
STANDARD_CHECKOUTS = {RUN: APP, 47696651007: "802334097d15e0f20ac4fb6cacee62ca6d4b99bd"}
ORDINARY = {RUN: ("pull_request", HEAD), 47696651007: ("push", STANDARD_CHECKOUTS[47696651007])}

def evidence_dir():
    return Path(os.environ["RUNNER_TEMP"]) / "qualified-artifacts"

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
            if run["status"] == "completed":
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

def prepare():
    kind=sys.argv[2]
    if kind=="native":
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

JAVA_RUN = 47695022744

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



if __name__ == "__main__":
    {"prepare":prepare,"standards":standards,"native":native}[sys.argv[1]]()
