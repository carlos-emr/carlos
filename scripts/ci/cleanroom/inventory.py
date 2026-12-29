# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Authoritative Track 1 + Option B (r2.1) inventory, Tier B/C partition, and F1/F6 clean-room rules."""
from __future__ import annotations

# Full-file clean-room targets (Tier B stubbed or excised completely in CLEAN_BASE_SHA)
TRACK1_BATCHES: dict[str, tuple[str, ...]] = {
    "1": (
        "src/main/java/io/github/carlos_emr/carlos/commn/model/enumerator/DemographicExtKey.java",
        "src/main/java/io/github/carlos_emr/carlos/commn/dao/EReferAttachmentDataDao.java",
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
        "src/main/webapp/billing/CA/ON/ES.xsl",
        "src/main/webapp/billing/CA/ON/OU.xsl",
        "src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingLegacyReport2ActionUnitTest.java",
        "src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/MoveMohFiles2ActionUnitTest.java",
    ),
    "2": (
        "src/main/java/io/github/carlos_emr/carlos/commn/model/Hl7TextMessageInfo.java",
        "src/main/java/io/github/carlos_emr/carlos/commn/model/Hl7TextMessageInfo2.java",
        "src/main/java/io/github/carlos_emr/carlos/commn/model/ProviderLabRoutingModel.java",
        "src/main/java/io/github/carlos_emr/carlos/commn/dao/ProviderLabRoutingDao.java",
        "src/main/java/io/github/carlos_emr/carlos/commn/dao/ProviderLabRoutingDaoImpl.java",
        "src/main/java/io/github/carlos_emr/carlos/commn/dao/InboxResultsDao.java",
        "src/main/java/io/github/carlos_emr/carlos/commn/dao/InboxResultsDaoImpl.java",
        "src/main/java/io/github/carlos_emr/carlos/lab/ca/all/upload/RouteReportResults.java",
        "src/main/java/io/github/carlos_emr/carlos/lab/ca/all/pageUtil/CreateLabLabel2Action.java",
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
        "src/main/webapp/library/eforms/APCache.js",
        "src/main/webapp/share/css/TabletSignature.css",
        "src/main/webapp/library/eforms/imageControl.js",
        "src/main/webapp/library/eforms/printControl.js",
    ),
    "5": (
        "src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/ImagePDFCreator.java",
        "src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/ConsultationPDFCreator.java",
        "src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/EctConsultationFormFax2Action.java",
        "src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/EctConsultationFormRequestPrintAction22Action.java",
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
    "6a": (
        "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/DocumentUpload2Action.java",
        "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/SplitDocument2Action.java",
        "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/SplitDocumentPdfWork.java",
        "src/main/webapp/WEB-INF/jsp/oscarMDS/Split.jsp",
        "src/main/webapp/WEB-INF/jsp/oscarMDS/Splitclose.jsp",
        "src/main/webapp/WEB-INF/jsp/documentManager/documentUploader.jsp",
        "src/main/webapp/share/javascript/sorter.js",
        "src/main/webapp/share/css/sorter.css",
    ),
    "6b": (
        "src/main/webapp/WEB-INF/jsp/oscarMDS/Index.jsp",
        "src/main/webapp/WEB-INF/jsp/oscarMDS/Page.jsp",
        "src/main/java/io/github/carlos_emr/carlos/mds/data/CategoryData.java",
        "src/main/java/io/github/carlos_emr/carlos/mds/data/PatientInfo.java",
    ),
    "7": (
        "src/main/java/io/github/carlos_emr/carlos/encounter/pageUtil/EctDisplayHRM2Action.java",
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/HRMDisplayReport2Action.java",
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/HRMModifyDocument2Action.java",
        "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/model/HRMReportCriteria.java",
        "src/main/webapp/WEB-INF/jsp/hospitalReportManager/displayHRMDocList.jsp",
        "src/main/webapp/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp",
        "src/main/webapp/hospitalReportManager/hrmActions.js",
    ),
    "8b1": (
        "src/main/java/io/github/carlos_emr/carlos/lab/ca/all/parsers/AlphaHandler.java",
        "src/main/java/io/github/carlos_emr/carlos/lab/ca/all/parsers/CDLHandler.java",
    ),
    "8b2": (
        "src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/privateBilling/PrivateBillingController.java",
        "src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/privateBilling/PrivateBillingDAO.java",
        "src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/privateBilling/PrivateBillingModel.java",
        "src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/administration/GstReport.java",
        "src/main/webapp/WEB-INF/jsp/billing/CA/BC/privateBilling/printPreview.jsp",
        "src/main/webapp/WEB-INF/jsp/billing/CA/BC/privateBilling/viewStatement.jsp",
        "src/main/java/io/github/carlos_emr/carlos/form/pageUtil/tagLib/FormRourkeDiscussionRadioSelect.java",
        "src/main/java/io/github/carlos_emr/carlos/form/model/FormRourke2017Constants.java",
        "src/main/java/io/github/carlos_emr/carlos/form/model/FormRourke2020Constants.java",
        "src/main/java/io/github/carlos_emr/carlos/form/model/FormValuePK.java",
        "src/main/webapp/share/javascript/forms/forms-timed-autosave.js",
        "src/main/webapp/WEB-INF/rourke-tag.tld",
        "src/main/java/io/github/carlos_emr/carlos/encounter/oceanEReferal/pageUtil/OceanEReferralAttachmentUtil.java",
        "src/main/java/io/github/carlos_emr/carlos/commn/dao/EReferAttachmentDao.java",
        "src/main/java/io/github/carlos_emr/carlos/commn/dao/EReferAttachmentDaoImpl.java",
        "src/main/java/io/github/carlos_emr/carlos/commn/model/EReferAttachment.java",
        "src/main/java/io/github/carlos_emr/carlos/commn/model/EReferAttachmentData.java",
        "src/main/java/io/github/carlos_emr/carlos/commn/model/EReferAttachmentDataCompositeKey.java",
        "src/main/java/io/github/carlos_emr/carlos/encounter/oceanEReferal/pageUtil/ERefer2Action.java",
        "src/main/java/io/github/carlos_emr/carlos/managers/NoteManager.java",
        "src/main/resources/oscar/encounter/oscarMeasurements/flowsheets/diabetesQueensFlowsheet.xml",
    ),
}

# Partial-excision files whose contaminated blocks are surgically stubbed in CLEAN_BASE_SHA
TRACK1_PARTIAL_BATCHES: dict[str, tuple[str, ...]] = {
    "2": (
        "src/main/java/io/github/carlos_emr/carlos/commn/dao/Hl7TextInfoDaoImpl.java",
    ),
    "6b": (
        "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/DmsInboxManage2Action.java",
        "src/main/webapp/share/javascript/oscarMDSIndex.js",
    ),
    "8b1": (
        "src/main/java/io/github/carlos_emr/carlos/fax/util/PdfCoverPageCreator.java",
        "src/main/java/io/github/carlos_emr/carlos/utility/ClinicLogoUtility.java",
        "src/main/java/io/github/carlos_emr/carlos/casemgmt/web/CaseManagementEntry2Action.java",
        "src/main/java/io/github/carlos_emr/carlos/webserv/rest/NotesService.java",
    ),
    "8b2": (
        "src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingPreferences.jsp",
        "src/main/webapp/WEB-INF/jsp/billing/CA/BC/billReceipt.jsp",
        "src/main/webapp/WEB-INF/jsp/admin/provideraddarecordhtm.jsp",
        "src/main/webapp/WEB-INF/jsp/admin/providerupdateprovider.jsp",
        "src/main/webapp/WEB-INF/jsp/documentManager/MultiPageDocDisplay.jsp",
        "src/main/webapp/WEB-INF/jsp/documentManager/incomingDocs.jsp",
        "src/main/webapp/css/showDocument.css",
    ),
}

# Strict acyclic PR merge order:
#   PR #7339 (1, 2) -> PR #7340 (4a, 4b, 5) -> PR #7341 (3a, 3b, 6a, 6b, 7) -> PR #4 (8b1, 8b2)
TRACK1_BATCH_ORDER: tuple[str, ...] = (
    "1", "2", "4a", "4b", "5", "3a", "3b", "6a", "6b", "7", "8b1", "8b2",
)

TRACK1_PR_BATCHES: dict[str, tuple[str, ...]] = {
    "track1-pr1": ("1", "2"),
    "track1-pr2": ("4a", "4b", "5"),
    "track1-pr3": ("3a", "3b", "6a", "6b", "7"),
    "track1-pr4": ("8b1", "8b2"),
}

TRACK1_TARGETS: tuple[str, ...] = tuple(
    path for batch in TRACK1_BATCH_ORDER for path in TRACK1_BATCHES[batch]
)

TRACK1_PARTIAL_TARGETS: tuple[str, ...] = tuple(
    path for batch in TRACK1_BATCH_ORDER for path in TRACK1_PARTIAL_BATCHES.get(batch, ())
)

TARGET_TO_BATCH: dict[str, str] = {
    **{path: batch for batch, paths in TRACK1_BATCHES.items() for path in paths},
    **{path: batch for batch, paths in TRACK1_PARTIAL_BATCHES.items() for path in paths},
}

# 2 files explicitly contaminated by explicit GPL-2.0-only SplitDocumentAction.java
GPL2_DERIVATIVE_TARGETS: tuple[str, ...] = (
    "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/SplitDocument2Action.java",
    "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/SplitDocumentPdfWork.java",
)

# 5 verified @phc007 SQL files (written relicense grant in Batch 8a)
BATCH8_PHC_GPL2_FILES: tuple[str, ...] = (
    "release/demo.sql",
    "release/unDemo.sql",
    "scripts/migration/o19/fixtures/demo-data/demo.sql",
    "release/OfficeCodes.sql",
    "database/mysql/OfficeCodes.sql",
)

# 1 reclassified DELETE file (+746L by third-party jswart in 2017; cannot be relicensed by PHC)
BATCH8_DELETE_FILES: tuple[str, ...] = (
    "archive/release/config",
)

BATCH8_METADATA_TEMPLATE_FILES: tuple[str, ...] = (
    "utils/headers/indivica.txt",
    "utils/headers/well_emr.txt",
    "pom.xml",
    "README.md",
    "CONTRIBUTING.md",
)

BATCH8_UI_NOTICE_FILES: tuple[str, ...] = (
    "src/main/resources/oscarResources_en.properties",
    "src/main/resources/oscarResources_es.properties",
    "src/main/resources/oscarResources_fr.properties",
    "src/main/resources/oscarResources_pt_BR.properties",
    "src/main/webapp/gpl.htm",
)

# Exact 91 paths detected by scripts/ci/check_gpl2_only_compliance.py (must match gpl2_only_allowlist.json)
COMPLIANCE_TRACK1_EXPLICIT_PATHS: tuple[str, ...] = (
    # Original 65 explicit GPL-2.0-only targets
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
    "src/main/java/io/github/carlos_emr/carlos/commn/model/Hl7TextMessageInfo.java",
    "src/main/java/io/github/carlos_emr/carlos/commn/model/ProviderLabRoutingModel.java",
    "src/main/java/io/github/carlos_emr/carlos/commn/dao/ProviderLabRoutingDao.java",
    "src/main/java/io/github/carlos_emr/carlos/commn/dao/ProviderLabRoutingDaoImpl.java",
    "src/main/java/io/github/carlos_emr/carlos/commn/dao/InboxResultsDao.java",
    "src/main/java/io/github/carlos_emr/carlos/commn/dao/InboxResultsDaoImpl.java",
    "src/main/java/io/github/carlos_emr/carlos/lab/ca/all/upload/RouteReportResults.java",
    "src/main/java/io/github/carlos_emr/carlos/lab/ca/all/pageUtil/CreateLabLabel2Action.java",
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
    "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/HRMReport.java",
    "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/HRMReportParser.java",
    "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/HRMUtil.java",
    "src/main/java/io/github/carlos_emr/carlos/lab/ca/on/HRMResultsData.java",
    "src/main/java/io/github/carlos_emr/carlos/eform/util/EFormBrowserRenderPageServlet.java",
    "src/main/java/io/github/carlos_emr/carlos/eform/util/EFormImageViewForPdfGenerationServlet.java",
    "src/main/java/io/github/carlos_emr/carlos/eform/util/EFormSignatureViewForPdfGenerationServlet.java",
    "src/main/java/io/github/carlos_emr/carlos/eform/util/EFormRenderPdfHtmlComposer.java",
    "src/main/webapp/WEB-INF/jsp/eform/efmformapconfig_lookup.jsp",
    "src/main/webapp/WEB-INF/jsp/library/eforms/signatureControl.jsp",
    "src/main/webapp/WEB-INF/jsp/signature_pad/tabletSignature.jsp",
    "src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/ImagePDFCreator.java",
    "src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/ConsultationPDFCreator.java",
    "src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/EctConsultationFormFax2Action.java",
    "src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/EctConsultationFormRequestPrintAction22Action.java",
    "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/DocumentUpload2Action.java",
    "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/SplitDocument2Action.java",
    "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/SplitDocumentPdfWork.java",
    "src/main/webapp/WEB-INF/jsp/oscarMDS/Split.jsp",
    "src/main/webapp/WEB-INF/jsp/oscarMDS/Splitclose.jsp",
    "src/main/webapp/WEB-INF/jsp/oscarMDS/Index.jsp",
    "src/main/webapp/WEB-INF/jsp/oscarMDS/Page.jsp",
    "src/main/java/io/github/carlos_emr/carlos/encounter/pageUtil/EctDisplayHRM2Action.java",
    "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/HRMDisplayReport2Action.java",
    "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/HRMModifyDocument2Action.java",
    "src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/model/HRMReportCriteria.java",
    "src/main/webapp/WEB-INF/jsp/hospitalReportManager/displayHRMDocList.jsp",
    "src/main/webapp/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp",
    # 7 copied-method regression fingerprints
    "src/main/java/io/github/carlos_emr/carlos/commn/dao/Hl7TextInfoDaoImpl.java",
    "src/main/java/io/github/carlos_emr/carlos/fax/util/PdfCoverPageCreator.java",
    "src/main/java/io/github/carlos_emr/carlos/utility/ClinicLogoUtility.java",
    "src/main/java/io/github/carlos_emr/carlos/casemgmt/web/CaseManagementEntry2Action.java",
    "src/main/java/io/github/carlos_emr/carlos/webserv/rest/NotesService.java",
    "src/main/java/io/github/carlos_emr/carlos/lab/ca/all/parsers/AlphaHandler.java",
    "src/main/java/io/github/carlos_emr/carlos/lab/ca/all/parsers/CDLHandler.java",
    # 3 unlicensed vendor copyright files
    "src/main/webapp/library/eforms/APCache.js",
    "src/main/webapp/WEB-INF/jsp/billing/CA/BC/privateBilling/printPreview.jsp",
    "src/main/webapp/WEB-INF/jsp/billing/CA/BC/privateBilling/viewStatement.jsp",
)

ALL_ALLOWLISTED_PATHS: tuple[str, ...] = (
    COMPLIANCE_TRACK1_EXPLICIT_PATHS
    + BATCH8_PHC_GPL2_FILES
    + BATCH8_DELETE_FILES
    + BATCH8_METADATA_TEMPLATE_FILES
    + BATCH8_UI_NOTICE_FILES
)

# 46 Tier B Java classes (external non-target production callers; minimal zero-taint ABI stubs in CLEAN_BASE_SHA)
TIER_B_CLASSES: tuple[str, ...] = (
    # Original 29 Track 1 Tier B classes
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
    # 17 Option B Tier B classes (external non-target production / JSP / Hibernate callers)
    "EReferAttachmentDataDao",
    "Hl7TextMessageInfo2",
    "CategoryData",
    "PatientInfo",
    "AlphaHandler",
    "CDLHandler",
    "GstReport",
    "FormRourkeDiscussionRadioSelect",
    "FormRourke2017Constants",
    "FormRourke2020Constants",
    "FormValuePK",
    "OceanEReferralAttachmentUtil",
    "EReferAttachmentDao",
    "EReferAttachment",
    "EReferAttachmentData",
    "EReferAttachmentDataCompositeKey",
    "NoteManager",
)

# 27 Tier C Java classes (ZERO non-target production callers; ZERO legacy stubs; banned in specs/char tests/CLEAN_BASE_SHA)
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
    # Group 5 (5 Option B zero-external-caller classes)
    "PrivateBillingController",
    "PrivateBillingDAO",
    "PrivateBillingModel",
    "EReferAttachmentDaoImpl",
    "ERefer2Action",
)

