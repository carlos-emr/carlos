#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Compare a trusted pre-cutover WAR and a current WAR on isolated synthetic ON and BC charts."""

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
import runpy
import secrets
import shutil
import ssl
import subprocess
import tempfile
import time
import urllib.request
import zipfile
from zoneinfo import ZoneInfo

REPO = Path(__file__).resolve().parents[2]
WEBAPP = "/usr/share/carlos-emr/webapp/carlos"
FIXTURE = "io.github.carlos_emr.carlos.login.CdsExportInstalledFixture"
ROOT = "/opt/cds-native-export-ci"
IMPORT_FIXTURE = REPO / "src/test/resources/demographic/cds-import-all-categories.xml"
CPP_SECTIONS = (
    "PersonalHistory", "FamilyHistory", "PastHealth", "ProblemList", "RiskFactors",
    "AlertsAndSpecialNeeds",
)
CATEGORIES = (
    *CPP_SECTIONS, "MedicationsAndTreatments", "LaboratoryResults",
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
    from lxml import etree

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


def legacy(directory, origin, fixture, tls, chromium, imported=False, active_roster=False):
    """Drive the legacy Struts endpoint with a real session and CSRF token."""
    from playwright.sync_api import sync_playwright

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
        page.goto(url if active_roster else url + "?demographicNo=" + str(fixture["patient"]),
                  wait_until="domcontentloaded")
        selector = '#DemographicExportForm input[name="CSRF-TOKEN"]'
        page.wait_for_function("selector => document.querySelector(selector)?.value", arg=selector)
        form = {
            "CSRF-TOKEN": page.locator(selector).input_value(),
            "template": "0", "pgpReady": "No",
            "providerNo": "-1", "patientSet": "-1",
        }
        if active_roster:
            form["providerNo"] = page.locator('#DemographicExportForm select[name="providerNo"]').select_option(
                value=fixture["provider"])[0]
        else:
            form["demographicNo"] = str(fixture["patient"])
        for category in CATEGORIES:
            form["ex" + ("ReportsReceived" if category == "Reports" else category)] = "on"
        response = context.request.post(
            url, headers={"Origin": origin, "Referer": page.url}, form=form, timeout=120000
        )
        if imported:
            # The older writer cannot represent retained structured fields. Its only safe
            # result is the established refusal, so compare the new XML to the source below.
            expected = (b"This legacy export cannot represent the imported structured record completely. "
                        b"Use the authorized clinical source view; disclosure requires review.")
            directives = response.headers.get("cache-control", "").lower().split(",")
            if (response.status != 409 or response.body() != expected
                    or "no-store" not in {d.strip() for d in directives}):
                raise RuntimeError("LEGACY_REFUSAL")
            print("Legacy HTTP 409 unsupported_structured_projection, no-store, no ZIP", flush=True)
            return None
        if (not response.ok or response.headers.get("x-export-status") != "success"
                or not response.body().startswith(b"PK")):
            raise RuntimeError("LEGACY_DOWNLOAD")
        return response.body()


def docker(*args, data=None):
    result = subprocess.run(
        ["docker", *args], input=data, capture_output=True, timeout=720, check=True,
    )
    return result.stdout


def import_fixture(run, sql, config, fixture):
    """Import one complete fictional chart before starting the disposable web server."""
    print("Importing all 16 clinical categories", flush=True)
    source = ROOT + "/source/all.xml"
    keys = "/etc/carlos-emr/cds-native-baseline"
    run("install", "-d", "-m750", "-o", "root", "-g", "carlos", ROOT + "/source", keys)
    run("install", "-d", "-m700", "-o", "carlos", "-g", "carlos", ROOT + "/uploads")
    run("sh", "-ec", 'umask 027; cat > "$1"; head -c 32 /dev/urandom > "$2"; chgrp carlos "$1" "$2"',
        "seed", source, keys + "/fixture.key", data=IMPORT_FIXTURE.read_bytes())
    namespace = "imported-pair-" + secrets.token_hex(4)
    run("sed", "-i", "s/^cds.import.enabled=false$/cds.import.enabled=true/", config)
    options = f"""
cds.import.maintenanceGuardEnabled=true
cds.import.maintenanceMode=true
cds.import.cliHeapMiB=512
cds.import.allowedRoot={ROOT}/source
cds.import.uploadRoot={ROOT}/uploads
cds.nativeBaseline.keyRoot={keys}
cds.nativeBaseline.activeKey=fixture
cds.import.sourceNamespaces={namespace}
cds.import.source.{namespace}.profiles=pcon-2024-02
cds.import.source.{namespace}.synthetic=true
cds.import.operator.root.providers={fixture["provider"]}
"""
    run("sh", "-ec", 'cat >> "$1"', "config", config, data=options.encode())
    events = run("carlos-ctl", "cds-import", "--input", source, "--provider", fixture["provider"],
                 "--source-namespace", namespace, "--source-profile", "pcon-2024-02",
                 "--no-match-providers")
    checks = runpy.run_path(str(REPO / "scripts/ci/run-cds-cli-engine.py"))
    complete = checks["result"]([json.loads(line) for line in events.splitlines() if line.startswith(b"{")])
    checks["assert_complete"](complete)
    checks["assert_category_occurrences"](complete)
    run("sed", "-i", "-e", "s/^cds.import.enabled=true$/cds.import.enabled=false/",
        "-e", "s/^cds.import.maintenanceMode=true$/cds.import.maintenanceMode=false/", config)
    # Both export channels must select this single imported target, never the native seed.
    target = sql(b"SELECT target_demographic_no FROM cds_import_patient WHERE held=FALSE",
                 "-B", "-N", "carlos_cds_test").strip()
    if not re.fullmatch(rb"[1-9][0-9]*", target) or int(target) == int(fixture["patient"]):
        raise RuntimeError("IMPORT_TARGET")
    selection = ROOT + "/selection/imported.json"
    run("sh", "-ec", 'umask 027; cat > "$1"; chgrp carlos "$1"', "selection", selection,
        data=json.dumps({"version": 1, "patients": [int(target)]}).encode())
    return int(target), selection


def provision(stack, directory, webapp, province, image, *, historical, imported, active_roster):
    """No existing database, URL, credentials or writable application directory accepted."""
    from lxml import etree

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
        "run", "--pull=never", "-d", "--name", db, "--network", name, "--memory", "2g",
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
        "run", "--pull=never", "-d", "--name", runtime, "--network", name, "--memory=3g",
        "-p", "127.0.0.1::8443", "--tmpfs", "/opt:rw,nosuid,size=1536m,mode=755",
        "-v", f"{webapp}:{WEBAPP}:ro",
        "-v", f"{REPO}/scripts/ci:/fixtures:ro",
        "-v", f"{REPO}/debian/assets/tomcat:/workspace/debian/assets/tomcat:ro",
        "--tmpfs", "/run:rw,nosuid,nodev,noexec,size=32m,mode=0755",
        "--tmpfs", "/etc/carlos-emr:rw,nosuid,nodev,noexec,size=1m,mode=0755", image,
    )
    stack.callback(clean, "rm", "-f", runtime)

    def run(*args, data=None):
        stdin = ("-i",) if data is not None else ()
        return docker("exec", *stdin, "-u", "0", runtime, *args, data=data)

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
    if not imported:
        sql(EXTRA, "carlos_cds_test")
        docker("exec", "-i", "-u", "carlos", runtime, "sh", "-ec",
               "umask 077 && cat > " + ROOT + "/documents/native-imaging.xml",
               data=etree.tostring(hospital_report(), encoding="UTF-8", xml_declaration=True))
    docker("exec", "-u", "0", "-d", runtime, *java, FIXTURE, "drugref", jdbc)
    run("install", "-d", "-m700", "-o", "carlos", "-g", "carlos", ROOT + "/temp")
    config = "/etc/carlos-emr/carlos.properties"
    # The installed fixture defaults both the region and Flyway locations to ON.
    # Keep them in sync with the chain that initialized this disposable database.
    if province == "bc":
        run("sed", "-i", "-e", "s/^billregion=ON$/billregion=BC/",
            "-e", "/^carlos\\.flyway\\.locations=/s|db/migration/on|db/migration/bc|", config)
    run("grep", "-q", "^billregion=" + province.upper() + "$", config)
    run("grep", "-q", "^carlos\\.flyway\\.locations=.*db/migration/" + province + "$", config)
    run("sh", "-ec", "printf '\\nTMP_DIR=" + ROOT + "/temp\\n' >> " + config)
    if historical:
        # Only the disposable pre-cutover WAR can emit a cleartext ZIP over TLS.
        run("sh", "-ec", "printf 'demographic.export.encryptedOnly=false\\n' >> " + config)
    fixture = json.loads(run("cat", "/run/cds-export-ci/fixture.json"))
    selection = ROOT + "/selection/patients.json"
    if imported:
        fixture["patient"], selection = import_fixture(run, sql, config, fixture)
    if active_roster:
        # The positive control already belongs to this provider. Falling back to
        # the all-status roster would select two patients and fail the count checks.
        sql(b"""INSERT INTO demographic(last_name,first_name,year_of_birth,month_of_birth,
                 date_of_birth,sex,patient_status,provider_no,lastUpdateDate)
                 SELECT 'SYNTHETIC Inactive','Excluded','2000','01','02','F','IN',provider_no,NOW()
                 FROM demographic WHERE last_name='SYNTHETIC Native Export'""", "carlos_cds_test")
        count = sql(b"""SELECT COUNT(*) FROM demographic
                        WHERE provider_no=(SELECT provider_no FROM demographic
                        WHERE last_name='SYNTHETIC Native Export') AND patient_status='IN'""",
                    "-B", "-N", "carlos_cds_test")
        if count.strip() != b"1":
            raise RuntimeError("ROSTER_CONTROL")
        print("Comparing provider selection with one active and one inactive patient", flush=True)
    if historical:
        print("Starting reference WAR and requesting legacy chart", flush=True)
        run("python3", "/fixtures/setup-cds-export-installed-tomcat.py")
        (directory / "tls.crt").write_bytes(run("cat", "/opt/cds-tomcat-ci/tls.crt"))
        tls = json.loads(run("cat", "/opt/cds-tomcat-ci/tls-info.json"))
        return fixture["patient"], legacy(directory, origin, fixture, tls, shutil.which("chromium"),
                                           imported, active_roster)
    print("Requesting current chart", flush=True)
    cli = ["carlos-ctl", "cds-export", "--provider", fixture["provider"]]
    selector = ["--active-physicians", fixture["provider"]] if active_roster else ["--patients-file", selection]
    events = run(
        *cli, *selector, "--profile", "omd-5.2",
        "--categories", ",".join(("Demographics", *CATEGORIES, "NewCategory")),
        "--recipient", "native", "--audit-plan", "native",
        "--submission-key", "owned-native-cli-" + secrets.token_hex(12),
    )
    result = json.loads(events.splitlines()[-1])
    if (result.get("state") != "READY" or result.get("complete") is not True
            or result.get("totalPatients") != 1 or result.get("processedPatients") != 1
            or result.get("blockedPatients") != 0):
        raise RuntimeError("MODERN_NOT_READY")
    encrypted = ROOT + "/delivery/cli.bin"
    out = "/run/cds-export-ci/cli"
    print("Downloading and checking recipient package", flush=True)
    run(*cli, "--download", result["runId"], "--artifact", "package", "--output", encrypted)
    run("cp", encrypted, out + ".bin")
    run(*java, FIXTURE, "decrypt", jdbc, out + ".bin", out + ".zip")
    if imported:
        return fixture["patient"], run("cat", out + ".zip")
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
    return fixture["patient"], run("cat", out + ".zip")


