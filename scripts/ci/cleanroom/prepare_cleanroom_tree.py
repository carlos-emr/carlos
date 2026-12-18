#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Reproducible single-commit orphan CLEAN_BASE_SHA generator for Clean-Room v2 (F1/F5/F6).

Builds a zero-history orphan Git repository at `--out-dir` from `--source-repo`:
  1. Deletes all 65 Track 1 targets, F1 target-leaking docs/configs/fixtures, 40 quarantined
     guardrail tests (19 Java + 14 Node + 7 Python), and all programmatically discovered
     target-coupled Java tests under src/test/java/.
  2. Strips the 9 target JSPs from src/test/resources/policy/jsp-raw-scriptlet-baseline.txt.
  3. Redacts Tier C references in shared XML/build/comment files without breaking Tier A URLs/tables.
  4. Emits ZERO legacy-named stubs for all 22 Tier C classes, neutral Spring/Struts/Servlet
     placeholders under io.github.carlos_emr.carlos.cleanroom, and minimal body-free Tier B
     ABI stubs (declarations only, zero legacy comments/bodies) for the 29 Tier B classes.
  5. Enforces a word-boundary (`\\b`) zero-hit Tier C grep gate across every file in CLEAN_BASE_SHA.
  6. Writes clean-base-manifest.json and creates a single orphan commit (zero git history).
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR.parent) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR.parent))

from cleanroom.inventory import (  # noqa: E402
    F1_EXCISED_EXACT_PATHS,
    F1_EXCISED_PREFIXES,
    QUARANTINED_JAVA_TESTS,
    QUARANTINED_NODE_TESTS,
    QUARANTINED_PYTHON_TESTS,
    TARGET_JSPS_IN_RAW_SCRIPTLET_BASELINE,
    TIER_A_SERVLET_URL_ALLOWLIST_PATHS,
    TIER_A_SQL_TABLE_ALLOWLIST_PREFIXES,
    TIER_B_CLASSES,
    TIER_C_CLASSES,
    TRACK1_TARGETS,
)

CARLOS_HEADER = """/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * Clean-Room v2 ABI placeholder/stub (zero legacy implementation).
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
"""

