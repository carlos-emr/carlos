#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Compare both chart writers on the same disposable ON and BC native charts."""

import argparse
from collections import Counter
from contextlib import ExitStack
from datetime import datetime
import hashlib
from io import BytesIO
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import ssl
import subprocess
import tempfile
import time
import urllib.request
import zipfile

from lxml import etree
from playwright.sync_api import sync_playwright

REPO = Path(__file__).resolve().parents[2]
WEBAPP = "/usr/share/carlos-emr/webapp/carlos"
FIXTURE = "io.github.carlos_emr.carlos.login.CdsExportInstalledFixture"
ROOT = "/opt/cds-native-export-ci"
CATEGORIES = (
    "PersonalHistory", "FamilyHistory", "PastHealth", "ProblemList", "RiskFactors",
    "AlertsAndSpecialNeeds", "MedicationsAndTreatments", "LaboratoryResults",
    "ClinicalNotes", "Reports", "CareElements", "Immunizations", "Appointments",
    "AllergiesAndAdverseReactions",
)

# Supplement the ordinary installed fixture with the remaining selectable categories.
EXTRA = b"""
START TRANSACTION;
SET @p = (SELECT demographic_no FROM demographic WHERE last_name='SYNTHETIC Native Export');
SET @u = '989873';
INSERT INTO appointment(
    provider_no,appointment_date,start_time,end_time,name,demographic_no,program_id,
    notes,reason,location,resources,type,style,billing,
    status,createdatetime,updatedatetime,creator,lastupdateuser,remarks,urgency
) VALUES (
    @u,'2025-02-11','09:00:00','09:14:00','FAKE',@p,0,'','Synthetic visit',
    '','','','','','t','2025-02-01 10:00:00','2025-02-01 10:00:00',@u,
    @u,'',''
);
INSERT INTO allergies(
    demographic_no,entry_date,DESCRIPTION,TYPECODE,reaction,archived,start_date,
    age_of_onset,severity_of_reaction,onset_of_reaction,position,lastUpdateDate,providerNo,nonDrug
) VALUES (
    @p,'2025-01-03','Synthetic allergen',0,'FAKE rash',0,'2024-12-01','0','1',
    '1',0,'2025-01-03 12:00:00',@u,0
);
INSERT INTO preventions(
    demographic_no,creation_date,prevention_date,provider_no,provider_name,prevention_type,deleted,
    refused,next_date,never,creator,lastUpdateDate,restrictToProgram,programNo,
    snomedId
) VALUES (
    @p,'2024-02-29 12:34:56','2024-02-29 12:34:56',@u,'','Flu',0,0,NULL,
    0,@u,CURRENT_TIMESTAMP,0,NULL,NULL
);
INSERT INTO HRMDocument(
    timeReceived,reportType,reportStatus,reportFile,reportDate,sourceFacility,
    className,sourceFacilityReportNo,recipientId,recipientName
) VALUES (
    '2024-01-18 12:05:00','Diagnostic Imaging Report','S','native-imaging.xml',
    '2024-01-18 10:15:00','DEMO','Diagnostic Imaging Report','DEMO-DI-0001',@u,'Native Export, Synthetic'
);
INSERT INTO HRMDocumentToDemographic(demographicNo,hrmDocumentId,timeAssigned)
    VALUES (@p,LAST_INSERT_ID(),'2024-01-18 12:06:00');
COMMIT;
"""


def hospital_report():
    """Use the existing fictional HRM viewer fixture with our synthetic patient and provider."""
    path = REPO / ".devcontainer/db/db_data/hrm/demo-hrm-diagnostic-imaging.xml"
    report = etree.parse(path, etree.XMLParser(resolve_entities=False, no_network=True))
    patient = report.find("{cds}PatientRecord/{cds}Demographics")
    patient.find(".//{cds_dt}FirstName/{cds_dt}Part").text = "Native"
    patient.find(".//{cds_dt}LastName/{cds_dt}Part").text = "SYNTHETIC Native Export"
    patient.find("{cds}DateOfBirth/{cds_dt}FullDate").text = "2000-01-02"
    patient.find("{cds}Gender").text = "F"
    patient.remove(patient.find("{cds}HealthCard"))
    routing = report.find("{cds}PatientRecord/{cds}TransactionInformation")
    routing.find("{cds}DeliverToUserID").text = "989873"
    routing.find("{cds}Provider/{cds_dt}FirstName").text = "Synthetic"
    routing.find("{cds}Provider/{cds_dt}LastName").text = "Native Export"
    return report


