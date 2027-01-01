/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.business;

import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportedDispenseUnitResolver;
import io.github.carlos_emr.carlos.form.OriginalFormFixture;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.dao.Icd9SynonymDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.DrugReason;
import io.github.carlos_emr.carlos.commn.model.Icd9;
import io.github.carlos_emr.carlos.commn.model.Icd9Synonym;
import io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsMedicationReceiptFixture;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportConfigurationService;
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.form.StaleFormRevisionException;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhDrug;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhForm2Bean;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.FormBPMHDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.FormBPMH;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * A new BPMH form posts no drug rows, so its bean's drug list is null; merging the patient's current
 * medications into it threw {@code NullPointerException} (#4731).
 */
@DisplayName("BpmhForm2Handler Tests")
@Tag("unit")
@Tag("form")
class BpmhForm2HandlerUnitTest {
    private org.mockito.MockedStatic<SpringUtils> beans;

    @org.junit.jupiter.api.AfterEach
    void closeBeans() {
        if (beans != null) beans.close();
    }

    /** What a save asks first. This one lets every save pass. */
    private OriginalFormTable originals() {
        var originals = org.mockito.Mockito.spy(OriginalFormFixture.writableTables());
        beans = org.mockito.Mockito.mockStatic(SpringUtils.class);
        beans.when(() -> SpringUtils.getBean(OriginalFormTable.class)).thenReturn(originals);
        return originals;
    }

    @Test
    void shouldUseExactProviderNumber_whenFamilyDoctorIsInternal() {
        var handler = new BpmhForm2Handler();
        handler.setBpmhFormBean(new BpmhForm2Bean());
        handler.setDemographicNo(1001);
        var contacts = mock(DemographicContactDao.class);
        handler.setDemographicContactDao(contacts);
        var doctor = new DemographicContact();
        doctor.setRole("Family Physician");
        doctor.setType(DemographicContact.TYPE_PROVIDER);
        doctor.setContactId("00123");
        when(contacts.findByDemographicNoAndCategory(1001, DemographicContact.CATEGORY_PROFESSIONAL))
                .thenReturn(List.of(doctor));
        var providers = mock(ProviderDao.class);
        handler.setProviderDao(providers);
        Provider provider = mock(Provider.class);
        when(providers.getProvider("00123")).thenReturn(provider);
        when(provider.getFormattedName()).thenReturn("FAKE, Doctor");

        handler.setFormBeanFamilyDoctor("", "", "");

        assertThat(handler.getBpmhFormBean().getFamilyDrName()).isEqualTo("FAKE, Doctor");
        assertThat(handler.getBpmhFormBean().getFamilyDrPhone()).isEmpty();
        assertThat(handler.getBpmhFormBean().getFamilyDrFax()).isEmpty();
    }

    @Test
    void shouldNotStoreAHistory_whenAnInstalledFormKeepsThem() {
        var dao = mock(FormBPMHDao.class);
        var handler = new BpmhForm2Handler();
        handler.setFormBPMHDao(dao);
        var originals = originals();
        org.mockito.Mockito.doThrow(new StaleFormRevisionException()).when(originals).requireWritable("formBPMH");

        assertThatThrownBy(() -> handler.savePreparedHistory(new FormBPMH())).isInstanceOf(StaleFormRevisionException.class);

        verifyNoInteractions(dao);
    }

    @Test
    void shouldRetainThePreparerOnADraftWithoutUsingChartProviderOrAppointment() {
        var clinician = new Provider();
        clinician.setProviderNo("000102");
        var providers = mock(ProviderDao.class);
        var demographics = mock(DemographicDao.class);
        var patient = new Demographic();
        patient.setProviderNo("000101");
        when(demographics.getDemographicById(1001)).thenReturn(patient);
        var handler = new BpmhForm2Handler();
        handler.setDemographicNo(1001);
        handler.setProviderDao(providers);
        handler.setDemographicDao(demographics);
        handler.setDemographicContactDao(mock(io.github.carlos_emr.carlos.commn.dao.DemographicContactDao.class));
        handler.setDemographicCustDao(mock(DemographicCustDao.class));
        handler.setDrugDao(mock(DrugDao.class));
        handler.setAllergyDao(mock(AllergyDao.class));

        var draft = new BpmhForm2Bean();
        draft.setProvider(clinician);
        handler.populateFormBean(draft);

        var form = handler.getBpmhFormBean();
        assertThat(form.getDemographic()).isSameAs(patient);
        assertThat(form.getProvider()).isSameAs(clinician);
        assertThat(form.getFormDate()).isNull();
        assertThat(form.getEditDate()).isNull();
        assertThat(form.isConfirm()).isFalse();
        org.mockito.Mockito.verify(providers, org.mockito.Mockito.never()).getProviderByPatientId(1001);
    }

    @Test
    void shouldFormatPreparationAndSaveDatesDayFirst() {
        var form = new BpmhForm2Bean();
        form.setFormDate(java.sql.Date.valueOf("2026-07-08"));
        form.setEditDate(java.sql.Date.valueOf("2026-08-07"));
        assertThat(form.getFormDateFormatted()).isEqualTo("08/07/2026");
        assertThat(form.getEditDateFormatted()).isEqualTo("07/08/2026");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(CdsImportedDispenseUnitResolver.State.class)
    void shouldShowOnlyTheVerifiedChartDispenseUnit_whenComparingHistoricalWrittenQuantity(CdsImportedDispenseUnitResolver.State state) {
        Drug drug=structuredDrug(1,1);
        drug.setCdsCurrentness("CURRENT"); drug.setUnit("puff"); drug.setUnitName("puff"); drug.setQuantity("1");
        drug.setSpecial("Take daily\nQty:2 puff Repeats:0"); drug.setRepeat(0);
        var result=org.mockito.Mockito.mock(CdsImportedDispenseUnitResolver.class);
        when(result.state(drug)).thenReturn(state);
        try(var service=org.mockito.Mockito.mockStatic(CdsImportedDispenseUnitResolver.class)) {
            service.when(() -> CdsImportedDispenseUnitResolver.resolveWithHistory(eq(List.of(drug)),
                    org.mockito.ArgumentMatchers.any())).thenReturn(result);
            var row=formRowFor(drug);
            assertThat(row.getConflictingChartQuantity()).isEqualTo(state==CdsImportedDispenseUnitResolver.State.CONFIRMED ? "1 puff" : "1");
            assertThat(row.getConflictingWrittenQuantity()).isEqualTo("2 puff");
            assertThat(row.isDispenseUnitUnconfirmed()).isEqualTo(state==CdsImportedDispenseUnitResolver.State.UNCONFIRMED);
            if (row.isDispenseUnitUnconfirmed()) assertThat(row.getHowForPrint()).contains("original prescription");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldCheckArchivedImportEvidence_whenAddingANativeRenewalToBpmh(boolean hasReceipt) throws Exception {
        Drug archived = structuredDrug(1, 1);
        archived.setId(55);
        archived.setDemographicId(1001);
        archived.setUnit("puff");
        archived.setUnitName("puff");
        archived.setCdsCurrentness("CURRENT");
        archived.archive(Drug.REPRESCRIBED, new java.util.Date());
        Drug renewal = structuredDrug(1, 1);
        renewal.setCreateDate(archived.getArchivedDate());
        renewal.setDemographicId(1001);
        renewal.setUnit("puff");
        renewal.setUnitName("puff");
        renewal.setQuantity("1");
        renewal.setRepeat(0);
        renewal.setSpecial("Take daily\nQty:2 puff Repeats:0");

        var receipts = mock(CdsImportPreparationDao.class);
        if (hasReceipt) {
            var receipt = CdsMedicationReceiptFixture.receipt(archived, "puff", null, true, "puff");
            org.mockito.Mockito.doAnswer(call -> {
                call.<java.util.function.Consumer<CdsImportPreparationDao.MedicationReceipt>>getArgument(2).accept(receipt);
                return null;
            }).when(receipts).forEachMedicationReceipt(eq(1001), eq(java.util.Set.of("drugs/55")),
                    org.mockito.ArgumentMatchers.any());
        }
        var config = mock(CdsImportConfigurationService.class);
        when(config.nativeBaselineKeys()).thenReturn(CdsMedicationReceiptFixture.KEYS);
        try (var beans = org.mockito.Mockito.mockStatic(SpringUtils.class)) {
            beans.when(() -> SpringUtils.getBean(CdsImportPreparationDao.class)).thenReturn(receipts);
            beans.when(() -> SpringUtils.getBean(CdsImportConfigurationService.class)).thenReturn(config);
            BpmhDrug row = formRowFor(renewal, archived);
            assertThat(row.getConflictingWrittenQuantity()).isEqualTo("2 puff");
            assertThat(row.getConflictingChartQuantity()).isEqualTo("1");
            assertThat(row.isDispenseUnitUnconfirmed()).isEqualTo(!hasReceipt);
            assertThat(row.getHowForPrint().contains("original prescription")).isEqualTo(!hasReceipt);
        }
    }

    @Test
    void shouldUseOnlyAnUnambiguousProviderForLegacyNumericHistory() {
        var handler = new BpmhForm2Handler();
        var dao = mock(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class);
        handler.setProviderDao(dao);
        var padded = new io.github.carlos_emr.carlos.commn.model.Provider();
        padded.setProviderNo("000101");
        assertThat(handler.historicalProvider(101)).isNull();
        when(dao.getProvider("000101")).thenReturn(padded);
        assertThat(handler.historicalProvider(101)).isSameAs(padded);
        var shortId = new io.github.carlos_emr.carlos.commn.model.Provider();
        shortId.setProviderNo("101");
        when(dao.getProvider("101")).thenReturn(shortId);
        assertThat(handler.historicalProvider(101)).isNull();
    }

    @Test
    void shouldListCurrentMedications_forNewFormWithoutDrugRows() {
        Drug drug = new Drug();
        drug.setId(55);
        drug.setCustomName("FAKE atorvastatin");
        drug.setDosage("20 mg");
        drug.setSpecial("FAKE atorvastatin 20 mg\nTake 1 tablet daily");
        DrugDao drugDao = mock(DrugDao.class);
        when(drugDao.findByDemographicId(1001, false)).thenReturn(List.of(drug));
        DrugReasonDao drugReasonDao = mock(DrugReasonDao.class);
        when(drugReasonDao.getReasonsForDrugID(anyInt(), eq(true))).thenReturn(List.of());

        BpmhForm2Handler handler = new BpmhForm2Handler();
        handler.setBpmhFormBean(new BpmhForm2Bean());
        handler.setDrugDao(drugDao);
        handler.setDrugReasonDao(drugReasonDao);
        handler.setDemographicNo(1001);

        handler.setFormBeanDrugList(null);

        List<BpmhDrug> drugs = handler.getBpmhFormBean().getDrugs();
        assertThat(drugs).hasSize(1);
        assertThat(drugs.get(0).getId()).isEqualTo("55");
        assertThat(drugs.get(0).getHow()).isEqualTo("Take 1 tablet daily");
    }

    /**
     * "How I take it" falls back to the structured dose when the stored instruction text has no
     * direction line. Spring's {@code BeanUtils.copyProperties} skips a {@code float} to
     * {@code String} copy, so the dose never reached the form and the line read "Take TAB BID"
     * with no amount (#6185).
     */
    @ParameterizedTest(name = "take {0}-{1} -> \"{2}\"")
    @CsvSource(delimiter = '|', value = {
        "1 | 1 | Take 1 TAB BID PO",
        "0.5 | 0.5 | Take 0.5 TAB BID PO",
        "0.0625 | 0.0625 | Take 0.0625 TAB BID PO",
        "500 | 500 | Take 500 TAB BID PO",
        "1 | 2 | Take 1 to 2 TAB BID PO",
        "1 | 3 | Take 1 to 3 TAB BID PO",
        "0.5 | 1 | Take 0.5 to 1 TAB BID PO"
    })
    void shouldWriteStructuredDose_whenInstructionTextHasNoDirectionLine(float takeMin, float takeMax,
            String expected) {
        Drug drug = structuredDrug(takeMin, takeMax);

        BpmhDrug row = formRowFor(drug);

        assertThat(row.getHow().trim()).isEqualTo(expected);
    }

    @Test
    void shouldLeaveDoseOut_whenNoStructuredDoseIsRecorded() {
        // 0 is the column default for "no structured dose", not a dose of zero tablets.
        Drug drug = structuredDrug(0f, 0f);

        BpmhDrug row = formRowFor(drug);

        assertThat(row.getHow().trim()).isEmpty();
    }

    @ParameterizedTest(name = "take {0}-{1}")
    @CsvSource({"-1, -1", "-1, 0", "0, -1"})
    void shouldLeaveDoseOut_whenTheLegacyEditorStoredItsUnspecifiedMarker(float takeMin, float takeMax) {
        // The legacy editor stores -1 for a dose it was not given; it is not a dose either.
        Drug drug = structuredDrug(takeMin, takeMax);

        BpmhDrug row = formRowFor(drug);

        assertThat(row.getHow().trim()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"0,2,,2 TAB", "2,0,2 TAB,", "-1,0.5,,0.5 TAB", "0.5,-1,0.5 TAB,"})
    void shouldShowOnlyTheRecordedBound_whenDirectionsNeedVerification(float min, float max,
            String minimum, String maximum) {
        BpmhDrug row = formRowFor(structuredDrug(min, max));
        assertThat(row.getHow()).isEmpty();
        var snapshot = new com.fasterxml.jackson.databind.ObjectMapper().valueToTree(row);
        assertThat(snapshot.path("recordedMinimumOnly").asText("")).isEqualTo(minimum == null ? "" : minimum);
        assertThat(snapshot.path("recordedMaximumOnly").asText("")).isEqualTo(maximum == null ? "" : maximum);
        var reopened = (BpmhDrug) io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.util.JsonUtil
                .jsonToPojoList("[" + snapshot + "]", BpmhDrug.class).getFirst();
        assertThat(reopened.getRecordedMinimumOnly()).isEqualTo(minimum);
        assertThat(reopened.getRecordedMaximumOnly()).isEqualTo(maximum);
        assertThat(reopened.getHowForPrint()).isEqualTo(row.getHowForPrint());
    }

    @Test
    void shouldRecheckTheReviewedBound_whenOnlyItsAmountOrUnitChanges() {
        Drug drug = structuredDrug(2, 0);
        String original = formRowFor(drug).getReviewedVersion();
        drug.setTakeMin(3);
        String changed = formRowFor(drug).getReviewedVersion();
        assertThat(changed).isNotEqualTo(original);
        drug.setUnit("mg");
        assertThat(formRowFor(drug).getReviewedVersion()).isNotEqualTo(changed);
    }

    @Test
    void shouldPreferRecordedDirectionsAndKeepPatientReportsSeparate_whenAChartBoundIsMissing() {
        Drug drug = structuredDrug(2, 0);
        drug.setSpecial("FAKE metoprolol\nTake as directed by the clinic");
        assertThat(formRowFor(drug).getHow()).isEqualTo("Take as directed by the clinic");
        drug.setSpecial("FAKE metoprolol");
        drug.setCdsDoseText("1 tablet");
        assertThat(formRowFor(drug).getHow()).isEqualTo("Take 1 tablet BID PO");
        drug.setCdsDoseText(null);
        drug.setBrandName(drug.getCustomName());
        drug.setCustomName(null);
        drug.setDosage("25 mg");
        drug.setUnit("mg");
        BpmhDrug partial = formRowFor(drug);
        assertThat(partial.getHow()).isEmpty();
        var snapshot = new com.fasterxml.jackson.databind.ObjectMapper().valueToTree(partial);
        assertThat(snapshot.path("recordedMinimumOnly").asText()).isEqualTo("2");
    }

    @Test
    void shouldKeepAsNeededInStructuredDirections_whenThePrescriptionIsPrn() {
        Drug drug = structuredDrug(1f, 2f);
        drug.setPrn(true);
        assertThat(formRowFor(drug).getHow()).isEqualTo("Take 1 to 2 TAB BID PO as needed (PRN)");
        drug.setSpecial("Take only as directed by the clinic");
        assertThat(formRowFor(drug).getHow()).isEqualTo("Take only as directed by the clinic");
    }

    @ParameterizedTest
    @CsvSource({"0, 2", "-1, 3"})
    void shouldLeaveDirectionsMissing_whenOnlyTheUpperBoundIsRecorded(float min, float max) {
        Drug drug = structuredDrug(min, max);

        BpmhDrug row = formRowFor(drug);

        assertThat(row.getTakeMin()).isEmpty();
        assertThat(row.getHow()).isEmpty();
    }

    @Test
    void shouldUseRecordedDoseUnit_whenProductFormDiffers() {
        Drug drug = structuredDrug(5, 5);
        drug.setDosage(null);
        drug.setSpecial(drug.getCustomName());
        drug.setUnit("mg");
        assertThat(formRowFor(drug).getHow()).isEqualTo("Take 5 mg BID PO");
    }

    @Test
    void shouldLeaveDirectionsMissing_whenOnlyProductStrengthAndFormAreKnown() {
        Drug drug = structuredDrug(5, 5);
        drug.setBrandName(drug.getCustomName());
        drug.setCustomName(null);
        drug.setDosage("25 mg");
        drug.setUnit("mg");
        assertThat(formRowFor(drug).getHow()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"3,1", "NaN,1", "1,Infinity"})
    void shouldLeaveDirectionsMissing_whenBoundsAreInvalid(float min, float max) {
        assertThat(formRowFor(structuredDrug(min, max)).getHow()).isEmpty();
    }

    @Test
    void shouldKeepTaperSteps_whenRecordAlsoContainsPharmacyAndDispenseLines() {
        Drug drug = structuredDrug(5, 5);
        drug.setSpecialInstruction("Supply blister pack");
        drug.setSpecial("""
                FAKE metoprolol
                Take 1 tablet for 2 days
                Then take half a tablet
                Supply blister pack
                Qty:30.0 TAB Repeats:0""".replace("\n", "\r\n"));
        assertThat(formRowFor(drug).getHow()).isEqualTo("Take 1 tablet for 2 days\nThen take half a tablet");
    }

    @Test
    void shouldKeepAdministrationDirections_whenLegacyEditorWritesRepeatsOnTheirOwnLine() {
        Drug drug = structuredDrug(5, 5);
        drug.setSpecialInstruction("Supply blister pack");
        drug.setRepeat(2);
        drug.setSpecial("FAKE metoprolol\r\nUse once daily\r\nSupply blister pack\r\nQty:30 \r\nRepeats:2 No Subs\r\n");

        assertThat(formRowFor(drug).getHow()).isEqualTo("Use once daily");
    }

    @Test
    void shouldPreserveExtraTextOnQtyLine_whenLegacyEditorWritesRepeatsOnTheirOwnLine() {
        Drug drug = structuredDrug(1, 1);
        drug.setSpecial("Take one tablet daily\nQty:7 tablets. Take with food.\nRepeats:0");

        assertThat(formRowFor(drug).getHow())
                .isEqualTo("Take one tablet daily\nQty:7 tablets. Take with food.\nRepeats:0");
    }

    @Test
    void shouldUseTheRecordedCdsUnit_whenProductFormAndStrengthDiffer() {
        Drug drug = structuredDrug(5, 5);
        drug.setDosage("10 mg");
        drug.setSpecial("FAKE metoprolol 10 mg");
        drug.setUnit("mL");
        drug.setCdsDoseText("5 mL");
        assertThat(formRowFor(drug).getHow()).isEqualTo("Take 5 mL BID PO");
    }

    @Test
    void shouldUseTheImportedDoseUnit_whenASelectedLiquidHasASeparateStrengthAndForm() {
        Drug imported = structuredDrug(0, 0);
        imported.setCustomName(null);
        imported.setBrandName("Synthetic oral liquid");
        imported.setSpecial("Synthetic oral liquid");
        imported.setDosage("10 mg/mL");
        imported.setDrugForm("oral liquid");
        imported.setUnit("mL");
        imported.setCdsDoseText("5");

        assertThat(formRowFor(imported).getHow()).isEqualTo("Take 5 mL BID PO");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "10 mg/mL", "50 mg / 5 mL", "50 mg per 5 mL", "10 Μg/mL", "10 mg/ΜL"})
    void shouldKeepRecordedDoseAndPrn_whenOnlyTheHeadingCarriesTheLiquidStrength(String strength) {
        Drug drug = structuredDrug(0, 0);
        drug.setCustomName(null);
        drug.setBrandName("Synthetic oral liquid");
        drug.setDosage(null);
        drug.setDrugForm("oral liquid");
        drug.setUnit("mL");
        drug.setCdsDoseText("5");
        drug.setPrn(true);
        String heading = drug.getBrandName() + " " + strength;
        drug.setSpecial(heading);

        BpmhDrug row = formRowFor(drug);
        assertThat(row.getWhat()).contains(strength);
        assertThat(row.getHowForPrint()).isEqualTo("Take 5 mL BID PO as needed (PRN)");

        drug.setSpecial(heading + " with food");
        assertThat(formRowFor(drug).getHowForPrint()).isEqualTo(heading + " with food");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "100 mcg/actuation", "100 mcg per 2 metered doses", "100 mcg / metered actuation"})
    void shouldKeepInhalerDoseOnScreenAndPrint_whenOnlyTheHeadingCarriesStrength(String strength) {
        Drug drug = structuredDrug(1, 2);
        drug.setCustomName(null);
        drug.setBrandName("Synthetic inhaler");
        drug.setDosage(null);
        drug.setDrugForm("inhaler");
        drug.setUnit("puffs");
        drug.setCdsDoseText("1 to 2");
        drug.setMethod("Inhale");
        drug.setFreqCode("Q4H");
        drug.setRoute("INH");
        drug.setPrn(true);
        String heading = drug.getBrandName() + " " + strength;
        drug.setSpecial(heading);

        BpmhDrug row = formRowFor(drug);
        assertThat(row.getWhat()).contains(strength);
        String directions = "Inhale 1 to 2 puffs Q4H INH as needed (PRN)";
        assertThat(row.getHow()).isEqualTo(directions);
        assertThat(row.getHowForPrint()).isEqualTo(directions);

        String authored = heading + " before exercise";
        drug.setSpecial(authored);
        BpmhDrug withDirections = formRowFor(drug);
        assertThat(withDirections.getHow()).isEqualTo(authored);
        assertThat(withDirections.getHowForPrint()).isEqualTo(authored);

        drug.setCdsDoseText(null);
        String written = "Inhale 1 or 2 puffs every four hours as needed.";
        drug.setSpecial(heading + "\n" + written);
        BpmhDrug nativeOrder = formRowFor(drug);
        assertThat(nativeOrder.getHow()).isEqualTo(written);
        assertThat(nativeOrder.getHowForPrint()).isEqualTo(written);

        // On a native custom order the chart's administered unit identifies the structured bounds.
        drug.setCustomName(drug.getBrandName());
        drug.setSpecial(heading);
        BpmhDrug nativeBounds = formRowFor(drug);
        assertThat(nativeBounds.getHow()).isEqualTo(directions);
        assertThat(nativeBounds.getHowForPrint()).isEqualTo(directions);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "0.1, mL, Take 0.1 mL BID PO",
            "1/2, tablet, Take 1/2 tablet BID PO",
            "5 mL, mL, Take 5 mL BID PO",
            "5 mL, L, Take 5 mL BID PO"
    })
    void shouldFallbackToCdsDoseText_whenFloatDoseIsAbsent(String cdsDose, String unit, String expectedHow) {
        Drug drug = structuredDrug(0, 0);
        drug.setDosage("10 mg");
        drug.setSpecial("FAKE metoprolol 10 mg");
        drug.setUnit(unit);
        drug.setCdsDoseText(cdsDose);
        assertThat(formRowFor(drug).getHow()).isEqualTo(expectedHow);
    }

    @Test
    void shouldUseDrugUnitOnlyWhenMatchingDrugForm_forCommercialProductWithoutCdsDose() {
        Drug matching = structuredDrug(1, 1);
        matching.setCustomName(null);
        matching.setBrandName("FAKE metoprolol 25 mg");
        matching.setDrugForm("TAB");
        matching.setUnit("TAB");
        assertThat(formRowFor(matching).getHow()).isEqualTo("Take 1 TAB BID PO");

        Drug strengthUnit = structuredDrug(1, 1);
        strengthUnit.setCustomName(null);
        strengthUnit.setBrandName("FAKE metoprolol 25 mg");
        strengthUnit.setDrugForm("TAB");
        strengthUnit.setUnit("mg");
        assertThat(formRowFor(strengthUnit).getHow()).isEmpty();
    }

    @Test
    void shouldStripPharmacyInstructions_forMultiwordAndFractionalDispenseFooters() {
        Drug multiword = structuredDrug(1, 1);
        multiword.setQuantity("2");
        multiword.setUnitName("prefilled syringes");
        multiword.setSpecialInstruction("Supply blister pack");
        multiword.setSpecial("Take once daily\nSupply blister pack\nQty:2 prefilled syringes Repeats:0");
        assertThat(formRowFor(multiword).getHow()).isEqualTo("Take once daily");

        Drug fractional = structuredDrug(1, 1);
        fractional.setQuantity("1/2");
        fractional.setUnitName("bottle");
        fractional.setSpecialInstruction("Supply blister pack");
        fractional.setSpecial("Take once daily\nSupply blister pack\nQty:1/2 bottle Repeats:0");
        assertThat(formRowFor(fractional).getHow()).isEqualTo("Take once daily");

        Drug authoredOnQtyLine = structuredDrug(1, 1);
        authoredOnQtyLine.setQuantity("2");
        authoredOnQtyLine.setUnitName("prefilled syringes");
        authoredOnQtyLine.setSpecialInstruction("Supply blister pack");
        authoredOnQtyLine.setSpecial("Take once daily\nQty:2 prefilled syringes. Keep refrigerated. Repeats:0");
        assertThat(formRowFor(authoredOnQtyLine).getHow())
                .isEqualTo("Take once daily\nQty:2 prefilled syringes. Keep refrigerated. Repeats:0");
    }

    @Test
    void shouldPreserveClinicalWordsAndParentheticalDosing_whenBuildingBpmhDirections() {
        Drug withHold = structuredDrug(1, 1);
        withHold.setQuantity("7");
        withHold.setUnitName("tablets");
        withHold.setSpecial("Take 1 tablet daily\nQty: 7 hold Repeats: 0");
        assertThat(formRowFor(withHold).getHow())
                .isEqualTo("Take 1 tablet daily\nQty: 7 hold Repeats: 0");

        Drug withParentheticalDosing = structuredDrug(1, 1);
        withParentheticalDosing.setQuantity("7");
        withParentheticalDosing.setUnitName("tablets");
        withParentheticalDosing.setSpecial("Take 1 tablet daily\nQty: 7 tablets (1 daily) Repeats: 0");
        assertThat(formRowFor(withParentheticalDosing).getHow())
                .isEqualTo("Take 1 tablet daily\nQty: 7 tablets (1 daily) Repeats: 0");

        Drug validTablets = structuredDrug(1, 1);
        validTablets.setQuantity("7");
        validTablets.setUnitName("tablets");
        validTablets.setSpecial("Take 1 tablet daily\nQty: 7 tablets Repeats: 0");
        assertThat(formRowFor(validTablets).getHow()).isEqualTo("Take 1 tablet daily");

        Drug validContainer = structuredDrug(1, 1);
        validContainer.setQuantity("1");
        validContainer.setUnitName("bottle");
        validContainer.setSpecial("Take 5 mL daily\nQty: 1 bottle (120 mL) Repeats: 0");
        assertThat(formRowFor(validContainer).getHow()).isEqualTo("Take 5 mL daily");
    }

    @Test
    void shouldPrintUnconfirmedDirectionsWhenOnlyTheUpperDoseIsRecorded() {
        Drug source = structuredDrug(0, 2);
        source.setSpecial("");
        BpmhDrug row = formRowFor(source);
        assertThat(row.getHow()).isEmpty();
        assertThat(row.getRecordedMaximumOnly()).isNotBlank();
        assertThat(row.getHowForPrint()).contains("Recorded maximum: " + row.getRecordedMaximumOnly(), "Minimum unconfirmed.");
    }

    @Test
    void shouldPreserveConflictingRecordedRepeatsWhenReviewingAndReopeningMedicationHistory() throws Exception {
        Drug source = structuredDrug(1, 1);
        source.setQuantity("7");
        source.setUnitName("mL");
        source.setRepeat(2);
        source.setSpecial("Take as directed\nQty:7 mL Repeats:0");
        BpmhDrug row = formRowFor(source);
        assertThat(row.getHow()).isEqualTo("Take as directed");
        assertThat(row.getSpecial()).isEqualTo(source.getSpecial());
        assertThat(row.getHowForPrint()).contains("Verify repeats. Written: 0. Chart: 2.");
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        BpmhDrug reopened = mapper.readValue(mapper.writeValueAsString(row), BpmhDrug.class);
        assertThat(reopened.getHowForPrint()).contains("Verify repeats. Written: 0. Chart: 2.");

        source.setSpecial("Supply blister pack\nQty:7 mL Repeats:0");
        source.setSpecialInstruction("Supply blister pack");
        source.setTakeMin(0);
        source.setTakeMax(0);
        BpmhDrug missing = formRowFor(source);
        assertThat(missing.getHow()).isEmpty();
        assertThat(missing.getHowForPrint()).contains("Unavailable", "Verify repeats. Written: 0. Chart: 2.")
                .doesNotContain("blister", "Qty:");
        source.setRepeat(0);
        source.setSpecial("Take as directed\nQty:7 mL Repeats:00");
        assertThat(formRowFor(source).getHowForPrint()).isEqualTo("Take as directed");
        source.setRepeat(null);
        assertThat(formRowFor(source).getHowForPrint()).doesNotContain("Verify repeats");
    }

    @Test
    void shouldSaveBothQuantitiesAndFlagConflictingHistoricalDispensing() throws Exception {
        Drug record = structuredDrug(1f, 1f);
        record.setQuantity("3");
        record.setUnitName("bottles");
        record.setSpecial("Take as directed\nQty:2 bottles Repeats:0");
        BpmhDrug row = formRowFor(record);
        assertThat(row.getHow()).isEqualTo(record.getSpecial());
        assertThat(row.getConflictingWrittenQuantity()).isEqualTo("2 bottles");
        assertThat(row.getConflictingChartQuantity()).isEqualTo("3 bottles");
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        BpmhDrug reopened = mapper.readValue(mapper.writeValueAsString(row), BpmhDrug.class);
        assertThat(reopened.getHowForPrint()).contains("Written: 2 bottles", "Chart: 3 bottles");
        record.setSpecial(record.getSpecial() + "\nCall the pharmacy before delivery");
        assertThat(formRowFor(record).getConflictingWrittenQuantity()).isEqualTo("2 bottles");
        record.setSpecial("Take as directed\nQty:2 bottles Repeats:0");
        record.setQuantity("2");
        BpmhDrug matching = formRowFor(record);
        assertThat(matching.getConflictingWrittenQuantity()).isNull();
        assertThat(matching.getHow()).isEqualTo("Take as directed");
    }

    @Test
    void shouldUseRecordedDispenseUnits_whenCheckingWrittenMedicationHistory() {
        Drug drug = structuredDrug(1f, 1f);
        drug.setQuantity("0.5");
        drug.setUnit("mg");
        drug.setUnitName("mg");
        drug.setCdsCurrentness("CURRENT");
        String directions = "Take as directed";
        String written = directions + "\nQty:1/2 bottle Repeats:0";
        drug.setSpecial(written);
        assertThat(formRowFor(drug).getHow()).isEqualTo(written);
        assertThat(formRowFor(drug).getConflictingWrittenQuantity()).isEqualTo("1/2 bottle");

        drug.setUnitName("vial");
        assertThat(formRowFor(drug).getHow()).isEqualTo(written);
        drug.setUnitName("bottle");
        BpmhDrug unconfirmed = formRowFor(drug);
        assertThat(unconfirmed.isDispenseUnitUnconfirmed()).isTrue();
        assertThat(unconfirmed.getHow()).isEqualTo(written);
        drug.setCdsCurrentness(null);
        assertThat(formRowFor(drug).getHow()).isEqualTo(directions);
    }

    @Test
    void shouldBuildAnEmptyMedicationList_whenTheDaoReturnsNull() {
        DrugDao drugDao = mock(DrugDao.class);
        when(drugDao.findByDemographicId(1001, false)).thenReturn(null);
        BpmhForm2Handler handler = new BpmhForm2Handler();
        handler.setBpmhFormBean(new BpmhForm2Bean());
        handler.setDrugDao(drugDao);
        handler.setDemographicNo(1001);
        handler.setFormBeanDrugList(null);
        assertThat(handler.getBpmhFormBean().getDrugs()).isEmpty();
    }

    @Test
    void shouldKeepReasonsIndependent_whenCodesAreMixedMissingOrUnmapped() {
        DrugReasonDao reasons = mock(DrugReasonDao.class);
        Icd9SynonymDao translations = mock(Icd9SynonymDao.class);
        Icd9Dao dictionary = mock(Icd9Dao.class);
        BpmhForm2Handler handler = new BpmhForm2Handler();
        handler.setDrugReasonDao(reasons);
        handler.setIcd9Dao(dictionary);
        handler.setDxCodeTranslationsDao(translations);
        Icd9Synonym translation = new Icd9Synonym();
        translation.setPatientFriendly("First indication");
        when(translations.findPatientFriendlyTranslationFor("001")).thenReturn(translation);
        Icd9 entry = new Icd9();
        entry.setDescription("Dictionary description");
        when(dictionary.findByCode("002")).thenReturn(entry);
        when(translations.findPatientFriendlyTranslationFor("003")).thenReturn(new Icd9Synonym());
        when(dictionary.findByCode("003")).thenReturn(new Icd9());
        when(reasons.getReasonsForDrugID(56, true)).thenReturn(List.of(
                reason("icd9", "001", "recorded detail"), reason("other", "001", "second detail"),
                reason(null, null, " author's wording "), reason("ICD9", "002", null),
                reason("ICD9", "unmapped", null), reason(null, "original", null), reason(null, null, null),
                reason("ICD9", "003", null), reason("\u0131CD9", "001", null)));

        assertThat(handler.getDrugReason(56)).isEqualTo("""
                First indication recorded detail
                other 001 second detail
                 author's wording\s
                Dictionary description
                ICD9 unmapped
                original
                ICD9 003
                \u0131CD9 001""");
        when(reasons.getReasonsForDrugID(78, true)).thenReturn(null);
        assertThat(handler.getDrugReason(78)).isEmpty();
    }

    private static DrugReason reason(String system, String code, String comment) {
        DrugReason reason = new DrugReason();
        reason.setCodingSystem(system);
        reason.setCode(code);
        reason.setComments(comment);
        return reason;
    }

    private static Drug structuredDrug(float takeMin, float takeMax) {
        Drug drug = new Drug();
        drug.setId(56);
        drug.setCustomName("FAKE metoprolol");
        drug.setDosage("25 mg");
        // One line only: no direction line for "How I take it" to read.
        drug.setSpecial("FAKE metoprolol 25 mg");
        drug.setMethod("Take");
        drug.setTakeMin(takeMin);
        drug.setTakeMax(takeMax);
        drug.setDrugForm("TAB");
        drug.setUnit("TAB");
        drug.setFreqCode("BID");
        drug.setRoute("PO");
        return drug;
    }

    private static BpmhDrug formRowFor(Drug drug, Drug... archived) {
        DrugDao drugDao = mock(DrugDao.class);
        when(drugDao.findByDemographicId(1001, false)).thenReturn(List.of(drug));
        when(drugDao.findByDemographicId(1001)).thenReturn(java.util.stream.Stream.concat(
                java.util.stream.Stream.of(archived), java.util.stream.Stream.of(drug)).toList());
        DrugReasonDao drugReasonDao = mock(DrugReasonDao.class);
        when(drugReasonDao.getReasonsForDrugID(anyInt(), eq(true))).thenReturn(List.of());

        BpmhForm2Handler handler = new BpmhForm2Handler();
        handler.setBpmhFormBean(new BpmhForm2Bean());
        handler.setDrugDao(drugDao);
        handler.setDrugReasonDao(drugReasonDao);
        handler.setDemographicNo(1001);

        handler.setFormBeanDrugList(null);

        List<BpmhDrug> drugs = handler.getBpmhFormBean().getDrugs();
        assertThat(drugs).hasSize(1);
        return drugs.get(0);
    }

    @Test
    void shouldTakeOnlyInstructionFromPostedRows_forCurrentMedications() {
        Drug drug = new Drug();
        drug.setId(55);
        drug.setCustomName("FAKE atorvastatin");
        drug.setDosage("20 mg");
        drug.setSpecial("FAKE atorvastatin 20 mg\nTake 1 tablet daily");
        DrugDao drugDao = mock(DrugDao.class);
        when(drugDao.findByDemographicId(1001, false)).thenReturn(List.of(drug));
        DrugReasonDao drugReasonDao = mock(DrugReasonDao.class);
        when(drugReasonDao.getReasonsForDrugID(anyInt(), eq(true))).thenReturn(List.of());
        BpmhDrug postedMatch = new BpmhDrug();
        postedMatch.setId("55");
        postedMatch.setInstruction("continue at discharge");
        postedMatch.setWhat("a drug the patient does not take");
        postedMatch.setHow("posted directions");
        BpmhDrug postedUnknown = new BpmhDrug();
        postedUnknown.setId("99");
        postedUnknown.setWhat("not a current medication");
        postedUnknown.setPatientReportedUse("Sometimes with lunch");
        postedUnknown.setInstruction("Confirm the product at discharge");
        Drug removedDrug = new Drug();
        removedDrug.setId(99);
        removedDrug.setDemographicId(1001);
        removedDrug.setBrandName("Previously reviewed chart medication");
        when(drugDao.find(99)).thenReturn(removedDrug);
        BpmhForm2Bean posted = new BpmhForm2Bean();
        posted.setDrugs(new java.util.ArrayList<>(List.of(postedMatch, postedUnknown)));

        BpmhForm2Handler handler = new BpmhForm2Handler();
        handler.setBpmhFormBean(posted);
        handler.setDrugDao(drugDao);
        handler.setDrugReasonDao(drugReasonDao);
        handler.setDemographicNo(1001);

        handler.setFormBeanDrugList(null);

        List<BpmhDrug> drugs = handler.getBpmhFormBean().getDrugs();
        assertThat(drugs).extracting(BpmhDrug::getId).containsExactly("55", null);
        BpmhDrug draft = drugs.get(1);
        assertThat(draft.getReportedMedication()).isEmpty();
        assertThat(draft.getHow()).isEmpty();
        assertThat(draft.getPatientReportedUse()).isEqualTo("Sometimes with lunch");
        assertThat(draft.getInstruction()).isEqualTo("Confirm the product at discharge");
        assertThat(drugs.get(0).getInstruction()).isEqualTo("continue at discharge");
        assertThat(handler.getBpmhFormBean().getRemovedReviewRows()).singleElement()
                .satisfies(row -> assertThat(row.getWhat()).isEqualTo("Previously reviewed chart medication"));
        assertThat(drugs.get(0).getWhat()).doesNotContain("does not take");
        assertThat(drugs.get(0).getHow()).isEqualTo("Take 1 tablet daily");
        draft.setReportedMedication("Patient supplied a name");
        handler.setFormBeanDrugList(null);
        var nextReview = handler.getBpmhFormBean();
        assertThat(nextReview.getRemovedReviewRows()).isEmpty();
        assertThat(nextReview.getDrugs()).extracting(BpmhDrug::getId).containsExactly("55", null);
        assertThat(nextReview.getDrugs().get(1)).satisfies(row -> {
            assertThat(row.getReportedMedication()).isEqualTo("Patient supplied a name");
            assertThat(row.getPatientReportedUse()).isEqualTo("Sometimes with lunch");
            assertThat(row.getInstruction()).isEqualTo("Confirm the product at discharge");
        });
    }

    @Test
    void shouldKeepOnlyEnteredNotes_whenAReviewedDrugBelongsToAnotherChart() {
        var drugDao = mock(DrugDao.class);
        when(drugDao.findByDemographicId(1001, false)).thenReturn(List.of());
        var otherPatientDrug = new Drug();
        otherPatientDrug.setDemographicId(1002);
        otherPatientDrug.setBrandName("Product from another chart");
        when(drugDao.find(99)).thenReturn(otherPatientDrug);

        var moved = new BpmhDrug();
        moved.setId("99");
        moved.setWhat("Old posted product");
        moved.setPatientReportedUse("Patient now takes this with supper");
        var unidentifiable = new BpmhDrug();
        unidentifiable.setId("old-id");
        var instructionOnly = new BpmhDrug();
        instructionOnly.setInstruction("Confirm at discharge");
        var useOnly = new BpmhDrug();
        useOnly.setPatientReportedUse("Taken with breakfast");
        var form = new BpmhForm2Bean();
        form.setDrugs(java.util.Arrays.asList(null, new BpmhDrug(), moved, unidentifiable, instructionOnly, useOnly));
        var handler = new BpmhForm2Handler();
        handler.setDemographicNo(1001);
        handler.setBpmhFormBean(form);
        handler.setDrugDao(drugDao);

        handler.setFormBeanDrugList(null);

        var reviewed = handler.getBpmhFormBean();
        assertThat(reviewed.getRemovedReviewRows()).extracting(BpmhDrug::getId)
                .containsExactlyInAnyOrder("99", "old-id");
        assertThat(reviewed.getRemovedReviewRows()).allSatisfy(row ->
                assertThat(row.getWhat()).doesNotContain("Product from another chart", "Old posted product"));
        assertThat(reviewed.getDrugs()).hasSize(3);
        assertThat(reviewed.getDrugs().subList(0, 2)).containsExactly(instructionOnly, useOnly);
        var draft = reviewed.getDrugs().get(2);
        assertThat(draft.getId()).isNull();
        assertThat(draft.getReportedMedication()).isEmpty();
        assertThat(draft.getPatientReportedUse()).isEqualTo("Patient now takes this with supper");
        verify(drugDao, never()).find(0);
    }

    @Test
    void shouldDetectChangedAllergiesDuringAChartReviewWithoutDependingOnListOrder() {
        var handler = new BpmhForm2Handler();
        handler.setBpmhFormBean(new BpmhForm2Bean());
        var bean = handler.getBpmhFormBean();
        handler.setDemographicNo(1001);
        handler.setDrugDao(mock(DrugDao.class));
        var first = new io.github.carlos_emr.carlos.commn.model.Allergy();
        first.setId(1);
        first.setReaction("recorded rash");
        var second = new io.github.carlos_emr.carlos.commn.model.Allergy();
        second.setId(2);
        bean.setAllergies(List.of(first, second));
        handler.setFormBeanDrugList(null);
        String before = bean.getReviewToken();
        bean.setAllergies(List.of(second, first));
        handler.setFormBeanDrugList(null);
        assertThat(bean.getReviewToken()).isEqualTo(before);
        first.setReaction("recorded swelling");
        handler.setFormBeanDrugList(null);
        assertThat(bean.getReviewToken()).isNotEqualTo(before);
    }

    @Test
    void shouldRetainPrnQualifier_whenStructuredFallbackDirectionsAreGenerated() {
        Drug drug = structuredDrug(1, 1);
        drug.setMethod("Take");
        drug.setUnit("TAB");
        drug.setDrugForm("TAB");
        drug.setFreqCode("BID");
        drug.setRoute("PO");
        drug.setPrn(true);
        drug.setSpecial(null);

        assertThat(formRowFor(drug).getHow()).isEqualTo("Take 1 TAB BID PO as needed (PRN)");
    }

    @Test
    void shouldAssembleDrugReasonsInDeterministicIdOrder_regardlessOfDaoReturnOrder() {
        DrugReason first = new DrugReason();
        first.setId(10);
        first.setComments("Hypertension");
        DrugReason second = new DrugReason();
        second.setId(20);
        second.setComments("Migraine prophylaxis");

        DrugReasonDao forwardDao = mock(DrugReasonDao.class);
        when(forwardDao.getReasonsForDrugID(55, true)).thenReturn(List.of(first, second));
        BpmhForm2Handler forwardHandler = new BpmhForm2Handler();
        forwardHandler.setDrugReasonDao(forwardDao);

        DrugReasonDao reversedDao = mock(DrugReasonDao.class);
        when(reversedDao.getReasonsForDrugID(55, true)).thenReturn(List.of(second, first));
        BpmhForm2Handler reversedHandler = new BpmhForm2Handler();
        reversedHandler.setDrugReasonDao(reversedDao);

        assertThat(reversedHandler.getDrugReason(55)).isEqualTo("Hypertension\nMigraine prophylaxis")
                .isEqualTo(forwardHandler.getDrugReason(55));
    }

    @Test
    void shouldKeepTheOriginalDraft_whenAnIndicationLookupFailsMidway() {
        var dao = mock(DrugDao.class);
        var reasons = mock(DrugReasonDao.class);
        var drug = structuredDrug(1, 1);
        when(dao.findByDemographicId(1001, false)).thenReturn(List.of(drug));
        when(reasons.getReasonsForDrugID(drug.getId(), true)).thenThrow(new jakarta.persistence.PersistenceException("read failed"));
        var row = new BpmhDrug();
        row.setReportedMedication("Patient's medication");
        row.setInstruction("Exact instruction");
        var bean = new BpmhForm2Bean();
        bean.setNote("Exact note");
        bean.setDrugs(List.of(row));
        var handler = new BpmhForm2Handler();
        handler.setBpmhFormBean(bean);
        handler.setDemographicNo(1001);
        handler.setDrugDao(dao);
        handler.setDrugReasonDao(reasons);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> handler.setFormBeanDrugList(null))
                .isInstanceOf(jakarta.persistence.PersistenceException.class);
        assertThat(handler.getBpmhFormBean().getDrugs()).containsExactly(row);
        assertThat(handler.getBpmhFormBean().getNote()).isEqualTo("Exact note");
    }

    @ParameterizedTest
    @ValueSource(strings = {"   ", "1234567", "12\n34"})
    void shouldRejectAnUnstorableAuthor_beforePreparingMedicationHistory(String identifier) {
        var provider = new Provider();
        provider.setProviderNo(identifier);
        var bean = new BpmhForm2Bean();
        bean.setDemographicNo("1001");
        bean.setProvider(provider);
        var dao = mock(io.github.carlos_emr.carlos.commn.dao.FormBPMHDao.class);
        var handler = new BpmhForm2Handler();
        handler.setBpmhFormBean(bean);
        handler.setFormBPMHDao(dao);

        assertThatThrownBy(handler::prepareHistory).isInstanceOf(BpmhForm2Handler.MissingHistoryProvider.class);
        verifyNoInteractions(dao);
    }

    @Test
    void shouldPrepareAnEmptyReviewedMedicationList_withoutWritingHistory() throws Exception {
        var provider = new Provider();
        provider.setProviderNo("000123");
        var bean = new BpmhForm2Bean();
        bean.setDemographicNo("1001");
        bean.setProvider(provider);
        var dao = mock(io.github.carlos_emr.carlos.commn.dao.FormBPMHDao.class);
        var handler = new BpmhForm2Handler();
        handler.setBpmhFormBean(bean);
        handler.setFormBPMHDao(dao);

        var history = handler.prepareHistory();

        var envelope = new com.fasterxml.jackson.databind.ObjectMapper().readTree(history.getDrugs());
        assertThat(envelope.get("providerNo").textValue()).isEqualTo("000123");
        assertThat(envelope.get("drugs").isArray()).isTrue();
        assertThat(envelope.get("drugs").size()).isZero();
        verifyNoInteractions(dao);
    }

    @Test
    void shouldRefuseAnUnreadableMedicationSnapshot_beforeSavingTheReviewedForm() {
        var provider = new Provider();
        provider.setProviderNo("000123");
        var bean = new BpmhForm2Bean();
        bean.setDemographicNo("1001");
        bean.setProvider(provider);
        var rows = List.of(new BpmhDrug());
        bean.setDrugs(rows);
        var dao = mock(io.github.carlos_emr.carlos.commn.dao.FormBPMHDao.class);
        var handler = new BpmhForm2Handler();
        handler.setBpmhFormBean(bean);
        handler.setFormBPMHDao(dao);
        try (var json = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.util.JsonUtil.class)) {
            json.when(() -> io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.util.JsonUtil.pojoCollectionToJson(
                    eq(rows), org.mockito.ArgumentMatchers.any(String[].class))).thenReturn("[unreadable");
            assertThatThrownBy(handler::saveFormHistory).isInstanceOf(IllegalStateException.class)
                    .hasMessage("BPMH medication history could not be stored")
                    .hasCauseInstanceOf(com.fasterxml.jackson.core.JsonProcessingException.class);
        }
        verifyNoInteractions(dao);
    }

    @Test
    void shouldRefuseAnUnidentifiedAuthor_beforePersistingMedicationHistory() {
        var dao = mock(io.github.carlos_emr.carlos.commn.dao.FormBPMHDao.class);
        var handler = new BpmhForm2Handler();
        handler.setFormBPMHDao(dao);
        var bean = new BpmhForm2Bean();
        bean.setDemographicNo("1001");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> handler.saveFormHistory(bean))
                .isInstanceOf(BpmhForm2Handler.MissingHistoryProvider.class);
        org.mockito.Mockito.verifyNoInteractions(dao);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[] [{\"what\":\"second medication list\"}]",
            "[] trailing",
            "{\"version\":4294967297,\"providerNo\":\"000101\",\"drugs\":[]}",
            "{\"version\":2,\"providerNo\":\"000101\",\"drugs\":[]}",
            "{\"version\":\"1\",\"providerNo\":\"000101\",\"drugs\":[]}",
            "{\"version\":1,\"providerNo\":\"000101\",\"drugs\":[{}],\"drugs\":[]}",
            "{\"version\":1,\"providerNo\":\"000102\",\"drugs\":[]}",
            "[{\"how\":\"first instruction\",\"how\":\"second instruction\"}]",
            "{\"version\":1,\"providerNo\":101,\"drugs\":[]}",
            "{\"version\":1,\"providerNo\":\" \",\"drugs\":[]}",
            "{\"version\":1,\"providerNo\":\"000101\"}",
            "{\"version\":1,\"providerNo\":\"000101\",\"drugs\":{}}",
            "[null]",
            "[{\"id\":{}}]"
    })
    void shouldFlagAnUnreadableSavedMedicationHistory_beforeSelectingAnAuthorOrUsingAnyRows(String stored) {
        assertHistoryRequiresReview(stored, "[]");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[] [{\"description\":\"Synthetic allergen\"}]",
            "[{\"description\":\"first allergen\",\"description\":\"second allergen\"}]",
            "null", "[null]", "{}", "[{\"id\":{}}]"
    })
    void shouldFlagAnUnreadableSavedAllergyList_beforeShowingTheMedicationHistory(String stored) {
        assertHistoryRequiresReview("[]", stored);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"time\":1797656400000,\"timezoneOffset\":300}",
            "{\"time\":1797656400000,\"timezoneOffset\":300,\"date\":18,\"month\":11,\"year\":126,\"day\":6}",
            "{\"time\":1797656400000,\"timezoneOffset\":300,\"date\":19,\"month\":11,\"year\":126,\"day\":6,\"nanos\":1000000}",
            "{\"time\":1797656400000,\"timezoneOffset\":4294967596,\"date\":19,\"month\":11,\"year\":126,\"day\":6}"
    })
    void shouldRequireReview_whenOscarAllergyDateIsPartialOrContradictory(String date) {
        assertHistoryRequiresReview("[]", "[{\"entryDate\":" + date + "}]");
    }

    private static void assertHistoryRequiresReview(String medications, String allergies) {
        var saved = new FormBPMH();
        saved.setId(42);
        saved.setDemographicNo(1001);
        saved.setProviderNo(101);
        saved.setDrugs(medications);
        saved.setAllergies(allergies);
        saved.setFamilyDrName("Dr. Synthetic");
        var formDao = mock(FormBPMHDao.class);
        when(formDao.find(Integer.valueOf(42))).thenReturn(saved);
        var providers = mock(ProviderDao.class);
        var loader = new BpmhForm2Handler();
        loader.setFormBPMHDao(formDao);
        loader.setProviderDao(providers);
        var demographics = mock(DemographicDao.class);
        when(demographics.getDemographicById(1001)).thenReturn(new Demographic());
        loader.setDemographicDao(demographics);
        loader.setDemographicCustDao(mock(DemographicCustDao.class));
        loader.setDrugDao(mock(DrugDao.class));
        loader.setAllergyDao(mock(AllergyDao.class));
        loader.setBpmhFormBean(new BpmhForm2Bean());
        loader.setFormHistory(42);

        assertThat(loader.getFormHistory()).isSameAs(saved);
        assertThatThrownBy(loader::populateFormBean)
                .isInstanceOf(BpmhForm2Handler.UnreadableMedicationHistory.class)
                .hasMessage("The saved medication history requires review.")
                .hasNoCause();
        assertThat(saved.getDrugs()).isEqualTo(medications);
        assertThat(saved.getAllergies()).isEqualTo(allergies);
        verifyNoInteractions(providers);
        verify(formDao, never()).persist(org.mockito.ArgumentMatchers.any());
    }

    @ParameterizedTest
    @CsvSource({"medications,16777215", "allergies,65535", "note,16777215"})
    void shouldSaveTheCompleteHistoryAtItsUtf8Capacity_andRefuseOneExtraByte(String section, int byteLimit) {
        var drug = new BpmhDrug();
        var allergy = new Allergy();
        allergy.setDemographicNo(1001);
        allergy.setDescription("Synthetic allergen");
        allergy.setTypeCode(1);
        var provider = new Provider();
        provider.setProviderNo("000101");
        var bean = new BpmhForm2Bean();
        bean.setDemographicNo("1001");
        bean.setProvider(provider);
        bean.setDrugs(List.of(drug));
        bean.setAllergies(List.of(allergy));

        java.util.function.Consumer<String> setPayload = switch (section) {
            case "medications" -> drug::setCode;
            case "allergies" -> allergy::setRegionalIdentifier;
            default -> bean::setNote;
        };
        java.util.function.Function<FormBPMH, String> savedSection = switch (section) {
            case "medications" -> FormBPMH::getDrugs;
            case "allergies" -> FormBPMH::getAllergies;
            default -> FormBPMH::getNote;
        };
        var stored = new java.util.concurrent.atomic.AtomicReference<FormBPMH>();
        var dao = mock(FormBPMHDao.class);
        org.mockito.Mockito.doAnswer(call -> {
            FormBPMH snapshot = call.getArgument(0);
            snapshot.setId(42);
            stored.set(snapshot);
            return null;
        }).when(dao).persist(org.mockito.ArgumentMatchers.any());
        originals();
        var saver = new BpmhForm2Handler();
        saver.setFormBPMHDao(dao);

        setPayload.accept("");
        assertThat(saver.saveFormHistory(bean)).isEqualTo(42);
        int available = byteLimit - savedSection.apply(stored.get()).getBytes(StandardCharsets.UTF_8).length;
        String payload = "薬".repeat(available / 3) + "x".repeat(available % 3);
        setPayload.accept(payload);
        assertThat(saver.saveFormHistory(bean)).isEqualTo(42);
        var complete = stored.get();
        assertThat(savedSection.apply(complete).getBytes(StandardCharsets.UTF_8).length).isEqualTo(byteLimit);

        setPayload.accept(payload + "x");
        assertThatThrownBy(() -> saver.saveFormHistory(bean)).isInstanceOf(BpmhForm2Handler.HistoryCapacityExceeded.class)
                .hasMessageContaining("history exceeds the database capacity");
        assertThat(stored.get()).isSameAs(complete);
        verify(dao, org.mockito.Mockito.times(2)).persist(org.mockito.ArgumentMatchers.any());
    }

    @ParameterizedTest
    @CsvSource({"000101,101", "A001B2,-1", "7,7", "123456,123456"})
    void shouldPersistAndRestoreOtcReviewedFlag_acrossFormHistorySnapshot(String exactProvider, int columnValue) {
        var captured = new java.util.concurrent.atomic.AtomicReference<io.github.carlos_emr.carlos.commn.model.FormBPMH>();
        var formDao = mock(io.github.carlos_emr.carlos.commn.dao.FormBPMHDao.class);
        org.mockito.Mockito.doAnswer(invocation -> {
            var entity = invocation.getArgument(0, io.github.carlos_emr.carlos.commn.model.FormBPMH.class);
            entity.setId(42);
            captured.set(entity);
            return null;
        }).when(formDao).persist(org.mockito.ArgumentMatchers.any());

        var provider = new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setProviderNo(exactProvider);
        var bean = new BpmhForm2Bean();
        bean.setDemographicNo("1001");
        bean.setProvider(provider);
        bean.setNote("Synthetic note");
        bean.setConfirm(true);
        bean.setFamilyDrName("Dr. Synthetic");
        bean.setFamilyDrPhone("555-0100");
        bean.setFamilyDrFax("555-0101");
        BpmhDrug partial = formRowFor(structuredDrug(2, 0));
        partial.setPatientReportedUse("One tablet with supper");
        bean.setDrugs(List.of(partial));
        bean.setAllergies(List.of());

        originals();
        BpmhForm2Handler saver = new BpmhForm2Handler();
        saver.setFormBPMHDao(formDao);
        assertThat(saver.saveFormHistory(bean)).isEqualTo(42);

        var saved = captured.get();
        assertThat(saved).isNotNull();
        assertThat(saved.getOtcReviewed()).isTrue();
        assertThat(saved.getProviderNo()).isEqualTo(columnValue);
        assertThat(saved.toString()).doesNotContain("Synthetic note");

        when(formDao.find(Integer.valueOf(42))).thenReturn(saved);
        var providerDao = mock(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class);
        when(providerDao.getProvider(exactProvider)).thenReturn(provider);
        when(providerDao.getProvider("101")).thenReturn(new io.github.carlos_emr.carlos.commn.model.Provider());
        var demographicDao = mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class);
        var demographic = new io.github.carlos_emr.carlos.commn.model.Demographic();
        demographic.setDemographicNo(1001);
        when(demographicDao.getDemographicById(1001)).thenReturn(demographic);
        var demographicCustDao = mock(io.github.carlos_emr.carlos.commn.dao.DemographicCustDao.class);

        BpmhForm2Handler loader = new BpmhForm2Handler();
        loader.setBpmhFormBean(new BpmhForm2Bean());
        loader.setFormBPMHDao(formDao);
        loader.setProviderDao(providerDao);
        loader.setDemographicDao(demographicDao);
        loader.setDemographicCustDao(demographicCustDao);
        loader.setDrugDao(mock(DrugDao.class));
        loader.setAllergyDao(mock(io.github.carlos_emr.carlos.commn.dao.AllergyDao.class));
        loader.setFormHistory(42);
        String originalAllergies = saved.getAllergies();
        String archivedAllergies = "[{\"description\":\"First archived allergen\",\"auditString\":\"old computed value\"},"
                + "{\"description\":\"Second archived allergen\"}]  ";
        saved.setAllergies(archivedAllergies);
        loader.populateFormBean();
        assertThat(loader.getBpmhFormBean().getAllergies()).extracting(Allergy::getDescription)
                .containsExactly("First archived allergen", "Second archived allergen");
        assertThat(saved.getAllergies()).isEqualTo(archivedAllergies);

        // OSCAR 19 json-lib encoded Date and Timestamp as nested JavaBeans, in local time.
        String oscar19 = """
                [{"description":"NKDA","allergyId":1,"id":1,"typeCode":0,"reaction":"","auditString":"NKDA",
                  "entryDate":{"date":19,"day":6,"month":11,"time":1797656400000,"timezoneOffset":300,"year":126},
                  "startDate":null,
                  "lastUpdateDate":{"date":19,"day":6,"month":11,"nanos":123456789,"time":1797661767123,
                                    "timezoneOffset":300,"year":126}},
                 {"description":"Second","startDate":1797656400000,"entryDate":"2026-12-19T05:00:00Z"}]
                """;
        saved.setAllergies(oscar19);
        loader.populateFormBean();
        var dates = loader.getBpmhFormBean().getAllergies();
        assertThat(dates).extracting(Allergy::getDescription).containsExactly("NKDA", "Second");
        assertThat(dates.getFirst().getEntryDate().getTime()).isEqualTo(1797656400000L);
        assertThat(dates.getFirst().getStartDate()).isNull();
        assertThat(dates.getFirst().getLastUpdateDate().toInstant())
                .isEqualTo(java.time.Instant.ofEpochSecond(1797661767L, 123456789L));
        assertThat(dates.getLast().getStartDate()).isEqualTo(dates.getFirst().getEntryDate());
        assertThat(dates.getLast().getEntryDate()).isEqualTo(dates.getFirst().getEntryDate());
        assertThat(saved.getAllergies()).isEqualTo(oscar19);

        for (String legacyAllergies : new String[] {originalAllergies, "", null}) {
            saved.setAllergies(legacyAllergies);
            loader.populateFormBean();
            assertThat(loader.getBpmhFormBean().getProvider()).isSameAs(provider);
            assertThat(loader.getBpmhFormBean().getNote()).isEqualTo(bean.getNote());
            BpmhDrug reopened = loader.getBpmhFormBean().getDrugs().getFirst();
            assertThat(reopened.getHow()).isEmpty();
            assertThat(reopened.getPatientReportedUse()).isEqualTo("One tablet with supper");
            assertThat(saved.getDrugs()).contains("\"recordedMinimumOnly\":\"2 TAB\"");
        }

        for (String drugs : new String[] {"", "  ", null, "[{\"what\":\"Synthetic archived medication\"}]"}) {
            saved.setDrugs(drugs);
            loader.populateFormBean();
            if (drugs != null && drugs.startsWith("[")) {
                assertThat(loader.getBpmhFormBean().getDrugs()).singleElement()
                        .satisfies(row -> assertThat(row.getWhat()).isEqualTo("Synthetic archived medication"));
            } else {
                assertThat(loader.getBpmhFormBean().getDrugs()).isEmpty();
            }
        }
        assertThat(loader.getBpmhFormBean().isConfirm()).isTrue();
        for (Boolean recorded : java.util.Arrays.asList(Boolean.FALSE, null)) {
            saved.setOtcReviewed(recorded);
            loader.populateFormBean();
            assertThat(loader.getBpmhFormBean().isConfirm()).isFalse();
        }
    }
}
