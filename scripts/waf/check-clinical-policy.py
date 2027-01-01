#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""Real nginx/ModSecurity/CRS regression checks for issues #4571--4575, the
add-prevention free text of PR #4742, and the eForm signature data-URI
carrier of issue #3552.

Run from any directory (Python >= 3.10, Node for the shared prose corpus):
  python3 scripts/waf/check-clinical-policy.py
  python3 scripts/waf/check-clinical-policy.py --evidence-dir /tmp/waf-evidence
  python3 scripts/waf/check-clinical-policy.py --check-config
  python3 scripts/waf/check-clinical-policy.py --check-inventory
  python3 scripts/waf/check-clinical-policy.py --self-test

No root, production listener, service command, application, or database is used.
The shipped policy, host CRS and setup are snapshotted into a private temporary
nginx prefix; ONLY filesystem/include paths are relocated. Blocking, scores,
MIME inspection and audit settings are untouched. Two ephemeral IPv4 loopback
ports are used. The nginx port allocation has the usual close/bind race: a
collision fails startup, never connects the tests to an unidentified listener.

Allowed requests must reach the Python fixture upstream with identical method,
raw target and body, then return its exact response and per-request marker.
Denied requests require a correlated signature AND anomaly evaluation; an nginx
404, timeout, unrelated audit entry or application error cannot pass. Phase-4
denials may be 403 or a truncated/disconnected 200 depending on the connector,
but even a truncated response carrying a sensitive fixture signature fails.
This tests policy, not application integration; the real browser/save/storage
assertions belong in Playwright.

Numeric Rx names follow the existing global AFTER-CRS pattern precedent. Route
and method negatives therefore target literal fields; malformed numeric names,
nonprose fields and XSS pin the dynamic-name boundaries. Rx comments use the
rxComment_<n> namespace; legacy comment_<n> remains inspected on Rx and growth
form submissions, where that name is also used.

Exit: 0 all selected checks passed; 1 regression; 2 setup/configuration error;
130 interrupted. --evidence-dir must be absent or empty; it retains snapshots,
source SHA-256s, requests/results, upstream receipts, and nginx/audit logs.
Without it, all runtime artifacts are removed, including after failures.
"""

from __future__ import annotations

import argparse
import base64
import hashlib
import html
import http.client
import io
import json
from pathlib import Path
import random
import re
import shutil
import signal
import socket
import subprocess
import sys
import tempfile
import threading
import time
import unittest
from unittest.mock import patch
from dataclasses import asdict, dataclass
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from types import SimpleNamespace
from urllib.parse import quote, urlencode
import uuid


ROOT = Path(__file__).resolve().parents[2]
LETTER = "/carlos/eform/addEForm"
RX = "/carlos/rx/writeScriptSaveAllDrugs"
RX_NAME = "/carlos/rx/writeScriptSaveCustomName"
TICKLERS = "/carlos/tickler/ListTicklers"
ENCOUNTER = "/carlos/encounter/IncomingEncounter"
VITALS = "/carlos/encounter/Measurements"
FORWARD = "/carlos/casemgmt/ViewForward"
CHARTSPACE = "/carlos/encounter/chartspace"
ENTRY = "/carlos/CaseManagementEntry"
SETUP = "/carlos/CaseManagementEntrySetUpMainEncounter"
PREVENTION = "/carlos/prevention/AddPrevention"
PREGNANCY = "/carlos/Pregnancy"
PREGNANCY_CREATE = "/carlos/PregnancyCreate"
ERROR_LOG = "/carlos/eform/logEformError"
DHDR_DECISION = "/carlos/dhdr/consentDecision"
# Reasons a clinician gives for continuing past (or declining) a patient's consent directive in
# DHDR (#3983). Six of these fourteen were refused before rule 1187.
DHDR_REASONS = (
    "Patient unconscious in emergency; unable to obtain consent. Family contacted; select medications reviewed.",
    "Consent given verbally; find details in the encounter note from today.",
    "Patient consented verbally at today's visit.",
    "Express consent from patient to view all medications for med reconciliation.",
    "Substitute decision-maker (daughter) gave consent by phone at 14:30.",
    "Emergency: suspected overdose, patient unable to communicate.",
    "Patient asked me to review their pharmacy fills; consent documented in chart.",
    "Reconciling meds before surgery -- consent on file, see form 2026-12-08.",
    "Patient declined; will ask again at next appointment.",
    "Refused: patient wishes to keep the directive in place.",
    "Consent obtained; drop-in visit, prior records unavailable (select all & review).",
    "Pt consented. Need full list of opioids dispensed in the last 12 months.",
    "Consent given for this visit only; update the record afterwards.",
    "Consent per patient: \"yes, look at everything\" -- witnessed by RN.",
)
# What a browser hands window.onerror for a broken eForm script, plus the two fixed reports CARLOS
# itself sends. The first was answered 403 on a packaged install (932130 reads jQuery's "$(...)"
# callee abbreviation as shell command substitution); the rest are the message shapes Chromium,
# Firefox and Safari produce for the errors legacy eForms commonly throw.
ERROR_MESSAGES = (
    "Uncaught TypeError: $(...).error is not a function",
    "Uncaught TypeError: $(...).datepicker is not a function",
    "Uncaught TypeError: jQuery(...).dialog is not a function",
    "TypeError: $(...).tooltip is not a function",
    "TypeError: $(\"#Letter\").error is not a function. (In '$(\"#Letter\").error(function(){})', "
    "'$(\"#Letter\").error' is undefined)",
    "Uncaught TypeError: Cannot read properties of null (reading 'value')",
    "Uncaught TypeError: Cannot set properties of null (setting 'innerHTML')",
    "TypeError: can't access property \"value\", document.getElementById(...) is null",
    "TypeError: document.getElementById(...).parentNode is null",
    "Uncaught ReferenceError: $ is not defined",
    "Uncaught SyntaxError: Unexpected token '<'",
    "Uncaught SyntaxError: Unexpected token 'o', \"[object Object]\" is not valid JSON",
    "Uncaught SyntaxError: Failed to execute 'querySelector' on 'Document': 'input[name=1]' is not a valid selector.",
    "Uncaught Error: Syntax error, unrecognized expression: input[name=subject]:checked,select[name=x]",
    "Uncaught SecurityError: Failed to read a named property 'document' from 'Window': Blocked a frame "
    "with origin \"https://127.0.0.1\" from accessing a cross-origin frame.",
    "Uncaught Error: Failed to execute 'write' on 'Document': It isn't possible to write into a document "
    "from an asynchronously-loaded external script unless it is explicitly opened.",
    "Uncaught Error: cannot call methods on dialog prior to initialization; attempted to call method 'open'",
    "Uncaught TypeError: e.target.value.replace(...).toUpperCase is not a function",
    "Uncaught SyntaxError: missing ) after argument list",
    "Script error.",
    "RTL editor never left loading state; save blocked",
    "lab decision-support stub invoked (not deployed): autoLabReqPop",
)
RFI = "http://10.0.0.5/pacs/study"
TRAVERSAL = "../../private/record"
XSS = "<script>alert(1)</script>"
# Prose lines CRS 921110 reads as a smuggled request line: a method word ("get", "post",
# "head", "copy"...), one token and a line break. Each was answered 403 by 921110 alone
# on the raw body of a chart note, a tickler, a consultation, a message, the Rx PDF and
# an encounter form before exclusion 1099.
SMUGGLING_SHAPES = (
    ("get-line", "Plan: get CBC\nfollow up 2 wks"),
    ("post-line", "Wound clean, day 3 post op\nSutures out Friday"),
    ("head-line", "Fall last week. Order head CT\nReturn if worse"),
    ("copy-line", "Letter dictated, copy sent\nto family doctor"),
)
# Routes of exclusion 1099 that carry an eForm's own author-named fields and no exempt prose
# argument: the Rourke Baby Record 2014 growth-graph buttons post the whole form there, the same
# fields the save (eform/addEForm) posts. Every argument stays fully inspected, 921110 included;
# only a match that spans two fields of the raw body is skipped, as on the save.
SAME_FORM_ROUTES = ("eform/efmPrintPDF", "eform/efmPrintPDF.do")
# The Save of all cards of a prescription is listed for the same reason. Its numbered fields are
# exempt by name in the AFTER-CRS file, but not from the protocol rules.
RX_SAVE_ROUTES = ("rx/writeScriptSaveAllDrugs", "carlosrx/writeScriptSaveAllDrugs")
# Ordinary text that the 2026.08.0 second-pass sweep found refused on fields with no
# exclusion: a line, or a clause after ";" or "&", beginning with an everyday word CRS also
# knows as a command (932110/932115), and a value beginning with a lower-case "head" or
# "echo" (932150). Prescription lines are what the Rx PDF and fax post, one drug a line.
SECOND_PASS_SHAPES = (
    ("call-line", "Pt needs refill of ramipril.\nCall pharmacy to confirm dose."),
    ("start-line", "BP 150/95 today.\nStart ramipril 2.5 mg daily; recheck in 2 wks."),
    ("more-line", "Seen in ER last night.\nMore results pending; will forward when final."),
    ("sleep-line", "Melatonin 3 mg at bedtime.\nSleep hygiene reviewed."),
    ("replace-line", "Old script cancelled.\nReplace with 10 mg tablets."),
    ("date-line", "Dispense 30 tablets.\nDate of last fill unknown."),
    ("type-clause", "PMHx: HTN; Type 2 DM; sleep apnea on CPAP."),
    ("find-clause", "Reviewed labs with the patient; find attached the CBC and lytes."),
    ("print-clause", "Copy for chart & Print a second for the patient."),
    ("head-value", "head CT"),
    ("echo-value", "echo report"),
)
# A 2048-bit signature's worth of random Base64 that libinjection reads as SQL (942100): the one such
# value among some 800,000 tried for issue #6976, kept verbatim because it is too rare to find by number.
LAB_UPLOAD_SQLI = ("OHZGuBkzXXt3G25/K4ELqWxPdLFIZsrvecU0IG7kD95J/+3GO+MgJnQHhji6ki+SNPr2L05Wgb3270c7nSL61YwiAAtny0CmJI3E"
                   "r//PLszAf5doE9j47JrW/zbdrrTcsxhYx8Iy7HN59pJSSeOiIlUMNZ/NG2yYyMWJcq2oFcxBByUSzJrh8xFyP+3rdAoql9B/ntH2"
                   "+kFlrt2h9MWz10a0QFpH5yxqJ/GpBXAxZGRXsqPZERBNukWL4NoIM7PQeOq2DqHEBHATtaJKvUY/vdBnqyY5mU0XV8Ip4F1RtM3L"
                   "j9p+lOrYvjBJJNkmVLtNMpZ0ZM0lPScra9oo732iAw==")
HEADER = "X-Waf-Harness-Id"
MARKER = "X-Waf-Harness-Upstream"
EVALUATION = {"949110", "949111", "959100", "980130"}
OUTBOUND_SENTINELS = {
    "clinical": (b"<?",),
    "sql": (b"You have an error in your SQL syntax", b"MySQL server version"),
    "java": (b"javax.servlet", b"java.lang.NullPointerException"),
    "webserver": (b"Server Error in '/' Application", b"An Error Has Occurred"),
}


@dataclass(frozen=True)
class Case:
    name: str
    issue: int
    method: str
    target: str
    body: str = ""
    expect: str = "allow"
    signatures: tuple[str, ...] = ()
    response: str = "ok"
    mime: str = "application/json"
    text: str = ""
    response_status: int = 200
    response_budget_seconds: float | None = None
    headers: tuple[tuple[str, str], ...] = ()
    forbidden_rules: tuple[str, ...] = ()
    request_content_type: str = "application/x-www-form-urlencoded"
    # Text of the request that the audit log must not hold, whatever the answer. Unique per case.
    withheld: tuple[str, ...] = ()
    # The audit log must hold a record of the request, so that an empty log cannot pass for a clean one.
    recorded: bool = False


def request_case(name, issue, route, field, value, method="POST", extra=(), **kw):
    pairs = [*extra, (field, value)]
    encoded = urlencode(pairs)
    if method == "GET":
        return Case(name, issue, method, route + ("&" if "?" in route else "?") + encoded, **kw)
    return Case(name, issue, method, route, encoded, **kw)


def load_corpus(node, root):
    source = root / "scripts/lib/clinical-prose-corpus.js"
    # Operator-selected local Node/corpus paths; fixed script and argv, no shell or fixture HTTP input.
    result = subprocess.run(  # nosemgrep: python.lang.security.audit.dangerous-subprocess-use-audit
        [node, "-e", "process.stdout.write(JSON.stringify(require(process.argv[1]).PROSE_CORPUS))", str(source)],
        capture_output=True, text=True, timeout=10, check=True, shell=False,
    )
    phrases = json.loads(result.stdout)
    if not phrases or not all(isinstance(p.get("text"), str) for p in phrases):
        raise ValueError("shared PROSE_CORPUS has no valid phrases")
    ordered = [p for p in phrases if p.get("leading")] + [p for p in phrases if not p.get("leading")]
    corpus = "\n".join(p["text"] for p in ordered)
    if not corpus.startswith("http://10.0.0.5/") or "../" not in corpus or "<?" not in corpus:
        raise ValueError("shared corpus no longer exercises the three issue payload shapes")
    return phrases, corpus


def signature_png(size=96 * 1024):
    """A signature-sized PNG data URI: the PNG file signature, then deterministic noise.

    Real canvas output is compressed image data, so its Base64 is about as random as this.
    """
    noise = bytearray()
    counter = 0
    while len(noise) < size:
        noise += hashlib.sha256(b"carlos-3552-signature-%d" % counter).digest()
        counter += 1
    image = b"\x89PNG\r\n\x1a\n" + bytes(noise[:size])
    return "data:image/png;base64," + base64.b64encode(image).decode("ascii")


def dhdr_reply_cases():
    """The DHDR reply exclusions' cases, kept apart from build_cases (#3983)."""
    cases = []
    # Exclusions 1300-1303 and 1081-1083 (#3983): DHDR replies repeat DHDR, Context Management
    # and gateway messages, which may read like a Java, SQL or web-server error. On its own route,
    # method, status 200 and MIME type each such reply passes; the wrong route, method, status or
    # MIME type is still cut off, and the PHP detector still applies on the route itself.
    for name, route, method, mime, wrong_mime in (
        ("search", "/carlos/dhdr/search", "POST", "application/json", "text/html"),
        ("decision", DHDR_DECISION, "POST", "application/json", "text/html"),
        ("context", "/carlos/dhdr/consentContext", "POST", "application/json", "text/html"),
        ("outcome", "/carlos/dhdr/viewletOutcome", "POST", "application/json", "text/html"),
        ("transaction-log", "/carlos/admin/dhdr/transactionLog", "GET", "text/html", "application/json"),
        ("report-get", "/carlos/admin/dhdr/consentReport", "GET", "text/html", "application/json"),
        ("report-post", "/carlos/admin/dhdr/consentReport", "POST", "text/html", "application/json"),
    ):
        for leak in ("sql", "java", "webserver"):
            cases.append(Case(f"dhdr-{name}-{leak}-message", 3983, method, route, response=leak, mime=mime))
            cases.append(Case(f"dhdr-{name}-{leak}-message-charset", 3983, method, route, response=leak,
                              mime=mime + ";charset=UTF-8"))
        blocked = {"expect": "outbound", "signatures": ("952100", "952110"), "response": "java"}
        for suffix in ("Evil", "/child"):
            cases.append(Case(f"dhdr-{name}-wrong-route-{suffix.replace('/', '-')}", 3983, method, route + suffix,
                              mime=mime, **blocked))
        for wrong_method in ("GET", "POST", "PUT"):
            if wrong_method != method and not (name == "report-get" and wrong_method == "POST") \
                    and not (name == "report-post" and wrong_method == "GET"):
                cases.append(Case(f"dhdr-{name}-wrong-method-{wrong_method}", 3983, wrong_method, route,
                                  mime=mime, **blocked))
        cases.append(Case(f"dhdr-{name}-wrong-mime", 3983, method, route, mime=wrong_mime, **blocked))
        for status in (201, 500):
            cases.append(Case(f"dhdr-{name}-wrong-status-{status}", 3983, method, route, mime=mime,
                              response_status=status, **blocked))
        cases.append(Case(f"dhdr-{name}-sql-wrong-route", 3983, method, route + "Evil", mime=mime,
                          expect="outbound", signatures=("951230",), response="sql"))
        cases.append(Case(f"dhdr-{name}-webserver-wrong-route", 3983, method, route + "Evil", mime=mime,
                          expect="outbound", signatures=("954120", "954130"), response="webserver"))
        cases.append(Case(f"dhdr-{name}-php-still-inspected", 3983, method, route, mime=mime, expect="outbound",
                          signatures=("953120",), response="clinical", text="Wound <?> follow up."))
    return cases


def dhdr_reason_cases(variants, inbound):
    """The DHDR consent override reason exclusion's cases, kept apart from build_cases (#3983)."""
    cases = []
    # Exclusion 1187 (#3983): the DHDR consent override reason. Only ARGS:reason, only on POST to
    # dhdr/consentDecision, only the six prose families; the other arguments, route, methods and
    # the XSS family stay inspected.
    decision = (("demographicNo", "123"), ("overrideRef", "7"), ("searchRef", "search-1"), ("decision", "CONTINUE"))
    for i, reason in enumerate(DHDR_REASONS):
        cases.append(request_case(f"dhdr-reason-{i + 1}", 3983, DHDR_DECISION, "reason", reason, extra=decision))
    for variant, value in variants:
        cases.append(request_case(f"dhdr-reason-{variant}", 3983, DHDR_DECISION, "reason", value, extra=decision))
    cases.append(request_case("dhdr-reason-route-Evil", 3983, DHDR_DECISION + "Evil", "reason", RFI,
                              extra=decision, **inbound))
    cases.append(request_case("dhdr-reason-route-child", 3983, DHDR_DECISION + "/child", "reason", RFI,
                              extra=decision, **inbound))
    for wrong_method in ("GET", "PUT"):
        cases.append(request_case(f"dhdr-reason-wrong-{wrong_method}", 3983, DHDR_DECISION, "reason", RFI,
                                  wrong_method, decision, **inbound))
    cases.append(request_case("dhdr-reason-nonprose-searchRef", 3983, DHDR_DECISION, "searchRef", RFI,
                              extra=(("reason", "Routine"),), **inbound))
    cases.append(request_case("dhdr-reason-xss-still-inspected", 3983, DHDR_DECISION, "reason", XSS,
                              extra=decision, expect="inbound", signatures=("941100", "941110")))
    return cases


OLIS_DECISION = "/carlos/olis/consentDecision"


def olis_reply_cases():
    """OntarioMD OLIS v4.4 reply exclusions (1304-1310) mirroring DHDR."""
    cases = []
    for name, route, method, mime, wrong_mime in (
        ("query", "/carlos/olis/query", "POST", "application/json", "text/html"),
        ("decision", OLIS_DECISION, "POST", "application/json", "text/html"),
        ("context", "/carlos/olis/consentContext", "POST", "application/json", "text/html"),
        ("outcome", "/carlos/olis/viewletOutcome", "POST", "application/json", "text/html"),
        ("transaction-log", "/carlos/admin/olis/transactionLog", "GET", "text/html", "application/json"),
        ("report-get", "/carlos/admin/olis/consentReport", "GET", "text/html", "application/json"),
        ("report-post", "/carlos/admin/olis/consentReport", "POST", "text/html", "application/json"),
    ):
        for leak in ("sql", "java", "webserver"):
            cases.append(Case(f"olis-{name}-{leak}-message", 7439, method, route, response=leak, mime=mime))
            cases.append(Case(f"olis-{name}-{leak}-message-charset", 7439, method, route, response=leak,
                              mime=mime + ";charset=UTF-8"))
        blocked = {"expect": "outbound", "signatures": ("952100", "952110"), "response": "java"}
        for suffix in ("Evil", "/child"):
            cases.append(Case(f"olis-{name}-wrong-route-{suffix.replace('/', '-')}", 7439, method, route + suffix,
                              mime=mime, **blocked))
        for wrong_method in ("GET", "POST", "PUT"):
            if wrong_method != method and not (name == "report-get" and wrong_method == "POST") \
                    and not (name == "report-post" and wrong_method == "GET"):
                cases.append(Case(f"olis-{name}-wrong-method-{wrong_method}", 7439, wrong_method, route,
                                  mime=mime, **blocked))
        cases.append(Case(f"olis-{name}-wrong-mime", 7439, method, route, mime=wrong_mime, **blocked))
        for status in (201, 500):
            cases.append(Case(f"olis-{name}-wrong-status-{status}", 7439, method, route, mime=mime,
                              response_status=status, **blocked))
        cases.append(Case(f"olis-{name}-sql-wrong-route", 7439, method, route + "Evil", mime=mime,
                          expect="outbound", signatures=("951230",), response="sql"))
        cases.append(Case(f"olis-{name}-webserver-wrong-route", 7439, method, route + "Evil", mime=mime,
                          expect="outbound", signatures=("954120", "954130"), response="webserver"))
        cases.append(Case(f"olis-{name}-php-still-inspected", 7439, method, route, mime=mime, expect="outbound",
                          signatures=("953120",), response="clinical", text="Wound <?> follow up."))
    return cases


def olis_reason_cases(variants, inbound):
    """The OLIS consent reason exclusions (1184, 1185, 1188) mirroring DHDR.

    The page sends the reason to three addresses: Refuse and Cancel to consentDecision, Continue to
    consentContext (FHIR), and to the search itself, which repeats it from then on (HL7 and FHIR).
    """
    cases = []
    patient = ("demographicNo", "123")
    for name, route, field, others in (
        ("olis-reason", OLIS_DECISION, "reason",
         (patient, ("decision", "REFUSE"), ("consentBasis", "PATIENT_EXPRESS"))),
        ("olis-context-reason", "/carlos/olis/consentContext", "reason",
         (patient, ("blockType", "TEST_REQUEST_320"), ("consentBasis", "PATIENT_EXPRESS"),
          ("transactionLogId", "7"))),
        ("olis-query-reason", "/carlos/olis/query", "consentReason",
         (patient, ("transport", "HL7_SOAP"), ("dateAxis", "specimen.collected"), ("startDate", "2026-01-01"),
          ("consentOverride", "true"), ("consentBasis", "PATIENT_EXPRESS"))),
    ):
        for i, reason in enumerate(DHDR_REASONS):
            cases.append(request_case(f"{name}-{i + 1}", 7439, route, field, reason, extra=others))
        for variant, value in variants:
            cases.append(request_case(f"{name}-{variant}", 7439, route, field, value, extra=others))
        cases.append(request_case(f"{name}-route-Evil", 7439, route + "Evil", field, RFI, extra=others, **inbound))
        cases.append(request_case(f"{name}-route-child", 7439, route + "/child", field, RFI, extra=others, **inbound))
        for wrong_method in ("GET", "PUT"):
            cases.append(request_case(f"{name}-wrong-{wrong_method}", 7439, route, field, RFI,
                                      wrong_method, others, **inbound))
        other = others[1][0]
        cases.append(request_case(f"{name}-nonprose-{other}", 7439, route, other, RFI,
                                  extra=((field, "Routine"),), **inbound))
        cases.append(request_case(f"{name}-xss-still-inspected", 7439, route, field, XSS,
                                  extra=others, expect="inbound", signatures=("941100", "941110")))
    return cases


EREFERRAL_MESSAGE = "/carlos/ereferral/sendMessage"
# What a clinician writes to the other side of a referral: five of these were refused before rule 1186.
EREFERRAL_MESSAGES = (
    "Results are ready; find attached the CBC and lytes.",
    "Echo attached; find enclosed ECG from last month.",
    "Patient moved to Ottawa; who should take over the referral?",
    "Thank you for seeing her. Please select one of the two dates and order the MRI.",
    "Seen today.\nMore results pending; will forward when final.",
    "Wound clean, day 3 post op\nSutures out Friday",
)


def ereferral_message_cases(variants, inbound):
    """The message box of the eReferral page, exempted by 1186."""
    cases = []
    referral = (("serviceRequestId", "fake-request-1"),)
    for i, message in enumerate(EREFERRAL_MESSAGES):
        # A browser sends the line breaks of a text box as CR LF.
        cases.append(request_case(f"ereferral-message-{i + 1}", 7483, EREFERRAL_MESSAGE, "messageText",
                                  message.replace("\n", "\r\n"), extra=referral))
    for variant, value in variants:
        cases.append(request_case(f"ereferral-message-{variant}", 7483, EREFERRAL_MESSAGE, "messageText", value,
                                  extra=referral))
    for suffix in ("Evil", "/child"):
        cases.append(request_case(f"ereferral-message-route-{suffix.strip('/')}", 7483, EREFERRAL_MESSAGE + suffix,
                                  "messageText", RFI, extra=referral, **inbound))
    for wrong_method in ("GET", "PUT"):
        cases.append(request_case(f"ereferral-message-wrong-{wrong_method}", 7483, EREFERRAL_MESSAGE, "messageText",
                                  RFI, wrong_method, referral, **inbound))
    cases.append(request_case("ereferral-message-nonprose-serviceRequestId", 7483, EREFERRAL_MESSAGE,
                              "serviceRequestId", RFI, extra=(("messageText", "Routine"),), **inbound))
    cases.append(request_case("ereferral-message-xss-still-inspected", 7483, EREFERRAL_MESSAGE, "messageText", XSS,
                              extra=referral, expect="inbound", signatures=("941100", "941110")))
    return cases