# 11 excised target JSPs present in src/test/resources/policy/jsp-raw-scriptlet-baseline.txt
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
    "src/main/webapp/WEB-INF/jsp/documentManager/documentUploader.jsp",
    "src/main/webapp/WEB-INF/jsp/billing/CA/BC/privateBilling/printPreview.jsp",
)

# 24 quarantined guardrail/privilege/regression Java tests (F6)
QUARANTINED_JAVA_TESTS: tuple[str, ...] = (
    "src/test/java/io/github/carlos_emr/carlos/admin/web/ClinicNbrManage2ActionUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/app/contract/MutatorActionGetRejectionContractUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/app/security/UploadActionBindingSecurityUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/MissingBillingActionPrivilegeUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/UntestedBillingActionPrivilegeUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/commn/web/SpringXmlClassReferenceUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/eform/ApCacheLookupParameterResolverUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/ConsultationPdfUnicodeUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/encounter/oscarMeasurements/DiabetesFlowsheetNeurologicalExamUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/encounter/oscarMeasurements/ShippedFlowsheetRuleTextGoldenUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/encounter/pageUtil/EctDisplayStoredTitleEncodingUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/lab/ca/all/InboxAcknowledgeNotificationRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/lab/gate/LabPatientReadSecurityUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/managers/ConsultationManagerUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/struts/Consolidated3043ConstructorInjectionUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/struts/Consolidated3043FieldShimRegressionUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/utility/ClinicLogoSiteResolutionUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/utility/SonarPathTraversalExclusionPolicyUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/web/AboutAndLicenceNoticeRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/web/ConsultationFormRequestCppAutoImportRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/web/InboxPageValuesRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/web/JspJavaScriptEncodingRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/web/JspLineBreakRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/web/XssSinkEncodingJspRegressionTest.java",
)

