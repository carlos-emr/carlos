/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Locale;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedConstruction;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.ClinicalFormService;
import io.github.carlos_emr.carlos.form.ClinicalForms;
import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.FrmRecordFactory;
import io.github.carlos_emr.carlos.form.FrmchfRecord;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

@Tag("unit")
@Tag("form")
@DisplayName("Clinical Forms Part A page view-model assembler")
class ClinicalPartAFormPageAssemblerUnitTest {

    private ClinicalFormService clinicalFormService;
    private DemographicDao demographicDao;
    private ProviderDao providerDao;
    private ClinicalPartAFormPageAssembler assembler;
    private LoggedInInfo user;

    @BeforeEach
    void setUp() {
        clinicalFormService = mock(ClinicalFormService.class);
        demographicDao = mock(DemographicDao.class);
        providerDao = mock(ProviderDao.class);
        assembler = new ClinicalPartAFormPageAssembler(clinicalFormService, demographicDao, providerDao);
        user = new LoggedInInfo();
        user.setLoggedInProvider(new Provider("100"));
    }

    @Test
    void shouldReturnEmpty_whenViewIsNullOrUnowned() {
        assertThat(assembler.resolve(null)).isEmpty();
        assertThat(assembler.resolve(request(null, 1, 0, false, "/carlos", Locale.ENGLISH, Map.of()))).isEmpty();
        assertThat(assembler.resolve(request("formSF36", 1, 0, false, "/carlos", Locale.ENGLISH, Map.of()))).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "formadfv2, formadfv2.jsp, false",
            "formalpha, formalpha.jsp, false",
            "formimmunallergy, formimmunallergy.jsp, true"
    })
    void shouldAssembleClinicalFormViewModel_forStandardPartAForms(String view, String link, boolean viewOnly) {
        Properties props = new Properties();
        props.setProperty("demographic_no", "42");
        props.setProperty("flag", "checked='checked'");
        when(clinicalFormService.load(eq(user), eq(ClinicalForms.forView(view).orElseThrow()), eq(42), eq(5)))
                .thenReturn(props);

        var resolution = assembler.resolve(request(view, 42, 5, viewOnly, "/carlos", Locale.ENGLISH,
                Map.of("provNo", "0009")));

        assertThat(resolution).isPresent();
        assertThat(resolution.get().resolvedView()).isNull();
        ClinicalPartAFormPageViewModel model = (ClinicalPartAFormPageViewModel) resolution.get().pageModel();
        assertThat(model.link()).isEqualTo(link);
        assertThat(model.demographicNo()).isEqualTo(42);
        assertThat(model.formId()).isEqualTo(5);
        assertThat(model.viewOnly()).isEqualTo(viewOnly);
        assertThat(model.checked("flag")).isEqualTo("checked");
        assertThat(model.valueOrDefault("missing", "fallback")).isEqualTo("fallback");
        assertThat(model.providerNo()).isEqualTo("formalpha".equals(view) ? "0009" : "");
    }

    @Test
    void shouldFlagSexMismatch_onlyOnReopenedDiscrepantChfRecord() {
        Properties mismatched = new Properties();
        mismatched.setProperty("sex", "F");
        mismatched.setProperty(FrmchfRecord.CHART_SEX_PROPERTY, "male");
        when(clinicalFormService.load(eq(user), eq(ClinicalForms.forView("formchf").orElseThrow()), eq(42), eq(7)))
                .thenReturn(mismatched);
        when(clinicalFormService.load(eq(user), eq(ClinicalForms.forView("formchf").orElseThrow()), eq(42), eq(0)))
                .thenReturn(mismatched);

        ChfFormPageViewModel reopened = (ChfFormPageViewModel) assembler.resolve(
                request("formchf", 42, 7, false, "/carlos", Locale.ENGLISH, Map.of())).orElseThrow().pageModel();
        ChfFormPageViewModel created = (ChfFormPageViewModel) assembler.resolve(
                request("formchf", 42, 0, false, "/carlos", Locale.ENGLISH, Map.of())).orElseThrow().pageModel();

        assertThat(reopened.sexMismatch()).isTrue();
        assertThat(reopened.recordSex()).isEqualTo("F");
        assertThat(reopened.normalizedChartSex()).isEqualTo("M");
        assertThat(created.sexMismatch()).isFalse();
    }

    @Test
    void shouldPopulateReferralDoctorAndAddressFallback_forNewConsultantForm() {
        user.setLoggedInProvider(new Provider("0042"));
        Properties props = new Properties();
        when(clinicalFormService.load(eq(user), eq(ClinicalForms.forView("formConsultant").orElseThrow()), eq(15), eq(0)))
                .thenReturn(props);
        when(clinicalFormService.findConsultantProviderName("0042")).thenReturn("Dr. FAKE Doctor");
        when(clinicalFormService.populateConsultantInitialRefDoc(props, 15)).thenAnswer(inv -> {
            Properties p = inv.getArgument(0);
            p.setProperty("refdocno", "9911");
            return p;
        });
        when(clinicalFormService.populateConsultantSpecialist(props, "9911")).thenAnswer(inv -> {
            Properties p = inv.getArgument(0);
            p.setProperty("t_address", "10 FAKE Specialist Rd");
            return p;
        });

        ConsultantFormPageViewModel model = (ConsultantFormPageViewModel) assembler.resolve(
                request("formConsultant", 15, 0, false, "/carlos", Locale.ENGLISH, Map.of())).orElseThrow().pageModel();

        assertThat(model.providerNo()).isEqualTo("0042");
        assertThat(model.projectHome()).isEqualTo("carlos");
        assertThat(model.values()).containsEntry("doc_name", "Dr. FAKE Doctor")
                .containsEntry("t_address1", "10 FAKE Specialist Rd")
                .containsEntry("formId", "0")
                .containsEntry("provNo", "0042");
    }

    @Test
    void shouldPreserveSavedAddressAndSkipInitialLookup_forReopenedConsultantForm() {
        Properties props = new Properties();
        props.setProperty("doc_name", "Dr. FAKE Original");
        props.setProperty("t_address1", "20 FAKE Saved Ave");
        when(clinicalFormService.load(eq(user), eq(ClinicalForms.forView("formConsultant").orElseThrow()), eq(15), eq(3)))
                .thenReturn(props);
        when(clinicalFormService.findConsultantProviderName("100")).thenReturn("Dr. FAKE Other");

        ConsultantFormPageViewModel model = (ConsultantFormPageViewModel) assembler.resolve(
                request("formConsultant", 15, 3, false, "", Locale.ENGLISH, Map.of())).orElseThrow().pageModel();

        verify(clinicalFormService, never()).populateConsultantInitialRefDoc(any(), eq(15));
        assertThat(model.projectHome()).isEmpty();
        assertThat(model.values()).containsEntry("doc_name", "Dr. FAKE Original")
                .containsEntry("t_address1", "20 FAKE Saved Ave");
    }

    @Test
    void shouldResolveLocalizedNotValidatedOrNamedProvider_forCounselingForm() {
        Demographic demo = new Demographic();
        demo.setFirstName("FAKE");
        demo.setLastName("Patient");
        demo.setAddress("12 FAKE St");
        demo.setCity("FAKE City");
        demo.setProvince("ON");
        demo.setPostal("A1A 1A1");
        demo.setPhone("555-0100");
        demo.setYearOfBirth("1990");
        demo.setMonthOfBirth("05");
        demo.setDateOfBirth("10");
        demo.setHin("1234567890");
        when(demographicDao.getDemographic("42")).thenReturn(demo);

        Properties unknownProv = new Properties();
        unknownProv.setProperty("provider_no", "999998");
        Properties namedProv = new Properties();
        namedProv.setProperty("provider_no", "55");
        when(clinicalFormService.load(eq(user), eq(ClinicalForms.forView("formCounseling").orElseThrow()), eq(42), eq(0)))
                .thenReturn(unknownProv);
        when(clinicalFormService.load(eq(user), eq(ClinicalForms.forView("formCounseling").orElseThrow()), eq(42), eq(2)))
                .thenReturn(namedProv);
        when(providerDao.getProviderName("55")).thenReturn("FAKE Smith");

        CounselingFormPageViewModel french = (CounselingFormPageViewModel) assembler.resolve(
                request("formCounseling", 42, 0, false, "/carlos", Locale.FRENCH, Map.of())).orElseThrow().pageModel();
        CounselingFormPageViewModel named = (CounselingFormPageViewModel) assembler.resolve(
                request("formCounseling", 42, 2, false, "/carlos", Locale.ENGLISH, Map.of())).orElseThrow().pageModel();

        assertThat(french.values()).containsEntry("doc_name", "NON VALIDÉ");
        assertThat(french.patientAddressLine1()).isEqualTo("12 FAKE St, FAKE City");
        assertThat(french.patientAddressLine2()).isEqualTo("ON, A1A 1A1");
        assertThat(french.patientHealthCard()).isEqualTo("1234567890");
        assertThat(named.values()).containsEntry("doc_name", "FAKE Smith");
    }

    @Test
    void shouldDenyInvoiceAccessAndHideData_whenSavedOwnerDiffersFromSessionProvider() throws Exception {
        FrmRecord record = mock(FrmRecord.class);
        Properties otherOwner = new Properties();
        otherOwner.setProperty("provider_no", "200");
        otherOwner.setProperty("patientName", "FAKE Secret");
        when(record.getFormRecord(user, 42, 9)).thenReturn(otherOwner);

        try (MockedConstruction<FrmRecordFactory> ignored = mockConstruction(FrmRecordFactory.class,
                (mockFactory, ctx) -> when(mockFactory.factory("Invoice")).thenReturn(record))) {
            InvoiceFormPageViewModel model = (InvoiceFormPageViewModel) assembler.resolve(
                    request("formInvoice", 42, 9, false, "/carlos", Locale.ENGLISH, Map.of("provNo", "100")))
                    .orElseThrow().pageModel();

            assertThat(model.accessDenied()).isTrue();
            assertThat(model.values()).isEmpty();
            assertThat(model.providerName()).isEmpty();
        }
    }

    @Test
    void shouldAllowInvoiceAndDefaultAbsentSignature_whenOwnedOrNew() throws Exception {
        FrmRecord record = mock(FrmRecord.class);
        Properties owned = new Properties();
        owned.setProperty("provider_no", "100");
        owned.setProperty("patientName", "FAKE Patient");
        Properties explicitBlank = new Properties();
        explicitBlank.setProperty("provider_no", "100");
        explicitBlank.setProperty("signature", "");
        when(record.getFormRecord(user, 42, 0)).thenReturn(owned);
        when(record.getFormRecord(user, 42, 4)).thenReturn(explicitBlank);
        when(providerDao.getProviderName("100")).thenReturn("FAKE Billing");

        try (MockedConstruction<FrmRecordFactory> ignored = mockConstruction(FrmRecordFactory.class,
                (mockFactory, ctx) -> when(mockFactory.factory("Invoice")).thenReturn(record))) {
            InvoiceFormPageViewModel fresh = (InvoiceFormPageViewModel) assembler.resolve(
                    request("formInvoice", 42, 0, false, "/carlos", Locale.ENGLISH, Map.of("provNo", "100")))
                    .orElseThrow().pageModel();
            InvoiceFormPageViewModel savedBlank = (InvoiceFormPageViewModel) assembler.resolve(
                    request("formInvoice", 42, 4, false, "/carlos", Locale.ENGLISH, Map.of("provNo", "100")))
                    .orElseThrow().pageModel();

            assertThat(fresh.accessDenied()).isFalse();
            assertThat(fresh.values()).containsEntry("signature", "FAKE Billing");
            assertThat(savedBlank.values()).containsEntry("signature", "");
        }
    }

    @Test
    void shouldFailClosed_whenInvoiceUserIsMissingProviderNo() {
        FormPageRequest missingUser = new FormPageRequest(
                null, "formInvoice", 42, 1, false, "/carlos", Locale.ENGLISH, Map.of(), null, "doctor");
        assertThatThrownBy(() -> assembler.resolve(missingUser))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_form)");
    }

    private FormPageRequest request(
            String view, int demoNo, int formId, boolean viewOnly, String contextPath,
            Locale locale, Map<String, String> params) {
        return new FormPageRequest(user, view, demoNo, formId, viewOnly, contextPath, locale, params, null, "doctor");
    }
}
