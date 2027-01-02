/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.PlatformTransactionManager;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementCSSLocationDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroup;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The form and its save take the patient from the request, never from the chart that the session still holds. */
@Tag("unit")
@Tag("measurement")
class MeasurementEntryRequestIsolationUnitTest extends CarlosUnitTestBase {

    private static final String FORM = "/encounter/oscarMeasurements/SetupMeasurements";
    private static final String SAVE = "/encounter/Measurements";

    private final EctSessionBean openChart = new EctSessionBean();
    private SecurityInfoManager rights;
    private MeasurementDao measurements;
    private MeasurementTypeDao types;
    private MeasurementGroupDao groupDao;
    private MeasurementGroupStyleDao styleDao;
    private MeasurementCSSLocationDao cssDao;
    private MeasurementManager measurementManager;
    private CaseManagementManager notes;
    private PageServletFixture pages;
    private MockHttpSession session;

    @BeforeEach
    void setUp() {
        rights = createAndRegisterMock(SecurityInfoManager.class);
        measurements = createAndRegisterMock(MeasurementDao.class);
        types = createAndRegisterMock(MeasurementTypeDao.class);
        groupDao = createAndRegisterMock(MeasurementGroupDao.class);
        styleDao = createAndRegisterMock(MeasurementGroupStyleDao.class);
        cssDao = createAndRegisterMock(MeasurementCSSLocationDao.class);
        measurementManager = createAndRegisterMock(MeasurementManager.class);
        createAndRegisterMock(DemographicCustDao.class);
        createAndRegisterMock(DemographicManager.class);
        notes = createAndRegisterMock(CaseManagementManager.class);
        var transactions = new RecordingTransactionManager();
        registerMock(PlatformTransactionManager.class, transactions);
        registerMock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementEntryPersister.class,
                new io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementEntryPersister(
                        transactions, measurements, notes));
        when(rights.hasPrivilege(any(), eq("_measurement"), eq("w"), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_measurement"), anyString(), anyString())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        pages = PageServletFixture.withRegisteredMocks(MeasurementEntryController.class);

        openChart.demographicNo = "202";
        session = (MockHttpSession) pages.signedIn("GET", FORM).getSession();
        session.setAttribute("EctSessionBean", openChart);
        session.setAttribute("eChartID", "202");
    }

    @AfterEach
    void tearDown() {
        pages.close();
        assertThat(session.getAttribute("EctSessionBean")).isSameAs(openChart);
        assertThat(openChart.demographicNo).isEqualTo("202");
        assertThat(session.getAttribute("eChartID")).isEqualTo("202");
    }

    @Test
    void shouldShowTheFormOfEachPatient_inOneSession() throws Exception {
        MeasurementGroup member = new MeasurementGroup();
        member.setName("Vitals");
        member.setTypeDisplayName("Weight");
        MeasurementType weightType = new MeasurementType();
        weightType.setType("WT");
        weightType.setTypeDisplayName("Weight");
        weightType.setTypeDescription("Weight");
        weightType.setMeasuringInstruction("kg");
        weightType.setValidation("5");
        when(styleDao.findByGroupName("Vitals")).thenReturn(List.of());
        when(groupDao.findByName("Vitals")).thenReturn(List.of(member));
        when(types.findByTypeDisplayName("Weight")).thenReturn(List.of(weightType));
        when(measurementManager.getDShtml("Vitals")).thenReturn("");
        List<Integer> lookedUp = new ArrayList<>();
        when(measurements.findLastEntered(anyInt(), eq("WT"))).thenAnswer(call -> {
            lookedUp.add(call.getArgument(0));
            return null;
        });

        for (String patient : List.of("101", "202", "101")) {
            MockHttpServletRequest request = request("GET", FORM, Map.of("demographic_no", patient));

            assertThat(pages.send(request).getForwardedUrl())
                    .isEqualTo("/WEB-INF/jsp/encounter/oscarMeasurements/Measurements.jsp");

            CarlosMeasurementEntryViewModel page = (CarlosMeasurementEntryViewModel) request.getAttribute("page");
            assertThat(page).isNotNull();
            assertThat(page.demo()).isEqualTo(patient);
            assertThat(page.groupName()).isEqualTo("Vitals");
            assertThat(page.rows()).hasSize(1);
            assertThat(page.rows().getFirst().type()).isEqualTo("WT");
        }
        assertThat(lookedUp).containsExactly(101, 202, 101);
        verify(rights, times(2)).hasPrivilege(any(), eq("_measurement"), eq("r"), eq("101"));
        verify(rights).hasPrivilege(any(), eq("_measurement"), eq("r"), eq("202"));
        verifyNoInteractions(cssDao);
    }

    @Test
    void shouldStoreTheReadingOfEachPatient_inOneSession() throws Exception {
        for (String patient : List.of("000101", "202", "101")) {
            MockHttpServletResponse response = pages.send(request("POST", SAVE, Map.of("demographic_no", patient)));

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentAsString())
                    .contains("\"demographicNo\":\"" + Integer.parseInt(patient) + "\"");
        }
        ArgumentCaptor<Measurement> stored = ArgumentCaptor.forClass(Measurement.class);
        verify(measurements, times(3)).persist(stored.capture());
        assertThat(stored.getAllValues()).extracting(Measurement::getDemographicId).containsExactly(101, 202, 101);
        verify(rights, times(2)).hasPrivilege(any(), eq("_measurement"), eq("w"), eq("101"));
        verify(rights).hasPrivilege(any(), eq("_measurement"), eq("w"), eq("202"));
    }

