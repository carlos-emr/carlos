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
package io.github.carlos_emr.carlos.dashboard.admin;

import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.dashboard.handler.DemographicPatientStatusRosterStatusHandler;
import io.github.carlos_emr.carlos.dashboard.handler.DiseaseRegistryHandler;
import io.github.carlos_emr.carlos.dashboard.handler.ExcludeDemographicHandler;
import io.github.carlos_emr.carlos.dashboard.handler.MessageHandler;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("dashboard")
class DrilldownPatientsControllerUnitTest extends CarlosUnitTestBase {

    private static final String USER = "999998";

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DashboardManager dashboards = mock(DashboardManager.class);
    private final TicklerManager ticklers = mock(TicklerManager.class);
    private final DrilldownPatientsController controller = new DrilldownPatientsController(security, dashboards,
            ticklers, mock(ProviderManager2.class));

    /** One tickler for each of the patients 101 and 102. */
    @Nested
    class Ticklers {
        private final MockHttpServletRequest request = new MockHttpServletRequest();
        private MockHttpServletResponse response = new MockHttpServletResponse();
        private final LoggedInInfo user = new LoggedInInfo();

        @BeforeEach
        void fillTheForm() {
            Provider provider = new Provider();
            provider.setProviderNo(USER);
            user.setLoggedInProvider(provider);
            user.setLoggedInSecurity(new Security());
            when(ticklers.addTickler(eq(user), any())).thenReturn(true);
            openFormFor("101,102");
            request.setParameter("serviceDate", "12-31-2030");
            request.setParameter("serviceTime", "10:30 AM");
            request.setParameter("ticklerCategoryId", "1");
            request.setParameter("priority", "High");
            request.setParameter("taskAssignedTo", USER);
            request.setParameter("message", "");
            request.setParameter("messageAppend", "Follow up");
        }

        private void openFormFor(String patients) {
            ExtendedModelMap form = new ExtendedModelMap();
            assertThat(controller.showTicklerForm(patients, user, request, form)).isEqualTo("web/dashboard/display/AssignTickler");
            request.setParameter("demographics", (String) form.get("demographics"));
            request.setParameter("ticklerSubmission", (String) form.get("ticklerSubmission"));
        }

        private MockHttpServletResponse save() throws Exception {
            response = new MockHttpServletResponse();
            controller.saveTicklers(user, request, response);
            return response;
        }

        @ParameterizedTest
        @CsvSource({"serviceDate,02-30-2030", "serviceDate,invalid", "serviceTime,25:00 AM",
                "serviceTime,10:30 AM trailing", "ticklerCategoryId,not-a-number", "priority,unknown", "taskAssignedTo,''"})
        void shouldTakeTheCorrectedForm_whenAFieldWasInvalid(String field, String invalid) throws Exception {
            String valid = request.getParameter(field);
            request.setParameter(field, invalid);

            assertThat(save().getStatus()).isEqualTo(400);
            verify(ticklers, never()).addTickler(any(), any());

            request.setParameter(field, valid);
            assertThat(save().getStatus()).isEqualTo(200);
            assertThat(response.getContentAsString()).isEqualTo("{\"success\":\"true\"}");
        }

        @Test
        void shouldAnswerLikeTheFirstTime_whenTheFormIsSentAgain() throws Exception {
            save();
            assertThat(save().getContentAsString()).isEqualTo("{\"success\":\"true\"}");

            verify(ticklers, times(2)).addTickler(any(), any());
        }

        @Test
        void shouldRefuse_whenTheFormWasChangedAfterItWasSaved() throws Exception {
            save();
            request.setParameter("messageAppend", "Something else");

            assertThat(save().getStatus()).isEqualTo(409);
            assertThat(response.getContentAsString()).isEqualTo("{\"success\":\"false\"}");
            verify(ticklers, times(2)).addTickler(any(), any());
        }

