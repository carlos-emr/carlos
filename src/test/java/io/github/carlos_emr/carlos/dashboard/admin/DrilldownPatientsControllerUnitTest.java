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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;

import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.CodeSystemDaoResolver;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.Icd9;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.dashboard.display.beans.DrilldownBean;
import io.github.carlos_emr.carlos.dashboard.service.DrilldownPatientsService;
import io.github.carlos_emr.carlos.dxresearch.service.DxRegistryService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.messenger.data.MessengerSystemMessage;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("dashboard")
class DrilldownPatientsControllerUnitTest extends CarlosUnitTestBase {

    private static final String USER = "999998";

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DashboardManager dashboards = mock(DashboardManager.class);
    private final TicklerManager ticklers = mock(TicklerManager.class);
    private final DemographicDao demographics = mock(DemographicDao.class);
    private final DemographicExtDao exclusions = mock(DemographicExtDao.class);
    private final DxresearchDAO diagnoses = mock(DxresearchDAO.class);
    private final Icd9Dao codes = mock(Icd9Dao.class);
    private final MessagingManager messages = mock(MessagingManager.class);
    private final ReportCohortAccessResolver cohortAccessResolver = new ReportCohortAccessResolver(
            security, mock(ProviderDataDao.class), demographics, mock(SiteDao.class), () -> false);
    private final DrilldownPatientsController controller = new DrilldownPatientsController(security, dashboards,
            ticklers, mock(ProviderManager2.class),
            new DrilldownPatientsService(demographics, exclusions, ticklers, messages, mock(ProviderManager.class)),
            new DxRegistryService(diagnoses, mock(CodeSystemDaoResolver.class), mock(PartialDateDao.class)), codes,
            cohortAccessResolver);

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
            when(ticklers.validateTicklerIsValid(any())).thenReturn(true);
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
        void shouldSaveWhatTheFormSays_forEachPatient() throws Exception {
            save();

            ArgumentCaptor<Tickler> saved = ArgumentCaptor.forClass(Tickler.class);
            verify(ticklers, times(2)).addTickler(eq(user), saved.capture());
            assertThat(saved.getAllValues()).extracting(Tickler::getDemographicNo).containsExactly(101, 102);
            assertThat(saved.getAllValues()).extracting(Tickler::getMessage, Tickler::getPriority, Tickler::getCategoryId,
                    Tickler::getTaskAssignedTo, Tickler::getCreator, Tickler::getStatus)
                    .containsOnly(tuple(" Follow up", Tickler.PRIORITY.High, 1, USER, USER, Tickler.STATUS.A));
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
        @ValueSource(strings = {"", "[]", "1,,2", "1,2,", ",1,2", "1,abc,3", "[1,2", "1,2]", "0", "-1", "2147483648"})
        void shouldRefusePatients_thatAreNotAListOfNumbers(String patients) throws Exception {
            openFormFor(patients);

            assertThat(save().getStatus()).isEqualTo(400);
            verify(ticklers, never()).addTickler(any(), any());
        }

        @ParameterizedTest
        @CsvSource({"42,1", "'  1 , 2 , 3  ',3", "'[1,2,3]',3", "'[101,101,102]',2"})
        void shouldSaveOneTickler_forEachPatient(String patients, int saved) throws Exception {
            openFormFor(patients);

            assertThat(save().getStatus()).isEqualTo(200);
            verify(ticklers, times(saved)).addTickler(any(), any());
        }

        @Test
        void shouldSaveNoTickler_whenItLacksSomething() throws Exception {
            when(ticklers.validateTicklerIsValid(any())).thenReturn(true, false);

            assertThat(save().getContentAsString()).isEqualTo("{\"success\":\"false\"}");
            verify(ticklers, never()).addTickler(any(), any());
        }
    }

    /** Each asks for the patients 101 and 102. Only those in {@link #changeable} are changed, the others are already as wanted. */
    @Nested
    class Changes {
        private static final String ADD_TO_REGISTRY = "/web/dashboard/display/BulkPatientAddToDiseaseRegistry";
        private static final String EXCLUDE = "/web/dashboard/display/BulkPatientExclude";
        private static final String SET_INACTIVE = "/web/dashboard/display/BulkPatientSetInactive";
        private static final String OTHER_PROVIDER = "5000";
        private static final String INDICATOR = "FAKE indicator|Chronic|Diabetes";

        private Set<Integer> changeable = Set.of(101);
        private final Set<Integer> locked = new HashSet<>();
        private Set<String> active = Set.of(USER, OTHER_PROVIDER);
        private String patientIds = "101,102";
        private String indicatorId = "42";

