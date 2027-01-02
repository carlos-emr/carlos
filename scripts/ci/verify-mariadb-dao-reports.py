#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Require complete native evidence, including failed first attempts."""
import argparse
import json
from pathlib import Path
import sys

from junit_evidence import EvidenceError, read_surefire

UNMERGE_FAMILY = "DemographicWebUnmergeIntegrationTest"
UNMERGE_CLASS = "io.github.carlos_emr.carlos.demographic.pageUtil." + UNMERGE_FAMILY
PRESCRIBING_FAMILY = "RxPrescribeMariaDbIntegrationTest"
TIMELINE_FAMILY = "TimelineNoteDaoIntegrationTest"
TIMELINE_CLASS = "io.github.carlos_emr.carlos.casemgmt.dao.TimelineNoteDaoIntegrationTest"
SCHEDULE_TEMPLATE_FAMILY = "ScheduleTemplateLoaderIntegrationTest"
STORED_UPLOAD_FAMILY = "StoredLabUploadIntegrationTest"
BOUND_FAMILIES = {
    "TeleplanRemittanceLocksDaoIntegrationTest":
        "io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanRemittanceLocksDaoIntegrationTest",
    "LegacyJdbcJpaDaoIntegrationTest": "io.github.carlos_emr.carlos.db.LegacyJdbcJpaDaoIntegrationTest",
    "MeasurementServiceWriteReadIntegrationTest":
        "io.github.carlos_emr.carlos.webserv.rest.MeasurementServiceWriteReadIntegrationTest",
    "EFormInstanceServiceIntegrationTest":
        "io.github.carlos_emr.carlos.eform.EFormInstanceServiceIntegrationTest",
    "ConsultDocsDaoIntegrationTest": "io.github.carlos_emr.carlos.commn.dao.ConsultDocsDaoIntegrationTest",
    "DxAssociationRebuildDaoIntegrationTest":
        "io.github.carlos_emr.carlos.dxresearch.service.DxAssociationRebuildDaoIntegrationTest",
    TIMELINE_FAMILY: TIMELINE_CLASS,
    STORED_UPLOAD_FAMILY: "io.github.carlos_emr.carlos.lab.ca.all." + STORED_UPLOAD_FAMILY,
    SCHEDULE_TEMPLATE_FAMILY: "io.github.carlos_emr.carlos.appointment.service.ScheduleTemplateLoaderIntegrationTest",
    "Oscar19ImportedTextMariaDbIntegrationTest":
        "io.github.carlos_emr.carlos.commn.dao.Oscar19ImportedTextMariaDbIntegrationTest",
    "Oscar19ImportedBillingMariaDbIntegrationTest":
        "io.github.carlos_emr.carlos.commn.dao.Oscar19ImportedBillingMariaDbIntegrationTest",
    UNMERGE_FAMILY: UNMERGE_CLASS,
    PRESCRIBING_FAMILY: "io.github.carlos_emr.carlos.managers." + PRESCRIBING_FAMILY,
    "UserPropertyDAOIntegrationTest": "io.github.carlos_emr.carlos.commn.dao.UserPropertyDAOIntegrationTest",
    "DrugDaoIntegrationTest": "io.github.carlos_emr.carlos.commn.dao.DrugDaoIntegrationTest",
    "BilledProviderReportDaoIntegrationTest":
        "io.github.carlos_emr.carlos.commn.dao.BilledProviderReportDaoIntegrationTest",
    "OscarAppointmentDaoStatusFilterIntegrationTest":
        "io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDaoStatusFilterIntegrationTest",
    "ReportConnectionLeaseIntegrationTest":
        "io.github.carlos_emr.carlos.report.reportByTemplate.ReportConnectionLeaseIntegrationTest",
    "BillingOnOutputFilenamesIntegrationTest":
        "io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnOutputFilenamesIntegrationTest",
    "BillingOnFileAccessServiceIntegrationTest":
        "io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnFileAccessServiceIntegrationTest",
    "BillingOnSiteVisibilityIntegrationTest":
        "io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnSiteVisibilityIntegrationTest",
    "JdbcConnectorMariaDbIntegrationTest": "io.github.carlos_emr.carlos.utility.JdbcConnectorMariaDbIntegrationTest",
    "BillingOnFormInpatientMariaDbIntegrationTest":
        "io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnFormInpatientMariaDbIntegrationTest",
    "BillingOnInvoiceBalanceMariaDbIntegrationTest":
        "io.github.carlos_emr.carlos.commn.dao.BillingOnInvoiceBalanceMariaDbIntegrationTest",
    "TeleplanExportMariaDbIntegrationTest":
        "io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanExportMariaDbIntegrationTest",
    "IncomingDocumentQueuePreferenceIntegrationTest":
        "io.github.carlos_emr.carlos.documentManager.IncomingDocumentQueuePreferenceIntegrationTest",
    "ScheduleDateOverrideServiceIntegrationTest":
        "io.github.carlos_emr.carlos.schedule.service.ScheduleDateOverrideServiceIntegrationTest",
    "LabMeasurementFilingQueueDaoIntegrationTest":
        "io.github.carlos_emr.carlos.commn.dao.LabMeasurementFilingQueueDaoIntegrationTest",
    "FormBPMHDaoPersistenceIntegrationTest":
        "io.github.carlos_emr.carlos.commn.dao.FormBPMHDaoPersistenceIntegrationTest",
    "SpecialistContactEditPersisterIntegrationTest":
        "io.github.carlos_emr.carlos.utility.SpecialistContactEditPersisterIntegrationTest",
    "RptFormQueryIntegrationTest":
        "io.github.carlos_emr.carlos.report.pageUtil.RptFormQueryIntegrationTest",
    "ScheduleContextPersisterIntegrationTest":
        "io.github.carlos_emr.carlos.schedule.workspace.ScheduleContextPersisterIntegrationTest",
    "ScheduleMovePersisterIntegrationTest":
        "io.github.carlos_emr.carlos.schedule.workspace.ScheduleMovePersisterIntegrationTest",
}