        @ParameterizedTest
        @CsvSource({"2026-10-15,10:30 AM", "2026-10-15,14:30", "10-15-2026,10:30 AM", "10-15-2026,14:30", " 2026-10-15 , 02:30 PM "})
        void shouldReadPickerAndOlderFormats_forServiceDateAndTime(String date, String time) throws Exception {
            request.setParameter("serviceDate", date);
            request.setParameter("serviceTime", time);

            assertThat(save().getStatus()).isEqualTo(200);

            ArgumentCaptor<Tickler> saved = ArgumentCaptor.forClass(Tickler.class);
            verify(ticklers, times(2)).addTickler(any(), saved.capture());
            Calendar service = Calendar.getInstance();
            service.setTime(saved.getValue().getServiceDate());
            assertThat(List.of(service.get(Calendar.YEAR), service.get(Calendar.MONTH), service.get(Calendar.DAY_OF_MONTH),
                    service.get(Calendar.HOUR_OF_DAY), service.get(Calendar.MINUTE)))
                    .containsExactly(2026, Calendar.OCTOBER, 15, time.trim().startsWith("10") ? 10 : 14, 30);
        }

        @ParameterizedTest
        @CsvSource({"serviceDate,2026-13-01,service date", "serviceDate,15/10/2026,service date",
                "serviceTime,24:61,service time", "serviceTime,noon,service time", "ticklerCategoryId,abc,category",
                "priority,Urgent,priority"})
        void shouldNameTheFieldToFix_withoutRepeatingWhatWasSent(String field, String invalid, String named) throws Exception {
            request.setParameter(field, invalid);

            assertThat(save().getStatus()).isEqualTo(400);
            assertThat(response.getContentAsString()).contains("\"success\":\"false\"").containsIgnoringCase(named)
                    .doesNotContain(invalid);
        }

        @Test
        void shouldRefuseALocalTime_thatTheClockSkips() {
            TimeZone own = TimeZone.getDefault();
            TimeZone.setDefault(TimeZone.getTimeZone("America/Toronto"));
            try {
                assertThatThrownBy(() -> TicklerRequest.parseServiceDateTime("2027-03-14", "02:30"))
                        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("does not exist");
                assertThat(TicklerRequest.parseServiceDateTime("2027-03-14", "03:30")).isNotNull();
            } finally {
                TimeZone.setDefault(own);
            }
        }

        @Test
        void shouldTakeTheCorrectedForm_whenAFieldWasMissingOrRepeated() throws Exception {
            request.removeParameter("message");
            assertThat(save().getStatus()).isEqualTo(400);
            request.setParameter("message", "");
            request.setParameter("priority", "High", "Low");
            assertThat(save().getStatus()).isEqualTo(400);
            verify(ticklers, never()).addTickler(any(), any());

            request.setParameter("priority", "High");
            assertThat(save().getStatus()).isEqualTo(200);
        }

        @ParameterizedTest
        @ValueSource(strings = {"1,,2", "1,2,", "[1,2", "1,2]", "0", "-1", "2147483648"})
        void shouldRefusePatients_thatAreNotAListOfNumbers(String patients) throws Exception {
            openFormFor(patients);

            assertThat(save().getStatus()).isEqualTo(400);
            verify(ticklers, never()).addTickler(any(), any());
        }

        @Test
        void shouldSaveOneTickler_forAPatientWhoIsTickedTwice() throws Exception {
            openFormFor("[101,101,102]");

            assertThat(save().getStatus()).isEqualTo(200);
            verify(ticklers, times(2)).addTickler(any(), any());
        }
    }

    /** Each asks for the patients 101 and 102. Only those in {@link #changeable} are changed, the others are already as wanted. */
    @Nested
    class Changes {
        private static final String ADD_TO_REGISTRY = "/web/dashboard/display/BulkPatientAddToDiseaseRegistry";
        private static final String EXCLUDE = "/web/dashboard/display/BulkPatientExclude";
        private static final String SET_INACTIVE = "/web/dashboard/display/BulkPatientSetInactive";
        private static final String OTHER_PROVIDER = "5000";

        private Set<Integer> changeable = Set.of(101);
        private final Set<Integer> locked = new HashSet<>();
        private Set<String> active = Set.of(USER, OTHER_PROVIDER);
        private String patientIds = "101,102";
        private String indicatorId = "42";

        private MockedConstruction<DiseaseRegistryHandler> registry;
        private MockedConstruction<ExcludeDemographicHandler> exclusions;
        private MockedConstruction<DemographicPatientStatusRosterStatusHandler> statuses;
        private MockedConstruction<MessageHandler> messages;