def chart(payload):
    """Decode a single synthetic ownership-bound record, keeping archive paths private."""
    from lxml import etree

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


def compare_imported(current, target_patient):
    """Compare the recipient's decrypted XML to the imported document after a legacy refusal."""
    from lxml import etree

    parser = etree.XMLParser(resolve_entities=False, no_network=True, load_dtd=False, remove_comments=True)
    schema = REPO / "src/main/resources/cds-import/schema/EMR_Data_Migration_Schema.xsd"
    validator = etree.XMLSchema(etree.parse(str(schema), parser))
    source = etree.parse(str(IMPORT_FIXTURE), parser)
    before, = source.findall("{cds}PatientRecord")
    after, _ = chart(current)
    validator.assertValid(source)
    validator.assertValid(after.getroottree())
    # CARLOS owns the new vendor identity. Both installed fixtures use America/Toronto.
    # This appointment has an unambiguous local start and the input has no UTC offset.
    if after.findtext("{cds}Demographics/{cds}UniqueVendorIdSequence") != f"C{target_patient}":
        raise RuntimeError("IMPORTED_PATIENT_IDENTITY")
    booking = before.find("{cds}Appointments")
    day = booking.findtext("{cds}AppointmentDate/{cds_dt}FullDate")
    clock = booking.findtext("{cds}AppointmentTime")
    local = datetime.fromisoformat(day + "T" + clock).replace(tzinfo=ZoneInfo("America/Toronto"))
    if after.findtext("{cds}Appointments/{cds}AppointmentTime") != local.isoformat().split("T")[1]:
        raise RuntimeError("IMPORTED_APPOINTMENT_TIME")
    # Import-unit keys determine the order of these two independent reports. Prove
    # both complete ordered field lists first, then align the sibling ordinals for
    # the chart comparison. Duplicate occurrences still count separately.
    sent = before.findall("{cds}Reports")
    received = after.findall("{cds}Reports")
    expected = [tuple(fields(report).items()) for report in sent]
    actual = [tuple(fields(report).items()) for report in received]
    if len(sent) != 2 or Counter(expected) != Counter(actual):
        raise RuntimeError("IMPORTED_REPORT_CONTENT")
    print("Report order changed", actual != expected, flush=True)
    if actual != expected:
        after.insert(after.index(received[0]), received[1])
    changes = list(differential(before, after))
    if {path for path, kind in changes if kind == "changed"} != {
        "/{cds}Demographics[1]/{cds}UniqueVendorIdSequence[1]",
        "/{cds}Appointments[1]/{cds}AppointmentTime[1]",
    }:
        raise RuntimeError("IMPORTED_FIELD_CHANGED")
    extra = {"PersonalHistory": 6, "AllergiesAndAdverseReactions": 3, "NewCategory": 10}
    history_fields = 0
    for name in ("Demographics", *CATEGORIES, "NewCategory"):
        tag = "{cds}" + name
        counts = Counter(kind for path, kind in changes if path.startswith("/" + tag + "["))
        left, right = len(before.findall(tag)), len(after.findall(tag))
        print(name, left, right, counts["equal"], counts["changed"],
              counts["legacy_only"], counts["current_only"], flush=True)
        if left != (2 if name == "Reports" else 1) or right != (3 if name == "NewCategory" else left):
            raise RuntimeError("IMPORTED_CATEGORY_COUNT")
        if counts["legacy_only"] or counts["current_only"] != extra.get(name, 0):
            raise RuntimeError("IMPORTED_FIELD_COUNT")
        if name in (*CPP_SECTIONS, "ClinicalNotes"):
            history_fields += counts["equal"]
        if name == "Reports" and counts["equal"] != 9:
            raise RuntimeError("IMPORTED_REPORTS")
    if history_fields != 27 or Counter(kind for _, kind in changes) != {
        "equal": 130, "changed": 2, "current_only": 19,
    }:
        raise RuntimeError("IMPORTED_DIFFERENCES")
    print("Validated decrypted chart, 27 original history fields and 9 original report fields", flush=True)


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


