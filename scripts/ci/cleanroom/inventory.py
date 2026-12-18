# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Authoritative Track 1 inventory, Tier B/C partition, and F1/F6 clean-room rules for release/2026.08."""
from __future__ import annotations

TRACK1_BATCHES: dict[str, tuple[str, ...]] = {
    "1": (
        "src/main/java/io/github/carlos_emr/carlos/commn/model/enumerator/DemographicExtKey.java",
        "src/main/java/io/github/carlos_emr/carlos/commn/dao/EReferAttachmentDataDaoImpl.java",
        "src/main/java/io/github/carlos_emr/carlos/commn/model/ClinicNbr.java",
        "src/main/java/io/github/carlos_emr/carlos/commn/dao/ClinicNbrDao.java",
        "src/main/java/io/github/carlos_emr/carlos/commn/dao/ClinicNbrDaoImpl.java",
        "src/main/webapp/WEB-INF/jsp/admin/clinicNbrManage.jsp",
        "src/main/java/io/github/carlos_emr/carlos/billing/CA/ON/util/EDTFolder.java",
        "src/main/java/io/github/carlos_emr/carlos/billings/ca/on/viewmodel/BillingLegacyReportViewModel.java",
        "src/main/java/io/github/carlos_emr/carlos/billings/ca/on/viewmodel/ViewMohFilesViewModel.java",
        "src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingLegacyReport2Action.java",
        "src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/MoveMohFiles2Action.java",
        "src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingLreport.jsp",
        "src/main/webapp/WEB-INF/jsp/billing/CA/ON/viewMOHFiles.jsp",
        "src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingLegacyReport2ActionUnitTest.java",
        "src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/MoveMohFiles2ActionUnitTest.java",
    ),
    "2": (
        "src/main/java/io/github/carlos_emr/carlos/commn/model/Hl7TextMessageInfo.java",
        "src/main/java/io/github/carlos_emr/carlos/commn/model/ProviderLabRoutingModel.java",
        "src/main/java/io/github/carlos_emr/carlos/commn/dao/ProviderLabRoutingDao.java",
        "src/main/java/io/github/carlos_emr/carlos/commn/dao/ProviderLabRoutingDaoImpl.java",
        "src/main/java/io/github/carlos_emr/carlos/commn/dao/InboxResultsDao.java",
        "src/main/java/io/github/carlos_emr/carlos/commn/dao/InboxResultsDaoImpl.java",
        "src/main/java/io/github/carlos_emr/carlos/lab/ca/all/upload/RouteReportResults.java",
        "src/main/java/io/github/carlos_emr/carlos/lab/ca/all/pageUtil/CreateLabLabel2Action.java",
    ),
    "3a": (
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/model/HRMCategory.java",
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/model/HRMDocument.java",
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/model/HRMDocumentComment.java",
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/model/HRMDocumentSubClass.java",
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/model/HRMDocumentToDemographic.java",
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/model/HRMDocumentToProvider.java",
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/model/HRMSubClass.java",
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/dao/HRMCategoryDao.java",
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/dao/HRMDocumentCommentDao.java",
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/dao/HRMDocumentDao.java",
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/dao/HRMDocumentSubClassDao.java",
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/dao/HRMDocumentToDemographicDao.java",
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/dao/HRMDocumentToProviderDao.java",
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/dao/HRMSubClassDao.java",
    ),
    "3b": (
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/HRMReport.java",
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/HRMReportParser.java",
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/HRMUtil.java",
        "src/main/java/io/github/carlos_emr/carlos/lab/ca/on/HRMResultsData.java",
    ),
    "4a": (
        "src/main/java/io/github/carlos_emr/carlos/eform/util/EFormBrowserRenderPageServlet.java",
        "src/main/java/io/github/carlos_emr/carlos/eform/util/EFormImageViewForPdfGenerationServlet.java",
        "src/main/java/io/github/carlos_emr/carlos/eform/util/EFormSignatureViewForPdfGenerationServlet.java",
        "src/main/java/io/github/carlos_emr/carlos/eform/util/EFormRenderPdfHtmlComposer.java",
    ),
    "4b": (
        "src/main/webapp/WEB-INF/jsp/eform/efmformapconfig_lookup.jsp",
        "src/main/webapp/WEB-INF/jsp/library/eforms/signatureControl.jsp",
        "src/main/webapp/WEB-INF/jsp/signature_pad/tabletSignature.jsp",
    ),
    "5": (
        "src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/ImagePDFCreator.java",
        "src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/ConsultationPDFCreator.java",
        "src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/EctConsultationFormFax2Action.java",
        "src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/EctConsultationFormRequestPrintAction22Action.java",
    ),
    "6a": (
        "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/DocumentUpload2Action.java",
        "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/SplitDocument2Action.java",
        "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/SplitDocumentPdfWork.java",
        "src/main/webapp/WEB-INF/jsp/oscarMDS/Split.jsp",
        "src/main/webapp/WEB-INF/jsp/oscarMDS/Splitclose.jsp",
    ),
    "6b": (
        "src/main/webapp/WEB-INF/jsp/oscarMDS/Index.jsp",
        "src/main/webapp/WEB-INF/jsp/oscarMDS/Page.jsp",
    ),
    "7": (
        "src/main/java/io/github/carlos_emr/carlos/encounter/pageUtil/EctDisplayHRM2Action.java",
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/HRMDisplayReport2Action.java",
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/HRMModifyDocument2Action.java",
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/model/HRMReportCriteria.java",
        "src/main/webapp/WEB-INF/jsp/hospitalReportManager/displayHRMDocList.jsp",
        "src/main/webapp/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp",
    ),
}

