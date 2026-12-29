/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString;
import io.github.carlos_emr.carlos.eform.util.BrowserChartRenderer;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.prescript.data.MedicationTimeline;
import org.junit.jupiter.api.Test;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * #6165: the medication-profile graph gives each drug about 30 px, but is never drawn shorter than
 * the default 600 px. FAKE drug identifiers only.
 */
@Tag("unit")
@Tag("measurement")
@DisplayName("Medication-profile graph height")
class MeasurementGraphChartMedsHeightUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 101;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo login;
    private SecurityInfoManager security;

    @BeforeEach
    void setUp() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(MeasurementDao.class);
        createAndRegisterMock(MeasurementsExtDao.class);
        login = mock(LoggedInInfo.class);
        request = new MockHttpServletRequest("GET", "/carlos/encounter/GraphMeasurements");
        request.setContextPath("/carlos");
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        request.setParameter("demographicNo", String.valueOf(PATIENT));
        request.setParameter("method", "ChartMeds");
        response = new MockHttpServletResponse();
        when(security.hasPrivilege(login, "_measurement", "r", String.valueOf(PATIENT))).thenReturn(true);
        // The medication chart also needs the prescription read right (#6322).
        when(security.hasPrivilege(login, "_rx", "r", String.valueOf(PATIENT))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(login, PATIENT)).thenReturn(true);
    }

    @Test
    void shouldRequireGraphReload_whenAReviewedCustomMedicationChanges() throws Exception {
        when(createAndRegisterMock(DemographicMergeResolver.class).findHead(PATIENT)).thenReturn(PATIENT);
        var drugDao = createAndRegisterMock(DrugDao.class);
        createAndRegisterMock(PartialDateDao.class);
        Drug drug = new Drug();
        drug.setId(12);
        drug.setCustomName("Compound");
        drug.setDemographicId(PATIENT);
        drug.setRxDate(java.sql.Date.valueOf("2026-03-10"));
        when(drugDao.findByDemographicId(PATIENT)).thenReturn(java.util.List.of(drug));
        var timeline = MedicationTimeline.load(PATIENT, null);
        request.setParameter("timeline", timeline.version());
        request.setParameter("drug", "#12");
        assertThat(renderedHeight()).isEqualTo(600);
        var row = MeasurementGraphController.timelineData(PATIENT, new String[]{"#12"}, timeline.version()).getFirst();
        assertThat(row).containsEntry("name", "Compound").containsEntry("point", true);
        assertThat(row.get("start")).isEqualTo(row.get("end"));
        drug.setEndDate(java.sql.Date.valueOf("2026-04-10"));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> MeasurementGraphController
                .timelineData(PATIENT, new String[]{"#12"}, timeline.version())).isInstanceOf(IllegalArgumentException.class);
        var revised = MedicationTimeline.load(PATIENT, null);
        assertThat(MeasurementGraphController.timelineData(PATIENT, new String[]{"#12"}, revised.version())
                .getFirst()).containsEntry("point", false);
        var cleared = MedicationTimeline.load(PATIENT, new String[0]);
        assertThat(MeasurementGraphController.timelineData(PATIENT, null, cleared.version())).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(ints = {PATIENT, 103})
    void shouldReviewTheSameCoursesAndDatePrecision_whenOpenedFromEitherEndOfAMergeChain(int primary) throws Exception {
        // Chart 102 links the open chart and chart 103. The initial DAO read never reaches 103.
        var merges = createAndRegisterMock(DemographicMergeResolver.class);
        when(merges.getTail(primary)).thenReturn(new ArrayList<>(List.of("102", primary == PATIENT ? "103" : "101")));
        when(merges.findHead(PATIENT)).thenReturn(primary);
        for (int chart : List.of(102, 103)) {
            when(merges.findHead(chart)).thenReturn(primary);
            when(security.hasPrivilege(login, "_rx", "r", chart)).thenReturn(true);
            when(security.isAllowedAccessToPatientRecord(login, chart)).thenReturn(true);
        }
        var dao = createAndRegisterMock(DrugDao.class);
        var local = timelineDrug(12, PATIENT);
        var middle = timelineDrug(13, 102);
        var remote = timelineDrug(14, 103);
        when(dao.findByDemographicId(PATIENT)).thenReturn(primary == PATIENT ? List.of(local, middle) : List.of(local));
        if (primary != PATIENT) when(dao.findByDemographicId(102)).thenReturn(List.of(middle, local));
        when(dao.findByDemographicId(103)).thenReturn(primary == PATIENT ? List.of(remote) : List.of(remote, middle));
        var dates = createAndRegisterMock(PartialDateDao.class);
        when(dates.findMedicationDates(Set.of(PATIENT, 102, 103))).thenReturn(List.of(
                new PartialDate(PartialDate.DRUGS, 14, PartialDate.DRUGS_STARTDATE, PartialDate.YEARONLY)));

        var timeline = MedicationTimeline.load(login, PATIENT, null);
        assertThat(timeline.selected()).containsExactly("#14", "#13", "#12");
        assertThat(timeline.products().get("#14")).singleElement().extracting(MedicationTimeline.Course::kind)
                .isEqualTo(MedicationTimeline.Kind.END);
        request.setParameter("timeline", timeline.version());
        request.setParameter("drug", timeline.selected().toArray(String[]::new));
        assertThat(renderedHeight()).isEqualTo(600);
        verify(security, times(2)).hasPrivilege(login, "_rx", "r", 103);
        verify(dates, times(2)).findMedicationDates(Set.of(PATIENT, 102, 103));

        request.removeParameter("drug");
        request.setParameter("timeline", MedicationTimeline.load(login, PATIENT, new String[0]).version());
        response = new MockHttpServletResponse();
        assertThat(renderedHeight()).isEqualTo(600);
    }

    @Test
    void shouldRefuseIncompleteTimeline_whenTheInitialReadIncludesAnUnavailableLinkedChart() {
        var merges = createAndRegisterMock(DemographicMergeResolver.class);
        when(merges.findHead(PATIENT)).thenReturn(PATIENT);
        when(merges.findHead(102)).thenReturn(PATIENT);
        when(merges.getTail(PATIENT)).thenReturn(new ArrayList<>(List.of("102")));
        var dao = createAndRegisterMock(DrugDao.class);
        when(dao.findByDemographicId(PATIENT)).thenReturn(List.of(timelineDrug(12, PATIENT), timelineDrug(13, 102)));

        assertThatThrownBy(() -> MedicationTimeline.load(login, PATIENT, new String[]{"#12"}))
                .isInstanceOf(SecurityException.class);
    }

    private static Drug timelineDrug(int id, int owner) {
        var drug = new Drug();
        drug.setId(id);
        drug.setDemographicId(owner);
        drug.setCustomName("Compound " + id);
        drug.setRxDate(java.sql.Date.valueOf("2026-03-01"));
        drug.setEndDate(java.sql.Date.valueOf("2026-03-15"));
        return drug;
    }

    @ParameterizedTest(name = "{0} drugs: {1} px")
    @CsvSource({"0, 600", "10, 600", "11, 600", "15, 600", "19, 600", "20, 600", "21, 630", "25, 750"})
    @DisplayName("should keep the default height until the drug rows need more room")
    void shouldKeepTheDefaultHeight_untilTheDrugRowsNeedMoreRoom(int drugs, int expectedHeight) throws Exception {
        if (drugs > 0) {
            request.setParameter("drug", IntStream.range(0, drugs).mapToObj(index -> "FAKE-DIN-" + index).toArray(String[]::new));
        }

        assertThat(renderedHeight()).isEqualTo(expectedHeight);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("image/png");
    }

    /** Draws the graph with no prescriptions on file and returns the height it was drawn at. */
    private int renderedHeight() throws Exception {
        DemographicNameAgeString nameLookup = mock(DemographicNameAgeString.class);
        when(nameLookup.getNameAgeString(login, PATIENT)).thenReturn("FAKE patient");
        AtomicInteger height = new AtomicInteger();
        try (var servlet = mockStatic(CurrentRequest.class);
             var names = mockStatic(DemographicNameAgeString.class);
             var images = mockStatic(BrowserChartRenderer.class);
             var _ = mockConstruction(RxPrescriptionData.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            names.when(DemographicNameAgeString::getInstance).thenReturn(nameLookup);
            images.when(() -> BrowserChartRenderer.write(any(), any(), any(), anyInt(), anyInt(), anyString()))
                    .thenAnswer(invocation -> {
                        height.set(invocation.getArgument(4));
                        return null;
                    });

            assertThat(newController(MeasurementGraphController.class).execute()).isEqualTo("none");
        }
        return height.get();
    }
}