PLANNER_LISTS = (
    # address that stores the list, list of the package with which its editor opens
    ("/carlos/decision/antenatal/SaveAntenatalChecklistConfig", "antenatal/desantenatalplannerchecklist_99_12.xml"),
    ("/carlos/decision/antenatal/SaveAntenatalRiskConfig", "antenatal/desantenatalplannerrisks_99_12.xml"),
    ("/carlos/decision/annualreview/SaveAnnualReviewChecklist", "annualreview/desannualreviewplannerriskchecklist.xml"),
    ("/carlos/decision/annualreview/SaveAnnualReviewRisk", "annualreview/desannualreviewplannerrisk.xml"),
)


def planner_list_cases(repo, inbound):
    """The XML of the lists of the pregnancy and the annual review planner, exempted by 1343."""
    cases = []
    markup = {"expect": "inbound", "signatures": ("941100",)}
    for route, name in PLANNER_LISTS:
        # A browser sends the line breaks of a text box as CR LF.
        text = (repo / "src/main/webapp/decision" / name).read_text(encoding="utf-8")
        document = "\r\n".join(text.splitlines())
        case = f"planner-list-{route.rsplit('/', 1)[-1]}"
        cases.append(request_case(f"{case}-packaged", 7678, route, "checklist", document))
        cases.append(request_case(f"{case}-route", 7678, route + "Evil", "checklist", document, **markup))
        cases.append(request_case(f"{case}-other-field", 7678, route, "comment", document, **markup))
        cases.append(request_case(f"{case}-script-still-inspected", 7678, route, "checklist", document + XSS,
                                  expect="inbound", signatures=("941110",)))
        cases.append(request_case(f"{case}-address-still-inspected", 7678, route, "checklist", RFI, **inbound))
    route, name = PLANNER_LISTS[-1]
    risks = (repo / "src/main/webapp/decision" / name).read_text(encoding="utf-8")
    cases.append(request_case("planner-list-wrong-GET", 7678, route, "checklist", risks, "GET", **markup))
    return cases


CREDENTIAL_FORMS = (
    # name, route, the exempt fields of rules 1320 and 1321, a field of the same form that stays inspected
    ("olis", "/carlos/admin/olis/settings/save", ("truststorePem", "mtlsKeystoreBase64", "wssKeystoreBase64"),
     ("mtlsPassword", "wssPassword", "customClientSecret"), "soapEndpointUrl"),
    ("hrm", "/carlos/admin/SaveHrmConfig", ("sshPrivateKeyPem",), ("sshPassphrase",), "sftpHost"),
)
# Seeds whose random text the CRS reads as an attack; the rule that did it without the exemption.
CREDENTIAL_KEY_SEEDS = ((11, "921110"), (60, "932110"), (208, "932100"), (617, "932105"), (623, "932115"),
                        (272, "932140"), (1198, "941120"))
# Random 24-character passwords, chosen the same way.
CREDENTIAL_PASSWORDS = (
    ("OI,(LKeM9&fDhx|EH,U$$pJ^", "942100"), ("wYY2.lAb{fi,%C~q?{4SLwk]", "932100"),
    ("&97UUat7j7I|rM,BH:@Ud..q", "932115"), ("W5?3p4OjoT>(o~pYN|.)oBm1", "932130"),
    ("Y|UFFy~o#VE<?-K2O@pmcP?=", "933100"), ("_^)qsZ?KT]zOK-->V8F)nk$j", "941180"),
)

PASSWORD_FORMS = (
    # name, route, the exempt fields of rules 1322 to 1339 and 1344, a field of the same request that stays inspected
    ("oneid", "/carlos/admin/oneId/settingsSaveDraft", ("signingKeystorePassword", "decryptionKeystorePassword", "gatewayClientSecret", "gatewayMtlsKeystorePassword"), "issuer"),
    ("ereferral", "/carlos/admin/ereferral/saveSettings", ("partnerCredential",), "otnhubLaunchUrl"),
    ("smart", "/carlos/admin/smart/saveClient", ("clientSecret",), "displayName"),
    ("fax", "/carlos/admin/ConfigureFax", ("faxPassword",), "senderEmail"),
    ("fax-test", "/carlos/admin/TestFaxConnection", ("faxPassword",), "senderEmail"),
    ("login", "/carlos/login", ("password",), "username"),
    ("forced-reset", "/carlos/forcepasswordresetSubmit", ("oldPassword", "newPassword", "confirmPassword"), "username"),
    ("change-password", "/carlos/provider/ViewProviderUpdatePassword", ("oldpassword", "mypassword", "confirmpassword"), "comment"),
    ("add-login", "/carlos/admin/SecurityAddSecurity", ("password", "conPassword"), "user_name"),
    ("edit-login", "/carlos/admin/SecurityUpdate", ("password", "conPassword"), "user_name"),
    ("oneid-challenge", "/carlos/oneId/directChallenge", ("localPassword", "newPassword", "confirmNewPassword"), "comment"),
    ("oneid-link", "/carlos/oneId/linkStart", ("localPassword",), "comment"),
    ("oneid-unlink", "/carlos/oneId/unlink", ("localPassword",), "comment"),
    ("app-sign-in", "/carlos/ws/oauth/authorize", ("localPassword",), "comment"),
    ("teleplan-account", "/carlos/billing/CA/BC/ManageTeleplanSetUserNameAndPassword", ("pass",), "user"),
    ("teleplan-password", "/carlos/billing/CA/BC/ManageTeleplanSetPassword", ("newpass",), "pass"),
    ("teleplan-change-password", "/carlos/billing/CA/BC/ManageTeleplanChangePassword", ("newpass", "confpass"), "pass"),
    ("mcedt", "/carlos/mcedt/kaichpassChangePassword", ("password", "conPassword"), "comment"),
    ("ontariomd", "/carlos/saveOntarioMDId", ("dateProperty2.value",), "dateProperty.value"),
    ("email", "/carlos/email/SendEmail", ("emailPDFPassword",), "senderAccountId"),
)
# No text of a password may refuse it or reach the audit log, so these fields are exempt from every family.
PASSWORD_TEXTS = CREDENTIAL_PASSWORDS + (("FAKE/../../etc/passwd", "930100"), ("http://127.0.0.1/FAKE?", "931100"))


def credential_text(seed, size=2350):
    """Random bytes as the Base64 lines of a key or certificate file, ended as a browser sends them."""
    encoded = base64.b64encode(random.Random(seed).randbytes(size)).decode("ascii")
    return "\r\n".join(encoded[i:i + 64] for i in range(0, len(encoded), 64)) + "\r\n"


def credential_cases():
    """Keys, certificates and passwords of the OLIS and HRM settings pages (1320, 1321).

    They are random, so one in a hundred looks like an attack to the CRS, and that one is refused
    every time. None of them, and no matched part of one, may reach the audit log.
    """
    cases = []
    for form, route, key_fields, password_fields, other in CREDENTIAL_FORMS:
        values = [(field, f"{seed}", credential_text(seed), rule)
                  for field in key_fields for seed, rule in CREDENTIAL_KEY_SEEDS]
        values += [(field, f"password-{i + 1}", value, rule)
                   for field in password_fields for i, (value, rule) in enumerate(CREDENTIAL_PASSWORDS)]
        settings = (("enabled", "true"), ("pollIntervalMinutes", "60"))
        for field, name, value, rule in values:
            cases.append(request_case(f"credential-{form}-{field}-{name}", 7483, route, field, value, extra=settings))
        # The same texts are refused on any other route and in any other field of the form.
        for field, name, value, rule in values[:len(CREDENTIAL_KEY_SEEDS)]:
            cases.append(request_case(f"credential-{form}-route-Evil-{name}", 7483, route + "Evil", field, value,
                                      extra=settings, expect="inbound", signatures=(rule,)))
        field = password_fields[0]
        for i, (value, rule) in enumerate(CREDENTIAL_PASSWORDS):
            cases.append(request_case(f"credential-{form}-nonsecret-{other}-{i + 1}", 7483, route, other, value,
                                      extra=settings, expect="inbound", signatures=(rule,)))
        for wrong_method in ("GET", "PUT"):
            cases.append(request_case(f"credential-{form}-wrong-{wrong_method}", 7483, route, field,
                                      CREDENTIAL_PASSWORDS[0][0], wrong_method, settings, expect="inbound",
                                      signatures=("942100",)))
        # A rule outside the exempt families can still refuse one of these fields; its message repeats the
        # value, and the audit log must not keep it.
        refused_text = f"FAKEsecret{form}"
        cases.append(request_case(f"credential-{form}-refused-not-logged", 7483, route, field, refused_text + "/../../etc/passwd",
                                  extra=settings, expect="inbound", signatures=("930100", "930110", "930120"),
                                  withheld=(refused_text,), recorded=True))
    return cases


def password_cases():
    """Passwords of the sign-in, account and settings pages (1322 to 1339, 1344, and the PDF password of 1124).

    One random password in a hundred looks like an attack to the CRS. Its owner could neither set it nor
    sign in with it, and the audit log kept it.
    """
    cases = []
    for form, route, fields, other in PASSWORD_FORMS:
        for i, (value, rule) in enumerate(PASSWORD_TEXTS):
            for field in fields:
                cases.append(request_case(f"password-{form}-{field}-{i + 1}", 7483, route, field, value))
        value, rule = PASSWORD_TEXTS[0]
        for name, where, field, method in (("route-Evil", route + "Evil", fields[0], "POST"), (f"nonsecret-{other}", route, other, "POST"),
                                           ("wrong-GET", route, fields[0], "GET"), ("wrong-PUT", route, fields[0], "PUT")):
            cases.append(request_case(f"password-{form}-{name}", 7483, where, field, value, method,
                                      expect="inbound", signatures=(rule,)))
    return cases


def unlogged_cases():
    """Requests of a connected app and of a ONE ID sign-in, which the audit log must not hold.

    Their address carries a health card number, a birth date or a sign-in code, their Authorization
    header a token, and the JSON audit format writes the address whatever audit parts a rule removes.
    """
    cases = []

    def unlogged(name, target, withheld_texts, status=401, bearer=True, headers=(), **kw):
        kw.setdefault("method", "GET")
        authorization = (("Authorization", f"Bearer FAKE{name}Bearer"),) if bearer else ()
        cases.append(Case(f"unlogged-{name}", 7483, target=target, response_status=status,
                          headers=(*authorization, *headers),
                          withheld=(*withheld_texts, *((f"FAKE{name}Bearer",) if bearer else ())), **kw))

    def patient(name):
        return (f"/carlos/fhir/r4/Patient?identifier=urn:x%7CFAKEhcn{name}&family=FAKEfamily{name}",
                (f"FAKEhcn{name}", f"FAKEfamily{name}"))

    for status in (401, 403, 429, 503):
        unlogged(f"patient{status}", *patient(status), status=status)
    # Every type that FhirR4RestService answers, a message, and an address nothing answers.
    for path in ("Appointment", "Communication", "DocumentReference", "HealthcareService", "Location", "Organization",
                 "Practitioner", "PractitionerRole", "Questionnaire", "QuestionnaireResponse", "ServiceRequest", "Task",
                 "Bundle", "metadata", "Unknown"):
        unlogged(path, f"/carlos/fhir/r4/{path}?_id=FAKE{path}Id", (f"FAKE{path}Id",))
    unlogged("readById", "/carlos/fhir/r4/Location/FAKEreadById", ("FAKEreadById",), status=500)
    unlogged("authorize", "/carlos/fhir/r4/smart/authorize?state=FAKEstateA&launch=FAKElaunchA",
             ("FAKEstateA", "FAKElaunchA"), status=400, bearer=False)
    unlogged("consent", "/carlos/smart/consent?request=FAKEconsentA", ("FAKEconsentA", "FAKEcookieA"), status=400,
             bearer=False, headers=(("Cookie", "JSESSIONID=FAKEcookieA"),))
    unlogged("callback", "/carlos/oneId/callback?code=FAKEcodeA&state=FAKEstateB", ("FAKEcodeA", "FAKEstateB"),
             status=503, bearer=False)
    # Refused by the rule set, and by the header check that runs before the exclusions are read.
    refused = {"expect": "inbound", "signatures": ("941100", "941110")}
    target, withheld_texts = patient("refused")
    unlogged("refused", target + "&given=" + quote(XSS), withheld_texts, **refused)
    unlogged("callbackRefused", "/carlos/oneId/callback", ("FAKEcodeB",), bearer=False, method="POST",
             body=urlencode({"code": "FAKEcodeB" + XSS}), **refused)
    unlogged("logoutToken", "/carlos/oneId/backchannelLogout", ("FAKElogoutToken",), bearer=False, method="POST",
             body=urlencode({"logout_token": "FAKElogoutToken" + XSS}), **refused)
    target, withheld_texts = patient("malformed")
    unlogged("malformed", target, withheld_texts, headers=(("Content-Type", "application/fhir+json;"),), expect="reject400",
             signatures=("10091",))
    # The same answers on other addresses keep their record.
    for name, target in (("page", "/carlos/tickler/ListTicklers"), ("lookalike", "/carlos/oneIdOther/callback"),
                         ("consentlookalike", "/carlos/smart/consentOther")):
        cases.append(Case(f"logged-{name}", 7483, "GET", target, response_status=503, recorded=True,
                          withheld=("FAKEnowhere",)))
    return cases


FHIR_MESSAGE = "/carlos/fhir/r4/$process-message"
FHIR_JSON = "application/fhir+json"


def fhir_version_cases():
    """The version parameter FHIR defines for its media type, exempted by 1311 on /carlos/fhir/r4/."""
    cases = []
    body = json.dumps({"resourceType": "Bundle", "type": "message"})
    for label, parameters in (
        ("plain", "; fhirVersion=4.0"),
        ("quoted", '; fhirVersion="4.0"'),
        ("with-charset", ";charset=UTF-8;fhirVersion=4.0"),
    ):
        cases.append(Case(f"fhir-version-{label}", 7483, "POST", FHIR_MESSAGE, body,
                          request_content_type=FHIR_JSON + parameters))
    # 10091 still checks the form of the header, and 1311 the media type and the address.
    for label, parameters in (("comma-folded", "; fhirVersion=4.0, text/html"), ("no-value", "; fhirVersion")):
        cases.append(Case(f"fhir-version-{label}-rejected", 7483, "POST", FHIR_MESSAGE, body, expect="reject400",
                          signatures=("10091",), request_content_type=FHIR_JSON + parameters))
    cases.append(Case("fhir-version-other-media-type-blocked", 7483, "POST", FHIR_MESSAGE, body, expect="inbound",
                      signatures=("920470",), request_content_type="application/x-fake; fhirVersion=4.0"))
    cases.append(Case("fhir-version-other-route-blocked", 7483, "POST", TICKLERS, body, expect="inbound",
                      signatures=("920470",), request_content_type=FHIR_JSON + "; fhirVersion=4.0"))
    cases.append(Case("fhir-version-body-still-inspected", 7483, "POST", FHIR_MESSAGE,
                      json.dumps({"resourceType": "Bundle", "id": XSS}), expect="inbound",
                      signatures=("941110", "941160"), request_content_type=FHIR_JSON + "; fhirVersion=4.0"))
    return cases


# The fields of a message in which a person writes sentences: the names the AFTER-CRS pattern exempts.
FHIR_PROSE = ("narrative", "section", "reason", "statusReason", "businessStatus", "cancelationReason", "note",
              "reasonCode", "orderDetail", "rationale", "diagnosis", "evidence", "stage", "comment", "description",
              "patientInstruction", "payload", "payload-title", "document-title", "question", "answer", "choice",
              "nested-answer", "reaction-description", "reaction-note", "manifestation", "substance", "dosage",
              "consent-action", "extraDetails", "accessInstructions", "document-label")


def fhir_message(wording="Knee pain for three weeks.", only=None, family="FAKE-Test", attachment=""):
    """A FAKE Ontario eReferral message with the two features the published examples were refused for:
    every resource names its profile (meta.profile), and the appointment carries an XHTML narrative.
    ``wording`` fills every prose field, or, unescaped, the one field ``only`` names."""
    profile = "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-eReferral-profile-"

    def resource(kind, number, **content):
        return {"fullUrl": f"urn:uuid:00000000-0000-4000-8000-{number:012}", "resource": {
            "resourceType": kind, "id": f"fake-{number}", "meta": {"profile": [f"{profile}{kind}|1.0.0"]}, **content}}

    def say(field):
        return wording if only in (None, field) else "Please bring the X-ray."

    def narrative(field):
        text = say(field) if only == field else html.escape(say(field), quote=False)
        return {"status": "generated", "div": (
            '<div xmlns="http://www.w3.org/1999/xhtml"><p><b>status</b>: booked</p>'
            f'<table class="grid"><tr><td>FAKE Clinic</td></tr></table><p>{text}</p></div>')}

    def titled(field, **content):
        return {"contentType": "application/pdf", "title": say(field), **content}

    extension = "http://ehealthontario.ca/fhir/StructureDefinition/fake-"
    return json.dumps({
        "resourceType": "Bundle", "id": "fake-message", "type": "message",
        "meta": {"profile": [f"{profile}Bundle|1.0.0"]}, "timestamp": "2026-12-20T10:00:01-05:00",
        "entry": [
            resource("MessageHeader", 1, source={"endpoint": "https://referrals.example.test/fhir"},
                     eventCoding={"system": "https://ehealthontario.ca/fhir/CodeSystem/message-event-code",
                                  "code": "notify-add-appointment"}, focus=[{"reference": "Appointment/fake-4"}],
                     reason={"text": say("reason")}),
            resource("Patient", 2, name=[{"family": family, "given": ["FAKE-Ann"]}], gender="female",
                     identifier=[{"system": "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-patient-hcn",
                                  "value": "9876543210"}]),
            resource("ServiceRequest", 3, status="active", intent="order", note=[{"text": say("note")}],
                     reasonCode=[{"text": say("reasonCode")}], orderDetail=[{"text": say("orderDetail")}],
                     supportingInfo=[{"reference": "DocumentReference/fake-9", "display": say("document-label")}],
                     extension=[{"url": f"{extension}preference", "extension": [
                         {"url": "Rationale", "valueString": say("rationale")}]}]),
            resource("Appointment", 4, status="booked", comment=say("comment"), description=say("description"),
                     patientInstruction=say("patientInstruction"), text=narrative("narrative"),
                     cancelationReason={"text": say("cancelationReason")}),
            resource("Task", 5, status="rejected", intent="order", statusReason={"text": say("statusReason")},
                     businessStatus={"text": say("businessStatus")}),
            resource("Condition", 6, code={"text": say("diagnosis")}, stage=[{"summary": {"text": say("stage")}}],
                     evidence=[{"code": [{"text": say("evidence")}]}]),
            resource("Communication", 7, status="completed", payload=[
                {"contentString": say("payload")}, {"contentAttachment": titled("payload-title")}]),
            resource("QuestionnaireResponse", 8, status="completed", item=[{
                "linkId": "1", "text": say("question"), "answer": [{"valueString": say("answer"), "item": [
                    {"linkId": "1.1", "answer": [{"valueString": say("nested-answer")}]},
                    {"linkId": "1.2", "answer": [{"valueCoding": {"code": "a", "display": say("choice")}}]}]}]}]),
            resource("DocumentReference", 9, status="current", content=[{
                "attachment": titled("document-title", data=attachment)}]),
            resource("AllergyIntolerance", 10, reaction=[{
                "substance": {"text": say("substance")}, "manifestation": [{"text": say("manifestation")}],
                "description": say("reaction-description"), "note": [{"text": say("reaction-note")}]}]),
            resource("MedicationStatement", 11, status="active", dosage=[{"text": say("dosage")}]),
            resource("Consent", 12, status="active", provision={"action": [{"text": say("consent-action")}]}),
            resource("HealthcareService", 13, extraDetails=say("extraDetails"), extension=[
                {"url": f"{extension}access-instructions", "valueMarkdown": say("accessInstructions")}]),
            resource("Composition", 14, status="final", section=[{"text": narrative("section")}]),
        ]})


def fhir_message_cases(variants, inbound):
    """Standard eReferral messages, admitted by 1315 on POST $process-message only, and the wording in
    them, which the AFTER-CRS file exempts by field name."""
    encoded = FHIR_MESSAGE.replace("$", "%24")
    cases = []
    for name, target, content_type in (
        ("dollar", FHIR_MESSAGE, FHIR_JSON), ("encoded-dollar", encoded, FHIR_JSON),
        ("charset", FHIR_MESSAGE, FHIR_JSON + ";charset=UTF-8"),
        ("version", FHIR_MESSAGE, FHIR_JSON + "; fhirVersion=4.0"),
        ("plain-json", FHIR_MESSAGE, "application/json"),
    ):
        cases.append(Case(f"fhir-message-{name}", 7483, "POST", target, fhir_message(),
                          request_content_type=content_type))

    def message(name, body, target=FHIR_MESSAGE, **options):
        cases.append(Case(f"fhir-message-{name}", 7483, "POST", target, body, request_content_type=FHIR_JSON, **options))

    # What a clinician writes in a referral, a note, an answer or the narrative is accepted.
    for variant, value in variants:
        message(f"wording-{variant}", fhir_message(value))
    for i, reason in enumerate(DHDR_REASONS):
        message(f"wording-sentence-{i + 1}", fhir_message(reason))
    message("wording-request-lines", fhir_message("\n".join(value for _, value in SMUGGLING_SHAPES)))
    # The Base64 of this file reads "+if+...==", which CRS 932140 takes for a Windows IF command.
    pdf = base64.b64encode(b"%PDF-1.4\n" + base64.b64decode("FAKE+if+FAKE") + b"\n").decode("ascii")
    message("pdf-attachment", fhir_message(attachment=pdf))
    message("pdf-attachment-encoded-dollar", fhir_message(attachment=pdf), encoded)
    cases.append(Case("fhir-message-pdf-attachment-other-route-blocked", 7483, "POST", TICKLERS,
                      json.dumps({"data": pdf}), expect="inbound", signatures=("932140",),
                      request_content_type="application/json"))
    # Script is refused in every one of those fields.
    script = {"expect": "inbound", "signatures": ("941110", "941160")}
    for field in FHIR_PROSE:
        message(f"xss-in-{field}-blocked", fhir_message(XSS, field), **script)
    # Attack text in any other value is refused by the rule made for it, on both spellings of the address.
    for name, attack, signatures in (
        ("xss", XSS, ("941110", "941160")),
        ("xss-handler", '<img src="x" onerror="alert(1)">', ("941110", "941120", "941160")),
        ("sqli", "1' OR 1=1--", ("942100",)),
        ("lfi", "../../../../etc/passwd", ("930110",)),
        ("file-name", "/etc/passwd", ("930120",)),
        ("rfi", RFI, ("931100",)),
        ("rce", "; cat /etc/passwd", ("932100", "932160")),
        ("php", "<?php system('id'); ?>", ("933100",)),
    ):
        for route, target in (("dollar", FHIR_MESSAGE), ("encoded-dollar", encoded)):
            message(f"{name}-blocked-{route}", fhir_message(family=attack), target,
                    expect="inbound", signatures=signatures)
    message("rce-in-attachment-blocked", fhir_message(attachment="; cat /etc/passwd"),
            expect="inbound", signatures=("932100", "932160"))
    # The pattern names a field of a message's resource, spelled as FHIR spells it, and no other.
    for name, entry in (
        ("outside-resource", {"note": [{"text": RFI}]}), ("upper-case", {"resource": {"NOTE": [{"text": RFI}]}}),
        ("longer-name", {"resource": {"comments": RFI}}), ("newline", {"resource": {"comment\n": RFI}}),
        ("extension", {"resource": {"extension": [{"valueString": RFI}]}}),
        ("nested", {"resource": {"contained": [{"note": [{"text": RFI}]}]}}),
        ("attachment-url", {"resource": {"content": [{"attachment": {"url": RFI}}]}}),
        ("coded-term", {"resource": {"code": {"coding": [{"display": RFI}]}}}),
    ):
        message(f"other-field-{name}-blocked", json.dumps({"resourceType": "Bundle", "entry": [entry]}), **inbound)
    message("bundle-note-blocked", json.dumps({"resourceType": "Bundle", "note": [{"text": RFI}]}), **inbound)
    name_attack = json.dumps({"resourceType": "Bundle", XSS: "x"})
    cases.append(Case("fhir-message-xss-in-field-name-blocked", 7483, "POST", FHIR_MESSAGE, name_attack,
                      expect="inbound", signatures=("941100", "941110", "941160"), request_content_type=FHIR_JSON))
    for name, method, target in (
        ("wrong-method", "PUT", FHIR_MESSAGE), ("route-suffix", "POST", FHIR_MESSAGE + "Evil"),
        ("child-route", "POST", FHIR_MESSAGE + "/child"), ("other-fhir-route", "POST", "/carlos/fhir/r4/ServiceRequest"),
        ("other-escape", "POST", FHIR_MESSAGE.replace("$", "%25")),
    ):
        cases.append(Case(f"fhir-message-{name}-blocked", 7483, method, target, fhir_message(), expect="inbound",
                          signatures=("930120",), request_content_type=FHIR_JSON))
    return cases