TRACK1_BATCH_ORDER: tuple[str, ...] = ("1", "2", "3a", "3b", "4a", "4b", "5", "6a", "6b", "7")

TRACK1_TARGETS: tuple[str, ...] = tuple(
    path for batch in TRACK1_BATCH_ORDER for path in TRACK1_BATCHES[batch]
)

# 2 files explicitly contaminated by explicit GPL-2.0-only SplitDocumentAction.java
GPL2_DERIVATIVE_TARGETS: tuple[str, ...] = (
    "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/SplitDocument2Action.java",
    "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/SplitDocumentPdfWork.java",
)

BATCH8_PHC_GPL2_FILES: tuple[str, ...] = (
    "release/demo.sql",
    "release/unDemo.sql",
    "scripts/migration/o19/fixtures/demo-data/demo.sql",
    "release/OfficeCodes.sql",
    "database/mysql/OfficeCodes.sql",
    "archive/release/config",
)

BATCH8_METADATA_TEMPLATE_FILES: tuple[str, ...] = (
    "utils/headers/indivica.txt",
    "utils/headers/well_emr.txt",
    "pom.xml",
    "README.md",
    "CONTRIBUTING.md",
)

ALL_ALLOWLISTED_PATHS: tuple[str, ...] = (
    TRACK1_TARGETS + BATCH8_PHC_GPL2_FILES + BATCH8_METADATA_TEMPLATE_FILES
)

# 29 Tier B Java classes (external non-target production callers; minimal ABI stubs in CLEAN_BASE_SHA)
TIER_B_CLASSES: tuple[str, ...] = (
    "DemographicExtKey",
    "EReferAttachmentDataDaoImpl",
    "ClinicNbr",
    "ClinicNbrDao",
    "Hl7TextMessageInfo",
    "ProviderLabRoutingModel",
    "ProviderLabRoutingDao",
    "InboxResultsDao",
    "RouteReportResults",
    "HRMCategory",
    "HRMCategoryDao",
    "HRMDocument",
    "HRMDocumentComment",
    "HRMDocumentCommentDao",
    "HRMDocumentDao",
    "HRMDocumentSubClass",
    "HRMDocumentToDemographic",
    "HRMDocumentToDemographicDao",
    "HRMDocumentToProvider",
    "HRMDocumentToProviderDao",
    "HRMReport",
    "HRMReportParser",
    "HRMUtil",
    "HRMResultsData",
    "EFormBrowserRenderPageServlet",
    "EFormRenderPdfHtmlComposer",
    "ImagePDFCreator",
    "ConsultationPDFCreator",
    "EctDisplayHRM2Action",
)

# 22 Tier C Java classes (ZERO non-target production callers; ZERO legacy stubs; banned in specs/char tests/CLEAN_BASE_SHA)
TIER_C_CLASSES: tuple[str, ...] = (
    # Group 1 (5 zero-ref classes)
    "EDTFolder",
    "BillingLegacyReportViewModel",
    "ViewMohFilesViewModel",
    "ClinicNbrDaoImpl",
    "HRMReportCriteria",
    # Group 2 (6 DAO/helper/entity classes)
    "ProviderLabRoutingDaoImpl",
    "InboxResultsDaoImpl",
    "HRMSubClass",
    "HRMDocumentSubClassDao",
    "HRMSubClassDao",
    "SplitDocumentPdfWork",
    # Group 3 (9 single-XML-line Struts 7 actions)
    "BillingLegacyReport2Action",
    "MoveMohFiles2Action",
    "CreateLabLabel2Action",
    "EctConsultationFormFax2Action",
    "EctConsultationFormRequestPrintAction22Action",
    "DocumentUpload2Action",
    "SplitDocument2Action",
    "HRMDisplayReport2Action",
    "HRMModifyDocument2Action",
    # Group 4 (2 mapped web.xml servlets)
    "EFormImageViewForPdfGenerationServlet",
    "EFormSignatureViewForPdfGenerationServlet",
)

