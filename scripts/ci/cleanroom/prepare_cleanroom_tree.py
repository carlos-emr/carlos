#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Reproducible single-commit orphan CLEAN_BASE_SHA generator for Clean-Room v2 (F1/F5/F6).

Builds a zero-history orphan Git repository at `--out-dir` from `--source-repo`:
  1. Emits strictly alphabetical, zero-taint minimal Tier B ABI stubs (tier_b_abi.py) for the
     29 Tier B classes and deletes all other 36 Track 1 targets (22 Tier C + 12 JSPs + 2 tests).
  2. Deletes F1 target-leaking docs/configs/fixtures, Batch 8 GPL-2.0-only files, Clean-Room v2
     tooling itself, all quarantined guardrail tests (22 Java + 15 Node + 7 Python), and all
     programmatically discovered target-coupled Java tests using longest-prefix production-class
     ownership + relative WEB-INF/jsp/<path> matching (preserving unrelated security suites).
  3. Strips the 9 target JSPs from src/test/resources/policy/jsp-raw-scriptlet-baseline.txt
     (tab-column aware, asserting exact count == 9).
  4. Redacts Tier C references in shared XML/build/comment files (structurally pruning Tier C
     Sonar multicriteria entries in pom.xml) and neutralizes GPL-2.0-only metadata in pom.xml,
     README.md, and CONTRIBUTING.md inside the clean base.
  5. Enforces a case-insensitive word-boundary zero-hit Tier C grep gate AND pure-filesystem
     zero-GPL-2.0-only compliance gate across every file in CLEAN_BASE_SHA.
  6. Creates a single orphan commit (preserving tracked-but-gitignored vendored files via
     `git add -f --pathspec-from-file=- --pathspec-file-nul`) and writes `clean-base-manifest.json`
     host-side via `--manifest-out` (zero circularity, zero Tier C leak into CLEAN_BASE_SHA).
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

import check_gpl2_only_compliance as compliance  # noqa: E402
from cleanroom.git_env import clean_git_env  # noqa: E402
from cleanroom.inventory import (  # noqa: E402
    BATCH8_UI_NOTICE_FILES,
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
    TRACK1_PARTIAL_TARGETS,
    TRACK1_TARGETS,
)
from cleanroom.tier_b_abi import STUB_HEADER, TIER_B_MINIMAL_STUBS  # noqa: E402

CARLOS_HEADER = STUB_HEADER

ROURKE_TLD_STUB = """<?xml version="1.0" encoding="UTF-8"?>
<taglib xmlns="https://jakarta.ee/xml/ns/jakartaee"
        xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
        xsi:schemaLocation="https://jakarta.ee/xml/ns/jakartaee https://jakarta.ee/xml/ns/jakartaee/web-jsptaglibrary_3_0.xsd"
        version="3.0">
    <tlib-version>1.0</tlib-version>
    <short-name>rourke</short-name>
    <tag>
        <name>discussionRadioSelect</name>
        <tag-class>io.github.carlos_emr.carlos.form.pageUtil.tagLib.FormRourkeDiscussionRadioSelect</tag-class>
        <body-content>empty</body-content>
        <attribute>
            <name>formProperties</name>
            <required>true</required>
            <rtexprvalue>true</rtexprvalue>
        </attribute>
        <attribute>
            <name>sectionName</name>
            <required>true</required>
            <rtexprvalue>true</rtexprvalue>
        </attribute>
        <attribute>
            <name>showNoOption</name>
            <required>false</required>
            <rtexprvalue>true</rtexprvalue>
        </attribute>
        <attribute>
            <name>showNotDiscussedOption</name>
            <required>false</required>
            <rtexprvalue>true</rtexprvalue>
        </attribute>
    </tag>
</taglib>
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
import java.util.ArrayList;
import org.springframework.stereotype.Repository;

@Repository
public class CleanRoomPendingClinicNbrDao extends AbstractDaoImpl<ClinicNbr> implements ClinicNbrDao {
    public CleanRoomPendingClinicNbrDao() {
        super(ClinicNbr.class);
    }

    @Override
    public int addEntry(String nbrValue, String nbrString) {
        throw new UnsupportedOperationException("Clean-Room v2 pending batch implementation");
    }

    @Override
    public ArrayList<ClinicNbr> findAll() {
        throw new UnsupportedOperationException("Clean-Room v2 pending batch implementation");
    }

    @Override
    public Integer removeEntry(Integer id) {
        throw new UnsupportedOperationException("Clean-Room v2 pending batch implementation");
    }
}
""",
    "src/main/java/io/github/carlos_emr/carlos/cleanroom/CleanRoomPendingEReferAttachmentDao.java": CARLOS_HEADER
    + """package io.github.carlos_emr.carlos.cleanroom;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDao;
import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import java.util.Date;
import org.springframework.stereotype.Repository;

@Repository
public class CleanRoomPendingEReferAttachmentDao extends AbstractDaoImpl<EReferAttachment>
        implements EReferAttachmentDao {
    public CleanRoomPendingEReferAttachmentDao() {
        super(EReferAttachment.class);
    }

    @Override
    public EReferAttachment getRecentByDemographic(Integer demographicNo, Date expiry) {
        throw new UnsupportedOperationException("Clean-Room v2 pending batch implementation");
    }

    @Override
    public EReferAttachment lockRecentByDemographic(Integer demographicNo, Date expiry) {
        throw new UnsupportedOperationException("Clean-Room v2 pending batch implementation");
    }
}
""",
    "src/main/java/io/github/carlos_emr/carlos/cleanroom/CleanRoomPendingProviderLabRoutingDao.java": CARLOS_HEADER
    + """package io.github.carlos_emr.carlos.cleanroom;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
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

    @Override public List<ProviderLabRoutingModel> findAllLabRoutingByIdandType(Integer labNo, String labType) { throw pending(); }
    @Override public ProviderLabRoutingModel findByLabNo(int labNo) { throw pending(); }
    @Override public ProviderLabRoutingModel findByLabNoAndLabType(int labNo, String labType) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> findByLabNoAndLabTypeAndProviderNo(int labNo, String labType, String providerNo) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> findByLabNoIncludingPotentialDuplicates(int labNo) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> findByProviderNo(String providerNo, String status) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> findByStatusANDLabNoType(Integer labNo, String labType, String status) { throw pending(); }
    @Override public List<Integer> findLastRoutingIdGroupedByProviderAndCreatedByDocCreator(String docCreator) { throw pending(); }
    @Override public List<Object[]> findMdsResultResultDataByDemoId(String demographicNo) { throw pending(); }
    @Override public List<Object[]> findMdsResultResultDataByDemographicNoAndLabNo(Integer demographicNo, Integer labNo) { throw pending(); }
    @Override public List<Object[]> findMdsResultResultDataByManyThings(String status, String providerNo, String patientLastName, String patientFirstName, String patientHealthNumber) { throw pending(); }
    @Override public List<Object[]> findProviderAndLabRoutingById(Integer id) { throw pending(); }
    @Override public List<Object[]> findProviderAndLabRoutingByIdAndLabType(Integer id, String labType) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> findRoutingForUpdate(int labNo, String labType, String providerNo) { throw pending(); }
    @Override public List<Object[]> getProviderLabRoutings(Integer labNo, String labType) { throw pending(); }
    @Override public void lockRoutingReport(int labNo) { throw pending(); }
    @Override public int transitionNewRoutingRows(int labNo, String labType, String providerNo, char status) { throw pending(); }
}
""",
    "src/main/java/io/github/carlos_emr/carlos/cleanroom/CleanRoomPendingInboxResultsDao.java": CARLOS_HEADER
    + """package io.github.carlos_emr.carlos.cleanroom;

import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import java.util.Date;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository("inboxResultsDao")
public class CleanRoomPendingInboxResultsDao implements InboxResultsDao {
    private static UnsupportedOperationException pending() {
        return new UnsupportedOperationException("Clean-Room v2 pending batch implementation");
    }

    @Override
    public List<LabResultData> populateDocumentResultsData(
            String p0,
            String p1,
            String p2,
            String p3,
            String p4,
            String p5,
            boolean p6,
            Integer p7,
            Integer p8,
            boolean p9,
            Boolean p10,
            Date p11,
            Date p12,
            Date p13) {
        throw pending();
    }
}
""",
}