        @BeforeEach
        void replaceWhatStores() {
            // Two of the classes fetch a DAO when they are loaded, which a replaced constructor does not prevent.
            createAndRegisterMock(DemographicDao.class);
            createAndRegisterMock(DemographicExtDao.class);
            registry = mockConstruction(DiseaseRegistryHandler.class, (entries, context) -> {
                when(entries.addToDiseaseRegistry(anyInt(), eq("250"), eq(USER))).thenAnswer(call ->
                        changeable.contains(call.<Integer>getArgument(0)) ? 400 + call.<Integer>getArgument(0) : null);
                when(entries.getDescription("250")).thenReturn("Diabetes");
            });
            exclusions = mockConstruction(ExcludeDemographicHandler.class, (excluded, context) -> {
                when(excluded.getDrilldownIdentifier(42)).thenReturn("FAKE indicator");
                when(excluded.excludeDemoIds(anyList(), eq("FAKE indicator"))).thenAnswer(call ->
                        call.<List<Integer>>getArgument(0).stream().filter(changeable::contains).toList());
            });
            statuses = mockConstruction(DemographicPatientStatusRosterStatusHandler.class, (status, context) ->
                    when(status.setPatientStatusInactive(anyString())).thenAnswer(call ->
                            changeable.contains(Integer.valueOf(call.<String>getArgument(0)))));
            messages = mockConstruction(MessageHandler.class, (message, context) ->
                    when(message.notifyProvider(anyString(), anyString(), anyString())).thenAnswer(call ->
                            active.contains(call.<String>getArgument(2))));

            when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
            SecurityInfoManager.PrivilegeSnapshot rights = mock(SecurityInfoManager.PrivilegeSnapshot.class);
            when(rights.hasPrivilege(any(), any(), any())).thenReturn(true);
            when(rights.isAllowedAccessToPatientRecord(anyInt())).thenAnswer(call -> !locked.contains(call.<Integer>getArgument(0)));
            when(security.readOnlySnapshot(any(), any())).thenReturn(rights);
        }

        @AfterEach
        void putThemBack() {
            List.of(registry, exclusions, statuses, messages).forEach(MockedConstruction::close);
        }

        private MockHttpServletResponse send(String method, String address) throws Exception {
            try (PageServletFixture pages = PageServletFixture.with(security, DrilldownPatientsController.class, () -> controller)) {
                MockHttpServletRequest request = pages.signedIn(method, address);
                request.setParameter("patientIds", patientIds);
                request.setParameter("dxUpdateICD9Code", "250");
                request.setParameter("indicatorId", indicatorId);
                return pages.send(request);
            }
        }

        private String noticeTo(String provider) {
            ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
            verify(messages.constructed().getFirst()).notifyProvider(anyString(), text.capture(), eq(provider));
            return text.getValue();
        }

        private void assertNothingChanged() {
            assertThat(registry.constructed()).allSatisfy(entries ->
                    verify(entries, never()).addToDiseaseRegistry(anyInt(), any(), any()));
            assertThat(exclusions.constructed()).allSatisfy(excluded -> verify(excluded, never()).excludeDemoIds(anyList(), any()));
            assertThat(statuses.constructed()).allSatisfy(status -> verify(status, never()).setPatientStatusInactive(any()));
            assertThat(messages.constructed()).isEmpty();
            logActionMock.verifyNoInteractions();
        }

        @ParameterizedTest
        @CsvSource({ADD_TO_REGISTRY + ",_dxresearch", EXCLUDE + ",_demographic", SET_INACTIVE + ",_demographic"})
        void shouldChangeNothing_withoutTheRight(String address, String securityObject) throws Exception {
            when(security.hasPrivilege(any(), eq(securityObject), eq("w"), any())).thenReturn(false);

            assertThat(send("POST", address).getStatus()).isEqualTo(403);
            assertNothingChanged();
        }

        @ParameterizedTest
        @ValueSource(strings = {ADD_TO_REGISTRY, EXCLUDE, SET_INACTIVE})
        void shouldChangeNothing_whenOnePatientIsLockedForTheUser(String address) throws Exception {
            locked.add(102);

            assertThat(send("POST", address).getStatus()).isEqualTo(403);
            assertNothingChanged();
        }

        @ParameterizedTest
        @CsvSource({ADD_TO_REGISTRY + ",''", EXCLUDE + ",'101,abc'", SET_INACTIVE + ",'101,,102'", SET_INACTIVE + ",2147483648"})
        void shouldChangeNothing_whenThePatientsCannotBeRead(String address, String unreadable) throws Exception {
            patientIds = unreadable;

            assertThat(send("POST", address).getStatus()).isEqualTo(400);
            assertNothingChanged();
        }