    @ParameterizedTest
    @CsvSource({"GET," + FORM, "POST," + SAVE})
    void shouldAnswer400_whenTheRequestDoesNotNameOnePatient(String method, String address) throws Exception {
        for (Map<String, String> patient : List.of(Map.<String, String>of(), Map.of("demographicNo", ""),
                Map.of("demographicNo", "2147483648"), Map.of("demographicNo", "101", "demographic_no", "202"))) {
            assertThat(pages.send(request(method, address, patient)).getStatus()).as("%s", patient).isEqualTo(400);
        }
        MockHttpServletRequest twice = request(method, address, Map.of());
        twice.setParameter("demographicNo", "101", "202");
        assertThat(pages.send(twice).getStatus()).isEqualTo(400);
        verifyNoInteractions(types, measurements, notes);
    }

    @ParameterizedTest
    @CsvSource({"GET," + FORM + ",r", "POST," + SAVE + ",w"})
    void shouldAnswer403_withoutTheRightForThisPatient(String method, String address, String right) throws Exception {
        when(rights.hasPrivilege(any(), eq("_measurement"), eq(right), eq("101"))).thenReturn(false);

        assertRefused(request(method, address, Map.of("demographicNo", "101")));
    }

    @ParameterizedTest
    @CsvSource({"GET," + FORM, "POST," + SAVE})
    void shouldAnswer403_whenTheRecordIsLockedForTheUser(String method, String address) throws Exception {
        when(rights.isAllowedAccessToPatientRecord(any(), eq(101))).thenReturn(false);

        assertRefused(request(method, address, Map.of("demographicNo", "000101")));
    }

    private void assertRefused(MockHttpServletRequest request) throws Exception {
        assertThat(pages.send(request).getStatus()).isEqualTo(403);
        verifyNoInteractions(types, measurements, notes);
    }

    private MockHttpServletRequest request(String method, String address, Map<String, String> patient) {
        MockHttpServletRequest request = pages.request(method, address);
        request.setSession(session);
        request.setParameters(patient);
        request.setParameter("groupName", "Vitals");
        request.setParameter("numType", "1");
        request.setParameter("ajax", "true");
        request.setParameter("skipCreateNote", "true");
        request.setParameter("inputType-0", "WT");
        request.setParameter("inputTypeDisplayName-0", "Weight");
        request.setParameter("inputValue-0", "70");
        request.setParameter("inputMInstrc-0", "kg");
        request.setParameter("comments-0", "");
        request.setParameter("date-0", "2026-10-15");
        return request;
    }
}
