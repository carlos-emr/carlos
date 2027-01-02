/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.web;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.PreventionExt;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.WorkFlow;
import io.github.carlos_emr.carlos.form.ClinicalFormService;
import io.github.carlos_emr.carlos.form.ClinicalForms;
import io.github.carlos_emr.carlos.form.Growth0To36FormService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit tests for {@link RhAndGrowthFormPageAssembler} using synthetic FAKE fixtures. */
@Tag("unit")
@Tag("form")
@DisplayName("RhAndGrowthFormPageAssembler")
class RhAndGrowthFormPageAssemblerUnitTest {

    private WorkFlowDao workFlowDao;
    private DemographicDao demographicDao;
    private MeasurementDao measurementDao;
    private ProviderDataDao providerDataDao;
    private PreventionDao preventionDao;
    private PreventionExtDao preventionExtDao;
    private PartialDateDao partialDateDao;
    private Growth0To36FormService growth0To36Forms;
    private ClinicalFormService clinicalForms;
    private ClinicDAO clinicDao;
    private LoggedInInfo user;
    private RhAndGrowthFormPageAssembler assembler;

    @BeforeEach
    void setUp() {
        workFlowDao = mock(WorkFlowDao.class);
        demographicDao = mock(DemographicDao.class);
        measurementDao = mock(MeasurementDao.class);
        providerDataDao = mock(ProviderDataDao.class);
        preventionDao = mock(PreventionDao.class);
        preventionExtDao = mock(PreventionExtDao.class);
        partialDateDao = mock(PartialDateDao.class);
        growth0To36Forms = mock(Growth0To36FormService.class);
        clinicalForms = mock(ClinicalFormService.class);
        clinicDao = mock(ClinicDAO.class);
        user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("000123");

        assembler = new RhAndGrowthFormPageAssembler(
                workFlowDao,
                demographicDao,
                measurementDao,
                providerDataDao,
                preventionDao,
                preventionExtDao,
                partialDateDao,
                growth0To36Forms,
                clinicalForms,
                clinicDao);
    }

    private FormPageRequest request(String view, int demoNo, int formId, Map<String, String> params, String programId) {
        return new FormPageRequest(user, view, demoNo, formId, false, "/carlos", Locale.ENGLISH, params, programId, "doctor");
    }

    @Test
    void shouldReturnEmpty_forUnownedView() {
        assertThat(assembler.resolve(request("formOther", 1001, 0, Map.of(), null))).isEmpty();
    }

    @Test
    void shouldPrefillNewRhFormAndMatchRequestedWorkflow() {
        Demographic demo = new Demographic();
        demo.setDemographicNo(1001);
        demo.setLastName("FAKE-Mother");
        demo.setFirstName("FAKE-First");
        demo.setHin("1234567890");
        demo.setVer("AB");
        demo.setYearOfBirth("1995");
        demo.setMonthOfBirth("04");
        demo.setDateOfBirth("12");
        when(demographicDao.getDemographicById(1001)).thenReturn(demo);

        Measurement abo = new Measurement();
        abo.setDataField("A");
        Measurement rht = new Measurement();
        rht.setDataField("N");
        when(measurementDao.findLatestByDemographicNoAndType(1001, "BLDT")).thenReturn(abo);
        when(measurementDao.findLatestByDemographicNoAndType(1001, "RHT")).thenReturn(rht);

        WorkFlow first = workflow(10, "1", "2027-06-10");
        WorkFlow second = workflow(20, "2", "2027-07-01");
        when(workFlowDao.findActiveByWorkflowTypeAndDemographicNo("RH", "1001")).thenReturn(List.of(first, second));

        RhImmuneGlobulinPageViewModel model = (RhImmuneGlobulinPageViewModel) assembler
                .resolve(request("formRhImmuneGlobulin", 1001, 0, Map.of("workflowId", "20"), null))
                .orElseThrow().pageModel();

        assertThat(model.hasWorkflow()).isTrue();
        assertThat(model.activeWorkflowId()).isEqualTo("20");
        assertThat(model.currentState()).isEqualTo("2");
        assertThat(model.currentStateName()).isEqualTo("Appt Booked");
        assertThat(model.values()).containsEntry("motherSurname", "FAKE-Mother")
                .containsEntry("motherABO", "A")
                .containsEntry("motherRHtype", "N");
        assertThat(model.settings().displayAddress()).isEqualTo("/carlos/form/RhInjectionDisplay");
        assertThat(model.settings().deleteAddress()).isEqualTo("/carlos/prevention/DeletePrevention");
        assertThat(model.settings().addInjectionAddress()).isEqualTo("form/addRhInjection");
        assertThat(model.settings().loadInjections()).isTrue();
    }