def unpack(war, webapp, reference_sha256=None):
    """Check the local reference against its expected digest before extracting either writer."""
    if not war.is_file() or war.is_symlink():
        raise RuntimeError("LOCAL_WAR_REQUIRED")
    webapp.mkdir(mode=0o755)
    with war.open("rb") as source:
        artifact = hashlib.file_digest(source, "sha256").hexdigest()
        if reference_sha256 is not None and artifact != reference_sha256:
            raise RuntimeError("REFERENCE_WAR_MISMATCH")
        source.seek(0)
        with zipfile.ZipFile(source) as archive:
            for member in archive.infolist():
                target = webapp / member.filename
                if not target.resolve().is_relative_to(webapp) or ".." in target.parts:
                    raise RuntimeError("UNSAFE_WAR_PATH")
                if member.is_dir():
                    target.mkdir(parents=True, exist_ok=True)
                else:
                    target.parent.mkdir(parents=True, exist_ok=True)
                    with archive.open(member) as entry, target.open("xb") as output:
                        shutil.copyfileobj(entry, output)
        source.seek(0)
        if hashlib.file_digest(source, "sha256").hexdigest() != artifact:
            raise RuntimeError("WAR_CHANGED")
    classes = webapp / "WEB-INF/classes/io/github/carlos_emr/carlos/demographic"
    if (classes / "pageUtil/DemographicExportAction42Action.class").is_file() != (reference_sha256 is not None):
        raise RuntimeError("WRONG_WAR_ROLE")
    for path in [webapp, *webapp.rglob("*")]:
        path.chmod(0o755 if path.is_dir() else 0o644)
    return artifact