NEUTRAL_PLACEHOLDERS: dict[str, str] = {
    "src/main/java/io/github/carlos_emr/carlos/cleanroom/CleanRoomPendingAction.java": CARLOS_HEADER
    + """package io.github.carlos_emr.carlos.cleanroom;

import org.apache.struts2.ActionSupport;

public class CleanRoomPendingAction extends ActionSupport {
    private static final long serialVersionUID = 1L;

    @Override
    public String execute() {
        throw new UnsupportedOperationException("Clean-Room v2 pending batch implementation");
    }
}
""",
    "src/main/java/io/github/carlos_emr/carlos/cleanroom/CleanRoomPendingServlet.java": CARLOS_HEADER
    + """package io.github.carlos_emr.carlos.cleanroom;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

public class CleanRoomPendingServlet extends HttpServlet {
    private static final long serialVersionUID = 1L;

    @Override
    protected void service(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        resp.sendError(HttpServletResponse.SC_NOT_IMPLEMENTED, "Clean-Room v2 pending batch implementation");
    }
}
""",
    "src/main/java/io/github/carlos_emr/carlos/cleanroom/CleanRoomPendingClinicNbrDao.java": CARLOS_HEADER
    + """package io.github.carlos_emr.carlos.cleanroom;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao;
import io.github.carlos_emr.carlos.commn.model.ClinicNbr;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class CleanRoomPendingClinicNbrDao extends AbstractDaoImpl<ClinicNbr> implements ClinicNbrDao {
    public CleanRoomPendingClinicNbrDao() {
        super(ClinicNbr.class);
    }

    @Override
    public List<ClinicNbr> findAll() {
        throw new UnsupportedOperationException("Clean-Room v2 pending batch implementation");
    }

    @Override
    public Integer removeEntry(Integer id) {
        throw new UnsupportedOperationException("Clean-Room v2 pending batch implementation");
    }

    @Override
    public Integer addEntry(String nbrValue, String nbrString) {
        throw new UnsupportedOperationException("Clean-Room v2 pending batch implementation");
    }
}
""",
    "src/main/java/io/github/carlos_emr/carlos/cleanroom/CleanRoomPendingProviderLabRoutingDao.java": CARLOS_HEADER
    + """package io.github.carlos_emr.carlos.cleanroom;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import java.util.Date;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class CleanRoomPendingProviderLabRoutingDao extends AbstractDaoImpl<ProviderLabRoutingModel>
        implements ProviderLabRoutingDao {
    public CleanRoomPendingProviderLabRoutingDao() {
        super(ProviderLabRoutingModel.class);
    }

    private static UnsupportedOperationException pending() {
        return new UnsupportedOperationException("Clean-Room v2 pending batch implementation");
    }

    @Override public List<ProviderLabRoutingModel> findByLabNoAndLabTypeAndProviderNo(int labNo, String labType, String providerNo) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> getProviderLabRoutingDocuments(Integer labNo) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> getProviderLabRoutingForLabProviderType(Integer labNo, String providerNo, String labType) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> getProviderLabRoutingForLabAndType(Integer labNo, String labType) { throw pending(); }
    @Override public void updateStatus(Integer labNo, String labType) { throw pending(); }
    @Override public ProviderLabRoutingModel findByLabNo(int labNo) { throw pending(); }
    @Override public ProviderLabRoutingModel findByLabNoAndLabType(int labNo, String labType) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> findAllLabGroups(Integer labNo) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> findAllLabsByLabNoAndLabType(Integer labNo, String labType) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> findByStatusANDLabNoType(Integer labNo, String labType, String status) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> findByProviderNo(String providerNo, String status) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> findByLabNoTypeAndStatus(int labId, String labType, String status) { throw pending(); }
    @Override public List<Integer> findLastRoutingIdGroupedByProviderAndCreatedByDocCreator(String docCreator) { throw pending(); }
    @Override public List<Object[]> findProviderAndLabRoutingById(Integer id) { throw pending(); }
    @Override public List<Object[]> findProviderAndLabRoutingByIdAndLabType(Integer id, String labType) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> findByLabNoIncludingPotentialDuplicates(Integer labNo) { throw pending(); }
    @Override public List<Object[]> getProviderLabRoutings(Integer labNo, String labType, String status) { throw pending(); }
    @Override public List<Object[]> findMdsResultResultDataByManyThings(String status, String providerNo, String patientLastName, String patientFirstName, String patientHealthNumber) { throw pending(); }
    @Override public List<Object[]> findMdsResultResultDataByDemoId(String demographicNo) { throw pending(); }
    @Override public List<Object[]> findMdsResultResultDataByDemographicNoAndLabNoAndStatus(Integer demographicNo, String patientLastName, String patientFirstName, String patientHealthNumber, String status) { throw pending(); }
    @Override public List<Object[]> findMdsResultResultDataByDemographicNoAndLabNoAndStatusAndLabType(Integer demographicNo, String patientLastName, String patientFirstName, String patientHealthNumber, String status, String labType) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> findByProviderNoAndLabNoAndLabType(String providerNo, Integer labNo, String labType) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> findByLabNoAndLabTypeAndStatus(Integer labNo, String labType, String status) { throw pending(); }
    @Override public List<Object[]> findHl7InfoForRoutingsAndDemographicId(Integer demographicNo, String labType) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> findByProviderNoAndLabType(String providerNo, String labType) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> findRoutingForUpdate(Integer labNo, String labType) { throw pending(); }
    @Override public void acquireLabRoutingLock(Integer labNo, String labType) { throw pending(); }
    @Override public int transitionNewRoutingRows(Integer labNo, String labType, String status, String comment, Date timestamp) { throw pending(); }
}
""",
    "src/main/java/io/github/carlos_emr/carlos/cleanroom/CleanRoomPendingInboxResultsDao.java": CARLOS_HEADER
    + """package io.github.carlos_emr.carlos.cleanroom;

import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import java.util.ArrayList;
import java.util.Date;
import org.springframework.stereotype.Repository;

@Repository("inboxResultsDao")
public class CleanRoomPendingInboxResultsDao implements InboxResultsDao {
    private static UnsupportedOperationException pending() {
        return new UnsupportedOperationException("Clean-Room v2 pending batch implementation");
    }

    @Override
    public ArrayList<LabResultData> populateDocumentResultsData(String providerNo, String demographicNo,
            String patientFirstName, String patientLastName, String patientHealthNumber, String status,
            boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal) {
        throw pending();
    }

    @Override
    public ArrayList<LabResultData> populateDocumentResultsData(String providerNo, String demographicNo,
            String patientFirstName, String patientLastName, String patientHealthNumber, String status,
            boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal,
            Date startDate, Date endDate) {
        throw pending();
    }

    @Override
    public ArrayList<LabResultData> populateDocumentResultsData(String providerNo, String demographicNo,
            String patientFirstName, String patientLastName, String patientHealthNumber, String status,
            boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal,
            Date startDate, Date endDate, String inboxDateSearchType) {
        throw pending();
    }

    @Override
    public ArrayList<LabResultData> populateDocumentResultsData(String providerNo, String demographicNo,
            String patientFirstName, String patientLastName, String patientHealthNumber, String status,
            boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal,
            Date startDate, Date endDate, String inboxDateSearchType, Date acknowledgedSince) {
        throw pending();
    }

    @Override
    public InboxDocumentResults readDocumentResults(String providerNo, String demographicNo,
            String patientFirstName, String patientLastName, String patientHealthNumber, String status,
            boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal,
            Date startDate, Date endDate, String inboxDateSearchType, Date acknowledgedSince) {
        throw pending();
    }
}
""",
}