CRITICAL = {
    "MariaDbDaoHarnessIntegrationTest": 1,
    "MeasurementDaoIntegrationTest": 1,
    "MeasurementsExtDaoIntegrationTest": 1,
    "ProviderLabRoutingDaoIntegrationTest": 3,
    "BillingONCHeader1DaoIntegrationTest": 1,
}
# Surefire's default JUnit 5 names distinguish both boolean invocations. Counts
# alone cannot prove archive-failure or demographic-audit regressions executed.
REQUIRED_CASES = {
    "TeleplanRemittanceLocksDaoIntegrationTest": {
        "shouldAllowAnotherSessionToReacquireTheFolio_afterTransactionCompletion(Outcome)[1]",
        "shouldAllowAnotherSessionToReacquireTheFolio_afterTransactionCompletion(Outcome)[2]",
        "shouldAllowAnotherSessionToReacquireTheFolio_afterTransactionCompletion(Outcome)[3]",
    },
    "LegacyJdbcJpaDaoIntegrationTest": {
        "shouldCommitBothWrites_whenLegacyConnectionWrapperCloses",
        "shouldRollBackBothWrites_whenFailureFollowsEarlierWrites",
        "shouldReleaseTheTrackedLeaseOnlyAtJpaCompletion_whenLegacyJdbcCloses(boolean)[1]",
        "shouldReleaseTheTrackedLeaseOnlyAtJpaCompletion_whenLegacyJdbcCloses(boolean)[2]",
    },
    "MeasurementServiceWriteReadIntegrationTest": {
        "shouldStoreOneReading_whenDatedRequestsOverlap",
        "shouldArchiveAndAuditOriginal_whenCorrected",
        "shouldPreserveOriginal_whenReplacementInvalid",
        "shouldHideReadingsForOtherPatients_whenCorrecting",
        "shouldPreserveLabProvenance_whenExtensionsPresent",
        "shouldRollbackCorrection_whenAuditFails",
        "shouldReplaceOnlyOnce_whenCorrectionsOverlap",
        "shouldKeepOnlyReplacementActive_whenOriginalDatedPostIsRetriedAfterCorrection",
        "shouldAcceptDistinctComments_whenArchivedReadingHasSameValueAndTime",
        "shouldPersist4000CharFreeText_whenTypeHasNoValidationRule",
    },
    "ConsultDocsDaoIntegrationTest": {
        "shouldFindActiveConsultAttachments_ofDocumentAcrossRequests",
        "shouldFindActiveEFormAttachments_ofDocumentAcrossEForms",
    },
    "EFormInstanceServiceIntegrationTest": {
        "shouldKeepTheSuccessorLink_whenABrowserDeleteFollowsACommittedRevision",
        "shouldLeaveOriginalAndItsValueIntact_whenTemplateDropsTheSavedChoice",
        "shouldRefreshTheLockedForm_whenAttachmentPreflightSawThePredecessor",
        "shouldKeepTheOwnerRetiredAndLinksIntact_whenASuccessorChainIsInvalid",
    },
    "DxAssociationRebuildDaoIntegrationTest": {
        "shouldKeepCommittedDiagnoses_whenChartsSaveAfterClosingRead",
        "shouldRestoreDiagnosis_whenChartReusesEntryBeforeDelete",
        "shouldKeepManualAdd_whenRebuildDropsGeneratedEntries",
    },
    TIMELINE_FAMILY: {
        "shouldPreserveEditorsAndIssuesForTwentyNotes_withBoundedPageQueries",
        "shouldUseTheRecordedAuthorAndDatabaseCollation_forLegacyAndMixedCaseKeys",
        "shouldKeepTheLoadedUuidAndAuthor_whenRowsChangeBeforeEditorLookup",
        "shouldAvoidAllQueries_whenThePageHasNoLocalOrGroupNotes",
        "shouldBoundLargePageQueriesAndKeepEditorListsIndependent_acrossTheBatchBoundary",
        "shouldFetchDistinctIssueDefinitionsInOneQuery_whenThePersistenceContextIsCold",
        "shouldBoundIssueReadsAcrossColdBodyHydrationAndDisplay(TestReporter)",
        "shouldHydrateIssuesOnlyForReturnedNotes_whenLatestNotesAreLimited",
    },
    STORED_UPLOAD_FAMILY: {
        "shouldFileOnlyTheCorrection_whenTwoStoredMessagesCommitConcurrently",
        "shouldReconcileAfterLockWait_whenCorrectionCommitsDuringOriginalFiling",
    },
    SCHEDULE_TEMPLATE_FAMILY: {"shouldQueryOncePerColumn_whenPublicAndProviderTemplatesShareAName"},
    "UserPropertyDAOIntegrationTest": {
        "shouldReturnTheFirstMatchingRow_whenLegacySingleLineSettingsAreDuplicated",
        "shouldKeepTheLastValueInTheProviderScan_whenLegacyDisplaySettingsAreDuplicated",
    },
    "Oscar19ImportedTextMariaDbIntegrationTest": {"shouldReadCompleteLabFields_whenHydratingImportedRows"},
    "Oscar19ImportedBillingMariaDbIntegrationTest": {"shouldReadCompleteBillingIdentifiers_whenHydratingImportedClaims"},
    "BilledProviderReportDaoIntegrationTest": {
        "shouldPreserveProviderDateDeletionAndDistinctCounts_forPhysicalMariaDb",
        "shouldPreserveDuplicateRolesAndNameOrdering_forProviderReport",
    },
    "OscarAppointmentDaoStatusFilterIntegrationTest": {
        "shouldReturnVisit_fromNativeReports",
    },
    "ReportConnectionLeaseIntegrationTest": {
        "shouldUseConfiguredStatementLimit_whenOpeningTemplateReportingConnection",
        "shouldRollBackStreamingWrites_whenLeaseClosesWithUnreadRows",
        "shouldInitializeEachReportLikeClinicalSessions_whenSetupIsConfigured",
        "shouldRejectClinicalLeaseBeforeAdmission_whenReportCapacityIsAvailable",
        "shouldCommitClinicalWorkAndRejectOverflow_whileReportSlotsAreFull",
        "shouldRetainActiveReportConnection_untilItsQueryDeadline",
        "shouldRetainTheOwnersTransaction_whenThePoolIsExhausted",
        "shouldReleaseOnlyRequestOwnedLeases_whenACursorHasTransferredToAsyncCleanup",
        "shouldRetireBinaryReadHandles_whenTheSessionReturnsToThePool",
        "shouldCloseAnOutstandingLease_whenThePoolHasShutDown",
        "shouldRetireDirtyLoans_whenPoolStops",
        "shouldCloseExactlyOnce_whenAbortingOrInvalidatingWithChangedSessionState",
        "shouldEvictInvalidatedLeases_withoutReusingPhysicalConnection",
        "shouldHonorConfiguredLeakDetection_andCheckoutValidation",
    },
    "BillingOnOutputFilenamesIntegrationTest": {
        "shouldReserveEveryHistoricalName_acrossBothGeneratorsAndImportEvidence",
        "shouldPreservePhysicalEntries_whenMetadataIsMissing",
        "shouldRefuseAllocation_whenTheConfiguredFolderIsUnavailable",
    },
    "BillingOnFileAccessServiceIntegrationTest": {
        "shouldCheckEveryDiskMember_whileAllowingTheirIndividualHtml",
        "shouldRequireAUniqueLegacyOhipOwner_acrossInactiveProvidersAndBothFileTables",
        "shouldKeepTheBillingReadGateAndAllowAnIssuedNonbillingReport_inACoLocatedDirectory",
    },
    "BillingOnFormInpatientMariaDbIntegrationTest": {
        "shouldUseGeneralPractice_whenOntarioSeedHasNoInpatientForm",
        "shouldUseGeneralPractice_whenInpatientShortcutsAreDisabled",
        "shouldUseClinicLayoutOnlyForInpatientVisits_whenInpatientShortcutsAreActive",
    },
    "BillingOnInvoiceBalanceMariaDbIntegrationTest": {
        "shouldPrintTheNetBalanceWithSeparatorsAfterCalculatingInCents",
        "shouldReadInvoiceLevelRowOnce_whenInvoiceCreatedInCarlosIsPaidAgain",
        "shouldSumLinkedRows_whenInvoiceHasNoInvoiceLevelRow",
    },
    "TeleplanExportMariaDbIntegrationTest": {
        "shouldRecoverPublishedFilesWithoutMaskingTheFailure_whenCommitFails(boolean)[1]",
        "shouldRecoverPublishedFilesWithoutMaskingTheFailure_whenCommitFails(boolean)[2]",
        "shouldKeepTheNewerClaimBilled_whenARefusalTargetsTheFirstExport",
        "shouldLeaveTheWholeInvoiceOpen_whenTheSecondClaimHasInvalidUnits",
        "shouldHoldSourceLocksUntilPublicationEnds_evenForInvoiceLinkedForms(boolean)[1]",
        "shouldHoldSourceLocksUntilPublicationEnds_evenForInvoiceLinkedForms(boolean)[2]",
        "shouldPublishTheCorrectedWorkSafeClaim_afterTheFormAndUnitsCommit(String)[1]",
        "shouldPublishTheCorrectedWorkSafeClaim_afterTheFormAndUnitsCommit(String)[2]",
        "shouldPreserveTheFirstCorrection_whenASecondClerkSavesAnOlderReport",
        "shouldKeepCompanionUnits_whenAnotherClerkEditsTheOtherLineOfTheInvoice",
        "shouldApplyAnAdjustmentOnlyOnce_whenReplayedWithinTheSameReportTimestamp",
        "shouldLeaveTheClaimOpenAndSequenceUntouched_whenTheIcbcCheckDigitIsWrong",
        "shouldKeepAmbiguousWcbInvoicesPending_whenTwoFeeLinesShareAnInvoice",
        "shouldLinkIncompleteWorkSafeReports_withoutPublishingOrMarkingBilled",
        "shouldHandOffThePersistedLegacyReportAndBothFees_whenSavingAndBillingWithoutAPackage",
        "shouldHandOffOnePersistedReport_whenSaveAndBillIsRepeated",
        "shouldRefuseLegacyBillingHandoff_whenTheChartReferencesAnUnavailableWcbPackage",
    },
    "BillingOnSiteVisibilityIntegrationTest": {
        "shouldShowUnassignedBillersAndDisks_whenSingleSiteHasSeededPrivacyGrant",
        "shouldRestrictBothViewsAndDiskRows_whenMultisitePrivacyIsGranted",
        "shouldShowUnassignedBillersAndDisks_whenMultisiteHasNoPrivacyGrant",
        "shouldLimitHistoryToTheTeam_whenSingleSiteLoginHasOnlyTeamBillingAndSeededSiteGrants",
        "shouldRequireTeamAndSiteForHistory_whenOnlyTeamBillingAndMultisiteGrantsArePresent",
        "shouldRetainTeamAccessPrecedence_whenBothMultisiteAndTeamPrivacyAreGranted",
        "shouldMarkOnlyTheAuthorizedLegacyClaim_whenTwoBillersShareAnOhipNumber",
        "shouldRemoveOnlyProvisionalDiskOwnership_whenNewOutputCollides(Path)",
    },
    "IncomingDocumentQueuePreferenceIntegrationTest": {
        "shouldReadDefaultWithoutCreatingRows_whenConcurrentPreviewsFindNoPreference",
        "shouldPreserveNullPreference_whenConcurrentPreviewsReadTheDefault",
        "shouldUseStoredSelection_whenConcurrentPreviewsReadThePreference",
        "shouldPersistExplicitSelections_andKeepOtherPreferencesIntact",
        "shouldUpdateExistingNullPreference_whenAQueueIsExplicitlySelected",
        "shouldKeepHistoricalDuplicateIdentities_andUseTheOldestRow",
        "shouldKeepOneRowForOverlappingFirstSelections_withoutBlockingOtherProvidersOrPreviews",
        "shouldPreserveTheLastSelection_whenBothRequestsPreviouslySawNoPreference",
        "shouldRejectExplicitSelectionsWithoutAnOwner",
    },
    "ScheduleDateOverrideServiceIntegrationTest": {
        "shouldRetireCurrentAndInsertReplacement_inOneCommit",
        "shouldKeepCurrentOverrideActive_whenReplacementInsertFails",
        "shouldSerializeOverlappingSaves_thenRetireBothOnDelete",
        *(f"shouldGenerateFromCommittedDays_whenAnOverlappingPopupSavesOrDeletes(boolean)[{index}]"
          for index in (1, 2)),
        "shouldRetireOnlyTheOldRuleRange_andAllowRegenerationAfterACustomDayWasRetired",
        *(f"shouldRollBackTheEntireGeneration_whenACandidateDoesNotBelongToTheRule(String)[{index}]"
          for index in range(1, 5)),
        "shouldRefuseTheWholeTemplate_whenTheProviderNoLongerExists",
        "shouldRefuseAnOlderSameStartFormAfterAnExtension_thenAllowShorteningTheCurrentPeriod",
        "shouldAcceptAnActiveLegacyUnavailablePeriodSelectedByTheEditor",
        "shouldRollBackBothRuleAndDates_whenTheFinalHeaderWriteFails",
        "shouldPreserveSameStartReplacement_editsAndTheExistingOverlapWarning",
        "shouldReplaceOnlyThePeriodRenderedInTheSubmittedTab_whenAnotherTabSelectsTheSameProvider",
        "shouldRetireEveryActiveOverride_whenTheDateHoldsDuplicates",
        "shouldWriteNothing_whenTheProviderDoesNotExist",
        "shouldReadTheLatestCommittedOverride_afterEachReplacement",
    },
    "EncounterFormDaoGroupedHistoryIntegrationTest": {
        "shouldGroupPhysicalHistory_onTheNativeTable",
        "shouldRejectUnregisteredTableBeforeHistorySql_whenIdentifierIsOtherwiseValid",
    },
    "LabRoutingLookupDaoIntegrationTest": {
        "shouldPreserveBcLikeMatchingAndSpireShortestNameLimit_forProviderSearch",
        "shouldNeverMatchMissingCmlHin_evenWithOnePlausiblePatient",
    },
    "LegacyLabUploadDaoIntegrationTest": {
        "shouldKeepMissingIdentifiersUnmatched_withOnePlausibleBlankHinPatient",
        "shouldRejectWholeFile_whenSecondPatientRecordIsMalformed",
    },
    'ReportingPatientListAuditMariaDbIntegrationTest': {
        'shouldCommitPatientNameAudit_withAnUnassignedOrMissingProvider(String)[1]',
        'shouldCommitPatientNameAudit_withAnUnassignedOrMissingProvider(String)[2]',
        'shouldRollbackEarlierNameAudits_whenLaterCheckedFailureEscapes',
        'shouldRollbackEarlierNameAudits_whenLaterPatientEnrichmentFails',
    },
    "AppointmentUpdateDaoIntegrationTest": {
        "shouldReuseReturnedVersion_whenEditEntersTheRepeatedHour",
        "shouldRefuseStoredPatient_beforeArchivalOrMutation",
        "shouldRollbackArchiveAndMutation_whenFlushFails",
        "shouldRollbackArchiveAndEdit_whenReplacementPatientIsDenied",
        "shouldRollbackFieldEditAndArchive_whenAuditFails",
        "shouldAllowAssignedPatientWrite_withoutReadPermission",
    },
    "AppointmentFieldAuditTransactionIntegrationTest": {
        f"shouldRollBackFieldAndArchive_whenAuditDaoLookupFails(AppointmentUpdateAction)[{index}]"
        for index in (1, 2, 3)
    },
    "JdbcConnectorMariaDbIntegrationTest": {
        "shouldRejectMultipleStatements_whenReportingUrlEnablesThem(boolean)[1]",
        "shouldRejectMultipleStatements_whenReportingUrlEnablesThem(boolean)[2]",
        "shouldDiscardUnreadStreamingRows_whenStatementOrLeaseClosesFirst",
        "shouldReplaceTheSession_whenServerIdleTimeoutExpiresDuringTheLease",
        "shouldConnectAndApplyConnectorJYesNo_forLegacyBooleanOptions",
        "shouldKeepConvertedNullsLocal_whenResultSetsUseDifferentZeroDatePolicies",
        "shouldPreserveConnectorJValues_forFloatingAndBitColumns(boolean)[1]",
        "shouldPreserveConnectorJValues_forFloatingAndBitColumns(boolean)[2]",
        "shouldCheckFloatRange_inBothPreparedProtocols(boolean)[1]",
        "shouldCheckFloatRange_inBothPreparedProtocols(boolean)[2]",
        "shouldPreserveZeroFilledTextAndUnsignedTinyIntegers_inBothPreparedProtocols(boolean)[1]",
        "shouldPreserveZeroFilledTextAndUnsignedTinyIntegers_inBothPreparedProtocols(boolean)[2]",
    },
    "TicklerPatientAccessMariaDbIntegrationTest": {
        "shouldRetainClinicalPriorityOrdering_whenUsingTypedCriteria",
        "shouldRollbackLegacyResolution_whenALaterStoredPatientIsDenied",
        "shouldRollbackLegacyResolutionAlias_whenALaterStoredPatientIsDenied",
        "shouldBindFilterValues_andKeepSortHintsOutOfNativeQueryText",

        "shouldAuthorizeTheStoredAndRequestedPatients_beforeFlushingAManagedEdit",
        "shouldDenyTheCurrentStoredPatient_beforeAnyNativeMutation",
        "shouldHoldThePhysicalPatientLock_untilTheMutationTransactionCommits",
        "shouldKeepDiscoveryRowsAndTotals_inOneNativeReadSnapshot",
        "shouldPageAndCountOnlyPermittedRows_afterNativeDeniedBatches",
        "shouldRetainUpdateOnlyAuthority_withoutAddingReadPermission",
        "shouldRollbackEarlierNativeWrites_whenALaterMutationFails",
        "shouldRollbackManagedFieldChanges_whenValidationReturnsFalse",
    },
    "DrugDaoIntegrationTest": {"shouldScopeScriptLookup_toPersistedPatientOwnership"},
    "CdsImportedDispenseUnitResolverIntegrationTest": {
        "shouldReadReceiptsOncePerPatient_withoutMutatingOriginalDrugsOrSeals",
    },
    PRESCRIBING_FAMILY: {
        "shouldCommitPrescriptionAndDrugs_whenNativeWritesSucceed",
        "shouldRequireReconciliation_whenCommitSucceedsButAcknowledgementIsLost",
        "shouldRollbackHeaderEarlierDrugsAndArchive_whenALaterNativeWriteFails",
        "shouldKeepOneReplacement_whenTwoTransactionsArchiveTheSameMedication",
        "shouldRetainRecordedPrecision_whenOnlyTimeOfDayDiffers",
        "shouldDropOnlyStartPrecision_whenStartDayChanges",
        "shouldDropOnlyWrittenPrecision_whenWrittenDayChanges",
        "shouldRollbackPhysicalState_whenCommitFailsBeforeSubmission",
        "shouldSnapshotReconciledDispensing_whenReplacingMedication",
        "shouldRoundTripWideMedicationAndHistoryFields_withTheInstalledSchema",
        "shouldKeepIndicationsAndDirectionsSeparate_whenTheProductChanges",
        "shouldKeepOriginalActiveAndBatchUnwritten_whenDispensingNeedsReconciliation",
        "shouldStoreExplicitZerosAndRefuseUnrecordedUnits_whenWritingAnOrder",
        "shouldPreserveThePackageOnAnEditedRow_andRefuseIssuingEmptyPatientDirections",
        "shouldKeepTheMeasuredBottleAndUnknownRefills_whenOnlyItsCountIsEdited",
        "shouldRecordTheRenewingClinicianOnTheHeaderAndMedication_whenAnImportedSourceHasAnotherPrescriber",
        "shouldDistinguishStrengthUnitPrefixesInBrandAndCustomNames_underCaseInsensitiveCollation",
        "shouldStoreOmittedDoseBoundsAsNull_forANewOrDifferentProduct",
    },
    "ScheduleSyncMariaDbIntegrationTest": {
        "shouldApplyProgramProviderPatientFilters_whilePagingNativeTies",
        "shouldContinuePastRestrictedCharts_withoutReturningAFalseEmptyNativePage",
        "shouldExtendLegacyTiePages_toCompleteNativeTimestampGroups",
        "shouldKeepASingleRepeatableReadSnapshot_acrossNativeBatchQueries",
        "shouldPageArchiveTiesWithoutLoss_onTheNativeSchema",
        "shouldPageCurrentTiesWithoutLoss_onTheNativeSchema",
        "shouldPropagateASecondNativeQueryFailure_withoutReturningAPartialPage",
        "shouldRequireReconciliationForLateWritesBehindAnAlreadyReturnedCursor",
        "shouldRetainTheDaoHardPageLimit_atMaximumNativePageSize",
    },
    "ScheduleContextPersisterIntegrationTest": {
        "shouldSaveBothChoices_whenTwoSessionsSaveFirstChoiceAtOnce",
        "shouldCreateThenUpdate_whenProviderSavesTwice",
        "shouldReturnStoredCollections_whenReadAfterTransaction",
        "shouldKeepOtherColumns_whenPreferencePageSavesAtOnce",
        "shouldReturnCommittedRow_whenAlreadyReadInTransaction",
    },
    "ScheduleMovePersisterIntegrationTest": {
        "shouldAskForOverlap_whenAnotherMoveTakesTheSlotWhileItWaits",
        "shouldStoreTheMove_whenTheUserConfirmedTheOverlap",
        "shouldAskForOverlap_whenAnOvernightVisitFromTheDayBeforeReachesTheSlot",
        "shouldStoreTheMove_whenTheSlotHoldsOnlyACancelledAppointment",
        "shouldRefuseTheMove_whenTheAppointmentChangedSinceTheCheck",
        "shouldRefuseTheMove_whenTheTargetProviderIsNotOnFile",
    },
    "SoapTokenHousekeepingDaoIntegrationTest": {
        *(f"shouldUseEpochExpiryAcrossDatabaseZones_withoutDeletingRecentOrOtherPurposeTokens(String)[{index}]"
          for index in (1, 2, 3)),
        "shouldBoundDeletionBatches_andReportActualIdempotentCounts",
        "shouldRefuseCorruptSoapMetadata_withoutPartiallyDeletingValidRows",
        "shouldRollbackEarlierDeletes_whenALaterDeleteFails",
        "shouldRefuseNonTransactionalStorage_beforeAnyDeletion",
        "shouldRefuseAnExistingTransaction_withoutCommittingOrRollingBackCallerWork",
    },
    "DemographicIdentifierPreservationMariaDbIntegrationTest": {
        "shouldStartItsOwnJpaTransaction_andPreserveUndisclosedIdentifiers",
        "shouldRefreshPreviouslyCachedIdentifiers_afterTakingTheWriteLock",
        "shouldRollbackTheNativeWrite_whenALaterFailureOccurs",
        "shouldRetainExplicitEmptyStringClears_inTheNativeTransaction",
        "shouldReportConflict_withoutOverwritingAnOlderTransactionSnapshot",
    },
    # #6391: the lab-chain row locks on the physical server. Six cases come from the H2 class it
    # extends (they run again on MariaDB), six are its own: the indexes each lock statement can use,
    # that a held lock does not hold up an unrelated accession, and that a real lock wait timeout is
    # recognised as a lock failure. Missing any of them must fail the Ontario Flyway lane.
    "Hl7TextInfoChainLockMariaDbIntegrationTest": {
        "shouldReturnTheAccessionsRowsLowestLabNumberFirst_whenLockingByAccession",
        "shouldIncludeRowsOfOtherAccessions_whenLockingByFillerOrderNumber",
        "shouldLockNothing_whenTheAccessionOrFillerNumberIsBlank",
        "shouldMatchNoRow_whenTheReportHasNoAccession",
        "shouldReturnNull_whenTheReportIsNotStored",
        "shouldRefuseEveryLock_whenThereIsNoTransaction",
        "shouldHaveTheAccessionIndexAvailable_whenLockingByAccession",
        "shouldHaveTheFillerOrderNumberIndexAvailable_whenLockingByFillerOrderNumber",
        "shouldHaveTheLabNumberIndexAvailable_whenLockingTheReportsOwnRow",
        "shouldHaveTheKeyValueIndexAvailable_whenFindingAReportsMeasurements",
        "shouldNotHoldUpAnUnrelatedAccession_whenTheDaoHoldsAnotherOne",
        "shouldRecogniseARealLockWaitTimeoutAsALockFailure_whenAnotherConnectionHoldsTheRow",
    },
    UNMERGE_FAMILY: {
        'shouldRefuseARepeatedUnmerge_withoutAnotherAuditOrRecycleWrite',
        'shouldPreserveEarlierUnmergeAttribution_whenAnActiveLinkIsRemoved',
        'shouldRefuseTheEntireSelection_whenALaterPatientIsNoLongerMerged',
        "shouldRollbackEveryParticipant_whenALaterStorageValueIsMalformed",
        'shouldCanonicalizeAndDeduplicate_whenSelectedIdsHaveEquivalentSpellings',
        'shouldCommitOnlySelectedParticipants_whenTheBatchSucceeds',
        'shouldKeepTheFailureOutcome_whenTheSelectionIsEmpty',
        'shouldRefuseBeforeWrites_whenTheCallerLacksWritePrivilege',
        'shouldRefuseTheWholeSelection_whenAnyIdIsInvalid(String)[1]',
        'shouldRefuseTheWholeSelection_whenAnyIdIsInvalid(String)[2]',
        'shouldRefuseTheWholeSelection_whenAnyIdIsInvalid(String)[3]',
        'shouldRefuseTheWholeSelection_whenAnyIdIsInvalid(String)[4]',
        'shouldRefuseTheWholeSelection_whenAnyIdIsInvalid(String)[5]',
        'shouldRefuseTheWholeSelection_whenAnyIdIsInvalid(String)[6]',
        'shouldRefuseTheWholeSelection_whenAnyIdIsInvalid(String)[7]',
        'shouldRefuseTheWholeSelection_whenAnyPatientIsMissing',
        'shouldRollbackEveryParticipant_whenTheLaterAuditWriteFails',
        'shouldRollbackEveryParticipant_whenTheLaterRecycleWriteFails',
        'shouldUseAuthenticatedAttribution_whenTheRequestSuppliesAnotherProvider',
    },
    "CaseManagementNoteLegacyFlagsMariaDbIntegrationTest": {
        f"{method}(Boolean, Integer, boolean, int)[{index}]"
        for method in (
            "shouldLoadNullableFlags_whenReadingANoteById",
            "shouldLoadNullableFlags_whenReadingANoteIdList",
            "shouldLoadNullableFlags_whenReadingTheNativePatientNoteList",
        )
        for index in range(1, 10)
    } | {
        f"shouldPersistExplicitFlagChanges_whenUpdatingALegacyNullNote(boolean)[{index}]"
        for index in (1, 2)
    } | {
        f"shouldKeepRecordedValues_whenEditingUnrelatedNoteText(Integer)[{index}]"
        for index in (1, 2, 3)
    } | {"shouldUseTheNullablePublishedColumnTypes_onThePhysicalSchema"},
    "SiteRenameClockMariaDbIntegrationTest": {
        'shouldIncludeTheLaterUnrelatedEdit_whenSyncContinuesFromTheRenamedSite(boolean)[1]',
        'shouldIncludeTheLaterUnrelatedEdit_whenSyncContinuesFromTheRenamedSite(boolean)[2]',
        'shouldKeepTheNextSecondFloor_whenThePersistedVersionIsAlreadyLater(boolean)[1]',
        'shouldKeepTheNextSecondFloor_whenThePersistedVersionIsAlreadyLater(boolean)[2]',
        'shouldUseClinicTime_whenTheDatabaseSessionClockDiffers(boolean)[1]',
        'shouldUseClinicTime_whenTheDatabaseSessionClockDiffers(boolean)[2]',
        'shouldUseClinicTime_whenThePersistedVersionIsNull(boolean)[1]',
        'shouldUseClinicTime_whenThePersistedVersionIsNull(boolean)[2]',
    },
    "DemographicMergeMariaDbIntegrationTest": {
        "shouldRefuseDeniedParticipants_beforeAnyDatabaseOrAuditChange",
    },
    # Issue #5298: every write of a demographic update, and of the REST update around it, commits
    # or rolls back together. Each fault and each authorization refusal is a named requirement.
    "DemographicUpdateDaoTransactionIntegrationTest": {
        "shouldCommitArchivePatientAndExtensions_whenEveryWriteSucceeds",
        "shouldLeaveNoArchiveRow_whenThePatientWriteFailsAfterTheArchive",
        "shouldLeaveNoPartialUpdate_whenALaterExtensionWriteFails",
        "shouldRaiseTheRefusalItself_whenAStoredExtensionTakesAHeldKey",
        "shouldWriteNothing_whenTheActorMayNotUpdateDemographics",
        "shouldNotCommitTheUpdate_whenItsAuditRowCannotBeWritten",
        "shouldLeaveNoCustomFieldArchive_whenTheCustomFieldWriteFails",
        "shouldRefuseTheStoredRow_whenCustomFieldsWereChangedInPlace",
        "shouldCommitEveryCompanionWrite_whenTheRestUpdateSucceeds",
        "shouldKeepOneCurrentWaitingListEntry_whenRestUpdatesOverlap",
        "shouldRetireTheLatestWaitingListEntry_whenRemovalOverlapsRestUpdate",
        "shouldPreserveStartDateAndPositions_whenRestEditsWaitingListNote",
        "shouldRetireTheReplacementEntry_whenRemovalWaitsForTheListLock",
        "shouldPreserveWaitingListOrder_whenStartDatesMatch",
        "shouldRollBackCompanionWrites_whenThePatientWriteFails",
        "shouldRollBackCompanionWrites_whenALaterExtensionWriteFails",
        "shouldAnswerTheDuplicateKeyConflict_whenAStoredExtensionTakesAHeldKey",
        "shouldStoreBothExtensions_whenAStoredExtensionFreesTheKeyANewOneTakes",
        "shouldRefuseAndKeepNothing_whenTheWaitingListEntryIsGone",
        "shouldRefuseAndKeepThePatientOffTheList_whenTheEntryWasRemovedThroughTheApplication",
        "shouldRefuseAndPreserveTheWaitingListRow_whenItsHistoryFlagIsNull",
        "shouldSaveThePatient_whenTheRequestNamesNoWaitingList",
        "shouldRefuseBeforeEitherChartChanges_whenAStoredExtensionIsAnotherPatients",
        "shouldKeepEveryExtensionWithThePatient_whateverOwnerWasSent",
        "shouldArchiveThePreviousVersionCode_whenAnObecResponseInvalidatesIt",
        "shouldWriteNothing_whenTheActorMayNotUpdateThisPatient",
        "shouldWriteNothing_whenTheActorMayNotReadDemographics",
        "shouldAnswerNotFound_whenThePatientDoesNotExist",
        "shouldPropagateALockFailure_beforeAnyWrite",
        "shouldCommitTheUpdate_whenTheResourceWasBuiltWithoutADao",
        "shouldKeepNewerIdentifiers_whenRestUpdateStartedFromAnOlderSnapshot",
        "shouldPreserveWaitingListRank_whenDatesAndPositionsMatch",
        "shouldSaveAndArchiveFullLengthFourByteAlertsWhole_whenUpdatedThroughRest",
        "shouldWriteNothing_whenTheActorCannotOpenTheChart",
        "shouldPreservePhysicalExtrasAndDates_whenAReadIsEchoedInAnUnrelatedUpdate",
        "shouldPersistNumbersCommentAndOriginalsWithTheirPhysicalKeys_whenCellAndHomeAreMarked",
        "shouldRollBackTheEntireChart_whenAnOriginalCannotBeRecorded",
    },
    "Growth0To36FormPersistenceIntegrationTest": {
        f"{method}(boolean)[{index}]"
        for method in (
            "shouldRetainCommittedFormAndLogSafely_whenArchiveReadOrWriteFails",
            "shouldCommitDemographicAudit_whenLoadingWithoutAnMrp",
        )
        for index in (1, 2)
    } | {"shouldArchiveWithTheSavesOwnConnection_whenThePoolHasNoSpareConnection"},
    # Issue #5693: every one of the eighteen rehabilitation-study tables must be compared with the
    # retired writer and reader on the physical server, and each rollback and archive case must run.
    "RehabStudyFormDaoIntegrationTest": {
        f"shouldStoreAndShowEveryColumn_exactlyAsTheRetiredRecordDid(RehabStudyFormType)[{index}]"
        for index in range(1, 19)
    } | {
        f"shouldRetainTheCommittedFormAndLogSafely_whenTheArchiveReadOrWriteFails(boolean)[{index}]"
        for index in (1, 2)
    } | {
        "shouldRollBackEarlierFormWrites_whenALaterVersionIsRefused",
        "shouldRollBackAnEarlierInsert_whenARelatedDatabaseWriteFails",
        "shouldRollBackTheGeneratedInsert_whenTheServiceFailsAfterFlushing",
        "shouldCommitTheDemographicAudit_whenStartingANewForm",
        "shouldArchiveWithTheSavesOwnConnection_whenThePoolHasNoSpareConnection",
        # Two versions committed together keep an XML copy each, and both restore (#5693 review).
        "shouldKeepAndRestoreEachVersionsArchive_whenTwoVersionsCommitTogether",
    },
    "LabMeasurementFilingQueueDaoIntegrationTest": {
        "shouldRejectQueueMutations_whenNoTransactionIsActive",
        "shouldStoreZeroSentinelForNullPatient_andCompleteOnlyMatchingPatient",
        "shouldUpsertPatientAndResetDeferral_whenReenqueueingExistingLab",
        "shouldDiscardPendingRow_onlyWhenReportInfoIsMissing",
        "shouldPageDueEntriesInOrder_andReportHighestQueuedLabNo",
        "shouldRestoreCompletedEntry_whenFilingTransactionRollsBack",
    },
    "FormBPMHDaoPersistenceIntegrationTest": {
        "shouldPersistAndReloadWideMedicationHistoryAndNote_beyondLegacyBlobLimit",
        "shouldPreserveBlankAndNullableFields_whenSavingMinimalBpmhRecord",
    },
    "SpecialistContactEditPersisterIntegrationTest": {
        "shouldPersistAddressUpdateAndRefreshTimestamp_whenVersionMatches",
        "shouldRejectStaleVersion_withoutMutatingCommittedSpecialist",
        "shouldRollBackInvalidCommaAddress_withoutMutatingCommittedSpecialist",
        "shouldRefuseUpdate_whenCallerLacksDemographicWritePrivilege",
    },
    "RptFormQueryIntegrationTest": {
        "shouldBindStoredPredicatesFromDatabase_andIgnoreForgedRequestSql",
        "shouldRefuseInactiveOrDeletedFilter_whenSubmittedByStaleBrowserForm",
    },
}
# AbstractDaoFindAllOrderingIntegrationTest pins issue #5308 where it matters: MariaDB returns an
# unordered page in secondary-index order, so its paging cases must execute on the physical server.
# CaseManagementIssueDAO adds one duplicate-link case on the legacy Flyway schema only.
REQUIRED = {"generated": {TIMELINE_FAMILY: len(REQUIRED_CASES[TIMELINE_FAMILY]),
                         "DxAssociationRebuildDaoIntegrationTest": 3,
                         "AppointmentFieldAuditTransactionIntegrationTest": 3,
                          "BilledProviderReportDaoIntegrationTest": 2,
                          "OscarAppointmentDaoStatusFilterIntegrationTest": 9,
                          "ReportConnectionLeaseIntegrationTest": len(REQUIRED_CASES["ReportConnectionLeaseIntegrationTest"]),
                          "AppointmentUpdateDaoIntegrationTest": 19,**CRITICAL, "FixedJasperReportDaoIntegrationTest": 2, "PatientEndYearStatementIntegrationTest": 5, "PatientEndYearStatementTransactionIntegrationTest": 2, "LegacyLabUploadDaoIntegrationTest": 8, "LabRoutingLookupDaoIntegrationTest": 6, "MeasurementPatientMatchMariaDbIntegrationTest": 11,
                          "JdbcConnectorMariaDbIntegrationTest": 52,
                          "TeleplanRemittanceLocksDaoIntegrationTest": 3,
                          "LegacyJdbcJpaDaoIntegrationTest": 4,
                          "BillingHistoryDaoIntegrationTest": 1, "LookupDaoIntegrationTest": 1,
                          "AbstractDaoFindAllOrderingIntegrationTest": 6,
                          "CaseManagementIssueDAOIntegrationTest": 21,
                          "ConsultationListProjectionIntegrationTest": 17,
                          "BCAR2020FormSaveTransactionIntegrationTest": 15,
                          "RxCorrectionSaveRollbackIntegrationTest": 2,
                          "RxStrictAuditIntegrationTest": 1, "RxSaveReceiptCommitIntegrationTest": 19,
                          "RxConcurrencyIntegrationTest": 6,
                          "RxFavoriteGroupIntegrationTest": 6,
                          "RxFavoriteCopyIntegrationTest": 1,
                          "RxRestPrescriptionRollbackIntegrationTest": 1,
                          "DemographicMergeMariaDbIntegrationTest": 9,
                          "DemographicUpdateDaoTransactionIntegrationTest": 37,
                          UNMERGE_FAMILY: 19,
                          "SiteRenameClockMariaDbIntegrationTest": 8,
                          "DemographicIdentifierPreservationMariaDbIntegrationTest": 5,
                          "ScheduleSyncMariaDbIntegrationTest": 9,
                          "ScheduleContextPersisterIntegrationTest": len(REQUIRED_CASES["ScheduleContextPersisterIntegrationTest"]),
                          "ScheduleMovePersisterIntegrationTest": len(REQUIRED_CASES["ScheduleMovePersisterIntegrationTest"]),
                          PRESCRIBING_FAMILY: len(REQUIRED_CASES[PRESCRIBING_FAMILY]),
                          "UserPropertyDAOIntegrationTest": len(REQUIRED_CASES["UserPropertyDAOIntegrationTest"]),
                          "CdsImportedDispenseUnitResolverIntegrationTest": 1,
                          "DrugDaoIntegrationTest": 1,
                          "TicklerPatientAccessMariaDbIntegrationTest": 12,
                          "ReportingPatientListAuditMariaDbIntegrationTest": 4,
                          "SoapTokenHousekeepingDaoIntegrationTest": 8,
                          "Growth0To36FormPersistenceIntegrationTest": 20, "EncounterFormDaoGroupedHistoryIntegrationTest": 2,
                          "RehabStudyFormDaoIntegrationTest": 69,
                          "LabMeasurementFilingQueueDaoIntegrationTest": 6,
                          "FormBPMHDaoPersistenceIntegrationTest": 2,
                          "SpecialistContactEditPersisterIntegrationTest": 4,
                          SCHEDULE_TEMPLATE_FAMILY: 1,
                          "RptFormQueryIntegrationTest": 2},
            "flyway": {TIMELINE_FAMILY: len(REQUIRED_CASES[TIMELINE_FAMILY]),
                         "DxAssociationRebuildDaoIntegrationTest": 3,
                         **CRITICAL, "FixedJasperReportDaoIntegrationTest": 2, "PatientEndYearStatementIntegrationTest": 5, "PatientEndYearStatementTransactionIntegrationTest": 2, "LegacyLabUploadDaoIntegrationTest": 8, "LabRoutingLookupDaoIntegrationTest": 6,
                       "BilledProviderReportDaoIntegrationTest": 2,
                       "LegacyLabNativeMariaDbIntegrationTest": 8, "ConsultationArchiveDaoIntegrationTest": 1,
                       "ArchiveAuditTimestampIntegrationTest": 2,
                       "CaseManagementNoteLockMariaDbIntegrationTest": 16,
                       "Hl7TextInfoChainLockMariaDbIntegrationTest": 12,
                       "Oscar19ImportedTextMariaDbIntegrationTest": 1,
                       "Oscar19ImportedBillingMariaDbIntegrationTest": 1,
                       "MeasurementServiceWriteReadIntegrationTest": 13,
                       "EFormInstanceServiceIntegrationTest": 8,
                       "ConsultDocsDaoIntegrationTest": 9,
                       "LabMeasurementFilingQueueDaoIntegrationTest": 6,
                       "FormBPMHDaoPersistenceIntegrationTest": 2,
                       "SpecialistContactEditPersisterIntegrationTest": 4,
                       SCHEDULE_TEMPLATE_FAMILY: 1,
                       STORED_UPLOAD_FAMILY: len(REQUIRED_CASES[STORED_UPLOAD_FAMILY]),
                       "RptFormQueryIntegrationTest": 2,
                       "CaseManagementNoteLegacyFlagsMariaDbIntegrationTest": 33,
                       "CaseManagementIssueDAOIntegrationTest": 22,
                       "BillingOnFileAccessServiceIntegrationTest": 3,
                       "BillingOnOutputFilenamesIntegrationTest": 3,
                       "BillingOnSiteVisibilityIntegrationTest": 8,
                       "BillingOnInvoiceBalanceMariaDbIntegrationTest": 3,
                       "BillingOnFormInpatientMariaDbIntegrationTest": 3,
                       "IncomingDocumentQueuePreferenceIntegrationTest": 9,
                       "ScheduleDateOverrideServiceIntegrationTest": 19,
                       "ConsultationListProjectionIntegrationTest": 17,
                       "RxCorrectionSaveRollbackIntegrationTest": 2,
                       "DemographicMergeMariaDbIntegrationTest": 9,
                       "DemographicUpdateDaoTransactionIntegrationTest": 37,
                       UNMERGE_FAMILY: 19,
                          "SiteRenameClockMariaDbIntegrationTest": 8,
                          "DemographicIdentifierPreservationMariaDbIntegrationTest": 5,
                          "ScheduleSyncMariaDbIntegrationTest": 9,
                          PRESCRIBING_FAMILY: len(REQUIRED_CASES[PRESCRIBING_FAMILY]),
                          "UserPropertyDAOIntegrationTest": len(REQUIRED_CASES["UserPropertyDAOIntegrationTest"]),
                          "CdsImportedDispenseUnitResolverIntegrationTest": 1,
                          "DrugDaoIntegrationTest": 1,
                          "TicklerPatientAccessMariaDbIntegrationTest": 12,
                          "ReportingPatientListAuditMariaDbIntegrationTest": 4,
                          "SoapTokenHousekeepingDaoIntegrationTest": 8,
                       "Growth0To36FormPersistenceIntegrationTest": 20, "EncounterFormDaoGroupedHistoryIntegrationTest": 2,
                       "RehabStudyFormDaoIntegrationTest": 69},
            "bc-flyway": {TIMELINE_FAMILY: len(REQUIRED_CASES[TIMELINE_FAMILY]),
                         "DxAssociationRebuildDaoIntegrationTest": 3,
                         "FixedJasperReportDaoIntegrationTest": 2, "PatientEndYearStatementTransactionIntegrationTest": 2, "LabRoutingLookupDaoIntegrationTest": 6,
                           "LegacyLabNativeMariaDbIntegrationTest": 8,
                           "ConsultationArchiveDaoIntegrationTest": 1,
                           "ArchiveAuditTimestampIntegrationTest": 2,
                           "CaseManagementNoteLockMariaDbIntegrationTest": 16,
                           "Hl7TextInfoChainLockMariaDbIntegrationTest": 12,
                          "Oscar19ImportedTextMariaDbIntegrationTest": 1,
                           "LabMeasurementFilingQueueDaoIntegrationTest": 6,
                           "FormBPMHDaoPersistenceIntegrationTest": 2,
                           "SpecialistContactEditPersisterIntegrationTest": 4,
                           SCHEDULE_TEMPLATE_FAMILY: 1,
                           STORED_UPLOAD_FAMILY: len(REQUIRED_CASES[STORED_UPLOAD_FAMILY]),
                           "RptFormQueryIntegrationTest": 2,
                       "CaseManagementNoteLegacyFlagsMariaDbIntegrationTest": 33,
                           "BcBillingNativeMariaDbIntegrationTest": 54,
                           "IncomingDocumentQueuePreferenceIntegrationTest": 9,
                           "ScheduleDateOverrideServiceIntegrationTest": 19,
                           "FormXmlImportServiceIntegrationTest": 7,
                           "EFormApColumnLookupIntegrationTest": 2,
                           "AppointmentDaySheetServiceIntegrationTest": 5,
                           "AntenatalReportDaoIntegrationTest": 5,
                           "EFormGroupDaoIntegrationTest": 9,
                           "BcBillingDaoTransactionIntegrationTest": 7,
                           "TeleplanExportMariaDbIntegrationTest": 55,
                           "BCAR2020FormSaveTransactionIntegrationTest": 15,
                           "DemographicMergeMariaDbIntegrationTest": 9,
                           "DemographicUpdateDaoTransactionIntegrationTest": 37,
                           UNMERGE_FAMILY: 19,
                          "SiteRenameClockMariaDbIntegrationTest": 8,
                          "DemographicIdentifierPreservationMariaDbIntegrationTest": 5,
                          "ScheduleSyncMariaDbIntegrationTest": 9,
                          PRESCRIBING_FAMILY: len(REQUIRED_CASES[PRESCRIBING_FAMILY]),
                          "UserPropertyDAOIntegrationTest": len(REQUIRED_CASES["UserPropertyDAOIntegrationTest"]),
                          "CdsImportedDispenseUnitResolverIntegrationTest": 1,
                          "DrugDaoIntegrationTest": 1,
                          "TicklerPatientAccessMariaDbIntegrationTest": 12,
                          "ReportingPatientListAuditMariaDbIntegrationTest": 4,
                          "SoapTokenHousekeepingDaoIntegrationTest": 8,
                           "Growth0To36FormPersistenceIntegrationTest": 20, "EncounterFormDaoGroupedHistoryIntegrationTest": 2,
                           "RehabStudyFormDaoIntegrationTest": 69}}


