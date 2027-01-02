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
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements;

import io.github.carlos_emr.carlos.admin.service.ManagedFlowsheetLoader;
import io.github.carlos_emr.carlos.admin.web.ManageFlowsheetsController;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.FavoriteDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetDrugDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetDxDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetUserCreatedDao;
import io.github.carlos_emr.carlos.commn.dao.FlowsheetDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PrescriptionDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated;
import io.github.carlos_emr.carlos.commn.model.Flowsheet;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBean;
import io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementTypes;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctMeasurementsForm;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeLoader;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The flowsheet page and the Health Tracker of a patient whose clinic has one built-in flowsheet,
 * "builtin", and one provider with an own version of it, "fprv": which flowsheets the tracker's
 * switcher and the older chart offer, which right opens the data entry windows, and what an
 * administrator can switch.
 */
@DisplayName("Flowsheet pages with a provider's own version of a flowsheet")
@Tag("integration")
@Tag("measurement")
@Isolated
class FlowsheetPagesJspIntegrationTest {

    private static final String FLOWSHEET = "/WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheet.jsp";
    private static final String HEALTH_TRACKER = "/WEB-INF/jsp/encounter/oscarMeasurements/HealthTracker.jsp";
    private static final String ADD_MEASUREMENT = "/WEB-INF/jsp/encounter/oscarMeasurements/AddMeasurementData.jsp";
    private static final String MANAGE_FLOWSHEETS = "/WEB-INF/jsp/admin/manageFlowsheets.jsp";
    private static final String OLDER_CHART_LINKS = "/WEB-INF/jsp/casemgmt/navigation.jsp";
    private static final String PATIENT = "101";
    private static final String PROVIDER = "999998";

    @TempDir
    Path files;

    private final Set<String> switchedOff = new HashSet<>();
    private final FlowsheetDao settings = mock(FlowsheetDao.class);
    private final MeasurementDao measurements = mock(MeasurementDao.class);
    private final MeasurementTypeDao types = mock(MeasurementTypeDao.class);
    private final ValidationsDao validations = mock(ValidationsDao.class);
    private final MeasurementTypes registry = MeasurementTypes.getInstance();
    @SuppressWarnings("unchecked")
    private final AtomicReference<Object> catalog = (AtomicReference<Object>) ReflectionTestUtils.getField(registry, "catalog");
    private final Object previousCatalog = catalog.get();
    private final Object previousRetry = ReflectionTestUtils.getField(registry, "retryAfterNanos");
    /** Flowsheets whose own right lets the role read only. */
    private final Set<String> readOnly = new HashSet<>();
    private final FlowSheetUserCreated ownVersion = new FlowSheetUserCreated();
    private final CaseManagementManager chartRights = mock(CaseManagementManager.class);
    private DemographicManager patients;
    private MeasurementTemplateFlowSheetConfig previousConfiguration;
    private JspRenderServer server;