        @BeforeEach
        void fillTheDrilldown() {
            when(diagnoses.persistActiveIfAbsent(any())).thenAnswer(call -> {
                Dxresearch diagnosis = call.getArgument(0);
                if (!changeable.contains(diagnosis.getDemographicNo())) {
                    return null;
                }
                diagnosis.setDxresearchNo(400 + diagnosis.getDemographicNo());
                return diagnosis.getDxresearchNo();
            });
            Icd9 diabetes = new Icd9();
            diabetes.setDescription("Diabetes");
            when(codes.findByCode("250")).thenReturn(diabetes);
            DrilldownBean drilldown = new DrilldownBean();
            drilldown.setName("FAKE indicator");
            drilldown.setCategory("Chronic");
            drilldown.setSubCategory("Diabetes");
            when(dashboards.getDrilldownData(any(), eq(42), eq("null"))).thenReturn(drilldown);
            when(exclusions.addKeyIfAbsentSince(any(), any(), eq("excludeIndicator"), eq(INDICATOR), any()))
                    .thenAnswer(call -> changeable.contains(call.<Integer>getArgument(1)));
            when(demographics.findForUpdate(any())).thenAnswer(call ->
                    changeable.contains(call.<Integer>getArgument(0)) ? new Demographic() : null);
            when(messages.sendSystemMessage(any(), any())).thenAnswer(call ->
                    active.contains(call.<MessengerSystemMessage>getArgument(1).getRecipients()[0]) ? 7 : null);

            when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
            SecurityInfoManager.PrivilegeSnapshot rights = mock(SecurityInfoManager.PrivilegeSnapshot.class);
            when(rights.hasPrivilege(any(), any(), any())).thenReturn(true);
            when(rights.isAllowedAccessToPatientRecord(anyInt())).thenAnswer(call -> !locked.contains(call.<Integer>getArgument(0)));
            when(security.readOnlySnapshot(any(), any())).thenReturn(rights);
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

        /** The text of the one message to a provider. It links no patient. */
        private String noticeTo(String provider) {
            ArgumentCaptor<MessengerSystemMessage> sent = ArgumentCaptor.forClass(MessengerSystemMessage.class);
            verify(messages, atLeast(1)).sendSystemMessage(any(), sent.capture());
            List<MessengerSystemMessage> own = sent.getAllValues().stream()
                    .filter(message -> List.of(message.getRecipients()).equals(List.of(provider))).toList();
            assertThat(own).hasSize(1);
            assertThat(own.getFirst().getAttachedDemographicNo()).isNull();
            return own.getFirst().getMessage();
        }

        private void assertNothingChanged() {
            verifyNoInteractions(diagnoses, exclusions, demographics, messages);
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
        @CsvSource({ADD_TO_REGISTRY + ",''", EXCLUDE + ",'101,abc'", EXCLUDE + ",'101,102],\"injected\":[103'",
                EXCLUDE + ",'[[101],[102]]'", EXCLUDE + ",'{\"key\":\"value\"}'", EXCLUDE + ",<script>alert(1)</script>",
                SET_INACTIVE + ",'101,,102'", SET_INACTIVE + ",2147483648"})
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
        void shouldDescribeNothing_forACodeThatDoesNotExist() throws Exception {
            when(codes.findByCode("250")).thenReturn(null);

            assertThat(send("GET", "/web/dashboard/display/ICD9Description").getContentAsString())
                    .isEqualTo("{\"icd9code\":\"250\",\"description\":null}");
        }

        @Test
        void shouldRecordAndReportTheNewEntries_whenOnePatientHasTheDiagnosisAlready() throws Exception {
            assertThat(send("POST", ADD_TO_REGISTRY).getStatus()).isEqualTo(204);

            ArgumentCaptor<Dxresearch> asked = ArgumentCaptor.forClass(Dxresearch.class);
            verify(diagnoses, times(2)).persistActiveIfAbsent(asked.capture());
            assertThat(asked.getAllValues()).extracting(Dxresearch::getDemographicNo).containsExactly(101, 102);
            assertThat(asked.getAllValues()).extracting(Dxresearch::getCodingSystem, Dxresearch::getDxresearchCode,
                    Dxresearch::getStatus, Dxresearch::getProviderNo).containsOnly(tuple("icd9", "250", 'A', USER));
            logActionMock.verify(() -> LogAction.addLogStrict(any(LoggedInInfo.class), eq(LogConst.ADD), eq("DX"),
                    eq("501"), eq("101"), any()));
            logActionMock.verifyNoMoreInteractions();
            assertThat(noticeTo(USER)).contains("{250}", "{[101]}").doesNotContain("102");
        }

        @Test
        void shouldReportTheNewExclusions_whenOnePatientIsExcludedAlready() throws Exception {
            assertThat(send("POST", EXCLUDE).getStatus()).isEqualTo(204);

            verify(exclusions).addKeyIfAbsentSince(eq(USER), eq(102), any(), any(), any());
            logActionMock.verify(() -> LogAction.addLogStrict(any(LoggedInInfo.class), eq(LogConst.ADD),
                    eq(LogConst.CON_DEMOGRAPHIC), eq("101"), eq("101"), eq("excludeIndicator: " + INDICATOR)));
            logActionMock.verifyNoMoreInteractions();
            assertThat(noticeTo(USER)).contains("{[101]}", "{" + INDICATOR + "}").doesNotContain("102");
        }

        @Test
        void shouldExcludeOnTheDashboardThatIsShown_whenItIsOfSomebodyElse() throws Exception {
            when(dashboards.getRequestedProviderNo(any())).thenReturn(OTHER_PROVIDER);

            assertThat(send("POST", EXCLUDE).getStatus()).isEqualTo(204);

            verify(exclusions).addKeyIfAbsentSince(eq(OTHER_PROVIDER), eq(101), any(), any(), any());
            verify(exclusions, never()).addKeyIfAbsentSince(eq(USER), any(), any(), any(), any());
        }

        @Test
        void shouldReportWhoIsInactiveAndRefuse_whenOnePatientCannotBeChanged() throws Exception {
            assertThat(send("POST", SET_INACTIVE).getStatus()).isEqualTo(400);

            ArgumentCaptor<Demographic> changed = ArgumentCaptor.forClass(Demographic.class);
            verify(demographics).save(changed.capture());
            assertThat(changed.getValue()).extracting(Demographic::getPatientStatus, Demographic::getPatientStatusDate,
                    Demographic::getLastUpdateUser).containsExactly("IN", null, USER);
            logActionMock.verify(() -> LogAction.addLogStrict(any(LoggedInInfo.class), eq(LogConst.UPDATE),
                    eq(LogConst.CON_DEMOGRAPHIC), eq("101"), eq("101"), eq("patient_status: IN")));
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
            verifyNoInteractions(messages);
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