def lab_upload_blob(sample, size=256):
    """Base64 of deterministic noise the size of one 2048-bit RSA block.

    A signed lab upload's ``key`` (the RSA-wrapped AES key) and ``signature`` are ciphertext, so
    their Base64 is as random as this. ``sample`` numbers the value: the lab-upload cases name the
    samples whose text happens to spell a keyword, found by sending the first few thousand through
    the engine (issue #6976).
    """
    noise = bytearray()
    counter = 0
    while len(noise) < size:
        noise += hashlib.sha256(b"carlos-6976-lab-upload-%d-%d" % (sample, counter)).digest()
        counter += 1
    return base64.b64encode(bytes(noise[:size])).decode("ascii")


def lab_upload_body(boundary, signature, key, service="SYNTHETICLAB", ciphertext="c2ludGhldGljLWNpcGhlcnRleHQ"):
    """The multipart body a lab sender posts: service, key, signature, then the encrypted file."""
    def field(name, value):
        return f'--{boundary}\r\nContent-Disposition: form-data; name="{name}"\r\n\r\n{value}\r\n'
    return (field("service", service) + field("key", key) + field("signature", signature)
            + f'--{boundary}\r\nContent-Disposition: form-data; name="importFile"; filename="result.xml"\r\n'
              f"Content-Type: application/octet-stream\r\n\r\n{ciphertext}\r\n--{boundary}--\r\n")


def body_smuggling_targets(repo):
    """Each route of exclusion 1099 with one of its excluded prose arguments.

    The route list is read from the rule itself, so a route added there without a
    prose argument here (or the reverse) stops the run instead of passing untested.
    SAME_FORM_ROUTES and RX_SAVE_ROUTES have no argument that is excluded from 921110;
    they must be listed and are tested on their own.
    """
    before = (repo / "debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf").read_text()
    rule = re.search(r'SecRule REQUEST_URI "@rx \^/carlos/\(\?:([^()"]+)\)\(\?:\[;\?\]\|\$\)" \\\n'
                     r'\s+"id:1099,phase:1,pass,nolog,chain"', before)
    if not rule:
        raise ValueError("exclusion 1099 is missing or changed shape")
    # The rule escapes the dot of an OSCAR 19 ".do" alias.
    routes = [route.replace("\\.", ".") for route in rule[1].split("|")]
    body_only = SAME_FORM_ROUTES + RX_SAVE_ROUTES
    missing = [route for route in body_only if route not in routes]
    if missing:
        raise ValueError(f"exclusion 1099 no longer lists {', '.join(missing)}")
    routes = [route for route in routes if route not in body_only]
    # The routes whose prose argument is selected by another argument, or whose prose
    # names carry a row number, so no route rule names them literally.
    special = {
        "CaseManagementEntry": ("caseNote_note", ()),
        "CaseManagementEntryIssueNoteSave": ("value", ()),
        "CaseManagementEntrySave": ("caseNote_note", ()),
        "CaseManagementEntrySaveBeforeSwitch": ("noteTxt", ()),
        "CaseManagementEntrySaveAndExit": ("caseNote_note", ()),
        "CaseManagementEntrySaveDraft": ("note", ()),
        "CaseManagementEntryDiscardDraft": ("caseNote_note", ()),
        "CaseManagementEntryAddNewIssue": ("caseNote_note", ()),
        "CaseManagementEntryIssueAssign": ("caseNote_note", ()),
        "CaseManagementEntryIssueReplace": ("caseNote_note", ()),
        "CaseManagementEntryChangeDiagnosis": ("caseNote_note", ()),
        "CaseManagementEntryIssueDelete": ("caseNote_note", ()),
        "CaseManagementEntryIssueChange": ("caseNote_note", ()),
        "CaseManagementEntryPrint": ("caseNote_note", ()),
        "CaseManagementEntryTicklerNoteSave": ("value", ()),
        "eform/addEForm": ("Letter", ()),
        "form/SaveForm": ("admissionNotes", (("form_class", "DischargeSummary"),)),
        "form/SaveFormAndClose": ("admissionNotes", (("form_class", "DischargeSummary"),)),
        "form/SaveFormAndPrint": ("comments", (("form_class", "Counseling"),)),
        "form/AutosaveForm": ("admissionNotes", (("form_class", "DischargeSummary"),)),
        "form/createpdf": ("comments", (("form_class", "Invoice"),)),
        "form/formmhassessmentprint": ("a_assComments", (("form_class", "MentalHealth"),)),
        "form/formmhoutcomeprint": ("o_outComments", (("form_class", "MentalHealth"),)),
        "form/formmhreferralprint": ("r_refComments", (("form_class", "MentalHealth"),)),
        "form/RHPrevention": ("pmHisBlClDisordersComment", (("form_class", "RhImmuneGlobulin"),)),
        "encounter/Measurements": ("comments-1", ()),
        "demographic/ContactSaveList": ("contact_1.note", ()),
        "oscarMDS/SaveManualLab": ("test_1.labnotes", ()),
        "waitinglist/WaitingListEntryUpdate": ("waitingListBean[0].note", ()),
        "documentManager/SaveAnnotatedDocument": ("json.annotations.array_0.text", ()),
        "form/nativeSave": ("json.set.note", ()),
        "form/nativeDraft": ("json.set.note", ()),
        "form/nativeReport": ("json.set.note", ()),
        "form/nativeInvoke": ("json.input.note", ()),
    }
    generated = (repo / "debian/assets/modsecurity/REQUEST-901-FORM-PROSE-EXCLUSIONS-BEFORE-CRS.conf").read_text()
    first_argument = {}
    for text in (before, generated):
        for block in text.split("\n\n"):
            route = re.search(r'SecRule REQUEST_URI "@rx \^/carlos/([^"]+?)\(\?:\[;\?\]\|\$\)"', block)
            argument = re.search(r"ctl:ruleRemoveTargetByTag=attack-protocol;ARGS:([A-Za-z0-9_.\-\[\]]+)", block)
            if not route or not argument or '"@streq POST"' not in block:
                continue
            alternation = re.fullmatch(r"([^()]*)\(\?:([^()]+)\)", route[1])
            for path in ([alternation[1] + tail for tail in alternation[2].split("|")] if alternation else [route[1]]):
                first_argument.setdefault(path, (argument[1], ()))
    targets = []
    for route in routes:
        field, extra = special.get(route) or first_argument.get(route, (None, ()))
        if field is None:
            raise ValueError(f"exclusion 1099 lists {route} but no rule exempts a prose argument on it")
        targets.append((route, field, extra))
    return targets


# Forms whose "Print" posts the fields of the save to an address of its own: (address, form_class, a free-text field).
PRINTED_FORMS = (
    ("/carlos/form/createpdf", "BCAR", "pg1_curMedic"),
    ("/carlos/form/createpdf", "BCAR2007", "pg1_allergy"),
    ("/carlos/form/createpdf", "BCAR2012", "pg1_deprPsySpec"),
    ("/carlos/form/createpdf", "BCBirthSumMo2008", "delOtherText"),
    ("/carlos/form/createpdf", "BCBrithSumMo", "delOtherSpec"),
    ("/carlos/form/createpdf", "BCNewBorn", "c_riskFactor"),
    ("/carlos/form/createpdf", "BCNewBorn2008", "Section8SkinText"),
    ("/carlos/form/createpdf", "Invoice", "comments"),
    ("/carlos/form/createpdf", "PositionHazard", "AdditionalNotes"),
    ("/carlos/form/formmhassessmentprint", "MentalHealth", "a_assComments"),
    ("/carlos/form/formmhoutcomeprint", "MentalHealth", "o_outComments"),
    ("/carlos/form/formmhreferralprint", "MentalHealth", "r_refComments"),
)


def print_cases(variants, corpus):
    """A text that a user can save can be printed too, and nothing else gets past the check on the way."""
    cases = []
    xss = {"expect": "inbound", "signatures": ("941100", "941110")}
    refused = {"expect": "inbound", "signatures": ("931100",)}
    for route, form_class, field in PRINTED_FORMS:
        name = f"form-print-{route.rsplit('/', 1)[1]}-{form_class}"
        identity = (("form_class", form_class), ("submit", "print"))
        cases.append(request_case(f"{name}-saved", 5400, "/carlos/form/SaveForm", field, corpus, extra=identity))
        for variant, value in variants:
            cases.append(request_case(f"{name}-{variant}", 5400, route, field, value, extra=identity))
        for label, target, argument, method, extra in (
            ("wrong-route", route + "Evil", field, "POST", identity),
            ("wrong-form", route, field, "POST", (("form_class", "Other"),)),
            ("no-form", route, field, "POST", ()),
            ("two-forms", route, field, "POST", (("form_class", "Other"), *identity)),
            ("wrong-method", route, field, "GET", identity),
            ("other-field", route, "demographic_no", "POST", identity),
        ):
            cases.append(request_case(f"{name}-{label}", 5400, target, argument, RFI, method, extra=extra, **refused))
        cases.append(request_case(f"{name}-xss", 5400, route, field, XSS, extra=identity, **xss))
    # Nine forms share one address: each only with its own fields.
    cases.append(request_case("form-print-field-of-another-form", 5400, "/carlos/form/createpdf", "pg1_curMedic",
                              RFI, extra=(("form_class", "Invoice"),), **refused))
    # Each page of the mental health form prints at its own address: the texts of another page have no business there.
    cases.append(request_case("form-print-field-of-another-page", 5400, "/carlos/form/formmhoutcomeprint", "r_refComments",
                              RFI, extra=(("form_class", "MentalHealth"),), **refused))
    # A lab report and a document keep the comment in the form that "Print" and the macros post.
    for name, route in (("print", "/carlos/lab/CA/ALL/PrintPDF"), ("macro", "/carlos/oscarMDS/RunMacro?name=FAKE")):
        identity = (("segmentID", "12"), ("labType", "HL7"))
        for variant, value in variants:
            cases.append(request_case(f"report-{name}-{variant}", 5400, route, "comment", value, extra=identity))
        cases.append(request_case(f"report-{name}-wrong-route", 5400, route.split("?")[0] + "Evil", "comment", RFI, **refused))
        cases.append(request_case(f"report-{name}-wrong-method", 5400, route, "comment", RFI, "GET", **refused))
        cases.append(request_case(f"report-{name}-other-field", 5400, route, "segmentID", RFI, **refused))
        cases.append(request_case(f"report-{name}-xss", 5400, route, "comment", XSS, extra=identity, **xss))
    return cases