    @Test
    void shouldPreserveRequestedWorkflowId_whenNamedWorkflowIsInactive() {
        WorkFlow other = workflow(10, "1", "2027-06-10");
        when(workFlowDao.findActiveByWorkflowTypeAndDemographicNo("RH", "1001")).thenReturn(List.of(other));

        RhImmuneGlobulinPageViewModel model = (RhImmuneGlobulinPageViewModel) assembler
                .resolve(request("formRhImmuneGlobulin", 1001, 0, Map.of("workflowId", " 99 "), null))
                .orElseThrow().pageModel();

        assertThat(model.hasWorkflow()).isFalse();
        assertThat(model.activeWorkflowId()).isEmpty();
        assertThat(model.requestedWorkflowId()).isEqualTo("99");
        assertThat(model.settings().loadInjections()).isFalse();
    }

    @Test
    void shouldAssembleAddRhInjectionProviders() {
        ProviderData provider = new ProviderData();
        provider.set("000123");
        provider.setFirstName("FAKE");
        provider.setLastName("Clinician");
        when(providerDataDao.findAll(false)).thenReturn(List.of(provider));

        AddRhInjectionPageViewModel model = (AddRhInjectionPageViewModel) assembler
                .resolve(request("addRhInjection", 1001, 7, Map.of("workflowId", "20", "formId", "7"), null))
                .orElseThrow().pageModel();

        assertThat(model.demographicNo()).isEqualTo("1001");
        assertThat(model.workflowId()).isEqualTo("20");
        assertThat(model.formId()).isEqualTo("7");
        assertThat(model.selectedProviderNo()).isEqualTo("000123");
        assertThat(model.providers()).singleElement().satisfies(opt -> {
            assertThat(opt.providerNo()).isEqualTo("000123");
            assertThat(opt.lastName()).isEqualTo("Clinician");
        });
    }

    @Test
    void shouldFilterRhInjectionDisplayStrictlyToChartPatient() {
        PreventionExt matchOwn = ext(50, "workflowId", "20");
        PreventionExt matchForeign = ext(51, "workflowId", "20");
        when(preventionExtDao.findByKeyAndValue("workflowId", "20")).thenReturn(List.of(matchOwn, matchForeign));

        Prevention own = prevention(50, 1001, "000123", "2026-03-11", '0');
        Prevention foreign = prevention(51, 2002, "000123", "2026-03-11", '0');
        when(preventionDao.find(Integer.valueOf(50))).thenReturn(own);
        when(preventionDao.find(Integer.valueOf(51))).thenReturn(foreign);
        when(preventionExtDao.findByPreventionId(50)).thenReturn(List.of(
                ext(50, "lot", "FAKE-LOT"),
                ext(50, "product", "FAKE-PROD"),
                ext(50, "location", "FAKE-CLINIC"),
                ext(50, "dosage", "300"),
                ext(50, "reason", "Antepartum")));
        when(partialDateDao.getFormat(PartialDate.PREVENTION, 50, PartialDate.PREVENTION_PREVENTIONDATE)).thenReturn(null);

        ProviderData provider = new ProviderData();
        provider.set("000123");
        provider.setFirstName("FAKE");
        provider.setLastName("Clinician");
        when(providerDataDao.findByProviderNo("000123")).thenReturn(provider);

        RhInjectionDisplayViewModel model = (RhInjectionDisplayViewModel) assembler
                .resolve(request("RhInjectionDisplay", 1001, 0,
                        Map.of("id", "20", "date", "2026-06-10", "demographicNo", " 1001 "), null))
                .orElseThrow().pageModel();

        assertThat(model.unreadable()).isFalse();
        assertThat(model.injections()).singleElement().satisfies(item -> {
            assertThat(item.displayIndex()).isEqualTo(1);
            assertThat(item.preventionId()).isEqualTo("50");
            assertThat(item.weeks()).isEqualTo("27");
            assertThat(item.lot()).isEqualTo("FAKE-LOT");
            assertThat(item.providerName()).isEqualTo("FAKE Clinician");
        });

        RhInjectionDisplayViewModel spoofed = (RhInjectionDisplayViewModel) assembler
                .resolve(request("RhInjectionDisplay", 1001, 0,
                        Map.of("id", "20", "date", "2026-06-10", "demographicNo", "2002"), null))
                .orElseThrow().pageModel();
        assertThat(spoofed.injections()).extracting(RhInjectionDisplayViewModel.InjectionItem::preventionId)
                .containsExactly("50");
    }

    @Test
    void shouldMarkRhInjectionDisplayUnreadable_whenDaoFails() {
        when(preventionExtDao.findByKeyAndValue("workflowId", "20"))
                .thenThrow(new IllegalStateException("synthetic db error"));

        RhInjectionDisplayViewModel model = (RhInjectionDisplayViewModel) assembler
                .resolve(request("RhInjectionDisplay", 1001, 0,
                        Map.of("id", "20", "date", "2026-06-10", "demographicNo", "1001"), null))
                .orElseThrow().pageModel();

        assertThat(model.unreadable()).isTrue();
        assertThat(model.injections()).isEmpty();
    }