INBOX_CASES = (
    'shouldCountOnlyTheSelectedPatientLabs_andKeepZeroAndMissingPatientsUnmatched',
    'shouldCountDistinctPatientDocuments_andSeparateUnmatchedAndAcknowledgedRouting',
    'shouldCountDistinctHrmReports_byPatientProviderAndSignoffIndependentlyOfViewed',
    'shouldCompareTheFiltersDateColumns_forLabAndDocumentBoundsOnPhysicalMariaDb',
)
INBOX_CLASS = 'io.github.carlos_emr.carlos.commn.dao.LegacyLabNativeMariaDbIntegrationTest'
BC_PHYSICAL_CASES = {
    'io.github.carlos_emr.carlos.appointment.service.AppointmentDaySheetServiceIntegrationTest': (
        'shouldReadPhysicalIdsAndEditVersions_beforeAcknowledgingNativeDaySheetRows',
        'shouldAcknowledgeOnlyRenderedVersions_whenRowsAreBookedOrEditedAfterPreview',),
    'io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillingDaoTransactionIntegrationTest': (
        'shouldHoldClaimUntilTransactionEnds_whenArchivingALocalPayment',
        'shouldRollBackReprocessingAndHistory_whenTheLastWriteFails',),
    'io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillingNativeMariaDbIntegrationTest': (
        'shouldDistinguishRenamedReplaysFromLaterSubmissions_whenSequenceRollsOver',
        'shouldStopBeforeRejectingAgain_whenAnIdenticalRefusalArrivesAfterSequenceReuse',
        'shouldNotInferANewSubmissionFromAnotherExplanation_whenAnOlderLogWasPurged',
        'shouldRollBackHeadersPaymentsAndHistory_whenARefusalInterruptsAMixedUpload',
        'shouldReadTheCommittedReceipt_whenASettledClaimIsImportedFromOverlappingSnapshots',
        'shouldRecoverFolioAndSequenceFromC02_whenOlderLegacyLogsLackMetadata',
        'shouldArchiveTheIncomingSequence_whenAClaimHasAnOlderRemittance',
        'shouldRollBackRenamedAdjustments_whenTheOriginalPayeeWasStoredOnlyOnTheSummary',
        'shouldKeepTheCurrentSubmissionOpen_whenTheFirstRefusalTargetsAnOlderSequence',
        'shouldUseOnlyTheLinkedWorkSafeReport_forDisplayAndSettlement',
        'shouldImportTheBilledRefusalAndPayment_whenWorkSafeContinuationsFollowTheFee',
        'shouldApplyOneRejection_whenTheFirstWorkSafeReplyIsAContinuation',
        'shouldRequireIntactNotesAndSequences_whenMatchingAWorkSafeRefusal',
        'shouldKeepALaterSubmissionBilled_whenAWorkSafeFormIsResubmitted',
        'shouldStopBeforeRepostingAdjustments_whenAnOlderImportCombinedSplitSummaries',
        'shouldSerializeSplitSummaries_whenConcurrentImportsHaveOnlyAdjustments',
        'shouldSerializeOverlappingRefusals_whenTheFolioHasNoLocalClaim',
        'shouldPreventDoublePayment_whenARenamedMixedFileIsRetriedAfterContention',
        'shouldRequestManualReview_whenLegacyRefusalHasNoArchivedRejection',
        'shouldRequireReconciliation_whenALocalEditMatchesAnUnconfirmedRefusal',
        'shouldRequireReconciliation_whenReassignedProviderSharesAPaymentSequence',
        'shouldRetainThePaymentSequence_whenOnlyAnEarlierRefusalIsUnconfirmed',
        'shouldPreserveCorrection_whenLegacyRefusalHasAnArchivedRejection',
        'shouldExcludeUnrelatedRefusalsFromLocalReports_whenFoliosCoincide',
        'shouldKeepRefusalsForManualReview_whenOnlyTheLocalFolioMatches',
        'shouldRetainSeparatePreEditExplanations_whenVendorTestRefusalsShareASequence',
        'shouldKeepMovedPaymentsOutOfLocalBalancesAndReports_whenFoliosCoincide',
        'shouldCommitTheRefusalAndHistoryOnce_whenReplayedAfterAStatusChange',
        'shouldRetainRefusalsForManualReview_whenTheClaimIsSettledOrMissing',
        'shouldRollBackTheRefusalAndStatus_whenHistoryCannotBeArchived',
        'shouldRetainNumericTimeRules_fromPhysicalTinyintFlags',
        'shouldPreserveCharacterStatusAndCallerWrites_whenReadingCurrentBillState',
        'shouldFailWithoutRecordingPayment_whenValidatedLineIsRemoved'),
    'io.github.carlos_emr.carlos.commn.dao.AntenatalReportDaoIntegrationTest': (
        'shouldRetainPhysicalPlannerTextAndTinyintFlags_whenPatientOwnsTheForm',),
}