def compare_province(args, province, directory, reference, current):
    # Tear down the reference stack before starting the candidate. They share the
    # fixture definitions only, never a database, operator session or writable tree.
    def export(webapp, historical):
        with ExitStack() as stack:
            return provision(stack, directory, webapp, province, args.runtime_image,
                             historical=historical, imported=args.imported, active_roster=args.active_roster)

    reference_patient, old = export(reference, True)
    current_patient, new = export(current, False)
    if reference_patient != current_patient:
        raise RuntimeError("FIXTURE_TARGET_CHANGED")
    if args.imported:
        compare_imported(new, target_patient=current_patient)
    else:
        compare(old, new)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--war", type=Path, required=True, help="Local current WAR")
    parser.add_argument("--reference-war", type=Path, required=True, help="Trusted local WAR before legacy removal")
    parser.add_argument("--reference-sha256", required=True, help="Expected SHA-256 of that reference build")
    parser.add_argument("--province", choices=("on", "bc"), help="By default run ON and BC in series")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--imported", action="store_true",
                      help="Import the full synthetic corpus and check the legacy refusal and current re-export")
    mode.add_argument("--active-roster", action="store_true",
                      help="Compare the provider picker and active-only roster with an inactive control")
    parser.add_argument("--runtime-image", required=True,
                        help="Locally built scripts/ci/cds-export-installed-runtime.Dockerfile")
    args = parser.parse_args()
    if not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9_./:@-]*", args.runtime_image):
        parser.error("Expected a Docker image name")
    os.umask(0o077)
    with tempfile.TemporaryDirectory(prefix="cds-compare-") as staging:
        root = Path(staging).resolve()
        reference = root / "reference"
        current = root / "current"
        print("Reference WAR SHA256", unpack(args.reference_war, reference, args.reference_sha256), flush=True)
        print("Current WAR SHA256", unpack(args.war, current), flush=True)
        for province in ((args.province,) if args.province else ("on", "bc")):
            baseline = "source" if args.imported else "old"
            print(province.upper(), f"{baseline}_rows new_rows equal changed {baseline}_only new_only", flush=True)
            directory = root / province
            directory.mkdir()
            compare_province(args, province, directory, reference, current)


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        # Never forward command output, URLs with parameters, XML values or fixture credentials.
        import traceback
        lines = [frame.lineno for frame in traceback.extract_tb(error.__traceback__) if frame.filename == __file__]
        print("CHART_COMPARISON_FAILED", type(error).__name__, lines)
        raise SystemExit(1) from None