# 9 target JSPs present in src/test/resources/policy/jsp-raw-scriptlet-baseline.txt
TARGET_JSPS_IN_RAW_SCRIPTLET_BASELINE: tuple[str, ...] = (
    "src/main/webapp/WEB-INF/jsp/admin/clinicNbrManage.jsp",
    "src/main/webapp/WEB-INF/jsp/billing/CA/ON/viewMOHFiles.jsp",
    "src/main/webapp/WEB-INF/jsp/library/eforms/signatureControl.jsp",
    "src/main/webapp/WEB-INF/jsp/signature_pad/tabletSignature.jsp",
    "src/main/webapp/WEB-INF/jsp/oscarMDS/Split.jsp",
    "src/main/webapp/WEB-INF/jsp/oscarMDS/Index.jsp",
    "src/main/webapp/WEB-INF/jsp/oscarMDS/Page.jsp",
    "src/main/webapp/WEB-INF/jsp/hospitalReportManager/displayHRMDocList.jsp",
    "src/main/webapp/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp",
)

# 19 quarantined guardrail/privilege/regression Java tests (F6)
QUARANTINED_JAVA_TESTS: tuple[str, ...] = (
    "src/test/java/io/github/carlos_emr/carlos/admin/web/ClinicNbrManage2ActionUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/app/contract/MutatorActionGetRejectionContractUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/app/security/UploadActionBindingSecurityUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/MissingBillingActionPrivilegeUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/UntestedBillingActionPrivilegeUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/commn/web/SpringXmlClassReferenceUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/eform/ApCacheLookupParameterResolverUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/encounter/pageUtil/EctDisplayStoredTitleEncodingUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/lab/ca/all/InboxAcknowledgeNotificationRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/lab/gate/LabPatientReadSecurityUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/managers/ConsultationManagerUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/struts/Consolidated3043ConstructorInjectionUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/struts/Consolidated3043FieldShimRegressionUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/utility/ClinicLogoSiteResolutionUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/utility/SonarPathTraversalExclusionPolicyUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/web/AboutAndLicenceNoticeRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/web/InboxPageValuesRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/web/JspJavaScriptEncodingRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/web/JspLineBreakRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/web/XssSinkEncodingJspRegressionTest.java",
)

# 14 quarantined Node tests (F6)
QUARANTINED_NODE_TESTS: tuple[str, ...] = (
    "scripts/jsp-inline-scripts.test.js",
    "scripts/typed-text-request-encoding.test.js",
    "scripts/document-metadata-save.test.js",
    "scripts/eform-bootstrap-scope.test.js",
    "scripts/deb-server-log-audit.test.js",
    "scripts/fax-config-state.test.js",
    "scripts/playwright-suite-manifest.test.js",
    "scripts/tablet-signature-browser-check.js",
    "scripts/eform-saved-signature-image.test.js",
    "scripts/hrm-report-actions.test.js",
    "scripts/hrm-viewer-linked-patient.test.js",
    "scripts/app-findings-log.test.js",
    "scripts/clinical-calculators.test.js",
    "scripts/waf-clinical-text-corpus.test.js",
)

# 7 quarantined Python script-tests (F6)
QUARANTINED_PYTHON_TESTS: tuple[str, ...] = (
    "scripts/ci/test_h2_report_evidence.py",
    "scripts/ci/test_mariadb_report_evidence.py",
    "scripts/ci/test_release_adapters.py",
    "scripts/ci/test_ci_browser_fixtures.py",
    "scripts/ci/test_package_lifecycle.py",
    "scripts/ci/test_release_plan_5700.py",
    "scripts/ci/test_release_publication.py",
)