def verify_timeline_legacy(reports: Path) -> None:
    if reports.is_symlink() or not reports.is_dir():
        raise EvidenceError("Missing legacy JDBC timeline reports")
    cases = read_surefire(reports / f"TEST-{TIMELINE_CLASS}.xml", TIMELINE_CLASS, "", [])
    names = set()
    for case in cases:
        if case.classname != TIMELINE_CLASS or case.container or case.outcome != "pass" or case.name in names:
            raise EvidenceError("Invalid legacy JDBC timeline case")
        names.add(case.name)
    if not REQUIRED_CASES[TIMELINE_FAMILY].issubset(names):
        raise EvidenceError("Missing legacy JDBC timeline cases")


def verify_schedule_legacy(reports: Path) -> None:
    if reports.is_symlink() or not reports.is_dir():
        raise EvidenceError("Missing legacy JDBC schedule reports")
    suite = BOUND_FAMILIES[SCHEDULE_TEMPLATE_FAMILY]
    cases = read_surefire(reports / f"TEST-{suite}.xml", suite)
    passed = set()
    for case in cases:
        if case.classname != suite or case.container or case.outcome != "pass" or case.name in passed:
            raise EvidenceError("Invalid legacy JDBC schedule case")
        passed.add(case.name)
    if not REQUIRED_CASES[SCHEDULE_TEMPLATE_FAMILY].issubset(passed):
        raise EvidenceError("Missing legacy JDBC schedule case")


