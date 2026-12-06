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

ROOT = "repos/carlos-emr/carlos/"
CLI_HASH = "1c5b5d8b0a0a8f13a99bdfc89c4b7f10107a2f0ebcb3218f1fd4941a04be9129"
PROVINCES = {"on", "bc"}

def api(endpoint):
    return json.loads(subprocess.check_output(["gh", "api", ROOT + endpoint], stderr=subprocess.PIPE))

def one(values):
    value, = values
    return value

COMPANION = "1cceef2b960f93cebc278f46ccf54b3be9885696"
RUN_ID_TEXT = os.environ["SOURCE_RUN_ID"]
TESTED = os.environ["RELEASE_SHA"]
if not re.fullmatch(r"[1-9][0-9]{8,12}", RUN_ID_TEXT) or not re.fullmatch(r"[a-f0-9]{40}", TESTED):
    raise ValueError("Invalid release run or commit")
RUN_ID = int(RUN_ID_TEXT)
STANDARD_CHECKOUTS = {RUN_ID: TESTED}
ORDINARY = {RUN_ID: ("push", TESTED)}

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
        gate, catalog = checked_gate(tested)
        gate_result = subprocess.run([sys.executable, str(gate), "verify-browser-selection", "--junit",
                                      str(one(directory.rglob("suite-*.xml"))), "--province", province, *expected],
                                     capture_output=True, text=True)
        strict = gate_result.returncode == 0
        if failed or missing:
            assert not strict, "Reviewed gate accepted a failed or incomplete selection"
        print("GATE_ON_RELEASE_ARCHIVE", json.dumps(dict(run=rid, commit=tested, province=province,
              archive=a["id"], junit=sha256(report).hexdigest(), selected=len(expected), accepted=strict,
              gate=GATE_HEAD, catalog=catalog), sort_keys=True), flush=True)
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
        passed = strict and not failed and not missing and audit_ok and job["conclusion"] == "success"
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

GATE_HEAD = "12ca6823b7f09cb88d2803deb2055f9e3e873533"

def checked_gate(tested):
    gate_dir = Path(os.environ["GITHUB_WORKSPACE"])/"reviewed"
    head = subprocess.check_output(["git","-C",str(gate_dir),"rev-parse","HEAD"],text=True).strip()
    assert head == GATE_HEAD
    catalog = raw_source(tested, "scripts/playwright-suite.json")
    assert json.loads(catalog)
    output = gate_dir / "scripts/playwright-suite.json"
    assert output.parent.is_dir() and not output.is_symlink()
    output.write_bytes(catalog)
    return gate_dir / "scripts/ci/release_verification.py", sha256(catalog).hexdigest()

def main():
    run = api(f"actions/runs/{RUN_ID}")
    assert (run["head_sha"],run["head_branch"],run["event"],run["path"],run["status"]) == (
        TESTED,"release/2026.08","push",".github/workflows/package-smoke.yml","completed")
    if sys.argv[1] == "verify":
        standard_run(RUN_ID, run)
        return
    assert sys.argv[1] == "prepare"
    jobs = api(f"actions/runs/{RUN_ID}/jobs?per_page=100")["jobs"]
    all_artifacts = api(f"actions/runs/{RUN_ID}/artifacts?per_page=100")["artifacts"]
    ids = []
    for p in sorted(PROVINCES):
        job = one(j for j in jobs if j["name"]==f"Ubuntu 26.04 installed smoke ({p})")
        assert job["head_sha"]==TESTED and job["status"]=="completed"
        artifact=one(x for x in all_artifacts if x["name"]=="package-smoke-"+p and job["started_at"]<=x["created_at"]<=job["completed_at"])
        assert not artifact["expired"] and artifact["workflow_run"]["id"]==RUN_ID and artifact["workflow_run"]["head_sha"]==TESTED
        assert re.fullmatch(r"sha256:[a-f0-9]{64}",artifact["digest"])
        ids.append(str(artifact["id"]))
    with Path(os.environ["GITHUB_OUTPUT"]).open("a") as stream:
        print("provincial_ids="+",".join(ids), file=stream)

if __name__=="__main__":
    main()
