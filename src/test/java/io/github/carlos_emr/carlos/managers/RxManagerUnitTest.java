/**
 * Copyright (c) 2026 CARLOS EMR Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.managers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportConfigurationService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsMedicationReceiptFixture;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationCompatibilityException;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl;
import io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDaoImpl;
import io.github.carlos_emr.carlos.commn.exception.AccessDeniedException;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for {@link RxManagerImpl}.
 *
 * <p>Tests prescription management logic including access control,
 * drug CRUD operations, discontinuation with 14 valid reasons,
 * prescription creation, and drug validation.</p>
 *
 * <p>Extends {@link RxManagerImpl} directly to access protected methods
 * and inject mock DAOs without Spring context.</p>
 *
 * @since 2026-03-07
 */
@Tag("unit")
@Tag("manager")
@DisplayName("RxManager")
class RxManagerUnitTest extends RxManagerImpl {

    private Drug mergedDrug = null;
    private int addNewDrugCallCount = 0;
    private Integer copiedFrom;
    private Date archiveUpdatedAt;

    @BeforeEach
    void setUp() {
        this.drugDao = new MockDrugDao();
        this.securityInfoManager = new TestSecurityInfoManager();
        this.prescriptionManager = new MockPrescriptionManager();
        this.mergedDrug = null;
        this.addNewDrugCallCount = 0;
        this.copiedFrom = null;
    }

    @AfterEach
    void tearDown() {
        this.drugDao = null;
        this.mergedDrug = null;
    }