def build_cases(phrases, corpus, repo=ROOT):
    cases = []
    variants = [("full", corpus)] + [(f"phrase-{i + 1}", p["text"]) for i, p in enumerate(phrases)]
    for route, fields in (
        ("/carlos/formBPMHSave", ("form.note", "bpmhReportedMedication", "bpmhReportedUse", "bpmhInstruction")),
        ("/carlos/formBPMHReview", ("form.note", "bpmhReportedMedication", "bpmhReportedUse", "bpmhInstruction")),
        ("/carlos/formBPMHPrint", ("form.note", "bpmhReportedMedication", "bpmhReportedUse", "bpmhInstruction")),
        ("/carlos/rx/addFavorite", ("favoriteName",)),
        ("/carlos/rx/saveFavorite", ("favoriteName",)),
        ("/carlos/carlosrx/addFavorite", ("favoriteName",)),
        ("/carlos/carlosrx/saveFavorite", ("favoriteName",)),
    ):
        name = route.removeprefix("/carlos/").removeprefix("rx/").replace("/", "-")
        for field in fields:
            for variant, value in variants:
                cases.append(request_case(f"medication-prose-{name}-{field}-{variant}", 6424, route, field, value))
    # The favourite editor accepts pack and supply descriptions with full quantity inspection.
    for name, quantity in (
        ("plain", "30 tablets"),
        ("pack-size", "1 bottle (120 mL)"),
        ("blister-pack", "7 tabs -- blister pack; dispense weekly"),
        ("calendar-pack", "28 tablets (4 x 7-day blister packs)"),
        ("weekly-supply", "14 tablets; dispense 7 tablets per week in blister packs"),
        ("manufacturer-pack", "1 original manufacturer pack; do not split"),
        ("device-pack", "1 box of 5 pens; keep refrigerated until use"),
        ("remaining-supply", "2 bottles of 100 mL; supply balance from original pack"),
    ):
        cases.append(request_case(f"favourite-quantity-{name}", 6424, "/carlos/rx/saveFavorite", "quantity", quantity))
    form_save = "/carlos/form/SaveForm"
    identity = (("form_class", "DischargeSummary"),)
    cases.append(request_case("form-prose", 5400, form_save, "admissionNotes", corpus, extra=identity))
    for label, route, field, method, extra in (
        ("wrong-route", form_save + "Evil", "admissionNotes", "POST", identity),
        ("wrong-form", form_save, "admissionNotes", "POST", (("form_class", "Other"),)),
        ("wrong-method", form_save, "admissionNotes", "GET", identity),
        ("other-field", form_save, "demographic_no", "POST", identity),
    ):
        cases.append(request_case("form-" + label, 5400, route, field, RFI, method, extra=extra,
                                  expect="inbound", signatures=("931100",)))
    cases.append(request_case("form-xss", 5400, form_save, "admissionNotes", XSS, extra=identity,
                              expect="inbound", signatures=("941100", "941110")))
    cases += print_cases(variants, corpus)
    for operation in ("Create", "Complete"):
        for name, value in (("baseline", "Routine follow up."), ("corpus", corpus), ("literal-markup", XSS)):
            cases.append(request_case(f"pregnancy-{operation.lower()}-{name}", 5184, PREGNANCY + operation, "notes", value))
    for field in ("demographicNo", "episodeId", "code", "startDate", "endDate", "method", "unrelatedField"):
        cases.append(request_case(f"pregnancy-protected-{field}", 5184, PREGNANCY_CREATE, field, XSS,
                                  expect="inbound", signatures=("941100", "941110")))
    for name, route in (("-Evil", PREGNANCY_CREATE + "Evil"), ("--child", PREGNANCY_CREATE + "/child"),
                        ("list", PREGNANCY), ("new", PREGNANCY + "New"), ("edit", PREGNANCY + "Edit")):
        cases.append(request_case(f"pregnancy-wrong-route-{name}", 5184, route, "notes", XSS,
                                  expect="inbound", signatures=("941100", "941110")))
    for verb in ("GET", "PUT"):
        cases.append(request_case(f"pregnancy-wrong-{verb}", 5184, PREGNANCY_CREATE, "notes", XSS, method=verb,
                                  expect="inbound", signatures=("941100", "941110")))
    # The parameter that chose the operation at the old address opens nothing any more.
    for operation in ("create", "complete"):
        cases.append(request_case(f"pregnancy-operation-{operation}", 5184, PREGNANCY, "notes", XSS,
                                  extra=(("method", operation),), expect="inbound", signatures=("941100", "941110")))
    # Preserve diagnostic case names while the submitted Rx comment name is
    # distinct from comment_<n> used by the unrelated growth forms.
    rx_fields = {"instructions": "instructions", "drugName": "drugName", "comment": "rxComment"}
    # Every phrase separately diagnoses a failure hidden by a combined score;
    # the combined case proves the complete corpus survives in one field.
    fields = [
        ("letter", 4571, LETTER, "Letter", "POST", ()),
        ("custom-name", 4572, RX_NAME, "customName", "POST", (("randomId", "522730"),)),
        ("custom-name-carlosrx", 4572, "/carlos/carlosrx/writeScriptSaveCustomName", "customName", "POST",
         (("randomId", "522730"),)),
        ("sig-carlosrx", 4573, "/carlos/carlosrx/writeScriptParseInstructions", "instruction", "POST",
         (("randomId", "522730"),)),
        *[(f"rx-{name}", 4573, RX, field + "_522730", "POST", ())
          for name, field in rx_fields.items()],
        ("tickler-search", 4575, TICKLERS, "search[value]", "GET", ()),
        ("encounter-reason", 4575, ENCOUNTER, "reason", "GET", ()),
        ("encounter-forward", 4575, FORWARD, "reason", "GET", ()),
        ("encounter-setup", 4575, SETUP, "reason", "GET", ()),
        ("encounter-chartspace", 4575, CHARTSPACE, "reason", "GET", ()),
        ("encounter-notes", 4575, ENTRY, "reason", "POST", (("ajaxview", "ajaxView"),)),
    ]
    for name, issue, route, field, method, extra in fields:
        cases.append(request_case(f"{name}-baseline", issue, route, field, "Routine follow up.", method, extra))
        for variant, value in variants:
            # saveRTL() entity-escapes the editor's HTML, with the URL first.
            if field == "Letter":
                value = html.escape(value, quote=True)
            cases.append(request_case(f"{name}-{variant}", issue, route, field, value, method, extra))

    inbound = {"expect": "inbound", "signatures": ("931100",)}
    for name, issue, route, field in (("letter", 4571, LETTER, "Letter"), ("custom-name", 4572, RX_NAME, "customName")):
        for suffix in ("Evil", "/child"):
            cases.append(request_case(f"{name}-route-{suffix.replace('/', '-')}", issue, route + suffix, field, RFI, **inbound))
        for method in ("GET", "PUT"):
            cases.append(request_case(f"{name}-wrong-{method}", issue, route, field, RFI, method, **inbound))
        cases.append(request_case(f"{name}-other-argument", issue, route, "unrelatedField", RFI, **inbound))
    cases.append(request_case("custom-name-xss", 4572, RX_NAME, "customName", XSS,
                              expect="inbound", signatures=("941100", "941110")))

    for name, field in rx_fields.items():
        for number in ("0", "17", "987654321"):
            cases.append(request_case(f"{name}-numeric-{number}", 4573, RX,
                                      f"{field}_{number}", corpus))
        # Both anchoring edges, a missing suffix, signs, decimals and letters.
        for i, malformed in enumerate((f"{field}_", f"{field}_abc", f"{field}_1x", f"x{field}_12",
                                       f"{field}_-1", f"{field}_1.2", f"{field}_12_extra",
                                       f"{field}_1\n", f"{field.upper()}_1")):
            cases.append(request_case(f"{name}-malformed-{i + 1}", 4573, RX, malformed, RFI, **inbound))
        for i, route in enumerate((RX, RX + "Evil", "/carlos/unrelated")):
            cases.append(request_case(f"{name}-xss-{i + 1}", 4573, route, field + "_522730", XSS,
                                      expect="inbound", signatures=("941100", "941110")))
        cases.append(request_case(f"{name}-sqli-still-inspected", 4573, RX, field + "_522730", "1' OR 1=1--",
                                  expect="inbound", signatures=("942100",)))
    cases.append(Case("rx-all-three-names", 4573, "POST", RX,
                      urlencode([(f"{field}_522730", corpus) for field in rx_fields.values()])))
    cases.append(request_case("rx-nonprose-random-id", 4573, RX, "randomId", RFI, **inbound))
    for field in ("quantity_522730", "repeats_522730"):
        cases.append(request_case(f"rx-nonprose-{field}", 4573, RX, field, RFI, **inbound))

    # Both growth JSPs POST to form/formname with their form_class/form_link
    # selectors; testing the page URL would miss a global numeric-name bypass.
    legacy_comments = [
        ("growth-0-36-comment", "/carlos/form/SaveForm", "comment_1",
         (("form_class", "Growth0_36"), ("form_link", "formGrowth0_36.jsp"), ("submit", "save"))),
        ("growth-chart-comment", "/carlos/form/SaveForm", "comment_1",
         (("form_class", "GrowthChart"), ("form_link", "formGrowthChart.jsp"), ("submit", "save"))),
        ("rx-legacy-comment", RX, "comment_522730", ()),
    ]
    for name, route, field, extra in legacy_comments:
        cases.append(request_case(f"{name}-plain", 4573, route, field, "Routine follow up.", extra=extra))
        for family, value, signatures in (
            ("rfi", RFI, ("931100",)),
            ("lfi", TRAVERSAL, ("930100", "930110")),
            ("rce", "x;cat /private", ("932100", "932110")),
            ("php", "<?php echo 1;", ("933100",)),
        ):
            cases.append(request_case(f"{name}-{family}", 4573, route, field, value, extra=extra,
                                      expect="inbound", signatures=signatures))

    # The reason is note text only where the chart page is opened and where it asks for its notes.
    for name, route, method in (("notes-by-link", ENTRY, "GET"), ("wrong-method", SETUP, "POST"),
                                ("longer-address", SETUP + "Evil", "GET"), ("save", ENTRY + "Save", "POST"),
                                ("draft-by-link", ENTRY + "RestoreDraft", "GET")):
        cases.append(request_case(f"encounter-setup-{name}", 4575, route, "reason", RFI, method, **inbound))
    # The operations that do not send the text of a note stay fully inspected.
    for operation in ("TakeNoteLock", "MoveNoteLock", "RenewNoteLock", "ReleaseNoteLock", "ReleaseEditor",
                      "IssueSearch", "IssueAdd", "ChangeDiagnosisSave"):
        cases.append(request_case(f"encounter-inspected-{operation}", 4575, ENTRY + operation, "caseNote_note", RFI, **inbound))
    cases.append(request_case("encounter-notes-other-argument", 4575, ENTRY, "encType", RFI, **inbound))
    cases.append(request_case("encounter-notes-xss-still-inspected", 4575, ENTRY, "reason", XSS,
                              expect="inbound", signatures=("941100", "941110")))

    lfi = {"expect": "inbound", "signatures": ("930100", "930110")}
    for name, route, field in (("tickler", TICKLERS, "search[value]"), ("encounter", ENCOUNTER, "reason"),
                               ("forward", FORWARD, "reason"), ("setup", SETUP, "reason"),
                               ("chartspace", CHARTSPACE, "reason")):
        raw = "See+scanned+report+../../images/ecg.png+for+the+tracing."
        cases.append(Case(f"{name}-raw-query-prose", 4575, "GET", route + "?" + urlencode({field: ""}) + raw))
        for other in ("file", "encType"):
            cases.append(request_case(f"{name}-other-{other}", 4575, route, field, corpus, "GET",
                                      ((other, TRAVERSAL),), **lfi))
        cases.append(Case(f"{name}-raw-other-argument", 4575, "GET",
                          route + "?" + urlencode({field: "Routine"}) + "&file=" + TRAVERSAL, **lfi))
        for i, param in enumerate(("../../private/record", "%2e%2e%2f%2e%2e%2fprivate")):
            cases.append(Case(f"{name}-argument-name-traversal-{i + 1}", 4575, "GET",
                              route + "?" + urlencode({field: "Routine"}) + "&" + param + "=plain", **lfi))
        # The semicolon variants still match the route's accepted delimiter:
        # they detect indiscriminate removal of the full URI traversal targets.
        for i, suffix in enumerate(("/../private", "/%2e%2e/private", ";slot=/../private",
                                   ";slot=/%2e%2e%2fprivate", ";slot=/%252e%252e%252fprivate",
                                   ";slot=%253f/../../private")):
            cases.append(Case(f"{name}-path-traversal-{i + 1}", 4575, "GET",
                              route + suffix + "?" + urlencode({field: "Routine"}), **lfi))
        # 930110's URL decoding and cmdLine transformation remove the quote;
        # 930100 alone cannot detect this path. Pin the decoded-path target.
        cases.append(Case(f"{name}-path-traversal-decoded-quote", 4575, "GET",
                          route + ";slot=/.%27./private?" + urlencode({field: "Routine"}),
                          expect="inbound", signatures=("930110",)))
        # Capturing REQUEST_URI instead of REQUEST_URI_RAW decodes %3f before
        # splitting off the query, hiding the traversal after the false '?'.
        cases.append(Case(f"{name}-path-traversal-encoded-question", 4575, "GET",
                          route + ";slot=%3f/../../private?" + urlencode({field: "Routine"}), **lfi))
        # REQUEST_URI is decoded once by the connector before 930110 applies
        # urlDecodeUni. A replacement path must retain both decoding stages,
        # including percent characters whose hexadecimal digits are encoded.
        for variant, segment in (("all-digits", "%25%32%65%25%32%65%25%32%66"),
                                 ("some-digits", "%25%32e%25%32e%25%32f")):
            cases.append(Case(f"{name}-path-traversal-nested-{variant}", 4575, "GET",
                              route + ";slot=/" + segment + "private?" + urlencode({field: "Routine"}),
                              expect="inbound", signatures=("930110",)))
        cases.append(request_case(f"{name}-prefix-query-traversal", 4575, route + "Evil", field, TRAVERSAL, "GET", **lfi))
        cases.append(request_case(f"{name}-wrong-method-traversal", 4575, route, field, TRAVERSAL,
                                  "POST", **lfi))
        cases.append(request_case(f"{name}-xss-still-inspected", 4575, route, field, XSS, "GET",
                                  expect="inbound", signatures=("941100", "941110")))

    for name, route, method in (
            ("vitals", VITALS, "POST"),
            ("tickler", TICKLERS, "GET"),
            ("scratch", "/carlos/Scratch", "POST"),
            ("measurements-rest", "/carlos/ws/rs/measurements/1", "POST"),
    ):
        for mime_index, mime in enumerate(("application/json", "application/json; charset=UTF-8")):
            for variant, value in variants:
                cases.append(Case(f"{name}-json-{mime_index}-{variant}", 4574, method, route,
                                  response="clinical", mime=mime, text=value))
        outbound = {"expect": "outbound", "signatures": ("953120",), "response": "clinical", "text": "Wound <?> follow up."}
        for suffix in ("Evil", "/child"):
            cases.append(Case(f"{name}-json-wrong-route-{suffix.replace('/', '-')}", 4574, method, route + suffix, **outbound))
        for wrong_method in (("GET", "PUT") if method == "POST" else ("POST", "PUT")):
            cases.append(Case(f"{name}-json-wrong-method-{wrong_method}", 4574, wrong_method, route, **outbound))
        for mime in ("text/plain", "text/html", "text/xml"):
            cases.append(Case(f"{name}-json-wrong-mime-{mime.split('/')[1]}", 4574, method, route, mime=mime, **outbound))
        for status in (201, 500):
            cases.append(Case(f"{name}-json-wrong-status-{status}", 4574, method, route, response_status=status, **outbound))
        cases.append(Case(f"{name}-sql-leak", 4574, method, route, expect="outbound", signatures=("951230",), response="sql"))
        # Each Java signature scores 3; together they cross the unchanged 4.
        cases.append(Case(f"{name}-java-leak", 4574, method, route, expect="outbound", signatures=("952100", "952110"), response="java"))
    cases.extend(dhdr_reply_cases())
    cases.extend(dhdr_reason_cases(variants, inbound))
    cases.extend(olis_reply_cases())
    cases.extend(olis_reason_cases(variants, inbound))
    cases.extend(ereferral_message_cases(variants, inbound))
    cases.extend(planner_list_cases(repo, inbound))
    cases.extend(credential_cases())
    cases.extend(password_cases())
    cases.extend(unlogged_cases())
    cases.extend(fhir_version_cases())
    cases.extend(fhir_message_cases(variants, inbound))

    # Exclusion 1117: every free-text box the add-prevention and Rh-injection pages post. The
    # vaccine's lot and the XSS family stay inspected, as does the same text on another route
    # or method.
    for field in ("comments", "reason", "reasonOtherText", "neverReason", "location2", "providerName"):
        cases.append(request_case(f"prevention-{field}-baseline", 4742, PREVENTION, field, "Routine follow up."))
        for variant, value in variants:
            cases.append(request_case(f"prevention-{field}-{variant}", 4742, PREVENTION, field, value))
    for operation in ("AddPreventionAndSubmit", "DeletePrevention"):
        cases.append(request_case(f"prevention-{operation}", 4742, "/carlos/prevention/" + operation, "neverReason", RFI))
    cases.append(request_case("prevention-route-Evil", 4742, PREVENTION + "Evil", "neverReason", RFI, **inbound))
    cases.append(request_case("prevention-wrong-GET", 4742, PREVENTION, "neverReason", RFI, "GET", **inbound))
    cases.append(request_case("prevention-nonprose-lot", 4742, PREVENTION, "lot", RFI, **inbound))
    cases.append(request_case("prevention-xss-still-inspected", 4742, PREVENTION, "providerName", XSS,
                              expect="inbound", signatures=("941100", "941110")))

    # Exclusion 1099: 921110 reads the url-decoded raw body as well as each argument, so the
    # four lines below refused a save even where the prose argument is excluded. Each route's
    # prose argument now passes; the same text in another argument, on GET, or on a lookalike
    # route is still refused by 921110, so only the body copy of the excluded prose is skipped.
    for route, field, extra in body_smuggling_targets(repo):
        slug = route.replace("/", "-")
        target = "/carlos/" + route
        for shape, value in SMUGGLING_SHAPES:
            cases.append(request_case(f"body-smuggling-{slug}-{shape}", 6910, target, field, value, extra=extra))
        cases.append(request_case(f"body-smuggling-{slug}-all-shapes", 6910, target, field,
                                  "\n".join(value for _, value in SMUGGLING_SHAPES), extra=extra))
        smuggling = {"expect": "inbound", "signatures": ("921110",)}
        cases.append(request_case(f"body-smuggling-{slug}-other-argument", 6910, target, "unrelatedField",
                                  SMUGGLING_SHAPES[1][1], extra=extra, **smuggling))
        cases.append(request_case(f"body-smuggling-{slug}-route-Evil", 6910, target + "Evil", field,
                                  SMUGGLING_SHAPES[1][1], extra=extra, **smuggling))
        # PUT keeps the body, so 921110 must still refuse it there: 1099 is POST only. GET has
        # no body; it is refused on the argument, except for the per-row/indexed names, which the
        # AFTER-CRS file exempts on every route and method (its documented trade-off).
        cases.append(request_case(f"body-smuggling-{slug}-wrong-PUT", 6910, target, field,
                                  SMUGGLING_SHAPES[1][1], "PUT", extra=extra, **smuggling))
        if route not in ("encounter/Measurements", "oscarMDS/SaveManualLab", "demographic/ContactSaveList",
                         "waitinglist/WaitingListEntryUpdate", "documentManager/SaveAnnotatedDocument",
                         "form/nativeSave", "form/nativeDraft", "form/nativeReport", "form/nativeInvoke"):
            cases.append(request_case(f"body-smuggling-{slug}-wrong-GET", 6910, target, field,
                                      SMUGGLING_SHAPES[1][1], "GET", extra=extra, **smuggling))
        cases.append(request_case(f"body-smuggling-{slug}-argument-name", 6910, target, "post /admin\nx", "1",
                                  extra=extra, **smuggling))

    # The growth-graph print posts the eForm's own fields, none of them exempt. A field whose last
    # line is a method word and a token, followed by a field that starts a new line, is a request
    # line only in the raw body: the save accepts it and so must the print. The whole line inside
    # one field, the same fields on a look-alike route or on PUT, and a request line as an argument
    # name are still refused by 921110.
    smuggling = {"expect": "inbound", "signatures": ("921110",)}
    post_line, next_line = SMUGGLING_SHAPES[1][1].split("\n", 1)
    cases.append(request_case("body-smuggling-eform-addEForm-across-fields", 6910, "/carlos/eform/addEForm",
                              "notes2", "\n" + next_line, extra=(("notes", post_line),)))
    # The same holds for the save of a prescription: a comment under directions.
    for route, query, first, second in (
            *((route, "?submit=graph", "notes", "notes2") for route in SAME_FORM_ROUTES),
            *((route, "", "instructions_522730", "rxComment_522730") for route in RX_SAVE_ROUTES)):
        slug = route.replace("/", "-").replace(".", "-")
        target = f"/carlos/{route}{query}"
        for shape, value in SMUGGLING_SHAPES:
            last_line, next_line = value.split("\n", 1)
            across = ((first, last_line),)
            cases.append(request_case(f"body-smuggling-{slug}-{shape}-across-fields", 6910, target, second,
                                      "\n" + next_line, extra=across))
        across = ((first, post_line),)
        next_value = "\n" + next_line
        cases.append(request_case(f"body-smuggling-{slug}-one-field", 6910, target, first,
                                  SMUGGLING_SHAPES[1][1], **smuggling))
        cases.append(request_case(f"body-smuggling-{slug}-route-Evil", 6910,
                                  f"/carlos/{route}Evil{query}", second, next_value,
                                  extra=across, **smuggling))
        cases.append(request_case(f"body-smuggling-{slug}-wrong-PUT", 6910, target, second, next_value,
                                  "PUT", extra=across, **smuggling))
        cases.append(request_case(f"body-smuggling-{slug}-argument-name", 6910, target, "post /admin\nx", "1",
                                  **smuggling))

    # Each of these operations takes one text. The text of its neighbours is refused there.
    for operations in ((("writeScriptUpdateSpecialInstruction", "specialInstruction"),
                        ("writeScriptNewCustomDrug", "name"), ("writeScriptChangeToCustomDrug", "customDrugName"),
                        ("writeScriptSaveCustomName", "customName"), ("writeScriptNewDrug", "text"),
                        ("writeScriptUpdateProperty", "propertyValue"), ("writeScriptSuggestInstructions", "term")),
                       (("addDrugReason", "comments"), ("archiveDrugReason", "archiveReason"))):
        for workspace in ("rx", "carlosrx"):
            for operation, own in operations:
                target = f"/carlos/{workspace}/{operation}"
                cases.append(request_case(f"rx-own-text-{workspace}-{operation}", 7678, target, own, RFI))
                for _, other in operations:
                    if other != own:
                        cases.append(request_case(f"rx-own-text-{workspace}-{operation}-{other}", 7678, target, other,
                                                  RFI, **inbound))
    # What names the drug, the field or the card stays inspected beside the text.
    for route in ("rx", "carlosrx"):
        for operation, own, other in (("writeScriptNewDrug", "text", "drugId"),
                                      ("writeScriptUpdateProperty", "propertyValue", "elementId"),
                                      ("writeScriptSuggestInstructions", "term", "randomId")):
            cases.append(request_case(f"rx-own-text-{route}-{operation}-{other}", 7678,
                                      f"/carlos/{route}/{operation}", other, RFI,
                                      extra=((own, "1 tab po bid x 7 days"),), **inbound))

    # Messenger: Reply, Reply All, Forward and Delete post the message page's form to addresses of
    # their own, which read the message from the database and have no exclusion. The page
    # must not post the body back (ViewMessage.jsp's box has no name): with it, an ordinary
    # message line is refused; without it, every button reaches the controller.
    for button, address in (("reply", "ReplyToSender"), ("replyAll", "ReplyToAll"), ("forward", "ForwardMessage"),
                            ("delete", "DeleteMessage")):
        handle = f"/carlos/messenger/{address}"
        selection = (("messageNo", "4242"),)
        cases.append(Case(f"messenger-{button}-without-body", 6910, "POST", handle, urlencode(selection)))
        cases.append(request_case(f"messenger-{button}-with-body-refused", 6910, handle, "Message",
                                  SMUGGLING_SHAPES[1][1], extra=selection,
                                  expect="inbound", signatures=("921110",)))

    # Exclusions 1148-1183, and the fields added to 1100, 1114, 1115, 1124-1135 and 1142, from the
    # 2026.08.0 second-pass sweep. Each named field takes the shared corpus and every shape that
    # refused it before; the same text in an unnamed argument, on a look-alike route or on GET is
    # still refused, and so is script markup in the named field.
    second_pass = (
        ("/carlos/form/createcustomedpdf", ("rx", "rx_no_newlines", "additNotes"), ()),
        ("/carlos/carlosrx/createcustomedpdf", ("rx", "rx_no_newlines", "additNotes"), ()),
        ("/carlos/rx/WriteToEncounter", ("body",), ()),
        ("/carlos/carlosrx/WriteToEncounter", ("body",), ()),
        *[(f"/carlos/{route}/discontinueDrug", ("comment", "reason", "drugSpecial"), ()) for route in ("rx", "carlosrx")],
        *[(f"/carlos/{route}/ViewAddRxComment", ("comment",), ()) for route in ("rx", "carlosrx")],
        ("/carlos/Scratch", ("scratchpad",), ()),
        ("/carlos/documentManager/addDocument", ("docDesc", "docSubClass", "source", "sourceFacility"), ()),
        ("/carlos/documentManager/updateDocument", ("docDesc", "docSubClass", "source", "sourceFacility"), ()),
        ("/carlos/documentManager/addHtmlDocument", ("docDesc", "docSubClass", "source", "sourceFacility"), ()),
        ("/carlos/documentManager/updateHtmlDocument", ("docDesc", "docSubClass", "source", "sourceFacility"), ()),
        ("/carlos/documentManager/addLink", ("docDesc", "docSubClass", "html"), ()),
        ("/carlos/demographic/DemographicSearchChoosePatient", ("reason", "notes", "location", "resources", "ticklerMessage"), ()),
        ("/carlos/appointment/addappointment", ("reason", "notes", "location", "resources"), ()),
        ("/carlos/appointment/appointmentrepeatbooking", ("reason", "notes", "location", "resources"), ()),
        *[(f"/carlos/appointment/appointmenteditrepeatbooking{operation}", ("reason", "notes", "location", "resources"), ())
          for operation in ("", "Add", "Update", "Cancel", "Delete")],
        ("/carlos/demographic/ViewDemographicAddARecordHtm", ("reason", "notes", "location", "resources"), ()),
        ("/carlos/tickler/ViewAddTickler", ("ticklerMessage",), ()),
        *[(f"/carlos/{route}", ("label",), ()) for route in (
            "lab/CA/ALL/createLabLabel", "oscarMDS/UpdateStatus", "oscarMDS/AddReportComment", "oscarMDS/RunMacro",
            "lab/CA/ALL/PrintPDF")],
        ("/carlos/demographic/ContactSave", ("note",), ()),
        ("/carlos/demographic/ContactSaveProfessional", ("note",), ()),
        ("/carlos/lab/CA/BC/SavePathnetReportNotes", ("notes",), ()),
        ("/carlos/encounter/oscarConsultationRequest/ConsultationFormFaxQueue", ("comments",), ()),
        ("/carlos/encounter/oscarConsultationRequest/ConsultationFormFaxCancel", ("comments",), ()),
        ("/carlos/billing/CA/BC/UpdateBilling", ("messageNotes",), ()),
        ("/carlos/billing/CA/BC/formwcb", ("w_problem", "w_diagnosis", "w_clinicinfo", "w_capreason"), ()),
        ("/carlos/billing/CA/BC/formwcbSaveAndClose", ("w_problem", "w_diagnosis", "w_clinicinfo", "w_capreason"), ()),
        ("/carlos/billing/CA/BC/formwcbSaveAndBill", ("w_problem", "w_diagnosis", "w_clinicinfo", "w_capreason"), ()),
        ("/carlos/billing/CA/BC/billingTeleplanCorrectionWCBSave",
         ("w_problem", "w_diagnosis", "w_clinicinfo", "w_capreason"), ()),
        ("/carlos/billing/CA/BC/billingTeleplanCorrectionWCBSettle",
         ("w_problem", "w_diagnosis", "w_clinicinfo", "w_capreason"), ()),
        ("/carlos/billing/CA/BC/CreateBilling", ("notes", "messageNotes"), ()),
        ("/carlos/EpisodeSave", ("description",), ()),
        ("/carlos/eform/addEForm", ("subject", "carlos-eform-prose"), ()),
        ("/carlos/saveLabRecallPreferences", ("labRecallMsgSubject.value",), ()),
        ("/carlos/deleteLabRecallPreferences", ("labRecallMsgSubject.value",), ()),
        ("/carlos/EnterSignature", ("signature",), ()),
        ("/carlos/admin/ManageClinicUpdate", ("clinicAddress",), ()),
        ("/carlos/appointment/appointmentTypeSave", ("reason", "notes"), ()),
        ("/carlos/admin/BillingSettingsSave", ("invoice_custom_clinic_info",), ()),
        ("/carlos/DocumentDescriptionTemplateAdd", ("description",), ()),
        ("/carlos/DocumentDescriptionTemplateUpdate", ("description",), ()),
        ("/carlos/eform/uploadHtml", ("formSubject",), ()),
        ("/carlos/admin/AdminSaveMyGroup", ("mygroup_no",), ()),
        ("/carlos/schedule/HolidaySettingSave", ("holiday_name",), ()),
        ("/carlos/schedule/HolidaySettingDelete", ("holiday_name",), ()),
        ("/carlos/admin/ProviderUpdate", ("address",), ()),
        ("/carlos/schedule/TemplateCodeSettingSave", ("description",), ()),
        ("/carlos/schedule/TemplateCodeSettingDelete", ("description",), ()),
        ("/carlos/schedule/EditTemplateSave", ("summary",), ()),
        ("/carlos/schedule/EditTemplateDelete", ("summary",), ()),
        ("/carlos/billing/CA/ON/AddEditServiceCodeSearch", ("description",), ()),
        ("/carlos/billing/CA/ON/AddEditServiceCodeEntry", ("description",), ()),
        ("/carlos/billing/CA/ON/AddEditServiceCodeSave", ("description",), ()),
        ("/carlos/billing/CA/ON/AddEditServiceCodeAdd", ("description",), ()),
        ("/carlos/tickler/EditTicklerTextSuggest", ("newTextSuggest", "activeText", "inactiveText"), ()),
        # Fields added to existing rules.
        *[(f"/carlos/encounter/RequestConsultation{operation}", ("address",), ())
          for operation in ("Create", "CreateAndPrintPreview", "CreateAndFax", "Update", "UpdateAndPrintPreview",
                            "UpdateAndFax", "PrintPreview")],
        *[(f"/carlos/{workspace}/{operation}", (field,), ()) for workspace in ("rx", "carlosrx")
          for operation, field in (("addDrugReason", "comments"), ("archiveDrugReason", "archiveReason"),
                                   ("writeScriptUpdateSpecialInstruction", "specialInstruction"),
                                   ("writeScriptNewCustomDrug", "name"),
                                   ("writeScriptChangeToCustomDrug", "customDrugName"),
                                   ("writeScriptNewDrug", "text"), ("writeScriptUpdateProperty", "propertyValue"),
                                   ("writeScriptSuggestInstructions", "term"))],
        *[(f"/carlos/{route}", ("pharmacyName", "pharmacyAddress"), ())
          for route in ("rx/addPharmacy", "rx/savePharmacy", "carlosrx/addPharmacy", "carlosrx/savePharmacy")],
        ("/carlos/email/SendEmail", ("subjectEmail", "encryptedMessage", "emailPDFPasswordClue"), ()),
        *[(f"/carlos/appointment/{route}", ("location", "resources"), ())
          for route in ("AddRecord", "UpdateRecord", "CutRecord", "appointmentcopyrecord", "DeleteRecord",
                        "appointmentgrouprecords", "appointmentgrouprecordsAdd", "appointmentgrouprecordsUpdate",
                        "appointmentgrouprecordsCancel", "appointmentgrouprecordsDelete")],
        ("/carlos/demographic/DemographicUpdate", ("waiting_list_note",), ()),
        ("/carlos/demographic/DemographicAddRecord", ("waiting_list_note",), ()),
        *[(f"/carlos/billing/CA/ON/{operation}", ("billto", "remitto", "payee"), ())
          for operation in ("BillingONSave", "BillingONSaveAddAnother", "BillingONSavePrint", "BillingONSettlePrint",
                            "billingView")],
        *[(f"/carlos/billing/CA/ON/{operation}", ("billTo",), ())
          for operation in ("UpdateBillingONCorrection", "UpdateBillingONCorrectionCorrectAnother")],
        ("/carlos/admin/ProviderTemplateSave", ("name",), ()),
    )
    shape_text = "\n".join(text for _, text in SECOND_PASS_SHAPES)
    for route, fields, extra in second_pass:
        slug = route.removeprefix("/carlos/").replace("/", "-")
        for field in fields:
            for variant, value in (("baseline", "Routine follow up."), ("corpus", corpus), ("shapes", shape_text),
                                   *SECOND_PASS_SHAPES):
                cases.append(request_case(f"second-pass-{slug}-{field}-{variant}", 6910, route, field, value,
                                          extra=extra))
            cases.append(request_case(f"second-pass-{slug}-{field}-xss-still-inspected", 6910, route, field, XSS,
                                      extra=extra, expect="inbound", signatures=("941100", "941110")))
        cases.append(request_case(f"second-pass-{slug}-other-argument", 6910, route, "unrelatedField", RFI,
                                  extra=extra, **inbound))
        cases.append(request_case(f"second-pass-{slug}-route-Evil", 6910, route + "Evil", fields[0], RFI,
                                  extra=extra, **inbound))
        cases.append(request_case(f"second-pass-{slug}-wrong-GET", 6910, route, fields[0], RFI, "GET",
                                  extra=extra, **inbound))
    # Issue #6910 (W3B-D04-01): PDF document annotation save (SaveAnnotatedDocument).
    # Compact ink points serialize 5,000 points as one JSON scalar, staying inside
    # SecArgumentsLimit 2000 while keeping text notes parsed and XSS-inspected.
    ann_route = "/carlos/documentManager/SaveAnnotatedDocument?docId=1"
    compact_ink_5000 = ",".join(
        f"{round(0.05 + (i % 900) * 0.001, 4)},{round(0.05 + (i // 900) * 0.1, 4)}" for i in range(5000)
    )
    ann_ink_and_prose = json.dumps({
        "sourceDigest": "a" * 64,
        "annotations": [
            {"type": "ink", "page": 1, "color": "black", "strokeWidth": 2, "points": compact_ink_5000},
            {"type": "text", "page": 1, "color": "black", "x": 0.1, "y": 0.1, "w": 0.4, "h": 0.1,
             "text": corpus + "\n" + shape_text + "\n" + SMUGGLING_SHAPES[1][1]},
        ],
    })
    ann_ink_then_xss = json.dumps({
        "sourceDigest": "a" * 64,
        "annotations": [
            {"type": "ink", "page": 1, "color": "black", "strokeWidth": 2, "points": compact_ink_5000},
            {"type": "text", "page": 1, "color": "black", "x": 0.1, "y": 0.1, "w": 0.4, "h": 0.1, "text": XSS},
        ],
    })
    ann_other_field_rfi = json.dumps({
        "sourceDigest": RFI,
        "annotations": [
            {"type": "text", "page": 1, "color": "black", "x": 0.1, "y": 0.1, "w": 0.4, "h": 0.1, "text": "ok"},
        ],
    })
    cases.append(Case("annotation-save-5000-ink-and-prose", 6910, "POST", ann_route,
                      ann_ink_and_prose, request_content_type="application/json"))
    cases.append(Case("annotation-save-5000-ink-then-xss", 6910, "POST", ann_route,
                      ann_ink_then_xss, request_content_type="application/json",
                      expect="inbound", signatures=("941100", "941110")))
    cases.append(Case("annotation-save-non-text-field-inspected", 6910, "POST", ann_route,
                      ann_other_field_rfi, request_content_type="application/json", **inbound))

    # Native forms engine JSON prose (AFTER-CRS patterns + Rule 1099): clinical prose passes in
    # set.<linkId>, rows.<group>[i].set.<linkId>, and input.<arg>, while XSS and non-prose fields
    # (token, submission, operation, row keys, uppercase lookalikes) stay inspected.
    prose_bundle = corpus + "\n" + shape_text + "\n" + SMUGGLING_SHAPES[1][1]
    for slug, route in (
        ("native-save", "/carlos/form/nativeSave"),
        ("native-draft", "/carlos/form/nativeDraft"),
        ("native-report", "/carlos/form/nativeReport"),
    ):
        payload = json.dumps({
            "token": "t",
            "set": {"note": prose_bundle},
            "rows": {"items": [{"key": "new-1", "set": {"itemNote": prose_bundle}}]},
        })
        cases.append(Case(f"{slug}-json-prose", 7414, "POST", route, payload, request_content_type="application/json"))
        cases.append(Case(f"{slug}-json-set-xss", 7414, "POST", route,
                          json.dumps({"token": "t", "set": {"note": XSS}}),
                          request_content_type="application/json", expect="inbound", signatures=("941100", "941110")))
        cases.append(Case(f"{slug}-json-row-xss", 7414, "POST", route,
                          json.dumps({"token": "t", "rows": {"items": [{"key": "new-1", "set": {"itemNote": XSS}}]}}),
                          request_content_type="application/json", expect="inbound", signatures=("941100", "941110")))
        cases.append(Case(f"{slug}-json-token-rfi", 7414, "POST", route,
                          json.dumps({"token": RFI, "set": {"note": "ok"}}),
                          request_content_type="application/json", **inbound))
        cases.append(Case(f"{slug}-json-row-key-rfi", 7414, "POST", route,
                          json.dumps({"token": "t", "rows": {"items": [{"key": RFI, "set": {"itemNote": "ok"}}]}}),
                          request_content_type="application/json", **inbound))
        cases.append(Case(f"{slug}-json-uppercase-set-rfi", 7414, "POST", route,
                          json.dumps({"token": "t", "SET": {"note": RFI}}),
                          request_content_type="application/json", **inbound))
    invoke_route = "/carlos/form/nativeInvoke"
    cases.append(Case("native-invoke-json-prose", 7414, "POST", invoke_route,
                      json.dumps({"token": "t", "operation": "search", "input": {"query": prose_bundle}}),
                      request_content_type="application/json"))
    cases.append(Case("native-invoke-json-input-xss", 7414, "POST", invoke_route,
                      json.dumps({"token": "t", "operation": "search", "input": {"query": XSS}}),
                      request_content_type="application/json", expect="inbound", signatures=("941100", "941110")))
    cases.append(Case("native-invoke-json-operation-rfi", 7414, "POST", invoke_route,
                      json.dumps({"token": "t", "operation": RFI, "input": {"query": "ok"}}),
                      request_content_type="application/json", **inbound))
    cases.append(Case("native-invoke-json-uppercase-input-rfi", 7414, "POST", invoke_route,
                      json.dumps({"token": "t", "operation": "search", "INPUT": {"query": RFI}}),
                      request_content_type="application/json", **inbound))

    # Issue #6910 (W3B-D04-03): Add/Edit HTML Document and Link Document redirect HTML saves (1086).
    redirect_html = (
        '<!DOCTYPE html>\n<html><head>\n<meta charset="UTF-8">\n'
        '<meta name="referrer" content="no-referrer">\n'
        '<meta http-equiv="refresh" content="0; url=https://example.org/doc">\n'
        '</head><body>\n<p><a href="https://example.org/doc">https://example.org/doc</a></p>\n</body></html>'
    )
    add_html_route = "/carlos/documentManager/addHtmlDocument"
    cases.append(request_case("addedithtml-link-redirect-html", 6910, add_html_route, "html", redirect_html,
                              extra=(("docDesc", "External Link (link)"), ("docType", "others"))))
    cases.append(request_case("addedithtml-authored-html", 6910, add_html_route, "html",
                              "<h1>Clinic Notice</h1><p>Patient &lt;?&gt;; find attached</p><p>day 3 post op\nSutures out</p>",
                              extra=(("docDesc", "Notice"), ("docType", "others"))))
    cases.append(request_case("addedithtml-html-route-Evil", 6910, add_html_route + "Evil", "html", redirect_html,
                              expect="inbound", signatures=("941100", "941160")))
    cases.append(request_case("addedithtml-html-wrong-GET", 6910, add_html_route, "html", redirect_html, "GET",
                              expect="inbound", signatures=("941100", "941160")))
    cases.append(request_case("addlink-internal-ip-url", 6910, "/carlos/documentManager/addLink", "html",
                              "https://10.0.0.5/pacs/study?a=1&cmd=2",
                              extra=(("docDesc", "PACS"), ("docType", "others"))))

    # Issue #6910 (W3B-D04-05): Lab Macro Preferences JSON (1087).
    lab_macro_route = "/carlos/saveLabMacroPreferences"
    lab_macro_payload = json.dumps([{
        "name": "Normal; review",
        "acknowledge": {"comment": corpus + "\n" + shape_text + "\n" + SMUGGLING_SHAPES[1][1]},
    }])
    cases.append(request_case("lab-macro-json-prose", 6910, lab_macro_route, "labMacroJSON.value", lab_macro_payload))
    cases.append(request_case("lab-macro-json-xss-still-inspected", 6910, lab_macro_route, "labMacroJSON.value", XSS,
                              expect="inbound", signatures=("941100", "941110")))
    cases.append(request_case("lab-macro-json-other-route", 6910, "/carlos/saveLabRecallPreferences",
                              "labMacroJSON.value", RFI, **inbound))
    cases.append(request_case("lab-macro-json-wrong-GET", 6910, lab_macro_route, "labMacroJSON.value", RFI, "GET",
                              **inbound))

    # Issue #7058: eForm author-named field prose carried in carlos-eform-prose (1168).
    # Clinical prose passes in the carrier while XSS/data-HTML/javascript stay blocked on it,
    # and prose left directly in an arbitrary author-named field remains inspected.
    prose_nonce = "fedcba9876543210fedcba9876543210"
    cases.append(Case("eform-prose-carried-save", 7058, "POST", LETTER, urlencode([
        ("efmfid", "1"),
        ("ClinicalNotes", f"carlos-eform-prose:{prose_nonce}:0"),
        ("carlos-eform-prose", corpus + "\n" + shape_text + "\n" + SMUGGLING_SHAPES[1][1]),
        ("carlos-eform-prose-nonce", prose_nonce),
    ])))
    for name, value, signatures in (
        ("xss", XSS, ("941100", "941110")),
        ("data-html", "data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg==", ("941130", "941170")),
        ("javascript", "javascript:alert(document.domain)", ("941170",)),
    ):
        cases.append(request_case(f"eform-prose-carrier-{name}-still-inspected", 7058, LETTER,
                                  "carlos-eform-prose", value, expect="inbound", signatures=signatures))
    # Suggested text as Save posts it: every line of each list as its own value, "text:" + the line.
    suggested = tuple("text:" + line for line in corpus.split("\n") if line)
    for field in ("activeText", "inactiveText"):
        cases.append(request_case(f"second-pass-tickler-EditTicklerTextSuggest-{field}-as-posted", 6910,
                                  "/carlos/tickler/EditTicklerTextSuggest", field, suggested[-1],
                                  extra=tuple((field, value) for value in suggested[:-1])))
    # The page route the template list is shown on takes no description.
    cases.append(request_case("second-pass-admin-DisplayDocumentDescriptionTemplate-description", 6910,
                              "/carlos/admin/DisplayDocumentDescriptionTemplate", "description", RFI, **inbound))
    # Rules 1142 and 1183, the template round trip: a name the Save accepts, such as "head CT", is
    # posted again by Edit (its own form) and by Delete (the Save form, body included), so the
    # template can be opened and deleted again. Edit posts no body and keeps ARGS:value inspected;
    # the page itself takes neither argument and keeps both inspected.
    tpl_route = "/carlos/admin/ProviderTemplate"
    tpl_name = dict(SECOND_PASS_SHAPES)["head-value"]
    cases.append(request_case("provider-template-roundtrip-save", 6910, tpl_route + "Save", "value", corpus,
                              extra=(("name", tpl_name),)))
    cases.append(request_case("provider-template-roundtrip-edit", 6910, tpl_route + "Edit", "name", tpl_name))
    cases.append(request_case("provider-template-roundtrip-delete", 6910, tpl_route + "Delete", "value", corpus,
                              extra=(("name", tpl_name),)))
    for op in ("Edit", "Delete"):
        for variant, value in (("shapes", shape_text), *SECOND_PASS_SHAPES):
            cases.append(request_case(f"provider-template-name-{op.lower()}-{variant}", 6910, tpl_route + op, "name",
                                      value))
        cases.append(request_case(f"provider-template-name-{op.lower()}-xss-still-inspected", 6910, tpl_route + op,
                                  "name", XSS, expect="inbound", signatures=("941100", "941110")))
    for variant, value in (("shapes", shape_text), *SECOND_PASS_SHAPES):
        cases.append(request_case(f"provider-template-value-delete-{variant}", 6910, tpl_route + "Delete", "value",
                                  value, extra=(("name", tpl_name),)))
    cases.append(request_case("provider-template-value-delete-xss-still-inspected", 6910, tpl_route + "Delete",
                              "value", XSS, expect="inbound", signatures=("941100", "941110")))
    cases.append(request_case("provider-template-value-edit-still-inspected", 6910, tpl_route + "Edit", "value", RFI,
                              **inbound))
    for label, route, extras in (
        ("page", tpl_route, ()),
        ("page-with-operation", tpl_route, (("dboperation", "Save"),)),
        ("other-operation", tpl_route + "Rename", ()),
        ("child-route", tpl_route + "Save/child", ()),
        ("wrong-case", "/carlos/admin/ProviderTemplatesave", ()),
    ):
        cases.append(request_case(f"provider-template-name-{label}", 6910, route, "name", RFI,
                                  extra=extras, **inbound))
    cases.append(request_case("provider-template-name-get", 6910, tpl_route + "Save", "name", RFI, "GET", **inbound))

    # Exclusion 1075: the eForm script-error report (toolbar window.onerror, lab-stub and RTL
    # reports) posts formId plus the browser's error message. Only ARGS:error on POST to this one
    # route is exempt, and only from the attack-rce/xss/sqli tags that fire on real messages;
    # formId, other routes and methods, and the remaining families on the message stay inspected.
    shell = "Uncaught TypeError: $(...).error is not a function"
    rce = {"expect": "inbound", "signatures": ("932130",)}
    form_id = (("formId", "37"),)
    for i, message in enumerate(ERROR_MESSAGES):
        cases.append(request_case(f"eform-error-message-{i + 1}", 0, ERROR_LOG, "error", message, extra=form_id))
    cases.append(request_case("eform-error-route-Evil", 0, ERROR_LOG + "Evil", "error", shell, extra=form_id, **rce))
    cases.append(request_case("eform-error-route-child", 0, ERROR_LOG + "/child", "error", shell, extra=form_id, **rce))
    cases.append(request_case("eform-error-wrong-GET", 0, ERROR_LOG, "error", shell, "GET", form_id, **rce))
    cases.append(request_case("eform-error-wrong-PUT", 0, ERROR_LOG, "error", shell, "PUT", form_id, **rce))
    # formId is a number the page renders; every exempted family still scores it.
    for family, value, signatures in (("rce", "$(id)", ("932130",)),
                                      ("xss", XSS, ("941100", "941110")),
                                      ("sqli", "1' OR 1=1--", ("942100",))):
        cases.append(request_case(f"eform-error-formid-{family}", 0, ERROR_LOG, "formId", value,
                                  extra=(("error", "x"),), expect="inbound", signatures=signatures))
    # The families that never fired on a browser message stay on ARGS:error itself.
    for family, value, signatures in (("lfi", TRAVERSAL, ("930100", "930110")),
                                      ("rfi", RFI, ("931100",)),
                                      ("php", "<?php echo 1;", ("933100",))):
        cases.append(request_case(f"eform-error-{family}-still-inspected", 0, ERROR_LOG, "error", value,
                                  extra=form_id, expect="inbound", signatures=signatures))
    cases.append(request_case("eform-error-xss-other-route", 0, ERROR_LOG + "Evil", "error", XSS, extra=form_id,
                              expect="inbound", signatures=("941100", "941110")))

    # Image placeholder transport was renamed together with browser and server.
    # Only the exact argument name is exempt (1030): a stale or mismatched name
    # is still scored, by the RCE marker and by the data-URI XSS rules.
    image_source = '{"id":"signature","value":"data:image/png;base64,AQID$(id)"}'
    cases.append(request_case("carlos-image-link-save", 3352, LETTER, "carlos-image-link", image_source))
    for field in ("openosp-image-link", "clinicalNote"):
        cases.append(request_case(f"image-link-inspected-{field}", 3352, LETTER, field, image_source, **rce))
    for method in ("GET", "PUT"):
        cases.append(request_case(f"image-link-wrong-{method}", 3352, LETTER, "carlos-image-link", image_source, method, **rce))
    cases.append(request_case("image-link-wrong-route", 3352, LETTER + "Evil", "carlos-image-link", image_source, **rce))

    # Exclusion 1040 (#3552): the page moves signature data URIs out of the eForm's own
    # (author-named) fields into ARGS:carlos-data-uri and leaves "carlos-data-uri:<nonce>:<n>"
    # behind, the nonce in ARGS:carlos-data-uri-nonce (scored like any field).
    # A signature-sized carried value passes; the same value left in an author-named field, and
    # every attribute-XSS vector the old request-wide 941130/941170 removal let through, is
    # scored again; and the carrier itself is still scored off its route/method and by the
    # families it does not unhook.
    png, jsignature = signature_png(), "data:image/jsignature;base30,3E13Z5Y5_1O24Z66_1O1Z3_3E2Z4"
    nonce = "0123456789abcdef0123456789abcdef"
    cases.append(Case("data-uri-carried-save", 3552, "POST", LETTER, urlencode([
        ("SignatureBox", f"carlos-data-uri:{nonce}:0"), ("StoreSignature1", f"carlos-data-uri:{nonce}:1"),
        ("clinicalNote", "Routine follow up."), ("carlos-data-uri", png), ("carlos-data-uri", jsignature),
        ("carlos-data-uri-nonce", nonce)])))
    data_uri_xss = {"expect": "inbound", "signatures": ("941130", "941170")}
    for name, value in (("png", png), ("jsignature", jsignature)):
        cases.append(request_case(f"data-uri-in-author-field-{name}", 3552, LETTER, "SignatureBox", value, **data_uri_xss))
    for name, value, signatures in (
        ("data-html", "data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg==", ("941130", "941170")),
        ("svg", "data:image/svg+xml;base64,PHN2ZyBvbmxvYWQ9YWxlcnQoMSk+", ("941130", "941170")),
        ("javascript", "javascript:alert(document.domain)", ("941170",)),
        ("xlink", "a xlink:href=x", ("941130",)),
        ("formaction", "a formaction=x", ("941130",)),
    ):
        cases.append(request_case(f"data-uri-author-field-{name}", 3552, LETTER, "clinicalNote", value,
                                  extra=(("carlos-data-uri", png),), expect="inbound", signatures=signatures))
    # Random Base64 trips more than the two data-URI rules: with "==" padding at its end and
    # "/if+" anywhere before it, 932140 (attack-rce, Windows "if ... ==") matches on its own. 9 of
    # 300 random 30-200 KB payloads did, so under the former by-id 1040 about one signature save in
    # 33 was refused. The carried argument must keep attack-rce unhooked; the control shows the
    # value really does score 932140 on an argument 1040 does not name.
    rce_shaped = "data:image/png;base64,iVBORw0KGgoAAAA/if+AAAAAAAAAAAAAAA=="
    cases.append(Case("data-uri-carried-rce-shaped", 3552, "POST", LETTER, urlencode([
        ("SignatureBox", f"carlos-data-uri:{nonce}:0"), ("carlos-data-uri", rce_shaped),
        ("carlos-data-uri-nonce", nonce)])))
    cases.append(request_case("data-uri-rce-shaped-control", 3552, LETTER, "carlos-data-uri-x", rce_shaped,
                              expect="inbound", signatures=("932140",)))
    # The nonce is drawn afresh for every submission, and it is scored like any field, both in
    # ARGS:carlos-data-uri-nonce and inside every "carlos-data-uri:<nonce>:<n>" reference. A nonce
    # that tripped CRS would refuse saves at random, as random Base64 did with 932140. Pin a fixed
    # sample: edge shapes (all digits, all letters, exponent-like) and SHA-256-derived nonces, in
    # references with index 0 and 255 (the largest one a save can carry; this is policy only, so
    # the indices need not resolve). 1,500 random nonces passed when this was added.
    one_pixel = ("data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB"
                 "9Wl5n2QAAAAASUVORK5CYII=")
    sample_nonces = ["0" * 32, "f" * 32, "1e" + "0" * 30, "0e1" + "9" * 29, "deadbeef" * 4]
    sample_nonces += [hashlib.sha256(b"carlos-3552-nonce-%d" % k).hexdigest()[:32] for k in range(19)]
    for k, sample in enumerate(sample_nonces):
        cases.append(Case(f"data-uri-nonce-sample-{k:02d}", 3552, "POST", LETTER, urlencode([
            ("SignatureBox", f"carlos-data-uri:{sample}:0"), ("MirrorPad", f"carlos-data-uri:{sample}:255"),
            ("clinicalNote", "Routine follow up."), ("carlos-data-uri", one_pixel),
            ("carlos-data-uri-nonce", sample)])))
    carrier_probe = "data:image/png;base64,AQID"
    for method in ("GET", "PUT"):
        cases.append(request_case(f"data-uri-carrier-wrong-{method}", 3552, LETTER, "carlos-data-uri",
                                  carrier_probe, method, **data_uri_xss))
    for suffix in ("Evil", "/child"):
        cases.append(request_case(f"data-uri-carrier-route-{suffix.replace('/', '-')}", 3552, LETTER + suffix,
                                  "carlos-data-uri", carrier_probe, **data_uri_xss))
    for similar in ("carlos-data-uri-x", "carlos-data-uri-nonce"):
        cases.append(request_case(f"data-uri-carrier-similar-name-{similar}", 3552, LETTER, similar, carrier_probe,
                                  **data_uri_xss))
    for family, value, signatures in (("lfi", TRAVERSAL, ("930100", "930110")),
                                      ("rfi", RFI, ("931100",)),
                                      ("php", "<?php echo 1;", ("933100",))):
        cases.append(request_case(f"data-uri-carrier-{family}-still-inspected", 3552, LETTER, "carlos-data-uri",
                                  value, expect="inbound", signatures=signatures))

    # CSRFGuard's token (TokenName=CSRF-TOKEN) is A-Z/0-9 in dash-separated groups of four. Its
    # dashes read as restricted SQL characters from paranoia 3, so crs-overrides.conf (10150-10151)
    # unhooks ARGS:CSRF-TOKEN from attack-sqli/attack-xss, but per transaction and only when every
    # value has that shape. The former configuration-time exclusion exempted ANY value on every
    # route and method, including the GETs and routes CSRFGuard never validates. Real-shaped
    # tokens must pass; a payload in the argument, on any method, smuggled after a newline, as a
    # second value or beside a valid token in another argument, must still be scored.
    alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
    tokens = []
    for k in range(8):
        digest = hashlib.sha256(b"carlos-csrf-token-%d" % k).digest()
        chars = "".join(alphabet[b % len(alphabet)] for b in digest[:32])
        tokens.append("-".join(chars[i:i + 4] for i in range(0, 32, 4)))
    tokens += ["0000-0000-0000-0000-0000-0000-0000-0000", "SELE-CT1U-NION-OR11-AND1-DROP-EXEC-XP01"]
    for k, token in enumerate(tokens):
        cases.append(request_case(f"csrf-token-shape-post-{k:02d}", 6509, TICKLERS, "CSRF-TOKEN", token,
                                  extra=(("status", "A"),)))
    cases.append(request_case("csrf-token-shape-get", 6509, TICKLERS, "CSRF-TOKEN", tokens[0], "GET"))
    csrf_xss = {"expect": "inbound", "signatures": ("941100", "941110")}
    csrf_sqli = {"expect": "inbound", "signatures": ("942100",)}
    for method in ("GET", "POST"):
        cases.append(request_case(f"csrf-token-xss-{method}", 6509, TICKLERS, "CSRF-TOKEN", XSS, method, **csrf_xss))
        cases.append(request_case(f"csrf-token-sqli-{method}", 6509, TICKLERS, "CSRF-TOKEN", "1' OR 1=1--", method,
                                  **csrf_sqli))
    cases.append(request_case("csrf-token-xss-unprotected-route", 6509, "/carlos/ws/rs/status", "CSRF-TOKEN", XSS,
                              "GET", **csrf_xss))
    cases.append(request_case("csrf-token-newline-smuggle", 6509, TICKLERS, "CSRF-TOKEN", tokens[0] + "\n" + XSS,
                              **csrf_xss))
    cases.append(request_case("csrf-token-lowercase-xss", 6509, TICKLERS, "CSRF-TOKEN", tokens[0].lower() + XSS,
                              **csrf_xss))
    cases.append(request_case("csrf-token-second-value", 6509, TICKLERS, "CSRF-TOKEN", XSS,
                              extra=(("CSRF-TOKEN", tokens[0]),), **csrf_xss))
    cases.append(request_case("csrf-token-other-argument-inspected", 6509, TICKLERS, "status", XSS,
                              extra=(("CSRF-TOKEN", tokens[0]),), **csrf_xss))

    # Every chart carries a signed random token (ChartProgramContext) in its addresses. In Base64url its
    # letters could spell a word on a rule's list: a signature starting with "nsr" was the file name
    # ".nsr" (930120), one with "msdb" a database name (942140), and that chart answered 403. The token
    # is made of hexadecimal digits and underscores now; no exemption is needed for it.
    chart_context = "12_0_" + "0123456789abcdef" * 2 + "_" + "fedcba9876543210" * 4
    for name, route in (("entry", "/carlos/casemgmt/ViewForward?action=view&demographicNo=12"),
                        ("notes", "/carlos/CaseManagementEntrySetUpMainEncounter?demographicNo=12")):
        cases.append(request_case(f"chart-context-{name}", 7555, route, "chartContext", chart_context, "GET"))

    # Issue #6802 (#6891): multi-value parameter (HPP) cardinality, case-sensitive selectors & multiline anchor enforcement
    # across REQUEST-901 form_class rules and REQUEST-900 conditional rules (1402, 1098, 1142, 1096, 1097).
    cases.append(request_case("form-discharge-multiline-prose", 6802, form_save, "admissionNotes", corpus,
                              extra=(("form_class", "DischargeSummary"),)))
    for label, extras in (
        ("dup-other-first", (("form_class", "DischargeSummary"), ("form_class", "PalliativeCare"))),
        ("dup-palliative-first", (("form_class", "PalliativeCare"), ("form_class", "DischargeSummary"))),
        ("dup-same-class", (("form_class", "PalliativeCare"), ("form_class", "PalliativeCare"))),
        ("wrong-case-only", (("FORM_CLASS", "PalliativeCare"),)),
        ("cross-case-dup", (("form_class", "DischargeSummary"), ("FORM_CLASS", "PalliativeCare"))),
    ):
        cases.append(request_case(f"form-hpp-{label}", 6802, form_save, "diagnosis", RFI,
                                  extra=extras, expect="inbound", signatures=("931100",)))
    cases.append(request_case("form-hpp-query-and-body", 6802, form_save + "?form_class=DischargeSummary",
                              "diagnosis", RFI, extra=(("form_class", "PalliativeCare"),),
                              expect="inbound", signatures=("931100",)))
    cases.append(request_case("discharge-hpp-dup-form-class", 6802, form_save, "admissionNotes", RFI,
                              extra=(("form_class", "PalliativeCare"), ("form_class", "DischargeSummary")),
                              expect="inbound", signatures=("931100",)))

    # Rule 1402 (Report by Template): the text of a template on the two addresses that store it.
    templates = "/carlos/oscarReport/reportByTemplate/"
    tpl_xml = "<report title=\"Demo\">\n  <query>SELECT 1 FROM dual WHERE 1=1 OR 'a'='a'</query>\n</report>"
    cases.extend(
        request_case(f"report-template-{op}-multiline-xml", 6802, f"{templates}{op}Template", "xmltext", tpl_xml)
        for op in ("add", "update")
    )
    for label, address in (("delete", "deleteTemplate"), ("upload", "uploadNewTemplate"),
                           ("editor-page", "ViewAddEditTemplate"), ("longer-name", "addTemplates"),
                           ("child", "updateTemplate/x"), ("wrong-case", "ADDTEMPLATE")):
        cases.append(request_case(f"report-template-other-address-{label}", 6802, templates + address, "xmltext", XSS,
                                  expect="inbound", signatures=("941100", "941110")))
    for label, field in (("uuid", "uuid"), ("templateid", "templateid"), ("wrong-case", "XMLTEXT")):
        cases.append(request_case(f"report-template-other-field-{label}", 6802, templates + "updateTemplate", field, XSS,
                                  expect="inbound", signatures=("941100", "941110")))
    cases.append(request_case("report-template-get", 6802, templates + "addTemplate", "xmltext", XSS, method="GET",
                              expect="inbound", signatures=("941100", "941110")))

    # Rule 1142 (ProviderTemplate): the text only at the addresses of the form that sends it.
    # Rules 1401 and 1403 (favourites of Query by Example): each address reads the query from a field of its own.
    favourite = "/carlos/oscarReport/RptByExamplesFavorite"
    for address, read, other in ((favourite, "query", "newQuery"), (favourite + "Edit", "newQuery", "query")):
        page = address.rsplit("/", 1)[1]
        cases.append(request_case(f"query-favourite-{page}-{read}", 6802, address, read, "1' OR 1=1--"))
        cases.append(request_case(f"query-favourite-{page}-other-field", 6802, address, other, "1' OR 1=1--",
                                  expect="inbound", signatures=("942100",)))
        cases.append(request_case(f"query-favourite-{page}-get", 6802, address, read, "1' OR 1=1--", method="GET",
                                  expect="inbound", signatures=("942100",)))

    provider_tpl = "/carlos/admin/ProviderTemplate"
    cases.append(request_case("provider-template-save", 6802, provider_tpl + "Save", "value", corpus))
    for label, extras in (("page", ()), ("page-with-operation", (("dboperation", "Save"),)),
                          ("page-with-both-operations", (("dboperation", "Delete"), ("dboperation", "Save")))):
        cases.append(request_case(f"provider-template-op-{label}", 6802, provider_tpl, "value", RFI,
                                  extra=extras, expect="inbound", signatures=("931100",)))
    cases.append(request_case("provider-template-op-query-and-body", 6802, provider_tpl + "?dboperation=Delete",
                              "value", RFI, extra=(("dboperation", "Save"),),
                              expect="inbound", signatures=("931100",)))

    # Rules 1096/1097 (formExists): exact 2147483647 allowed only when single-valued and exact-cased.
    form_exists = "/carlos/encounter/formExists"
    cases.append(request_case("form-exists-max-int-single", 6802, form_exists, "demographicNo", "2147483647",
                              method="GET", extra=(("appointmentNo", "2147483647"),)))
    for field in ("demographicNo", "appointmentNo"):
        cases.append(request_case(f"form-exists-{field}-hpp-overflow", 6802, form_exists, field, "2147483647",
                                  method="GET", extra=((field, "9999999999999999999"),),
                                  expect="inbound", signatures=("942220",)))
        cases.append(request_case(f"form-exists-{field}-hpp-duplicate", 6802, form_exists, field, "2147483647",
                                  method="GET", extra=((field, "2147483647"),),
                                  expect="inbound", signatures=("942220",)))
        cases.append(request_case(f"form-exists-{field}-wrong-case", 6802, form_exists, field.upper(), "2147483647",
                                  method="GET", expect="inbound", signatures=("942220",)))

    # Issue #6678 (#6891): enforce a single unambiguous Content-Type in phase 1 before rules 200000/200001
    # choose an XML or JSON request-body processor, while keeping single-valued form, multipart, JSON, and
    # XML processing and CRS body inspection intact.
    ct_route = "/carlos/ws/rs/status"
    multipart_boundary = "----CarlosPolicyBoundary7MA4YWxkTrZu0gW"
    multipart_ok = (
        f"--{multipart_boundary}\r\n"
        'Content-Disposition: form-data; name="note"\r\n\r\n'
        "Routine follow up.\r\n"
        f"--{multipart_boundary}--\r\n"
    )
    multipart_sqli = (
        f"--{multipart_boundary}\r\n"
        'Content-Disposition: form-data; name="note"\r\n\r\n'
        "1' OR 1=1--\r\n"
        f"--{multipart_boundary}--\r\n"
    )
    quoted_comma_boundary = "a,b"
    multipart_quoted_ok = (
        f"--{quoted_comma_boundary}\r\n"
        'Content-Disposition: form-data; name="note"\r\n\r\n'
        "Routine follow up.\r\n"
        f"--{quoted_comma_boundary}--\r\n"
    )
    cases.append(Case("ct-single-form-allow", 6678, "POST", ct_route, "note=Routine+follow+up",
                      headers=(("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8"),)))
    cases.append(Case("ct-single-form-sqli-blocked", 6678, "POST", ct_route, "note=1%27%20OR%201%3D1--",
                      expect="inbound", signatures=("942100",),
                      headers=(("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8"),)))
    cases.append(Case("ct-single-multipart-allow", 6678, "POST", ct_route, multipart_ok,
                      headers=(("Content-Type", f"multipart/form-data; boundary={multipart_boundary}"),)))
    cases.append(Case("ct-single-multipart-sqli-blocked", 6678, "POST", ct_route, multipart_sqli,
                      expect="inbound", signatures=("942100",),
                      headers=(("Content-Type", f"multipart/form-data; boundary={multipart_boundary}"),)))
    cases.append(Case("ct-single-multipart-quoted-comma-reaches-200003", 6678, "POST", ct_route, multipart_quoted_ok,
                      expect="reject400", signatures=("200003",), forbidden_rules=("10090", "10091"),
                      headers=(("Content-Type", f'multipart/form-data; boundary="{quoted_comma_boundary}"'),)))
    for label, ct_val in (
        ("json", "application/json; charset=utf-8"),
        ("json-mixed-case", "APPLICATION/JSON; charset=UTF-8"),
    ):
        cases.append(Case(f"ct-single-{label}-allow", 6678, "POST", ct_route, '{"note":"Routine follow up."}',
                          headers=(("Content-Type", ct_val),)))
        cases.append(Case(f"ct-single-{label}-sqli-blocked", 6678, "POST", ct_route, '{"note":"1\' OR 1=1--"}',
                          expect="inbound", signatures=("942100",),
                          headers=(("Content-Type", ct_val),)))
    for label, ct_val in (
        ("text-xml", "text/xml; charset=utf-8"),
        ("text-xml-mixed-case", "Text/XML; charset=UTF-8"),
        ("application-xml", "application/xml; charset=UTF-8"),
        ("soap-xml", 'application/soap+xml; charset=utf-8; action="urn:carlos:ping"'),
        ("soap-xml-quoted-comma-action", 'application/soap+xml; charset=utf-8; action="urn:carlos:ping,v2"'),
    ):
        cases.append(Case(f"ct-single-{label}-allow", 6678, "POST", ct_route, "<root><note>Routine follow up.</note></root>",
                          headers=(("Content-Type", ct_val),)))
        cases.append(Case(f"ct-single-{label}-sqli-blocked", 6678, "POST", ct_route, "<root><note>1' OR 1=1--</note></root>",
                          expect="inbound", signatures=("942100",),
                          headers=(("Content-Type", ct_val),)))

    for label, hdrs, body in (
        ("dup-form-json", (("Content-Type", "application/x-www-form-urlencoded"), ("Content-Type", "application/json")), "a=1"),
        ("dup-json-form", (("Content-Type", "application/json"), ("Content-Type", "application/x-www-form-urlencoded")), '{"a":1}'),
        ("dup-form-xml", (("Content-Type", "application/x-www-form-urlencoded"), ("Content-Type", "text/xml")), "a=1"),
        ("dup-multipart-json", (("Content-Type", f"multipart/form-data; boundary={multipart_boundary}"), ("Content-Type", "application/json")), multipart_ok),
        ("dup-identical-json", (("Content-Type", "application/json"), ("Content-Type", "application/json")), '{"a":1}'),
    ):
        cases.append(Case(f"ct-ambiguous-{label}", 6678, "POST", ct_route, body,
                          expect="reject400", signatures=("10090",), forbidden_rules=("200002",), headers=hdrs))

    for label, ct_val, body in (
        ("empty-value", "", "a=1"),
        ("comma-form-json", "application/x-www-form-urlencoded, application/json", "a=1"),
        ("comma-json-form", "application/json, application/x-www-form-urlencoded", '{"a":1}'),
        ("comma-after-charset", "application/x-www-form-urlencoded; charset=utf-8, application/json", "a=1"),
        ("comma-after-quoted-param", 'application/json; charset="utf-8", text/xml', '{"a":1}'),
        ("comma-xml-json", "text/xml, application/json", "<r/>"),
        ("empty-semicolon-param", "application/json; ;", '{"a":1}'),
        ("unquoted-equals-in-value", "application/json; charset=utf=8", '{"a":1}'),
        ("missing-media-type", "; charset=utf-8", "a=1"),
        ("missing-subtype", "application", "a=1"),
    ):
        cases.append(Case(f"ct-ambiguous-{label}", 6678, "POST", ct_route, body,
                          expect="reject400", signatures=("10091",), forbidden_rules=("200002",),
                          headers=(("Content-Type", ct_val),)))

    # Prefix lookalikes must not select the JSON/XML parser before CRS 920420 rejects them.
    for label, ct_val in (("json-prefix-lookalike", "application/jsonx"), ("xml-prefix-lookalike", "text/xmlx")):
        cases.append(Case(f"ct-{label}", 6678, "POST", ct_route, "a=1",
                          expect="inbound", signatures=("920420",), forbidden_rules=("200002",),
                          headers=(("Content-Type", ct_val),)))

    # Rule 1085 (#6976): a signed lab upload posts the RSA-wrapped AES key and the RSA signature as
    # Base64, and random Base64 spells a keyword by chance. Each sample below is unmodified noise
    # from lab_upload_blob that scores the named rule; the same body posted to the CML upload route,
    # which has no exclusion, is the control that the value really is refused and that the
    # exclusion does not travel. Sample 0 scores nothing and fills the other argument.
    lab_upload, lab_upload_cml = "/carlos/lab/newLabUpload", "/carlos/lab/CMLlabUpload"
    lab_boundary = "----CarlosLabUploadBoundary7MA4YWxkTrZu0gW"
    lab_headers = (("Content-Type", f"multipart/form-data; boundary={lab_boundary}"),)
    quiet = lab_upload_blob(0)
    cases.append(Case("lab-upload-quiet-allow", 6976, "POST", lab_upload,
                      lab_upload_body(lab_boundary, quiet, lab_upload_blob(1)), headers=lab_headers))
    for rule, sample in (("941120", 5756), ("932140", 1106), ("942100", LAB_UPLOAD_SQLI)):
        noisy = sample if isinstance(sample, str) else lab_upload_blob(sample)
        for field, body in (("signature", lab_upload_body(lab_boundary, noisy, quiet)),
                            ("key", lab_upload_body(lab_boundary, quiet, noisy))):
            cases.append(Case(f"lab-upload-{rule}-in-{field}-allow", 6976, "POST", lab_upload, body, headers=lab_headers))
            cases.append(Case(f"lab-upload-{rule}-in-{field}-cml-route-control", 6976, "POST", lab_upload_cml, body,
                              expect="inbound", signatures=(rule,), headers=lab_headers))
    # 921110 (request smuggling) reads the RAW body, where each value is followed by a line ending:
    # Base64 that ends "...<method>+<word>" is then a request line ("put xyz<CRLF>"), and so is
    # the same run of bytes anywhere in the encrypted file. No argument matches, so only the
    # REQUEST_BODY removal lets these through.
    smuggling_shaped = lab_upload_blob(9659)
    file_shaped = "x7Qput\tZk3\nB8fQ"
    for name, body in (
        ("signature-line", lab_upload_body(lab_boundary, smuggling_shaped, quiet)),
        ("key-line", lab_upload_body(lab_boundary, quiet, smuggling_shaped)),
        ("file-bytes", lab_upload_body(lab_boundary, quiet, lab_upload_blob(1), ciphertext=file_shaped)),
    ):
        cases.append(Case(f"lab-upload-921110-{name}-allow", 6976, "POST", lab_upload, body, headers=lab_headers))
        cases.append(Case(f"lab-upload-921110-{name}-cml-route-control", 6976, "POST", lab_upload_cml, body,
                          expect="inbound", signatures=("921110",), headers=lab_headers))
    # What the exclusion must NOT reach: other methods, lookalike routes, other arguments (the
    # sender's name above all), and on the two arguments themselves every family it does not unhook.
    event_handler = lab_upload_blob(5756)
    lab_xss = {"expect": "inbound", "signatures": ("941120",)}
    cases.append(request_case("lab-upload-wrong-GET", 6976, lab_upload, "signature", event_handler, "GET", **lab_xss))
    cases.append(Case("lab-upload-wrong-PUT", 6976, "PUT", lab_upload,
                      lab_upload_body(lab_boundary, event_handler, quiet), headers=lab_headers, **lab_xss))
    for suffix in ("Evil", "/child", "/..;/CMLlabUpload"):
        cases.append(Case(f"lab-upload-route-{suffix.strip('/').replace('/', '-').replace(';', '').replace('.', 'dot')}", 6976,
                          "POST", lab_upload + suffix, lab_upload_body(lab_boundary, event_handler, quiet),
                          headers=lab_headers, **lab_xss))
    cases.append(Case("lab-upload-service-still-inspected", 6976, "POST", lab_upload,
                      lab_upload_body(lab_boundary, quiet, lab_upload_blob(1), service=event_handler),
                      headers=lab_headers, **lab_xss))
    for similar in ("signature2", "signatureData", "keys", "apikey"):
        body = lab_upload_body(lab_boundary, quiet, lab_upload_blob(1)).replace(
            f'--{lab_boundary}--', f'--{lab_boundary}\r\nContent-Disposition: form-data; name="{similar}"\r\n\r\n'
                                   f'{event_handler}\r\n--{lab_boundary}--')
        cases.append(Case(f"lab-upload-similar-name-{similar}", 6976, "POST", lab_upload, body, headers=lab_headers, **lab_xss))
    for family, value, signatures in (("lfi", TRAVERSAL, ("930100", "930110")),
                                      ("rfi", RFI, ("931100",)),
                                      ("php", "<?php echo 1;", ("933100",)),
                                      ("smuggling", "GET /carlos/admin HTTP/1.1", ("921110",))):
        for field, body in (("signature", lab_upload_body(lab_boundary, value, quiet)),
                            ("key", lab_upload_body(lab_boundary, quiet, value))):
            cases.append(Case(f"lab-upload-{field}-{family}-still-inspected", 6976, "POST", lab_upload, body,
                              expect="inbound", signatures=signatures, headers=lab_headers))

    # Exclusions 1070 and 1076: eForm JSON template saves (/ws/(rs|services)/eform[/<fid>]/json)
    # and instance revisions (PUT /ws/(rs|services)/eform/instance/<fdid>) where callers echo GET's
    # read-only `formHtml` field back. Only `ARGS:json.formHtml` is exempt on those routes/methods;
    # every other JSON field (formName, subject, values.*), POST /instance, wrong routes, and RFI
    # stay inspected.
    html_doc = (
        '<html><head><title>Fixture</title></head><body>'
        '<form method="post" action="../eform/addEForm?efmfid=1">'
        '<input type="text" name="bp" value="120/80"></form></body></html>'
    )
    json_ct = "application/json"
    html_sigs = ("921130", "941140", "941160")
    for mount in ("rs", "services"):
        for name, method, route in (
            (f"eform-json-{mount}-create", "POST", f"/carlos/ws/{mount}/eform/json"),
            (f"eform-json-{mount}-update", "PUT", f"/carlos/ws/{mount}/eform/12/json"),
        ):
            cases.append(Case(name, 6334, method, route,
                              json.dumps({"formName": "Template", "formHtml": html_doc}),
                              request_content_type=json_ct))
        cases.append(Case(f"eform-json-{mount}-formname-xss-inspected", 6334, "POST",
                          f"/carlos/ws/{mount}/eform/json",
                          json.dumps({"formName": XSS, "formHtml": html_doc}),
                          expect="inbound", signatures=("941100", "941110"),
                          request_content_type=json_ct))
        cases.append(Case(f"eform-json-{mount}-rfi-inspected", 6334, "POST",
                          f"/carlos/ws/{mount}/eform/json",
                          json.dumps({"formName": "Template", "formHtml": RFI}),
                          expect="inbound", signatures=("931100",),
                          request_content_type=json_ct))
        cases.append(Case(f"eform-instance-{mount}-put-echoed-html", 6334, "PUT",
                          f"/carlos/ws/{mount}/eform/instance/12",
                          json.dumps({"fdid": 12, "subject": "Follow-up", "formHtml": html_doc,
                                      "values": {"bp": "120/80"}}),
                          request_content_type=json_ct))
        cases.append(Case(f"eform-instance-{mount}-put-json-suffix-echoed-html", 6334, "PUT",
                          f"/carlos/ws/{mount}/eform/instance/12.json",
                          json.dumps({"fdid": 12, "subject": "Follow-up", "formHtml": html_doc,
                                      "values": {"bp": "120/80"}}),
                          request_content_type=json_ct))
        cases.append(Case(f"eform-instance-{mount}-put-json-suffix-subject-xss-inspected", 6334, "PUT",
                          f"/carlos/ws/{mount}/eform/instance/12.json",
                          json.dumps({"subject": XSS, "formHtml": html_doc, "values": {"bp": "120/80"}}),
                          expect="inbound", signatures=("941100", "941110"),
                          request_content_type=json_ct))
        cases.append(Case(f"eform-instance-{mount}-put-subject-xss-inspected", 6334, "PUT",
                          f"/carlos/ws/{mount}/eform/instance/12",
                          json.dumps({"subject": XSS, "formHtml": html_doc, "values": {"bp": "120/80"}}),
                          expect="inbound", signatures=("941100", "941110"),
                          request_content_type=json_ct))
        cases.append(Case(f"eform-instance-{mount}-put-values-xss-inspected", 6334, "PUT",
                          f"/carlos/ws/{mount}/eform/instance/12",
                          json.dumps({"subject": "Follow-up", "formHtml": html_doc, "values": {"bp": XSS}}),
                          expect="inbound", signatures=("941100", "941110"),
                          request_content_type=json_ct))
        cases.append(Case(f"eform-instance-{mount}-post-html-inspected", 6334, "POST",
                          f"/carlos/ws/{mount}/eform/instance",
                          json.dumps({"fid": 1, "demographicNo": 1, "formHtml": html_doc, "values": {"bp": "120/80"}}),
                          expect="inbound", signatures=html_sigs,
                          request_content_type=json_ct))
        cases.append(Case(f"eform-instance-{mount}-put-wrong-route", 6334, "PUT",
                          f"/carlos/ws/{mount}/eform/instance/12Evil",
                          json.dumps({"subject": "Follow-up", "formHtml": html_doc, "values": {"bp": "120/80"}}),
                          expect="inbound", signatures=html_sigs,
                          request_content_type=json_ct))
        cases.append(Case(f"eform-instance-{mount}-put-xml-suffix-inspected", 6334, "PUT",
                          f"/carlos/ws/{mount}/eform/instance/12.xml",
                          json.dumps({"subject": "Follow-up", "formHtml": html_doc, "values": {"bp": "120/80"}}),
                          expect="inbound", signatures=html_sigs,
                          request_content_type=json_ct))

        # Rule 1079: eForm PDF-page template saves (/ws/(rs|services)/eform[/<fid>]/pdf-pages).
        # formHtml carries the six document families; pdfPages.pngs carries the three Base64
        # families (941120/932140/942100). formName, pdfPages.names.*, RFI/LFI/PHP on pngs,
        # and lookalike routes stay fully inspected.
        page_names = [f"pdf-20261213-{'1' * 32}.png", f"pdf-20261213-{'2' * 32}.png", f"pdf-{'3' * 32}.png"]
        noisy_pngs = ",".join((lab_upload_blob(5756), lab_upload_blob(1106), LAB_UPLOAD_SQLI))
        pdf_payload = {
            "formName": "Imported Template",
            "formHtml": html_doc,
            "baseFormName": "Imported Template",
            "baseFingerprint": "01234567",
            "pdfPages": {"names": page_names, "pngs": noisy_pngs},
        }
        for name, method, route in (
            (f"eform-pdf-pages-{mount}-create", "POST", f"/carlos/ws/{mount}/eform/pdf-pages"),
            (f"eform-pdf-pages-{mount}-update", "PUT", f"/carlos/ws/{mount}/eform/12/pdf-pages"),
        ):
            cases.append(Case(name, 7220, method, route, json.dumps(pdf_payload),
                              request_content_type=json_ct))
        cases.append(Case(f"eform-pdf-pages-{mount}-formname-xss-inspected", 7220, "POST",
                          f"/carlos/ws/{mount}/eform/pdf-pages",
                          json.dumps({**pdf_payload, "formName": XSS}),
                          expect="inbound", signatures=("941100", "941110"),
                          request_content_type=json_ct))
        cases.append(Case(f"eform-pdf-pages-{mount}-rfi-inspected", 7220, "POST",
                          f"/carlos/ws/{mount}/eform/pdf-pages",
                          json.dumps({**pdf_payload, "formHtml": RFI}),
                          expect="inbound", signatures=("931100",),
                          request_content_type=json_ct))
        cases.append(Case(f"eform-pdf-pages-{mount}-names-xss-inspected", 7220, "POST",
                          f"/carlos/ws/{mount}/eform/pdf-pages",
                          json.dumps({**pdf_payload, "pdfPages": {"names": [XSS], "pngs": quiet}}),
                          expect="inbound", signatures=("941100", "941110"),
                          request_content_type=json_ct))
        cases.append(Case(f"eform-pdf-pages-{mount}-pngs-lfi-inspected", 7220, "POST",
                          f"/carlos/ws/{mount}/eform/pdf-pages",
                          json.dumps({**pdf_payload, "pdfPages": {"names": [page_names[0]], "pngs": "../../etc/passwd"}}),
                          expect="inbound", signatures=("930110",),
                          request_content_type=json_ct))
        cases.append(Case(f"eform-pdf-pages-{mount}-pngs-rfi-inspected", 7220, "POST",
                          f"/carlos/ws/{mount}/eform/pdf-pages",
                          json.dumps({**pdf_payload, "pdfPages": {"names": [page_names[0]], "pngs": RFI}}),
                          expect="inbound", signatures=("931100",),
                          request_content_type=json_ct))
        cases.append(Case(f"eform-pdf-pages-{mount}-wrong-route-inspected", 7220, "POST",
                          f"/carlos/ws/{mount}/eform/pdf-pagesEvil",
                          json.dumps(pdf_payload),
                          expect="inbound", signatures=html_sigs,
                          request_content_type=json_ct))

    # Exclusions 1069/1070: swapped method/path pairs, sibling formSubject XSS, other methods,
    # non-numeric IDs, route suffixes, and wrong buses stay scored.
    eform_html = "<html><body><script>alert(1)</script><img src='../images/logo.png'><form><input name='f'></form></body></html>"
    eform_json_doc = json.dumps({"formName": "Template", "formSubject": "Routine", "formHtml": eform_html})
    for bus in ("rs", "services"):
        for label, method, route in (("swapped-post-id", "POST", f"/carlos/ws/{bus}/eform/42/json"),
                                     ("swapped-put-noid", "PUT", f"/carlos/ws/{bus}/eform/json")):
            cases.append(Case(f"eform-json-{bus}-{label}-blocked", 6177, method, route,
                              body=eform_json_doc, expect="inbound",
                              signatures=("941100", "941110"), request_content_type=json_ct))
        cases.append(Case(f"eform-json-{bus}-formSubject-xss-blocked", 6177, "POST",
                          f"/carlos/ws/{bus}/eform/json",
                          body=json.dumps({"formSubject": XSS, "formHtml": "<p>ok</p>"}),
                          expect="inbound", signatures=("941100", "941110"),
                          request_content_type=json_ct))
    cases.append(request_case("eform-json-get-query-blocked", 6177,
                              "/carlos/ws/services/eform/json", "json.formHtml", XSS, "GET",
                              expect="inbound", signatures=("941100", "941110")))
    for label, method, route in (
        ("delete-method", "DELETE", "/carlos/ws/services/eform/42/json"),
        ("patch-method", "PATCH", "/carlos/ws/services/eform/42/json"),
        ("non-numeric-id", "PUT", "/carlos/ws/services/eform/abc/json"),
        ("route-suffix", "POST", "/carlos/ws/services/eform/jsonEvil"),
        ("child-subpath", "POST", "/carlos/ws/services/eform/json/extra"),
        ("sibling-nonjson", "PUT", "/carlos/ws/services/eform/42"),
        ("wrong-bus", "POST", "/carlos/ws/other/eform/json"),
    ):
        cases.append(Case(f"eform-json-{label}-blocked", 6177, method, route,
                          body=eform_json_doc, expect="inbound",
                          signatures=("941100", "941110"), request_content_type=json_ct))

    if len({case.name for case in cases}) != len(cases):
        raise ValueError("duplicate case names")
    return cases