TIER_C_CLASS_REPLACEMENTS: dict[str, str] = {
    # 9 Struts actions -> neutral CleanRoomPendingAction
    "io.github.carlos_emr.carlos.billings.ca.on.web.BillingLegacyReport2Action":
        "io.github.carlos_emr.carlos.cleanroom.CleanRoomPendingAction",
    "io.github.carlos_emr.carlos.billings.ca.on.web.MoveMohFiles2Action":
        "io.github.carlos_emr.carlos.cleanroom.CleanRoomPendingAction",
    "io.github.carlos_emr.carlos.lab.ca.all.pageUtil.CreateLabLabel2Action":
        "io.github.carlos_emr.carlos.cleanroom.CleanRoomPendingAction",
    "io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EctConsultationFormFax2Action":
        "io.github.carlos_emr.carlos.cleanroom.CleanRoomPendingAction",
    "io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EctConsultationFormRequestPrintAction22Action":
        "io.github.carlos_emr.carlos.cleanroom.CleanRoomPendingAction",
    "io.github.carlos_emr.carlos.documentManager.actions.DocumentUpload2Action":
        "io.github.carlos_emr.carlos.cleanroom.CleanRoomPendingAction",
    "io.github.carlos_emr.carlos.documentManager.actions.SplitDocument2Action":
        "io.github.carlos_emr.carlos.cleanroom.CleanRoomPendingAction",
    "io.github.carlos_emr.carlos.hospitalReportManager.HRMDisplayReport2Action":
        "io.github.carlos_emr.carlos.cleanroom.CleanRoomPendingAction",
    "io.github.carlos_emr.carlos.hospitalReportManager.HRMModifyDocument2Action":
        "io.github.carlos_emr.carlos.cleanroom.CleanRoomPendingAction",
    # 2 web.xml servlets -> neutral CleanRoomPendingServlet
    "io.github.carlos_emr.carlos.eform.util.EFormImageViewForPdfGenerationServlet":
        "io.github.carlos_emr.carlos.cleanroom.CleanRoomPendingServlet",
    "io.github.carlos_emr.carlos.eform.util.EFormSignatureViewForPdfGenerationServlet":
        "io.github.carlos_emr.carlos.cleanroom.CleanRoomPendingServlet",
    # InboxResultsDaoImpl bean -> neutral CleanRoomPendingInboxResultsDao
    "io.github.carlos_emr.carlos.commn.dao.InboxResultsDaoImpl":
        "io.github.carlos_emr.carlos.cleanroom.CleanRoomPendingInboxResultsDao",
}

COMMENT_REDACTION_FILES: tuple[str, ...] = (
    "docs/billing-ontario-module.md",
    "pom.xml",
    ".github/spotbugs/spotbugs-exclude.xml",
    "src/main/webapp/WEB-INF/classes/struts-billing.xml",
    "src/main/webapp/WEB-INF/classes/struts-lab.xml",
    "src/main/webapp/WEB-INF/classes/struts-encounter.xml",
    "src/main/webapp/WEB-INF/classes/struts-document.xml",
    "src/main/resources/applicationContext.xml",
    "src/test/resources/test-context-full.xml",
    "src/main/webapp/WEB-INF/web.xml",
    "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/Download2Action.java",
    "src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/OhipClaimFileService.java",
    "src/main/java/io/github/carlos_emr/carlos/eform/actions/DisplayImage2Action.java",
    "src/main/java/io/github/carlos_emr/carlos/eform/util/EFormAssetContentType.java",
    "src/main/java/io/github/carlos_emr/carlos/eform/util/EFormBrowserPdfService.java",
    "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/MrpRoutingService.java",
    "src/main/webapp/hospitalReportManager/hrmActions.js",
    "src/test/java/io/github/carlos_emr/carlos/demographic/cdsexport/service/CdsExportHospitalReportReadMariaDbIntegrationTest.java",
    "src/test/java/io/github/carlos_emr/carlos/eform/util/EFormBrowserPdfServiceUnitTest.java",
)

TIER_A_SERVLET_URL_RE = re.compile(
    r"/(?:EFormImageViewForPdfGenerationServlet|EFormSignatureViewForPdfGenerationServlet)\b"
)