def legacy(directory, origin, fixture, tls, chromium):
    """Drive the single-patient Struts endpoint with a real session and CSRF token."""
    base = origin + "/carlos"
    url = base + "/demographic/DemographicExport"
    ca = str(directory / "tls.crt")
    opener = urllib.request.build_opener(
        urllib.request.ProxyHandler({}),
        urllib.request.HTTPSHandler(context=ssl.create_default_context(cafile=ca)),
    )
    deadline = time.monotonic() + 480
    while True:
        try:
            with opener.open(base + "/index", timeout=10) as page:
                if b'id="username"' in page.read(1 << 20):
                    break
        except OSError:
            pass
        if time.monotonic() >= deadline:
            raise RuntimeError("LOGIN_UNAVAILABLE")
        time.sleep(2)
    os.environ["NODE_EXTRA_CA_CERTS"] = ca
    with sync_playwright() as playwright:
        browser = playwright.chromium.launch(
            executable_path=chromium,
            args=["--ignore-certificate-errors-spki-list=" + tls["tlsSpkiSha256"]],
        )
        context = browser.new_context()
        page = context.new_page()
        page.set_default_timeout(120000)
        page.goto(base + "/index", wait_until="domcontentloaded")
        page.fill("#username", fixture["username"])
        page.fill("#password", fixture["password"])
        if page.is_visible("#pin"):
            page.fill("#pin", fixture["pin"])
        page.locator('form[name="loginForm"] input[type="submit"]').first.click()
        page.wait_for_url(lambda value: value.split("?")[0] not in (base + "/login", base + "/index"))
        page.goto(url + "?demographicNo=" + str(fixture["patient"]), wait_until="domcontentloaded")
        selector = '#DemographicExportForm input[name="CSRF-TOKEN"]'
        page.wait_for_function("selector => document.querySelector(selector)?.value", arg=selector)
        form = {
            "CSRF-TOKEN": page.locator(selector).input_value(),
            "template": "0", "pgpReady": "No", "demographicNo": str(fixture["patient"]),
            "providerNo": "-1", "patientSet": "-1",
        }
        for category in CATEGORIES:
            form["ex" + ("ReportsReceived" if category == "Reports" else category)] = "on"
        response = context.request.post(
            url, headers={"Origin": origin, "Referer": page.url}, form=form, timeout=120000
        )
        if not response.ok or not response.body().startswith(b"PK"):
            raise RuntimeError("LEGACY_DOWNLOAD")
        return response.body()


def docker(*args, data=None):
    result = subprocess.run(
        ["docker", *args], input=data, capture_output=True, timeout=720, check=True,
    )
    return result.stdout