def verify(reports: Path, output: Path) -> dict:
    if reports.is_symlink() or not reports.is_dir():
        raise EvidenceError("MariaDB report directory is missing or is a symlink")
    paths = sorted(reports.glob("TEST-*.xml"))
    if not paths:
        raise EvidenceError("No MariaDB DAO reports found")
    counts = {mode: dict(tests=0, failures=0, skipped=0) for mode in REQUIRED}
    families = {mode: dict.fromkeys(required, 0) for mode, required in REQUIRED.items()}
    passed_cases = {mode: {family: set() for family in REQUIRED_CASES} for mode in REQUIRED}
    identities = set()
    inbox_cases = {mode: set() for mode in REQUIRED}
    bc_physical_cases = set()
    collisions = []
    lines = []
    for report in paths:
        mode = ("bc-flyway" if report.stem.endswith("-bc-flyway") else
                "flyway" if report.stem.endswith("-flyway") else "generated")
        suffix = "" if mode == "generated" else mode
        suite = report.stem.removeprefix("TEST-")
        if suffix:
            suite = suite.removesuffix("-" + suffix)
        family = suite.rsplit(".", 1)[-1].split("$", 1)[0]
        diagnostics = []
        cases = read_surefire(report, suite, suffix, diagnostics)
        collisions.extend({"mode": mode, **row} for row in diagnostics)
        for case in cases:
            identity = (mode, *case.identity)
            if identity in identities:
                raise EvidenceError("Duplicate test execution across MariaDB reports")
            identities.add(identity)
            counts[mode]["tests"] += 1
            if case.outcome != "pass":
                counts[mode]["failures" if case.outcome == "failure" else "skipped"] += 1
            if case.classname == INBOX_CLASS and not case.container and case.outcome == 'pass':
                inbox_cases[mode].add(case.name)
            if mode == 'bc-flyway' and case.classname == suite and not case.container and case.outcome == 'pass':
                bc_physical_cases.add((case.classname, case.name))
            if (family in families[mode] and case.outcome == "pass"
                    and (family not in BOUND_FAMILIES or suite == case.classname == BOUND_FAMILIES[family])):
                families[mode][family] += 1
                if family in REQUIRED_CASES and case.classname == suite:
                    passed_cases[mode][family].add(case.name)
            label = f" [{case.container}]" if case.container else ""
            lines.append(f"{mode} {case.outcome}: {case.classname}{label}::{case.name}")
    summary = {"counts": counts, "families": families, "counterCollisions": collisions}
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text("MariaDB DAO integration results\n" + json.dumps(summary, indent=2)
                      + "\n" + "\n".join(lines) + "\n", encoding="utf-8")
    if counts["generated"]["tests"] < 2500:
        raise EvidenceError("Broad MariaDB DAO selection unexpectedly lost coverage")
    for mode, required in REQUIRED.items():
        if counts[mode]["failures"] or counts[mode]["skipped"]:
            raise EvidenceError(f"MariaDB {mode} contains failed, retried, or skipped cases")
        for family, minimum in required.items():
            if families[mode][family] < minimum:
                raise EvidenceError(f"Required MariaDB {mode} coverage missing: {family}")
        for family, names in REQUIRED_CASES.items():
            if family not in required:
                continue
            missing = names - passed_cases[mode][family]
            if missing:
                raise EvidenceError(f"Required MariaDB {mode} cases missing: {family}: " + ", ".join(sorted(missing)))
    for mode in ('flyway', 'bc-flyway'):
        if not set(INBOX_CASES) <= inbox_cases[mode]:
            raise EvidenceError(f'Required MariaDB {mode} inbox case identities missing')
    if not {(family, name) for family, names in BC_PHYSICAL_CASES.items() for name in names} <= bc_physical_cases:
        raise EvidenceError('Required MariaDB bc-flyway physical-type case identities missing')
    return summary


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--reports", type=Path, default=Path("target/surefire-reports"))
    parser.add_argument("--output", type=Path, default=Path("target/mariadb-dao-test-summary.txt"))
    parser.add_argument("--timeline-legacy-reports", type=Path)
    parser.add_argument("--schedule-legacy-reports", type=Path)
    args = parser.parse_args(argv)
    args.output.unlink(missing_ok=True)
    try:
        if args.timeline_legacy_reports is not None:
            verify_timeline_legacy(args.timeline_legacy_reports)
        if args.schedule_legacy_reports is not None:
            verify_schedule_legacy(args.schedule_legacy_reports)
        print(json.dumps(verify(args.reports, args.output), indent=2))
    except Exception as failure:
        reason = str(failure) if isinstance(failure, EvidenceError) else type(failure).__name__
        print(f"MariaDB evidence refused: {reason}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