def strip_comments_preserving_strings(src: str) -> str:
    """Remove all Java // and /* */ comments while keeping string/char literals intact."""
    out: list[str] = []
    i = 0
    n = len(src)
    while i < n:
        ch = src[i]
        nxt = src[i + 1] if i + 1 < n else ""
        if ch == "/" and nxt == "/":
            i += 2
            while i < n and src[i] != "\n":
                i += 1
        elif ch == "/" and nxt == "*":
            i += 2
            while i + 1 < n and not (src[i] == "*" and src[i + 1] == "/"):
                i += 1
            i += 2
            out.append(" ")
        elif ch in ('"', "'"):
            quote = ch
            out.append(ch)
            i += 1
            while i < n:
                c = src[i]
                out.append(c)
                i += 1
                if c == "\\" and i < n:
                    out.append(src[i])
                    i += 1
                elif c == quote:
                    break
        else:
            out.append(ch)
            i += 1
    return "".join(out)


def generate_body_free_tier_b_stub(source_java: str) -> str:
    """Emit a minimal, zero-legacy-body Tier B ABI stub preserving ONLY declarations/signatures.

    Retains package, imports, type/record/enum/interface declarations, JPA/Spring annotations,
    fields/constants, and public/protected/package-private method/constructor signatures with
    `throw new UnsupportedOperationException("Clean-Room v2 ABI stub");` bodies (or `super(...)`
    for subclasses of AbstractDaoImpl / AbstractModel). Zero legacy comments or logic survive.
    """
    code = strip_comments_preserving_strings(source_java)

    # Detect if this is an enum or interface or record (keep constants/signatures cleanly)
    # Walk braces at top-level class depth (depth == 1 inside class body):
    # Whenever we see a method/constructor body `{ ... }` at depth >= 2, replace its interior
    # with `{ throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }`
    # (preserving `super(...)` first statement for constructors of AbstractDaoImpl/ActionSupport).
    out: list[str] = [CARLOS_HEADER]
    i = 0
    n = len(code)
    depth = 0
    in_enum = bool(re.search(r"\bpublic\s+enum\s+\w+", code))
    in_interface = bool(re.search(r"\bpublic\s+interface\s+\w+", code))
    # Track brace stacks to distinguish type bodies vs method/initializer bodies
    type_brace_depths: set[int] = set()

    # For enums without complex logic (e.g. DemographicExtKey), strip method bodies while keeping enum constants
    def find_matching_brace(start: int) -> int:
        d = 0
        j = start
        while j < n:
            c = code[j]
            if c in ('"', "'"):
                q = c
                j += 1
                while j < n:
                    if code[j] == "\\":
                        j += 2
                        continue
                    if code[j] == q:
                        j += 1
                        break
                    j += 1
                continue
            if c == "{":
                d += 1
            elif c == "}":
                d -= 1
                if d == 0:
                    return j
            j += 1
        return n - 1

    # Detect if the preceding token before `{` opens a type (class/interface/enum/record) vs method/block
    def is_type_header(prefix: str) -> bool:
        tail = prefix[-300:]
        # Strip annotations or throws/implements/extends cleanly
        # If there's a `)` right before `{` (or before `throws ... {`), it's a method/ctor unless `record Foo(...)`
        stripped = tail.rstrip()
        if re.search(r"\b(?:class|interface|enum)\s+[A-Za-z_]\w*[^{};]*$", stripped):
            return True
        if re.search(r"\brecord\s+[A-Za-z_]\w*\s*(?:<[^>]*>)?\s*\([^)]*\)[^{};]*$", stripped):
            return True
        return False

    while i < n:
        ch = code[i]
        if ch in ('"', "'"):
            q = ch
            out.append(ch)
            i += 1
            while i < n:
                out.append(code[i])
                if code[i] == "\\" and i + 1 < n:
                    i += 1
                    out.append(code[i])
                    i += 1
                    continue
                if code[i] == q:
                    i += 1
                    break
                i += 1
            continue

        if ch == "{":
            recent = "".join(out[-25:])
            if depth == 0 or is_type_header(recent):
                depth += 1
                type_brace_depths.add(depth)
                out.append("{")
                i += 1
                continue
            # Check if this is an array initializer (preceded by `=` or `[]` or `,` or `(`) or annotation array
            prev_nonws = recent.rstrip()
            if prev_nonws.endswith(("=", "]", ",", "(", ":")):
                # Keep array/annotation initializers intact
                end = find_matching_brace(i)
                out.append(code[i:end + 1])
                i = end + 1
                continue
            # Static/instance initializer block or method/constructor body!
            end = find_matching_brace(i)
            body = code[i + 1:end]
            # Check if it's a static initializer `static {` -> replace with empty `{}`
            if re.search(r"\bstatic\s*$", prev_nonws):
                out.append("{}")
                i = end + 1
                continue
            # Check if it's a constructor calling `super(...)` or `this(...)`
            m_super = re.match(r"\s*((?:super|this)\s*\([^;]*\)\s*;)", body)
            if m_super:
                # Preserve super(...) call (required by Java compiler for AbstractDaoImpl subclasses & enums)
                # Keep minimal assignments for enum constructors (`this.x = x;`) so enum constants initialize cleanly
                if in_enum:
                    assigns = re.findall(r"this\.\w+\s*=\s*[^;]+;", body)
                    out.append("{ " + m_super.group(1) + " " + " ".join(assigns) + " }")
                else:
                    out.append("{ " + m_super.group(1) + " }")
                i = end + 1
                continue
            if in_enum and re.search(r"\)\s*$", prev_nonws):
                # Enum constructor without explicit super(...) — preserve field assignments so final fields compile
                assigns = re.findall(r"this\.\w+\s*=\s*[^;]+;", body)
                if assigns:
                    out.append("{ " + " ".join(assigns) + " }")
                    i = end + 1
                    continue
            # Check if it's a constructor for a class with `final` fields or default super()
            if re.search(r"\bpublic\s+static\s+final\b", prev_nonws):
                out.append(code[i:end + 1])
                i = end + 1
                continue
            # Standard method or constructor body -> pure stub throw!
            # Avoid unreachable statement if constructor of class with final fields:
            out.append('{ throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }')
            i = end + 1
            continue

        if ch == "}":
            if depth in type_brace_depths:
                type_brace_depths.discard(depth)
            depth = max(0, depth - 1)
            out.append("}")
            i += 1
            continue

        out.append(ch)
        i += 1

    stub = "".join(out)
    # Remove any private methods/fields that are now unused or reference excised Tier C internals?
    # Note: Keep fields/imports intact so signatures compile; Checkstyle/compiler will verify.
    # Clean excessive blank lines
    stub = re.sub(r"\n{3,}", "\n\n", stub)
    return stub.strip() + "\n"


