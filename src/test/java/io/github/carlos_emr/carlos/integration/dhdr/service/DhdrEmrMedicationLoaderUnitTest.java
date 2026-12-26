/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.dhdr.dto.EmrMedicationRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The CARLOS side of the comparative views (DHDR05.02): which prescriptions are listed, in what
 * order, and how each item is worded. Every prescription and provider is synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrEmrMedicationLoaderUnitTest {

    private static final int PATIENT = 90001;

    private final DrugDao drugDao = mock(DrugDao.class);
    private final ProviderDao providerDao = mock(ProviderDao.class);
    private final DhdrEmrMedicationLoader loader = new DhdrEmrMedicationLoader(drugDao, providerDao, ZoneOffset.UTC);

    private static java.sql.Date day(String iso) {
        return java.sql.Date.valueOf(iso);
    }

    private static Drug drug(String written, String rxDate) {
        Drug drug = new Drug();
        drug.setWrittenDate(written == null ? null : day(written));
        drug.setRxDate(rxDate == null ? null : day(rxDate));
        drug.setGenericName("FAKEGENERIC");
        drug.setArchived(false);
        return drug;
    }

    @Test
    @DisplayName("should list prescriptions by written date, else start date, newest first and undated last")
    void shouldOrderByPrescribedDate_withUndatedLast() {
        Drug undated = drug(null, null);
        Drug older = drug("2025-01-10", "2025-03-01");
        Drug newer = drug(null, "2026-02-01");
        when(drugDao.findByDemographicIdOrderByDate(PATIENT, null)).thenReturn(List.of(undated, older, newer));

        List<EmrMedicationRecord> records = loader.load(PATIENT);

        assertThat(records).extracting(EmrMedicationRecord::prescribedDate)
                .containsExactly(LocalDate.of(2026, 2, 1), LocalDate.of(2025, 1, 10), null);
    }

    @Test
    @DisplayName("should leave out custom notes, which are not prescriptions")
    void shouldSkipCustomNotes_forNoteEntries() {
        Drug note = drug("2026-01-01", null);
        note.setCustomNote(Boolean.TRUE);
        Drug real = drug("2026-01-02", null);
        when(drugDao.findByDemographicIdOrderByDate(PATIENT, null)).thenReturn(List.of(note, real));

        assertThat(loader.load(PATIENT)).hasSize(1);
    }

    @Test
    @DisplayName("should leave out deleted prescriptions, and keep those archived for another reason")
    void shouldSkipDeleted_whenArchivedAsDeleted() {
        Drug deleted = drug("2026-01-01", null);
        deleted.setArchived(true);
        deleted.setArchivedReason(Drug.DELETED);
        Drug discontinued = drug("2026-01-02", null);
        discontinued.setGenericName("FAKESTOPPED");
        discontinued.setArchived(true);
        discontinued.setArchivedReason(Drug.ADVERSE_REACTION);
        when(drugDao.findByDemographicIdOrderByDate(PATIENT, null)).thenReturn(List.of(deleted, discontinued));

        assertThat(loader.load(PATIENT)).extracting(EmrMedicationRecord::genericName).containsExactly("FAKESTOPPED");
    }

    @Test
    @DisplayName("should show the imported dose text when an imported drug has no numeric dose")
    void shouldShowImportedDoseText_whenNoNumericDose() {
        Drug imported = drug("2026-01-01", null);
        imported.setCdsDoseText(" one and a half tablets ");
        imported.setSpecial("take at bedtime");
        Drug bareAmount = drug("2025-01-01", null);
        bareAmount.setCdsDoseText("up to 2");
        bareAmount.setUnit("TAB");
        when(drugDao.findByDemographicIdOrderByDate(PATIENT, null)).thenReturn(List.of(imported, bareAmount));

        assertThat(loader.load(PATIENT)).extracting(EmrMedicationRecord::dose)
                .containsExactly("one and a half tablets", "up to 2 TAB");
    }

    @Test
    @DisplayName("should show the written instructions, without the drug and quantity lines, when they are the only dose")
    void shouldShowWrittenInstructions_whenNoDoseIsRecorded() {
        Drug custom = drug("2026-01-01", null);
        custom.setCustomName("FAKECREAM");
        custom.setGenericName(null);
        custom.setCustomInstructions(true);
        custom.setQuantity("30");
        custom.setRepeat(0);
        custom.setSpecial("FAKECREAM\napply thinly to rash twice a day\nfor 7 days\nQty:30 Repeats:0");
        Drug nothing = drug("2025-01-01", null);
        nothing.setSpecial("FAKEGENERIC\nQty:30 Repeats:0");
        nothing.setQuantity("30");
        nothing.setRepeat(0);
        when(drugDao.findByDemographicIdOrderByDate(PATIENT, null)).thenReturn(List.of(custom, nothing));

        assertThat(loader.load(PATIENT)).extracting(EmrMedicationRecord::dose)
                .containsExactly("apply thinly to rash twice a day; for 7 days", null);
    }

    @Test
    @DisplayName("should keep the numeric dose when the prescription also has written text")
    void shouldKeepNumericDose_whenTextIsAlsoRecorded() {
        Drug drug = drug("2026-01-01", null);
        drug.setTakeMin(1f);
        drug.setTakeMax(1f);
        drug.setDrugForm("TAB");
        drug.setCdsDoseText("1");
        drug.setSpecial("1 TAB once daily");
        when(drugDao.findByDemographicIdOrderByDate(PATIENT, null)).thenReturn(List.of(drug));

        assertThat(loader.load(PATIENT).get(0).dose()).isEqualTo("1 TAB");
    }

    @Test
    @DisplayName("should word each item as the comparative view lists it")
    void shouldWordItems_forOnePrescription() {
        Drug drug = drug("2026-03-04", "2026-03-05");
        drug.setBrandName("FAKEBRAND");
        drug.setRegionalIdentifier("00012345");
        drug.setDosage("500");
        drug.setUnit("mg");
        drug.setTakeMin(1f);
        drug.setTakeMax(2f);
        drug.setDrugForm("TAB");
        drug.setFreqCode("BID");
        drug.setPrn(true);
        drug.setDuration("30");
        drug.setDurUnit("D");
        drug.setQuantity("60");
        drug.setUnitName("tablets");
        drug.setRepeat(2);
        drug.setRefillDuration(30);
        drug.setRefillQuantity(60);
        drug.setProviderNo("999998");
        Provider provider = new Provider();
        provider.setLastName("FAKE-Doctor");
        provider.setFirstName("Test");
        when(providerDao.getProvider("999998")).thenReturn(provider);
        when(drugDao.findByDemographicIdOrderByDate(PATIENT, null)).thenReturn(List.of(drug));

        EmrMedicationRecord record = loader.load(PATIENT).get(0);

        assertThat(record.prescribedDate()).isEqualTo(LocalDate.of(2026, 3, 4));
        assertThat(record.din()).isEqualTo("00012345");
        assertThat(record.name()).isEqualTo("FAKEBRAND");
        assertThat(record.genericName()).isEqualTo("FAKEGENERIC");
        assertThat(record.strength()).isEqualTo("500 mg");
        assertThat(record.dose()).isEqualTo("1 to 2 TAB");
        assertThat(record.frequency()).isEqualTo("BID PRN");
        assertThat(record.duration()).isEqualTo("30 D");
        assertThat(record.quantity()).isEqualTo("60 tablets");
        assertThat(record.repeats()).isEqualTo(2);
        assertThat(record.refillDuration()).isEqualTo(30);
        assertThat(record.refillQuantity()).isEqualTo("60 tablets");
        assertThat(record.prescriber()).isEqualTo("FAKE-Doctor, Test");
        assertThat(record.current()).isTrue();
        assertThat(record.archived()).isFalse();
    }

    @Test
    @DisplayName("should name the outside prescriber when the prescription has no CARLOS provider")
    void shouldUseOutsideProvider_whenNoProviderNumber() {
        Drug drug = drug("2026-03-04", null);
        drug.setOutsideProviderName("FAKE-Outside");
        when(drugDao.findByDemographicIdOrderByDate(PATIENT, null)).thenReturn(List.of(drug));

        assertThat(loader.load(PATIENT).get(0).prescriber()).isEqualTo("FAKE-Outside");
    }

    @Test
    @DisplayName("should name the outside prescriber, not the CARLOS provider who recorded the prescription")
    void shouldNameOutsidePrescriber_whenRecordingProviderIsAlsoStored() {
        Drug drug = drug("2026-03-04", null);
        drug.setProviderNo("999998");
        drug.setOutsideProviderName(" FAKE-Specialist, Sam ");
        Provider recorder = new Provider();
        recorder.setLastName("FAKE-Recorder");
        recorder.setFirstName("Rae");
        when(providerDao.getProvider("999998")).thenReturn(recorder);
        when(drugDao.findByDemographicIdOrderByDate(PATIENT, null)).thenReturn(List.of(drug));

        assertThat(loader.load(PATIENT).get(0).prescriber()).isEqualTo("FAKE-Specialist, Sam");
    }

    @Test
    @DisplayName("should name the CARLOS provider when the outside prescriber's name is blank")
    void shouldNameProvider_whenOutsideNameIsBlank() {
        Drug drug = drug("2026-03-04", null);
        drug.setProviderNo("999998");
        drug.setOutsideProviderName("  ");
        Provider provider = new Provider();
        provider.setLastName("FAKE-Doctor");
        when(providerDao.getProvider("999998")).thenReturn(provider);
        when(drugDao.findByDemographicIdOrderByDate(PATIENT, null)).thenReturn(List.of(drug));

        assertThat(loader.load(PATIENT).get(0).prescriber()).isEqualTo("FAKE-Doctor");
    }

    @Test
    @DisplayName("should mark archived and expired prescriptions as not current, and long-term ones as current")
    void shouldMarkCurrent_byArchiveExpiryAndLongTerm() {
        Drug archived = drug("2026-01-01", null);
        archived.setArchived(true);
        Drug expired = drug("2025-01-01", null);
        expired.setEndDate(day("2025-02-01"));
        Drug longTerm = drug("2024-01-01", null);
        longTerm.setEndDate(day("2024-02-01"));
        longTerm.setLongTerm(Boolean.TRUE);
        when(drugDao.findByDemographicIdOrderByDate(PATIENT, null)).thenReturn(List.of(archived, expired, longTerm));

        List<EmrMedicationRecord> records = loader.load(PATIENT);

        assertThat(records).extracting(EmrMedicationRecord::current).containsExactly(false, false, true);
        assertThat(records).extracting(EmrMedicationRecord::archived).containsExactly(true, false, false);
    }

    @Test
    @DisplayName("should take an imported medication's currentness from its CDS file, as the rest of CARLOS does")
    void shouldMarkCurrent_byCdsCurrentnessForImportedRows() {
        Drug importedCurrent = drug("2026-01-04", null);
        importedCurrent.setCdsCurrentness("CURRENT");
        Drug suspended = drug("2026-01-03", null);
        suspended.setCdsCurrentness("SUSPENDED");
        Drug unknownLongTerm = drug("2026-01-02", null);
        unknownLongTerm.setCdsCurrentness("UNKNOWN");
        unknownLongTerm.setLongTerm(Boolean.TRUE);
        Drug fresh = drug("2026-01-01", null);
        fresh.setCdsCurrentness("NEW");
        when(drugDao.findByDemographicIdOrderByDate(PATIENT, null))
                .thenReturn(List.of(importedCurrent, suspended, unknownLongTerm, fresh));

        assertThat(loader.load(PATIENT)).extracting(EmrMedicationRecord::current)
                .containsExactly(true, false, false, false);
    }

    @Test
    @DisplayName("should look each prescriber up once however many prescriptions name them")
    void shouldCachePrescriberNames_acrossPrescriptions() {
        List<Drug> drugs = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            Drug drug = drug("2026-01-0" + i, null);
            drug.setProviderNo("999998");
            drugs.add(drug);
        }
        when(providerDao.getProvider(anyString())).thenReturn(null);
        when(drugDao.findByDemographicIdOrderByDate(PATIENT, null)).thenReturn(drugs);

        loader.load(PATIENT);

        verify(providerDao, times(1)).getProvider("999998");
    }

    @Test
    @DisplayName("should list at most the limit of prescriptions")
    void shouldCapRecords_atLimit() {
        List<Drug> drugs = new ArrayList<>();
        for (int i = 0; i < DhdrEmrMedicationLoader.MAX_RECORDS + 5; i++) {
            drugs.add(drug(null, "2026-01-01"));
        }
        when(drugDao.findByDemographicIdOrderByDate(PATIENT, null)).thenReturn(drugs);

        assertThat(loader.load(PATIENT)).hasSize(DhdrEmrMedicationLoader.MAX_RECORDS);
    }

    @Test
    @DisplayName("should give an empty list when the patient has no prescriptions")
    void shouldReturnEmpty_whenNoPrescriptions() {
        when(drugDao.findByDemographicIdOrderByDate(PATIENT, null)).thenReturn(null);

        assertThat(loader.load(PATIENT)).isEmpty();
    }

    @Test
    @DisplayName("should not double the unit when dosage already carries its unit")
    void shouldNotDoubleStrengthUnit_whenDosageAlreadyIncludesUnit() {
        Drug compact = drug("2026-01-05", null);
        compact.setDosage("500mg");
        compact.setUnit("mg");
        Drug spaced = drug("2026-01-04", null);
        spaced.setDosage("500 mg");
        spaced.setUnit("mg");
        Drug compound = drug("2026-01-03", null);
        compound.setDosage("2.5 mg/mL");
        compound.setUnit("mg");
        Drug bare = drug("2026-01-02", null);
        bare.setDosage("500");
        bare.setUnit("mg");
        Drug range = drug("2026-01-01", null);
        range.setDosage("500-1000");
        range.setUnit("mg");
        when(drugDao.findByDemographicIdOrderByDate(PATIENT, null))
                .thenReturn(List.of(compact, spaced, compound, bare, range));

        assertThat(loader.load(PATIENT)).extracting(EmrMedicationRecord::strength)
                .containsExactly("500mg", "500 mg", "2.5 mg/mL", "500 mg", "500-1000 mg");
    }

    @Test
    @DisplayName("should handle NaN and infinite dose bounds without throwing")
    void shouldIgnoreNonFiniteTakeBounds_withoutThrowingNumberFormatException() {
        Drug bothNonFinite = drug("2026-01-03", null);
        bothNonFinite.setTakeMin(Float.NaN);
        bothNonFinite.setTakeMax(Float.POSITIVE_INFINITY);
        bothNonFinite.setSpecial("FAKEGENERIC\ntake as directed\nQty:30 Repeats:0");
        Drug nanMinValidMax = drug("2026-01-02", null);
        nanMinValidMax.setTakeMin(Float.NaN);
        nanMinValidMax.setTakeMax(2f);
        nanMinValidMax.setDrugForm("TAB");
        Drug validMinInfMax = drug("2026-01-01", null);
        validMinInfMax.setTakeMin(1f);
        validMinInfMax.setTakeMax(Float.POSITIVE_INFINITY);
        validMinInfMax.setDrugForm("TAB");
        when(drugDao.findByDemographicIdOrderByDate(PATIENT, null))
                .thenReturn(List.of(bothNonFinite, nanMinValidMax, validMinInfMax));

        assertThat(loader.load(PATIENT)).extracting(EmrMedicationRecord::dose)
                .containsExactly("take as directed", "2 TAB", "1 TAB");
    }
}
