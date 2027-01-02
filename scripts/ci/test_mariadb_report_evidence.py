# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Exercise native verdicts with real subprocess exits, including python -O."""
import importlib.util
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch
import defusedxml.ElementTree as ET
from junit_source import java_test_methods
from junit_evidence import display_literal, EvidenceError, read_surefire

SPEC = importlib.util.spec_from_file_location("mariadb_reports", Path(__file__).with_name("verify-mariadb-dao-reports.py"))
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)

# Keep these fixture identities independent of the verifier's requirements: a
# deleted requirement must break the negative control, not delete the test too.
TIMELINE_COLD_CASES = {
    "shouldFetchDistinctIssueDefinitionsInOneQuery_whenThePersistenceContextIsCold",
    "shouldBoundIssueReadsAcrossColdBodyHydrationAndDisplay(TestReporter)",
    "shouldHydrateIssuesOnlyForReturnedNotes_whenLatestNotesAreLimited",
}

GROWTH_REQUIRED_CASES = {
    "shouldRetainCommittedFormAndLogSafely_whenArchiveReadOrWriteFails(boolean)[1]",
    "shouldRetainCommittedFormAndLogSafely_whenArchiveReadOrWriteFails(boolean)[2]",
    "shouldCommitDemographicAudit_whenLoadingWithoutAnMrp(boolean)[1]",
    "shouldCommitDemographicAudit_whenLoadingWithoutAnMrp(boolean)[2]",
    "shouldArchiveWithTheSavesOwnConnection_whenThePoolHasNoSpareConnection",
}

# Issue #5693: one physical comparison per rehabilitation-study table, plus the rollback, audit
# and archive-failure cases. Spelled out here, independently of the verifier.
REHAB_REQUIRED_CASES = {
    *(f"shouldStoreAndShowEveryColumn_exactlyAsTheRetiredRecordDid(RehabStudyFormType)[{index}]"
      for index in range(1, 19)),
    "shouldRetainTheCommittedFormAndLogSafely_whenTheArchiveReadOrWriteFails(boolean)[1]",
    "shouldRetainTheCommittedFormAndLogSafely_whenTheArchiveReadOrWriteFails(boolean)[2]",
    "shouldRollBackEarlierFormWrites_whenALaterVersionIsRefused",
    "shouldRollBackAnEarlierInsert_whenARelatedDatabaseWriteFails",
    "shouldRollBackTheGeneratedInsert_whenTheServiceFailsAfterFlushing",
    "shouldCommitTheDemographicAudit_whenStartingANewForm",
    "shouldArchiveWithTheSavesOwnConnection_whenThePoolHasNoSpareConnection",
    "shouldKeepAndRestoreEachVersionsArchive_whenTwoVersionsCommitTogether",
}


TOKEN_REQUIRED_CASES = {
    "shouldUseEpochExpiryAcrossDatabaseZones_withoutDeletingRecentOrOtherPurposeTokens(String)[1]",
    "shouldUseEpochExpiryAcrossDatabaseZones_withoutDeletingRecentOrOtherPurposeTokens(String)[2]",
    "shouldUseEpochExpiryAcrossDatabaseZones_withoutDeletingRecentOrOtherPurposeTokens(String)[3]",
    "shouldBoundDeletionBatches_andReportActualIdempotentCounts",
    "shouldRefuseCorruptSoapMetadata_withoutPartiallyDeletingValidRows",
    "shouldRollbackEarlierDeletes_whenALaterDeleteFails",
    "shouldRefuseNonTransactionalStorage_beforeAnyDeletion",
    "shouldRefuseAnExistingTransaction_withoutCommittingOrRollingBackCallerWork",
}
SCHEDULE_REQUIRED_CASES = {
    "shouldApplyProgramProviderPatientFilters_whilePagingNativeTies",
    "shouldContinuePastRestrictedCharts_withoutReturningAFalseEmptyNativePage",
    "shouldExtendLegacyTiePages_toCompleteNativeTimestampGroups",
    "shouldKeepASingleRepeatableReadSnapshot_acrossNativeBatchQueries",
    "shouldPageArchiveTiesWithoutLoss_onTheNativeSchema",
    "shouldPageCurrentTiesWithoutLoss_onTheNativeSchema",
    "shouldPropagateASecondNativeQueryFailure_withoutReturningAPartialPage",
    "shouldRequireReconciliationForLateWritesBehindAnAlreadyReturnedCursor",
    "shouldRetainTheDaoHardPageLimit_atMaximumNativePageSize",
}

SCHEDULE_CONTEXT_PERSISTER_REQUIRED_CASES = {
    "shouldSaveBothChoices_whenTwoSessionsSaveFirstChoiceAtOnce",
    "shouldCreateThenUpdate_whenProviderSavesTwice",
    "shouldReturnStoredCollections_whenReadAfterTransaction",
    "shouldKeepOtherColumns_whenPreferencePageSavesAtOnce",
    "shouldReturnCommittedRow_whenAlreadyReadInTransaction",
}

SCHEDULE_MOVE_PERSISTER_REQUIRED_CASES = {
    "shouldAskForOverlap_whenAnotherMoveTakesTheSlotWhileItWaits",
    "shouldStoreTheMove_whenTheUserConfirmedTheOverlap",
    "shouldAskForOverlap_whenAnOvernightVisitFromTheDayBeforeReachesTheSlot",
    "shouldStoreTheMove_whenTheSlotHoldsOnlyACancelledAppointment",
    "shouldRefuseTheMove_whenTheAppointmentChangedSinceTheCheck",
    "shouldRefuseTheMove_whenTheTargetProviderIsNotOnFile",
}

REPORTING_REQUIRED_CASES = {
    'shouldCommitPatientNameAudit_withAnUnassignedOrMissingProvider(String)[1]',
    'shouldCommitPatientNameAudit_withAnUnassignedOrMissingProvider(String)[2]',
    'shouldRollbackEarlierNameAudits_whenLaterCheckedFailureEscapes',
    'shouldRollbackEarlierNameAudits_whenLaterPatientEnrichmentFails',
}

APPOINTMENT_REQUIRED_CASES = {
    "shouldReuseReturnedVersion_whenEditEntersTheRepeatedHour",
    "shouldRefuseStoredPatient_beforeArchivalOrMutation",
    "shouldRollbackArchiveAndMutation_whenFlushFails",
    "shouldRollbackArchiveAndEdit_whenReplacementPatientIsDenied",
    "shouldRollbackFieldEditAndArchive_whenAuditFails",
    "shouldAllowAssignedPatientWrite_withoutReadPermission",
}

APPOINTMENT_FIELD_AUDIT_REQUIRED_CASES = {
    "shouldRollBackFieldAndArchive_whenAuditDaoLookupFails(AppointmentUpdateAction)[1]",
    "shouldRollBackFieldAndArchive_whenAuditDaoLookupFails(AppointmentUpdateAction)[2]",
    "shouldRollBackFieldAndArchive_whenAuditDaoLookupFails(AppointmentUpdateAction)[3]",
}

JDBC_REQUIRED_CASES = {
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
}

RX_REQUIRED_CASES = {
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
}

TICKLER_REQUIRED_CASES = {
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
}

MERGE_REQUIRED_CASES = {"shouldRefuseDeniedParticipants_beforeAnyDatabaseOrAuditChange"}

UNMERGE_REQUIRED_CASES = {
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
}

SITE_CLOCK_REQUIRED_CASES = {
    'shouldIncludeTheLaterUnrelatedEdit_whenSyncContinuesFromTheRenamedSite(boolean)[1]',
    'shouldIncludeTheLaterUnrelatedEdit_whenSyncContinuesFromTheRenamedSite(boolean)[2]',
    'shouldKeepTheNextSecondFloor_whenThePersistedVersionIsAlreadyLater(boolean)[1]',
    'shouldKeepTheNextSecondFloor_whenThePersistedVersionIsAlreadyLater(boolean)[2]',
    'shouldUseClinicTime_whenTheDatabaseSessionClockDiffers(boolean)[1]',
    'shouldUseClinicTime_whenTheDatabaseSessionClockDiffers(boolean)[2]',
    'shouldUseClinicTime_whenThePersistedVersionIsNull(boolean)[1]',
    'shouldUseClinicTime_whenThePersistedVersionIsNull(boolean)[2]',
}

IDENTIFIER_REQUIRED_CASES = {
    "shouldStartItsOwnJpaTransaction_andPreserveUndisclosedIdentifiers",
    "shouldRefreshPreviouslyCachedIdentifiers_afterTakingTheWriteLock",
    "shouldRollbackTheNativeWrite_whenALaterFailureOccurs",
    "shouldRetainExplicitEmptyStringClears_inTheNativeTransaction",
    "shouldReportConflict_withoutOverwritingAnOlderTransactionSnapshot",
}


NATIVE_REQUIRED_CASES = {
    "DrugDaoIntegrationTest": "shouldScopeScriptLookup_toPersistedPatientOwnership",
    "EncounterFormDaoGroupedHistoryIntegrationTest": "shouldGroupPhysicalHistory_onTheNativeTable",
    "LabRoutingLookupDaoIntegrationTest": "shouldPreserveBcLikeMatchingAndSpireShortestNameLimit_forProviderSearch",
}

LEGACY_NOTE_FLAG_REQUIRED_CASES = {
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
} | {"shouldUseTheNullablePublishedColumnTypes_onThePhysicalSchema"}


HL7_CHAIN_LOCK_REQUIRED_CASES = {
    # inherited from the H2 class (they run again on the physical server)
    "shouldReturnTheAccessionsRowsLowestLabNumberFirst_whenLockingByAccession",
    "shouldIncludeRowsOfOtherAccessions_whenLockingByFillerOrderNumber",
    "shouldLockNothing_whenTheAccessionOrFillerNumberIsBlank",
    "shouldMatchNoRow_whenTheReportHasNoAccession",
    "shouldReturnNull_whenTheReportIsNotStored",
    "shouldRefuseEveryLock_whenThereIsNoTransaction",
    # its own
    "shouldHaveTheAccessionIndexAvailable_whenLockingByAccession",
    "shouldHaveTheFillerOrderNumberIndexAvailable_whenLockingByFillerOrderNumber",
    "shouldHaveTheLabNumberIndexAvailable_whenLockingTheReportsOwnRow",
    "shouldHaveTheKeyValueIndexAvailable_whenFindingAReportsMeasurements",
    "shouldNotHoldUpAnUnrelatedAccession_whenTheDaoHoldsAnotherOne",
    "shouldRecogniseARealLockWaitTimeoutAsALockFailure_whenAnotherConnectionHoldsTheRow",
}


