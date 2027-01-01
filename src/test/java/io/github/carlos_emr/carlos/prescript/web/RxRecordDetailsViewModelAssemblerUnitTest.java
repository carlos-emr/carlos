/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prescript.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.DrugReason;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.managers.CodingSystemManager;
import io.github.carlos_emr.carlos.managers.PharmacyManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for {@link RxRecordDetailsViewModelAssembler}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("prescript")
class RxRecordDetailsViewModelAssemblerUnitTest {

    private PartialDateDao partialDateDao;
    private DrugReasonDao drugReasonDao;
    private CodingSystemManager codingSystemManager;
    private PharmacyManager pharmacyManager;
    private ProviderDao providerDao;
    private DemographicDao demographicDao;
    private RxRecordDetailsViewModelAssembler assembler;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        partialDateDao = mock(PartialDateDao.class);
        drugReasonDao = mock(DrugReasonDao.class);
        codingSystemManager = mock(CodingSystemManager.class);
        pharmacyManager = mock(PharmacyManager.class);
        providerDao = mock(ProviderDao.class);
        demographicDao = mock(DemographicDao.class);
        assembler = new RxRecordDetailsViewModelAssembler(
                partialDateDao, drugReasonDao, codingSystemManager, pharmacyManager, providerDao, demographicDao);
        loggedInInfo = new LoggedInInfo();
    }

    @Test
    void shouldKeepProblemCodesRawAndFormatDates_whenAssemblingRecordDetails() throws Exception {
        Drug drug = new Drug();
        drug.setId(77);
        drug.setDemographicId(42);
        drug.setProviderNo("999998");
        drug.setBrandName("FAKE <Brand>");
        drug.setCustomName("null");
        drug.setUnitName("NULL");
        drug.setPharmacyId(5);
        drug.setRepeat(null);
        drug.setLongTerm(true);
        drug.setPastMed(false);
        drug.setPatientCompliance(null);
        Date midnight = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse("2026-06-15 00:00:00");
        drug.setPickUpDateTime(midnight);
        drug.setCreateDate(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse("2026-06-14 09:30:00"));
        drug.setWrittenDate(midnight);

        Demographic patient = new Demographic();
        patient.setFirstName("FAKE");
        patient.setLastName("PATIENT<X>");
        when(demographicDao.getDemographic("42")).thenReturn(patient);
        when(providerDao.getProviderName("999998")).thenReturn("FAKE PROVIDER");

        PharmacyInfo pharmacy = new PharmacyInfo();
        pharmacy.setName("FAKE PHARMACY");
        when(pharmacyManager.getPharmacy(loggedInInfo, 5)).thenReturn(pharmacy);

        when(partialDateDao.getFormat(PartialDate.DRUGS, 77, PartialDate.DRUGS_STARTDATE)).thenReturn("");
        when(partialDateDao.getDatePartial(midnight, PartialDate.DRUGS, 77, PartialDate.DRUGS_WRITTENDATE))
                .thenReturn("2026-06");

        DrugReason coded = new DrugReason();
        coded.setCodingSystem("icd9");
        coded.setCode("401");
        when(codingSystemManager.getCodeDescription("icd9", "401")).thenReturn("FAKE <Hypertension>");

        DrugReason commentOnly = new DrugReason();
        commentOnly.setComments("FAKE & note");
        when(drugReasonDao.getReasonsForDrugID(77, true)).thenReturn(List.of(coded, commentOnly));

        RxRecordDetailsViewModel model = assembler.assemble(loggedInInfo, drug);

        assertThat(model.getProviderName()).isEqualTo("FAKE PROVIDER");
        assertThat(model.getPatientName()).isEqualTo("PATIENT<X>, FAKE");
        assertThat(model.getBrandName()).isEqualTo("FAKE <Brand>");
        assertThat(model.getCustomName()).isNull();
        assertThat(model.getUnitName()).isNull();
        assertThat(model.getPharmacyName()).isEqualTo("FAKE PHARMACY");
        assertThat(model.getRepeats()).isEmpty();
        assertThat(model.getPickupDateTime()).isEqualTo("2026-06-15");
        assertThat(model.getCreateDate()).isEqualTo("2026-06-14 09:30");
        assertThat(model.getWrittenDate()).isEqualTo("2026-06");
        assertThat(model.getLongTermKey()).isEqualTo("WriteScript.msgYes");
        assertThat(model.getPastMedKey()).isEqualTo("WriteScript.msgNo");
        assertThat(model.getPatientComplianceKey()).isEqualTo("WriteScript.msgUnset");
        assertThat(model.getProblemCodes()).containsExactly(
                "FAKE <Hypertension> (icd9:401)",
                "FAKE & note");
    }

    @Test
    void shouldUseUnknownSourceDefaults_whenImportedMedicationFieldsAreMissing() {
        Drug drug = new Drug();
        drug.setId(88);
        drug.setDemographicId(42);
        drug.setCdsCurrentness("CURRENT");
        drug.setOutsideProviderName(null);
        drug.setNonAuthoritative(null);
        drug.setNoSubs((Boolean) null);

        when(demographicDao.getDemographic("42")).thenReturn(null);
        when(drugReasonDao.getReasonsForDrugID(88, true)).thenReturn(List.of());

        RxRecordDetailsViewModel model = assembler.assemble(loggedInInfo, drug);

        assertThat(model.getProviderName()).isEqualTo("Unknown source prescriber");
        assertThat(model.getPatientName()).isEmpty();
        assertThat(model.getNonAuthoritative()).isEqualTo("Unknown");
        assertThat(model.getNoSubs()).isEqualTo("Unknown");
        assertThat(model.getProblemCodes()).isEmpty();
    }
}