TIER_C_CLASS_REPLACEMENTS: dict[str, str] = {
    # 10 Struts actions -> neutral CleanRoomPendingAction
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
    "io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil.ERefer2Action":
        "io.github.carlos_emr.carlos.cleanroom.CleanRoomPendingAction",
    # 2 web.xml servlets -> neutral CleanRoomPendingServlet
    "io.github.carlos_emr.carlos.eform.util.EFormImageViewForPdfGenerationServlet":
        "io.github.carlos_emr.carlos.cleanroom.CleanRoomPendingServlet",
    "io.github.carlos_emr.carlos.eform.util.EFormSignatureViewForPdfGenerationServlet":
        "io.github.carlos_emr.carlos.cleanroom.CleanRoomPendingServlet",
    # DAO beans -> neutral CleanRoomPending*Daos
    "io.github.carlos_emr.carlos.commn.dao.InboxResultsDaoImpl":
        "io.github.carlos_emr.carlos.cleanroom.CleanRoomPendingInboxResultsDao",
    "io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDaoImpl":
        "io.github.carlos_emr.carlos.cleanroom.CleanRoomPendingEReferAttachmentDao",
}

COMMENT_REDACTION_FILES: tuple[str, ...] = (
    "docs/billing-ontario-module.md",
    "pom.xml",
    "README.md",
    "CONTRIBUTING.md",
    ".github/spotbugs/spotbugs-exclude.xml",
    "src/main/webapp/WEB-INF/classes/struts-billing.xml",
    "src/main/webapp/WEB-INF/classes/struts-lab.xml",
    "src/main/webapp/WEB-INF/classes/struts-encounter.xml",
    "src/main/webapp/WEB-INF/classes/struts-document.xml",
    "src/main/resources/applicationContext.xml",
    "src/test/resources/test-context-full.xml",
    "src/main/webapp/WEB-INF/web.xml",
    "src/main/java/io/github/carlos_emr/carlos/integration/mcedt/mailbox/Download2Action.java",
    "src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/OhipClaimFileService.java",
    "src/main/java/io/github/carlos_emr/carlos/eform/actions/DisplayImage2Action.java",
    "src/main/java/io/github/carlos_emr/carlos/eform/data/EForm.java",
    "src/main/java/io/github/carlos_emr/carlos/eform/util/EFormAssetContentType.java",
    "src/main/java/io/github/carlos_emr/carlos/eform/util/EFormBrowserPdfService.java",
    "src/main/java/io/github/carlos_emr/carlos/lab/service/MrpRoutingService.java",
    "src/main/java/io/github/carlos_emr/carlos/managers/ConsultationManagerImpl.java",
    "src/main/webapp/WEB-INF/jsp/inboxhub/InboxhubForm.jsp",
    "src/test/java/io/github/carlos_emr/carlos/demographic/cdsexport/service/CdsExportHospitalReportReadMariaDbIntegrationTest.java",
    "src/test/java/io/github/carlos_emr/carlos/eform/util/EFormBrowserPdfServiceUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/eform/util/EFormRuntimeNormalizationCacheUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/eform/util/RichTextLetterTemplateRegressionTest.java",
    *BATCH8_UI_NOTICE_FILES,
)

# Match ONLY genuine HTTP URL-pattern literals (reject package/directory prefixes and file extensions)
TIER_A_SERVLET_URL_RE = re.compile(
    r"(?<!util)(?<!eform)(?<!carlos_emr/carlos)[/|](?:EFormImageViewForPdfGenerationServlet|EFormSignatureViewForPdfGenerationServlet)\b(?!\.(?:java|class|md)\b)"
)
TIER_A_SPEC_SQL_RE = re.compile(
    r"(?:table|@Table|FROM|JOIN|INTO|schema|SQL|DDL|MariaDB)\s+[`\"']?HRMSubClass[`\"']?|"
    r"[`\"']HRMSubClass[`\"']\s*(?:table|SQL|schema)",
    re.I,
)


def strip_comments_preserving_strings(src: str) -> str:
    """Remove all Java // and /* */ comments while keeping string/text-block/char literals intact."""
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
        elif src[i:i + 3] == '"""':
            out.append('"""')
            i += 3
            while i < n:
                if src[i] == "\\" and i + 1 < n:
                    out.append(src[i:i + 2])
                    i += 2
                elif src[i:i + 3] == '"""':
                    out.append('"""')
                    i += 3
                    break
                else:
                    out.append(src[i])
                    i += 1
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