def provision(stack, directory, webapp, province, image):
    """No existing database, URL, credentials or writable application directory accepted."""
    name = "cds-compare-" + province + "-" + secrets.token_hex(8)
    db = name + "-db"
    runtime = name + "-runtime"
    # Credentials travel over stdin only. Keep the database secret, JDBC settings
    # and generated runtime configuration on the respective containers' tmpfs.
    password = secrets.token_hex(32).encode("ascii")

    def clean(*args):
        subprocess.run(["docker", *args], capture_output=True, timeout=60, check=True)

    docker("network", "create", name)
    stack.callback(clean, "network", "rm", name)
    docker(
        "run", "-d", "--name", db, "--network", name, "--memory", "2g",
        "--tmpfs", "/var/lib/mysql:rw,nosuid,noexec,size=1536m",
        "--tmpfs", "/run/cds-secrets:rw,nosuid,nodev,noexec,size=1m,mode=0700",
        "-e", "MARIADB_ROOT_PASSWORD_FILE=/run/cds-secrets/password", "-e", "MARIADB_ROOT_HOST=%",
        "--entrypoint", "sh",
        "mariadb:11.8@sha256:2b25eed044d8a905fc485627cd479a424b44561ae5f5a39b63cc3e89edbb20d8",
        "-ec", 'until test -s "$MARIADB_ROOT_PASSWORD_FILE"; do sleep 0.1; done; '
        'exec docker-entrypoint.sh "$@"', "bootstrap", "mariadbd",
        "--innodb-page-size=32768", "--innodb-snapshot-isolation=ON",
        "--character-set-server=utf8mb4", "--collation-server=utf8mb4_general_ci",
        "--innodb-strict-mode=OFF", "--innodb-default-row-format=dynamic",
        "--innodb-buffer-pool-size=128M", "--wait-timeout=600",
    )
    stack.callback(clean, "rm", "-f", db)
    # Publish the complete 0600 file before the entrypoint drops to the mysql user.
    docker("exec", "-i", "-u", "0", db, "sh", "-ec",
           "umask 077; cd /run/cds-secrets; cat > pending; "
           "chown mysql:mysql . pending; mv pending password", data=password)

    def sql(data, *args):
        return docker(
            "exec", "-i", db, "sh", "-ec",
            'MYSQL_PWD=$(cat /run/cds-secrets/password) mariadb --protocol=tcp -h127.0.0.1 -uroot "$@"',
            "sql", *args, data=data,
        )

    for _ in range(90):
        try:
            sql(b"CREATE DATABASE carlos_cds_test CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci")
            break
        except subprocess.CalledProcessError:
            time.sleep(1)
    else:
        raise RuntimeError("DATABASE_STARTUP")
    docker(
        "run", "-d", "--name", runtime, "--network", name, "--memory=3g",
        "-p", "127.0.0.1::8443", "--tmpfs", "/opt:rw,nosuid,size=1536m,mode=755",
        "-v", f"{webapp}:{WEBAPP}:ro",
        "-v", f"{REPO}/scripts/ci:/fixtures:ro",
        "-v", f"{REPO}/debian/assets/tomcat:/workspace/debian/assets/tomcat:ro",
        "--tmpfs", "/run:rw,nosuid,nodev,noexec,size=32m,mode=0755",
        "--tmpfs", "/etc/carlos-emr:rw,nosuid,nodev,noexec,size=1m,mode=0755", image,
    )
    stack.callback(clean, "rm", "-f", runtime)

    def run(*args):
        return docker("exec", "-u", "0", runtime, *args)

    endpoint = docker("port", runtime, "8443/tcp").decode().strip()
    if not re.fullmatch(r"127\.0\.0\.1:[0-9]+", endpoint):
        raise RuntimeError("LOOPBACK_ONLY")
    origin = "https://" + endpoint
    cp = f"/opt/cds-ci-helper:{WEBAPP}/WEB-INF/classes:{WEBAPP}/WEB-INF/lib/*:/usr/share/tomcat11/lib/*"
    java = ["java", "-Xmx384m", "-cp", cp]
    jdbc = "/run/jdbc.properties"
    docker("exec", "-i", "-u", "0", runtime, "sh", "-ec", 'umask 077; cat > "$1"', "jdbc", jdbc,
           data=f"jdbcUrl=jdbc:mariadb://{db}:3306/carlos_cds_test\njdbcUser=root\njdbcPassword=".encode("ascii")
           + password + b"\n")
    run("install", "-d", "-m755", "/opt/cds-ci-helper")
    run("javac", "-proc:none", "-cp", cp, "-d", "/opt/cds-ci-helper",
        "/fixtures/CdsExportInstalledFixture.java", "/fixtures/CdsImportMariaDbBootstrap.java")
    print("Migrating fresh database", flush=True)
    run(*java, "CdsImportMariaDbBootstrap", jdbc, "db/migration", province)
    run(*java, FIXTURE, "prepare", jdbc, origin + "/carlos")
    sql(EXTRA, "carlos_cds_test")
    docker("exec", "-i", "-u", "carlos", runtime, "sh", "-ec",
           "umask 077 && cat > " + ROOT + "/documents/native-imaging.xml",
           data=etree.tostring(hospital_report(), encoding="UTF-8", xml_declaration=True))
    docker("exec", "-u", "0", "-d", runtime, *java, FIXTURE, "drugref", jdbc)
    run("install", "-d", "-m700", "-o", "carlos", "-g", "carlos", ROOT + "/temp")
    # The legacy download is a cleartext ZIP over TLS only in this disposable runtime.
    config = "/etc/carlos-emr/carlos.properties"
    # The installed fixture defaults both the region and Flyway locations to ON.
    # Keep them in sync with the chain that initialized this disposable database.
    if province == "bc":
        run("sed", "-i", "-e", "s/^billregion=ON$/billregion=BC/",
            "-e", "/^carlos\\.flyway\\.locations=/s|db/migration/on|db/migration/bc|", config)
    run("grep", "-q", "^billregion=" + province.upper() + "$", config)
    run("grep", "-q", "^carlos\\.flyway\\.locations=.*db/migration/" + province + "$", config)
    run("sh", "-ec", "printf '\\nTMP_DIR=" + ROOT + "/temp\\ndemographic.export.encryptedOnly=false\\n' >> " + config)
    print("Starting TLS application and requesting legacy chart", flush=True)
    run("python3", "/fixtures/setup-cds-export-installed-tomcat.py")
    (directory / "tls.crt").write_bytes(run("cat", "/opt/cds-tomcat-ci/tls.crt"))
    tls = json.loads(run("cat", "/opt/cds-tomcat-ci/tls-info.json"))
    fixture = json.loads(run("cat", "/run/cds-export-ci/fixture.json"))
    original = legacy(directory, origin, fixture, tls, shutil.which("chromium"))
    print("Requesting current chart", flush=True)
    cli = ["carlos-ctl", "cds-export", "--provider", fixture["provider"]]
    events = run(
        *cli, "--patients-file", ROOT + "/selection/patients.json", "--profile", "omd-5.2",
        "--categories", ",".join(("Demographics", *CATEGORIES, "NewCategory")),
        "--recipient", "native", "--audit-plan", "native",
        "--submission-key", "owned-native-cli-" + secrets.token_hex(12),
    )
    result = json.loads(events.splitlines()[-1])
    if result.get("state") != "READY" or not result.get("complete"):
        raise RuntimeError("MODERN_NOT_READY")
    encrypted = ROOT + "/delivery/cli.bin"
    out = "/run/cds-export-ci/cli"
    print("Downloading and checking recipient package", flush=True)
    run(*cli, "--download", result["runId"], "--artifact", "package", "--output", encrypted)
    run("cp", encrypted, out + ".bin")
    run(*java, FIXTURE, "decrypt", jdbc, out + ".bin", out + ".zip")
    # Reuse the independent fact checks. Its whole-document shape assertion covers the
    # smaller installed fixture, so check the five common domains independently here.
    run("python3", "-c", """
import json
from pathlib import Path
import runpy
checks = runpy.run_path("/fixtures/run-cds-export-installed-oracle.py")
fixture = json.loads(Path("/run/cds-export-ci/fixture.json").read_bytes())
root, _, _ = checks["read_native_archive"](Path("/run/cds-export-ci/cli.zip"))
record = root.find("{cds}PatientRecord")
# The original document oracle expects exactly one native report. The separate
# HRM comparison below checks the second report in the unmodified archive.
reports = record.findall("{cds}Reports")
if len(reports) != 2:
    raise RuntimeError("REPORT_COUNT")
hrm, = [report for report in reports if report.findtext("{cds}Class") == "Diagnostic Imaging Report"]
record.remove(hrm)
for name in ("history_equal", "laboratory_equal", "report_equal"):
    if not checks[name](record):
        raise RuntimeError("CLINICAL_FACTS")
for name in ("care_equal", "medication_equal"):
    if not checks[name](record, fixture["patient"]):
        raise RuntimeError("CLINICAL_FACTS")
""")
    return original, run("cat", out + ".zip")