def response_body(case, token):
    body = {"probe": token, "ok": True}
    if case.response == "clinical":
        if case.target.startswith(VITALS):
            body["encounterText"] = case.text
        else:
            body["data"] = [{"message": case.text}]
    elif case.response == "sql":
        body["error"] = "You have an error in your SQL syntax; check the manual that corresponds to your MySQL server version"
    elif case.response == "java":
        body["error"] = "javax.servlet.ServletException: java.lang.NullPointerException"
    elif case.response == "webserver":
        body["error"] = "Server Error in '/' Application. An Error Has Occurred."
    return json.dumps(body, ensure_ascii=False).encode("utf-8")


class FixtureServer(ThreadingHTTPServer):
    daemon_threads = True
    block_on_close = False

    def __init__(self, timeout):
        self.fixtures = {}
        self.receipts = {}
        self.request_timeout = timeout
        super().__init__(("127.0.0.1", 0), FixtureHandler)

    def get_request(self):
        connection, address = super().get_request()
        connection.settimeout(self.request_timeout)
        return connection, address


class FixtureHandler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *_):
        pass

    def handle_fixture(self):
        token = self.headers.get(HEADER, "")
        if not re.fullmatch(r"[A-Za-z0-9-]{1,80}", token):
            self.send_error(418, "Invalid harness fixture token")
            return
        case = self.server.fixtures.get(token)
        if case is None:
            self.send_error(418, "Unknown harness fixture")
            return
        length = self.headers.get("Content-Length", "0")
        try:
            if not re.fullmatch(r"[0-9]+", length):
                raise ValueError("Content-Length must be a nonnegative decimal integer")
            size = int(length)
        except ValueError:
            self.send_error(400, "Invalid Content-Length")
            return
        if size > 1024 * 1024:
            self.send_error(413)
            return
        data = self.rfile.read(size)
        receipt = {"method": self.command, "target": self.path,
                   "body": data.decode("ascii", errors="backslashreplace")}
        if not data.isascii():
            # Escaped byte diagnostics must not compare equal to a request
            # containing the same literal ASCII backslash sequences.
            receipt["body_non_ascii"] = True
        self.server.receipts.setdefault(token, []).append(receipt)
        body = response_body(case, token)
        self.send_response(case.response_status)
        self.send_header("Content-Type", case.mime)
        self.send_header("Content-Length", str(len(body)))
        # Keep explicit CR/LF removal at the header sink as defense in depth,
        # even though validation above rejects them before fixture lookup.
        self.send_header(MARKER, token.replace("\r", "").replace("\n", ""))
        self.send_header("Connection", "close")
        self.end_headers()
        try:
            self.wfile.write(body)
        except (BrokenPipeError, ConnectionResetError):
            pass  # nginx may close its upstream after a phase-4 intervention.
        self.close_connection = True

    do_GET = do_POST = do_PUT = do_PATCH = do_DELETE = do_OPTIONS = handle_fixture