def generate_body_free_tier_b_stub(source_java: str, class_stem: str | None = None) -> str:
    """Emit a minimal, zero-legacy-body Tier B ABI stub.

    For all 29 known Track 1 Tier B classes, returns the empirically verified, strictly
    alphabetical minimal ABI stub from `tier_b_abi.TIER_B_MINIMAL_STUBS` (zero private/protected/
    unallowed package-private members, zero legacy field order, zero legacy bodies).
    For generic/synthetic inputs (e.g., unit tests or future tracks), strips comments, method
    bodies, private members, and anonymous-class initializers.
    """
    if class_stem is not None and class_stem in TIER_B_MINIMAL_STUBS:
        return TIER_B_MINIMAL_STUBS[class_stem]

    code = strip_comments_preserving_strings(source_java)
    m_cls = re.search(r"\b(?:class|enum|interface)\s+([A-Za-z_]\w*)", code)
    primary_class = m_cls.group(1) if m_cls else ""
    if primary_class in TIER_B_MINIMAL_STUBS:
        return TIER_B_MINIMAL_STUBS[primary_class]

    out: list[str] = [CARLOS_HEADER]
    i = 0
    n = len(code)
    depth = 0
    is_entity_src = "@Entity" in code or "@MappedSuperclass" in code or "@Embeddable" in code
    type_brace_depths: set[int] = set()

    def find_matching_brace(start: int) -> int:
        d = 0
        j = start
        while j < n:
            c = code[j]
            if code[j:j + 3] == '"""':
                j += 3
                while j < n:
                    if code[j] == "\\":
                        j += 2
                        continue
                    if code[j:j + 3] == '"""':
                        j += 3
                        break
                    j += 1
                continue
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

    def is_type_header(prefix: str) -> bool:
        tail = prefix[-300:].rstrip()
        if re.search(r"\b(?:class|interface|enum)\s+[A-Za-z_]\w*[^{};]*$", tail):
            return True
        if re.search(r"\brecord\s+[A-Za-z_]\w*\s*(?:<[^>]*>)?\s*\([^)]*\)[^{};]*$", tail):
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
            recent = "".join(out[-400:])
            if depth == 0 or is_type_header(recent):
                depth += 1
                type_brace_depths.add(depth)
                out.append("{")
                i += 1
                continue
            prev_nonws = recent.rstrip()
            if prev_nonws.endswith(("=", "]", ",", "(", ":")):
                end = find_matching_brace(i)
                out.append(code[i:end + 1])
                i = end + 1
                continue
            end = find_matching_brace(i)
            body = code[i + 1:end]
            if re.search(r"\bstatic\s*$", prev_nonws):
                out.append("{}")
                i = end + 1
                continue
            m_super = re.match(r"\s*(super\s*\([^;]*\)\s*;)", body)
            if m_super:
                out.append("{ " + m_super.group(1) + " }")
                i = end + 1
                continue
            stmt_header = re.split(r"[{};]", prev_nonws)[-1].rstrip()
            m_anon = re.search(r"=\s*(new\s+[^{};]+)$", stmt_header)
            if m_anon:
                tail_len = len(m_anon.group(1))
                combined = "".join(out).rstrip()
                if combined.endswith(m_anon.group(1)):
                    out = [combined[:-tail_len] + "null"]
                    i = end + 1
                    continue
            if is_entity_src and primary_class and re.search(rf"\b{re.escape(primary_class)}\s*\(\s*\)\s*$", stmt_header):
                out.append("{}")
                i = end + 1
                continue
            if is_entity_src and re.search(r"\b(?:Integer|Long|String|Object)\s+getId\s*\(\s*\)\s*$", stmt_header):
                out.append("{ return null; }")
                i = end + 1
                continue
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
    # Remove private methods/fields (other than @Id) in generic fallback mode
    cleaned_lines: list[str] = []
    for ln in stub.splitlines():
        s = ln.strip()
        if s.startswith("private ") and " id;" not in s and not s.startswith(f"private {primary_class}("):
            continue
        cleaned_lines.append(ln)

    body_text = "\n".join(ln for ln in cleaned_lines if not ln.strip().startswith(("import ", "package ")))
    body_no_strings = re.sub(r'"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'', '""', body_text)
    final_lines: list[str] = []
    for ln in cleaned_lines:
        s = ln.strip()
        m_imp = re.match(r"^import\s+(?:static\s+)?([\w.]+)\.([A-Za-z_]\w*)\s*;$", s)
        if m_imp and not re.search(rf"\b{re.escape(m_imp.group(2))}\b", body_no_strings):
            continue
        final_lines.append(ln)

    stub = re.sub(r"\n{3,}", "\n\n", "\n".join(final_lines))
    return stub.strip() + "\n"


def is_f1_excised(rel_path: str) -> bool:
    if rel_path in F1_EXCISED_EXACT_PATHS:
        return True
    return any(rel_path.startswith(prefix) for prefix in F1_EXCISED_PREFIXES)


def _prune_pom_tier_c_sonar_multicriteria(text: str, tier_c_re: re.Pattern[str]) -> str:
    """Structurally remove Sonar multicriteria XML properties referencing any Tier C class."""
    removed_keys: set[str] = set()
    res_pat = re.compile(
        r"[ \t]*<sonar\.issue\.ignore\.multicriteria\.([A-Za-z0-9_]+)\.resourceKey>([^<]*)</sonar\.issue\.ignore\.multicriteria\.\1\.resourceKey>\r?\n?"
    )
    for m in res_pat.finditer(text):
        if tier_c_re.search(m.group(2)):
            removed_keys.add(m.group(1))
    for key in sorted(removed_keys):
        text = re.sub(
            rf"[ \t]*<sonar\.issue\.ignore\.multicriteria\.{re.escape(key)}\.(?:ruleKey|resourceKey)>[^<]*</sonar\.issue\.ignore\.multicriteria\.{re.escape(key)}\.(?:ruleKey|resourceKey)>\r?\n?",
            "",
            text,
        )
    if removed_keys:
        def _clean_csv(m: re.Match[str]) -> str:
            tokens = [tok.strip() for tok in m.group(1).split(",") if tok.strip() and tok.strip() not in removed_keys]
            return "<sonar.issue.ignore.multicriteria>" + ",".join(tokens) + "</sonar.issue.ignore.multicriteria>"
        text = re.sub(
            r"<sonar\.issue\.ignore\.multicriteria>([\s\S]*?)</sonar\.issue\.ignore\.multicriteria>",
            _clean_csv,
            text,
        )
    return text


def redact_tier_c_in_file(path: Path, rel_path: str) -> None:
    text = path.read_text(encoding="utf-8", errors="replace")
    orig = text
    tier_c_re = re.compile(r"\b(?:" + "|".join(re.escape(c) for c in TIER_C_CLASSES) + r")\b", re.I)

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
        text = re.sub(
            r"<!--[\s\S]*?-->",
            lambda m: "<!-- Clean-Room v2 redacted -->" if tier_c_re.search(m.group(0)) else m.group(0),
            text,
        )
        lines = []
        for ln in text.splitlines():
            if "hospitalReportManager.model.HRMSubClass" in ln:
                continue
            for fqcn, repl in TIER_C_CLASS_REPLACEMENTS.items():
                ln = ln.replace(fqcn, repl)
            lines.append(ln)
        text = "\n".join(lines) + "\n"
    elif rel_path.startswith("src/main/webapp/WEB-INF/classes/struts-") or rel_path == "src/main/resources/applicationContext.xml":
        if rel_path == "src/main/resources/applicationContext.xml":
            text = re.sub(
                r"[ \t]*<value>classpath:oscar/encounter/oscarMeasurements/flowsheets/diabetesQueensFlowsheet\.xml</value>\r?\n?",
                "",
                text,
            )
        for fqcn, repl in TIER_C_CLASS_REPLACEMENTS.items():
            text = text.replace(fqcn, repl)
        for ident in TIER_C_CLASSES:
            text = re.sub(rf"\b{re.escape(ident)}\b", "CleanRoomPendingTarget", text, flags=re.I)
    elif rel_path == "pom.xml":
        # Structurally prune Tier C Sonar multicriteria keys (including pvuDocS6549 and s2083*)
        text = _prune_pom_tier_c_sonar_multicriteria(text, tier_c_re)
        text = re.sub(
            r"<!--[\s\S]*?-->",
            lambda m: "<!-- Clean-Room v2 redacted -->" if tier_c_re.search(m.group(0)) else m.group(0),
            text,
        )
        # Neutralize remaining Tier C identifiers in pom.xml (e.g., XML elements/properties)
        text = re.sub(
            r"(?:" + "|".join(re.escape(c) for c in TIER_C_CLASSES) + r")",
            "CleanRoomPendingTarget",
            text,
            flags=re.I,
        )
        # Neutralize Batch 8 GPL-2.0-only <licenses> metadata inside CLEAN_BASE_SHA
        text = re.sub(
            r"<licenses>[\s\S]*?</licenses>",
            "<licenses>\n    <license>\n      <name>GNU General Public License, Version 2 or later (GPL-2.0-or-later)</name>\n"
            "      <url>https://www.gnu.org/licenses/old-licenses/gpl-2.0.html</url>\n    </license>\n  </licenses>",
            text,
            count=1,
            flags=re.I,
        )
    elif rel_path in ("README.md", "CONTRIBUTING.md"):
        # Neutralize Batch 8 GPL-2.0-only metadata lines inside CLEAN_BASE_SHA
        out_lines = []
        for ln in text.splitlines():
            if compliance.check_metadata_file(rel_path, ln) is not None:
                out_lines.append("Licensed under GNU General Public License v2.0 or later (GPL-2.0-or-later).")
            else:
                out_lines.append(ln)
        text = "\n".join(out_lines) + "\n"
    elif rel_path in BATCH8_UI_NOTICE_FILES:
        if rel_path == "src/main/webapp/gpl.htm":
            text = re.sub(
                r"(GNU General Public License version 2)(\s+as published by the Free Software\s+Foundation\.)",
                r"\1 or (at your option) any later version\2",
                text,
                count=1,
                flags=re.I,
            )
        else:
            text = re.sub(
                r"^loginApplication\.leftRmk2=.*$",
                "loginApplication.leftRmk2=CARLOS EMR is free software licensed under the GNU General Public License version 2 or (at your option) any later version.",
                text,
                count=1,
                flags=re.M,
            )
    elif rel_path == ".github/spotbugs/spotbugs-exclude.xml":
        text = re.sub(r"<Match>[\s\S]*?</Match>", lambda m: "" if tier_c_re.search(m.group(0)) else m.group(0), text)
        text = re.sub(
            r"<!--[\s\S]*?-->",
            lambda m: "<!-- Clean-Room v2 redacted -->" if tier_c_re.search(m.group(0)) else m.group(0),
            text,
        )
    elif rel_path == "src/test/java/io/github/carlos_emr/carlos/eform/util/EFormBrowserPdfServiceUnitTest.java":
        lines = []
        for ln in text.splitlines():
            if "EFormImageViewForPdfGenerationServlet" in ln and "/EFormImageViewForPdfGenerationServlet" not in ln:
                ln = ln.replace("EFormImageViewForPdfGenerationServlet", "CleanRoomPendingEFormImageServlet")
            if "EFormSignatureViewForPdfGenerationServlet" in ln and "/EFormSignatureViewForPdfGenerationServlet" not in ln:
                ln = ln.replace("EFormSignatureViewForPdfGenerationServlet", "CleanRoomPendingEFormSignatureServlet")
            lines.append(ln)
        text = "\n".join(lines) + "\n"
    elif rel_path == "src/main/java/io/github/carlos_emr/carlos/eform/data/EForm.java":
        # Redact comment-only references to pruned internal EFormRenderPdfHtmlComposer.buildPdfHtml
        text = re.sub(r"EFormRenderPdfHtmlComposer\.buildPdfHtml\([^)]*\)", "the eForm PDF HTML composer", text)
        text = re.sub(r"\bbuildPdfHtml\b", "composePdfHtml", text)
    elif rel_path == "src/main/webapp/WEB-INF/jsp/inboxhub/InboxhubForm.jsp":
        text = re.sub(r"<!--[\s\S]*?-->", lambda m: "<!-- redacted -->" if re.search(r"Index\.jsp|Page\.jsp|SplitDocument|HRM", m.group(0), re.I) else m.group(0), text)
    elif rel_path in (
        "src/test/java/io/github/carlos_emr/carlos/eform/util/EFormRuntimeNormalizationCacheUnitTest.java",
        "src/test/java/io/github/carlos_emr/carlos/eform/util/RichTextLetterTemplateRegressionTest.java",
    ):
        text = re.sub(r"\bapplyLetterHtml\s*\(\)", "letter HTML composition", text)
        text = re.sub(r"\bbuildPdfHtml\s*\([^)]*\)", "PDF HTML composition", text)
    elif rel_path.endswith("-playwright-checks.js"):
        # Redact Tier C identifiers and internal legacy line comments (e.g. HRMResultsData.java:180)
        for ident in TIER_C_CLASSES:
            if ident in ("EFormImageViewForPdfGenerationServlet", "EFormSignatureViewForPdfGenerationServlet"):
                text = re.sub(rf"(?<!/)\b{re.escape(ident)}\b", "CleanRoomPendingServlet", text, flags=re.I)
            else:
                text = re.sub(rf"\b{re.escape(ident)}\b", "CleanRoomPendingTarget", text, flags=re.I)
        text = re.sub(r"HRMResultsData\.java:\d+", "HRM inbox results", text)
    else:
        for ident in TIER_C_CLASSES:
            if ident in ("EFormImageViewForPdfGenerationServlet", "EFormSignatureViewForPdfGenerationServlet"):
                text = re.sub(rf"(?<!/)\b{re.escape(ident)}\b", "CleanRoomPendingServlet", text, flags=re.I)
            else:
                text = re.sub(rf"\b{re.escape(ident)}\b", "CleanRoomPendingTarget", text, flags=re.I)

    if text != orig:
        path.write_text(text, encoding="utf-8")


def _replace_once(text: str, pattern: str, replacement: str, label: str, *, flags: int = re.S) -> str:
    new_text, count = re.subn(pattern, replacement, text, count=1, flags=flags)
    if count != 1:
        raise RuntimeError(f"Partial excision pattern failed to match exactly once for {label} (count={count})")
    return new_text


def _prune_unused_java_imports(src: str) -> str:
    """Remove Java import lines whose imported simple name no longer appears in the file body."""
    lines = src.splitlines()
    body_lines = [ln for ln in lines if not ln.strip().startswith(("import ", "package "))]
    body_no_comments = strip_comments_preserving_strings("\n".join(body_lines))
    body_no_strings = re.sub(r'"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'', '""', body_no_comments)
    out: list[str] = []
    for ln in lines:
        m_imp = re.match(r"^\s*import\s+(?:static\s+)?([\w.]+)\.([A-Za-z_]\w*)\s*;\s*$", ln)
        if m_imp and not re.search(rf"\b{re.escape(m_imp.group(2))}\b", body_no_strings):
            continue
        out.append(ln)
    return "\n".join(out) + ("\n" if src.endswith("\n") else "")


def apply_partial_excisions(out_dir: Path) -> list[str]:
    """Surgically replace contaminated blocks in all 14 partial-excision files with clean pending stubs."""
    excised_partial: list[str] = []
    pending_stmt = 'throw new UnsupportedOperationException("Clean-Room v2 pending batch implementation");'

    # 1. Hl7TextInfoDaoImpl.java (Batch 2: getMatchingLabs, getMatchingLabsByAccessionNo, getAllLabsByLabNumberResultStatus, updateResultStatusByLabId, createUpdateLabelByLabNumber, findLabAndDocsViaMagic)
    rel = "src/main/java/io/github/carlos_emr/carlos/commn/dao/Hl7TextInfoDaoImpl.java"
    p = out_dir / rel
    if p.is_file():
        t = p.read_text(encoding="utf-8")
        t = _replace_once(
            t,
            r"(@Override\s+public List<Hl7TextMessageInfo> getMatchingLabs\(String hl7msg\)\s*\{)[\s\S]*?(?=\n    @Override\s+public List<Hl7TextMessageInfo2> getMatchingLabsByAccessionNo)",
            rf"\1\n        {pending_stmt}\n    }}\n",
            f"{rel}:getMatchingLabs",
        )
        t = _replace_once(
            t,
            r"(@Override\s+public List<Hl7TextMessageInfo2> getMatchingLabsByAccessionNo\(String accession\)\s*\{)[\s\S]*?(?=\n    @Override\s+public List<GdmlDelivery> findGdmlHistory)",
            rf"\1\n        {pending_stmt}\n    }}\n",
            f"{rel}:getMatchingLabsByAccessionNo",
        )
        t = _replace_once(
            t,
            r"(@Override\s+public List<Hl7TextInfo> getAllLabsByLabNumberResultStatus\(\)\s*\{)[\s\S]*?(?=\n    @Override\s+public void updateResultStatusByLabId)",
            rf"\1\n        {pending_stmt}\n    }}\n",
            f"{rel}:getAllLabsByLabNumberResultStatus",
        )
        t = _replace_once(
            t,
            r"(@Override\s+public void updateResultStatusByLabId\(String resultStatus, int labNumber\)\s*\{)[\s\S]*?(?=\n    @Override\s+public void createUpdateLabelByLabNumber)",
            rf"\1\n        {pending_stmt}\n    }}\n",
            f"{rel}:updateResultStatusByLabId",
        )
        t = _replace_once(
            t,
            r"(@Override\s+public void createUpdateLabelByLabNumber\(String label, int lab_no\)\s*\{)[\s\S]*?(?=\n    @SuppressWarnings)",
            rf"\1\n        {pending_stmt}\n    }}\n",
            f"{rel}:createUpdateLabelByLabNumber",
        )
        t = _replace_once(
            t,
            r"(@Override\s+public List<Object\[\]> findLabAndDocsViaMagic\([^)]*Date acknowledgedSince\)\s*\{)[\s\S]*?(?=\n    /\*\*\s*\n     \* The Normal/Abnormal filter)",
            rf"\1\n        {pending_stmt}\n    }}\n",
            f"{rel}:findLabAndDocsViaMagic",
        )
        p.write_text(_prune_unused_java_imports(t), encoding="utf-8")
        excised_partial.append(rel)

    # 2. DmsInboxManage2Action.java (Batch 6b: full bodies of prepareForIndexPage & prepareForContentPage after auth guard)
    rel = "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/DmsInboxManage2Action.java"
    p = out_dir / rel
    if p.is_file():
        t = p.read_text(encoding="utf-8")
        t = _replace_once(
            t,
            r"(    public String prepareForIndexPage\(\) \{\s*HttpSession session = request\.getSession\(\);\s*if \(redirectUnauthenticated\(session\)\) \{\s*return NONE;\s*\}\s*)[\s\S]*?(?=\n    \}\n\n    /\*\*\s*\n     \* Loads inbox report rows)",
            rf"\1        {pending_stmt}",
            f"{rel}:prepareForIndex",
        )
        t = _replace_once(
            t,
            r"(    public String prepareForContentPage\(\) \{\s*HttpSession session = request\.getSession\(\);\s*if \(redirectUnauthenticated\(session\)\) \{\s*return NONE;\s*\}\s*LoggedInInfo loggedInInfo = LoggedInInfo\.getLoggedInInfoFromSession\(request\);\s*)[\s\S]*?(?=\n        Collections\.sort\(labdocs\);)",
            r"\1"
            "        ArrayList<LabResultData> labdocs = new ArrayList<>();\n"
            "        boolean documentPageOccupied = false;\n"
            "        Date oldestLab = null;\n"
            "        Date newestLab = null;\n"
            "        Date startDate = null;\n"
            "        Date endDate = null;\n"
            "        Boolean isAbnormal = null;\n"
            "        String providerNo = null;\n"
            "        String searchProviderNo = null;\n"
            "        String ackStatus = null;\n"
            "        String demographicNo = null;\n"
            "        String scannedDocStatus = null;\n"
            "        Integer page = 0;\n"
            "        Integer pageSize = 20;\n"
            "        String view = \"all\";\n"
            "        boolean mixLabsAndDocs = true;\n"
            f"        if (true) {{ {pending_stmt} }}",
            f"{rel}:prepareForPage",
        )
        p.write_text(_prune_unused_java_imports(t), encoding="utf-8")
        excised_partial.append(rel)

    # 3. oscarMDSIndex.js (Batch 6b: re_bold, updateGlobalDataAndSideNav, addDocToList..refreshView)
    rel = "src/main/webapp/share/javascript/oscarMDSIndex.js"
    p = out_dir / rel
    if p.is_file():
        t = p.read_text(encoding="utf-8")
        t = _replace_once(
            t,
            r"function re_bold\(id\) \{[\s\S]*?\n\}",
            "function re_bold(id) {\n    /* Clean-Room v2 pending batch implementation */\n}",
            f"{rel}:re_bold",
        )
        t = _replace_once(
            t,
            r"/\*\*\*methos for showDocument\.jsp\*\*\*/\s*function updateGlobalDataAndSideNav\(doclabid, patientId\) \{[\s\S]*?\n\}",
            "function updateGlobalDataAndSideNav(doclabid, patientId) {\n    /* Clean-Room v2 pending batch implementation */\n}",
            f"{rel}:updateGlobalDataAndSideNav",
        )
        t = _replace_once(
            t,
            r"function addDocToList\(provNo, provName, docId\) \{[\s\S]*?(?=\nfunction getWidth\(\))",
            "/* Clean-Room v2 pending batch implementation (Batch 6b inbox helper functions) */\n",
            f"{rel}:addDocToList..refreshView",
        )
        p.write_text(t, encoding="utf-8")
        excised_partial.append(rel)

    # 4. PdfCoverPageCreator.java (Batch 8b1: L170-178 & L364-430)
    rel = "src/main/java/io/github/carlos_emr/carlos/fax/util/PdfCoverPageCreator.java"
    p = out_dir / rel
    if p.is_file():
        t = p.read_text(encoding="utf-8")
        t = _replace_once(
            t,
            r"            // Set the letterhead\s*if \(oscarProperties\.getProperty\(\"faxLogoInCoverPage\"\) != null\) \{[\s\S]*?\} else \{",
            f"            if (oscarProperties.getProperty(\"faxLogoInCoverPage\") != null) {{\n                {pending_stmt}\n            }} else {{",
            f"{rel}:letterhead",
        )
        t = _replace_once(
            t,
            r"    /\*\*\s*\n     \* Add's the table 'add'[\s\S]*?(?=\n\}\s*$)",
            "    private PdfPCell addTable(PdfPTable parent, PdfPTable child) {\n"
            f"        {pending_stmt}\n"
            "    }\n\n"
            "    private PdfPCell addToTable(PdfPTable parent, PdfPTable child, boolean border) {\n"
            f"        {pending_stmt}\n"
            "    }\n\n"
            "    private PdfPCell addToTable(PdfPTable parent, PdfPTable child, int[] borders, int[] padding) {\n"
            f"        {pending_stmt}\n"
            "    }\n",
            f"{rel}:addToTable",
        )
        p.write_text(_prune_unused_java_imports(t), encoding="utf-8")
        excised_partial.append(rel)

    # 5. ClinicLogoUtility.java (Batch 8b1: L237-258)
    rel = "src/main/java/io/github/carlos_emr/carlos/utility/ClinicLogoUtility.java"
    p = out_dir / rel
    if p.is_file():
        t = p.read_text(encoding="utf-8")
        t = _replace_once(
            t,
            r"(private static void addImage\(PdfPTable pdfPTable, File logoFile, float width, float height\) \{)[\s\S]*?(?=\n\}\s*$)",
            rf"\1\n        {pending_stmt}\n    }}",
            f"{rel}:addImage",
        )
        p.write_text(_prune_unused_java_imports(t), encoding="utf-8")
        excised_partial.append(rel)

    # 6. CaseManagementEntry2Action.java (Batch 8b1: full issueNoteSaveJson body, defaultProgramBlock2, getAllProviderAccessibleRolesForDemo)
    rel = "src/main/java/io/github/carlos_emr/carlos/casemgmt/web/CaseManagementEntry2Action.java"
    p = out_dir / rel
    if p.is_file():
        t = p.read_text(encoding="utf-8")
        t = _replace_once(
            t,
            r"(    public String issueNoteSaveJson\(\) throws Exception \{)[\s\S]*?(?=\n    /\*\s*\n     \* value \(note\))",
            rf"\1\n        {pending_stmt}\n    }}\n",
            f"{rel}:issueNoteSaveJson",
        )
        t = _replace_once(
            t,
            r"        if \(!programSet\) \{\s*List<ProviderDefaultProgram> programs = defaultProgramDao\.getProgramByProviderNo\(providerNo\);\s*HashMap<Program, List<Secrole>> rolesForDemo = getAllProviderAccessibleRolesForDemo\(providerNo, demographicNo\);[\s\S]*?(?=\n        return programSet;)",
            f"        if (!programSet) {{\n            {pending_stmt}\n        }}",
            f"{rel}:defaultProgramBlock2",
        )
        t = _replace_once(
            t,
            r"    /\*\*\n     \* Returns a map of programs and accessible roles for a given provider and demographic\.[\s\S]*?private static HashMap<Program, List<Secrole>> getAllProviderAccessibleRolesForDemo\(String providerNo, String demoNo\) \{[\s\S]*?(?=\n\}\s*$)",
            "    private static HashMap<Program, List<Secrole>> getAllProviderAccessibleRolesForDemo(String providerNo, String demoNo) {\n"
            f"        {pending_stmt}\n"
            "    }\n",
            f"{rel}:getAllProviderAccessibleRolesForDemo",
        )
        p.write_text(_prune_unused_java_imports(t), encoding="utf-8")
        excised_partial.append(rel)

    # 7. NotesService.java (Batch 8b1: L1809-1880)
    rel = "src/main/java/io/github/carlos_emr/carlos/webserv/rest/NotesService.java"
    p = out_dir / rel
    if p.is_file():
        t = p.read_text(encoding="utf-8")
        t = _replace_once(
            t,
            r"        if \(!programSet\) \{\s*List<ProviderDefaultProgram> programs = defaultProgramDao\.getProgramByProviderNo\(providerNo\);\s*Map<Program, List<Secrole>> rolesForDemo = getAllProviderAccessibleRolesForDemo\(providerNo, demographicNo\);[\s\S]*?(?=\n        return programSet;)",
            f"        if (!programSet) {{\n            {pending_stmt}\n        }}",
            f"{rel}:defaultProgramBlock",
        )
        t = _replace_once(
            t,
            r"    private Map<Program, List<Secrole>> getAllProviderAccessibleRolesForDemo\(String providerNo, String demoNo\) \{[\s\S]*?(?=\n    @POST\s*\n    @Path\(\"/searchIssues\"\))",
            "    private Map<Program, List<Secrole>> getAllProviderAccessibleRolesForDemo(String providerNo, String demoNo) {\n"
            f"        {pending_stmt}\n"
            "    }\n",
            f"{rel}:getAllProviderAccessibleRolesForDemo",
        )
        p.write_text(_prune_unused_java_imports(t), encoding="utf-8")
        excised_partial.append(rel)

    # 8. billingPreferences.jsp (Batch 8b2: full payee/clinic preview table interior L182-260)
    rel = "src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingPreferences.jsp"
    p = out_dir / rel
    if p.is_file():
        t = p.read_text(encoding="utf-8")
        t = _replace_once(
            t,
            r"(<table class=\"table-sm\" style=\"border:thin solid grey;\">\s*)[\s\S]*?(?=\n                        </table>)",
            r"\1                            <%-- Clean-Room v2 pending batch implementation --%>",
            f"{rel}:payeePreviewTable",
        )
        p.write_text(t, encoding="utf-8")
        excised_partial.append(rel)

    # 9. billReceipt.jsp (Batch 8b2: CSS L149-152 & full payee/clinic rows L581-618 up to </table>)
    rel = "src/main/webapp/WEB-INF/jsp/billing/CA/BC/billReceipt.jsp"
    p = out_dir / rel
    if p.is_file():
        t = p.read_text(encoding="utf-8")
        t = _replace_once(
            t,
            r"            \.payeeInfo \{\s*white-space:\s*pre-line;\s*\}",
            "            /* Clean-Room v2 pending */",
            f"{rel}:payeeInfoCss",
        )
        t = _replace_once(
            t,
            r"                                                            <c:if test=\"\$\{ not empty billingViewBean\.defaultPayeeInfo \}\">[\s\S]*?(?=\n                                                        </table>)",
            "                                                            <%-- Clean-Room v2 pending batch implementation --%>",
            f"{rel}:payeeClinicBlock",
        )
        p.write_text(t, encoding="utf-8")
        excised_partial.append(rel)

    # 10 & 11. provideraddarecordhtm.jsp & providerupdateprovider.jsp (Batch 8b2: ClinicNbrDao loop)
    for rel in (
        "src/main/webapp/WEB-INF/jsp/admin/provideraddarecordhtm.jsp",
        "src/main/webapp/WEB-INF/jsp/admin/providerupdateprovider.jsp",
    ):
        p = out_dir / rel
        if p.is_file():
            t = p.read_text(encoding="utf-8")
            t = _replace_once(
                t,
                r"<select name=\"xml_p_nbr\">[\s\S]*?</select>",
                '<select name="xml_p_nbr"><%-- Clean-Room v2 pending --%></select>',
                f"{rel}:clinicNbrSelect",
            )
            p.write_text(t, encoding="utf-8")
            excised_partial.append(rel)

    # 12-14. MultiPageDocDisplay.jsp, incomingDocs.jsp, showDocument.css (Batch 8b2: .multiPage CSS)
    for rel in (
        "src/main/webapp/WEB-INF/jsp/documentManager/MultiPageDocDisplay.jsp",
        "src/main/webapp/WEB-INF/jsp/documentManager/incomingDocs.jsp",
        "src/main/webapp/css/showDocument.css",
    ):
        p = out_dir / rel
        if p.is_file():
            t = p.read_text(encoding="utf-8")
            t = _replace_once(
                t,
                r"\.multiPage\s*\{[^}]*\}",
                "/* Clean-Room v2 pending */",
                f"{rel}:multiPageCss",
            )
            p.write_text(t, encoding="utf-8")
            excised_partial.append(rel)

    missing = set(TRACK1_PARTIAL_TARGETS) - set(excised_partial)
    if missing:
        raise RuntimeError(f"Missing partial excision target(s) in CLEAN_BASE_SHA: {sorted(missing)}")
    return sorted(excised_partial)


def run_tier_c_grep_gate(clean_dir: Path) -> list[str]:
    """Case-insensitive word-boundary zero-hit Tier C grep gate across CLEAN_BASE_SHA (F1(c))."""
    tier_c_re = re.compile(r"\b(" + "|".join(re.escape(c) for c in TIER_C_CLASSES) + r")\b", re.I)
    violations: list[str] = []

    for root, dirs, files in os.walk(clean_dir):
        dirs[:] = [d for d in dirs if d not in (".git", "target")]
        for fname in files:
            fpath = Path(root) / fname
            rel = fpath.relative_to(clean_dir).as_posix()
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
                    ident_low = ident.lower()
                    if ident_low == "hrmsubclass":
                        if any(rel.startswith(p) for p in TIER_A_SQL_TABLE_ALLOWLIST_PREFIXES):
                            continue
                        if rel.startswith("cleanroom-specs/"):
                            scrubbed = TIER_A_SPEC_SQL_RE.sub("", line)
                            if not re.search(r"\bhrmsubclass\b", scrubbed, re.I):
                                continue
                    if ident_low in (
                        "eformimageviewforpdfgenerationservlet",
                        "eformsignatureviewforpdfgenerationservlet",
                    ):
                        if (
                            rel in TIER_A_SERVLET_URL_ALLOWLIST_PATHS
                            or rel.startswith("cleanroom-specs/")
                            or rel.startswith("src/test/java/io/github/carlos_emr/carlos/cleanroom/")
                        ):
                            scrubbed = TIER_A_SERVLET_URL_RE.sub("", line)
                            if not re.search(rf"\b{re.escape(ident)}\b", scrubbed, re.I):
                                continue
                    violations.append(f"{rel}:{lineno}: leaked Tier C identifier '{ident}'")
    return violations


def _validate_inventory_against_source(source_repo: Path) -> None:
    """Verify every exact path in inventory quarantine/allowlist lists exists in source_repo."""
    missing: list[str] = []
    for label, paths in (
        ("QUARANTINED_JAVA_TESTS", QUARANTINED_JAVA_TESTS),
        ("QUARANTINED_NODE_TESTS", QUARANTINED_NODE_TESTS),
        ("QUARANTINED_PYTHON_TESTS", QUARANTINED_PYTHON_TESTS),
        ("TIER_A_SERVLET_URL_ALLOWLIST_PATHS", tuple(sorted(TIER_A_SERVLET_URL_ALLOWLIST_PATHS))),
    ):
        for rel in paths:
            if not (source_repo / rel).exists():
                missing.append(f"{label}: {rel}")
    if missing:
        raise FileNotFoundError("Stale inventory path(s) missing from --source-repo:\n  " + "\n  ".join(missing))


def _list_tracked_gitignored_files(source_repo: Path) -> list[str]:
    """Return tracked-but-gitignored paths in source_repo (e.g. local_repo/*.jar)."""
    out = subprocess.check_output(
        ["git", "-C", str(source_repo), "ls-files", "-c", "-i", "--exclude-standard", "-z"],
        env=clean_git_env(),
    )
    return [p.decode("utf-8", errors="surrogateescape") for p in out.split(b"\0") if p]


def prepare_track1_clean_base(
    source_repo: Path,
    out_dir: Path,
    *,
    specs_dir: Path | None = None,
    char_tests_dir: Path | None = None,
    manifest_out: Path | None = None,
    validate_inventory: bool = True,
) -> dict:
    source_repo = source_repo.resolve()
    out_dir = out_dir.resolve()
    protected_inputs = [source_repo]
    if specs_dir is not None:
        if not specs_dir.exists():
            raise FileNotFoundError(f"--specs-dir does not exist: {specs_dir}")
        if not specs_dir.is_dir():
            raise NotADirectoryError(f"--specs-dir is not a directory: {specs_dir}")
        protected_inputs.append(specs_dir.resolve())
    if char_tests_dir is not None:
        if not char_tests_dir.exists():
            raise FileNotFoundError(f"--char-tests-dir does not exist: {char_tests_dir}")
        if not char_tests_dir.is_dir():
            raise NotADirectoryError(f"--char-tests-dir is not a directory: {char_tests_dir}")
        protected_inputs.append(char_tests_dir.resolve())
    for inp in protected_inputs:
        if out_dir == inp or inp.is_relative_to(out_dir) or out_dir.is_relative_to(inp):
            raise ValueError(f"Refusing to overwrite input path via --out-dir: {out_dir} overlaps {inp}")
    if manifest_out is not None:
        if manifest_out.is_symlink():
            raise ValueError(f"Refusing symlink --manifest-out target: {manifest_out}")
        resolved_manifest = manifest_out.resolve()
        for inp in protected_inputs:
            if resolved_manifest == inp or inp.is_relative_to(resolved_manifest) or resolved_manifest.is_relative_to(inp):
                raise ValueError(f"Refusing to overwrite input path via --manifest-out: {resolved_manifest} overlaps {inp}")
        if resolved_manifest == out_dir or resolved_manifest.is_relative_to(out_dir) or out_dir.is_relative_to(resolved_manifest):
            raise ValueError(f"Refusing overlapping --manifest-out and --out-dir: {resolved_manifest} overlaps {out_dir}")
    if validate_inventory:
        _validate_inventory_against_source(source_repo)

    if out_dir.exists():
        shutil.rmtree(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)

    git_env = clean_git_env()
    base_sha = subprocess.check_output(
        ["git", "-C", str(source_repo), "rev-parse", "HEAD"], text=True, env=git_env
    ).strip()

    # Collect all production class stems BEFORE excising targets (for longest-prefix test ownership)
    main_java_root = source_repo / "src/main/java"
    all_main_stems = {p.stem for p in main_java_root.rglob("*.java")} if main_java_root.is_dir() else set()
    tracked_ignored = _list_tracked_gitignored_files(source_repo)

    # 1. Export clean snapshot of resolved base_sha (zero .git history!)
    archive = subprocess.Popen(
        ["git", "-C", str(source_repo), "archive", "--format=tar", base_sha],
        stdout=subprocess.PIPE,
        env=git_env,
    )
    subprocess.run(["tar", "-xf", "-", "-C", str(out_dir)], stdin=archive.stdout, check=True)
    archive.wait()
    if archive.returncode != 0:
        raise RuntimeError("git archive failed")

    tier_b_set = set(TIER_B_CLASSES)
    target_paths = set(TRACK1_TARGETS)

    # Write minimal zero-taint Tier B ABI stubs and delete all other Track 1 targets
    tier_b_stubs_written: list[str] = []
    excised_targets: list[str] = []
    for rel in sorted(target_paths):
        p = out_dir / rel
        if not p.exists():
            raise FileNotFoundError(f"Expected Track 1 target missing from source repo: {rel}")
        stem = p.stem
        if rel == "src/main/webapp/WEB-INF/rourke-tag.tld":
            p.write_text(ROURKE_TLD_STUB, encoding="utf-8")
            tier_b_stubs_written.append(rel)
        elif rel.startswith("src/main/java/") and stem in tier_b_set:
            stub_src = generate_body_free_tier_b_stub(p.read_text(encoding="utf-8", errors="replace"), class_stem=stem)
            p.write_text(stub_src, encoding="utf-8")
            tier_b_stubs_written.append(rel)
        else:
            p.unlink()
            excised_targets.append(rel)

    # 1b. Surgically excise contaminated blocks in all 14 partial-excision files
    partial_excisions = apply_partial_excisions(out_dir)

    # 2. Delete F1 target-leaking docs/configs/fixtures, Batch 8 GPL-2.0-only files, and cleanroom tooling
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

    # 3. Quarantine all repo-wide guardrail tests (24 Java + 16 Node + 7 Python)
    quarantined: list[str] = []
    for rel in (*QUARANTINED_JAVA_TESTS, *QUARANTINED_NODE_TESTS, *QUARANTINED_PYTHON_TESTS):
        p = out_dir / rel
        if p.exists():
            p.unlink()
            quarantined.append(rel)

    # 4. Programmatically discover and delete ONLY truly target-coupled Java tests
    target_java_stems = {Path(r).stem for r in target_paths if r.startswith("src/main/java/")}
    tier_c_re = re.compile(r"\b(?:" + "|".join(re.escape(c) for c in TIER_C_CLASSES) + r")\b", re.I)
    target_jsp_rels = {
        r.removeprefix("src/main/webapp/WEB-INF/jsp/")
        for r in target_paths
        if r.startswith("src/main/webapp/WEB-INF/jsp/") and r.endswith(".jsp")
    }
    deleted_coupled_tests: list[str] = []

    test_java_root = out_dir / "src/test/java"
    for tf in sorted(test_java_root.rglob("*.java")):
        rel = tf.relative_to(out_dir).as_posix()
        txt = tf.read_text(encoding="utf-8", errors="replace")
        coupled = False

        # 4a. Longest-prefix production-class ownership (avoids HRMReportAccess / HRMReportPatientLink false positives)
        matching_stems = [s for s in all_main_stems if tf.stem.startswith(s) and tf.stem != s]
        if matching_stems and max(matching_stems, key=len) in target_java_stems:
            coupled = True

        # 4b. Case-insensitive Tier C reference check outside Tier A URL allowlist
        if not coupled and tier_c_re.search(txt):
            if (
                rel not in TIER_A_SERVLET_URL_ALLOWLIST_PATHS
                and rel != "src/test/java/io/github/carlos_emr/carlos/demographic/cdsexport/service/CdsExportHospitalReportReadMariaDbIntegrationTest.java"
            ):
                coupled = True

        # 4c. Relative WEB-INF/jsp/<rel_jsp> or multi-arg Path.of matching (avoids bare Page.jsp / signatureControl.jsp false positives)
        if not coupled and rel not in TIER_A_SERVLET_URL_ALLOWLIST_PATHS:
            for rel_jsp in target_jsp_rels:
                parts = rel_jsp.split("/")
                if f"WEB-INF/jsp/{rel_jsp}" in txt:
                    coupled = True
                    break
                if len(parts) >= 2 and all(f'"{part}"' in txt for part in parts[-2:]) and (
                    "readString" in txt or "ToolProvider" in txt or "WEB-INF" in txt
                ):
                    coupled = True
                    break

        if coupled:
            tf.unlink()
            deleted_coupled_tests.append(rel)

    # 5. Strip the 11 excised target JSPs from jsp-raw-scriptlet-baseline.txt (tab-column aware!)
    baseline_path = out_dir / "src/test/resources/policy/jsp-raw-scriptlet-baseline.txt"
    if baseline_path.is_file():
        strip_set = set(TARGET_JSPS_IN_RAW_SCRIPTLET_BASELINE)
        orig_lines = baseline_path.read_text(encoding="utf-8").splitlines()
        kept_lines = [
            ln for ln in orig_lines
            if ln.split("\t")[-1].strip() not in strip_set
        ]
        removed = len(orig_lines) - len(kept_lines)
        if validate_inventory and removed != len(strip_set):
            raise RuntimeError(
                f"Expected to strip {len(strip_set)} target JSP rows from jsp-raw-scriptlet-baseline.txt, removed {removed}"
            )
        baseline_path.write_text("\n".join(kept_lines) + "\n", encoding="utf-8")

    # 6. Write neutral Spring/Struts/Servlet placeholders
    for rel, content in NEUTRAL_PLACEHOLDERS.items():
        p = out_dir / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(content, encoding="utf-8")

    # 7. Redact Tier C references in shared XML/build/comment files and playwright scripts
    redact_paths = list(COMMENT_REDACTION_FILES)
    scripts_dir = out_dir / "scripts"
    if scripts_dir.is_dir():
        for pf in sorted(scripts_dir.glob("*-playwright-checks.js")):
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

    # 9. Run mandatory Tier C case-insensitive zero-hit grep gate AND pure-FS GPL-2.0-only gate
    grep_violations = run_tier_c_grep_gate(out_dir)
    gpl2_findings = compliance.scan_directory(out_dir)

    # 10. Initialize fresh zero-history orphan git repository (1 commit, 0 parents)
    #     NOTE: clean-base-manifest.json is written HOST-SIDE via --manifest-out (never inside CLEAN_BASE_SHA)
    base_commit_ts = subprocess.check_output(
        ["git", "-C", str(source_repo), "show", "-s", "--format=%ct", base_sha],
        text=True,
        env=git_env,
    ).strip()
    commit_date = f"{base_commit_ts} +0000"
    commit_env = dict(git_env)
    commit_env.update({
        "GIT_AUTHOR_NAME": "CARLOS Clean-Room Builder",
        "GIT_AUTHOR_EMAIL": "cleanroom@carlos-emr.org",
        "GIT_AUTHOR_DATE": commit_date,
        "GIT_COMMITTER_NAME": "CARLOS Clean-Room Builder",
        "GIT_COMMITTER_EMAIL": "cleanroom@carlos-emr.org",
        "GIT_COMMITTER_DATE": commit_date,
    })
    subprocess.run(["git", "-C", str(out_dir), "init", "-b", "cleanroom-base"], check=True, capture_output=True, env=git_env)
    subprocess.run(["git", "-C", str(out_dir), "config", "user.name", "CARLOS Clean-Room Builder"], check=True, env=git_env)
    subprocess.run(["git", "-C", str(out_dir), "config", "user.email", "cleanroom@carlos-emr.org"], check=True, env=git_env)
    subprocess.run(["git", "-C", str(out_dir), "add", "-A"], check=True, env=git_env)
    surviving_ignored = [p for p in tracked_ignored if (out_dir / p).exists()]
    if surviving_ignored:
        pathspec_bytes = b"\0".join(p.encode("utf-8", errors="surrogateescape") for p in surviving_ignored) + b"\0"
        subprocess.run(
            ["git", "-C", str(out_dir), "add", "-f", "--pathspec-from-file=-", "--pathspec-file-nul"],
            input=pathspec_bytes,
            check=True,
            env=git_env,
        )
    subprocess.run(
        ["git", "-C", str(out_dir), "commit", "-q", "-m", f"Clean-Room v2 orphan CLEAN_BASE_SHA from {base_sha[:10]}"],
        check=True,
        env=commit_env,
    )
    clean_base_sha = subprocess.check_output(
        ["git", "-C", str(out_dir), "rev-parse", "HEAD"], text=True, env=git_env
    ).strip()

    manifest = {
        "schemaVersion": 2,
        "sourceBaseSha": base_sha,
        "cleanBaseSha": clean_base_sha,
        "excisedTargetsCount": len(excised_targets),
        "tierBStubsCount": len(tier_b_stubs_written),
        "partialExcisionsCount": len(partial_excisions),
        "excisedF1FilesCount": len(excised_f1),
        "quarantinedGuardrailTestsCount": len(quarantined),
        "deletedTargetCoupledTestsCount": len(deleted_coupled_tests),
        "neutralPlaceholders": sorted(NEUTRAL_PLACEHOLDERS.keys()),
        "tierBStubs": sorted(tier_b_stubs_written),
        "partialExcisions": partial_excisions,
        "excisedTargets": sorted(excised_targets),
        "quarantinedGuardrailTests": sorted(quarantined),
        "deletedTargetCoupledTests": sorted(deleted_coupled_tests),
        "stagedSpecs": staged_specs,
        "stagedCharacterizationTests": staged_char_tests,
        "tierCGrepViolations": grep_violations,
        "tierCGrepClean": not grep_violations,
        "gpl2OnlyFindings": gpl2_findings,
        "gpl2OnlyClean": not gpl2_findings,
    }
    manifest_bytes = (json.dumps(manifest, indent=2) + "\n").encode("utf-8")
    manifest_sha = hashlib.sha256(manifest_bytes).hexdigest()
    if manifest_out is not None:
        manifest_out.parent.mkdir(parents=True, exist_ok=True)
        manifest_out.write_bytes(manifest_bytes)
    manifest["cleanBaseManifestSha256"] = manifest_sha
    return manifest


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source-repo", type=Path, required=True)
    parser.add_argument("--out-dir", type=Path, required=True)
    parser.add_argument("--specs-dir", type=Path, default=None)
    parser.add_argument("--char-tests-dir", type=Path, default=None)
    parser.add_argument("--manifest-out", type=Path, default=None, help="Host-side output path for clean-base-manifest.json")
    parser.add_argument("--json", dest="as_json", action="store_true")
    args = parser.parse_args(argv)

    manifest = prepare_track1_clean_base(
        args.source_repo,
        args.out_dir,
        specs_dir=args.specs_dir,
        char_tests_dir=args.char_tests_dir,
        manifest_out=args.manifest_out,
    )
    if args.as_json:
        print(json.dumps(manifest, indent=2))
    else:
        print(
            f"prepare_cleanroom_tree: cleanBaseSha={manifest['cleanBaseSha']}, "
            f"manifestSha256={manifest['cleanBaseManifestSha256']}, "
            f"excisedTargets={manifest['excisedTargetsCount']}, tierBStubs={manifest['tierBStubsCount']}, "
            f"partialExcisions={manifest['partialExcisionsCount']}, "
            f"quarantined={manifest['quarantinedGuardrailTestsCount']}, "
            f"coupledTestsDeleted={manifest['deletedTargetCoupledTestsCount']}, "
            f"tierCGrepViolations={len(manifest['tierCGrepViolations'])}, "
            f"gpl2OnlyFindings={len(manifest['gpl2OnlyFindings'])}"
        )
        for v in manifest["tierCGrepViolations"][:20]:
            print(f"  TIER_C_LEAK: {v}")
        for k, reason in sorted(manifest["gpl2OnlyFindings"].items())[:20]:
            print(f"  GPL2_LEAK: {k} ({reason})")
    return 0 if (manifest["tierCGrepClean"] and manifest["gpl2OnlyClean"]) else 1


if __name__ == "__main__":
    sys.exit(main())