def chart(payload):
    """Decode a single synthetic ownership-bound record, keeping archive paths private."""
    with zipfile.ZipFile(BytesIO(payload)) as archive:
        entries = archive.infolist()
        if len(entries) > 50 or any(member.file_size > 2 << 20 for member in entries):
            raise RuntimeError("UNEXPECTED_ARCHIVE")
        if len({m.filename for m in entries}) != len(entries) or archive.testzip() is not None:
            raise RuntimeError("BAD_ARCHIVE")
        xml, = [m for m in entries if m.filename.endswith(".xml")]
        parser = etree.XMLParser(resolve_entities=False, no_network=True, load_dtd=False)
        root = etree.fromstring(archive.read(xml), parser)
        if root.tag != "{cds}OmdCds" or root.getroottree().docinfo.doctype:
            raise RuntimeError("BAD_XML")
        record, = root.findall("{cds}PatientRecord")
        return record, {m.filename: archive.read(m) for m in entries if m != xml and not m.is_dir()}


def fields(element):
    """Address repeated children by ordinal and keep namespace identity and attributes."""
    values = {}

    def descend(node, path):
        seen = Counter()
        for key, value in node.attrib.items():
            values[path + "/@" + key] = value
        if not len(node):
            values[path] = node.text
        elif node.text and node.text.strip():
            raise RuntimeError("UNEXPECTED_MIXED_CONTENT")
        for child in node:
            seen[child.tag] += 1
            if child.tail and child.tail.strip():
                raise RuntimeError("UNEXPECTED_MIXED_CONTENT")
            descend(child, path + "/" + child.tag + f"[{seen[child.tag]}]")

    descend(element, "")
    return values