def quoted_path(path):
    text = str(path)
    if any(c in text for c in '\n\r\x00"$\\'):
        raise ValueError(f"unsupported configuration path: {text!r}")
    return '"' + text + '"'


def relocate(text, mappings):
    """Change only the path argument of known filesystem directives."""
    pattern = re.compile(r"^(\s*(?:Include|SecTmpDir|SecDataDir|SecUploadDir|SecUnicodeMapFile|SecAuditLog|SecDebugLog)\s+)(\S+)(.*)$")
    lines = []
    for line in text.splitlines(keepends=True):
        match = pattern.match(line.rstrip("\n"))
        if match:
            old = match[2].strip('"')
            for source, destination in mappings:
                if old == source or old.startswith(source + "/"):
                    relocated = str(destination) + old[len(source):]
                    # SecUnicodeMapFile in libmodsecurity3 rejects quotes;
                    # private temporary prefixes must therefore have no spaces.
                    quoted_path(relocated)  # Validate configuration metacharacters.
                    if any(c.isspace() for c in relocated):
                        raise ValueError("ModSecurity temporary paths must not contain whitespace")
                    line = match[1] + relocated + match[3] + ("\n" if line.endswith("\n") else "")
                    break
            else:
                raise ValueError(f"unmapped policy filesystem directive: {line.strip()}")
        lines.append(line)
    return "".join(lines)