# F1 docs/configs/fixtures excised from Track 1 CLEAN_BASE_SHA
F1_EXCISED_EXACT_PATHS: tuple[str, ...] = (
    "utils/headers/indivica.txt",
    "utils/headers/well_emr.txt",
    "docs/specs/SplitDocument2Action_java.md",
    "docs/struts-actions-detailed.md",
    "docs/eform-browser-pdf-renderer.md",
    "docs/hrm-mutation-deployment.md",
    "docs/annotated-document-copies-design.md",
    "docs/testing/release-2026.08-verification.json",
    "docs/testing/coverage-floor-policy.md",
    "docs/jdk-equivalents-audit.md",
    "docs/pdf-dependency-consolidation-plan.md",
    "docs/prototype-to-vanilla-js-migration-plan.md",
    "docs/unused-files-report.md",
    "docs/oscar19-to-carlos-migration-plan.md",
    "docs/audit/httpclient-4-to-5-migration.md",
    "docs/cds-export.md",
    "docs/o19-review-ledger.md",
    "docs/provider-linking-rules.md",
    "docs/security/content-security-policy.md",
    "docs/ui-tests/app-findings-log.md",
    "docs/archive/split_component_design.odg",
    ".claude/commands/cleanroom-spec/cleanroom-spec.md",
    "scripts/lib/server-log-baseline.tsv",
    "scripts/lint/annotate-improper-unicode.py",
    ".semgrep/README.md",
)

F1_EXCISED_PREFIXES: tuple[str, ...] = (
    "docs/static/javadoc/",
    "docs/superpowers/",
    "docs/archive/xsd/hrm/",
    "docs/archive/mcedt/",
    "docs/archive/legacy-tests/mcedt/",
    "scripts/coverage/floors/",
    "scripts/coverage/evidence/",
    "scripts/fixtures/server-log-",
    "codeql/customizations/",
    ".devcontainer/db/db_data/hrm/LabUpload.",
)

# Narrow Tier A literal allowlist for the Track 1 CLEAN_BASE_SHA Tier C grep gate:
# ONLY SQL table name `HRMSubClass` and HTTP URL patterns `/EForm*ForPdfGenerationServlet`
TIER_A_SQL_TABLE_ALLOWLIST_PREFIXES: tuple[str, ...] = (
    "database/mysql/",
    "src/main/resources/cds-export/source-schema/",
    "src/main/resources/cds-export/source-catalogue.json",
    "scripts/migration/o19/",
    "debian/assets/o19-manifest/",
    "src/main/resources/db/reporting/carlos_report_grants.sql",
    ".devcontainer/db/scripts/development.sql",
)

TIER_A_SERVLET_URL_ALLOWLIST_PATHS: frozenset[str] = frozenset({
    "src/main/webapp/WEB-INF/web.xml",
    "src/main/webapp/WEB-INF/classes/struts.xml",
    "src/main/java/io/github/carlos_emr/carlos/app/HttpMethodGuardFilter.java",
    "src/main/java/io/github/carlos_emr/carlos/sec/LoginFilter.java",
    "src/main/java/io/github/carlos_emr/carlos/eform/util/EFormAssetReferences.java",
    "src/main/java/io/github/carlos_emr/carlos/eform/util/EFormBrowserPdfService.java",
    "src/test/java/io/github/carlos_emr/carlos/app/LoginFilterUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/sec/LoginFilterUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/eform/EFormJspMigrationRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/eform/util/EFormAssetReferencesUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/eform/util/EFormBrowserPdfServiceUnitTest.java",
})

# Phase C files excluded from Role B's batchPaths(k) T_1(k) seal (F2(4))
PHASE_C_EXCLUDED_EXACT: frozenset[str] = frozenset({
    "src/main/webapp/WEB-INF/web.xml",
    "src/main/resources/applicationContext.xml",
    "src/test/resources/test-context-full.xml",
    "src/test/resources/policy/jsp-raw-scriptlet-baseline.txt",
    "scripts/ci/check_gpl2_only_compliance.py",
    "scripts/ci/cleanroom/gpl2_only_allowlist.json",
    "pom.xml",
    ".github/spotbugs/spotbugs-exclude.xml",
    "scripts/fixtures/server-log-signatures-2026.08.txt",
    "scripts/lib/server-log-baseline.tsv",
    "scripts/lint/annotate-improper-unicode.py",
    ".semgrep/README.md",
    "src/main/java/io/github/carlos_emr/carlos/eform/util/EFormAssetContentType.java",
    "scripts/billing-on-clinic-nbr-playwright-checks.js",
    "scripts/lib/hrm-report-list.js",
    *QUARANTINED_JAVA_TESTS,
    *QUARANTINED_NODE_TESTS,
    *QUARANTINED_PYTHON_TESTS,
})

PHASE_C_EXCLUDED_PREFIXES: tuple[str, ...] = (
    "src/main/webapp/WEB-INF/classes/struts-",
    "scripts/coverage/floors/",
    "scripts/coverage/evidence/",
    "codeql/customizations/",
    "docs/",
)