# Tests quarantined out of CLEAN_BASE_SHA that Role B IS permitted to author/seal fresh clean replacements for
ROLE_B_SEALABLE_TESTS: frozenset[str] = frozenset({
    "src/test/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/ConsultationPdfUnicodeUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/mds/data/CategoryDataNullHinCountUnitTest.java",
})

# 16 quarantined Node tests/scripts (F6)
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
    "scripts/billing-on-clinic-nbr-playwright-checks.js",
    "scripts/forms-timed-autosave.test.js",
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

# Dead/unattributed Option B binary icons, GIFs, and orphaned scripts/CSS/XSD excised from CLEAN_BASE_SHA
OPTION_B_DELETED_ASSETS: tuple[str, ...] = (
    "src/main/webapp/share/javascript/jquery/jquery.rotate.1-1.js",
    "src/main/webapp/share/javascript/forms/forms-quill-template-editor.css",
    "src/main/webapp/images/icons/071.png",
    "src/main/webapp/images/icons/101.png",
    "src/main/webapp/images/icons/103.png",
    "src/main/webapp/images/icons/104.png",
    "src/main/webapp/images/icons/114.png",
    "src/main/webapp/images/icons/131.png",
    "src/main/webapp/images/icons/132.png",
    "src/main/webapp/images/icons/172.png",
    "src/main/webapp/images/DMSLoader.gif",
    "src/main/webapp/images/loader.gif",
    "src/main/webapp/images/notprintable.png",
    "src/main/webapp/images/printable.png",
    "src/main/webapp/images/icon-new-window.gif",
    "src/main/resources/org/oscarehr/olis/response.xsd",
    "src/test/resources/flowsheet/shipped-rule-text.golden.txt",
)