def validate_prose_rule_inventory(repo, crs_dir, installed_version=None):
    """Fail when CRS adds or drops a rule that the form prose exclusions switch off by tag."""
    inventory = json.loads((repo / "scripts/waf/form-prose-rule-ids.json").read_text())
    if installed_version is not None:
        upstream_version = installed_version.split(":")[-1].split("-")[0]
        if upstream_version != inventory["crs_version"]:
            raise ValueError("installed CRS version differs from the reviewed prose rule inventory; review before upgrading")
    tags = {"attack-sqli", "attack-rce", "attack-injection-php", "attack-protocol", "attack-lfi", "attack-rfi"}
    if set(inventory["content_attack_tags"]) != tags:
        raise ValueError("Prose rule inventory must retain exactly the six existing prose attack families")
    actual = {str(level): [] for level in range(1, 5)}
    for source in (crs_dir / "rules").glob("*.conf"):
        for line in source.read_text().replace("\\\n", " ").splitlines():
            rule = re.match(r"^\s*SecRule\s+(\S+).*?\bid:(\d+)", line)
            if not rule or not any(v == "ARGS" or v.startswith("ARGS:") for v in rule[1].split("|")):
                continue
            rule_tags = set(re.findall(r"tag:'([^']+)'", line))
            if rule_tags & tags:
                levels = [tag.split("/")[1] for tag in rule_tags if tag.startswith("paranoia-level/")]
                if len(levels) != 1 or levels[0] not in actual:
                    raise ValueError("CRS prose rule has no supported paranoia level")
                actual[levels[0]].append(int(rule[2]))
    actual = {level: sorted(ids) for level, ids in actual.items()}
    expected = inventory["rules_by_paranoia_level"]
    if not any(actual.values()) or any(type(rule) is not int for ids in expected.values() for rule in ids) or expected != actual:
        raise ValueError("Prose rule inventory differs from installed CRS ARGS rules; review and regenerate before upgrading")
    return expected


def prepare_prefix(prefix, args):
    for name in ("logs", "state/tmp", "state/data", "nginx-body", "nginx-proxy", "nginx-fastcgi", "nginx-uwsgi", "nginx-scgi"):
        (prefix / name).mkdir(parents=True)
    sources = [
        (args.repo / "debian/assets/modsecurity", prefix / "policy"),
        (args.crs_dir, prefix / "crs"),
    ]
    hashes = {}
    for source, destination in sources:
        shutil.copytree(source, destination)
        for snapshot in sorted(destination.rglob("*")):
            if snapshot.is_file():
                hashes[str(source / snapshot.relative_to(destination))] = hashlib.sha256(snapshot.read_bytes()).hexdigest()
    for source, destination in ((args.crs_setup, prefix / "crs-setup.conf"), (args.unicode_map, prefix / "unicode.mapping")):
        shutil.copyfile(source, destination)
        hashes[str(source)] = hashlib.sha256(destination.read_bytes()).hexdigest()
    corpus_file = args.repo / "scripts/lib/clinical-prose-corpus.js"
    hashes[str(corpus_file)] = hashlib.sha256(corpus_file.read_bytes()).hexdigest()
    shutil.copyfile(corpus_file, prefix / "clinical-prose-corpus.js")
    validate_prose_rule_inventory(args.repo, prefix / "crs")
    inventory_file = args.repo / "scripts/waf/form-prose-rule-ids.json"
    hashes[str(inventory_file)] = hashlib.sha256(inventory_file.read_bytes()).hexdigest()
    mappings = [
        ("/etc/carlos-emr/modsecurity", prefix / "policy"),
        ("/usr/share/modsecurity-crs", prefix / "crs"),
        ("/etc/modsecurity/crs/crs-setup.conf", prefix / "crs-setup.conf"),
        ("/etc/nginx/unicode.mapping", prefix / "unicode.mapping"),
        ("/var/lib/carlos-emr/modsecurity", prefix / "state"),
        ("/var/log/carlos-emr/modsec", prefix / "logs"),
    ]
    # Only files in the actual Include graph need relocation. CRS also ships
    # unused Apache/honeypot examples with deliberately unrelated log paths.
    for conf in [*(prefix / "policy").glob("*.conf"), prefix / "crs-setup.conf", *(prefix / "crs/rules").glob("*.conf")]:
        conf.write_text(relocate(conf.read_text(), mappings))
    main = (prefix / "policy/main.conf").read_text()
    if re.findall(r"(?mi)^\s*SecRuleEngine\s+(\S+)", main) != ["On"]:
        raise ValueError("shipped main.conf must have exactly SecRuleEngine On")
    return {"source_sha256": hashes, "relocations": {s: str(d) for s, d in mappings}}


def nginx_config(prefix, args, port, upstream):
    q = lambda name: quoted_path(prefix / name)
    text = f"""load_module {quoted_path(args.module)};
daemon off;
master_process off;
pid {q('nginx.pid')};
error_log {q('logs/error.log')} info;
events {{ worker_connections 64; }}
http {{
    log_format harness '$http_x_waf_harness_id $status';
    access_log {q('logs/access.log')} harness;
    client_body_temp_path {q('nginx-body')};
    proxy_temp_path {q('nginx-proxy')};
    fastcgi_temp_path {q('nginx-fastcgi')};
    uwsgi_temp_path {q('nginx-uwsgi')};
    scgi_temp_path {q('nginx-scgi')};
    client_header_timeout {args.request_timeout}s;
    client_body_timeout {args.request_timeout}s;
    send_timeout {args.request_timeout}s;
    keepalive_timeout 0;
    server {{
        listen 127.0.0.1:{port};
        server_name harness.invalid;
        modsecurity on;
        modsecurity_transaction_id "$http_x_waf_harness_id";
        modsecurity_rules_file {q('policy/main.conf')};
        location / {{
            proxy_pass http://127.0.0.1:{upstream};
            proxy_http_version 1.1;
            proxy_set_header Host harness.invalid;
            proxy_set_header Connection close;
            proxy_connect_timeout {args.request_timeout}s;
            proxy_read_timeout {args.request_timeout}s;
            proxy_send_timeout {args.request_timeout}s;
        }}
    }}
}}
"""
    (prefix / "nginx.conf").write_text(text)


def read_since(path, offset=0):
    if not path.exists():
        return ""
    with path.open("rb") as stream:
        stream.seek(offset)
        return stream.read().decode("utf-8", errors="replace")


def audit_rules(audit, errors, token):
    rules = set()
    transactions = []
    decoder = json.JSONDecoder()
    # ModSecurity's serial JSON audit log writes one transaction per line. A
    # previous transaction may still be flushing when run_case snapshots its
    # byte offset: the next read then begins in that record, sometimes at a
    # quoted field that raw_decode accepts as a standalone string. Discard an
    # incomplete/malformed line, not all later complete records. Every poll
    # rereads from the same offset, so an unfinished final record is retried.
    # Keep support for concatenated complete documents on a single line too.
    for line in audit.splitlines():
        remaining = line.strip()
        while remaining:
            try:
                document, end = decoder.raw_decode(remaining)
            except ValueError:
                break
            remaining = remaining[end:].lstrip()
            if not isinstance(document, dict):
                continue
            tx = document.get("transaction")
            if not isinstance(tx, dict):
                continue
            request = tx.get("request", {})
            headers = request.get("headers", {}) if isinstance(request, dict) else {}
            identified = tx.get("unique_id") == token or (
                isinstance(headers, dict) and any(
                    isinstance(k, str) and k.lower() == HEADER.lower() and v == token
                    for k, v in headers.items()))
            if identified:
                transactions.append(tx)
                messages = tx.get("messages", [])
                if isinstance(messages, list):
                    for message in messages:
                        details = message.get("details", {}) if isinstance(message, dict) else {}
                        rule = details.get("ruleId") if isinstance(details, dict) else None
                        if rule is not None and str(rule).isdigit():
                            rules.add(str(rule))
    # Some connectors lose the audit response during phase-4 interruption.
    # Their error log is useful only with this exact transaction id.
    correlated = "\n".join(line for line in errors.splitlines() if f'[unique_id "{token}"]' in line)
    rules.update(re.findall(r'\[id "(\d+)"\]', correlated))
    return rules, transactions, correlated


def logged_withheld(case, audit):
    """The withheld texts that the audit log holds, by position: a report must not repeat them."""
    return [index for index, text in enumerate(case.withheld) if text in audit]


def assess(case, token, status, body, marker, error, receipts, rules):
    reasons = []
    expected = response_body(case, token)
    expected_receipt = {"method": case.method, "target": case.target, "body": case.body}
    if case.expect in ("allow", "outbound") and receipts != [expected_receipt]:
        reasons.append("upstream did not receive the exact request once")
    if case.forbidden_rules and rules.intersection(case.forbidden_rules):
        reasons.append("unexpected forbidden rule fired: " + ", ".join(sorted(rules.intersection(case.forbidden_rules))))
    if case.expect == "allow":
        if status != case.response_status or error or marker != token or body != expected:
            reasons.append("expected complete, exact upstream response with its unique marker")
        if rules & EVALUATION - {"980130"}:
            reasons.append("unexpected anomaly blocking evaluation")
    elif case.expect == "reject400":
        if not rules.intersection(case.signatures):
            reasons.append("missing expected signature: " + " or ".join(case.signatures))
        if status != 400 or error or receipts:
            reasons.append("expected phase-1 400 rejection before reaching upstream")
    else:
        if not rules.intersection(case.signatures):
            reasons.append("missing expected signature: " + " or ".join(case.signatures))
        if case.expect == "inbound":
            if status != 403 or error or receipts:
                reasons.append("expected inbound 403 before reaching upstream")
            if "949110" not in rules:
                reasons.append("missing inbound anomaly block 949110")
        else:
            if "959100" not in rules:
                reasons.append("missing outbound anomaly block 959100")
            sentinels = OUTBOUND_SENTINELS.get(case.response, ())
            if not sentinels or not all(sentinel in expected for sentinel in sentinels):
                reasons.append("outbound fixture lacks its expected sensitive signatures")
            # A dropped connection is insufficient if the sensitive content
            # already arrived, even when only the final JSON brace is missing.
            if any(sentinel in body for sentinel in sentinels):
                reasons.append("sensitive outbound fixture content reached the client")
            if body == expected or (status == 200 and not error):
                reasons.append("outbound payload was delivered without interruption")
    return reasons


def perform_request(port, case, token, timeout):
    status, body, marker, error = None, b"", "", ""
    conn = http.client.HTTPConnection("127.0.0.1", port, timeout=timeout)
    header_list = [
        ("Host", "harness.invalid"),
        (HEADER, token),
        ("User-Agent", "clinical-policy-harness/1.0"),
        ("Accept", "application/json"),
        ("Connection", "close"),
    ]
    payload = None
    has_custom_ct = any(name.lower() == "content-type" for name, _ in case.headers)
    if case.method != "GET":
        if not has_custom_ct:
            header_list.append(("Content-Type", case.request_content_type))
        encoding = "utf-8" if case.request_content_type.startswith("application/json") else "ascii"
        payload = case.body.encode(encoding)
        header_list.append(("Content-Length", str(len(payload))))
    header_list.extend(case.headers)
    try:
        # putrequest/putheader preserves duplicate headers (e.g. duplicate Content-Type)
        # as well as literal /../ and percent escapes in the request target.
        conn.putrequest(case.method, case.target, skip_host=True, skip_accept_encoding=True)
        for name, value in header_list:
            conn.putheader(name, value)
        conn.endheaders(payload)
        response = conn.getresponse()
        status = response.status
        marker = response.getheader(MARKER, "")
        body = response.read()
    except http.client.IncompleteRead as exc:
        body, error = exc.partial, f"IncompleteRead: {exc}"
    except (OSError, http.client.HTTPException) as exc:
        error = f"{type(exc).__name__}: {exc}"
    finally:
        conn.close()
    return status, body, marker, error


def run_case(prefix, server, port, case, token, args):
    server.fixtures[token] = case
    paths = {key: prefix / "logs" / name for key, name in
             (("audit", "modsec_audit.log"), ("error", "error.log"), ("access", "access.log"))}
    offsets = {key: path.stat().st_size if path.exists() else 0 for key, path in paths.items()}
    # The connector may finish writing the previous JSON transaction after we
    # snapshot its size. Starting mid-object can decode a string instead of a
    # transaction. Parse the complete stream and keep the existing token filter.
    offsets["audit"] = 0
    start = time.monotonic()
    status, body, marker, error = perform_request(port, case, token,
                                                max(args.request_timeout, case.response_budget_seconds or 0))
    request_elapsed = time.monotonic() - start
    deadline = time.monotonic() + args.evidence_timeout
    while True:
        logs = {key: read_since(path, offsets[key]) for key, path in paths.items()}
        rules, transactions, correlated = audit_rules(logs["audit"], logs["error"], token)
        finished = any(line.startswith(token + " ") for line in logs["access"].splitlines())
        if case.expect == "reject400":
            needs_block = not rules.intersection(case.signatures)
        else:
            needs_block = case.expect != "allow" and not rules.intersection({"949110", "959100"})
        if (finished and not needs_block) or time.monotonic() >= deadline:
            break
        time.sleep(0.02)
    receipts = server.receipts.get(token, [])
    reasons = assess(case, token, status, body, marker, error, receipts, rules)
    if case.response_budget_seconds is not None and request_elapsed > case.response_budget_seconds:
        reasons.append(f"response took {request_elapsed:.3f}s; budget {case.response_budget_seconds}s")
    if not finished:
        reasons.append("missing correlated nginx access-log completion")
    if case.withheld:
        # nginx writes the audit record beside the access-log line that ended the wait above.
        time.sleep(0.05)
        audit = read_since(paths["audit"])
        transactions = audit_rules(audit, "", token)[1]
        for index in logged_withheld(case, audit):
            reasons.append(f"the audit log holds withheld text {index + 1}")
        if case.recorded and not transactions:
            reasons.append("the audit log holds no record of the request")
        # Whoever looks for the reason of a refusal must find it somewhere.
        if case.expect in ("inbound", "reject400") and not transactions and "[error]" not in correlated:
            reasons.append("neither the audit log nor the error log shows the refusal")
    return {
        "case": asdict(case), "transaction_id": token, "passed": not reasons, "reasons": reasons,
        "status": status, "transport_error": error, "rules": sorted(rules),
        "response_body": body.decode("utf-8", errors="replace"), "upstream_marker": marker,
        "upstream_receipts": receipts, "audit_transactions": transactions,
        "correlated_error_log": correlated, "elapsed_seconds": round(time.monotonic() - start, 3),
    }


def stop_process(process):
    if process is not None and process.poll() is None:
        process.terminate()
        try:
            process.wait(timeout=3)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait(timeout=3)


def run_engine(prefix, args, cases, report):
    process = None
    server = None
    thread = None
    try:
        if args.check_config:
            port, upstream = 18080, 18081  # nginx -t does not open listeners.
        else:
            server = FixtureServer(args.request_timeout)
            upstream = server.server_port
            with socket.socket() as reservation:
                reservation.bind(("127.0.0.1", 0))
                port = reservation.getsockname()[1]
        report["ports"] = {"nginx": port, "upstream": upstream}
        nginx_config(prefix, args, port, upstream)
        command = [args.nginx, "-p", str(prefix) + "/", "-c", str(prefix / "nginx.conf"), "-e", str(prefix / "logs/error.log")]
        # Operator-selected nginx and private config paths; argv only, no shell or fixture HTTP input.
        result = subprocess.run(command + ["-t"], capture_output=True, text=True, timeout=args.startup_timeout, shell=False)  # nosemgrep: python.lang.security.audit.dangerous-subprocess-use-audit
        (prefix / "logs/config-test.log").write_text(result.stdout + result.stderr)
        if result.returncode:
            raise RuntimeError("nginx -t failed:\n" + result.stdout + result.stderr)
        if args.check_config:
            print("PASS nginx -t (shipped policy, filesystem/include relocation only; no listeners)")
            return 0
        thread = threading.Thread(target=server.serve_forever, kwargs={"poll_interval": 0.05}, daemon=True)
        thread.start()
        with (prefix / "logs/process.log").open("w") as output:
            # Same operator-selected executable/private config argv; no shell or fixture HTTP input.
            process = subprocess.Popen(command, stdout=output, stderr=subprocess.STDOUT, shell=False)  # nosemgrep: python.lang.security.audit.dangerous-subprocess-use-audit
        report["nginx_pid"] = process.pid
        readiness = Case("readiness", 0, "GET", "/carlos/harness-ready")
        token = "ready-" + uuid.uuid4().hex
        server.fixtures[token] = readiness
        deadline = time.monotonic() + args.startup_timeout
        while True:
            if process.poll() is not None:
                raise RuntimeError("nginx exited at startup:\n" + read_since(prefix / "logs/process.log") + read_since(prefix / "logs/error.log"))
            status, body, marker, error = perform_request(port, readiness, token, min(0.5, args.request_timeout))
            if status == 200 and marker == token and body == response_body(readiness, token) and not error:
                break
            if time.monotonic() >= deadline:
                raise RuntimeError(f"nginx readiness timed out: status={status}, error={error}\n" + read_since(prefix / "logs/error.log"))
            time.sleep(0.05)
        print(f"nginx pid={process.pid}, loopback ports nginx={port} upstream={upstream}; {len(cases)} cases", flush=True)
        run_id = uuid.uuid4().hex[:12]
        for number, case in enumerate(cases, 1):
            if process.poll() is not None:
                raise RuntimeError("nginx exited during the test run")
            result = run_case(prefix, server, port, case, f"waf-{run_id}-{number:04}", args)
            report["results"].append(result)
            label = "PASS" if result["passed"] else "FAIL"
            print(f"{label} {case.name}: status={result['status']} rules={','.join(result['rules']) or '-'}"
                  + ("; " + "; ".join(result["reasons"]) if result["reasons"] else ""), flush=True)
        failures = sum(not result["passed"] for result in report["results"])
        print(f"{len(cases) - failures}/{len(cases)} passed; {failures} failed. Policy harness only; no application integration tested.")
        return int(failures > 0)
    finally:
        stop_process(process)
        if server is not None:
            if thread is not None:
                server.shutdown()
                thread.join(timeout=2)
            server.server_close()
        report["cleanup"] = {"nginx_stopped": process is None or process.poll() is not None,
                             "upstream_stopped": thread is None or not thread.is_alive()}