def is_f1_excised(rel_path: str) -> bool:
    if rel_path in F1_EXCISED_EXACT_PATHS:
        return True
    return any(rel_path.startswith(prefix) for prefix in F1_EXCISED_PREFIXES)


def redact_tier_c_in_file(path: Path, rel_path: str) -> None:
    text = path.read_text(encoding="utf-8", errors="replace")
    orig = text

    if rel_path == "src/main/webapp/WEB-INF/web.xml":
        text = text.replace(
            "<servlet-name>EFormImageViewForPdfGenerationServlet</servlet-name>",
            "<servlet-name>CleanRoomPendingEFormImageServlet</servlet-name>",
        )
        text = text.replace(
            "<servlet-name>EFormSignatureViewForPdfGenerationServlet</servlet-name>",
            "<servlet-name>CleanRoomPendingEFormSignatureServlet</servlet-name>",
        )
        for fqcn, repl in TIER_C_CLASS_REPLACEMENTS.items():
            text = text.replace(fqcn, repl)
    elif rel_path == "src/test/resources/test-context-full.xml":
        # Remove legacy HRMSubClass entity mapping line and comment at :600, repoint InboxResultsDaoImpl
        lines = []
        for ln in text.splitlines():
            if "hospitalReportManager.model.HRMSubClass" in ln:
                continue
            if "HRMModifyDocument2Action" in ln:
                lines.append("    <!-- Clean-Room v2 redacted -->")
                continue
            for fqcn, repl in TIER_C_CLASS_REPLACEMENTS.items():
                ln = ln.replace(fqcn, repl)
            lines.append(ln)
        text = "\n".join(lines) + "\n"
    elif rel_path.startswith("src/main/webapp/WEB-INF/classes/struts-") or rel_path == "src/main/resources/applicationContext.xml":
        for fqcn, repl in TIER_C_CLASS_REPLACEMENTS.items():
            text = text.replace(fqcn, repl)
        for ident in TIER_C_CLASSES:
            text = re.sub(rf"\b{re.escape(ident)}\b", "CleanRoomPendingTarget", text)
    elif rel_path == "pom.xml":
        # Remove Sonar exclusion lines & comments referencing Tier C classes
        lines = []
        tier_c_re = re.compile(r"\b(?:" + "|".join(re.escape(c) for c in TIER_C_CLASSES) + r")\b")
        for ln in text.splitlines():
            if tier_c_re.search(ln):
                continue
            lines.append(ln)
        text = "\n".join(lines) + "\n"
    elif rel_path == ".github/spotbugs/spotbugs-exclude.xml":
        # Remove <Match> blocks referencing Tier C classes
        tier_c_re = re.compile(r"\b(?:" + "|".join(re.escape(c) for c in TIER_C_CLASSES) + r")\b")
        text = re.sub(r"<Match>[\s\S]*?</Match>", lambda m: "" if tier_c_re.search(m.group(0)) else m.group(0), text)
    elif rel_path == "src/test/java/io/github/carlos_emr/carlos/eform/util/EFormBrowserPdfServiceUnitTest.java":
        # Normalize non-URL bare identifier mentions while keeping Tier A /EForm*ForPdfGenerationServlet URLs
        lines = []
        for ln in text.splitlines():
            if "EFormImageViewForPdfGenerationServlet" in ln and "/EFormImageViewForPdfGenerationServlet" not in ln:
                ln = ln.replace("EFormImageViewForPdfGenerationServlet", "CleanRoomPendingEFormImageServlet")
            if "EFormSignatureViewForPdfGenerationServlet" in ln and "/EFormSignatureViewForPdfGenerationServlet" not in ln:
                ln = ln.replace("EFormSignatureViewForPdfGenerationServlet", "CleanRoomPendingEFormSignatureServlet")
            lines.append(ln)
        text = "\n".join(lines) + "\n"
    else:
        # Redact Tier C identifiers in comments / docs / scripts
        for ident in TIER_C_CLASSES:
            if ident in ("EFormImageViewForPdfGenerationServlet", "EFormSignatureViewForPdfGenerationServlet"):
                text = re.sub(rf"(?<!/)\b{re.escape(ident)}\b", "CleanRoomPendingServlet", text)
            else:
                text = re.sub(rf"\b{re.escape(ident)}\b", "CleanRoomPendingTarget", text)

    if text != orig:
        path.write_text(text, encoding="utf-8")