    @ParameterizedTest
    @ValueSource(strings = {"archiveDrug", "discontinue", "updateDrug"})
    void shouldAuditOnlyRecordIdentifiers_whenChangingAnExistingMedication(String operation) {
        var info = org.mockito.Mockito.mock(LoggedInInfo.class);
        org.mockito.Mockito.when(info.getLoggedInProviderNo()).thenReturn("123456");
        var original = drugDao.find(1);
        original.setArchived(false);
        original.setBrandName("Synthetic sensitive medication name");
        try (var audit = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.log.LogAction.class)) {
            String identifiers;
            if ("updateDrug".equals(operation)) {
                var replacement = createTestDrug();
                replacement.setId(original.getId());
                replacement.setDemographicId(1);
                replacement.setBrandName("Synthetic sensitive replacement name");
                var result = updateDrug(info, replacement);
                assertThat(result).isNotNull();
                identifiers = "drugId=" + result.getId() + " sourceDrugId=" + original.getId();
            } else {
                boolean changed = "archiveDrug".equals(operation) ? archiveDrug(info, 1, 1, Drug.REPRESCRIBED)
                        : discontinue(info, 1, 1, "other");
                assertThat(changed).isTrue();
                identifiers = "drugId=1";
            }
            audit.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLogSynchronous(
                    info, "RxManager." + operation, "providerNo=123456 " + identifiers + " demographicNo=1"));
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"update,true,true", "prescribe,true,true", "update,false,false",
            "prescribe,false,false", "update,true,false", "prescribe,true,false"})
    void shouldRecheckTheImportedSourceBeforeArchiving_itWhenADetailedOrderIsSubmitted(
            String operation, boolean details, boolean safe) {
        var source = createTestDrug();
        source.setId(7);
        source.setCdsCurrentness("CURRENT");
        source.setCdsDoseText("1");
        source.setCdsProjectionIncomplete(!safe);
        source.setNoSubs(false);
        source.setNonAuthoritative(false);
        source.setUnit("tablet");
        source.setQuantity("20");
        source.setSpecial("Take one tablet");
        var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
        var wire = converter.getImportedMedication(source);
        wire.setRxDate(new Date(1_800_000_000_000L));
        wire.setWrittenDate(wire.getRxDate());
        // The batch issue contract requires the clinician's intended end date.
        wire.setEndDate(new Date(1_801_000_000_000L));
        if (details) {
            wire.setMedicationDetails(io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails.read(
                    "20", null, source.getDosage(), source.getMedicationComponents()));
        }
        var info = org.mockito.Mockito.mock(LoggedInInfo.class);
        org.mockito.Mockito.when(info.getLoggedInProviderNo()).thenReturn("12345");
        var replacement = converter.getAsDomainObject(info, wire);
        drugDao = org.mockito.Mockito.mock(DrugDao.class);
        org.mockito.Mockito.when(drugDao.find((Object) Integer.valueOf(7))).thenReturn(source);
        org.mockito.Mockito.when(drugDao.addNewDrug(replacement)).thenAnswer(invocation -> {
            replacement.setId(90);
            return true;
        });
        try (var audit = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.log.LogAction.class)) {
            Runnable write = () -> {
                if ("update".equals(operation)) updateDrug(info, replacement);
                else prescribe(info, java.util.List.of(replacement), 1);
            };
            if (details && safe) {
                write.run();
                assertThat(source.isArchived()).isTrue();
                assertThat(source.getCdsCurrentness()).isEqualTo("CURRENT");
                assertThat(source.getSpecial()).isEqualTo("Take one tablet");
                assertThat(replacement.getId()).isEqualTo(90);
                assertThat(replacement.getCdsCurrentness()).isNull();
                assertThat(replacement.getUnitName()).isNull();
            } else {
                assertThatThrownBy(write::run).isInstanceOf(
                        io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationCompatibilityException.class);
                assertThat(source.isArchived()).isFalse();
                org.mockito.Mockito.verify(drugDao, org.mockito.Mockito.never()).addNewDrug(org.mockito.ArgumentMatchers.any());
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"update,legacy", "prescribe,legacy", "update,confirmed", "prescribe,confirmed",
            "update,embedded", "prescribe,embedded", "update,omitted", "prescribe,omitted", "update,echo", "prescribe,echo",
            "update,corrected", "prescribe,corrected", "update,unknown", "prescribe,unknown"})
    void shouldRecheckTheArchivedDispensingUnit_beforeWritingANativeReplacement(String operation, String input)
            throws Exception {
        Drug imported = createTestDrug();
        imported.setId(6);
        imported.setCdsCurrentness("CURRENT");
        imported.setUnit("mg");
        imported.setUnitName("mg");
        imported.archive(Drug.REPRESCRIBED, new Date());
        Drug source = createTestDrug();
        source.setCreateDate(imported.getArchivedDate());
        source.setId(7);
        source.setUnit("mg");
        source.setUnitName("mg");
        source.setQuantity("30");
        boolean embedded = "embedded".equals(input);
        if (embedded) {
            source.setQuantity("100 mL");
            source.setRepeat(0);
            source.setSpecial("Take as directed\nQty:100 mL Repeats:0");
        }

        var actor = org.mockito.Mockito.mock(LoggedInInfo.class);
        org.mockito.Mockito.when(actor.getLoggedInProviderNo()).thenReturn("12345");
        var converter = new DrugConverterImpl();
        var transfer = converter.getAsTransferObject(actor, source);
        String submittedUnit = switch (input) {
            case "corrected" -> "tablets";
            case "echo" -> "mg";
            default -> null;
        };
        if (!"legacy".equals(input) && !"confirmed".equals(input)) {
            transfer.setMedicationDetails(MedicationDetails.read(embedded ? "200 mL" : "30", submittedUnit, source.getDosage(), null));
        }
        Drug candidate = converter.getAsDomainObject(actor, transfer);
        drugDao = org.mockito.Mockito.mock(DrugDao.class);
        org.mockito.Mockito.when(drugDao.find(source.getId())).thenReturn(source);
        org.mockito.Mockito.when(drugDao.findByDemographicId(1)).thenReturn(List.of(source, imported));
        org.mockito.Mockito.when(drugDao.addNewDrug(candidate)).thenAnswer(call -> {
            candidate.setId(8);
            return true;
        });
        var receipts = org.mockito.Mockito.mock(CdsImportPreparationDao.class);
        var configuration = org.mockito.Mockito.mock(CdsImportConfigurationService.class);
        org.mockito.Mockito.when(configuration.nativeBaselineKeys()).thenReturn(CdsMedicationReceiptFixture.KEYS);
        if (!"unknown".equals(input)) {
            var receipt = CdsMedicationReceiptFixture.receipt(imported, "mg",
                    "confirmed".equals(input) ? "mg" : null, true, "mg");
            org.mockito.Mockito.doAnswer(call -> {
                call.<java.util.function.Consumer<CdsImportPreparationDao.MedicationReceipt>>getArgument(2).accept(receipt);
                return null;
            }).when(receipts).forEachMedicationReceipt(org.mockito.Mockito.eq(1),
                    org.mockito.Mockito.eq(java.util.Set.of("drugs/6")), org.mockito.Mockito.any());
        }
        try (var beans = org.mockito.Mockito.mockStatic(SpringUtils.class);
             var audit = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.log.LogAction.class)) {
            beans.when(() -> SpringUtils.getBean(CdsImportPreparationDao.class)).thenReturn(receipts);
            beans.when(() -> SpringUtils.getBean(CdsImportConfigurationService.class)).thenReturn(configuration);
            Runnable write = () -> {
                if ("update".equals(operation)) updateDrug(actor, candidate);
                else prescribe(actor, List.of(candidate), 1);
            };
            if ("legacy".equals(input) || "unknown".equals(input) || "echo".equals(input)) {
                assertThatThrownBy(write::run).isInstanceOf("legacy".equals(input)
                        ? CdsMedicationCompatibilityException.class : ConflictingInstructionsException.class);
                assertThat(source.isArchived()).isFalse();
                org.mockito.Mockito.verify(drugDao, org.mockito.Mockito.never()).addNewDrug(org.mockito.Mockito.any());
            } else {
                write.run();
                assertThat(source.isArchived()).isTrue();
                assertThat(candidate.getQuantity()).isEqualTo(embedded ? "200 mL" : "30");
                if (embedded) assertThat(candidate.getSpecial()).isEqualTo("Take as directed\nQty:200 mL Repeats:0");
                assertThat(candidate.getUnitName()).isEqualTo("confirmed".equals(input) ? "mg" : submittedUnit);
            }
            assertThat(source.getUnitName()).isEqualTo("mg");
        }
    }

    @Test
    void shouldDistinguishAMissingPrescription_andRefuseToDiscontinueAnUnassignedOne() {
        drugDao = org.mockito.Mockito.mock(DrugDao.class);
        var info = new LoggedInInfo();
        assertThatThrownBy(() -> getDrug(info, 999)).isInstanceOf(RxManager.DrugNotFound.class);
        var unassigned = new Drug();
        unassigned.setId(9);
        org.mockito.Mockito.when(drugDao.find(9)).thenReturn(unassigned);
        assertThat(discontinue(info, 9, 1, "allergy")).isFalse();
    }

    @Test
    void shouldKeepAnIndependentDispensingUnit_whenBothLegacyAmountsAreAbsent() {
        var stored = new Drug();
        stored.setCustomName("Synthetic medicine");
        stored.setQuantity(null);
        stored.setUnitName("bottle");
        var edited = new Drug();
        edited.setCustomName("Synthetic medicine");
        edited.setQuantity(null);
        edited.preserveUnchangedMedicationValues(stored);
        assertThat(edited.getQuantity()).isNull();
        assertThat(edited.getUnitName()).isEqualTo("bottle");
    }

    @Test
    void shouldRequireAPatientBeforeAccessingStorage_whenAddingOrUpdatingADrug() {
        var info = new LoggedInInfo();
        var missingPatient = new Drug();
        missingPatient.setDemographicId(null);
        drugDao = org.mockito.Mockito.mock(DrugDao.class);
        for (Drug request : java.util.Arrays.asList(null, missingPatient)) {
            assertThatThrownBy(() -> addDrug(info, request))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage("A prescription patient is required");
            assertThatThrownBy(() -> updateDrug(info, request))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage("A prescription patient is required");
        }
        org.mockito.Mockito.verifyNoInteractions(drugDao);
    }

    @Test
    void shouldKeepTheFailureCause_whenAnArchiveFailsForReasonsOtherThanAWriteConflict() {
        var info = new LoggedInInfo();
        var source = createTestDrug();
        source.setId(2);
        source.setDemographicId(1);
        drugDao = org.mockito.Mockito.mock(DrugDao.class);
        org.mockito.Mockito.when(drugDao.find(2)).thenReturn(source);
        var failure = new jakarta.persistence.PersistenceException("storage unavailable");
        org.mockito.Mockito.when(drugDao.archiveIfActive(org.mockito.ArgumentMatchers.eq(2),
                org.mockito.ArgumentMatchers.eq(1), org.mockito.ArgumentMatchers.eq(Drug.REPRESCRIBED),
                org.mockito.ArgumentMatchers.any())).thenThrow(failure);

        assertThatThrownBy(() -> archiveDrug(info, 2, 1, Drug.REPRESCRIBED)).isSameAs(failure);
        assertThat(source.isArchived()).isFalse();
    }

    @Test
    void shouldSignalAConflict_whenMariaDbRejectsAConcurrentArchive() {
        var info = new LoggedInInfo();
        var source = createTestDrug();
        source.setId(2);
        source.setDemographicId(1);
        drugDao = org.mockito.Mockito.mock(DrugDao.class);
        org.mockito.Mockito.when(drugDao.find(2)).thenReturn(source);
        var failure = new jakarta.persistence.PersistenceException(new java.sql.SQLException("Concurrent archive", "40001", 1213));
        org.mockito.Mockito.when(drugDao.archiveIfActive(org.mockito.ArgumentMatchers.eq(2),
                org.mockito.ArgumentMatchers.eq(1), org.mockito.ArgumentMatchers.eq(Drug.REPRESCRIBED),
                org.mockito.ArgumentMatchers.any())).thenThrow(failure);

        assertThatThrownBy(() -> archiveDrug(info, 2, 1, Drug.REPRESCRIBED)).isInstanceOf(RxSourceVersionValidator.Conflict.class);
        assertThat(source.isArchived()).isFalse();
    }

    /** Issue #6480: a replaced row is archived at its replacement's creation time. */
    @Test
    void shouldArchiveAtTheReplacementsCreationTimeButKeepTheRealUpdateTime_whenAReplacedRowIsArchived() {
        Date replacedAt = new Date(1767225599999L);
        Date before = new Date();

        assertThat(archiveDrug(new LoggedInInfo(), 2, 1, Drug.REPRESCRIBED, replacedAt)).isTrue();

        assertThat(mergedDrug.getArchivedDate()).isEqualTo(replacedAt);
        assertThat(archiveUpdatedAt).isNotNull().isAfterOrEqualTo(before);
    }

    @Test
    void shouldArchiveAtTheCurrentTime_whenNoReplacementTimeIsKnown() {
        Date before = new Date();

        assertThat(archiveDrug(new LoggedInInfo(), 2, 1, Drug.REPRESCRIBED, null)).isTrue();

        assertThat(mergedDrug.getArchivedDate()).isAfterOrEqualTo(before).isEqualTo(archiveUpdatedAt);
    }

    @Nested
    @DisplayName("readCheck")
    class ReadCheck {

        @Test
        @DisplayName("should pass with allowed demographic")
        void shouldPass_withAllowedDemographic() {
            LoggedInInfo info = new LoggedInInfo();
            readCheck(info, 1);
            // no exception means success
        }

        @Test
        @DisplayName("should throw AccessDeniedException with denied demographic")
        void shouldThrow_withDeniedDemographic() {
            LoggedInInfo info = new LoggedInInfo();
            assertThatThrownBy(() -> readCheck(info, 10))
                    .isInstanceOf(AccessDeniedException.class);
        }
    }

    @Nested
    @DisplayName("writeCheck")
    class WriteCheck {

        @Test
        @DisplayName("should pass with allowed demographic")
        void shouldPass_withAllowedDemographic() {
            LoggedInInfo info = new LoggedInInfo();
            writeCheck(info, 1);
        }

        @Test
        @DisplayName("should throw AccessDeniedException with denied demographic")
        void shouldThrow_withDeniedDemographic() {
            LoggedInInfo info = new LoggedInInfo();
            assertThatThrownBy(() -> writeCheck(info, 6))
                    .isInstanceOf(AccessDeniedException.class);
        }
    }

    @Nested
    @DisplayName("getDrugs")
    class GetDrugs {

        @Test
        @DisplayName("should return all drugs with status ALL")
        void shouldReturnAllDrugs_withStatusAll() {
            LoggedInInfo info = new LoggedInInfo();
            List<Drug> drugs = getDrugs(info, 1, RxManager.ALL);

            assertThat(drugs).hasSize(2);
            assertThat(drugs.get(0).getBrandName()).isEqualTo("Aspirin");
            assertThat(drugs.get(1).getBrandName()).isEqualTo("Tylenol");
        }

        @Test
        @DisplayName("should return only archived drugs with status ARCHIVED")
        void shouldReturnArchivedDrugs_withStatusArchived() {
            LoggedInInfo info = new LoggedInInfo();
            List<Drug> drugs = getDrugs(info, 1, RxManager.ARCHIVED);

            assertThat(drugs).hasSize(1);
            assertThat(drugs.get(0).getBrandName()).isEqualTo("Aspirin");
        }

        @Test
        @DisplayName("should return only current drugs with status CURRENT")
        void shouldReturnCurrentDrugs_withStatusCurrent() {
            LoggedInInfo info = new LoggedInInfo();
            List<Drug> drugs = getDrugs(info, 1, RxManager.CURRENT);

            assertThat(drugs).hasSize(1);
            assertThat(drugs.get(0).getBrandName()).isEqualTo("Tylenol");
        }

        @Test
        @DisplayName("should throw UnsupportedOperationException with invalid status")
        void shouldThrow_withInvalidStatus() {
            LoggedInInfo info = new LoggedInInfo();
            assertThatThrownBy(() -> getDrugs(info, 1, "FOOBAR"))
                    .isInstanceOf(UnsupportedOperationException.class);
        }
    }

    @Nested
    @DisplayName("addDrug")
    class AddDrug {
        @Test
        void shouldPreserveMeasuredPackageWording_onlyAfterTheWrittenRefillsAgree() {
            Drug drug = createTestDrug();
            drug.setId(null);
            drug.setQuantity("2");
            drug.setUnitName("bottles");
            drug.setRepeat(0);
            String written = "Take as directed\nQty:2 bottles of 120 mL Repeats:3";
            drug.setSpecial(written);
            assertThatThrownBy(() -> addDrug(new LoggedInInfo(), drug)).isInstanceOf(
                    io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException.class);
            assertThat(drug.getId()).isNull();
            drug.setRepeat(3);
            assertThat(addDrug(new LoggedInInfo(), drug).getSpecial()).isEqualTo(written);
        }

        @Test
        void shouldRequireReconciliation_whenAddingAConflictingPrescription() {
            Drug drug = createTestDrug();
            drug.setId(null);
            drug.setQuantity("3");
            drug.setUnitName("bottles");
            drug.setRepeat(0);
            drug.setSpecial("Take as directed\nQty:2 bottles Repeats:0");
            assertThatThrownBy(() -> addDrug(new LoggedInInfo(), drug))
                    .isInstanceOf(io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException.class);
            assertThat(drug.getId()).isNull();

            drug.setQuantity("2");
            assertThat(addDrug(new LoggedInInfo(), drug).getSpecial()).endsWith("Qty:2 bottles Repeats:0");
        }


        @Test
        @DisplayName("should return drug with generated ID for valid drug")
        void shouldReturnDrug_forValidDrug() {
            LoggedInInfo info = new LoggedInInfo();
            Drug drug = new Drug();
            drug.setGenericName("ASA");
            drug.setDemographicId(1);

            Drug result = addDrug(info, drug);

            assertThat(result).isNotNull();
            assertThat(result.getId()).isEqualTo(3);
        }

        @Test
        @DisplayName("should return null when DAO rejects drug")
        void shouldReturnNull_whenDaoRejects() {
            LoggedInInfo info = new LoggedInInfo();
            Drug drug = new Drug();
            drug.setGenericName("Foobar");
            drug.setDemographicId(1);

            assertThat(addDrug(info, drug)).isNull();
        }
    }

    @Nested
    @DisplayName("updateDrug")
    class UpdateDrug {

        @ParameterizedTest
        @org.junit.jupiter.params.provider.CsvSource(nullValues = "NONE", value = {
            "Qty:7 mL,7,NONE,14,NONE,Qty:14 mL",
            "Repeats:2,NONE,2,NONE,0,Repeats:0",
            "Qté/Mitte: 7.00 mL,7,NONE,7,0,Qté/Mitte: 7.00 mL Répétitions:0",
            "Repite: 0,NONE,0,14,0,Cant/Mitte:14 mL Repite: 0",
            "Qtd/Mitte:7 mL,7,NONE,14,1,Qtd/Mitte:14 mL Repetições:1",
            "ponownie: 2,NONE,2,7,1,Ilość/Mitte:7 mL ponownie: 1"
        })
        void shouldSaveOnlyVerifiedDispensingChangesAndArchiveTheOriginal_whenOneFieldWasRecorded(
                String footer, String amount, Integer count, String nextAmount, Integer nextCount, String updatedFooter) {
            String prefix = "Take as directed\r\n";
            String suffix = " No Subs\r\nLU Code: 123\r\nContact the clinic next week";
            Drug source = writtenPrescription(prefix + footer + suffix);
            source.setQuantity(amount);
            source.setRepeat(count);
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var actor = new LoggedInInfo();
            var replacement = converter.getAsDomainObject(actor, converter.getAsTransferObject(actor, source));
            replacement.setExactMedicationDetails(nextAmount, "mL", null, null);
            replacement.setRepeat(nextCount);
            Drug written = updateDrug(actor, replacement);
            assertThat(written.getSpecial()).isEqualTo(prefix + updatedFooter + suffix);
            assertThat(written.getFullOutLine()).isEqualTo(Drug.getFullOutLine(written.getSpecial()));
            assertThat(written.getRepeat()).isEqualTo(nextCount);
            assertThat(written.getQuantity()).isEqualTo(nextAmount);
            assertThat(source.getSpecial()).isEqualTo(prefix + footer + suffix);
            assertThat(source.isArchived()).isTrue();
        }

        @ParameterizedTest
        @org.junit.jupiter.params.provider.CsvSource(nullValues = "NONE", value = {
            "2,bottles,NONE,2 bottles (120 mL)", "2,bottles,0,2 bottles (120 mL) Repeats:0",
            "2,tubes,NONE,2 tubes", "2,bottles (60 mL),NONE,2 bottles (60 mL)"
        })
        void shouldKeepTheSizeOfAnEchoedPackage_whenOnlyItsCountChangesAndRefillsWereUnknown(
                String quantity, String unit, Integer repeats, String expected) {
            String before = "Take as directed\r\nQty:1 bottle (120 mL)\r\nCall next week";
            Drug source = writtenPrescription(before);
            source.setQuantity("1");
            source.setUnitName("bottle");
            source.setRepeat(null);
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var actor = new LoggedInInfo();
            var replacement = converter.getAsDomainObject(actor, converter.getAsTransferObject(actor, source));
            replacement.setExactMedicationDetails(quantity, unit, null, null);
            replacement.setRepeat(repeats);
            Drug saved = updateDrug(actor, replacement);
            assertThat(saved.getSpecial()).isEqualTo("Take as directed\r\nQty:" + expected + "\r\nCall next week");
            assertThat(saved.getRepeat()).isEqualTo(repeats);
            assertThat(source.getSpecial()).isEqualTo(before);
            assertThat(source.isArchived()).isTrue();
        }

        @ParameterizedTest
        @org.junit.jupiter.params.provider.ValueSource(strings = {
                "Qty:7 mL Repeats:0", "Qty:7 mL Repeats:0\nUse an amber bottle",
                "Qté/Mitte: 7 mL\r\nRépétitions: 0 No Subs", "Qty:7 mL Repeats:0\nReview in 7 days"})
        void shouldUpdateOnlyTheGeneratedDispensingValues_whenReplacingALegacyPrescription(String footer) {
            Drug source = writtenPrescription("Take as directed\n" + footer);
            String original = source.getSpecial();
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var actor = new LoggedInInfo();
            var dto = converter.getAsTransferObject(actor, source);
            dto.setQuantity(14);
            dto.setRepeats(2);
            Drug replacement = updateDrug(actor, converter.getAsDomainObject(actor, dto));
            String expected = original.replace("7 mL", "14 mL").replace(":0", ":2").replace(": 0", ": 2");
            assertThat(replacement.getQuantity()).isEqualTo("14");
            assertThat(replacement.getUnitName()).isEqualTo("mL");
            assertThat(replacement.getSpecial()).isEqualTo(expected);
            assertThat(replacement.getFullOutLine()).isEqualTo(Drug.getFullOutLine(expected));
            assertThat(source.getSpecial()).isEqualTo(original);
            assertThat(source.isArchived()).isTrue();
        }

        @ParameterizedTest
        @ValueSource(strings = {"Qty:7 mL for pickup weekly Repeats:0", "Qty:12 mL Repeats:0",
                "Qty:7 mL", "Qty:7 mL Repeats:0\nQty:3 mL Repeats:1", "Dispense only 7 mL per visit",
                "Qty:7 mL Repeats:0\nDispense only 7 mL per visit", "Qty:7 mL Repeats:0 with 3 more on request",
                "Repeats:0\nQty:7 mL", "Repeats:0", "Previous directions were Qty:7 mL Repeats:0",
                "Qty:7 mL Repeats:8", "Qty:7 mL Repeats:0 Repeats:0", "Qty:  Repeats:0"})
        void shouldRequireReconciliationBeforeWriting_whenDispensingInstructionsAreAmbiguous(String text) {
            Drug source = writtenPrescription("Take as directed\n" + text);
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var actor = new LoggedInInfo();
            var dto = converter.getAsTransferObject(actor, source);
            dto.setQuantity(14);
            assertThatThrownBy(() -> updateDrug(actor, converter.getAsDomainObject(actor, dto)))
                    .hasMessageContaining("written dispensing instructions");
            assertThat(source.isArchived()).isFalse();
            assertThat(addNewDrugCallCount).isZero();
            dto.setInstructions("Take as directed\nDispense only 14 mL per visit");
            assertThat(updateDrug(actor, converter.getAsDomainObject(actor, dto)).getSpecial()).isEqualTo(dto.getInstructions());
        }

        @ParameterizedTest
        @org.junit.jupiter.params.provider.CsvSource({
                "7,bottle,3,Qty:7 bottle Repeats:3", "7,,0,Qty:7 Repeats:0", "1/2,bottle,0,Qty:1/2 bottle Repeats:0",
                "7,mL,0,Qty:7 mL Repeats:0", "7,mL,4,Qty:7 mL Repeats:4"})
        void shouldReconcileDispensing_whenExactFieldsAreEdited(String amount, String unit, int repeats, String expectedFooter) {
            Drug source = writtenPrescription("Take as directed\nQty:7 mL Repeats:0");
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var actor = new LoggedInInfo();
            var dto = converter.getAsTransferObject(actor, source);
            var incoming = converter.getAsDomainObject(actor, dto);
            incoming.setExactMedicationDetails(amount, unit, null, null);
            incoming.setRepeat(repeats);
            assertThat(updateDrug(actor, incoming).getSpecial()).isEqualTo("Take as directed\n" + expectedFooter);
        }

        @ParameterizedTest
        @ValueSource(strings = {"Qty:7 mL Repeats:0", "Repeats:0", "Dispense only 7 mL"})
        void shouldRejectOmittedDirections_whenTheyContainDispensingInformation(String original) {
            Drug source = writtenPrescription(original);
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var actor = new LoggedInInfo();
            var dto = converter.getAsTransferObject(actor, source);
            dto.setQuantity(14);
            dto.setInstructions(null);
            assertThatThrownBy(() -> updateDrug(actor, converter.getAsDomainObject(actor, dto)))
                    .isInstanceOf(PrescriptionWriteException.class);
            assertThat(source.isArchived()).isFalse();
        }

        @ParameterizedTest
        @ValueSource(strings = {"1E2", "1/0"})
        void shouldRequireExplicitReconciliation_whenReplacementQuantityIsNotAPlainValidAmount(String quantity) {
            Drug source = writtenPrescription("Take as directed\nQty:7 mL Repeats:0");
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var actor = new LoggedInInfo();
            var incoming = converter.getAsDomainObject(actor, converter.getAsTransferObject(actor, source));
            incoming.setExactMedicationDetails(quantity, "mL", null, null);
            assertThatThrownBy(() -> updateDrug(actor, incoming)).isInstanceOf(PrescriptionWriteException.class);
            assertThat(source.isArchived()).isFalse();
        }

        @Test
        void shouldKeepTheLimitedUseCode_whenEditingAStoredFractionWithLeadingSpace() {
            var original = writtenPrescription("Take once\nQty:1/2 bottle Repeats:0 LU Code: 123");
            original.setExactMedicationDetails(" 1/2", "bottle", original.getDosage(), null);
            original.setRepeat(0);
            var replacement = writtenPrescription(original.getSpecial());
            replacement.setExactMedicationDetails("3/4", "bottle", null, null);
            replacement.setRepeat(1);
            replacement.prepareForReplacement(original);
            assertThat(replacement.getSpecial()).isEqualTo("Take once\nQty:3/4 bottle Repeats:1 LU Code: 123");
            assertThat(original.getQuantity()).isEqualTo(" 1/2");
        }

        @Test
        void shouldAllowAnExplicitQuantityClear_whenTheWrittenFooterIsReconciled() {
            Drug source = writtenPrescription("Take as directed\nQty:7 mL Repeats:0");
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var actor = new LoggedInInfo();
            var dto = converter.getAsTransferObject(actor, source);
            var incoming = converter.getAsDomainObject(actor, dto);
            incoming.setExactMedicationDetails(null, null, null, null);
            assertThatThrownBy(() -> updateDrug(actor, incoming)).isInstanceOf(PrescriptionWriteException.class);
            assertThat(source.isArchived()).isFalse();
            incoming.setSpecial("Take as directed");
            Drug written = updateDrug(actor, incoming);
            assertThat(written.getSpecial()).isEqualTo("Take as directed");
            assertThat(written.getQuantity()).isNull();
        }

        @Test
        void shouldPreserveUnitlessDirections_whenThereIsNoFooter() {
            Drug source = writtenPrescription(null);
            var incoming = new Drug();
            incoming.setGenericName("ASA");
            incoming.setId(source.getId());
            incoming.setDemographicId(1);
            incoming.setQuantity("14");
            assertThat(updateDrug(new LoggedInInfo(), incoming).getSpecial()).isNull();
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        void shouldSaveTheConfirmedPackageOnTheNewOrder_whenTheRenewalSendsEmptyDirections(boolean noSubs) {
            String written = "Qty:1 box (30 tablets) Repeats:0 No Subs";
            Drug source = writtenPrescription(written);
            source.setProviderNo("999001");
            source.setQuantity("1");
            source.setUnitName("box");
            source.setNoSubs(true);
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var actor = new LoggedInInfo();
            var order = converter.getAsTransferObject(actor, source);
            String directions = io.github.carlos_emr.carlos.prescript.util.RxUtil.renewalDirections(source);
            assertThat(directions).isEmpty();
            order.setInstructions(directions);
            order.setNoSubstitutions(noSubs);

            Drug saved = updateDrug(actor, converter.getAsDomainObject(actor, order));
            assertThat(saved.getSpecial()).isEqualTo(noSubs ? written : "Qty:1 box (30 tablets) Repeats:0");
            assertThat(saved.getQuantity()).isEqualTo("1");
            assertThat(saved.getUnitName()).isEqualTo("box");
            assertThat(saved.getNoSubs()).isEqualTo(noSubs);
            assertThat(source.getSpecial()).isEqualTo(written);
            assertThat(source.isArchived()).isTrue();
        }

        @Test
        void shouldKeepThePharmacyNote_whenRefreshingAnInlineLegacyFooter() {
            Drug source = writtenPrescription("Take as directed Qty:7 mL Repeats:0\nDispense in an amber bottle");
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var actor = new LoggedInInfo();
            var dto = converter.getAsTransferObject(actor, source);
            dto.setQuantity(14);
            Drug written = updateDrug(actor, converter.getAsDomainObject(actor, dto));
            assertThat(written.getSpecial()).isEqualTo("Take as directed Qty:14 mL Repeats:0\nDispense in an amber bottle");
        }

        @Test
        void shouldSaveTheOriginalIngredientsOnTheReplacement_whenOnlyThePharmacyNoteChanges() {
            var original = writtenPrescription("Take as directed");
            String ingredients = "  [{\"name\":\"Recorded ingredient\",\"strength\":\"5\",\"unit\":\"mg\"}] ";
            original.setExactMedicationDetails("7", "mL", "5 mg", ingredients);
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var actor = new LoggedInInfo();
            var request = converter.getAsTransferObject(actor, original);
            var exact = new io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails();
            exact.setDosageText("5 mg");
            exact.setQuantityText("7");
            exact.setDispenseUnit("mL");
            request.setMedicationDetails(exact);
            request.setAdditionalInstructions("Changed pharmacy note");

            Drug replacement = updateDrug(actor, converter.getAsDomainObject(actor, request));

            assertThat(replacement.getMedicationComponents()).isEqualTo(ingredients);
            assertThat(replacement.getSpecialInstruction()).isEqualTo("Changed pharmacy note");
            assertThat(original.isArchived()).isTrue();
            assertThat(original.getMedicationComponents()).isEqualTo(ingredients);
        }

        /** Issue #6480: CDS renewal history pairs a replacement with its source by second. */
        @Test
        void shouldArchiveTheSourceAtTheReplacementsCreationTime_whenADrugIsReplaced() {
            Drug source = writtenPrescription("Take as directed\r\nQty:7 mL");
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var actor = new LoggedInInfo();
            var replacement = converter.getAsDomainObject(actor, converter.getAsTransferObject(actor, source));
            Date created = new Date(1767225599999L);
            replacement.setCreateDate(created);

            Drug written = updateDrug(actor, replacement);

            assertThat(written.getCreateDate()).isEqualTo(created);
            assertThat(source.isArchived()).isTrue();
            assertThat(source.getArchivedDate()).isEqualTo(created);
        }

        private Drug writtenPrescription(String text) {
            Drug source = new Drug();
            source.setId(4);
            source.setDemographicId(1);
            source.setGenericName("ASA");
            source.setQuantity("7");
            source.setUnitName("mL");
            source.setRepeat(0);
            source.setSpecial(text);
            ((MockDrugDao) drugDao).seed(source);
            return source;
        }

        @Test
        void shouldRejectStaleVersion_beforeAnyMedicationWrite() {
            Drug stored = new Drug(); stored.setId(4); stored.setDemographicId(1);
            stored.setGenericName("ASA"); stored.setRowVersion(5L);
            ((MockDrugDao) drugDao).seed(stored);
            Drug incoming = new Drug(); incoming.setId(4); incoming.setDemographicId(1);
            incoming.setGenericName("ASA"); incoming.setRowVersion(4L);
            assertThatThrownBy(() -> updateDrug(new LoggedInInfo(), incoming)).isInstanceOf(RxSourceVersionValidator.Conflict.class);
            assertThat(mergedDrug).isNull();
            assertThat(stored.isArchived()).isFalse();
        }

        @ParameterizedTest @org.junit.jupiter.params.provider.NullSource @ValueSource(longs = {5L})
        void shouldReplaceMedication_withMatchingOrLegacyVersion(Long token) {
            Drug stored = new Drug(); stored.setId(4); stored.setDemographicId(1);
            stored.setGenericName("ASA"); stored.setRowVersion(5L);
            ((MockDrugDao) drugDao).seed(stored);
            Drug incoming = new Drug(); incoming.setId(4); incoming.setDemographicId(1);
            incoming.setGenericName("ASA"); incoming.setRowVersion(token);
            assertThat(updateDrug(new LoggedInInfo(), incoming)).isNotNull();
            assertThat(mergedDrug.isArchived()).isTrue();
        }

        @Test
        @DisplayName("should archive old drug and return new version")
        void shouldArchiveOldDrug_andReturnNewVersion() {
            drugDao.find(1).setArchived(false);
            LoggedInInfo info = new LoggedInInfo();
            Drug drug = new Drug();
            drug.setDemographicId(1);
            drug.setId(1);
            drug.setGenericName("ASA");

            Drug result = updateDrug(info, drug);

            assertThat(result).isNotNull();
            assertThat(drug.getGenericName()).isEqualTo("ASA");
            // This replacement dropped the source brand. Its original indications belong only to the source.
            assertThat(copiedFrom).isNull();
            assertThat(mergedDrug).isNotNull();
            assertThat(mergedDrug.isArchived()).isTrue();
            assertThat(mergedDrug.getArchivedReason()).isEqualTo("represcribed");
        }

        /**
         * The REST transfer object carries the quantity as a whole number, so a stored "2.5" (of
         * 2.5 mL) reaches the client as no quantity. A replacement that states none keeps the
         * stored amount and its unit instead of dropping them (#6185).
         */
        @ParameterizedTest(name = "stored quantity \"{0}\" {1}")
        @CsvSource(nullValues = "NULL", value = {"2.5, mL", "0.5, mL", "100 mL, NULL"})
        @DisplayName("should keep a stored quantity the transfer object cannot carry when the replacement states none")
        void shouldKeepStoredQuantity_whenReplacementStatesNoneAndStoredIsNotWhole(String quantity, String unitName) {
            Drug stored = new Drug(); stored.setId(4); stored.setDemographicId(1);
            stored.setGenericName("ASA"); stored.setQuantity(quantity); stored.setUnitName(unitName);
            ((MockDrugDao) drugDao).seed(stored);
            Drug incoming = new Drug(); incoming.setId(4); incoming.setDemographicId(1);
            incoming.setGenericName("ASA");

            Drug replacement = updateDrug(new LoggedInInfo(), incoming);

            assertThat(replacement.getQuantity()).isEqualTo(quantity);
            assertThat(replacement.getUnitName()).isEqualTo(unitName);
        }

        @ParameterizedTest
        @CsvSource(nullValues = "NULL", value = {
                "30.0,mL,,mL", "30,mL,,mL", "030,mL,,mL", "2.5,mL,,mL", "100 mL,mL,,mL",
                "30,mL,60,mL", "2.5,mL,60,mL", "2.5 mL,NULL,60,mL", "1 bottle (120 mL),NULL,2,bottle (120 mL)",
                "3e1,NULL,60,NULL", "NULL,NULL,60,NULL", "-2.5,NULL,60,NULL", "+2.5,NULL,60,NULL"
        })
        void shouldKeepDispenseUnit_whenRestEditsSameProduct(String quantity, String unitName, Integer submittedQuantity,
                                                           String expectedUnit) throws Exception {
            Drug stored = new Drug();
            stored.setId(4);
            stored.setDemographicId(1);
            stored.setGenericName("ASA");
            stored.setProviderNo("999001");
            stored.setQuantity(quantity);
            stored.setUnitName(unitName);
            ((MockDrugDao) drugDao).seed(stored);
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            LoggedInInfo info = new LoggedInInfo();
            var dto = converter.getAsTransferObject(info, stored);
            if (submittedQuantity == null) {
                dto.setExternalProvider("Changed provider");
            } else {
                dto.setQuantity(submittedQuantity);
            }
            Drug replacement = updateDrug(info, converter.getAsDomainObject(info, dto));
            assertThat(replacement.getQuantity()).isEqualTo(submittedQuantity == null ? quantity : submittedQuantity.toString());
            assertThat(replacement.getUnitName()).isEqualTo(expectedUnit);
            assertThat(stored.getQuantity()).isEqualTo(quantity);
            assertThat(stored.getUnitName()).isEqualTo(unitName);
        }

        @ParameterizedTest
        @org.junit.jupiter.params.provider.ValueSource(strings = {
                "1/2 mL", "one bottle", "1 and 1/2 tablets", "1 to 2 bottles",
                "2 x 100 mL", "2x100 mL", "1 or 2 boxes", "1 \u00E0 2 flacons",
                "1 tab to 2 tabs", "1 bottle + 1 dropper", "30 tablets / 30 days",
                "1 (120 mL)", "1 bottle (120 mL", "1 bottle (large)", "1 bottle (120)",
                "1 bottle (dispense in child-resistant amber glass container with oral syringe)"
        })
        void shouldKeepOriginalPrescription_whenRestCannotRecoverTheDispenseUnit(String quantity) throws Exception {
            Drug stored = new Drug();
            stored.setId(4);
            stored.setDemographicId(1);
            stored.setGenericName("Synthetic product");
            stored.setQuantity(quantity);
            ((MockDrugDao) drugDao).seed(stored);
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var info = new LoggedInInfo();
            var dto = converter.getAsTransferObject(info, stored);
            dto.setQuantity(60);
            Drug incoming = converter.getAsDomainObject(info, dto);

            assertThatThrownBy(() -> updateDrug(info, incoming))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("The stored dispense unit could not be determined");
            assertThat(stored.getQuantity()).isEqualTo(quantity);
            assertThat(stored.isArchived()).isFalse();
        }

        @ParameterizedTest
        @CsvSource(nullValues = "NULL", value = {
            "10, 0, false, 10 mL, 0", "10, 3, false, 10 mL, 3", "NULL, 3, false, 2.50 mL, 3",
            "NULL, 0, false, 2.50 mL, 0", "10, 3, true, 10 mL, 3"
        })
        void shouldReconcileEchoedDispensingFooter_whenReplacingNativePrescription(Integer quantity, int repeats,
                boolean editInstructions, String printedAmount, String printedRepeats) throws Exception {
            String body = "ASA\r\nTake as directed. Qty:2.5 mL with meals\r\n";
            String source = body + "Qté/Mitte: 2.50 mL  \r\nRépétitions: 0 No Subs\r\nLU Code: 123";
            String edited = "Take as directed. See note about Qty:2.5 mL";
            Drug stored = storedLiquid("2.5", source);
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var info = new LoggedInInfo();
            var dto = converter.getAsTransferObject(info, stored);
            assertThat(dto.getQuantity()).isNull();
            dto.setQuantity(quantity);
            dto.setRepeats(repeats);
            if (editInstructions) dto.setInstructions(edited);

            Drug replacement = updateDrug(info, converter.getAsDomainObject(info, dto));
            assertThat(replacement.getQuantity()).isEqualTo(quantity == null ? "2.5" : quantity.toString());
            assertThat(replacement.getUnitName()).isEqualTo("mL");
            assertThat(stored.isArchived()).isTrue();
            assertThat(stored.getSpecial()).isEqualTo(source);
            String expected = editInstructions ? edited : body + "Qté/Mitte: " + printedAmount
                    + "  \r\nRépétitions: " + printedRepeats + " No Subs\r\nLU Code: 123";
            assertThat(replacement.getSpecial()).isEqualTo(expected);
            assertThat(converter.getAsTransferObject(info, replacement).getInstructions()).isEqualTo(expected);
        }

        @Test
        void shouldUpdateDispensingLineAndKeepFollowingNote_whenOnlyRestQuantityChanges() throws Exception {
            String directions = "Take daily\r\nQty:7 mL Repeats:0\r\nCall before refill";
            Drug stored = storedLiquid("7", directions);
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var info = new LoggedInInfo();
            var dto = converter.getAsTransferObject(info, stored);
            dto.setQuantity(14);

            Drug replacement = updateDrug(info, converter.getAsDomainObject(info, dto));
            assertThat(replacement).isNotNull();
            assertThat(stored.isArchived()).isTrue();
            assertThat(stored.getSpecial()).isEqualTo(directions);
            assertThat(replacement.getQuantity()).isEqualTo("14");
            assertThat(replacement.getUnitName()).isEqualTo("mL");
            assertThat(replacement.getSpecial()).isEqualTo("Take daily\r\nQty:14 mL Repeats:0\r\nCall before refill");
        }

        @ParameterizedTest
        @org.junit.jupiter.params.provider.ValueSource(strings = {
            "Qty:8 mL Repeats:0", "Qty:7 mL Repeats:1", "Qty:7 mL Repeats:0\nQty:7 mL Repeats:0",
            "Repeats:see pharmacy note. Qty:7 mL Repeats:0 Qty:7 mL Repeats:0",
            "Qty:3 mL Qty:7 mL Repeats:0", "Qty:7 mL Qty:7 mL Repeats:0",
            "Qty:3 mL Qty/Mitte:7 mL\nRepeats:0", "Qty:3 mL\r\nQty/Mitte:7 mL\r\nRepeats:0",
            "Qté/Mitte:3 mL Qté/Mitte:7 mL\r\nRépétitions:0 No Subs\r\nLU Code: 123",
            "Qty:7 mL Repeats:0\nQty:3 mL", "Qty:3 mL LU Code: 456\nQty:7 mL Repeats:0",
            "Qty:3 mL Qty:see note Qty:7 mL Repeats:0", "Qty: Qty:7 mL Repeats:0",
            "Qty:1,000 mL Qty:7 mL Repeats:0", "Qty:1,00 mL Qty:7 mL Repeats:0", "Qty:2 to 3 mL\nQty:7 mL Repeats:0",
            "Repeats:4 Qty:7 mL Repeats:0", "Qty:7 mL Repeats:0\nRépétitions:4"
        })
        void shouldKeepOriginalActive_whenEchoedDispensingFieldsCannotBeReconciled(String footer) throws Exception {
            Drug stored = storedLiquid("7", "Take daily\n" + footer + "\nCall before refill");
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var info = new LoggedInInfo();
            var dto = converter.getAsTransferObject(info, stored);
            dto.setQuantity(14);
            Drug edit = converter.getAsDomainObject(info, dto);

            assertThatThrownBy(() -> updateDrug(info, edit))
                    .isInstanceOf(PrescriptionWriteException.class).hasMessageContaining("written dispensing instructions");
            assertThat(stored.isArchived()).isFalse();
            assertThat(stored.getQuantity()).isEqualTo("7");
            assertThat(addNewDrugCallCount).isZero();
            assertThat(mergedDrug).isNull();
        }

        @ParameterizedTest
        @org.junit.jupiter.params.provider.ValueSource(strings = {" ", "\u00a0", "\u202f"})
        void shouldCarryEmbeddedDispenseUnit_whenRestReplacesOnlyTheAmount(String space) throws Exception {
            String directions = "Take" + space + "daily";
            String amount = "2.5" + space + "mL";
            Drug stored = storedLiquid(amount, directions + "\nQty:" + amount + " Repeats:0");
            stored.setUnitName(null);
            var info = new LoggedInInfo();
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var dto = converter.getAsTransferObject(info, stored);
            dto.setQuantity(14);
            Drug replacement = updateDrug(info, converter.getAsDomainObject(info, dto));
            assertThat(replacement.getQuantity()).isEqualTo("14");
            assertThat(replacement.getUnitName()).isEqualTo("mL");
            assertThat(replacement.getSpecial()).isEqualTo(directions + "\nQty:14 mL Repeats:0");
        }

        @Test
        void shouldRefuseArchiving_whenAFooterOnlyEditConflicts() throws Exception {
            Drug stored = storedLiquid("7", "Take daily\nQty:7 mL Repeats:0");
            var info = new LoggedInInfo();
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var dto = converter.getAsTransferObject(info, stored);
            dto.setInstructions("Take daily\nQty:14 mL Repeats:0");
            Drug replacement = converter.getAsDomainObject(info, dto);
            assertThatThrownBy(() -> updateDrug(info, replacement))
                    .isInstanceOf(io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException.class);
            assertThat(stored.isArchived()).isFalse();
            assertThat(addNewDrugCallCount).isZero();
        }

        private Drug storedLiquid(String quantity, String directions) {
            Drug stored = new Drug();
            stored.setId(4);
            stored.setDemographicId(1);
            stored.setProviderNo("999001");
            stored.setGenericName("ASA");
            stored.setQuantity(quantity);
            stored.setUnitName("mL");
            stored.setRepeat(0);
            stored.setSpecial(directions);
            ((MockDrugDao) drugDao).seed(stored);
            return stored;
        }

        @Test
        void shouldPreserveStoredUnit_whenSameProductUpdateHasNullDosage() throws Exception {
            Drug stored = new Drug();
            stored.setId(4);
            stored.setDemographicId(1);
            stored.setCustomName("Compounded Suspension");
            stored.setGenericName("ASA");
            stored.setDosage(null);
            stored.setUnit("mL");
            stored.setTakeMin(5f);
            stored.setTakeMax(5f);
            stored.setProviderNo("999001");
            ((MockDrugDao) drugDao).seed(stored);
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var info = new LoggedInInfo();
            var dto = converter.getAsTransferObject(info, stored);
            dto.setRepeats(2);

            Drug replacement = updateDrug(info, converter.getAsDomainObject(info, dto));

            assertThat(replacement.getDosage()).isNull();
            assertThat(replacement.getUnit()).isEqualTo("mL");

            Drug withNewUnit = converter.getAsDomainObject(info, dto);
            withNewUnit.setUnit("mg");
            withNewUnit.preserveUnchangedMedicationValues(stored);
            assertThat(withNewUnit.getUnit()).isEqualTo("mg");

            Drug withNewDosage = converter.getAsDomainObject(info, dto);
            withNewDosage.setDosage("5 mg");
            withNewDosage.preserveUnchangedMedicationValues(stored);
            assertThat(withNewDosage.getDosage()).isEqualTo("5 mg");
            assertThat(withNewDosage.getUnit()).isNull();

            assertThat(Drug.isEmbeddedDispenseUnit(null)).isFalse();
            assertThat(Drug.isEmbeddedDispenseUnit("")).isFalse();
            assertThat(Drug.isEmbeddedDispenseUnit("   ")).isFalse();
            assertThat(Drug.isEmbeddedDispenseUnit("bottle (120 mL")).isFalse();
            assertThat(Drug.isEmbeddedDispenseUnit("bottle 120 mL)")).isFalse();
            assertThat(Drug.isEmbeddedDispenseUnit("bottle (120)")).isFalse();
            assertThat(Drug.isEmbeddedDispenseUnit("bottle (120 mL/hr)")).isFalse();
        }

        @ParameterizedTest
        @CsvSource({"111,tab,false", "222,mL,false", "111,tab,true"})
        void shouldKeepSubmittedQuantity_whenUnitOrProductChanges(String productId, String unit, boolean quantitySubmitted) {
            Drug source = new Drug();
            source.setId(4);
            source.setDemographicId(1);
            source.setGenericName("ASA");
            source.setRegionalIdentifier("111");
            source.setQuantity("30.0");
            source.setUnitName("mL");
            ((MockDrugDao) drugDao).seed(source);
            Drug changed = new Drug();
            changed.setId(4);
            changed.setDemographicId(1);
            changed.setGenericName("ASA");
            changed.setRegionalIdentifier(productId);
            changed.setQuantity("30");
            changed.setUnitName(unit);
            if (quantitySubmitted) changed.recordRestFieldPresence(true, true, true);
            Drug replacement = updateDrug(new LoggedInInfo(), changed);
            assertThat(replacement.getQuantity()).isEqualTo("30");
            assertThat(replacement.getUnitName()).isEqualTo(unit);
        }

        @Test
        @DisplayName("should take the quantity the replacement states")
        void shouldTakeReplacementQuantity_whenReplacementStatesOne() {
            Drug stored = new Drug(); stored.setId(4); stored.setDemographicId(1);
            stored.setGenericName("ASA"); stored.setQuantity("2.5"); stored.setUnitName("mL");
            ((MockDrugDao) drugDao).seed(stored);
            Drug incoming = new Drug(); incoming.setId(4); incoming.setDemographicId(1);
            incoming.setGenericName("ASA"); incoming.setQuantity("30");

            Drug replacement = updateDrug(new LoggedInInfo(), incoming);

            assertThat(replacement.getQuantity()).isEqualTo("30");
            assertThat(replacement.getUnitName()).isNull();
        }

        @ParameterizedTest
        @org.junit.jupiter.params.provider.ValueSource(strings = {"brand", "generic", "custom", "form"})
        void shouldKeepNewClinicalValues_whenAProductDescriptorChanges(String descriptor) {
            Drug source = new Drug();
            source.setQuantity("30.0");
            Drug edited = new Drug();
            edited.recordRestFieldPresence(false, false, false);
            switch (descriptor) {
                case "brand" -> edited.setBrandName("new brand");
                case "generic" -> edited.setGenericName("new generic");
                case "custom" -> edited.setCustomName("new custom drug");
                case "form" -> edited.setDrugForm("new form");
                default -> throw new AssertionError(descriptor);
            }
            edited.preserveUnchangedMedicationValues(source);
            assertThat(edited.getQuantity()).isNull();
        }

        @Test
        void shouldKeepRecordedBoundsAndQuantity_whenConvertingTheStagedPrescription() {
            var staged = new io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription(44, "999001", 1);
            staged.setTakeMin(0.33333334f);
            staged.setTakeMax(1f);
            staged.setQuantity("30.0");
            Drug drug = new Drug(staged);
            assertThat(drug.getTakeMin()).isEqualTo(0.33333334f);
            assertThat(drug.getTakeMax()).isEqualTo(1f);
            assertThat(drug.getQuantity()).isEqualTo("30.0");
        }

        @ParameterizedTest
        @CsvSource(nullValues = "omitted", value = {
                "1,3,5,omitted", "1,3,omitted,0.5", "5,3,5,2", "1,3,NaN,omitted", "1,3,omitted,Infinity",
                "1,3,-10,2", "1,3,500,-5", "1,3,-1,omitted", "1,3,omitted,-1"
        })
        void shouldRefuseInvalidCombinedDoseBeforeArchiving(float oldMin, float oldMax, Float minimum, Float maximum) {
            Drug stored = new Drug();
            stored.setId(4);
            stored.setDemographicId(1);
            stored.setGenericName("ASA");
            stored.setTakeMin(oldMin);
            stored.setTakeMax(oldMax);
            ((MockDrugDao) drugDao).seed(stored);
            Drug edited = new Drug();
            edited.setId(4);
            edited.setDemographicId(1);
            edited.setGenericName("ASA");
            edited.recordRestFieldPresence(false, minimum != null, maximum != null);
            if (minimum != null) edited.setTakeMin(minimum);
            if (maximum != null) edited.setTakeMax(maximum);
            assertThatThrownBy(() -> updateDrug(new LoggedInInfo(), edited))
                    .isInstanceOf(Drug.InvalidDoseRangeException.class);
            assertThat(stored.isArchived()).isFalse();
            assertThat(stored.getTakeMin()).isEqualTo(oldMin);
            assertThat(stored.getTakeMax()).isEqualTo(oldMax);
            assertThat(addNewDrugCallCount).isZero();
        }

        @Test
        void shouldAllowAnUnchangedHistoricalRangeOnlyForTheSameProduct() {
            Drug stored = new Drug();
            stored.setTakeMin(5);
            stored.setTakeMax(3);
            Drug echo = new Drug();
            echo.setDemographicId(1);
            echo.recordRestFieldPresence(false, false, false);
            echo.preserveUnchangedMedicationValues(stored);
            echo.requireValidRestDoseRange(stored);
            assertThat(echo.getTakeMin()).isEqualTo(5f);
            assertThat(echo.getTakeMax()).isEqualTo(3f);
            echo.setRegionalIdentifier("new DIN");
            assertThatThrownBy(() -> echo.requireValidRestDoseRange(stored)).isInstanceOf(Drug.InvalidDoseRangeException.class);
            assertThatThrownBy(() -> addDrug(new LoggedInInfo(), echo)).isInstanceOf(Drug.InvalidDoseRangeException.class);

            Drug negativeNew = new Drug();
            negativeNew.setDemographicId(1);
            negativeNew.setTakeMin(-10f);
            negativeNew.setTakeMax(2f);
            negativeNew.recordRestFieldPresence(false, true, true);
            assertThatThrownBy(() -> addDrug(new LoggedInInfo(), negativeNew)).isInstanceOf(Drug.InvalidDoseRangeException.class);
        }

        @Test
        void shouldKeepNewCatalogId_whenNativeCallerSelectsADifferentProductWithTheSameName() {
            Drug source = new Drug();
            source.setGcnSeqNo("01");
            source.setGenericName("ASA");
            source.setDosage("old catalog strength");
            Drug changed = new Drug();
            changed.setGcnSeqNo("02");
            changed.setGenericName("ASA");
            changed.preserveUnchangedMedicationValues(source);
            assertThat(changed.getGcnSeqNo()).isEqualTo("02");
            assertThat(changed.getDosage()).isNull();
        }

        @ParameterizedTest
        @CsvSource({
                "json, omitted", "xml, omitted", "json, clear", "json, zero", "xml, zero",
                "json, differentProduct", "xml, differentProduct"
        })
        void shouldRespectSubmittedMedicationFieldsOnTheWire(String format, String change) throws Exception {
            Drug stored = new Drug();
            stored.setId(4);
            stored.setDemographicId(1);
            stored.setGenericName("ASA");
            stored.setRegionalIdentifier("111");
            stored.setGcnSeqNo("001234");
            stored.setQuantity("30.0");
            stored.setUnitName("mL");
            stored.setTakeMin(0.33333334f);
            stored.setTakeMax(3f);
            ((MockDrugDao) drugDao).seed(stored);

            String product = "differentProduct".equals(change) ? "222" : "111";
            var type = io.github.carlos_emr.carlos.webserv.rest.to.model.DrugTo1.class;
            io.github.carlos_emr.carlos.webserv.rest.to.model.DrugTo1 dto;
            if ("json".equals(format)) {
                String changes = switch (change) {
                    case "clear" -> ",\"quantity\":null";
                    case "zero" -> ",\"takeMin\":0,\"quantity\":5";
                    default -> "";
                };
                dto = new com.fasterxml.jackson.databind.ObjectMapper().readValue(
                        "{\"drugId\":4,\"demographicNo\":1,\"archived\":false,\"prn\":false,\"providerNo\":\"999001\",\"genericName\":\"ASA\",\"regionalIdentifier\":\"" + product + "\"" + changes + "}", type);
            } else {
                String changes = "zero".equals(change) ? "<takeMin>0</takeMin><quantity>5</quantity>" : "";
                String xml = "<drug><drugId>4</drugId><demographicNo>1</demographicNo><archived>false</archived><prn>false</prn><providerNo>999001</providerNo>"
                        + "<genericName>ASA</genericName><regionalIdentifier>" + product + "</regionalIdentifier>" + changes + "</drug>";
                dto = type.cast(jakarta.xml.bind.JAXBContext.newInstance(type).createUnmarshaller()
                        .unmarshal(new java.io.StringReader(xml)));
            }
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var info = new LoggedInInfo();
            Drug replacement = updateDrug(info, converter.getAsDomainObject(info, dto));
            boolean changedProduct = "differentProduct".equals(change);
            assertThat(replacement.getGcnSeqNo()).isEqualTo(changedProduct ? "0" : "001234");
            if ("omitted".equals(change)) {
                assertThat(replacement.getQuantity()).isEqualTo("30.0");
                assertThat(replacement.getUnitName()).isEqualTo("mL");
            } else if ("zero".equals(change)) {
                assertThat(replacement.getQuantity()).isEqualTo("5");
                assertThat(replacement.getUnitName()).isEqualTo("mL");
            } else {
                assertThat(replacement.getQuantity()).isNull();
                assertThat(replacement.getUnitName()).isNull();
            }
            assertThat(replacement.getTakeMin()).isEqualTo(changedProduct || "zero".equals(change) ? 0f : 0.33333334f);
            assertThat(replacement.getTakeMax()).isEqualTo(changedProduct ? 0f : 3f);
            assertThat(stored.getGcnSeqNo()).isEqualTo("001234");
            assertThat(stored.getQuantity()).isEqualTo("30.0");
        }

        @Test
        @DisplayName("should leave the quantity out when the client could see the stored whole number and sent none")
        void shouldLeaveQuantityOut_whenStoredQuantityIsWholeAndReplacementStatesNone() {
            Drug stored = new Drug(); stored.setId(4); stored.setDemographicId(1);
            stored.setGenericName("ASA"); stored.setQuantity("30");
            ((MockDrugDao) drugDao).seed(stored);
            Drug incoming = new Drug(); incoming.setId(4); incoming.setDemographicId(1);
            incoming.setGenericName("ASA");

            Drug replacement = updateDrug(new LoggedInInfo(), incoming);

            assertThat(replacement.getQuantity()).isNull();
        }

        @ParameterizedTest
        @CsvSource(nullValues = "NULL", value = {
                "5 mg / 20 mg, 5 mg",
                "250 mg / 5 mL, 250 mg / 5 mL",
                "'1,000 mg', NULL",
                "0.123456789 mg, 0.12345679 mg"
        })
        void shouldKeepStoredDosage_whenReplacementEchoesTheRestProjection(String dosage, String postedDosage) {
            Drug stored = new Drug();
            stored.setId(4);
            stored.setDemographicId(1);
            stored.setGenericName("ASA");
            stored.setDosage(dosage);
            stored.setUnit("stored unit");
            ((MockDrugDao) drugDao).seed(stored);
            Drug incoming = new Drug();
            incoming.setId(4);
            incoming.setDemographicId(1);
            incoming.setGenericName("ASA");
            incoming.setDosage(postedDosage);

            Drug replacement = updateDrug(new LoggedInInfo(), incoming);

            assertThat(replacement.getDosage()).isEqualTo(dosage);
            assertThat(replacement.getUnit()).isEqualTo("stored unit");
        }

        @ParameterizedTest
        @CsvSource({"mg/5 mL, 250.0 mg/5 mL", "mg, 250 mg"})
        void shouldSaveTheSubmittedUnit_whenAConcentrationIsEchoedOrChanged(String submittedUnit, String expectedDosage) {
            Drug source = new Drug();
            source.setId(4);
            source.setDemographicId(1);
            source.setGenericName("ASA");
            source.setDosage("250.0 mg/5 mL");
            source.setUnit("mg/5 mL");
            ((MockDrugDao) drugDao).seed(source);

            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var info = new LoggedInInfo();
            var dto = converter.getAsTransferObject(info, source);
            assertThat(dto.getStrengthUnit()).isEqualTo("mg/5 mL");
            dto.setStrengthUnit(submittedUnit);
            Drug replacement = updateDrug(info, converter.getAsDomainObject(info, dto));

            assertThat(replacement.getDosage()).isEqualTo(expectedDosage);
            assertThat(replacement.getUnit()).isEqualTo(submittedUnit);
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', nullValues = "NULL", value = {
            "1.0 g per 100 g | CREAM | g per 100 g",
            "1.0 g/100 g | CREAM | g/100 g",
            "1 g/100 g | NULL | stored unit"
        })
        void shouldPreserveStoredSameMassConcentration_whenSameProductUpdateEchoesProjection(
                String storedDosage, String drugForm, String storedUnit) {
            Drug source = new Drug();
            source.setId(4);
            source.setDemographicId(1);
            source.setGenericName("ASA");
            source.setDrugForm(drugForm);
            source.setDosage(storedDosage);
            source.setUnit(storedUnit);
            ((MockDrugDao) drugDao).seed(source);

            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var info = new LoggedInInfo();
            var dto = converter.getAsTransferObject(info, source);
            Drug replacement = updateDrug(info, converter.getAsDomainObject(info, dto));

            assertThat(replacement.getDosage()).isEqualTo(storedDosage);
            assertThat(replacement.getUnit()).isEqualTo(storedUnit);
        }

        @ParameterizedTest
        @CsvSource({"12345, 10 mg", "67890, 5 mg"})
        void shouldTakeReplacementDosage_whenStrengthOrProductChanges(String regionalIdentifier, String dosage) {
            Drug stored = new Drug();
            stored.setId(4);
            stored.setDemographicId(1);
            stored.setGenericName("ASA");
            stored.setRegionalIdentifier("12345");
            stored.setDosage("5 mg / 20 mg");
            ((MockDrugDao) drugDao).seed(stored);
            Drug incoming = new Drug();
            incoming.setId(4);
            incoming.setDemographicId(1);
            incoming.setGenericName("ASA");
            incoming.setRegionalIdentifier(regionalIdentifier);
            incoming.setDosage(dosage);

            Drug replacement = updateDrug(new LoggedInInfo(), incoming);

            assertThat(replacement.getDosage()).isEqualTo(dosage);
        }

        @Test
        void shouldLeaveStrengthMissing_whenRestChangesProductAndOmitsStrength() throws Exception {
            Drug source = new Drug();
            source.setId(4);
            source.setDemographicId(1);
            source.setProviderNo("999001");
            source.setGenericName("ASA");
            source.setRegionalIdentifier("111");
            source.setDosage("5 mg / 20 mg");
            ((MockDrugDao) drugDao).seed(source);
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var info = new LoggedInInfo();
            var dto = converter.getAsTransferObject(info, source);
            dto.setRegionalIdentifier("222");
            dto.setStrength(null);
            dto.setStrengthUnit(null);
            Drug updated = updateDrug(info, converter.getAsDomainObject(info, dto));
            assertThat(updated.getDosage()).isNull();
            assertThat(updated.getUnit()).isNull();
            assertThat(source.getDosage()).isEqualTo("5 mg / 20 mg");
        }

        @Test
        @DisplayName("should return null when add fails")
        void shouldReturnNull_whenAddFails() {
            drugDao.find(1).setArchived(false);
            LoggedInInfo info = new LoggedInInfo();
            Drug drug = new Drug();
            drug.setDemographicId(1);
            drug.setId(1);
            drug.setGenericName("foobar");

            Drug result = updateDrug(info, drug);

            assertThat(result).isNull();
            assertThat(mergedDrug).isNull();
        }

        @Test
        @DisplayName("should not archive another patient's drug when a foreign drug id is supplied")
        void shouldNotArchiveDrug_whenDemographicDoesNotMatch() {
            // A victim's drug that belongs to demographic 9.
            Drug victim = new Drug();
            victim.setId(3);
            victim.setDemographicId(9);
            victim.setGenericName("ASA"); // so addNewDrug would succeed IF the guard were reached
            victim.setArchived(false);
            ((MockDrugDao) drugDao).seed(victim);

            // Attacker is authorized for their own demographic (1, which passes writeCheck's <5 rule)
            // but points the drug id at the victim's drug (3).
            LoggedInInfo info = new LoggedInInfo();
            Drug request = new Drug();
            request.setDemographicId(1);
            request.setId(3);
            request.setGenericName("ASA");

            // The cross-patient attempt must be DENIED EXPLICITLY (throw), not laundered into a null
            // that prescribe() reinterprets as "drug not in the DB, add it" — which would create a
            // phantom medication and report success.
            assertThatThrownBy(() -> updateDrug(info, request))
                    .isInstanceOf(io.github.carlos_emr.carlos.commn.exception.AccessDeniedException.class);
            assertThat(mergedDrug).isNull();         // no drug archived
            assertThat(victim.isArchived()).isFalse(); // victim's drug untouched
        }
    }

    @Nested
    @DisplayName("discontinue")
    class Discontinue {

        @Test
        @DisplayName("should return false for non-existent drug ID")
        void shouldReturnFalse_forNonExistentDrugId() {
            LoggedInInfo info = new LoggedInInfo();
            assertThat(discontinue(info, 20, 1, "allergy")).isFalse();
        }

        @Test
        @DisplayName("should return false when drug demographic does not match")
        void shouldReturnFalse_whenDemographicMismatch() {
            LoggedInInfo info = new LoggedInInfo();
            assertThat(discontinue(info, 1, 2, "allergy")).isFalse();
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "adverseReaction", "allergy", "discontinuedByAnotherPhysician",
                "drugInteraction", "cost", "deleted", "increasedRiskBenefitRatio",
                "newScientificEvidence", "ineffectiveTreatment", "noLongerNecessary",
                "patientRequest", "simplifyingTreatment", "unknown", "other"
        })
        @DisplayName("should discontinue with valid reason")
        void shouldDiscontinue_withValidReason(String reason) {
            LoggedInInfo info = new LoggedInInfo();

            boolean result = discontinue(info, 2, 1, reason);

            assertThat(result).isTrue();
            assertThat(mergedDrug).isNotNull();
            assertThat(mergedDrug.getArchivedReason()).isEqualTo(reason);
            assertThat(mergedDrug.isArchived()).isTrue();
            assertThat(mergedDrug.getArchivedDate()).isNotNull();
        }

        @Test
        @DisplayName("should throw UnsupportedOperationException for invalid reason")
        void shouldThrow_forInvalidReason() {
            LoggedInInfo info = new LoggedInInfo();
            assertThatThrownBy(() -> discontinue(info, 1, 1, "foobar"))
                    .isInstanceOf(UnsupportedOperationException.class);
        }
    }

    @Nested
    @DisplayName("prescribe")
    class Prescribe {

        @Test
        @DisplayName("should create prescription with single drug")
        void shouldCreatePrescription_withSingleDrug() {
            List<Drug> drugs = new ArrayList<>();
            Drug newDrug = createTestDrug();
            newDrug.setId(null);
            drugs.add(newDrug);
            LoggedInInfo info = new LoggedInInfo();

            PrescriptionDrugs pd = prescribe(info, drugs, 1);

            assertThat(pd).isNotNull();
            assertThat(pd.drugs).hasSize(1);
            assertThat(pd.prescription).isNotNull();
        }

        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
        void shouldRefuseTheWholeBatch_beforeIssuingAnUnchangedHistoricalInvertedRange(boolean echoed) {
            Drug source = createTestDrug();
            source.setId(44);
            source.setTakeMin(3);
            source.setTakeMax(2);
            ((MockDrugDao) drugDao).seed(source);
            Drug renewal = createTestDrug();
            renewal.setId(44);
            renewal.recordRestFieldPresence(false, echoed, echoed);
            if (echoed) {
                renewal.setTakeMin(3);
                renewal.setTakeMax(2);
            }
            Drug valid = createTestDrug();
            valid.setId(null);
            var prescriptions = org.mockito.Mockito.mock(PrescriptionManager.class);
            prescriptionManager = prescriptions;
            assertThatThrownBy(() -> prescribe(new LoggedInInfo(), List.of(valid, renewal), 1))
                    .isInstanceOf(Drug.InvalidDoseRangeException.class);
            org.mockito.Mockito.verifyNoInteractions(prescriptions);
            assertThat(source.isArchived()).isFalse();
            assertThat(addNewDrugCallCount).isZero();
        }

        @Test
        void shouldRefuseTheHeader_whenTwoOrdersReplaceTheSameSource() {
            var prescriptions = org.mockito.Mockito.mock(PrescriptionManager.class);
            prescriptionManager = prescriptions;
            java.util.List<Drug> candidates = java.util.List.of(createTestDrug(), createTestDrug());
            candidates.forEach(candidate -> candidate.setId(2));
            assertThatThrownBy(() -> prescribe(new LoggedInInfo(), candidates, 1))
                    .isInstanceOf(RxSourceVersionValidator.Conflict.class);
            org.mockito.Mockito.verifyNoInteractions(prescriptions);
        }

        @Test
        void shouldReadTheRetainedMedicationForItsOwningPatient() {
            Drug stored = createTestDrug();
            stored.setId(44);
            ((MockDrugDao) drugDao).seed(stored);
            assertThat(getDrug(new LoggedInInfo(), 44)).isSameAs(stored);
        }

        @Test
        void shouldLeaveMedicationUnwritten_whenThePrescriptionHeaderCannotBeCreated() {
            var info = new LoggedInInfo();
            var freshDrug = createTestDrug();
            freshDrug.setId(null);
            var drugs = java.util.List.of(freshDrug);
            assertThat(prescribe(info, drugs, null)).isNull();
            prescriptionManager = org.mockito.Mockito.mock(PrescriptionManager.class);
            assertThatThrownBy(() -> prescribe(info, drugs, 1)).isInstanceOf(PrescriptionWriteException.class);
            assertThat(addNewDrugCallCount).isZero();
        }

        @Test
        void shouldAcceptLegacyZeroIdForANewPrescription() {
            Drug drug = createTestDrug();
            drug.setId(0);
            var result = prescribe(new LoggedInInfo(), java.util.List.of(drug), 1);
            assertThat(result.drugs).hasSize(1);
            assertThat(result.drugs.getFirst().getId()).isPositive();
        }

        @Test
        void shouldLinkANewOrderAndARenewalToOneHeader_whenTheSourceHasAUnitWithoutAnAmount() {
            var info = new LoggedInInfo();
            Drug original = createTestDrug();
            original.setId(24);
            original.setQuantity(null);
            original.setUnitName("mL");
            ((MockDrugDao) drugDao).seed(original);
            Drug renewal = createTestDrug();
            renewal.setId(24);
            renewal.setQuantity(null);
            renewal.setUnitName("bottle");
            Drug fresh = createTestDrug();
            fresh.setId(-1);
            fresh.setQuantity("7");
            fresh.setUnitName("tablet");
            var orders = List.of(fresh, renewal);
            var header = org.mockito.Mockito.mock(Prescription.class);
            org.mockito.Mockito.when(header.getId()).thenReturn(91);
            prescriptionManager = org.mockito.Mockito.mock(PrescriptionManager.class);
            org.mockito.Mockito.when(prescriptionManager.createNewPrescription(info, orders, 1)).thenReturn(header);

            var result = prescribe(info, orders, 1);

            org.mockito.Mockito.verify(prescriptionManager).createNewPrescription(info, orders, 1);
            assertThat(result.prescription).isSameAs(header);
            assertThat(result.drugs).extracting(Drug::getId).containsExactly(3, 4);
            assertThat(result.drugs).extracting(Drug::getScriptNo).containsExactly(91, 91);
            assertThat(result.drugs).extracting(Drug::getQuantity).containsExactly("7", null);
            assertThat(result.drugs).extracting(Drug::getUnitName).containsExactly("tablet", "bottle");
            assertThat(original.isArchived()).isTrue();
            assertThat(original.getArchivedReason()).isEqualTo(Drug.REPRESCRIBED);
            assertThat(original.getQuantity()).isNull();
            assertThat(original.getUnitName()).isEqualTo("mL");
        }

        @Test
        void shouldRejectMixedPatients_beforeCreatingTheHeaderOrAnyDrug() {
            var prescriptions = org.mockito.Mockito.mock(PrescriptionManager.class);
            prescriptionManager = prescriptions;
            Drug first = createTestDrug();
            Drug other = createTestDrug();
            other.setId(null); // A new drug has no persisted source row for the later source check.
            other.setDemographicId(2); // The caller has write access to both patients.
            assertThatThrownBy(() -> prescribe(new LoggedInInfo(), List.of(first, other), 1))
                    .isInstanceOf(AccessDeniedException.class);
            org.mockito.Mockito.verifyNoInteractions(prescriptions);
            assertThat(addNewDrugCallCount).isZero();
            assertThat(mergedDrug).isNull();
        }

        @Test
        @DisplayName("should create prescription with multiple drugs")
        void shouldCreatePrescription_withMultipleDrugs() {
            List<Drug> drugs = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                Drug newDrug = createTestDrug();
                newDrug.setId(null);
                drugs.add(newDrug);
            }
            LoggedInInfo info = new LoggedInInfo();

            PrescriptionDrugs pd = prescribe(info, drugs, 1);

            assertThat(pd).isNotNull();
            assertThat(pd.drugs).extracting(Drug::getId).containsExactly(3, 4, 5);
            assertThat(pd.prescription).isNotNull();
        }

        @Test
        @DisplayName("should return null when info is null")
        void shouldReturnNull_whenInfoNull() {
            List<Drug> drugs = new ArrayList<>();
            drugs.add(createTestDrug());

            assertThat(prescribe(null, drugs, 1)).isNull();
        }

        @Test
        @DisplayName("should return null when drugs list is null")
        void shouldReturnNull_whenDrugsNull() {
            LoggedInInfo info = new LoggedInInfo();
            assertThat(prescribe(info, null, 1)).isNull();
        }

        @Test
        @DisplayName("should return null when drugs list is empty")
        void shouldReturnNull_whenDrugsEmpty() {
            LoggedInInfo info = new LoggedInInfo();
            assertThat(prescribe(info, new ArrayList<>(), 1)).isNull();
        }

        @Test
        @DisplayName("should return null when demographic number is invalid")
        void shouldReturnNull_whenDemographicInvalid() {
            List<Drug> drugs = new ArrayList<>();
            drugs.add(createTestDrug());
            LoggedInInfo info = new LoggedInInfo();

            assertThat(prescribe(info, drugs, -1)).isNull();
        }

        @Test
        @DisplayName("should return null when drug cannot be prescribed")
        void shouldReturnNull_whenDrugCannotBePrescribed() {
            List<Drug> drugs = new ArrayList<>();
            Drug drug = createTestDrug();
            drug.setProviderNo("");
            drugs.add(drug);
            LoggedInInfo info = new LoggedInInfo();

            assertThat(prescribe(info, drugs, 1)).isNull();
        }

        @Test
        @DisplayName("should throw AccessDeniedException for unauthorized demographic")
        void shouldThrow_forUnauthorizedDemographic() {
            List<Drug> drugs = new ArrayList<>();
            drugs.add(createTestDrug());
            LoggedInInfo info = new LoggedInInfo();

            assertThatThrownBy(() -> prescribe(info, drugs, 10))
                    .isInstanceOf(AccessDeniedException.class);
        }

        @Test
        @DisplayName("should reject a missing update source without inserting a replacement")
        void shouldRejectMissingUpdate_withoutInsertingReplacement() {
            List<Drug> drugs = new ArrayList<>();
            Drug drug = createTestDrug();
            drug.setId(3); // not in MockDrugDao
            drug.setGenericName("ASA"); // will succeed in addNewDrug
            drugs.add(drug);
            LoggedInInfo info = new LoggedInInfo();

            assertThatThrownBy(() -> prescribe(info, drugs, 1))
                    .isInstanceOf(PrescriptionWriteException.class);
            assertThat(addNewDrugCallCount).isZero();
        }

        @Test
        @DisplayName("should throw when adding a new prescription drug fails")
        void shouldThrow_whenAddingNewDrugFails() {
            List<Drug> drugs = new ArrayList<>();
            Drug drug = createTestDrug();
            drug.setId(3); // not in MockDrugDao
            drug.setGenericName("NOT ASA"); // will fail in addNewDrug
            drugs.add(drug);
            LoggedInInfo info = new LoggedInInfo();

            drug.setId(null);
            assertThatThrownBy(() -> prescribe(info, drugs, 1))
                    .isInstanceOf(PrescriptionWriteException.class);
            assertThat(addNewDrugCallCount).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("canPrescribe")
    class CanPrescribe {

        @Test
        @DisplayName("should return true for valid drug")
        void shouldReturnTrue_forValidDrug() {
            assertThat(canPrescribe(createTestDrug())).isTrue();
        }

        @Test
        @DisplayName("should return false for null drug")
        void shouldReturnFalse_forNullDrug() {
            assertThat(canPrescribe(null)).isFalse();
        }

        @Test
        @DisplayName("should return false when provider is null")
        void shouldReturnFalse_whenProviderNull() {
            Drug drug = createTestDrug();
            drug.setProviderNo(null);
            assertThat(canPrescribe(drug)).isFalse();
        }

        @Test
        @DisplayName("should return false when provider is empty")
        void shouldReturnFalse_whenProviderEmpty() {
            Drug drug = createTestDrug();
            drug.setProviderNo("");
            assertThat(canPrescribe(drug)).isFalse();
        }

        @Test
        @DisplayName("should return false when demographic is null")
        void shouldReturnFalse_whenDemographicNull() {
            Drug drug = createTestDrug();
            drug.setDemographicId(null);
            assertThat(canPrescribe(drug)).isFalse();
        }

        @Test
        @DisplayName("should return false when demographic is negative")
        void shouldReturnFalse_whenDemographicNegative() {
            Drug drug = createTestDrug();
            drug.setDemographicId(-1);
            assertThat(canPrescribe(drug)).isFalse();
        }

        @Test
        @DisplayName("should return false when rx date is null")
        void shouldReturnFalse_whenRxDateNull() {
            Drug drug = createTestDrug();
            drug.setRxDate(null);
            assertThat(canPrescribe(drug)).isFalse();
        }

        @Test
        @DisplayName("should return false when end date is null")
        void shouldReturnFalse_whenEndDateNull() {
            Drug drug = createTestDrug();
            drug.setEndDate(null);
            assertThat(canPrescribe(drug)).isFalse();
        }

        @Test
        @DisplayName("should return false when start date is after end date")
        void shouldReturnFalse_whenStartAfterEnd() {
            Drug drug = createTestDrug();
            drug.setEndDate(new Date(100000000));
            drug.setRxDate(new Date(200000000));
            assertThat(canPrescribe(drug)).isFalse();
        }

        @Test
        @DisplayName("should return false when instructions are null")
        void shouldReturnFalse_whenInstructionsNull() {
            Drug drug = createTestDrug();
            drug.setSpecial(null);
            assertThat(canPrescribe(drug)).isFalse();
        }

        @Test
        @DisplayName("should return false when instructions are empty")
        void shouldReturnFalse_whenInstructionsEmpty() {
            Drug drug = createTestDrug();
            drug.setSpecial("");
            assertThat(canPrescribe(drug)).isFalse();
        }
    }

    @Nested
    @DisplayName("getHistory")
    class GetHistory {

        @Test
        @DisplayName("should return history for valid drug")
        void shouldReturnHistory_forValidDrug() {
            LoggedInInfo info = new LoggedInInfo();
            List<Drug> drugs = getHistory(1, info, 1);

            assertThat(drugs).isNotNull();
            assertThat(drugs).hasSize(1);
        }

        @Test
        @DisplayName("should return empty list for invalid drug ID")
        void shouldReturnEmptyList_forInvalidDrugId() {
            LoggedInInfo info = new LoggedInInfo();
            List<Drug> drugs = getHistory(6, info, 1);

            assertThat(drugs).isNotNull();
            assertThat(drugs).isEmpty();
        }

        @Test
        @DisplayName("should deny access for unauthorized demographic")
        void shouldDenyAccess_forUnauthorizedDemographic() {
            LoggedInInfo info = new LoggedInInfo();
            assertThatThrownBy(() -> getHistory(1, info, 6))
                    .isInstanceOf(AccessDeniedException.class);
        }
    }

    /**
     * Ownership contract for {@code archiveDrug}. Callers such as the re-prescribe flow stage drug
     * ids from the request and rely on this method to refuse ids belonging to another patient, so
     * both of its {@code false} branches are pinned here rather than trusted from the caller side.
     */
    @Nested
    @DisplayName("archiveDrug")
    class ArchiveDrug {

        @Test
        @DisplayName("should return false when the drug belongs to another demographic")
        void shouldReturnFalse_whenDrugBelongsToAnotherDemographic() {
            // A victim's drug, owned by demographic 9.
            Drug victim = new Drug();
            victim.setId(3);
            victim.setDemographicId(9);
            victim.setBrandName("Aspirin");
            victim.setArchived(false);
            ((MockDrugDao) drugDao).seed(victim);

            // The caller is authorized for demographic 1 (passes writeCheck's <5 rule) but points
            // the drug id at the victim's drug.
            LoggedInInfo info = new LoggedInInfo();

            assertThat(archiveDrug(info, 3, 1, Drug.REPRESCRIBED)).isFalse();
            assertThat(mergedDrug).isNull();
            assertThat(victim.isArchived()).isFalse();
        }

        @Test
        @DisplayName("should return false when no drug matches the id")
        void shouldReturnFalse_whenDrugNotFound() {
            LoggedInInfo info = new LoggedInInfo();

            assertThat(archiveDrug(info, 20, 1, Drug.REPRESCRIBED)).isFalse();
            assertThat(mergedDrug).isNull();
        }

        @Test
        @DisplayName("should archive matching drug with lifecycle snapshot and delegate addFavorite")
        void shouldArchiveMatchingDrugAndDelegateAddFavorite_whenAuthorized() {
            LoggedInInfo info = new LoggedInInfo();
            try (var logAction = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.log.LogAction.class)) {
                assertThat(archiveDrug(info, 2, 1, Drug.REPRESCRIBED)).isTrue();
            }
            assertThat(mergedDrug).isNotNull();
            assertThat(mergedDrug.isArchived()).isTrue();
            assertThat(mergedDrug.getArchivedReason()).isEqualTo(Drug.REPRESCRIBED);
            assertThat(org.springframework.test.util.ReflectionTestUtils.getField(
                    mergedDrug, "archivedBeforeLifecycle")).isEqualTo(false);

            favoriteDao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.FavoriteDao.class);
            assertThat(addFavorite(null)).isFalse();
            var favorite = new io.github.carlos_emr.carlos.commn.model.Favorite();
            assertThat(addFavorite(favorite)).isTrue();
            org.mockito.Mockito.verify(favoriteDao).createOrFind(favorite);

            var existingFavorite = new io.github.carlos_emr.carlos.commn.model.Favorite();
            existingFavorite.setId(42);
            var duplicateCandidate = new io.github.carlos_emr.carlos.commn.model.Favorite();
            org.mockito.Mockito.when(favoriteDao.createOrFind(duplicateCandidate)).thenReturn(existingFavorite);
            assertThat(addFavorite(duplicateCandidate)).isTrue();
            assertThat(duplicateCandidate.getId()).isEqualTo(42);

            var presetIdCandidate = new io.github.carlos_emr.carlos.commn.model.Favorite();
            presetIdCandidate.setId(99);
            org.mockito.Mockito.when(favoriteDao.createOrFind(presetIdCandidate)).thenReturn(presetIdCandidate);
            assertThat(addFavorite(presetIdCandidate)).isTrue();
            assertThat(presetIdCandidate.getId()).isEqualTo(99);

            // Already-archived drugs must not have their discontinuation reason overwritten.
            mergedDrug = null;
            assertThat(archiveDrug(info, 2, 1, Drug.ARCHIVED_REASON_LT_DISABLED)).isFalse();
            assertThat(discontinue(info, 2, 1, "other")).isFalse();
            assertThat(mergedDrug).isNull();
        }

        @Test
        @DisplayName("should cover getDrug, rowVersion conflicts, null discontinue reason, and prescribe guards")
        void shouldCoverGetDrugRowVersionAndPrescribeGuards_inRxManagerImpl() {
            LoggedInInfo info = new LoggedInInfo();
            try (var logAction = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.log.LogAction.class)) {
                assertThat(getDrug(info, 2)).isNotNull();
            }

            // Null discontinue reason throws UnsupportedOperationException.
            assertThatThrownBy(() -> discontinue(info, 2, 1, null))
                    .isInstanceOf(UnsupportedOperationException.class);

            // updateDrug rejects already-archived drug (id=1) and mismatched rowVersion on active drug (id=2).
            Drug archivedUpdate = createTestDrug();
            archivedUpdate.setId(1);
            assertThatThrownBy(() -> updateDrug(info, archivedUpdate))
                    .isInstanceOf(RxSourceVersionValidator.Conflict.class);

            Drug activeOriginal = drugDao.find(2);
            activeOriginal.setRowVersion(5L);
            Drug staleUpdate = createTestDrug();
            staleUpdate.setId(2);
            staleUpdate.setRowVersion(4L);
            assertThatThrownBy(() -> updateDrug(info, staleUpdate))
                    .isInstanceOf(RxSourceVersionValidator.Conflict.class);

            Drug matchingVersionUpdate = createTestDrug();
            matchingVersionUpdate.setId(2);
            matchingVersionUpdate.setRowVersion(5L);
            assertThat(updateDrug(info, matchingVersionUpdate)).isNotNull();

            // prescribe sanity checks (null info, null/empty drugs, null/negative demoNo).
            Drug freshDrug = createTestDrug();
            freshDrug.setId(0);
            freshDrug.setGenericName("ASA");
            assertThat(prescribe(null, List.of(freshDrug), 1)).isNull();
            assertThat(prescribe(info, null, 1)).isNull();
            assertThat(prescribe(info, List.of(), 1)).isNull();
            assertThat(prescribe(info, List.of(freshDrug), null)).isNull();
            assertThat(prescribe(info, List.of(freshDrug), -1)).isNull();

            // Non-positive drug ID is normalized to null for insert.
            assertThat(prescribe(info, List.of(freshDrug), 1)).isNotNull();

            // createNewPrescription returning null throws PrescriptionWriteException.
            Drug deniedDemoDrug = createTestDrug();
            deniedDemoDrug.setId(null);
            deniedDemoDrug.setDemographicId(11);
            securityInfoManager = new SecurityInfoManagerImpl() {
                /** Grants this request access so the test reaches the prescription header failure. */
                @Override
                public boolean hasPrivilege(LoggedInInfo l, String o, String p, int d) {
                    return true;
                }
            };
            assertThatThrownBy(() -> prescribe(info, List.of(deniedDemoDrug), 11))
                    .isInstanceOf(PrescriptionWriteException.class);
        }
    }

    // =========== HELPER METHODS =================

    private Drug createTestDrug() {
        Drug drug = new Drug();
        drug.setId(1);
        drug.setDemographicId(1);
        drug.setProviderNo("1");
        drug.setBrandName("Aspirin");
        drug.setGenericName("ASA");
        drug.setRegionalIdentifier("12345");
        drug.setAtc("abcde");
        drug.setTakeMax(2);
        drug.setTakeMin(1);
        drug.setRxDate(new Date(1704067200000L));
        drug.setEndDate(new Date(1706745600000L));
        drug.setFreqCode("BID");
        drug.setDuration("28");
        drug.setDurUnit("D");
        drug.setRoute("PO");
        drug.setDrugForm("TAB");
        drug.setPrn(true);
        drug.setMethod("Take");
        drug.setRepeat(5);
        drug.setSpecial("some string");
        drug.setArchived(false);
        drug.setArchivedDate(new Date(1704067200000L));
        drug.setArchivedReason("reason");
        return drug;
    }

    private Prescription createTestPrescription() {
        Prescription p = new Prescription();
        p.setDemographicId(1);
        p.setProviderNo("1");
        p.setTextView("PRESCRIPTION TEXT");
        p.setDatePrescribed(new Date(1704067200000L));
        p.setComments("COMMENT TEXT");
        return p;
    }

    // =========== MOCK CLASSES =================

    /**
     * Mock security manager that grants access for demographicNo < 5.
     */
    private static class TestSecurityInfoManager extends SecurityInfoManagerImpl {
        @Override
        public boolean hasPrivilege(LoggedInInfo loggedInInfo, String objectName,
                                    String privilege, int demographicNo) {
            return (demographicNo < 5);
        }
    }

    /**
     * Mock prescription manager that creates prescriptions for demographicNo <= 10.
     */
    private class MockPrescriptionManager extends PrescriptionManagerImpl {
        @Override
        public Prescription createNewPrescription(LoggedInInfo info,
                                                  List<Drug> drugs, Integer demographicNo) {
            if (demographicNo > 10) return null;
            return createTestPrescription();
        }
    }

    /**
     * Mock drug DAO with two test drugs: Aspirin (archived) and Tylenol (current).
     */
    private class MockDrugDao extends DrugDaoImpl {
        /** Records the source identifier for assertions. The database tests exercise row copying. */
        @Override
        public void copyVersionDetails(int sourceId, int replacementId, boolean sameWritten, boolean sameStart) {
            copiedFrom = sourceId;
        }

        private final List<Drug> drugs;

        @Override
        public int archiveIfActive(int drugId, int patient, String reason, Date date, Date updatedAt) {
            archiveUpdatedAt = updatedAt;
            return archiveIfActive(drugId, patient, reason, date);
        }

        @Override
        public int archiveIfActive(int drugId, int patient, String reason, Date date) {
            Drug drug = find(drugId);
            if (drug == null || !java.util.Objects.equals(drug.getDemographicId(), patient) || drug.isArchived()) return 0;
            drug.archive(reason, date);
            mergedDrug = drug;
            return 1;
        }

        MockDrugDao() {
            drugs = new ArrayList<>();

            Drug d1 = new Drug();
            d1.setId(1);
            d1.setDemographicId(1);
            d1.setGenericName("ASA");
            d1.setBrandName("Aspirin");
            d1.setArchived(true);
            d1.setArchivedDate(new Date(1704067200000L));
            d1.setArchivedReason("allergy");
            drugs.add(d1);

            Drug d2 = new Drug();
            d2.setId(2);
            d2.setDemographicId(1);
            d2.setGenericName("Acetaminophen");
            d2.setBrandName("Tylenol");
            d2.setArchived(false);
            drugs.add(d2);
        }

        /** Seed an extra drug (e.g. one belonging to a different demographic) for a single test. */
        void seed(Drug d) {
            this.drugs.add(d);
        }

        @Override
        public List<Drug> findByDemographicId(Integer demographicId) {
            return this.drugs;
        }

        @Override
        public List<Drug> findByDemographicId(Integer demographicId, Boolean archived) {
            List<Drug> result = new ArrayList<>();
            for (Drug d : this.drugs) {
                if (d.isArchived() == archived) {
                    result.add(d);
                }
            }
            return result;
        }

        @Override
        public List<Drug> findByDemographicIdAndDrugId(int demographicNo, Integer drugId) {
            if (drugId > 5) {
                return new ArrayList<>();
            }
            List<Drug> result = new ArrayList<>();
            Drug d = createTestDrug();
            d.setId(drugId);
            d.setDemographicId(demographicNo);
            result.add(d);
            return result;
        }

        @Override
        public List<Drug> findByDemographicIdAndAtc(int demographicNo, String atc) {
            return new ArrayList<>();
        }

        @Override
        public boolean addNewDrug(Drug d) {
            addNewDrugCallCount++;
            if ("ASA".equals(d.getGenericName())) {
                d.setId(2 + addNewDrugCallCount);
                return true;
            }
            return false;
        }

        @Override
        public void persist(AbstractModel<?> o) {
        }

        @Override
        public Drug find(Object i) {
            int id = (Integer) i;
            for (Drug d : this.drugs) {
                if (id == d.getId()) return d;
            }
            return null;
        }

        @Override
        public Drug find(int i) {
            for (Drug d : this.drugs) {
                if (i == d.getId()) return d;
            }
            return null;
        }

        @Override
        public void merge(AbstractModel<?> o) {
            mergedDrug = (Drug) o;
        }
    }

    @Test
    void shouldPropagateDaoFailure_whenDrugStatusIsValid() {
        var info = new LoggedInInfo();
        var dao = org.mockito.Mockito.mock(DrugDao.class);
        this.drugDao = dao;
        var cause = new IllegalStateException("query failed");
        org.mockito.Mockito.when(dao.findByDemographicId(1)).thenThrow(cause);
        assertThatThrownBy(() -> getDrugs(info, 1, "all")).isSameAs(cause);
        assertThatThrownBy(() -> getDrugs(info, 1, (String) null)).isInstanceOf(UnsupportedOperationException.class);
    }

}