    @Test
    void shouldDelegateGrowth0To36AndGrowthChartToTheirServices() {
        Properties g036 = new Properties();
        g036.setProperty("patientSex", "F");
        g036.setProperty("dateOfBirth", "2025/01/01");
        g036.setProperty("comment_1", "FAKE note");
        when(growth0To36Forms.load(user, 1001, 5)).thenReturn(g036);

        GrowthFormPageViewModel m036 = (GrowthFormPageViewModel) assembler
                .resolve(request("formGrowth0_36", 1001, 5, Map.of("provNo", "000123"), null))
                .orElseThrow().pageModel();
        assertThat(m036.girl()).isTrue();
        assertThat(m036.rowBlocks()).hasSize(2);
        assertThat(m036.rowBlocks().getFirst().rows()).hasSize(10);
        assertThat(m036.rowBlocks().getFirst().rows().getFirst().comment()).isEqualTo("FAKE note");
        assertThat(m036.settings().calendarRows()).isEqualTo(20);

        Properties gc = new Properties();
        gc.setProperty("patientSex", "M");
        gc.setProperty("stature_8", "110");
        when(clinicalForms.load(user, ClinicalForms.forFormClass("GrowthChart").orElseThrow(), 1001, 6))
                .thenReturn(gc);

        GrowthFormPageViewModel mChart = (GrowthFormPageViewModel) assembler
                .resolve(request("formGrowthChart", 1001, 6, Map.of(), null))
                .orElseThrow().pageModel();
        assertThat(mChart.girl()).isFalse();
        assertThat(mChart.rowBlocks()).hasSize(6);
        assertThat(mChart.rowBlocks().get(1).rows().getFirst().length()).isEqualTo("110");
        assertThat(mChart.settings().calendarRows()).isEqualTo(42);
    }

    @Test
    void shouldSwapGrowthPrintRowsAndResolveKnownGraphicFiles() {
        GrowthFormPageViewModel model = (GrowthFormPageViewModel) assembler
                .resolve(request("formGrowth0_36Print", 1001, 5, Map.of(
                        "print", "2",
                        "__cfgfile", "growthGirlLength0_36Print",
                        "__cfgGraphicFile", "growthGirlLength0_36Graphic",
                        "submit", "print",
                        "date_1", "2025/01/01",
                        "date_11", "2026/01/01"), null))
                .orElseThrow().pageModel();

        assertThat(model.graphicFiles()).containsExactly("growthGirlLength0_36Graphic", "growthGirlLength0_36Graphic2");
        assertThat(model.printFields()).contains(
                new GrowthFormPageViewModel.PrintField("date_1", "2026/01/01"),
                new GrowthFormPageViewModel.PrintField("date_11", "2025/01/01"))
                .noneMatch(field -> "submit".equals(field.name()) || "__cfgGraphicFile".equals(field.name()));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "not-a-number"})
    void shouldDefaultProgramNoToZero_forDischargeSummary(String programId) {
        Properties props = new Properties();
        props.setProperty("clientName", "FAKE, Client");
        when(clinicalForms.loadDischargeSummaryCaisi(1001, 0, "000123", 0)).thenReturn(props);
        Clinic clinic = new Clinic();
        clinic.setClinicName("FAKE Clinic");
        clinic.setClinicPhone("604-555-0101");
        clinic.setClinicFax("604-555-0102");
        when(clinicDao.getClinic()).thenReturn(clinic);

        DischargeSummaryPageViewModel model = (DischargeSummaryPageViewModel) assembler
                .resolve(request("formDischargeSummary", 1001, 0, Map.of(), programId))
                .orElseThrow().pageModel();

        verify(clinicalForms).loadDischargeSummaryCaisi(1001, 0, "000123", 0);
        assertThat(model.clinicName()).isEqualTo("FAKE Clinic");
        assertThat(model.clinicPhone()).isEqualTo("604-555-0101");
        assertThat(model.clinicFax()).isEqualTo("604-555-0102");
        assertThat(model.link()).isEqualTo("formDischargeSummary.jsp");
    }

    private static WorkFlow workflow(int id, String state, String dueIso) {
        WorkFlow wf = new WorkFlow();
        wf.setId(id);
        wf.setWorkflowType("RH");
        wf.setCurrentState(state);
        wf.setCompletionDate(Date.from(LocalDate.parse(dueIso).atStartOfDay(ZoneId.systemDefault()).toInstant()));
        return wf;
    }

    private static PreventionExt ext(int preventionId, String key, String value) {
        PreventionExt ext = new PreventionExt();
        ext.setPreventionId(preventionId);
        ext.setKeyval(key);
        ext.setVal(value);
        return ext;
    }

    private static Prevention prevention(int id, int demoNo, String providerNo, String dateIso, char refused) {
        Prevention p = new Prevention();
        ReflectionTestUtils.setField(p, "id", id);
        p.setDemographicId(demoNo);
        p.setProviderNo(providerNo);
        p.setPreventionDate(Date.from(LocalDate.parse(dateIso).atStartOfDay(ZoneId.systemDefault()).toInstant()));
        if (refused == '1') {
            p.setRefused(true);
        }
        return p;
    }
}