    @BeforeEach
    void startClinic() throws Exception {
        catalog.set(null);
        ReflectionTestUtils.setField(registry, "retryAfterNanos", null);
        ReflectionTestUtils.setField(ownVersion, "id", 1);
        ownVersion.setName("fprv");
        ownVersion.setDisplayName("FAKE own version");
        ownVersion.setScope(FlowSheetUserCreated.SCOPE_PROVIDER);
        ownVersion.setScopeProviderNo(PROVIDER);
        ownVersion.setTemplate("builtin");
        ownVersion.setDxcodeTriggers("icd9:250");
        ownVersion.setXmlContent("<flowsheet name=\"stored\" display_name=\"FAKE own version\"/>");
        FlowSheetUserCreatedDao custom = mock(FlowSheetUserCreatedDao.class);
        when(custom.getAllUserCreatedFlowSheets()).thenReturn(List.of(ownVersion));
        when(custom.findByProviderScope(anyString(), eq(PROVIDER))).thenAnswer(call ->
                call.getArgument(0).equals(ownVersion.getTemplate()) ? ownVersion : null);
        when(custom.findByProviderScopeName("fprv", PROVIDER)).thenReturn(ownVersion);
        when(settings.findByName(anyString())).thenAnswer(call -> {
            Flowsheet setting = new Flowsheet();
            setting.setName(call.getArgument(0));
            setting.setExternal(true);
            setting.setEnabled(!switchedOff.contains(call.<String>getArgument(0)));
            return setting;
        });

        when(settings.findDisabledNames(any())).thenCallRealMethod();
        when(settings.findAll()).thenAnswer(call -> List.of(
                settings.findByName("builtin"), settings.findByName("tracker"), settings.findByName("fprv")));

        var constructor = MeasurementTemplateFlowSheetConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        MeasurementTemplateFlowSheetConfig configuration = constructor.newInstance();
        var importService = mock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeImportService.class);
        when(importService.importMeasurementsIsolatingFailures(org.mockito.ArgumentMatchers.anyList(), any(Boolean.class)))
                .thenReturn(new io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeImportService.BatchImportResult(List.of(), false));
        configuration.setFlowsheetDao(settings);
        configuration.setFlowSheetUserCreatedDao(custom);
        configuration.setMeasurementTypeImportService(importService);
        configuration.setFlowsheetConfigPersistenceService(
                new io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.FlowsheetConfigPersistenceService(settings, importService));
        configuration.setFlowSheets(List.of(Files.writeString(files.resolve("builtin.xml"),
                "<flowsheet name='builtin' display_name='Built-in sheet' dxcode_triggers='icd9:250'/>").toFile(),
                Files.writeString(files.resolve("tracker.xml"), "<flowsheet name='tracker' display_name='Health Tracker'/>").toFile()));
        previousConfiguration = MeasurementTemplateFlowSheetConfig.INSTANCE.get();
        MeasurementTemplateFlowSheetConfig.INSTANCE.set(configuration);
        DxresearchDAO problems = mock(DxresearchDAO.class);
        when(problems.findResearchAndCodingSystemByDemographicAndCondingSystem("icd9", PATIENT)).thenReturn(
                List.<Object[]>of(new Object[] {"2026-01-02", "2026-01-02", "FAKE diabetes", "250", 1, "A", PROVIDER}));
        patients = mock(DemographicManager.class);
        Demographic patient = new Demographic();
        patient.setFirstName("FAKE");
        patient.setLastName("FAKE-Patient");
        when(patients.getDemographic(any(), eq(PATIENT))).thenReturn(patient);