def run_tier_c_grep_gate(clean_dir: Path) -> list[str]:
    """Word-boundary zero-hit Tier C grep gate across CLEAN_BASE_SHA (F1(c))."""
    tier_c_re = re.compile(r"\b(" + "|".join(re.escape(c) for c in TIER_C_CLASSES) + r")\b")
    violations: list[str] = []

    for root, dirs, files in os.walk(clean_dir):
        dirs[:] = [d for d in dirs if d not in (".git", "target")]
        for fname in files:
            fpath = Path(root) / fname
            rel = fpath.relative_to(clean_dir).as_posix()
            # Exempt clean-room tooling definitions themselves
            if rel.startswith("scripts/ci/cleanroom/") or rel in ("scripts/ci/check_gpl2_only_compliance.py", "clean-base-manifest.json"):
                continue
            try:
                raw = fpath.read_bytes()
            except OSError:
                continue
            if b"\x00" in raw[:4096]:
                continue
            text = raw.decode("utf-8", errors="replace")
            for lineno, line in enumerate(text.splitlines(), 1):
                for m in tier_c_re.finditer(line):
                    ident = m.group(1)
                    if ident == "HRMSubClass" and any(rel.startswith(p) for p in TIER_A_SQL_TABLE_ALLOWLIST_PREFIXES):
                        continue
                    if ident in ("EFormImageViewForPdfGenerationServlet", "EFormSignatureViewForPdfGenerationServlet"):
                        if rel in TIER_A_SERVLET_URL_ALLOWLIST_PATHS:
                            scrubbed = TIER_A_SERVLET_URL_RE.sub("", line)
                            if not re.search(rf"\b{re.escape(ident)}\b", scrubbed):
                                continue
                    violations.append(f"{rel}:{lineno}: leaked Tier C identifier '{ident}'")
    return violations