class MechanicsTests(unittest.TestCase):
    def test_medication_exclusions_apply_only_to_declared_post_fields_and_keep_xss_inspection(self):
        policy = (ROOT / "debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf").read_text()
        sections = re.split(r"(?m)(?=^SecRule REQUEST_URI )", policy)
        common = {"attack-sqli", "attack-rce", "attack-injection-php", "attack-protocol", "attack-lfi", "attack-rfi"}
        routes = [
            ("1146", "/carlos/(?:formBPMHSave|formBPMHReview|formBPMHPrint)", {"form.note", "bpmhReportedMedication", "bpmhReportedUse", "bpmhInstruction"}),
            ("1147", "/carlos/(?:rx/addFavorite|carlosrx/addFavorite)", {"favoriteName"}),
            ("1112", "/carlos/(?:rx/saveFavorite|carlosrx/saveFavorite)", {"special", "customName", "favoriteName"}),
        ]
        for rule, route, approved_fields in routes:
            with self.subTest(rule=rule):
                block, = [part.split("\n\n", 1)[0] for part in sections if f'"id:{rule},' in part.split("\n\n", 1)[0]]
                self.assertIn('SecRule REQUEST_URI "@rx ^' + route + '(?:[;?]|$)"', block)
                self.assertIn(f'"id:{rule},phase:1,pass,nolog,chain"', block)
                self.assertIn('SecRule REQUEST_METHOD "@streq POST"', block)
                exclusions = re.findall(r"ctl:ruleRemoveTargetByTag=([^;]+);ARGS:([^,\"\s]+)", block)
                self.assertEqual(set(exclusions), {(tag, field) for tag in common for field in approved_fields})
                self.assertEqual(block.count("ctl:"), len(exclusions))

    def test_lab_upload_exclusion_covers_only_the_two_ciphertext_arguments_on_the_signed_route(self):
        # Rule 1085 (#6976). The signed route's `service` stays inspected, and the CML route, whose
        # `key` is a typed shared secret and not ciphertext, gets no exclusion at all.
        policy = (ROOT / "debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf").read_text()
        sections = [part.split("\n\n", 1)[0] for part in re.split(r"(?m)(?=^SecRule REQUEST_URI )", policy)]
        block, = [part for part in sections if '"id:1085,' in part]
        self.assertIn('SecRule REQUEST_URI "@rx ^/carlos/lab/newLabUpload(?:[;?]|$)"', block)
        self.assertIn('"id:1085,phase:1,pass,nolog,chain"', block)
        self.assertIn('SecRule REQUEST_METHOD "@streq POST"', block)
        by_tag = set(re.findall(r"ctl:ruleRemoveTargetByTag=([^;]+);([^,\"\s]+)", block))
        self.assertEqual(by_tag, {(tag, "ARGS:" + field) for tag in ("attack-sqli", "attack-xss", "attack-rce")
                                  for field in ("signature", "key")})
        self.assertEqual(re.findall(r"ctl:ruleRemoveTargetById=([^,\"\s]+)", block), ["921110;REQUEST_BODY"])
        self.assertEqual(block.count("ctl:"), len(by_tag) + 1)
        for part in sections:
            if '"id:1085,' not in part:
                self.assertNotIn("labupload", part.split("\n", 1)[0].lower(), "only rule 1085 may name a lab upload route")

    def test_csrf_token_gate_matches_exactly_the_wars_token_shape(self):
        # Rule 10150 exempts ARGS:CSRF-TOKEN only for a value shaped like CSRFGuard's token, which
        # Owasp.CsrfGuard.properties sizes with TokenLength. A TokenLength change must come with
        # the rule's: otherwise real tokens lose the exemption and paranoia 3+ scores every POST.
        props = (ROOT / "src/main/webapp/WEB-INF/Owasp.CsrfGuard.properties").read_text(encoding="utf-8")
        length = int(re.search(r"(?m)^org\.owasp\.csrfguard\.TokenLength=(\d+)\s*$", props).group(1))
        conf = (ROOT / "debian/assets/modsecurity/crs-overrides.conf").read_text(encoding="utf-8")
        pattern = re.search(r'(?m)^SecRule ARGS:CSRF-TOKEN "!@rx (\S+)"', conf).group(1)
        # PCRE's \z (end of subject) is Python's \Z.
        gate = re.compile(pattern.replace(r"\z", r"\Z"))

        def token(n):
            chars = ("QZ7K" * n)[:n]
            return "-".join(chars[i:i + 4] for i in range(0, n, 4))

        self.assertIsNotNone(gate.match(token(length)))
        for other in (token(length - 4), token(length + 4), token(length - 1), token(length + 1),
                      token(length).lower(), token(length) + "\n", token(length) + "-", "A", "ABCD-E"):
            self.assertIsNone(gate.match(other), other)

    def test_prose_inventory_matches_tagged_args_and_rejects_crs_drift(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "scripts/waf").mkdir(parents=True)
            rules = root / "crs/rules"
            rules.mkdir(parents=True)
            inventory = root / "scripts/waf/form-prose-rule-ids.json"
            manifest = {"crs_version": "3.3.8", "content_attack_tags": ["attack-sqli", "attack-rce", "attack-injection-php",
                                               "attack-protocol", "attack-lfi", "attack-rfi"],
                        "rules_by_paranoia_level": {"1": [942100], "2": [], "3": [], "4": []}}
            inventory.write_text(json.dumps(manifest))
            source = rules / "sample.conf"
            source.write_text("SecRule ARGS \"@rx sql\" \"id:942100,tag:'attack-sqli',tag:'paranoia-level/1'\"\n"
                              "SecRule ARGS \"@rx script\" \"id:941100,tag:'attack-xss'\"\n"
                              "SecRule REQUEST_HEADERS \"@rx protocol\" \"id:920100,tag:'attack-protocol'\"\n")
            self.assertEqual(validate_prose_rule_inventory(root, root / "crs"), manifest["rules_by_paranoia_level"])
            self.assertEqual(validate_prose_rule_inventory(root, root / "crs", "1:3.3.8-1ubuntu1"),
                             manifest["rules_by_paranoia_level"])
            with self.assertRaisesRegex(ValueError, "installed CRS version differs"):
                validate_prose_rule_inventory(root, root / "crs", "3.3.9-1")
            source.write_text(source.read_text() + "SecRule ARGS \"@rx sql\" \"id:942110,tag:'attack-sqli',tag:'paranoia-level/2'\"\n")
            with self.assertRaisesRegex(ValueError, "differs from installed CRS"):
                validate_prose_rule_inventory(root, root / "crs")
            manifest["content_attack_tags"].append("attack-xss")
            inventory.write_text(json.dumps(manifest))
            with self.assertRaisesRegex(ValueError, "six existing prose attack families"):
                validate_prose_rule_inventory(root, root / "crs")

    """Harness integrity tests, not substitutes for live security checks."""

    @staticmethod
    def fixture_exchange(token, fixtures, *, method="GET", body=b"", content_length=None):
        # Exercise the real HTTP parser and response writer without listeners.
        handler = FixtureHandler.__new__(FixtureHandler)
        headers = f"{method} /fixture HTTP/1.1\r\nHost: harness.invalid\r\n{HEADER}: {token}\r\n"
        if content_length is not None:
            headers += f"Content-Length: {content_length}\r\n"
        handler.rfile = io.BytesIO((headers + "\r\n").encode("ascii") + body)
        handler.wfile = io.BytesIO()
        handler.server = SimpleNamespace(fixtures=fixtures, receipts={})
        handler.handle_one_request()
        return handler.wfile.getvalue(), handler

    def test_fixture_marker_preserves_valid_registered_tokens(self):
        case = Case("fixture", 0, "GET", "/fixture")
        for token in ("ready-" + "a" * 32, "waf-0123456789ab-0001"):
            with self.subTest(token=token):
                response, handler = self.fixture_exchange(token, {token: case})
                headers, body = response.split(b"\r\n\r\n", 1)
                self.assertTrue(headers.startswith(b"HTTP/1.1 200 "))
                self.assertIn(f"{MARKER}: {token}".encode("ascii"), headers.split(b"\r\n"))
                self.assertEqual(body, response_body(case, token))
                self.assertEqual(handler.server.receipts, {
                    token: [{"method": "GET", "target": "/fixture", "body": ""}],
                })
        response, handler = self.fixture_exchange("unknown-token", {})
        self.assertTrue(response.startswith(b"HTTP/1.1 418 "))
        self.assertNotIn(MARKER.encode("ascii"), response)
        self.assertEqual(handler.server.receipts, {})

    def test_fixture_marker_rejects_hostile_and_folded_headers(self):
        case = Case("fixture", 0, "GET", "/fixture")
        tokens = ("", "waf_test", "waf test", "a" * 81, "waf-test\x00", "waf-test\x7f",
                  "waf-test\r\n X-Injected: yes", "waf-test\r\n\tX-Injected: yes",
                  "waf-test\n X-Injected: yes", "waf-test\r X-Injected: yes")
        for token in tokens:
            with self.subTest(token=token):
                # Register even the hostile key: membership alone must not
                # allow a folded header to reach the response or a receipt.
                response, handler = self.fixture_exchange(token, {token: case})
                self.assertEqual(handler.headers.get(HEADER), token)
                self.assertTrue(response.startswith(b"HTTP/1.1 418 "))
                self.assertNotIn(MARKER.encode("ascii"), response)
                self.assertNotIn(b"X-Injected", response)
                self.assertEqual(handler.server.receipts, {})

    def test_fixture_rejects_invalid_and_oversized_content_lengths(self):
        case = Case("fixture", 0, "POST", "/fixture")
        for length, status in (("invalid", 400), ("", 400), ("-1", 400), ("1.5", 400),
                               ("+1", 400), ("1_0", 400), ("1e3", 400), ("1048577", 413)):
            with self.subTest(length=length):
                response, handler = self.fixture_exchange(
                    "fixture-id", {"fixture-id": case}, method="POST",
                    content_length=length, body=b"not-consumed",
                )
                self.assertTrue(response.startswith(f"HTTP/1.1 {status} ".encode("ascii")))
                self.assertNotIn(MARKER.encode("ascii"), response)
                self.assertEqual(handler.server.receipts, {})
                self.assertEqual(handler.rfile.read(), b"not-consumed")

    def test_non_ascii_receipt_cannot_match_literal_ascii_escapes(self):
        token = "fixture-id"
        for payload in (b"comment=\xff", "comment=café".encode("utf-8")):
            with self.subTest(payload=payload):
                escaped = payload.decode("ascii", errors="backslashreplace")
                case = Case("fixture", 0, "POST", "/fixture", body=escaped)
                response, handler = self.fixture_exchange(
                    token, {token: case}, method="POST", body=payload, content_length=str(len(payload)),
                )
                self.assertTrue(response.startswith(b"HTTP/1.1 200 "))
                self.assertEqual(response.split(b"\r\n\r\n", 1)[1], response_body(case, token))
                receipts = handler.server.receipts[token]
                self.assertEqual(receipts[0]["body"], escaped)
                reasons = assess(case, token, 200, response_body(case, token), token, "", receipts, set())
                self.assertIn("upstream did not receive the exact request once", reasons)
                literal = escaped.encode("ascii")
                response, handler = self.fixture_exchange(
                    token, {token: case}, method="POST", body=literal, content_length=str(len(literal)),
                )
                self.assertTrue(response.startswith(b"HTTP/1.1 200 "))
                self.assertNotEqual(receipts, handler.server.receipts[token])
                self.assertFalse(assess(case, token, 200, response_body(case, token), token, "",
                                        handler.server.receipts[token], set()))

    def test_relocation_changes_only_filesystem_arguments(self):
        source = '# Include /etc/site/nope\nSecRuleEngine On\nInclude /etc/site/rules.conf\nSecUnicodeMapFile /etc/site/map 20127\nSecAction "id:1,setvar:tx.score=5"\n'
        relocated = relocate(source, [("/etc/site", Path("/tmp/snapshot"))])
        self.assertEqual(relocated, source.replace('Include /etc/site/rules.conf', 'Include /tmp/snapshot/rules.conf').replace('SecUnicodeMapFile /etc/site/map', 'SecUnicodeMapFile /tmp/snapshot/map'))
        with self.assertRaises(ValueError):
            relocate("SecAuditLog /production/audit\n", [])

    def test_run_case_reads_complete_audit_transactions_after_delayed_write(self):
        case = Case("delayed-audit", 0, "GET", "/fixture")
        token = "current-audit"
        server = SimpleNamespace(fixtures={}, receipts={})
        args = SimpleNamespace(request_timeout=1, evidence_timeout=0)
        with tempfile.TemporaryDirectory() as directory:
            prefix = Path(directory)
            (prefix / "logs").mkdir()
            audit = prefix / "logs/modsec_audit.log"
            # The next read would start at a JSON string in the previous object.
            audit.write_text('{"transaction":{')

            def finish_request(*unused):
                with audit.open("a") as stream:
                    stream.write('"unique_id":"previous"}}\n')
                    stream.write(json.dumps({"transaction": {"unique_id": token}}))
                (prefix / "logs/access.log").write_text(token + " 200\n")
                server.receipts[token] = [{"method": "GET", "target": case.target, "body": ""}]
                return 200, response_body(case, token), token, ""

            with patch(__name__ + ".perform_request", side_effect=finish_request):
                result = run_case(prefix, server, 1, case, token, args)
            self.assertEqual(result["audit_transactions"], [{"unique_id": token}])

    def test_withheld_text_in_the_audit_log_fails_a_case_without_being_repeated(self):
        case = Case("withheld", 0, "GET", "/fixture", withheld=("FAKEfirst", "FAKEsecond"))
        server = SimpleNamespace(fixtures={}, receipts={})
        args = SimpleNamespace(request_timeout=1, evidence_timeout=0)
        for logged, expected in (("nothing", []), ("FAKEsecond", ["the audit log holds withheld text 2"])):
            with self.subTest(logged=logged), tempfile.TemporaryDirectory() as directory:
                prefix = Path(directory)
                (prefix / "logs").mkdir()

                def finish_request(*unused):
                    (prefix / "logs/modsec_audit.log").write_text(
                        json.dumps({"transaction": {"unique_id": "t", "request": {"uri": "/x?y=" + logged}}}) + "\n")
                    (prefix / "logs/access.log").write_text("t 200\n")
                    server.receipts["t"] = [{"method": "GET", "target": case.target, "body": ""}]
                    return 200, response_body(case, "t"), "t", ""

                with patch(__name__ + ".perform_request", side_effect=finish_request):
                    result = run_case(prefix, server, 1, case, "t", args)
                self.assertEqual(result["reasons"], expected)

    def test_audit_and_error_evidence_are_transaction_scoped(self):
        def tx(token, rule):
            return json.dumps({"transaction": {"request": {"headers": {HEADER: token}}, "messages": [{"details": {"ruleId": rule}}]}})
        audit = tx("old", "931100") + "\n" + tx("current", "941100")
        errors = '[id "949110"] [unique_id "old"]\n[id "959100"] [unique_id "current"]'
        rules, transactions, _ = audit_rules(audit, errors, "current")
        self.assertEqual(rules, {"941100", "959100"})
        self.assertEqual(len(transactions), 1)

    def test_audit_offset_inside_previous_record_does_not_hide_current_transaction(self):
        old = json.dumps({"transaction": {"unique_id": "old", "messages": [
            {"details": {"ruleId": "931100"}}], "request": {"headers": {HEADER: "old"}}}})
        current = json.dumps({"transaction": {"unique_id": "current", "messages": [
            {"details": {"ruleId": "941100"}}]}})
        for offset in range(len(old) + 1):
            with self.subTest(offset=offset):
                rules, transactions, _ = audit_rules(old[offset:] + "\n" + current + "\n", "", "current")
                self.assertEqual(rules, {"941100"})
                self.assertEqual([tx["unique_id"] for tx in transactions], ["current"])

    def test_partial_audit_tail_is_retried_without_borrowing_unrelated_rules(self):
        current = json.dumps({"transaction": {"unique_id": "current", "messages": [
            {"details": {"ruleId": "941100"}}]}})
        for end in range(1, len(current)):
            with self.subTest(end=end):
                self.assertEqual(audit_rules(current[:end], '[id "949110"] [unique_id "old"]', "current")[:2],
                                 (set(), []))
        rules, transactions, _ = audit_rules(current + "\n", "", "current")
        self.assertEqual(rules, {"941100"})
        self.assertEqual(len(transactions), 1)

    def test_nonobject_and_malformed_audit_envelopes_cannot_supply_rule_evidence(self):
        malformed = ["field", None, 42, [], {"transaction": "current"},
                     {"transaction": {"request": "current", "messages": [{"details": {"ruleId": "931100"}}]}},
                     {"transaction": {"request": {"headers": [HEADER, "current"]},
                                      "messages": [{"details": {"ruleId": "931100"}}]}}]
        audit = "\n".join(json.dumps(document) for document in malformed)
        rules, transactions, _ = audit_rules(audit, '[id "949110"] [unique_id "current-other"]', "current")
        self.assertEqual(rules, set())
        self.assertEqual(transactions, [])
        # Invalid message shapes on a correlated record must not crash or turn
        # arbitrary values into signature ids that could make a denial pass.
        for messages in ("931100", [{"details": "931100"}], ["931100"], [{"details": {"ruleId": {"id": "931100"}}}]):
            with self.subTest(messages=messages):
                malformed_tx = json.dumps({"transaction": {"unique_id": "current", "messages": messages}})
                self.assertEqual(audit_rules(malformed_tx, "", "current")[0], set())

    def test_concatenated_audit_documents_keep_exact_transaction_correlation(self):
        documents = [json.dumps({"transaction": {"unique_id": token, "messages": [
            {"details": {"ruleId": rule}}]}}) for token, rule in (("old", "931100"), ("current", "941100"))]
        rules, transactions, _ = audit_rules("".join(documents), "", "current")
        self.assertEqual(rules, {"941100"})
        self.assertEqual(len(transactions), 1)

    def test_false_block_and_unrelated_signature_cannot_pass(self):
        case = Case("blocked", 0, "POST", RX, expect="inbound", signatures=("931100",))
        self.assertTrue(assess(case, "id", 404, b"", "", "", [], {"931100", "949110"}))
        self.assertTrue(assess(case, "id", 403, b"", "", "", [], {"941100", "949110"}))
        self.assertTrue(assess(case, "id", 403, b"", "", "", [], {"931100"}))
        self.assertFalse(assess(case, "id", 403, b"", "", "", [], {"931100", "949110"}))

    def test_phase_four_requires_block_and_missing_payload(self):
        case = Case("outbound", 0, "GET", TICKLERS, expect="outbound", signatures=("953120",), response="clinical", text="<?")
        receipt = [{"method": "GET", "target": TICKLERS, "body": ""}]
        rules = {"953120", "959100"}
        self.assertTrue(assess(case, "id", 200, response_body(case, "id"), "id", "", receipt, rules))
        self.assertTrue(assess(case, "id", None, b"", "", "timeout", receipt, set()))
        self.assertFalse(assess(case, "id", 200, b"", "id", "IncompleteRead", receipt, rules))

    def test_truncated_sensitive_response_cannot_pass(self):
        receipt = [{"method": "POST", "target": VITALS, "body": ""}]
        for response, signature in (("clinical", "953120"), ("sql", "951230"), ("java", "952110")):
            case = Case("outbound", 0, "POST", VITALS, expect="outbound", signatures=(signature,),
                        response=response, text="Wound <?> follow up.")
            rules = {signature, "959100"}
            # The old check accepted this: almost all of the fixture arrived,
            # with a transport interruption and otherwise valid WAF evidence.
            fragments = [response_body(case, "id")[:-1], *OUTBOUND_SENTINELS[response]]
            for fragment in fragments:
                with self.subTest(response=response, fragment=fragment):
                    reasons = assess(case, "id", 200, fragment, "id", "IncompleteRead", receipt, rules)
                    self.assertIn("sensitive outbound fixture content reached the client", reasons)

    def test_outbound_requires_exact_request_once(self):
        case = Case("outbound", 0, "POST", VITALS, body="comment=Routine", expect="outbound",
                    signatures=("953120",), response="clinical", text="<?")
        receipt = {"method": "POST", "target": VITALS, "body": "comment=Routine"}
        rules = {"953120", "959100"}
        self.assertFalse(assess(case, "id", 200, b"", "id", "IncompleteRead", [receipt], rules))
        wrong = [[], [receipt, receipt], [{**receipt, "method": "GET"}],
                 [{**receipt, "target": VITALS + "Evil"}], [{**receipt, "body": "comment=Changed"}]]
        for receipts in wrong:
            with self.subTest(receipts=receipts):
                reasons = assess(case, "id", 200, b"", "id", "IncompleteRead", receipts, rules)
                self.assertIn("upstream did not receive the exact request once", reasons)

    def test_outbound_fixture_must_exercise_sensitive_signature(self):
        case = Case("empty-php-fixture", 0, "GET", TICKLERS, expect="outbound", signatures=("953120",),
                    response="clinical", text="Routine follow up.")
        receipt = [{"method": "GET", "target": TICKLERS, "body": ""}]
        reasons = assess(case, "id", 200, b"", "id", "IncompleteRead", receipt, {"953120", "959100"})
        self.assertIn("outbound fixture lacks its expected sensitive signatures", reasons)

    def test_allow_requires_exact_upstream_and_response(self):
        case = Case("ok", 0, "GET", TICKLERS + "?q=..%2F")
        receipt = [{"method": "GET", "target": case.target, "body": ""}]
        self.assertFalse(assess(case, "id", 200, response_body(case, "id"), "id", "", receipt, set()))
        self.assertTrue(assess(case, "id", 200, response_body(case, "id"), "id", "", [], set()))

    def test_reject400_and_forbidden_rules_enforce_early_denial(self):
        case = Case("ambiguous-ct", 6678, "POST", "/carlos/ws/rs/status", body="a=1",
                    expect="reject400", signatures=("10090",), forbidden_rules=("200002",))
        self.assertFalse(assess(case, "id", 400, b"", "", "", [], {"10090"}))
        self.assertTrue(assess(case, "id", 403, b"", "", "", [], {"10090"}))
        self.assertTrue(assess(case, "id", 400, b"", "", "", [], {"920620"}))
        self.assertTrue(assess(case, "id", 400, b"", "", "", [], {"10090", "200002"}))
        self.assertTrue(assess(case, "id", 400, b"", "", "", [{"method": "POST", "target": case.target, "body": "a=1"}], {"10090"}))

    def test_main_conf_enforces_unambiguous_content_type_before_body_processors(self):
        conf = (ROOT / "debian/assets/modsecurity/main.conf").read_text(encoding="utf-8")
        pos_10090 = conf.index("id:10090,")
        pos_10091 = conf.index("id:10091,")
        pos_200000 = conf.index("id:200000,")
        pos_200001 = conf.index("id:200001,")
        self.assertLess(pos_10090, pos_200000)
        self.assertLess(pos_10091, pos_200000)
        self.assertLess(pos_200000, pos_200001)
        self.assertEqual(conf.count("setvar:'tx.carlos_ct_malformed=1'"), 2)
        self.assertEqual(conf.count('SecRule &TX:carlos_ct_malformed "@eq 0" "t:none,chain"'), 2)


def positive_int(value):
    number = int(value)
    if not 1 <= number <= 60:
        raise argparse.ArgumentTypeError("must be an integer from 1 through 60")
    return number


def parse_args(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--self-test", action="store_true", help="test harness mechanics without listeners or host dependencies")
    mode.add_argument("--check-config", action="store_true", help="run isolated nginx -t without listeners")
    mode.add_argument("--check-inventory", action="store_true", help="validate installed CRS version and rule inventory without nginx or Node")
    mode.add_argument("--list-cases", action="store_true", help="list the selected cases without listeners")
    parser.add_argument("--repo", type=Path, default=ROOT)
    parser.add_argument("--nginx", default=shutil.which("nginx") or "/usr/sbin/nginx")
    parser.add_argument("--node", default=shutil.which("node") or "node")
    parser.add_argument("--module", type=Path, default=Path("/usr/lib/nginx/modules/ngx_http_modsecurity_module.so"))
    parser.add_argument("--crs-dir", type=Path, default=Path("/usr/share/modsecurity-crs"))
    parser.add_argument("--crs-setup", type=Path, default=Path("/etc/modsecurity/crs/crs-setup.conf"))
    parser.add_argument("--unicode-map", type=Path, default=Path("/etc/nginx/unicode.mapping"))
    parser.add_argument("--evidence-dir", type=Path)
    parser.add_argument("--case", action="append", default=[], help="run names containing this text; repeat for OR (default: all)")
    parser.add_argument("--request-timeout", type=positive_int, default=3)
    parser.add_argument("--startup-timeout", type=positive_int, default=15)
    parser.add_argument("--evidence-timeout", type=positive_int, default=1)
    return parser.parse_args(argv)


def main(argv=None):
    args = parse_args(argv)
    if args.self_test:
        suite = unittest.defaultTestLoader.loadTestsFromTestCase(MechanicsTests)
        return 0 if unittest.TextTestRunner(verbosity=2).run(suite).wasSuccessful() else 1
    for name in ("repo", "module", "crs_dir", "crs_setup", "unicode_map", "evidence_dir"):
        path = getattr(args, name)
        if path is not None:
            setattr(args, name, path.resolve())
    report = {"results": [], "scope": "nginx/ModSecurity/CRS policy against a fixture upstream; no real application", "filters": args.case}
    exit_code = 2
    try:
        if args.check_inventory:
            # Fixed package query, never a shell command or request-derived path.
            version = subprocess.run(  # nosemgrep: python.lang.security.audit.dangerous-subprocess-use-audit
                ["dpkg-query", "-W", "-f=${Version}", "modsecurity-crs"],
                capture_output=True, text=True, timeout=5, check=True, shell=False,
            ).stdout.strip()
            validate_prose_rule_inventory(args.repo, args.crs_dir, version)
            print("PASS installed CRS version and prose rule inventory")
            return 0
        if args.evidence_dir:
            args.evidence_dir.mkdir(parents=True, exist_ok=True, mode=0o700)
            if any(args.evidence_dir.iterdir()):
                raise ValueError("--evidence-dir must be empty (existing evidence is never overwritten)")
        phrases, corpus = load_corpus(args.node, args.repo)
        cases = build_cases(phrases, corpus, args.repo)
        if args.case:
            cases = [case for case in cases if any(fragment in case.name for fragment in args.case)]
        if not cases:
            raise ValueError("no cases selected")
        if args.list_cases:
            for case in cases:
                print(f"{case.name}\t#{case.issue}\t{case.expect}\t{case.method} {case.target.split('?')[0]}")
            print(f"{len(cases)} cases")
            return 0
        with tempfile.TemporaryDirectory(prefix="carlos-waf-policy-") as temporary:
            prefix = Path(temporary)
            try:
                report.update(prepare_prefix(prefix, args))
                # Operator-selected local nginx executable with a fixed flag; no shell or fixture HTTP input.
                version = subprocess.run([args.nginx, "-V"], capture_output=True, text=True, timeout=5, shell=False)  # nosemgrep: python.lang.security.audit.dangerous-subprocess-use-audit
                report["nginx_version"] = version.stdout + version.stderr
                report["module"] = {"path": str(args.module), "sha256": hashlib.sha256(args.module.read_bytes()).hexdigest()}
                report["corpus"] = phrases
                exit_code = run_engine(prefix, args, cases, report)
            except KeyboardInterrupt:
                report["error"] = "interrupted"
                exit_code = 130
            except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as exc:
                report["error"] = str(exc)
                print(f"ERROR: {exc}", file=sys.stderr)
                exit_code = 2
            finally:
                report["exit_code"] = exit_code
                (prefix / "report.json").write_text(json.dumps(report, indent=2) + "\n")
                if args.evidence_dir:
                    shutil.copytree(prefix, args.evidence_dir, dirs_exist_ok=True)
                    print(f"Evidence: {args.evidence_dir}", flush=True)
    except (OSError, ValueError, subprocess.SubprocessError) as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 2
    return exit_code


if __name__ == "__main__":
    def interrupt(_signum, _frame):
        raise KeyboardInterrupt

    signal.signal(signal.SIGTERM, interrupt)
    sys.exit(main())