def differential(original, current):
    old, new = fields(original), fields(current)
    for path in sorted(old.keys() | new.keys()):
        if path not in new:
            kind = "legacy_only"
        elif path not in old:
            kind = "current_only"
        elif old[path] == new[path]:
            kind = "equal"
        else:
            kind = "changed"
        yield path, kind


def compare(original, current):
    old, _ = chart(original)
    new, attachments = chart(current)
    categories = ("Demographics", *CATEGORIES, "NewCategory")
    allowed = {"{cds}" + name for name in categories}
    if any(node.tag not in allowed for node in [*old, *new]):
        raise RuntimeError("UNKNOWN_CATEGORY")

    # The ordinary native report and the HRM imaging report have separate sources.
    # Compare the full HRM message content as well as its disposition in each chart.
    expected = hospital_report().findtext(".//{cds}ReportsReceived/{cds}Content/{cds_dt}TextContent")
    instants = []
    for record in (old, new):
        reports = record.findall("{cds}Reports")
        if len(reports) != 2:
            raise RuntimeError("REPORT_COUNT")
        hrm, = [r for r in reports if r.findtext("{cds}Class") == "Diagnostic Imaging Report"]
        if not expected or hrm.findtext("{cds}Content/{cds_dt}TextContent") != expected:
            raise RuntimeError("HRM_CONTENT")
        instants.append([
            datetime.fromisoformat(hrm.findtext(path + "/{cds_dt}FullDateTime"))
            for path in ("{cds}EventDateTime", "{cds}ReceivedDateTime", "{cds}OBRContent/{cds}ObservationDateTime")
        ])
    if instants[0] != instants[1]:
        raise RuntimeError("HRM_TIME")

    # The old ZIP embeds the native report in the patient XML. The new one carries the actual file.
    text = old.findtext("{cds}Reports/{cds}Content/{cds_dt}TextContent")
    path = new.findtext("{cds}Reports/{cds}FilePath")
    if not text or not path or not re.fullmatch(r"Reports/[0-9a-f]{64}\.txt", path):
        raise RuntimeError("REPORT_REFERENCE")
    content, = [data for key, data in attachments.items() if key.endswith("/" + path)]
    if content != text.encode("utf-8"):
        raise RuntimeError("REPORT_BYTES")

    # A path marked "changed" would stay marked even if a clinically significant
    # difference changed again. Pin the known interpretations for clinical review.
    ns = {"c": "cds"}
    for path, before, after in (
        ("c:AllergiesAndAdverseReactions/c:PropertyOfOffendingAgent", "ND", "DR"),
        ("c:AllergiesAndAdverseReactions/c:ReactionType", "AL", None),
        ("c:Immunizations/c:ImmunizationName", "Inf", "Flu"),
        ("c:Reports/c:Class", "Other Letter", "Consultant Report"),
    ):
        if old.findtext(path, namespaces=ns) != before or new.findtext(path, namespaces=ns) != after:
            raise RuntimeError("REVIEW_INTERPRETATION")
    previous = old.findall("c:MedicationsAndTreatments", ns)
    current_drugs = new.findall("c:MedicationsAndTreatments", ns)
    if (len(previous) != 3 or len(current_drugs) != 3
            or previous[2].findtext("{cds}PrescriptionStatus") != "Active"
            or current_drugs[0].findtext("{cds}PrescriptionStatus") != "Aborted"):
        raise RuntimeError("REVIEW_ARCHIVED_STATUS")

    # Pin every path, including attributes and repeated siblings. The digest covers field
    # names and equality classes only. Never emit patient values or archive member names.
    changes = list(differential(old, new))
    digest = hashlib.sha256(json.dumps(changes, separators=(",", ":")).encode()).hexdigest()
    for name in categories:
        tag = "{cds}" + name
        counts = Counter(kind for path, kind in changes if path.startswith("/" + tag + "["))
        left, right = len(old.findall(tag)), len(new.findall(tag))
        if not right or (not left and name != "NewCategory"):
            raise RuntimeError("EMPTY_CLINICAL_CATEGORY")
        print(name, left, right, counts["equal"], counts["changed"],
              counts["legacy_only"], counts["current_only"])
    print("Comparison fingerprint", digest, flush=True)
    if digest != "33260e7ae1530bc0b6ba15643123e2cee837b6b334edf7bc03adbcc1e91766f0":
        raise RuntimeError("REVIEW_DIFFERENCES")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--war", type=Path, required=True)
    parser.add_argument("--province", choices=("on", "bc"), help="By default run ON and BC in series")
    parser.add_argument("--runtime-image", required=True,
                        help="Locally built scripts/ci/cds-export-installed-runtime.Dockerfile")
    args = parser.parse_args()
    if not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9_./:@-]*", args.runtime_image):
        parser.error("Expected a Docker image name")
    os.umask(0o077)
    with tempfile.TemporaryDirectory(prefix="cds-compare-") as staging:
        root = Path(staging)
        webapp = root / "webapp"
        webapp.mkdir(mode=0o755)
        with args.war.open("rb") as source:
            artifact = hashlib.file_digest(source, "sha256").hexdigest()
        with zipfile.ZipFile(args.war) as archive:
            for member in archive.infolist():
                target = webapp / member.filename
                if not target.resolve().is_relative_to(webapp) or ".." in target.parts:
                    raise RuntimeError("UNSAFE_WAR_PATH")
                if member.is_dir():
                    target.mkdir(parents=True, exist_ok=True)
                else:
                    target.parent.mkdir(parents=True, exist_ok=True)
                    with archive.open(member) as source, target.open("xb") as output:
                        shutil.copyfileobj(source, output)
        for path in [webapp, *webapp.rglob("*")]:
            path.chmod(0o755 if path.is_dir() else 0o644)
        with args.war.open("rb") as source:
            if hashlib.file_digest(source, "sha256").hexdigest() != artifact:
                raise RuntimeError("WAR_CHANGED")
        print("WAR SHA256", artifact, flush=True)
        for province in ((args.province,) if args.province else ("on", "bc")):
            print(province.upper(), "old_rows new_rows equal changed old_only new_only", flush=True)
            directory = root / province
            directory.mkdir()
            with ExitStack() as stack:
                original, current = provision(stack, directory, webapp, province, args.runtime_image)
                compare(original, current)


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        # Never forward command output, URLs with parameters, XML values or fixture credentials.
        import traceback
        lines = [frame.lineno for frame in traceback.extract_tb(error.__traceback__) if frame.filename == __file__]
        print("CHART_COMPARISON_FAILED", type(error).__name__, lines)
        raise SystemExit(1) from None