# F1 docs/configs/fixtures/Batch-8-GPL2/cleanroom-tooling excised from Track 1 CLEAN_BASE_SHA
F1_EXCISED_EXACT_PATHS: tuple[str, ...] = (
    *BATCH8_PHC_GPL2_FILES,
    *BATCH8_DELETE_FILES,
    *OPTION_B_DELETED_ASSETS,
    "utils/headers/indivica.txt",
    "utils/headers/well_emr.txt",
    "scripts/ci/check_gpl2_only_compliance.py",
    "docs/specs/SplitDocument2Action_java.md",
    "docs/struts-actions-detailed.md",
    "docs/eform-browser-pdf-renderer.md",
    "docs/eform-chrome-bootstrap-scope.md",
    "docs/rich-text-letter-eform.md",
    "docs/pdf-migration-functional-equivalence-findings.md",
    "docs/pdf-font-policy.md",
    "docs/html-pdf-rendering.md",
    "docs/maintable-conversion-scan.md",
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
    "plan.md",
    "CLAUDE.md",
)

F1_EXCISED_PREFIXES: tuple[str, ...] = (
    "scripts/ci/cleanroom/",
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
    "src/test/java/io/github/carlos_emr/carlos/sec/LoginFilterUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/eform/EFormJspMigrationRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/eform/util/EFormAssetReferencesUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/eform/util/EFormBrowserPdfServiceUnitTest.java",
})