        server = JspRenderServer.builder(files)
                .jsp(FLOWSHEET, HEALTH_TRACKER, ADD_MEASUREMENT, MANAGE_FLOWSHEETS, OLDER_CHART_LINKS)
                .controller(ManageFlowsheetsController.class,
                        () -> new ManageFlowsheetsController(new ManagedFlowsheetLoader(), rights()))
                // dxResearchBeanHandler fetches DxresearchDAO and PartialDateDao per init call.
                .isolateClass(dxResearchBean.class).isolateClass(dxResearchBeanHandler.class)
                .bean(PartialDateDao.class, mock(PartialDateDao.class))
                .bean(SecurityInfoManager.class, rights())
                .bean(SecObjPrivilegeDao.class, storedRights())
                .bean(FlowSheetUserCreatedDao.class, custom)
                .bean(FlowsheetDao.class, settings)
                .bean(FlowSheetCustomizationDao.class, mock(FlowSheetCustomizationDao.class))
                .bean(FlowSheetDrugDao.class, mock(FlowSheetDrugDao.class))
                .bean(FlowSheetDxDao.class, mock(FlowSheetDxDao.class))
                .bean(DxresearchDAO.class, problems)
                .bean(DemographicDao.class, mock(DemographicDao.class))
                .bean(DemographicCustDao.class, mock(DemographicCustDao.class))
                .bean(DemographicManager.class, patients)
                .bean(CaseManagementManager.class, chartRights)
                .bean(MeasurementGroupStyleDao.class, mock(MeasurementGroupStyleDao.class))
                .bean(AllergyDao.class, mock(AllergyDao.class))
                .bean(DrugDao.class, mock(DrugDao.class))
                .bean(FavoriteDao.class, mock(FavoriteDao.class))
                .bean(PrescriptionDao.class, mock(PrescriptionDao.class))
                .bean(OscarLogDao.class, mock(OscarLogDao.class))
                .bean(MeasurementTypeDao.class, types)
                .bean(MeasurementDao.class, measurements)
                .bean(MeasurementsExtDao.class, mock(MeasurementsExtDao.class))
                .bean(ProviderDao.class, mock(ProviderDao.class))
                .bean(ProviderDataDao.class, mock(ProviderDataDao.class))
                .bean(ValidationsDao.class, validations)
                .bean(MeasurementTypeLoader.class, new MeasurementTypeLoader(types, validations))
                .start();
    }

    @AfterEach
    void stopClinic() throws Exception {
        catalog.set(previousCatalog);
        ReflectionTestUtils.setField(registry, "retryAfterNanos", previousRetry);
        MeasurementTemplateFlowSheetConfig.INSTANCE.set(previousConfiguration);
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldRejectMalformedVisit_whenOpeningTracker() {
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        request.setParameter("demographic_no", PATIENT);
        request.setParameter("template", "tracker");
        request.setParameter("appointmentNo", "abc");
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn(PROVIDER);

        var assembler = new io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosHealthTrackerViewModelAssembler(
                rights(), types, validations, mock(DemographicManager.class),
                new io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler(types, validations));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> assembler.assemble(request, user, null, null, java.util.Map.of()))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                .extracting(e -> ((org.springframework.web.server.ResponseStatusException) e).getStatusCode().value())
                .isEqualTo(400);
    }

    @Test
    void shouldKeepVisitInFormAndLinks_whenTrackerOpenedFromChart() throws Exception {
        Files.writeString(files.resolve("tracker.xml"), """
                <flowsheet name="tracker" display_name="Health Tracker">
                  <item measurement_type="WT" display_name="Weight" value_name="Weight"/>
                </flowsheet>""");
        MeasurementTemplateFlowSheetConfig.getInstance().reloadFlowsheets();
        var page = server.request(HEALTH_TRACKER).parameter("demographic_no", PATIENT)
                .parameter("template", "tracker").parameter("appointmentNo", "501")
                .render(request -> {
                    logIn(request);
                    request.setAttribute("page", assembleTracker(request));
                }).assertOk().document();

        assertThat(page.expectFirst("#trackerForm input[name=appointmentNo]").val()).isEqualTo("501");
        assertThat(page.select("#tracker-bar a[href*=ViewHealthTracker]").eachAttr("href"))
                .isNotEmpty().allSatisfy(link -> assertThat(link).contains("&appointmentNo=501&"));
        assertThat(page.expectFirst("a[href*=ViewTemplateFlowSheetPrint]").attr("href")).contains("&appointmentNo=501");
        assertThat(page.expectFirst("a[href*=ViewEditFlowsheet]").attr("href")).contains("&appointmentNo=501");
    }

    @Test
    void shouldShowWeightHistoryAndDisableEntry_whenMeasurementTypeLookupTimesOut() throws Exception {
        Files.writeString(files.resolve("tracker.xml"), """
                <flowsheet name="tracker" display_name="Health Tracker">
                  <item measurement_type="WT" display_name="Weight" value_name="Weight"/>
                </flowsheet>""");
        MeasurementTemplateFlowSheetConfig.getInstance().reloadFlowsheets();
        Measurement weight = new Measurement();
        ReflectionTestUtils.setField(weight, "id", 1);
        weight.setType("WT");
        weight.setDemographicId(Integer.valueOf(PATIENT));
        weight.setProviderNo(PROVIDER);
        weight.setDataField("72.5");
        weight.setMeasuringInstruction("kg");
        weight.setDateObserved(java.sql.Date.valueOf("2026-01-05"));
        when(measurements.findByType(Integer.valueOf(PATIENT), "WT")).thenReturn(List.of(weight));
        var timeout = new QueryTimeoutException("FAKE measurement type lookup timed out");
        when(types.findAll()).thenThrow(timeout);
        when(types.findByType("WT")).thenThrow(timeout);

        var page = open(HEALTH_TRACKER, "tracker").document();

        assertThat(page.select("#wrap-WT .history-value .value").eachText()).containsExactly("72.5");
        assertThat(page.select("#wrap-WT .alert-warning").text()).isNotBlank();
        assertThat(page.select("#wrap-WT input")).isEmpty();
    }

    @Test
    void shouldKeepAddAllRowsAndCalendarAligned_whenOneLookupFailsAndAnotherTypeIsMissing() throws Exception {
        var timeout = new QueryTimeoutException("FAKE timeout");
        var weight = type(2, "WT");
        var height = type(3, "HT");
        var bmi = type(4, "BMI");
        when(types.findAll()).thenReturn(List.of(type(1, "BP"), weight, height, bmi)).thenThrow(timeout);
        registry.reInit();
        registry.reInit(); // The stale BP definition cannot be used for entry.
        when(types.findByType("BP")).thenThrow(timeout);
        when(types.findByType("WT")).thenReturn(List.of(weight));
        when(types.findByType("HT")).thenReturn(List.of(height));
        when(types.findByType("BMI")).thenReturn(List.of(bmi));
        EctMeasurementsForm submitted = new EctMeasurementsForm();
        submitted.setValue("inputValue-0", "120/80");
        submitted.setValue("inputValue-1", "72.5");
        submitted.setValue("inputValue-3", "180");
        submitted.setValue("date-3", "2026-01-02 10:30");
        submitted.setValue("comments-3", "FAKE height comment");

        var rendered = popup("BP", "WT", "GONE", "HT", "BMI").render(request -> {
            request.setAttribute("actionErrors", List.of("FAKE error"));
            request.setAttribute("EctMeasurementsForm", submitted);
            logIn(request);
            request.setAttribute("page", assembleAddMeasurement(request));
        }).assertOk();

        var page = rendered.document();
        assertThat(page.select("[role=alert] strong").eachText()).containsExactly("BP");
        assertThat(page.select(".action-errors li").text()).isEqualTo("FAKE error");
        assertThat(page.select("#errorList")).hasSize(1);
        assertThat(page.select("input[name=numType]").val()).isEqualTo("3");
        assertThat(page.select("input[name=measurement]").eachAttr("value")).containsExactly("WT", "HT", "BMI");
        assertThat(page.select("input[name^=inputType-]").eachAttr("name")).containsExactly("inputType-0", "inputType-1", "inputType-2");
        assertThat(page.select("input[name^=inputMInstrc-]").eachAttr("value")).containsExactly("WT units", "HT units", "BMI units");
        assertThat(page.select("#inputValue-0").val()).isEqualTo("72.5");
        assertThat(page.select("#inputValue-1").val()).isEqualTo("180");
        assertThat(page.select("#prevDate1").val()).isEqualTo("2026-01-02 10:30");
        assertThat(page.select("textarea[name=comments-1]").val()).isEqualTo("FAKE height comment");
        assertThat(page.select("#prevDate3[data-on-change=addMeasurement.masterDateFill]")).hasSize(1);
        assertThat(page.expectFirst("body").attr("data-settings")).contains("\"calendarCount\":4");
        assertThat(rendered.body()).doesNotContain("prevDate4");
        assertThat(page.select("#measurementForm #saveMeasurement")).hasSize(1);
        assertThat(page.select("#measurementForm").attr("data-on-submit")).isEqualTo("addMeasurement.submit");
        assertThat(page.select("input[name=carlosFormSubmission]").val()).isNotBlank();
    }

    @Test
    void shouldOfferNoSaveOrCalendar_whenNoEntryRuleCanBeLoaded() throws Exception {
        var weight = type(1, "WT");
        weight.setValidation("15");
        when(types.findAll()).thenReturn(List.of(weight));
        when(validations.find(15)).thenThrow(new QueryTimeoutException("FAKE validation timeout"));

        var page = popup("WT", "GONE").render(request -> {
            logIn(request);
            request.setAttribute("page", assembleAddMeasurement(request));
        }).assertOk().document();

        assertThat(page.select("[role=alert]").text()).contains("WT", "temporarily unavailable");
        assertThat(page.select("#measurementForm, #saveMeasurement, #deleteButton, input[id^=prevDate]")).isEmpty();

        var missing = popup("GONE").render(request -> {
            logIn(request);
            request.setAttribute("page", assembleAddMeasurement(request));
        }).assertOk().document();
        assertThat(missing.select("[role=alert]").text()).isNotBlank();
        assertThat(missing.select("#measurementForm")).isEmpty();
    }

    @Test
    void shouldShowSavedReadingAndDelete_whenAnAutomaticLabHasNoProviderRow() throws Exception {
        when(types.findAll()).thenReturn(List.of(type(1, "WT")));
        var reading = new Measurement();
        reading.setType("WT");
        reading.setProviderNo("0");
        reading.setDemographicId(Integer.valueOf(PATIENT));
        reading.setDataField("72.5");
        reading.setComments("FAKE lab result");
        when(measurements.find(Integer.valueOf(17))).thenReturn(reading);

        var page = popup("WT").parameter("id", "17").render(request -> {
            logIn(request);
            request.setAttribute("page", assembleAddMeasurement(request));
        }).assertOk().document();
        assertThat(page.select("#inputValue-0").val()).isEqualTo("72.5");
        assertThat(page.select("textarea[name=comments-0]").val()).isEqualTo("FAKE lab result");
        assertThat(page.select("input[name=deleteCheckbox]").val()).isEqualTo("17");
        assertThat(page.select("#deleteButton")).hasSize(1);
        assertThat(page.select("#saveMeasurement")).isEmpty();
    }

    @Test
    void shouldKeepSavedReadingAndDelete_whenEntryLookupTimesOut() throws Exception {
        var timeout = new QueryTimeoutException("FAKE timeout");
        when(types.findAll()).thenThrow(timeout);
        when(types.findByType("WT")).thenThrow(timeout);
        Measurement reading = new Measurement();
        ReflectionTestUtils.setField(reading, "id", 17);
        reading.setType("WT");
        reading.setDemographicId(Integer.valueOf(PATIENT));
        reading.setDataField("72.5");
        reading.setComments("FAKE saved comment");
        reading.setProviderNo("0"); // Automatic lab readings need no matching provider row.
        when(measurements.find(Integer.valueOf(17))).thenReturn(reading);

        var page = popup("WT").parameter("id", "17").render(request -> {
            logIn(request);
            request.setAttribute("page", assembleAddMeasurement(request));
        }).assertOk().document();

        assertThat(page.select("#measurementForm").text()).contains("72.5", "FAKE saved comment");
        assertThat(page.select("#measurementForm").attr("action")).endsWith("/DeleteData");
        assertThat(page.select("#measurementForm[data-on-submit]")).isEmpty();
        assertThat(page.select("input[name=deleteCheckbox]").val()).isEqualTo("17");
        assertThat(page.select("input[name=demographicNo]").val()).isEqualTo(PATIENT);
        assertThat(page.select("#deleteButton")).hasSize(1);
        assertThat(page.select("#saveMeasurement, input[name^=inputValue-]")).isEmpty();

        reading.setDemographicId(102);
        var mismatch = popup("WT").parameter("id", "17").render(request -> {
            logIn(request);
            request.setAttribute("page", assembleAddMeasurement(request));
        }).assertOk().document();
        assertThat(mismatch.select("#measurementForm")).isEmpty();
        assertThat(mismatch.text()).doesNotContain("72.5", "FAKE saved comment");
    }

    private MeasurementType type(int id, String code) {
        MeasurementType type = new MeasurementType();
        ReflectionTestUtils.setField(type, "id", id);
        type.setType(code);
        type.setTypeDisplayName(code);
        type.setMeasuringInstruction(code + " units");
        return type;
    }

    private JspRenderServer.Request popup(String... codes) {
        MeasurementTemplateFlowSheetConfig.getInstance().reloadFlowsheets();
        var popup = server.request(ADD_MEASUREMENT).parameter("demographic_no", PATIENT).parameter("template", "tracker");
        for (String code : codes) {
            popup.parameter("measurement", code);
        }
        return popup;
    }

    @Test
    void shouldKeepDataEntryClosed_whenTheOpenedFlowsheetIsReadOnly() throws Exception {
        var writable = open(FLOWSHEET, "builtin").document();
        assertThat(writable.title()).startsWith("FAKE own version");
        assertThat(writable.expectFirst("[data-start=templateFlowsheet]").attr("data-settings"))
                .contains("\"canWriteFlowsheet\":true");

        readOnly.add("builtin");
        var locked = open(FLOWSHEET, "builtin").document();
        assertThat(locked.title()).startsWith("FAKE own version");
        assertThat(locked.expectFirst("[data-start=templateFlowsheet]").attr("data-settings"))
                .contains("\"canWriteFlowsheet\":false");
    }

    @Test
    void shouldOfferOwnVersion_whenTheFlowsheetItReplacesIsNotOffered() throws Exception {
        assertThat(flowsheetsOffered()).as("the built-in entry opens it").containsExactly("Built-in sheet");

        switchedOff.add("builtin");
        assertThat(flowsheetsOffered()).containsExactly("FAKE own version");
    }

    @Test
    void shouldOpenTheBuiltInFlowsheet_whenOnlyTheOwnVersionIsSwitchedOff() throws Exception {
        when(chartRights.hasAccessRight(eq("measurements"), anyString(), anyString(), anyString(), anyString())).thenReturn(true);
        switchedOff.add("fprv");

        assertThat(flowsheetsOffered()).containsExactly("Built-in sheet");
        assertThat(linkedInTheOlderChart()).containsExactly("Built-in sheet");
        assertThat(flowsheetPage("builtin")).contains("<title>Built-in sheet").doesNotContain("FAKE own version");
    }

    @Test
    void shouldShowCustomAndKeepToggleState_whenUploadedXmlReplacesATrackedSystemSheet() throws Exception {
        switchedOff.add("builtin");
        Flowsheet toggle = settings.findByName("builtin");
        ReflectionTestUtils.setField(toggle, "id", 8);
        Flowsheet upload = new Flowsheet();
        ReflectionTestUtils.setField(upload, "id", 9);
        upload.setName("builtin");
        upload.setEnabled(true);
        upload.setExternal(false);
        upload.setContent("<flowsheet name='builtin' display_name='FAKE upload'/>");
        doReturn(List.of(toggle, upload)).when(settings).findAll();
        when(settings.findSettingIds(any())).thenReturn(java.util.Map.of("builtin", 8));
        MeasurementTemplateFlowSheetConfig.getInstance().reloadFlowsheets();

        Elements row = rowOfTheAdministration("FAKE upload");

        assertThat(row).hasSize(1);
        assertThat(row.select("button[formaction=/carlos/admin/ManageFlowsheetsEnable]").eachAttr("value")).containsExactly("builtin");
        assertThat(row.select("td").eachText()).contains("Custom").doesNotContain("System");
    }

    @Test
    void shouldLetAnAdministratorSwitchOwnVersionBackOn_whenItWasSwitchedOff() throws Exception {
        switchedOff.add("fprv");
        MeasurementTemplateFlowSheetConfig.getInstance().reloadFlowsheets();

        Elements row = rowOfTheAdministration("FAKE own version");

        assertThat(row).hasSize(1);
        assertThat(row.select("button[formaction=/carlos/admin/ManageFlowsheetsEnable]").eachAttr("value")).containsExactly("fprv");
        assertThat(row.select("a[href*=ViewEditFlowsheet]")).as("the clinic's editor cannot open it").isEmpty();
    }

    @Test
    void shouldLinkOwnFlowsheetInTheOlderChart_whenItReplacesNoneThatIsLinked() throws Exception {
        when(chartRights.hasAccessRight(eq("measurements"), anyString(), anyString(), anyString(), anyString())).thenReturn(true);
        assertThat(linkedInTheOlderChart()).as("the built-in entry opens it").containsExactly("Built-in sheet");

        ownVersion.setTemplate(null);
        assertThat(linkedInTheOlderChart()).containsExactly("Built-in sheet", "FAKE own version");
        ownVersion.setDxcodeTriggers("icd9:401");
        assertThat(linkedInTheOlderChart()).as("made for another diagnosis").containsExactly("Built-in sheet");
    }

    private List<String> linkedInTheOlderChart() throws Exception {
        MeasurementTemplateFlowSheetConfig.getInstance().reloadFlowsheets();
        return open(OLDER_CHART_LINKS, "").document().select("a[data-url*=ViewTemplateFlowSheet]").eachText();
    }

    private String flowsheetPage(String template) throws Exception {
        return open(FLOWSHEET, template).body();
    }

    private List<String> flowsheetsOffered() throws Exception {
        MeasurementTemplateFlowSheetConfig.getInstance().reloadFlowsheets();
        return open(HEALTH_TRACKER, "tracker").document().select("#tracker-bar a[href*=template]:not([href$=tracker])").eachText();
    }

    private void logIn(HttpServletRequest request) {
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn(PROVIDER);
        request.getSession().setAttribute("user", PROVIDER);
        request.getSession().setAttribute("userrole", "doctor");
        request.setAttribute("flowsheetWriteAccess", true);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
    }

    private Elements rowOfTheAdministration(String name) throws Exception {
        return server.open("/admin/ManageFlowsheets").render(this::logIn).assertOk().document()
                .select("tbody tr:contains(" + name + ")");
    }

    private JspRenderServer.RenderedPage open(String page, String template) throws Exception {
        return server.request(page).parameter("demographic_no", PATIENT).parameter("template", template)
                .render(request -> {
                    logIn(request);
                    if (HEALTH_TRACKER.equals(page)) {
                        request.setAttribute("page", assembleTracker(request));
                    } else if (FLOWSHEET.equals(page)) {
                        request.setAttribute("page", assembleFlowsheet(request));
                    } else if (OLDER_CHART_LINKS.equals(page)) {
                        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
                        io.github.carlos_emr.carlos.casemgmt.web.ClassicChartViewModelAssembler assembler =
                                new io.github.carlos_emr.carlos.casemgmt.web.ClassicChartViewModelAssembler(
                                        rights(),
                                        mock(io.github.carlos_emr.carlos.managers.SelectedRoleAccess.class),
                                        io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                                                io.github.carlos_emr.carlos.managers.DemographicManager.class),
                                        chartRights,
                                        io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                                                io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao.class),
                                        mock(io.github.carlos_emr.carlos.prevention.PreventionDS.class));
                        io.github.carlos_emr.carlos.casemgmt.web.ClassicChartViewModel.NavigationData nav =
                                assembler.buildNavigation(request, request.getSession(), user, PATIENT, "0", null);
                        io.github.carlos_emr.carlos.casemgmt.web.ClassicChartViewModel.ClientHistoryData history =
                                new io.github.carlos_emr.carlos.casemgmt.web.ClassicChartViewModel.ClientHistoryData(
                                        "", "", "", "", "", "", "", "", "", "", "");
                        request.setAttribute("page", new io.github.carlos_emr.carlos.casemgmt.web.ClassicChartViewModel(
                                JspRenderServer.CONTEXT_PATH, PATIENT, PROVIDER, null, null, "Current Issues",
                                List.of(), "", "", "", "", "", false, true, true, true, false, false,
                                true, true, true, true, true, false, "summary", "", "", true, false,
                                List.of(), List.of(), List.of(), history, List.of(), List.of(), List.of(),
                                List.of(), List.of(), List.of(), List.of(), nav));
                    }
                }).assertOk();
    }

    private io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosHealthTrackerViewModel assembleTracker(
            HttpServletRequest request) {
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        String temp = request.getParameter("template");
        if (temp == null || temp.isBlank()) {
            temp = "tracker";
        }
        String providerNo = user.getLoggedInProviderNo();
        int patient = Integer.parseInt(request.getParameter("demographic_no"));
        var customizations = io.github.carlos_emr.carlos.utility.SpringUtils.getBean(FlowSheetCustomizationDao.class)
                .getFlowSheetCustomizations(temp, providerNo, patient);
        var templateConfig = MeasurementTemplateFlowSheetConfig.getInstance();
        var mFlowsheet = templateConfig.getFlowSheet(
                temp, providerNo, patient, customizations == null ? List.of() : customizations);
        java.util.Map<String, MeasurementFlowSheet> systemFlowsheets = new java.util.LinkedHashMap<>();
        var displayNames = templateConfig.getFlowsheetDisplayNames();
        if (displayNames != null) {
            for (String name : displayNames.keySet()) {
                MeasurementFlowSheet candidate = templateConfig.getFlowSheet(name);
                if (candidate != null) {
                    systemFlowsheets.put(name, candidate);
                }
            }
        }
        return new io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosHealthTrackerViewModelAssembler(
                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(SecurityInfoManager.class),
                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(MeasurementTypeDao.class),
                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(ValidationsDao.class),
                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(DemographicManager.class),
                new io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler(
                        io.github.carlos_emr.carlos.utility.SpringUtils.getBean(MeasurementTypeDao.class),
                        io.github.carlos_emr.carlos.utility.SpringUtils.getBean(ValidationsDao.class)))
                .assemble(request, user, mFlowsheet, templateConfig, systemFlowsheets);
    }

    private io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosTemplateFlowsheetViewModel assembleFlowsheet(
            HttpServletRequest request) {
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        String temp = request.getParameter("template");
        String providerNo = user.getLoggedInProviderNo();
        int patient = Integer.parseInt(request.getParameter("demographic_no"));
        var customizations = io.github.carlos_emr.carlos.utility.SpringUtils.getBean(FlowSheetCustomizationDao.class)
                .getFlowSheetCustomizations(temp, providerNo, patient);
        var mFlowsheet = MeasurementTemplateFlowSheetConfig.getInstance().getFlowSheet(
                temp, providerNo, patient, customizations == null ? List.of() : customizations);
        return new io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosTemplateFlowsheetViewModelAssembler(
                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(SecurityInfoManager.class),
                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(FlowSheetDrugDao.class),
                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(FlowSheetDxDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.DrugReasonDao.class),
                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(DrugDao.class),
                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(DemographicManager.class),
                new io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler(
                        io.github.carlos_emr.carlos.utility.SpringUtils.getBean(MeasurementTypeDao.class),
                        io.github.carlos_emr.carlos.utility.SpringUtils.getBean(ValidationsDao.class)))
                .assemble(request, user, mFlowsheet);
    }

    private io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosAddMeasurementDataViewModel assembleAddMeasurement(
            HttpServletRequest request) {
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        String templateName = request.getParameter("template");
        MeasurementFlowSheet mFlowsheet = null;
        if (templateName != null && !templateName.isBlank()) {
            mFlowsheet = MeasurementTemplateFlowSheetConfig.getInstance()
                    .getFlowSheet(templateName, user.getLoggedInProviderNo(), Integer.parseInt(PATIENT));
        }
        return new io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil
                .CarlosAddMeasurementDataViewModelAssembler(patients,
                        new io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler(
                                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(MeasurementTypeDao.class),
                                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(ValidationsDao.class)))
                .assemble(request, user, request.getLocale(), mFlowsheet);
    }

    private SecurityInfoManager rights() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        Secuserrole role = new Secuserrole();
        role.setRoleName("doctor");
        when(security.getRoles(any())).thenReturn(List.of(role));
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenAnswer(call ->
                SecurityInfoManager.READ.equals(call.getArgument(2))
                        || !readOnly.contains(call.<String>getArgument(1).replace("_flowsheet.", "")));
        return security;
    }

    /** The role holds flowsheets in full; one flowsheet has rights of its own only while it is read-only. */
    private SecObjPrivilegeDao storedRights() {
        SecObjPrivilegeDao stored = mock(SecObjPrivilegeDao.class);
        when(stored.findByObjectNames(any())).thenAnswer(call -> {
            List<SecObjPrivilege> rights = new ArrayList<>();
            for (String object : call.<Collection<String>>getArgument(0)) {
                boolean restricted = readOnly.contains(object.replace("_flowsheet.", ""));
                if ("_flowsheet".equals(object) || restricted) {
                    SecObjPrivilege right = new SecObjPrivilege();
                    right.setId(new SecObjPrivilegePrimaryKey("doctor", object));
                    right.setPrivilege(restricted ? "r" : "x");
                    right.setPriority(0);
                    rights.add(right);
                }
            }
            return rights;
        });
        return stored;
    }
}