        @Test
        void shouldExcludeNobody_fromAnIndicatorThatDoesNotExist() throws Exception {
            indicatorId = "43";

            assertThat(send("POST", EXCLUDE).getStatus()).isEqualTo(404);
            assertNothingChanged();
        }

        @Test
        void shouldDescribeTheDiagnosis_beforeItIsAdded() throws Exception {
            MockHttpServletResponse answer = send("GET", "/web/dashboard/display/ICD9Description");

            assertThat(answer.getContentAsString()).isEqualTo("{\"icd9code\":\"250\",\"description\":\"Diabetes\"}");
            assertNothingChanged();
        }

        @Test
        void shouldRecordAndReportTheNewEntries_whenOnePatientHasTheDiagnosisAlready() throws Exception {
            assertThat(send("POST", ADD_TO_REGISTRY).getStatus()).isEqualTo(204);

            verify(registry.constructed().getFirst()).addToDiseaseRegistry(102, "250", USER);
            logActionMock.verify(() -> LogAction.addLog(USER, LogConst.ADD, "DX", "501", "127.0.0.1", "101"));
            logActionMock.verifyNoMoreInteractions();
            assertThat(noticeTo(USER)).contains("{250}", "{[101]}").doesNotContain("102");
        }

        @Test
        void shouldReportTheNewExclusions_whenOnePatientIsExcludedAlready() throws Exception {
            assertThat(send("POST", EXCLUDE).getStatus()).isEqualTo(204);

            assertThat(noticeTo(USER)).contains("{[101]}", "{FAKE indicator}").doesNotContain("102");
        }

        @Test
        void shouldReportWhoIsInactiveAndRefuse_whenOnePatientCannotBeChanged() throws Exception {
            assertThat(send("POST", SET_INACTIVE).getStatus()).isEqualTo(400);

            logActionMock.verify(() -> LogAction.addLog(USER, LogConst.UPDATE, LogConst.CON_DEMOGRAPHIC, "101",
                    "127.0.0.1", "101", "patient_status: IN"));
            logActionMock.verifyNoMoreInteractions();
            assertThat(noticeTo(USER)).contains("{[101]}").doesNotContain("102");
        }

        @Test
        void shouldAnswerWithoutAPage_whenAllPatientsAreInactiveNow() throws Exception {
            changeable = Set.of(101, 102);

            assertThat(send("POST", SET_INACTIVE).getStatus()).isEqualTo(204);
        }

        @ParameterizedTest
        @CsvSource({ADD_TO_REGISTRY + ",204", EXCLUDE + ",204", SET_INACTIVE + ",400"})
        void shouldRecordAndReportNothing_whenNobodyWasChanged(String address, int status) throws Exception {
            changeable = Set.of();

            assertThat(send("POST", address).getStatus()).isEqualTo(status);
            logActionMock.verifyNoInteractions();
            assertThat(messages.constructed()).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(strings = {ADD_TO_REGISTRY, EXCLUDE, SET_INACTIVE})
        void shouldReportToBothProviders_whenTheDashboardIsOfSomebodyElse(String address) throws Exception {
            when(dashboards.getRequestedProviderNo(any())).thenReturn(OTHER_PROVIDER);

            send("POST", address);

            assertThat(noticeTo(OTHER_PROVIDER)).isEqualTo(noticeTo(USER)).contains("{[101]}");
        }

        /** A provider who is no longer active gets no messages (#6934), so the log counts those who were reached. */
        @ParameterizedTest
        @CsvSource({"5000,999998 5000,2 of 2", "5000,999998,1 of 2", "5000,'',0 of 2", "999998,999998,1 of 1"})
        void shouldLogHowManyProvidersWereReached_whenSomeAreNotActive(String dashboardProvider, String activeProviders,
                                                                     String reached) throws Exception {
            when(dashboards.getRequestedProviderNo(any())).thenReturn(dashboardProvider);
            active = Set.of(activeProviders.split(" "));

            try (LogCapture log = LogCapture.forLogger(DrilldownPatientsController.class)) {
                send("POST", EXCLUDE);

                assertThat(log.messages()).containsExactly("Patient exclusion report. It reached " + reached + " provider(s).");
            }
        }
    }
}