# Phase C files excluded from Role B's batchPaths(k) T_1(k) seal (F2(4))
# NOTE: Never place Role B sealed files (e.g., EFormViewRoutes.java, ViewSignatureControl2Action.java,
# DisplayImage2Action.java, EFormAssetContentType.java, hrmActions.js, ConsultationPdfUnicodeUnitTest.java) here!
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
    "scripts/lib/apcache-negative-fault-proof.js",
    "scripts/apcache-negative-fault-proof.test.js",
    "scripts/deb-server-log-audit.sh",
    "scripts/check-report-fonts.sh",
    "scripts/ci/cds-paths.txt",
    "scripts/ci/verify-mariadb-dao-reports.py",
    "scripts/lint/annotate-improper-unicode.py",
    ".semgrep/README.md",
    "src/main/java/io/github/carlos_emr/carlos/mds/data/MDSResultsData.java",
    "src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/OhipClaimFileService.java",
    "src/main/java/io/github/carlos_emr/carlos/integration/mcedt/mailbox/Download2Action.java",
    "src/main/java/io/github/carlos_emr/carlos/inboxhub/inboxdata/LabDataController.java",
    "src/main/java/io/github/carlos_emr/carlos/documentManager/IncomingDocUtil.java",
    "src/main/java/io/github/carlos_emr/carlos/lab/service/MrpRoutingService.java",
    "src/main/webapp/WEB-INF/jsp/documentManager/documentMutationScripts.jspf",
    "src/main/webapp/WEB-INF/jsp/oscarMDS/SegmentDisplay.jsp",
    "src/test/java/io/github/carlos_emr/carlos/commn/dao/DocumentResultsDaoIntegrationTest.java",
    "src/test/java/io/github/carlos_emr/carlos/eform/EFormJspMigrationRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/eform/util/EFormRuntimeNormalizationCacheUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/web/InlineScriptJspRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/hospitalReportManager/HRMReportAccessUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/hospitalReportManager/HRMReportPatientLinkUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/demographic/cdsexport/service/CdsExportHospitalReportReadMariaDbIntegrationTest.java",
    "scripts/lab-forwarding-rules-playwright-checks.js",
    "scripts/document-upload-playwright-checks.js",
    "scripts/inbox-acknowledge-in-place.test.js",
    "scripts/lib/hrm-report-list.js",
    *(p for p in QUARANTINED_JAVA_TESTS if p not in ROLE_B_SEALABLE_TESTS),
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


def is_phase_c_excluded(rel_path: str) -> bool:
    """Return True if rel_path belongs to Phase C wiring/policy/docs and MUST NOT appear in Role B seals."""
    if rel_path.startswith("docs/security/cleanroom/"):
        return False
    if rel_path in PHASE_C_EXCLUDED_EXACT:
        return True
    return any(rel_path.startswith(prefix) for prefix in PHASE_C_EXCLUDED_PREFIXES)