class MariaDbReportEvidenceTest(unittest.TestCase):
    def test_bc_teleplan_requires_wcb_handoffs_and_corrections_in_the_physical_lane(self):
        family = 'TeleplanExportMariaDbIntegrationTest'
        suite = MODULE.BOUND_FAMILIES[family]
        wcb_cases = {
            'shouldPreserveTheFirstCorrection_whenASecondClerkSavesAnOlderReport',
            'shouldKeepCompanionUnits_whenAnotherClerkEditsTheOtherLineOfTheInvoice',
            'shouldApplyAnAdjustmentOnlyOnce_whenReplayedWithinTheSameReportTimestamp',
            'shouldHandOffThePersistedLegacyReportAndBothFees_whenSavingAndBillingWithoutAPackage',
            'shouldHandOffOnePersistedReport_whenSaveAndBillIsRepeated',
            'shouldRefuseLegacyBillingHandoff_whenTheChartReferencesAnUnavailableWcbPackage',
        }
        root = Path(__file__).resolve().parents[2]
        plan = json.loads((root / 'docs/testing/release-2026.08-verification.json').read_text())
        checks = {check['id']: check for check in plan['checks']}
        h2, bc = checks['java-all'], checks['java-native-bc-flyway']
        route = h2['routedSkips'][suite]
        self.assertEqual(route['check'], bc['id'])
        self.assertEqual(len(route['cases']), 40)
        self.assertEqual(h2['requiredFamilies'][family], len(route['cases']))
        destinations = {case['name'] for template in route['cases']
                        for case in template.get('destinations', [template])}
        self.assertEqual(len(destinations), 55)
        self.assertEqual(bc['requiredFamilies'][family], len(destinations))
        self.assertEqual(MODULE.REQUIRED['bc-flyway'][family], len(destinations))
        self.assertTrue(wcb_cases <= MODULE.REQUIRED_CASES[family] <= destinations)
        workflow = (root / '.github/workflows/maven-project.yml').read_text()
        block = next(step for step in workflow.split('      - name: ')
                     if step.startswith('Verify BC billing, encounter and day-sheet transactions against the Flyway schema\n'))
        self.assertIn(family, re.search(r'-Dtest=([^\s\'"\\]+)', block).group(1).split(','))
        self.assertIn(family, next(arg[7:] for arg in bc['command'] if arg.startswith('-Dtest=')).split(','))

        self.seed()
        report = self.reports / f'TEST-{suite}-bc-flyway.xml'
        original = report.read_text()
        for name in sorted(wcb_cases):
            with self.subTest(case=name):
                self.assertIn({'name': name, 'container': ''}, route['cases'])
                # A passing replacement preserves the count but loses one clinical outcome.
                report.write_text(original.replace(f'name="{name}"', 'name="unrelatedCase"'))
                self.assert_refused(self.invoke(), f'Required MariaDB bc-flyway cases missing: {family}: {name}')

    def test_prescribing_cases_and_native_counts_match_the_release_plan(self):
        family = 'RxPrescribeMariaDbIntegrationTest'
        suite = 'io.github.carlos_emr.carlos.managers.' + family
        root = Path(__file__).resolve().parents[2]
        plan = json.loads((root / 'docs/testing/release-2026.08-verification.json').read_text())
        checks = {check['id']: check for check in plan['checks']}
        route = checks['java-all']['routedSkips'][suite]
        self.assertEqual({case['name'] for case in route['cases']}, RX_REQUIRED_CASES)
        self.assertEqual(MODULE.REQUIRED_CASES[family], RX_REQUIRED_CASES)
        for mode in ('generated', 'flyway', 'bc-flyway'):
            with self.subTest(mode=mode):
                floor = checks['java-native-' + mode]['requiredFamilies'][family]
                self.assertEqual(floor, len(RX_REQUIRED_CASES))
                self.assertEqual(MODULE.REQUIRED[mode][family], floor)

    def test_flyway_commands_keep_nested_dao_tests_when_selecting_prescription_ownership(self):
        root = Path(__file__).resolve().parents[2]
        workflow = (root / '.github/workflows/maven-project.yml').read_text()
        plan = json.loads((root / 'docs/testing/release-2026.08-verification.json').read_text())
        checks = {check['id']: check for check in plan['checks']}
        for lane, title in (
                ('java-native-flyway', 'Verify critical DAO paths against the Flyway schema'),
                ('java-native-bc-flyway', 'Verify BC billing, encounter and day-sheet transactions against the Flyway schema')):
            block = next(step for step in workflow.split('      - name: ') if step.startswith(title + '\n'))
            hosted = re.search(r'-Dtest=([^\s\'"\\]+)', block).group(1).split(',')
            release = next(arg.removeprefix('-Dtest=') for arg in checks[lane]['command']
                           if arg.startswith('-Dtest=')).split(',')
            for entry_point, selectors in (('GitHub Actions', hosted), ('release verification', release)):
                with self.subTest(lane=lane, entry_point=entry_point):
                    self.assertIn('DrugDaoIntegrationTest', selectors)
                    if lane == 'java-native-flyway':
                        self.assertIn('ProviderLabRoutingDaoIntegrationTest', selectors)
                    # A method filter in these multi-class runs causes Surefire to omit nested JUnit tests.
                    self.assertFalse(any('#' in selector for selector in selectors))

    def test_generated_and_ontario_require_all_routing_dao_tests(self):
        root = Path(__file__).resolve().parents[2]
        plan = json.loads((root / 'docs/testing/release-2026.08-verification.json').read_text())
        checks = {check['id']: check for check in plan['checks']}
        family = 'ProviderLabRoutingDaoIntegrationTest'
        for mode in ('generated', 'flyway'):
            with self.subTest(mode=mode):
                self.assertEqual(MODULE.REQUIRED[mode][family], 3)
                self.assertEqual(checks['java-native-' + mode]['requiredFamilies'][family], 3)

    def test_flyway_requires_the_dated_retry_and_original_form_regressions(self):
        root = Path(__file__).resolve().parents[2]
        workflow = (root / ".github/workflows/maven-project.yml").read_text()
        block = next(step for step in workflow.split("      - name: ")
                     if step.startswith("Verify critical DAO paths against the Flyway schema\n"))
        hosted = re.search(r"-Dtest=([^\s'\"\\]+)", block).group(1).split(",")
        plan = json.loads((root / "docs/testing/release-2026.08-verification.json").read_text())
        check = next(item for item in plan["checks"] if item["id"] == "java-native-flyway")
        release = next(arg.removeprefix("-Dtest=") for arg in check["command"] if arg.startswith("-Dtest="))
        self.seed()
        for family, count, method in (
                ("MeasurementServiceWriteReadIntegrationTest", 13, "shouldStoreOneReading_whenDatedRequestsOverlap"),
                ("MeasurementServiceWriteReadIntegrationTest", 13, "shouldArchiveAndAuditOriginal_whenCorrected"),
                ("MeasurementServiceWriteReadIntegrationTest", 13, "shouldPreserveOriginal_whenReplacementInvalid"),
                ("MeasurementServiceWriteReadIntegrationTest", 13, "shouldHideReadingsForOtherPatients_whenCorrecting"),
                ("MeasurementServiceWriteReadIntegrationTest", 13, "shouldPreserveLabProvenance_whenExtensionsPresent"),
                ("MeasurementServiceWriteReadIntegrationTest", 13, "shouldRollbackCorrection_whenAuditFails"),
                ("MeasurementServiceWriteReadIntegrationTest", 13, "shouldReplaceOnlyOnce_whenCorrectionsOverlap"),
                ("MeasurementServiceWriteReadIntegrationTest", 13, "shouldKeepOnlyReplacementActive_whenOriginalDatedPostIsRetriedAfterCorrection"),
                ("MeasurementServiceWriteReadIntegrationTest", 13, "shouldAcceptDistinctComments_whenArchivedReadingHasSameValueAndTime"),
                ("MeasurementServiceWriteReadIntegrationTest", 13, "shouldPersist4000CharFreeText_whenTypeHasNoValidationRule"),
                ("ConsultDocsDaoIntegrationTest", 9, "shouldFindActiveConsultAttachments_ofDocumentAcrossRequests"),
                ("ConsultDocsDaoIntegrationTest", 9, "shouldFindActiveEFormAttachments_ofDocumentAcrossEForms"),
                ("EFormInstanceServiceIntegrationTest", 8,
                 "shouldKeepTheSuccessorLink_whenABrowserDeleteFollowsACommittedRevision"),
                ("EFormInstanceServiceIntegrationTest", 8,
                 "shouldKeepTheOwnerRetiredAndLinksIntact_whenASuccessorChainIsInvalid"),
                ("EFormInstanceServiceIntegrationTest", 8,
                 "shouldRefreshTheLockedForm_whenAttachmentPreflightSawThePredecessor"),
                ("EFormInstanceServiceIntegrationTest", 8,
                 "shouldLeaveOriginalAndItsValueIntact_whenTemplateDropsTheSavedChoice")):
            with self.subTest(family=family):
                self.assertIn(family, hosted)
                self.assertIn(family, release.split(","))
                self.assertEqual(check["requiredFamilies"][family], count)
                self.assertEqual(MODULE.REQUIRED["flyway"][family], count)
                report = self.reports / f"TEST-{self.suite(family)}-flyway.xml"
                original = report.read_text()
                try:
                    report.write_text(original.replace(method, "otherPassingCase"))
                    self.assert_refused(self.invoke(), "Required MariaDB flyway cases missing: " + family)
                finally:
                    report.write_text(original)

    def test_schedule_template_query_case_is_required_in_every_native_lane(self):
        family = "ScheduleTemplateLoaderIntegrationTest"
        method = "shouldQueryOncePerColumn_whenPublicAndProviderTemplatesShareAName"
        suite = "io.github.carlos_emr.carlos.appointment.service." + family
        root = Path(__file__).resolve().parents[2]
        workflow = (root / ".github/workflows/maven-project.yml").read_text()
        blocks = workflow.split("      - name: ")
        plan = json.loads((root / "docs/testing/release-2026.08-verification.json").read_text())
        checks = {check["id"]: check for check in plan["checks"]}
        self.assertEqual(MODULE.BOUND_FAMILIES[family], suite)
        self.assertEqual(MODULE.REQUIRED_CASES[family], {method})
        self.assertEqual(checks["java-all"]["requiredFamilies"][family], 1)
        self.seed()
        for mode, title in (
                ("generated", "Run existing DAO and critical transaction suites on physical MariaDB"),
                ("flyway", "Verify critical DAO paths against the Flyway schema"),
                ("bc-flyway", "Verify BC billing, encounter and day-sheet transactions against the Flyway schema"),
                ("legacy", "Verify DAO integration with packaged legacy JDBC URLs")):
            with self.subTest(mode=mode):
                block = next(block for block in blocks if block.startswith(title + "\n"))
                hosted = re.search(r"-Dtest=([^\s'\"\\]+)", block).group(1).split(",")
                self.assertIn(family, hosted)
                if mode == "legacy":
                    self.assertIn("--schedule-legacy-reports target/surefire-mariadb-legacy-url", workflow)
                    MODULE.verify_schedule_legacy(self.reports)
                    report = self.reports / f"TEST-{suite}.xml"
                    report.write_text(report.read_text().replace(method, "otherPassingCase"))
                    with self.assertRaisesRegex(EvidenceError, "Missing legacy JDBC schedule case"):
                        MODULE.verify_schedule_legacy(self.reports)
                    continue
                check = checks["java-native-" + mode]
                self.assertEqual(check["requiredFamilies"][family], MODULE.REQUIRED[mode][family])
                selector = next(arg for arg in check["command"] if arg.startswith("-Dtest="))
                self.assertIn(family, selector.removeprefix("-Dtest=").split(","))

    def test_native_lease_cases_are_routed_to_the_required_physical_suite(self):
        family = 'ReportConnectionLeaseIntegrationTest'
        cases = [
            'shouldUseConfiguredStatementLimit_whenOpeningTemplateReportingConnection',
            'shouldRollBackStreamingWrites_whenLeaseClosesWithUnreadRows',
        ]
        root = Path(__file__).resolve().parents[2]
        plan = json.loads((root / 'docs/testing/release-2026.08-verification.json').read_text())
        checks = {check['id']: check for check in plan['checks']}
        route = checks['java-all']['routedSkips'][MODULE.BOUND_FAMILIES[family]]
        self.assertEqual(route['check'], 'java-native-generated')
        self.assertEqual(route['cases'], [{'name': case, 'container': ''} for case in cases])
        self.assertEqual(MODULE.REQUIRED_CASES[family], {
            *cases,
            'shouldInitializeEachReportLikeClinicalSessions_whenSetupIsConfigured',
            'shouldRejectClinicalLeaseBeforeAdmission_whenReportCapacityIsAvailable',
            'shouldCommitClinicalWorkAndRejectOverflow_whileReportSlotsAreFull',
            'shouldRetainActiveReportConnection_untilItsQueryDeadline',
            'shouldRetainTheOwnersTransaction_whenThePoolIsExhausted',
            'shouldReleaseOnlyRequestOwnedLeases_whenACursorHasTransferredToAsyncCleanup',
            'shouldRetireBinaryReadHandles_whenTheSessionReturnsToThePool',
            'shouldCloseAnOutstandingLease_whenThePoolHasShutDown',
            'shouldRetireDirtyLoans_whenPoolStops',
            'shouldCloseExactlyOnce_whenAbortingOrInvalidatingWithChangedSessionState',
            'shouldEvictInvalidatedLeases_withoutReusingPhysicalConnection',
            'shouldHonorConfiguredLeakDetection_andCheckoutValidation',
        })
        self.assertEqual(MODULE.REQUIRED['generated'][family], checks[route['check']]['requiredFamilies'][family])
        # A matching count cannot substitute an unrelated case for a required lease regression.
        self.seed()
        report = self.reports / f'TEST-{MODULE.BOUND_FAMILIES[family]}.xml'
        original = report.read_text()
        for name in sorted(MODULE.REQUIRED_CASES[family]):
            with self.subTest(case=name):
                report.write_text(original.replace(f'name="{name}"', 'name="unrelatedCase"'))
                self.assert_refused(self.invoke(), f'Required MariaDB generated cases missing: {family}: {name}')

    def test_appointment_status_filter_is_routed_to_the_required_physical_case(self):
        family = 'OscarAppointmentDaoStatusFilterIntegrationTest'
        root = Path(__file__).resolve().parents[2]
        plan = json.loads((root / 'docs/testing/release-2026.08-verification.json').read_text())
        checks = {check['id']: check for check in plan['checks']}
        route = checks['java-all']['routedSkips'][MODULE.BOUND_FAMILIES[family]]
        self.assertEqual(route['check'], 'java-native-generated')
        self.assertEqual({case['name'] for case in route['cases']}, MODULE.REQUIRED_CASES[family])
        self.assertEqual(MODULE.REQUIRED['generated'][family], checks[route['check']]['requiredFamilies'][family])

    def test_billed_provider_report_requires_both_recorded_cases_on_the_generated_and_ontario_schemas(self):
        family = 'BilledProviderReportDaoIntegrationTest'
        root = Path(__file__).resolve().parents[2]
        plan = json.loads((root / 'docs/testing/release-2026.08-verification.json').read_text())
        checks = {check['id']: check for check in plan['checks']}
        suite = MODULE.BOUND_FAMILIES[family]
        expected = {case['name'] for case in checks['java-all']['routedSkips'][suite]['cases']}
        self.assertEqual(MODULE.REQUIRED_CASES[family], expected)
        self.seed()
        for mode, check, suffix in (('generated', 'java-native-generated', ''), ('flyway', 'java-native-flyway', '-flyway')):
            with self.subTest(mode=mode):
                self.assertEqual(MODULE.REQUIRED[mode][family], checks[check]['requiredFamilies'][family])
                report = self.reports / f'TEST-{suite}{suffix}.xml'
                original = report.read_text()
                for name in sorted(expected):
                    with self.subTest(case=name):
                        report.write_text(original.replace(f'name="{name}"', 'name="unrelatedCase"'))
                        try:
                            self.assert_refused(self.invoke(), f'Required MariaDB {mode} cases missing: {family}: {name}')
                        finally:
                            report.write_text(original)

    def test_ontario_requires_single_site_and_multisite_billing_results(self):
        family = 'BillingOnSiteVisibilityIntegrationTest'
        names = {
            'shouldShowUnassignedBillersAndDisks_whenSingleSiteHasSeededPrivacyGrant',
            'shouldRestrictBothViewsAndDiskRows_whenMultisitePrivacyIsGranted',
            'shouldShowUnassignedBillersAndDisks_whenMultisiteHasNoPrivacyGrant',
            'shouldLimitHistoryToTheTeam_whenSingleSiteLoginHasOnlyTeamBillingAndSeededSiteGrants',
            'shouldRequireTeamAndSiteForHistory_whenOnlyTeamBillingAndMultisiteGrantsArePresent',
            'shouldRetainTeamAccessPrecedence_whenBothMultisiteAndTeamPrivacyAreGranted',
            'shouldMarkOnlyTheAuthorizedLegacyClaim_whenTwoBillersShareAnOhipNumber',
            'shouldRemoveOnlyProvisionalDiskOwnership_whenNewOutputCollides(Path)',
        }
        self.assertEqual(MODULE.REQUIRED_CASES[family], names)
        self.assertEqual(MODULE.REQUIRED['flyway'][family], len(names))
        root = Path(__file__).resolve().parents[2]
        workflow = (root / '.github/workflows/maven-project.yml').read_text()
        on = next(block for block in workflow.split('      - name: ')
                  if block.startswith('Verify critical DAO paths against the Flyway schema\n'))
        self.assertIn('CARLOS_TEST_MARIADB_PROVINCE=on', on)
        selected = re.search(r'-Dtest=([^\s\'"\\]+)', on).group(1).split(',')
        self.assertIn(family, selected)
        plan = json.loads((root / 'docs/testing/release-2026.08-verification.json').read_text())
        h2 = next(check for check in plan['checks'] if check['id'] == 'java-all')
        route = h2['routedSkips'][MODULE.BOUND_FAMILIES[family]]
        self.assertEqual(route['check'], 'java-native-flyway')
        self.assertEqual({(case['name'], case['container']) for case in route['cases']}, {(name, '') for name in names})
        self.seed()
        report = self.reports / f'TEST-{self.suite(family)}-flyway.xml'
        original = report.read_text()
        for name in names:
            with self.subTest(name=name):
                report.write_text(original.replace(f'name="{name}"', 'name="unrelatedCase"'))
                self.assert_refused(self.invoke(), f'Required MariaDB flyway cases missing: {family}')

    def test_ontario_requires_file_ownership_and_allocation_on_its_real_schema(self):
        suites = {
            'BillingOnFileAccessServiceIntegrationTest': {
                'shouldCheckEveryDiskMember_whileAllowingTheirIndividualHtml',
                'shouldRequireAUniqueLegacyOhipOwner_acrossInactiveProvidersAndBothFileTables',
                'shouldKeepTheBillingReadGateAndAllowAnIssuedNonbillingReport_inACoLocatedDirectory',
            },
            'BillingOnOutputFilenamesIntegrationTest': {
                'shouldReserveEveryHistoricalName_acrossBothGeneratorsAndImportEvidence',
                'shouldPreservePhysicalEntries_whenMetadataIsMissing',
                'shouldRefuseAllocation_whenTheConfiguredFolderIsUnavailable',
            },
        }
        root = Path(__file__).resolve().parents[2]
        plan = json.loads((root / 'docs/testing/release-2026.08-verification.json').read_text())
        workflow = (root / '.github/workflows/maven-project.yml').read_text()
        on = next(block for block in workflow.split('      - name: ')
                  if block.startswith('Verify critical DAO paths against the Flyway schema\n'))
        selected = next(line for line in on.splitlines() if '-Dtest=' in line).split('-Dtest=')[1].split()[0].split(',')
        self.seed()
        for family, names in suites.items():
            for lane in ('java-all', 'java-native-flyway'):
                check = next(check for check in plan['checks'] if check['id'] == lane)
                self.assertEqual(check['requiredFamilies'][family], len(names))
            self.assertIn(family, selected)
            self.assertEqual(MODULE.REQUIRED_CASES[family], names)
            self.assertEqual(MODULE.REQUIRED['flyway'][family], len(names))
            report = self.reports / f'TEST-{self.suite(family)}-flyway.xml'
            original = report.read_text()
            for name in names:
                with self.subTest(name=name):
                    report.write_text(original.replace(f'name="{name}"', 'name="unrelatedCase"'))
                    try:
                        self.assert_refused(self.invoke(), f'Required MariaDB flyway cases missing: {family}')
                    finally:
                        report.write_text(original)

    def test_invoice_balance_requires_every_recorded_case_on_the_ontario_flyway_schema(self):
        # The H2 lane skips every case of this family (it needs the Ontario Flyway schema), so each
        # one must be routed from java-all and required here, or the H2 gate refuses the skip.
        family = 'BillingOnInvoiceBalanceMariaDbIntegrationTest'
        names = {
            'shouldPrintTheNetBalanceWithSeparatorsAfterCalculatingInCents',
            'shouldReadInvoiceLevelRowOnce_whenInvoiceCreatedInCarlosIsPaidAgain',
            'shouldSumLinkedRows_whenInvoiceHasNoInvoiceLevelRow',
        }
        self.assert_ontario_flyway_cases(family, names)

    def test_inpatient_form_requires_every_case_on_the_ontario_flyway_schema(self):
        self.assert_ontario_flyway_cases('BillingOnFormInpatientMariaDbIntegrationTest', {
            'shouldUseGeneralPractice_whenOntarioSeedHasNoInpatientForm',
            'shouldUseGeneralPractice_whenInpatientShortcutsAreDisabled',
            'shouldUseClinicLayoutOnlyForInpatientVisits_whenInpatientShortcutsAreActive',
        })

    def assert_ontario_flyway_cases(self, family, names):
        root = Path(__file__).resolve().parents[2]
        source = (root / 'src/test/java' / (MODULE.BOUND_FAMILIES[family].replace('.', '/') + '.java')).read_text()
        self.assertEqual(java_test_methods(source), names)
        plan = json.loads((root / 'docs/testing/release-2026.08-verification.json').read_text())
        checks = {check['id']: check for check in plan['checks']}
        route = checks['java-all']['routedSkips'][MODULE.BOUND_FAMILIES[family]]
        self.assertEqual(route['check'], 'java-native-flyway')
        self.assertEqual({(case['name'], case['container']) for case in route['cases']}, {(name, '') for name in names})
        self.assertEqual(checks['java-native-flyway']['requiredFamilies'][family], len(names))
        self.assertEqual(MODULE.REQUIRED_CASES[family], names)
        self.assertEqual(MODULE.REQUIRED['flyway'][family], len(names))
        self.seed()
        report = self.reports / f'TEST-{self.suite(family)}-flyway.xml'
        original = report.read_text()
        for name in sorted(names):
            with self.subTest(name=name):
                report.write_text(original.replace(f'name="{name}"', 'name="unrelatedCase"'))
                try:
                    self.assert_refused(self.invoke(), f'Required MariaDB flyway cases missing: {family}')
                finally:
                    report.write_text(original)

    def test_both_provincial_schemas_require_the_stored_message_correction(self):
        family = "StoredLabUploadIntegrationTest"
        cases = ("shouldFileOnlyTheCorrection_whenTwoStoredMessagesCommitConcurrently",
                 "shouldReconcileAfterLockWait_whenCorrectionCommitsDuringOriginalFiling")
        root = Path(__file__).resolve().parents[2]
        workflow = (root / ".github/workflows/maven-project.yml").read_text()
        plan = json.loads((root / "docs/testing/release-2026.08-verification.json").read_text())
        checks = {check["id"]: check for check in plan["checks"]}
        self.assertEqual(checks["java-all"]["requiredFamilies"][family], len(cases))
        self.assertEqual(checks["java-all"]["requiredFamilies"]["LabMeasurementFilingConcurrencyIntegrationTest"], 5)
        self.seed()
        for mode, title in (("flyway", "Verify critical DAO paths against the Flyway schema"),
                            ("bc-flyway", "Verify BC billing, encounter and day-sheet transactions against the Flyway schema")):
            with self.subTest(mode=mode):
                lane = checks["java-native-" + mode]
                block = next(step for step in workflow.split("      - name: ") if step.startswith(title + "\n"))
                self.assertIn(family, re.search(r"-Dtest=([^\s]+)", block).group(1).split(","))
                selection = next(arg.removeprefix("-Dtest=") for arg in lane["command"] if arg.startswith("-Dtest="))
                self.assertIn(family, selection.split(","))
                self.assertEqual(lane["requiredFamilies"][family], len(cases))
                report = self.reports / f"TEST-{self.suite(family)}-{mode}.xml"
                original = report.read_text()
                for case in cases:
                    self.assertIn(f'name="{case}"', original)
                    report.write_text(original.replace(f'name="{case}"', 'name="unrelatedCase"'))
                    try:
                        self.assert_refused(self.invoke(), f"Required MariaDB {mode} cases missing: {family}")
                    finally:
                        report.write_text(original)

    def test_both_provinces_require_the_named_queue_and_schedule_regressions(self):
        root = Path(__file__).resolve().parents[2]
        workflow = (root / '.github/workflows/maven-project.yml').read_text()
        blocks = re.split(r'(?m)^      - name: ', workflow)
        cases = {
            'IncomingDocumentQueuePreferenceIntegrationTest':
                'shouldPreserveTheLastSelection_whenBothRequestsPreviouslySawNoPreference',
            'ScheduleDateOverrideServiceIntegrationTest':
                'shouldGenerateFromCommittedDays_whenAnOverlappingPopupSavesOrDeletes(boolean)[2]',
        }
        self.seed()
        for mode, title in (
                ('flyway', 'Verify critical DAO paths against the Flyway schema'),
                ('bc-flyway', 'Verify BC billing, encounter and day-sheet transactions against the Flyway schema')):
            block = next(block for block in blocks if block.startswith(title + '\n'))
            selected = re.search(r'-Dtest=([^\s\'"\\]+)', block).group(1).split(',')
            for family, name in cases.items():
                with self.subTest(mode=mode, family=family):
                    self.assertIn(family, selected)
                    self.assertIn(name, MODULE.REQUIRED_CASES[family])
                    self.assertEqual(MODULE.REQUIRED[mode][family], len(MODULE.REQUIRED_CASES[family]))
                    report = self.reports / f'TEST-{self.suite(family)}-{mode}.xml'
                    original = report.read_text()
                    report.write_text(original.replace(f'name="{name}"', 'name="unrelatedCase"'))
                    try:
                        self.assert_refused(self.invoke(), f'Required MariaDB {mode} cases missing: {family}')
                    finally:
                        report.write_text(original)

    def test_shipped_flyway_commands_select_the_legacy_note_flag_regressions(self):
        workflow = (Path(__file__).resolve().parents[2]
                    / '.github/workflows/maven-project.yml').read_text()
        blocks = re.split(r'(?m)^      - name: ', workflow)
        for title in (
                'Verify critical DAO paths against the Flyway schema',
                'Verify BC billing, encounter and day-sheet transactions against the Flyway schema'):
            with self.subTest(step=title):
                block = next(block for block in blocks if block.startswith(title + '\n'))
                selection = re.search(r'-Dtest=([^\s\'"\\]+)', block).group(1).split(',')
                self.assertIn('CaseManagementNoteLegacyFlagsMariaDbIntegrationTest', selection)
                self.assertIn('CARLOS_TEST_MARIADB_SCHEMA=flyway', block)
                self.assertIn('-Dgroups=spring-context | mariadb-native', block)

    def test_flyway_evidence_requires_every_legacy_note_flag_case(self):
        family = 'CaseManagementNoteLegacyFlagsMariaDbIntegrationTest'
        self.assertEqual(len(LEGACY_NOTE_FLAG_REQUIRED_CASES), 33)
        for mode in ('flyway', 'bc-flyway'):
            with self.subTest(mode=mode):
                self.assertEqual(MODULE.REQUIRED[mode].get(family, 0), 33)
        self.assertEqual(MODULE.REQUIRED_CASES.get(family, set()), LEGACY_NOTE_FLAG_REQUIRED_CASES)
        self.assertNotIn(family, MODULE.REQUIRED['generated'])

    def test_both_flyway_lanes_require_every_lab_chain_lock_case(self):
        family = 'Hl7TextInfoChainLockMariaDbIntegrationTest'
        workflow = (Path(__file__).resolve().parents[2]
                    / '.github/workflows/maven-project.yml').read_text()
        blocks = re.split(r'(?m)^      - name: ', workflow)
        self.assertEqual(len(HL7_CHAIN_LOCK_REQUIRED_CASES), 12)
        self.assertEqual(MODULE.REQUIRED_CASES.get(family, set()), HL7_CHAIN_LOCK_REQUIRED_CASES)
        # Generated-schema lane allows no skips, so it stays out of generated, while both
        # Ontario and BC Flyway lanes execute and require all 12 physical lock/index cases.
        self.assertNotIn(family, MODULE.REQUIRED['generated'])
        self.seed()
        self.assertEqual(self.invoke().returncode, 0)
        for mode, title in (
                ('flyway', 'Verify critical DAO paths against the Flyway schema'),
                ('bc-flyway', 'Verify BC billing, encounter and day-sheet transactions against the Flyway schema')):
            block = next(block for block in blocks if block.startswith(title + '\n'))
            selection = re.search(r'-Dtest=([^\s\'"\\]+)', block).group(1).split(',')
            self.assertIn(family, selection)
            self.assertEqual(MODULE.REQUIRED[mode].get(family, 0), 12)
            report = self.reports / ("TEST-" + self.suite(family) + "-" + mode + ".xml")
            original = report.read_text()
            for name in sorted(HL7_CHAIN_LOCK_REQUIRED_CASES):
                with self.subTest(mode=mode, case=name):
                    report.write_text(original.replace('name="' + name + '"', 'name="unrelatedCase"'))
                    try:
                        self.assert_refused(self.invoke(),
                                            f'Required MariaDB {mode} cases missing: {family}: {name}')
                    finally:
                        report.write_text(original)
            report.unlink()
            try:
                self.assert_refused(self.invoke(), f'Required MariaDB {mode} coverage missing: {family}')
            finally:
                report.write_text(original)

    def test_beta10_flyway_families_are_required_across_all_native_lanes(self):
        workflow = (Path(__file__).resolve().parents[2]
                    / '.github/workflows/maven-project.yml').read_text()
        blocks = re.split(r'(?m)^      - name: ', workflow)
        expected_cases = {
            'LabMeasurementFilingQueueDaoIntegrationTest': (
                'shouldUpsertPatientAndResetDeferral_whenReenqueueingExistingLab',
                'shouldStoreZeroSentinelForNullPatient_andCompleteOnlyMatchingPatient',
                'shouldRestoreCompletedEntry_whenFilingTransactionRollsBack',
                'shouldPageDueEntriesInOrder_andReportHighestQueuedLabNo',
                'shouldDiscardPendingRow_onlyWhenReportInfoIsMissing',
                'shouldRejectQueueMutations_whenNoTransactionIsActive',
            ),
            'FormBPMHDaoPersistenceIntegrationTest': (
                'shouldPersistAndReloadWideMedicationHistoryAndNote_beyondLegacyBlobLimit',
                'shouldPreserveBlankAndNullableFields_whenSavingMinimalBpmhRecord',
            ),
            'SpecialistContactEditPersisterIntegrationTest': (
                'shouldPersistAddressUpdateAndRefreshTimestamp_whenVersionMatches',
                'shouldRejectStaleVersion_withoutMutatingCommittedSpecialist',
                'shouldRollBackInvalidCommaAddress_withoutMutatingCommittedSpecialist',
                'shouldRefuseUpdate_whenCallerLacksDemographicWritePrivilege',
            ),
            'RptFormQueryIntegrationTest': (
                'shouldBindStoredPredicatesFromDatabase_andIgnoreForgedRequestSql',
                'shouldRefuseInactiveOrDeletedFilter_whenSubmittedByStaleBrowserForm',
            ),
        }
        self.seed()
        self.assertEqual(self.invoke().returncode, 0)
        for family, cases in expected_cases.items():
            self.assertEqual(set(MODULE.REQUIRED_CASES[family]), set(cases))
        for mode, title in (
                ('flyway', 'Verify critical DAO paths against the Flyway schema'),
                ('bc-flyway', 'Verify BC billing, encounter and day-sheet transactions against the Flyway schema')):
            block = next(block for block in blocks if block.startswith(title + '\n'))
            selection = re.search(r'-Dtest=([^\s\'"\\]+)', block).group(1).split(',')
            for family, cases in expected_cases.items():
                count = len(cases)
                with self.subTest(mode=mode, family=family):
                    self.assertIn(family, selection)
                    self.assertEqual(MODULE.REQUIRED[mode].get(family), count)
                    self.assertEqual(MODULE.REQUIRED['generated'].get(family), count)
                    report = self.reports / f'TEST-{self.suite(family)}-{mode}.xml'
                    original = report.read_text()
                    for name in cases:
                        with self.subTest(mode=mode, family=family, case=name):
                            report.write_text(original.replace(f'name="{name}"', 'name="unrelatedCase"'))
                            try:
                                self.assert_refused(self.invoke(),
                                                    f'Required MariaDB {mode} cases missing: {family}: {name}')
                            finally:
                                report.write_text(original)
                    report.unlink()
                    try:
                        self.assert_refused(self.invoke(), f'Required MariaDB {mode} coverage missing: {family}')
                    finally:
                        report.write_text(original)

    def test_rehab_study_evidence_is_required_in_both_flyway_lanes(self):
        family = 'RehabStudyFormDaoIntegrationTest'
        workflow = (Path(__file__).resolve().parents[2]
                    / '.github/workflows/maven-project.yml').read_text()
        blocks = re.split(r'(?m)^      - name: ', workflow)
        self.seed()
        baseline = self.invoke()
        self.assertEqual(baseline.returncode, 0, baseline.stderr)
        self.assertEqual(MODULE.REQUIRED_CASES[family], REHAB_REQUIRED_CASES)
        for mode, title in (
                ('flyway', 'Verify critical DAO paths against the Flyway schema'),
                ('bc-flyway', 'Verify BC billing, encounter and day-sheet transactions against the Flyway schema')):
            with self.subTest(mode=mode):
                block = next(block for block in blocks if block.startswith(title + '\n'))
                selection = re.search(r'-Dtest=([^\s\'"\\]+)', block).group(1).split(',')
                self.assertIn(family, selection)
                self.assertEqual(MODULE.REQUIRED[mode].get(family), 69)
                report = self.reports / f'TEST-{self.suite(family)}-{mode}.xml'
                original = report.read_bytes()
                report.unlink()
                try:
                    self.assert_refused(self.invoke(), f'Required MariaDB {mode} coverage missing: {family}')
                finally:
                    report.write_bytes(original)

    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.reports = self.root / "reports"
        self.reports.mkdir()
        self.output = self.root / "summary.txt"

    def invoke(self, optimized=False, extra_args=()):
        return subprocess.run([sys.executable, *(["-O"] if optimized else []),
                               str(Path(MODULE.__file__)), "--reports", str(self.reports),
                               "--output", str(self.output), *extra_args], capture_output=True, text=True, timeout=10)

    def assert_refused(self, result, reason):
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("MariaDB evidence refused: " + reason, result.stderr)
        self.assertNotIn("Traceback", result.stderr)

    def seed(self, tag="", mode="generated", duplicate=False):
        for selected, required in MODULE.REQUIRED.items():
            required = dict(required)
            if selected == "generated":
                required["AppointmentUpdateDaoIntegrationTest"] = 19
                required["AppointmentFieldAuditTransactionIntegrationTest"] = 3
                required["MeasurementDaoIntegrationTest"] += 3000 - sum(required.values())
            for family, count in required.items():
                suite = self.suite(family)
                suffix = "" if selected == "generated" else "-" + selected
                required_names = sorted({
                    "Growth0To36FormPersistenceIntegrationTest": GROWTH_REQUIRED_CASES,
                    "RehabStudyFormDaoIntegrationTest": REHAB_REQUIRED_CASES,
                    "SoapTokenHousekeepingDaoIntegrationTest": TOKEN_REQUIRED_CASES,
                    "DemographicMergeMariaDbIntegrationTest": MERGE_REQUIRED_CASES,
                    "DemographicWebUnmergeIntegrationTest": UNMERGE_REQUIRED_CASES,
                    "CaseManagementNoteLegacyFlagsMariaDbIntegrationTest": LEGACY_NOTE_FLAG_REQUIRED_CASES,
                    "SiteRenameClockMariaDbIntegrationTest": SITE_CLOCK_REQUIRED_CASES,
                    "DemographicIdentifierPreservationMariaDbIntegrationTest": IDENTIFIER_REQUIRED_CASES,
                    "ScheduleSyncMariaDbIntegrationTest": SCHEDULE_REQUIRED_CASES,
                    "ScheduleContextPersisterIntegrationTest": SCHEDULE_CONTEXT_PERSISTER_REQUIRED_CASES,
                    "ScheduleMovePersisterIntegrationTest": SCHEDULE_MOVE_PERSISTER_REQUIRED_CASES,
                    "RxPrescribeMariaDbIntegrationTest": RX_REQUIRED_CASES,
                    "TicklerPatientAccessMariaDbIntegrationTest": TICKLER_REQUIRED_CASES,
                    "AppointmentUpdateDaoIntegrationTest": APPOINTMENT_REQUIRED_CASES,
                    "AppointmentFieldAuditTransactionIntegrationTest": APPOINTMENT_FIELD_AUDIT_REQUIRED_CASES,
                    "JdbcConnectorMariaDbIntegrationTest": JDBC_REQUIRED_CASES,
                    "ReportingPatientListAuditMariaDbIntegrationTest": REPORTING_REQUIRED_CASES,
                }.get(family, set()) | MODULE.REQUIRED_CASES.get(family, set()))
                if family in NATIVE_REQUIRED_CASES:
                    required_names = sorted(set(required_names) | {NATIVE_REQUIRED_CASES[family]})
                if family == 'DemographicWebUnmergeIntegrationTest':
                    count = max(count, len(UNMERGE_REQUIRED_CASES))
                def case(index):
                    fault = tag if selected == mode and family == next(iter(required)) and index == 0 else ""
                    name = required_names[index] if index < len(required_names) else f"shouldRead_forRow{index}"
                    if family == 'LegacyLabNativeMariaDbIntegrationTest' and index < len(MODULE.INBOX_CASES):
                        name = MODULE.INBOX_CASES[index]
                    physical = MODULE.BC_PHYSICAL_CASES.get(suite, ()) if selected == 'bc-flyway' else ()
                    if index < len(physical):
                        name = physical[index]
                    return (f'<testcase classname="{suite}{suffix}" name="{name}">'
                            + fault + '</testcase>')
                body = "".join(case(i) for i in range(count))
                if duplicate and selected == mode and family == next(iter(required)):
                    body += case(0)
                    count += 1
                (self.reports / ("TEST-" + suite + suffix + ".xml")).write_text(
                    f'<testsuite name="{suite}{suffix}" tests="{count}" failures="0" errors="0" skipped="0">'
                    + body + '</testsuite>')

    @staticmethod
    def suite(family: str) -> str:
        if family == 'LegacyLabNativeMariaDbIntegrationTest':
            return MODULE.INBOX_CLASS
        if family in MODULE.BOUND_FAMILIES:
            return MODULE.BOUND_FAMILIES[family]
        return next((name for name in MODULE.BC_PHYSICAL_CASES if name.rsplit('.', 1)[-1] == family), 'example.' + family)

    def test_each_physical_type_case_is_required_even_when_family_counts_are_unchanged(self):
        self.seed()
        for family, names in MODULE.BC_PHYSICAL_CASES.items():
            report = self.reports / ('TEST-' + family + '-bc-flyway.xml')
            original = report.read_text()
            for name in names:
                with self.subTest(case=name):
                    report.write_text(original.replace('name="' + name + '"', 'name="unrelatedPhysicalCase"'))
                    try:
                        self.assert_refused(self.invoke(), 'Required MariaDB bc-flyway physical-type case identities missing')
                    finally:
                        report.write_text(original)

    def test_legacy_url_requires_every_timeline_case(self):
        self.seed()
        report = self.reports / f"TEST-{MODULE.TIMELINE_CLASS}.xml"
        MODULE.verify_timeline_legacy(self.reports)
        original = report.read_text()
        for method in TIMELINE_COLD_CASES | {"shouldKeepTheLoadedUuidAndAuthor_whenRowsChangeBeforeEditorLookup"}:
            with self.subTest(method=method):
                self.assertIn(method, original)
                report.write_text(original.replace(method, "unrelatedPassingCase"))
                with self.assertRaisesRegex(EvidenceError, "Missing legacy JDBC timeline cases"):
                    MODULE.verify_timeline_legacy(self.reports)

    def test_timeline_release_floors_cover_the_dao_and_service_regressions(self):
        plan = Path(__file__).resolve().parents[2] / "docs/testing/release-2026.08-verification.json"
        checks = {c["id"]: c for c in json.loads(plan.read_text())["checks"]}
        family = MODULE.TIMELINE_FAMILY
        required = len(MODULE.REQUIRED_CASES[family])
        self.assertEqual(checks["java-all"]["requiredFamilies"][family], required)
        self.assertEqual(checks["java-all"]["requiredFamilies"]["DefaultNoteServiceTimelineUnitTest"], 14)
        for mode in ("generated", "flyway", "bc-flyway"):
            with self.subTest(mode=mode):
                self.assertEqual(MODULE.REQUIRED[mode][family], required)
                self.assertEqual(checks["java-native-" + mode]["requiredFamilies"][family], required)

    def test_legacy_cli_checks_both_schedule_and_timeline_before_writing_a_summary(self):
        self.seed()
        legacy = self.root / "legacy"
        legacy.mkdir()
        selections = (
            (MODULE.SCHEDULE_TEMPLATE_FAMILY, "Missing legacy JDBC schedule case"),
            (MODULE.TIMELINE_FAMILY, "Missing legacy JDBC timeline cases"),
        )
        for family, _ in selections:
            filename = f"TEST-{MODULE.BOUND_FAMILIES[family]}.xml"
            (legacy / filename).write_bytes((self.reports / filename).read_bytes())
        flags = ("--schedule-legacy-reports", str(legacy), "--timeline-legacy-reports", str(legacy))
        for family, reason in selections:
            with self.subTest(family=family):
                valid = self.invoke(extra_args=flags)
                self.assertEqual(valid.returncode, 0, valid.stderr)
                self.assertTrue(self.output.is_file())
                report = legacy / f"TEST-{MODULE.BOUND_FAMILIES[family]}.xml"
                original = report.read_text()
                method = sorted(MODULE.REQUIRED_CASES[family])[0]
                self.assertIn(method, original)
                report.write_text(original.replace(method, "unrelatedPassingCase"))
                try:
                    self.assert_refused(self.invoke(extra_args=flags), reason)
                    self.assertFalse(self.output.exists())
                finally:
                    report.write_text(original)

    def test_foreign_suite_cannot_supply_physical_case_identities(self):
        self.seed()
        for family, names in MODULE.BC_PHYSICAL_CASES.items():
            with self.subTest(family=family):
                report = self.reports / ('TEST-' + family + '-bc-flyway.xml')
                original = report.read_text()
                substituted = original
                for index, name in enumerate(names):
                    substituted = substituted.replace('name="' + name + '"', 'name="unrelatedPhysical' + str(index) + '"')
                report.write_text(substituted)
                foreign = self.reports / 'TEST-example.ForeignPhysical-bc-flyway.xml'
                foreign.write_text('<testsuite name="example.ForeignPhysical-bc-flyway" tests="' + str(len(names)) + '" failures="0" errors="0" skipped="0">'
                                   + ''.join('<testcase classname="' + family + '-bc-flyway" name="' + name + '"/>' for name in names) + '</testsuite>')
                try:
                    for optimized in (False, True):
                        self.assert_refused(self.invoke(optimized), 'Test case belongs to another suite')
                finally:
                    report.write_text(original)
                    foreign.unlink()

    def test_named_native_regressions_are_required_without_changing_family_counts(self):
        self.seed()
        for mode in MODULE.REQUIRED:
            suffix = "" if mode == "generated" else "-" + mode
            if mode == "generated":
                families = [
                    ("AppointmentUpdateDaoIntegrationTest", APPOINTMENT_REQUIRED_CASES),
                    ("AppointmentFieldAuditTransactionIntegrationTest", APPOINTMENT_FIELD_AUDIT_REQUIRED_CASES),
                    ("JdbcConnectorMariaDbIntegrationTest", JDBC_REQUIRED_CASES),
                    ("TeleplanRemittanceLocksDaoIntegrationTest", {
                        "shouldAllowAnotherSessionToReacquireTheFolio_afterTransactionCompletion(Outcome)[1]",
                        "shouldAllowAnotherSessionToReacquireTheFolio_afterTransactionCompletion(Outcome)[2]",
                        "shouldAllowAnotherSessionToReacquireTheFolio_afterTransactionCompletion(Outcome)[3]",
                    }),
                    ("LegacyJdbcJpaDaoIntegrationTest", {
                        "shouldCommitBothWrites_whenLegacyConnectionWrapperCloses",
                        "shouldRollBackBothWrites_whenFailureFollowsEarlierWrites",
                        "shouldReleaseTheTrackedLeaseOnlyAtJpaCompletion_whenLegacyJdbcCloses(boolean)[1]",
                        "shouldReleaseTheTrackedLeaseOnlyAtJpaCompletion_whenLegacyJdbcCloses(boolean)[2]",
                    }),
                ]
            else:
                families = [("CaseManagementNoteLegacyFlagsMariaDbIntegrationTest", LEGACY_NOTE_FLAG_REQUIRED_CASES)]
            for family, names in families + [(MODULE.TIMELINE_FAMILY, TIMELINE_COLD_CASES),
                                  ("SoapTokenHousekeepingDaoIntegrationTest", TOKEN_REQUIRED_CASES),
                                  ("DemographicMergeMariaDbIntegrationTest", MERGE_REQUIRED_CASES),
                                  ("DemographicWebUnmergeIntegrationTest", UNMERGE_REQUIRED_CASES),
                                  ("SiteRenameClockMariaDbIntegrationTest", SITE_CLOCK_REQUIRED_CASES),
                                  ("DemographicIdentifierPreservationMariaDbIntegrationTest", IDENTIFIER_REQUIRED_CASES),
                                  ("ScheduleSyncMariaDbIntegrationTest", SCHEDULE_REQUIRED_CASES),
                                  ("RxPrescribeMariaDbIntegrationTest", RX_REQUIRED_CASES),
                                  ("TicklerPatientAccessMariaDbIntegrationTest", TICKLER_REQUIRED_CASES),
                                  ("ReportingPatientListAuditMariaDbIntegrationTest", REPORTING_REQUIRED_CASES)]:
                report = self.reports / ("TEST-" + self.suite(family) + suffix + ".xml")
                original = report.read_text()
                for name in names:
                    with self.subTest(mode=mode, family=family, case=name):
                        report.write_text(original.replace('name="' + name + '"', 'name="unrelatedCase"'))
                        try:
                            python_modes = (False, True) if family == 'DemographicWebUnmergeIntegrationTest' else (False,)
                            for optimized in python_modes:
                                with self.subTest(optimized=optimized):
                                    self.assert_refused(self.invoke(optimized), f"Required MariaDB {mode} cases missing: {family}")
                        finally:
                            report.write_text(original)

    def test_original_16_case_unmerge_reports_are_refused_in_every_mode(self):
        self.seed()
        added = {'shouldRefuseARepeatedUnmerge_withoutAnotherAuditOrRecycleWrite',
                 'shouldPreserveEarlierUnmergeAttribution_whenAnActiveLinkIsRemoved',
                 'shouldRefuseTheEntireSelection_whenALaterPatientIsNoLongerMerged'}
        for mode in ('generated', 'flyway', 'bc-flyway'):
            suffix = '' if mode == 'generated' else '-' + mode
            report = self.reports / ('TEST-' + self.suite('DemographicWebUnmergeIntegrationTest') + suffix + '.xml')
            original = report.read_text()
            root = ET.fromstring(original)
            for case in list(root):
                if case.tag == 'testcase' and case.get('name') in added:
                    root.remove(case)
            self.assertEqual(len(root.findall('testcase')), 16)
            root.set('tests', '16')
            report.write_text(ET.tostring(root, encoding='unicode'))
            try:
                for optimized in (False, True):
                    with self.subTest(mode=mode, optimized=optimized):
                        self.assert_refused(self.invoke(optimized),
                                            f'Required MariaDB {mode} coverage missing: DemographicWebUnmergeIntegrationTest')
            finally:
                report.write_text(original)

    def test_clean_controls_pass_in_both_python_modes(self):
        self.seed()
        for optimized in (False, True):
            with self.subTest(optimized=optimized):
                result = self.invoke(optimized)
                self.assertEqual(result.returncode, 0, result.stderr)

    def test_another_package_cannot_supply_required_mariadb_coverage(self):
        self.seed()
        all_modes = ('generated', 'flyway', 'bc-flyway')
        for family, modes in (
            ('DemographicWebUnmergeIntegrationTest', all_modes),
            ('RxPrescribeMariaDbIntegrationTest', all_modes),
            ('JdbcConnectorMariaDbIntegrationTest', ('generated',)),
            ('BillingOnFormInpatientMariaDbIntegrationTest', ('flyway',)),
        ):
            suite = self.suite(family)
            wrong_class = 'other.package.' + family
            for mode in modes:
                suffix = '' if mode == 'generated' else '-' + mode
                report = self.reports / f'TEST-{suite}{suffix}.xml'
                replacement = self.reports / f'TEST-{wrong_class}{suffix}.xml'
                original = report.read_text()
                replacement.write_text(original.replace(suite, wrong_class))
                report.unlink()
                try:
                    for optimized in (False, True):
                        with self.subTest(family=family, mode=mode, optimized=optimized):
                            self.assert_refused(self.invoke(optimized), f'Required MariaDB {mode} coverage missing: {family}')
                finally:
                    replacement.unlink()
                    report.write_text(original)

    def test_generated_appointment_report_requires_nineteen_cases(self):
        self.seed()
        family = "AppointmentUpdateDaoIntegrationTest"
        suite = self.suite(family)
        report = self.reports / ("TEST-" + suite + ".xml")
        original = report.read_text()
        result = self.invoke()
        self.assertEqual(result.returncode, 0, result.stderr)

        case = f'<testcase classname="{suite}" name="shouldRead_forRow18"></testcase>'
        self.assertIn(case, original)
        report.write_text(original.replace(case, "", 1).replace('tests="19"', 'tests="18"', 1))
        self.assert_refused(self.invoke(), f"Required MariaDB generated coverage missing: {family}")

    def test_another_package_or_nested_class_cannot_supply_required_inbox_cases(self):
        self.seed()
        report = self.reports / ('TEST-' + MODULE.INBOX_CLASS + '-flyway.xml')
        original = report.read_text()
        for replacement in ('example.LegacyLabNativeMariaDbIntegrationTest', MODULE.INBOX_CLASS + '$Substitute',
                            'Substitute display container'):
            with self.subTest(classname=replacement):
                if replacement.startswith('example.'):
                    # Keep filename, suite and testcase mutually consistent so
                    # only the required fully qualified identity can refuse it.
                    other = self.reports / ('TEST-' + replacement + '-flyway.xml')
                    report.unlink()
                    other.write_text(original.replace(MODULE.INBOX_CLASS, replacement))
                else:
                    other = report
                    report.write_text(original.replace('classname="' + MODULE.INBOX_CLASS,
                                                       'classname="' + replacement))
                try:
                    self.assert_refused(self.invoke(), 'Required MariaDB flyway inbox case identities missing')
                finally:
                    other.unlink()
                    report.write_text(original)

    def test_empty_reports_fail_with_optimization_and_remove_old_success(self):
        for optimized in (False, True):
            self.output.write_text("old successful run")
            self.assert_refused(self.invoke(optimized), "No MariaDB DAO reports found")
            self.assertFalse(self.output.exists())

    def test_first_attempt_failures_cannot_be_reclassified_as_pass(self):
        for tag in ("failure", "error", "flakyFailure", "flakyError", "rerunFailure", "rerunError", "skipped"):
            with self.subTest(tag=tag):
                self.seed(tag=f'<{tag} message="private synthetic payload"/>')
                result = self.invoke()
                self.assert_refused(result, "Suite skip counter disagrees" if tag == "skipped" else "MariaDB generated contains failed, retried, or skipped cases")
                self.assertNotIn("private synthetic payload", result.stdout + result.stderr)

    def test_missing_required_family_in_each_lane_fails(self):
        self.seed()
        for mode, required in MODULE.REQUIRED.items():
            for family in required:
                with self.subTest(mode=mode, family=family):
                    suffix = "" if mode == "generated" else "-" + mode
                    suite = self.suite(family)
                    path = self.reports / ("TEST-" + suite + suffix + ".xml")
                    original = path.read_bytes()
                    path.unlink()
                    reason = ("Broad MariaDB DAO selection unexpectedly lost coverage"
                              if mode == "generated" and family == "MeasurementDaoIntegrationTest"
                              else f"Required MariaDB {mode} coverage missing: {family}")
                    try:
                        self.assert_refused(self.invoke(), reason)
                    finally:
                        path.write_bytes(original)

    def test_unmatched_upload_cases_alone_cannot_supply_required_coverage(self):
        self.seed()
        for mode in ("generated", "flyway"):
            with self.subTest(mode=mode):
                suffix = "" if mode == "generated" else "-" + mode
                path = self.reports / ("TEST-example.LegacyLabUploadDaoIntegrationTest" + suffix + ".xml")
                original = path.read_bytes()
                root = ET.fromstring(original)
                # The original four cases omit matched-HL7 commit and rollback.
                for case in list(root)[4:]:
                    root.remove(case)
                root.set("tests", "4")
                path.write_bytes(ET.tostring(root))
                try:
                    self.assert_refused(self.invoke(),
                                        f"Required MariaDB {mode} coverage missing: LegacyLabUploadDaoIntegrationTest")
                finally:
                    path.write_bytes(original)

    def test_native_case_families_cannot_be_omitted_or_substituted_in_any_lane(self):
        self.seed()
        for family, required_case in NATIVE_REQUIRED_CASES.items():
            for mode in ("generated", "flyway", "bc-flyway"):
                suffix = "" if mode == "generated" else "-" + mode
                path = self.reports / ("TEST-" + self.suite(family) + suffix + ".xml")
                original = path.read_bytes()
                for missing_report in (True, False):
                    with self.subTest(family=family, mode=mode, missing_report=missing_report):
                        if missing_report:
                            path.unlink()
                            reason = f"Required MariaDB {mode} coverage missing: {family}"
                        else:
                            path.write_bytes(original.replace(required_case.encode(), b"shouldPass_forUnrelatedScenario"))
                            reason = f"Required MariaDB {mode} cases missing: {family}: {required_case}"
                        try:
                            for optimized in (False, True):
                                self.assert_refused(self.invoke(optimized), reason)
                        finally:
                            path.write_bytes(original)

    def test_cml_safety_cases_are_required_in_every_lane(self):
        required = {
            "LegacyLabUploadDaoIntegrationTest": {
                "shouldKeepMissingIdentifiersUnmatched_withOnePlausibleBlankHinPatient",
                "shouldRejectWholeFile_whenSecondPatientRecordIsMalformed",
            },
            "LabRoutingLookupDaoIntegrationTest": {
                "shouldNeverMatchMissingCmlHin_evenWithOnePlausiblePatient",
            },
        }
        self.seed()
        for mode, families in MODULE.REQUIRED.items():
            suffix = "" if mode == "generated" else "-" + mode
            for family, names in required.items():
                if family not in families:
                    continue
                path = self.reports / ("TEST-example." + family + suffix + ".xml")
                original = path.read_text()
                for name in names:
                    with self.subTest(mode=mode, family=family, name=name):
                        self.assertIn(name, MODULE.REQUIRED_CASES.get(family, set()))
                        path.write_text(original.replace('name="' + name + '"', 'name="unrelatedCase"'))
                        try:
                            self.assert_refused(self.invoke(),
                                                f"Required MariaDB {mode} cases missing: {family}")
                        finally:
                            path.write_text(original)

    def test_growth_required_cases_cannot_be_replaced_by_unrelated_cases_in_any_lane(self):
        self.seed()
        for mode in MODULE.REQUIRED:
            for missing in sorted(GROWTH_REQUIRED_CASES):
                with self.subTest(mode=mode, missing=missing):
                    suffix = "" if mode == "generated" else "-" + mode
                    path = self.reports / ("TEST-example.Growth0To36FormPersistenceIntegrationTest" + suffix + ".xml")
                    original = path.read_bytes()
                    root = ET.fromstring(original)
                    for case in root:
                        if case.get("name") == missing:
                            case.set("name", "shouldPass_forUnrelatedScenario")
                    path.write_bytes(ET.tostring(root))
                    try:
                        for optimized in (False, True):
                            self.assert_refused(self.invoke(optimized),
                                                f"Required MariaDB {mode} cases missing: Growth0To36FormPersistenceIntegrationTest: {missing}")
                    finally:
                        path.write_bytes(original)

    def test_rehab_study_required_cases_cannot_be_replaced_in_the_generated_lane(self):
        self.seed()
        path = self.reports / "TEST-example.RehabStudyFormDaoIntegrationTest.xml"
        self.assertTrue(path.exists())
        for missing in sorted(REHAB_REQUIRED_CASES):
            with self.subTest(missing=missing):
                original = path.read_bytes()
                root = ET.fromstring(original)
                for case in root:
                    if case.get("name") == missing:
                        case.set("name", "shouldPass_forUnrelatedScenario")
                path.write_bytes(ET.tostring(root))
                try:
                    self.assert_refused(self.invoke(),
                                        f"Required MariaDB generated cases missing: RehabStudyFormDaoIntegrationTest: {missing}")
                finally:
                    path.write_bytes(original)

    def test_rehab_study_table_comparisons_cannot_be_removed_in_the_generated_lane(self):
        self.seed()
        path = self.reports / "TEST-example.RehabStudyFormDaoIntegrationTest.xml"
        original = path.read_bytes()
        root = ET.fromstring(original)
        for case in list(root):
            if case.get("name", "").startswith("shouldStoreAndShowEveryColumn_exactlyAsTheRetiredRecordDid"):
                root.remove(case)
        root.set("tests", str(len(root)))
        path.write_bytes(ET.tostring(root))
        try:
            self.assert_refused(self.invoke(),
                                "Required MariaDB generated coverage missing: RehabStudyFormDaoIntegrationTest")
        finally:
            path.write_bytes(original)

    def test_growth_archive_failure_cases_cannot_be_removed_in_any_lane(self):
        self.seed()
        for mode in MODULE.REQUIRED:
            with self.subTest(mode=mode):
                suffix = "" if mode == "generated" else "-" + mode
                path = self.reports / ("TEST-example.Growth0To36FormPersistenceIntegrationTest" + suffix + ".xml")
                original = path.read_bytes()
                root = ET.fromstring(original)
                for case in list(root):
                    if case.get("name", "").startswith("shouldRetainCommittedFormAndLogSafely_whenArchiveReadOrWriteFails"):
                        root.remove(case)
                root.set("tests", str(len(root)))
                path.write_bytes(ET.tostring(root))
                try:
                    self.assert_refused(self.invoke(),
                                        f"Required MariaDB {mode} coverage missing: Growth0To36FormPersistenceIntegrationTest")
                finally:
                    path.write_bytes(original)

    def test_duplicates_and_suite_binding_are_refused(self):
        self.seed(duplicate=True)
        self.assert_refused(self.invoke(), "Duplicate test case identity")
        self.seed()
        path = next(iter(sorted(self.reports.glob("TEST-example.*.xml"))))
        path.write_text(path.read_text().replace('name="example.', 'name="different.', 1))
        self.assert_refused(self.invoke(), "Report filename and suite identity disagree")

    def test_malformed_entities_and_symlinks_are_refused(self):
        self.seed()
        path = next(self.reports.glob("*.xml"))
        original = path.read_bytes()
        for body in (b"<testsuite", b'<!DOCTYPE testsuite [<!ENTITY secret SYSTEM "file:///does-not-exist">]><testsuite/>'):
            path.write_bytes(body)
            self.assert_refused(self.invoke(), "Cannot read test report" if body.startswith(b"<testsuite") else "DTDForbidden")
        outside = self.root / "outside.xml"
        outside.write_bytes(original)
        path.unlink()
        path.symlink_to(outside)
        self.assert_refused(self.invoke(), "Cannot read test report")
        path.unlink()
        os.mkfifo(path)
        self.assert_refused(self.invoke(), "Test report is not a bounded regular file")

    def test_counter_mismatch_cannot_supply_coverage(self):
        self.seed()
        path = next(self.reports.glob("*.xml"))
        path.write_text(re.sub(r'tests="\d+"', 'tests="0"', path.read_text(), count=1))
        self.assert_refused(self.invoke(), "Suite counter does not match executed test cases")

    def test_summary_omits_configuration_and_console_output(self):
        self.seed()
        path = next(self.reports.glob("*.xml"))
        path.write_text(path.read_text().replace('</testsuite>',
                        '<properties><property name="password" value="private-marker"/></properties>'
                        '<system-out>private-marker</system-out></testsuite>'))
        self.assertEqual(self.invoke().returncode, 0)
        self.assertNotIn("private-marker", self.output.read_text())

    def test_junit_display_class_names_bind_to_the_qualified_suite(self):
        self.seed()
        path = self.reports / 'TEST-example.MeasurementDaoIntegrationTest.xml'
        path.write_text(re.sub(r'classname="[^"]+"', 'classname="Clinical DAO display name"', path.read_text()))
        self.assertEqual(self.invoke().returncode, 0)
        self.assertIn("example.", self.output.read_text())

    def test_foreign_dotted_classnames_are_refused_regardless_of_package_case(self):
        self.seed()
        path = next(self.reports.glob("*.xml"))
        original = path.read_text()
        for classname in ("OtherPackage.ForeignTest", "_package.ForeignTest", "example.ForeignTest"):
            with self.subTest(classname=classname):
                path.write_text(re.sub(r'classname="[^"]+"', f'classname="{classname}"', original))
                self.assert_refused(self.invoke(), "Test case belongs to another suite")

    def test_dotted_display_names_must_be_declared_in_the_owning_source(self):
        suite = "io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcileUpdateStatUnitTest"
        path = self.root / ("TEST-" + suite + ".xml")
        def report(label):
            path.write_text(f'<testsuite name="{suite}" tests="1" failures="0" errors="0" skipped="0">'
                            f'<testcase classname="{label}" name="shouldUpdate_forStatus"/></testsuite>')
        report("MSPReconcile.updateStat")
        case = read_surefire(path, suite)[0]
        self.assertEqual(case.classname, suite)
        self.assertEqual(case.container, "MSPReconcile.updateStat")
        report("MSPReconcile.notDeclared")
        with self.assertRaisesRegex(ValueError, "belongs to another suite"):
            read_surefire(path, suite)

    def test_java_only_annotation_escapes_do_not_refuse_a_valid_suite(self):
        suite = "io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcileUpdateStatUnitTest"
        path = self.root / ("TEST-" + suite + ".xml")
        path.write_text(f'<testsuite name="{suite}" tests="1" failures="0" errors="0" skipped="0">'
                        '<testcase classname="MSPReconcile.updateStat" name="shouldUpdate_forStatus"/></testsuite>')
        source = r'''@DisplayName("MSPReconcile.updateStat")
                     @DisplayName("Patient\'s\sRecord\040\uu002e")'''
        with patch("junit_evidence.Path.read_text", return_value=source):
            self.assertEqual(read_surefire(path, suite)[0].container, "MSPReconcile.updateStat")
        self.assertEqual(display_literal(r'"Patient\'s\sRecord\040\uu002e"'), "Patient's Record .")
        self.assertEqual(display_literal(r'"escaped\\s"'), r"escaped\s")
        with self.assertRaisesRegex(EvidenceError, "Unsupported escape"):
            display_literal(r'"invalid\q"')

    def test_parenthesized_surefire_schema_suffixes_are_bound_to_the_filename(self):
        self.seed()
        for path in self.reports.glob('*.xml'):
            mode = 'bc-flyway' if path.stem.endswith('-bc-flyway') else 'flyway' if path.stem.endswith('-flyway') else None
            if mode:
                path.write_text(path.read_text().replace('-' + mode + '"', '(' + mode + ')"'))
        self.assertEqual(self.invoke().returncode, 0)

    def test_nested_name_collision_is_explicit_and_does_not_hide_a_failed_attempt(self):
        path = self.root / "TEST-example.RequiredTest.xml"
        path.write_text('<testsuite name="example.RequiredTest" tests="1" failures="0" errors="0" skipped="0">'
                        '<testcase classname="First container" name="shouldWrite_atomically"><flakyFailure/></testcase>'
                        '<testcase classname="Second container" name="shouldWrite_atomically"/></testsuite>')
        diagnostics = []
        cases = read_surefire(path, 'example.RequiredTest', diagnostics=diagnostics)
        self.assertEqual(len(cases), 2)
        self.assertNotEqual(cases[0].identity, cases[1].identity)
        self.assertEqual([case.outcome for case in cases], ['failure', 'pass'])
        self.assertEqual(diagnostics[0]['declaredTests'], 1)
        self.assertEqual(diagnostics[0]['executedCases'], 2)

    def test_unrelated_passing_cases_cannot_replace_any_inbox_count_case(self):
        self.seed()
        for mode in ('flyway', 'bc-flyway'):
            path = self.reports / ('TEST-' + MODULE.INBOX_CLASS + '-' + mode + '.xml')
            original = path.read_bytes()
            for name in (
                'shouldCountOnlyTheSelectedPatientLabs_andKeepZeroAndMissingPatientsUnmatched',
                'shouldCountDistinctPatientDocuments_andSeparateUnmatchedAndAcknowledgedRouting',
                'shouldCountDistinctHrmReports_byPatientProviderAndSignoffIndependentlyOfViewed',
            ):
                path.write_bytes(original.replace(name.encode(), b'unrelatedPassingCase'))
                for optimized in (False, True):
                    self.assert_refused(self.invoke(optimized), f'Required MariaDB {mode} inbox case identities missing')
                path.write_bytes(original)

    def test_schedule_workspace_persister_races_are_required_on_the_generated_mariadb_lane(self):
        root = Path(__file__).resolve().parents[2]
        workflow = (root / ".github/workflows/maven-project.yml").read_text()
        plan = json.loads((root / "docs/testing/release-2026.08-verification.json").read_text())
        checks = {check["id"]: check for check in plan["checks"]}
        generated = checks["java-native-generated"]
        block = next(step for step in workflow.split("      - name: ")
                     if step.startswith("Run MariaDB DAO integration tests (generated schema)\n")
                     or "CARLOS_TEST_MARIADB_SCHEMA=generated" in step)
        hosted = re.search(r"-Dtest=([^\s'\"\\]+)", block).group(1).split(",")
        planned = next(arg.removeprefix("-Dtest=") for arg in generated["command"]
                       if arg.startswith("-Dtest=")).split(",")
        self.seed()
        self.assertEqual(self.invoke().returncode, 0)
        for family, cases in (
            ("ScheduleContextPersisterIntegrationTest", SCHEDULE_CONTEXT_PERSISTER_REQUIRED_CASES),
            ("ScheduleMovePersisterIntegrationTest", SCHEDULE_MOVE_PERSISTER_REQUIRED_CASES),
        ):
            with self.subTest(family=family):
                self.assertIn(family, hosted)
                self.assertIn(family, planned)
                self.assertEqual(generated["requiredFamilies"][family], len(cases))
                self.assertEqual(MODULE.REQUIRED["generated"][family], len(cases))
                self.assertEqual(MODULE.REQUIRED_CASES[family], cases)
                report = self.reports / f"TEST-{self.suite(family)}.xml"
                original = report.read_text()
                for name in sorted(cases):
                    report.write_text(original.replace(f'name="{name}"', 'name="unrelatedCase"'))
                    try:
                        self.assert_refused(self.invoke(), f"Required MariaDB generated cases missing: {family}: {name}")
                    finally:
                        report.write_text(original)
                report.unlink()
                try:
                    self.assert_refused(self.invoke(), f"Required MariaDB generated coverage missing: {family}")
                finally:
                    report.write_text(original)


if __name__ == "__main__":
    unittest.main()