def prepare_track1_clean_base(
    source_repo: Path,
    out_dir: Path,
    *,
    specs_dir: Path | None = None,
    char_tests_dir: Path | None = None,
) -> dict:
    source_repo = source_repo.resolve()
    out_dir = out_dir.resolve()
    if out_dir.exists():
        shutil.rmtree(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)

    base_sha = subprocess.check_output(
        ["git", "-C", str(source_repo), "rev-parse", "HEAD"], text=True
    ).strip()

    # 1. Export clean snapshot of source_repo HEAD (zero .git history!)
    archive = subprocess.Popen(
        ["git", "-C", str(source_repo), "archive", "--format=tar", "HEAD"],
        stdout=subprocess.PIPE,
    )
    subprocess.run(["tar", "-xf", "-", "-C", str(out_dir)], stdin=archive.stdout, check=True)
    archive.wait()
    if archive.returncode != 0:
        raise RuntimeError("git archive failed")

    tier_b_set = set(TIER_B_CLASSES)
    target_paths = set(TRACK1_TARGETS)

    # Save Tier B originals in memory to generate body-free ABI stubs before deleting targets
    tier_b_stubs_written: list[str] = []
    excised_targets: list[str] = []
    for rel in sorted(target_paths):
        p = out_dir / rel
        if not p.exists():
            raise FileNotFoundError(f"Expected Track 1 target missing from source repo: {rel}")
        stem = p.stem
        if rel.startswith("src/main/java/") and stem in tier_b_set:
            stub_src = generate_body_free_tier_b_stub(p.read_text(encoding="utf-8", errors="replace"))
            p.write_text(stub_src, encoding="utf-8")
            tier_b_stubs_written.append(rel)
        else:
            p.unlink()
            excised_targets.append(rel)

    # 2. Delete F1 target-leaking docs/configs/fixtures
    excised_f1: list[str] = []
    for root, dirs, files in os.walk(out_dir, topdown=False):
        for fname in files:
            fpath = Path(root) / fname
            rel = fpath.relative_to(out_dir).as_posix()
            if is_f1_excised(rel):
                fpath.unlink()
                excised_f1.append(rel)
        for dname in dirs:
            dpath = Path(root) / dname
            try:
                if not any(dpath.iterdir()):
                    dpath.rmdir()
            except OSError:
                pass

    # 3. Quarantine all 40 repo-wide guardrail tests (19 Java + 14 Node + 7 Python)
    quarantined: list[str] = []
    for rel in (*QUARANTINED_JAVA_TESTS, *QUARANTINED_NODE_TESTS, *QUARANTINED_PYTHON_TESTS):
        p = out_dir / rel
        if p.exists():
            p.unlink()
            quarantined.append(rel)

    # 4. Programmatically discover and delete ALL target-coupled/white-box Java tests
    target_java_stems = {Path(r).stem for r in target_paths if r.startswith("src/main/java/")}
    tier_c_re = re.compile(r"\b(?:" + "|".join(re.escape(c) for c in TIER_C_CLASSES) + r")\b")
    target_jsp_names = {Path(r).name for r in target_paths if r.endswith(".jsp")}
    deleted_coupled_tests: list[str] = []

    test_java_root = out_dir / "src/test/java"
    for tf in sorted(test_java_root.rglob("*.java")):
        rel = tf.relative_to(out_dir).as_posix()
        txt = tf.read_text(encoding="utf-8", errors="replace")
        # Delete if test matches a target class name directly (e.g. *UnitTest / *IntegrationTest)
        # OR references any Tier C identifier (outside narrow Tier A URL allowlist)
        # OR scrapes/compiles any target JSP!
        coupled = False
        for stem in target_java_stems:
            if tf.stem.startswith(stem) and tf.stem != stem:
                coupled = True
                break
        if not coupled and tier_c_re.search(txt):
            # Allow TIER_A_SERVLET_URL_ALLOWLIST_PATHS (redacted below)
            if rel not in TIER_A_SERVLET_URL_ALLOWLIST_PATHS and rel != "src/test/java/io/github/carlos_emr/carlos/demographic/cdsexport/service/CdsExportHospitalReportReadMariaDbIntegrationTest.java":
                coupled = True
        if not coupled:
            for jsp in target_jsp_names:
                if jsp in txt and ("readString" in txt or "ToolProvider" in txt or "WEB-INF/jsp" in txt):
                    coupled = True
                    break
        if coupled:
            tf.unlink()
            deleted_coupled_tests.append(rel)

    # 5. Strip the 9 target JSPs from jsp-raw-scriptlet-baseline.txt
    baseline_path = out_dir / "src/test/resources/policy/jsp-raw-scriptlet-baseline.txt"
    if baseline_path.is_file():
        strip_set = set(TARGET_JSPS_IN_RAW_SCRIPTLET_BASELINE)
        kept_lines = [
            ln for ln in baseline_path.read_text(encoding="utf-8").splitlines()
            if ln.strip() not in strip_set
        ]
        baseline_path.write_text("\n".join(kept_lines) + "\n", encoding="utf-8")

    # 6. Write neutral Spring/Struts/Servlet placeholders
    for rel, content in NEUTRAL_PLACEHOLDERS.items():
        p = out_dir / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(content, encoding="utf-8")

    # 7. Redact Tier C references in shared XML/build/comment files and playwright scripts
    redact_paths = list(COMMENT_REDACTION_FILES)
    for pf in sorted((out_dir / "scripts").glob("*-playwright-checks.js")):
        redact_paths.append(pf.relative_to(out_dir).as_posix())
    for rel in redact_paths:
        p = out_dir / rel
        if p.is_file():
            redact_tier_c_in_file(p, rel)

    # 8. Stage reviewed specs and audited black-box characterization tests if supplied
    staged_specs: list[str] = []
    if specs_dir is not None and specs_dir.is_dir():
        dest_specs = out_dir / "cleanroom-specs"
        shutil.copytree(specs_dir, dest_specs)
        staged_specs = sorted(p.relative_to(out_dir).as_posix() for p in dest_specs.rglob("*") if p.is_file())

    staged_char_tests: list[str] = []
    if char_tests_dir is not None and char_tests_dir.is_dir():
        for src_file in sorted(char_tests_dir.rglob("*")):
            if src_file.is_file():
                rel_dest = src_file.relative_to(char_tests_dir)
                dest_file = out_dir / rel_dest
                dest_file.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(src_file, dest_file)
                staged_char_tests.append(rel_dest.as_posix())

    # 9. Run mandatory Tier C zero-hit grep gate
    grep_violations = run_tier_c_grep_gate(out_dir)

    manifest = {
        "schemaVersion": 1,
        "sourceBaseSha": base_sha,
        "excisedTargetsCount": len(excised_targets),
        "tierBStubsCount": len(tier_b_stubs_written),
        "excisedF1FilesCount": len(excised_f1),
        "quarantinedGuardrailTestsCount": len(quarantined),
        "deletedTargetCoupledTestsCount": len(deleted_coupled_tests),
        "neutralPlaceholders": sorted(NEUTRAL_PLACEHOLDERS.keys()),
        "tierBStubs": sorted(tier_b_stubs_written),
        "excisedTargets": sorted(excised_targets),
        "quarantinedGuardrailTests": sorted(quarantined),
        "deletedTargetCoupledTests": sorted(deleted_coupled_tests),
        "stagedSpecs": staged_specs,
        "stagedCharacterizationTests": staged_char_tests,
        "tierCGrepViolations": grep_violations,
        "tierCGrepClean": not grep_violations,
    }
    manifest_path = out_dir / "clean-base-manifest.json"
    manifest_path.write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")

    # 10. Initialize fresh zero-history orphan git repository (1 commit, 0 parents)
    subprocess.run(["git", "-C", str(out_dir), "init", "-b", "cleanroom-base"], check=True, capture_output=True)
    subprocess.run(["git", "-C", str(out_dir), "config", "user.name", "CARLOS Clean-Room Builder"], check=True)
    subprocess.run(["git", "-C", str(out_dir), "config", "user.email", "cleanroom@carlos-emr.org"], check=True)
    subprocess.run(["git", "-C", str(out_dir), "add", "-A"], check=True)
    subprocess.run(
        ["git", "-C", str(out_dir), "commit", "-q", "-m", f"Clean-Room v2 orphan CLEAN_BASE_SHA from {base_sha[:10]}"],
        check=True,
    )
    clean_base_sha = subprocess.check_output(
        ["git", "-C", str(out_dir), "rev-parse", "HEAD"], text=True
    ).strip()
    manifest["cleanBaseSha"] = clean_base_sha
    manifest["cleanBaseManifestSha256"] = hashlib.sha256(manifest_path.read_bytes()).hexdigest()
    return manifest


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source-repo", type=Path, required=True)
    parser.add_argument("--out-dir", type=Path, required=True)
    parser.add_argument("--specs-dir", type=Path, default=None)
    parser.add_argument("--char-tests-dir", type=Path, default=None)
    parser.add_argument("--json", dest="as_json", action="store_true")
    args = parser.parse_args(argv)

    manifest = prepare_track1_clean_base(
        args.source_repo, args.out_dir,
        specs_dir=args.specs_dir, char_tests_dir=args.char_tests_dir,
    )
    if args.as_json:
        print(json.dumps(manifest, indent=2))
    else:
        print(
            f"prepare_cleanroom_tree: cleanBaseSha={manifest['cleanBaseSha']}, "
            f"excisedTargets={manifest['excisedTargetsCount']}, tierBStubs={manifest['tierBStubsCount']}, "
            f"quarantined={manifest['quarantinedGuardrailTestsCount']}, "
            f"coupledTestsDeleted={manifest['deletedTargetCoupledTestsCount']}, "
            f"tierCGrepViolations={len(manifest['tierCGrepViolations'])}"
        )
        for v in manifest["tierCGrepViolations"][:20]:
            print(f"  LEAK: {v}")
    return 0 if manifest["tierCGrepClean"] else 1


if __name__ == "__main__":
    sys.exit(main())
