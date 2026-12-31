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
package io.github.carlos_emr.carlos.report.pageUtil;

import java.beans.PropertyDescriptor;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.PropertyAccessorFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.service.DemographicReportFavouriteService;
import io.github.carlos_emr.carlos.report.service.DemographicReportFavouriteService.Favourite;
import io.github.carlos_emr.carlos.report.service.DemographicReportLoader;
import io.github.carlos_emr.carlos.report.service.PatientSetService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Demographic report")
@Tag("unit")
@Tag("report")
@Tag("security")
class DemographicReportControllerUnitTest extends CarlosUnitTestBase {

    private static final String RUN = "/report/DemographicReportRun";
    private static final String SAVE_QUERY = "/report/DemographicReportSaveQuery";
    private static final String SAVE_SET = "/report/DemographicReportSavePatientSet";
    private static final String LOAD = "/report/DemographicReportLoadQuery";
    private static final String DELETE = "/report/DeleteDemographicReport";
    private static final String OPEN = "/oscarReport/ViewReportDemographicReport";
    private static final String MANAGE = "/oscarReport/ViewManageDemographicQueryFavourites";
    private static final String PAGE = "/WEB-INF/jsp/oscarReport/ReportDemographicReport.jsp";
    private static final DemographicReportLoader.Choices CHOICES =
            new DemographicReportLoader.Choices(List.of("RO"), List.of("AC"), List.of("999998"));
    private static final List<Favourite> SAVED = List.of(new Favourite(7, "FAKE saved"));

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DemographicReportLoader reports = mock(DemographicReportLoader.class);
    private final DemographicReportFavouriteService savedQueries = mock(DemographicReportFavouriteService.class);
    private final PatientSetService patientSets = mock(PatientSetService.class);
    private final DemographicReportController controller =
            new DemographicReportController(reports, savedQueries, patientSets);
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(reports.choices()).thenReturn(CHOICES);
        when(reports.rows(any())).thenReturn(List.of(List.of("41", "FAKE-Smith"), List.of("43", "FAKE-Doe")));
        when(savedQueries.all()).thenReturn(SAVED);
        pages = PageServletFixture.with(security, DemographicReportController.class, () -> controller);
    }

    @AfterEach
    void close() {
        pages.close();
    }

    @ParameterizedTest
    @CsvSource({"open,r", "run,r", "loadQuery,r", "manageQueries,r", "saveQuery,r", "savePatientSet,r", "deleteQueries,w"})
    void shouldNeedTheRightToReports_forEveryPage(String handler, String level) {
        DeclaredRights.assertNeeds(controller, handler, level, "_report");
    }

    @ParameterizedTest
    @ValueSource(strings = {SAVE_QUERY, SAVE_SET, DELETE})
    void shouldChangeNothing_forAnyMethodButPost(String address) throws Exception {
        for (String method : List.of("GET", "HEAD", "PUT", "DELETE", "PATCH")) {
            MockHttpServletResponse response = send(method, address, "select", "demographic_no", "setName", "FAKE set",
                    "queryName", "FAKE", "queryFavourite", "7");

            assertThat(response.getStatus()).as(method).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(reports, savedQueries, patientSets);
    }

    @ParameterizedTest
    @CsvSource({"GET," + OPEN, "POST," + OPEN, "GET," + LOAD})
    void shouldShowAnEmptyForm_whenNothingIsAsked(String method, String address) throws Exception {
        assertThat(send(method, address).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(shownForm()).usingRecursiveComparison().isEqualTo(new RptDemographicReport2Form());
        assertThat(request.getAttribute("choices")).isEqualTo(CHOICES);
        assertThat(request.getAttribute("savedQueries")).isEqualTo(SAVED);
        assertThat(request.getAttribute("rows")).isNull();
        verify(reports, never()).rows(any());
        logActionMock.verifyNoInteractions();
    }

    /** Several values of a text are joined, several values of a choice are all taken. */
    @Test
    void shouldTakeEveryValueOfTheForm_fromTheRequest() throws Exception {
        Map<String, Object> expected = new TreeMap<>();
        request = pages.signedIn("GET", RUN);
        for (PropertyDescriptor value : BeanUtils.getPropertyDescriptors(RptDemographicReport2Form.class)) {
            if (value.getWriteMethod() != null) {
                String name = value.getName();
                boolean several = value.getPropertyType() == String[].class;
                assertThat(several || value.getPropertyType() == String.class).as(name).isTrue();
                String[] sent = switch (name) {
                    case "select" -> new String[] {"demographic_no", "last_name"};
                    case "startYear", "endYear" -> new String[] {"18m"};
                    default -> new String[] {"FAKE " + name, "", "\u00e9 2"};
                };
                request.setParameter(name, sent);
                expected.put(name, several ? List.of(sent) : String.join(", ", sent));
            }
        }
        assertThat(expected).hasSize(18);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGE);

        BeanWrapper form = PropertyAccessorFactory.forBeanPropertyAccess(shownForm());
        assertThat(expected).allSatisfy((name, value) -> {
            Object shown = form.getPropertyValue(name);
            assertThat(shown instanceof String[] several ? List.of(several) : shown).as(name).isEqualTo(value);
        });
        verify(reports).rows(same(shownForm()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldListThePatients_whenTheReportIsRun(String method) throws Exception {
        assertThat(send(method, RUN, "select", "demographic_no", "select", "last_name").getForwardedUrl()).isEqualTo(PAGE);

        assertThat(request.getAttribute("titles")).isEqualTo(List.of("Demographic #", "Last Name"));
        assertThat(request.getAttribute("rows")).isEqualTo(List.of(List.of("41", "FAKE-Smith"), List.of("43", "FAKE-Doe")));
        assertThat(request.getAttribute("choices")).isEqualTo(CHOICES);
        verifyNoInteractions(patientSets);
        verify(savedQueries, never()).save(any());
    }

    @Test
    void shouldShowNoList_whenNoColumnIsTicked() throws Exception {
        when(reports.rows(any())).thenReturn(List.of());

        assertThat(send("POST", RUN).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(request.getAttribute("rows")).isNull();
    }

    @Test
    void shouldSaveTheForm_underItsName() throws Exception {
        assertThat(send("POST", SAVE_QUERY, "queryName", "FAKE owned O'Neil & favourite", "select", "last_name")
                .getForwardedUrl()).isEqualTo(PAGE);

        verify(savedQueries).save(same(shownForm()));
        assertThat(shownForm().getQueryName()).isEqualTo("FAKE owned O'Neil & favourite");
        verify(reports, never()).rows(any());
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldFillTheForm_withTheSavedQuery() throws Exception {
        RptDemographicReport2Form saved = new RptDemographicReport2Form();
        when(savedQueries.load(7)).thenReturn(Optional.of(saved));

        assertThat(send("GET", LOAD, "savedQuery", "7").getForwardedUrl()).isEqualTo(PAGE);

        assertThat(shownForm()).isSameAs(saved);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldShowAnEmptyForm_whenTheSavedQueryDoesNotExist() throws Exception {
        assertThat(send("GET", LOAD, "savedQuery", "8").getForwardedUrl()).isEqualTo(PAGE);
        assertThat(shownForm()).usingRecursiveComparison().isEqualTo(new RptDemographicReport2Form());

        assertThat(send("GET", LOAD, "savedQuery", "x").getStatus()).isEqualTo(400);
    }

    @Test
    void shouldPutThePatientsIntoTheSet_andListThem() throws Exception {
        assertThat(send("POST", SAVE_SET, "select", "demographic_no", "select", "last_name", "setName", "FAKE-owned-set")
                .getForwardedUrl()).isEqualTo(PAGE);

        verify(patientSets).add("FAKE-owned-set", List.of(41, 43));
        assertThat(request.getAttribute("rows")).asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST).hasSize(2);
    }

    @Test
    void shouldFindThePatientNumber_inAnyColumn() throws Exception {
        when(reports.rows(any())).thenReturn(List.of(List.of("FAKE-Smith", "41")));

        send("POST", SAVE_SET, "select", "last_name", "select", "demographic_no", "setName", "FAKE set");

        verify(patientSets).add("FAKE set", List.of(41));
    }

    /** The column for the name holds 20 characters. */
    @ParameterizedTest
    @CsvSource({"demographic_no,''", "demographic_no,'  '", "demographic_no,FAKE set of 21 letter", "last_name,FAKE set"})
    void shouldStoreNoSet_withoutANameOrThePatientNumber(String column, String name) throws Exception {
        assertThat(send("POST", SAVE_SET, "select", column, "setName", name).getStatus()).isEqualTo(400);

        verifyNoInteractions(patientSets);
        verify(reports, never()).rows(any());
    }

    @ParameterizedTest
    @CsvSource({RUN + ",select,unlisted_column", SAVE_QUERY + ",select,unlisted_column", SAVE_SET + ",select,unlisted_column",
            RUN + ",startYear,18.5m", SAVE_QUERY + ",endYear,18.5m", RUN + ",age,4"})
    void shouldRefuseTheForm_whenItCannotBeRead(String address, String field, String value) throws Exception {
        assertThat(send("POST", address, "select", "demographic_no", "setName", "FAKE set", field, value).getStatus())
                .isEqualTo(400);

        verifyNoInteractions(reports, savedQueries, patientSets);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldListTheSavedQueries_onTheirPage() throws Exception {
        assertThat(send("GET", MANAGE).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/oscarReport/ManageDemographicQueryFavourites.jsp");

        assertThat(request.getAttribute("savedQueries")).isEqualTo(SAVED);
    }

    @Test
    void shouldDeleteTheTickedQueries_andOpenTheReport() throws Exception {
        assertThat(send("POST", DELETE, "queryFavourite", "7", "queryFavourite", "8").getRedirectedUrl()).endsWith(OPEN);
        verify(savedQueries).delete(List.of(7, 8));

        assertThat(send("POST", DELETE).getRedirectedUrl()).endsWith(OPEN);
        assertThat(send("POST", DELETE, "queryFavourite", "x").getStatus()).isEqualTo(400);
        verifyNoMoreInteractions(savedQueries);
    }

    /** One entry for the whole list, with the signed-in user. A name in the conditions is patient text and stays out. */
    @ParameterizedTest
    @CsvSource({RUN + ",Run Query", SAVE_SET + ",Run Query And Save to Patient Set"})
    void shouldRecordTheList_withItsColumnsAndItsSize(String address, String run) throws Exception {
        send("POST", address, "select", "demographic_no", "select", "last_name", "demoIds", "41, 43",
                "lastName", "FAKE-SURNAME", "setName", "FAKE set");

        logActionMock.verify(() -> LogAction.addLog(argThat((LoggedInInfo user) -> "999998".equals(user.getLoggedInProviderNo())),
                eq(LogConst.READ), eq(LogConst.CON_DEMOGRAPHIC_REPORT), isNull(), isNull(),
                eq("run=" + run + "; columns=demographic_no,last_name; demographicIds=41,43; rows=2")));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldNameNoPatient_whenNoNumberIsAskedFor() throws Exception {
        when(reports.rows(any())).thenReturn(List.of(List.of("41")));

        send("POST", RUN, "select", "demographic_no");

        logActionMock.verify(() -> LogAction.addLog(any(LoggedInInfo.class), eq(LogConst.READ), eq(LogConst.CON_DEMOGRAPHIC_REPORT),
                isNull(), isNull(), eq("run=Run Query; columns=demographic_no; rows=1")));
    }

    @Test
    void shouldNameAtMost200Patients_inTheEntry() throws Exception {
        send("POST", RUN, "select", "demographic_no", "demoIds",
                IntStream.rangeClosed(1, 250).mapToObj(String::valueOf).collect(Collectors.joining(" ")));

        logActionMock.verify(() -> LogAction.addLog(any(LoggedInInfo.class), eq(LogConst.READ), eq(LogConst.CON_DEMOGRAPHIC_REPORT),
                isNull(), isNull(), argThat((String data) -> data.contains("demographicIds=1,2,3,") && data.contains(",200,(+50 more);")
                        && !data.contains(",201,") && data.endsWith("rows=2"))));
    }

    @Test
    void shouldRecordNoList_whenTheReportFails() throws Exception {
        when(reports.rows(any())).thenThrow(new IllegalStateException("FAKE fault"));

        assertThat(send("POST", RUN, "select", "demographic_no").getStatus()).isEqualTo(500);

        logActionMock.verifyNoInteractions();
    }

    private MockHttpServletResponse send(String method, String address, String... fields) throws Exception {
        request = pages.signedIn(method, address);
        for (int i = 0; i < fields.length; i += 2) {
            request.addParameter(fields[i], fields[i + 1]);
        }
        return pages.send(request);
    }

    /** The form that the page shows. */
    private RptDemographicReport2Form shownForm() {
        return (RptDemographicReport2Form) request.getAttribute("formBean");
    }
}
