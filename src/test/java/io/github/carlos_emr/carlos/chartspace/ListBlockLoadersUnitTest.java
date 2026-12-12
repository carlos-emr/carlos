/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.chartspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EctViewConsultationRequestsUtil;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayEForm2Action;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for the list block loaders added together (Ticklers, Measurements, Consultations, Forms,
 * eForms): each one's privilege gate, its legacy box's order and markers, and the page it opens.
 * The reads are test seams or mocks; no Spring context or database.
 *
 * @since 2026-11-30
 */
@Tag("unit")
@DisplayName("ChartSpace list block loaders")
class ListBlockLoadersUnitTest {

    private static final long DAY = 24L * 60L * 60L * 1000L;

    private SecurityInfoManager security;
    private LoggedInInfo info;

    @BeforeEach
    void setUp() {
        security = mock(SecurityInfoManager.class);
        info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
    }

    private void allow(String object) {
        when(security.hasPrivilege(any(), eq(object), eq("r"), eq("2"))).thenReturn(true);
    }

    private static Date daysFromNow(int days) {
        return new Date(System.currentTimeMillis() + days * DAY);
    }

    private static Date day(int year, int month, int dayOfMonth) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(year, month - 1, dayOfMonth);
        return calendar.getTime();
    }

    @Nested
    @DisplayName("Ticklers")
    class Ticklers {

        private TicklerManager ticklers;
        private io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao providers;
        private TicklerBlockLoader loader;

        @BeforeEach
        void setUpLoader() {
            ticklers = mock(TicklerManager.class);
            providers = mock(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class);
            loader = new TicklerBlockLoader(security, ticklers, providers);
        }

        private Tickler tickler(int id, String message, Date service, Tickler.PRIORITY priority) {
            Tickler tickler = new Tickler();
            tickler.setId(id);
            tickler.setMessage(message);
            tickler.setServiceDate(service);
            tickler.setPriority(priority);
            return tickler;
        }

        @Test
        @DisplayName("should answer NO_ACCESS without reading ticklers when _tickler read is missing")
        void shouldReturnNoAccess_whenTicklerReadMissing() {
            assertThat(loader.load(info, 2).status()).isEqualTo(BlockStatus.NO_ACCESS);
            verify(ticklers, never()).findActiveByDemographicNo(any(), anyInt());
        }

        @Test
        @DisplayName("should list oldest service date first, flag overdue and high priority, and open the editor")
        void shouldListOldestFirst_withOverdueAndPriority() {
            allow("_tickler");
            when(ticklers.findActiveByDemographicNo(info, 2)).thenReturn(new ArrayList<>(List.of(
                    tickler(2, "FAKE future", daysFromNow(10), Tickler.PRIORITY.High),
                    tickler(1, "FAKE past", daysFromNow(-3), Tickler.PRIORITY.Normal))));

            RowBlockDto dto = loader.load(info, 2);

            assertThat(dto.items()).extracting(RowBlockDto.Row::title).containsExactly("FAKE past", "FAKE future");
            assertThat(dto.items().get(0).flags()).containsExactly(RowFlag.OVERDUE);
            assertThat(dto.items().get(1).flags()).containsExactly(RowFlag.HIGH_PRIORITY);
            assertThat(dto.items().get(0).path()).isEqualTo("/tickler/ViewTicklerEdit?tickler_no=1");
        }

        @Test
        @DisplayName("should not flag a tickler due today as overdue")
        void shouldNotFlagOverdue_whenDueToday() {
            Tickler today = tickler(1, "FAKE today", new Date(), Tickler.PRIORITY.Normal);

            assertThat(TicklerBlockLoader.toRow(today, System.currentTimeMillis(), no -> "").flags()).isEmpty();
        }

        @Test
        @DisplayName("should give the priority, the assignee and the creator as row details, each name looked up once")
        void shouldGiveDetails_withProviderNames() {
            allow("_tickler");
            Tickler one = tickler(1, "FAKE one", daysFromNow(1), Tickler.PRIORITY.High);
            one.setTaskAssignedTo("100");
            one.setCreator("100");
            Tickler two = tickler(2, "FAKE two", daysFromNow(2), Tickler.PRIORITY.Normal);
            two.setTaskAssignedTo("100");
            two.setCreator("999");
            when(ticklers.findActiveByDemographicNo(info, 2)).thenReturn(new ArrayList<>(List.of(one, two)));
            io.github.carlos_emr.carlos.commn.model.Provider doctor = new io.github.carlos_emr.carlos.commn.model.Provider();
            doctor.setLastName("FAKE-Doctor");
            doctor.setFirstName("FAKE");
            when(providers.getProvider("100")).thenReturn(doctor);

            RowBlockDto dto = loader.load(info, 2);

            assertThat(dto.items().get(0).details()).containsExactly(new RowBlockDto.Detail("priority", "High"),
                    new RowBlockDto.Detail("assignedTo", "FAKE-Doctor, FAKE"), new RowBlockDto.Detail("createdBy", "FAKE-Doctor, FAKE"));
            assertThat(dto.items().get(1).details()).as("an unknown creator is left out")
                    .containsExactly(new RowBlockDto.Detail("priority", "Normal"), new RowBlockDto.Detail("assignedTo", "FAKE-Doctor, FAKE"));
            verify(providers, org.mockito.Mockito.times(1)).getProvider("100");
        }
    }

    @Nested
    @DisplayName("Measurements")
    class Measurements {

        private EctMeasurementsDataBean reading(String type, String name, String value, Date observed, Date entered) {
            EctMeasurementsDataBean bean = new EctMeasurementsDataBean();
            bean.setType(type);
            bean.setTypeDisplayName(name);
            bean.setDataField(value);
            bean.setDateObservedAsDate(observed);
            bean.setDateEnteredAsDate(entered);
            return bean;
        }

        @Test
        @DisplayName("should answer NO_ACCESS without reading measurements when _measurement read is missing")
        void shouldReturnNoAccess_whenMeasurementReadMissing() {
            List<Integer> reads = new ArrayList<>();
            MeasurementBlockLoader loader = new MeasurementBlockLoader(security, demo -> {
                reads.add(demo);
                return List.of();
            });

            assertThat(loader.load(info, 2).status()).isEqualTo(BlockStatus.NO_ACCESS);
            assertThat(reads).isEmpty();
        }

        @Test
        @DisplayName("should list the latest reading of each type with its value, newest first, opening its history")
        void shouldListLatestPerType_newestFirst() {
            allow("_measurement");
            MeasurementBlockLoader loader = new MeasurementBlockLoader(security, demo -> List.of(
                    reading("WT", "Weight", "82", day(2024, 1, 1), null),
                    reading("BP", "Blood Pressure", "120/80", day(2025, 6, 1), null),
                    reading("A1C", "A1C", "6.1", null, day(2023, 3, 3))));

            RowBlockDto dto = loader.load(info, 2);

            assertThat(dto.items()).extracting(RowBlockDto.Row::title, RowBlockDto.Row::value, RowBlockDto.Row::date)
                    .containsExactly(
                            org.assertj.core.groups.Tuple.tuple("Blood Pressure", "120/80", "2025-06-01"),
                            org.assertj.core.groups.Tuple.tuple("Weight", "82", "2024-01-01"),
                            org.assertj.core.groups.Tuple.tuple("A1C", "6.1", "2023-03-03"));
            assertThat(dto.items().get(0).path())
                    .isEqualTo("/encounter/oscarMeasurements/SetupDisplayHistory?type=BP&demographicNo=2");
        }
    }

    @Nested
    @DisplayName("Consultations")
    class Consultations {

        private UserPropertyDAO userProperties;

        @BeforeEach
        void setUpProperties() {
            userProperties = mock(UserPropertyDAO.class);
        }

        private EctViewConsultationRequestsUtil requests(List<String> ids, List<String> services, List<String> specialists,
                                                         List<String> dates, List<String> statuses) {
            EctViewConsultationRequestsUtil util = new EctViewConsultationRequestsUtil();
            util.ids = ids;
            util.service = services;
            util.vSpecialist = specialists;
            util.date = dates;
            util.status = statuses;
            return util;
        }

        @Test
        @DisplayName("should answer NO_ACCESS without reading requests when _con read is missing")
        void shouldReturnNoAccess_whenConsultReadMissing() {
            List<Integer> reads = new ArrayList<>();
            ConsultationBlockLoader loader = new ConsultationBlockLoader(security, userProperties, (who, demo) -> {
                reads.add(demo);
                return null;
            });

            assertThat(loader.load(info, 2).status()).isEqualTo(BlockStatus.NO_ACCESS);
            assertThat(reads).isEmpty();
        }

        @Test
        @DisplayName("should answer ERROR, not an empty list, when the request read failed")
        void shouldAnswerError_whenRequestReadFailed() {
            allow("_con");
            ConsultationBlockLoader loader = new ConsultationBlockLoader(security, userProperties, (who, demo) -> null);

            assertThat(loader.load(info, 2).status()).isEqualTo(BlockStatus.ERROR);
        }

        @Test
        @DisplayName("should list in the legacy order and flag an old request overdue unless completed")
        void shouldFlagOverdue_unlessCompleted() {
            allow("_con");
            UserProperty threeMonths = new UserProperty();
            threeMonths.setValue("3");
            when(userProperties.getProp("999998", UserProperty.CONSULTATION_TIME_PERIOD_WARNING)).thenReturn(threeMonths);
            ConsultationBlockLoader loader = new ConsultationBlockLoader(security, userProperties, (who, demo) -> requests(
                    List.of("10", "11", "12"),
                    List.of("Cardiology", "Dermatology", "Neurology"),
                    List.of("FAKE-Heart, A", "N/A", "FAKE-Brain, B"),
                    List.of("2020-01-01", "2020-01-02", RowBlockDto.isoDay(daysFromNow(-5))),
                    List.of("1", "4", "1")));

            RowBlockDto dto = loader.load(info, 2);

            assertThat(dto.items()).extracting(RowBlockDto.Row::title)
                    .containsExactly("Neurology - FAKE-Brain, B", "Dermatology", "Cardiology - FAKE-Heart, A");
            assertThat(dto.items()).extracting(RowBlockDto.Row::flags)
                    .containsExactly(List.of(), List.of(), List.of(RowFlag.OVERDUE));
            assertThat(dto.items().get(2).path()).isEqualTo("/encounter/ViewRequest?de=2&requestId=10");
        }

        @Test
        @DisplayName("should give the service, consultant, status, urgency and appointment as row details")
        void shouldGiveDetails_forEachRequest() {
            allow("_con");
            EctViewConsultationRequestsUtil util = requests(List.of("10", "11"), List.of("Cardiology", "Dermatology"),
                    List.of("FAKE-Heart, A", "N/A"), List.of("2025-01-01", "2025-01-02"), List.of("2", "4"));
            util.urgency = List.of("1", "2");
            util.apptDate = List.of("2025-02-03", "N/A");
            ConsultationBlockLoader loader = new ConsultationBlockLoader(security, userProperties, (who, demo) -> util);

            RowBlockDto dto = loader.load(info, 2);

            assertThat(dto.items().get(1).details()).containsExactly(new RowBlockDto.Detail("service", "Cardiology"),
                    new RowBlockDto.Detail("consultant", "FAKE-Heart, A"), new RowBlockDto.Detail("consultStatus", "2"),
                    new RowBlockDto.Detail("urgency", "1"), new RowBlockDto.Detail("appointment", "2025-02-03"));
            assertThat(dto.items().get(0).details()).as("no consultant (N/A) and no appointment are left out")
                    .extracting(RowBlockDto.Detail::key).containsExactly("service", "consultStatus", "urgency");
        }
    }

    @Nested
    @DisplayName("Forms")
    class Forms {

        private EncounterForm form(String name, String table) {
            EncounterForm form = new EncounterForm();
            form.setFormName(name);
            form.setFormTable(table);
            return form;
        }

        @Test
        void shouldMatchXmlFormsByName_whenSeveralShareTheSameTable() {
            allow("_form");
            EncounterFormDao dao = mock(EncounterFormDao.class);
            when(dao.findAll()).thenReturn(List.of(form("First", "form"), form("Second", "form"),
                    form("AR1", "form"), form("AR2", "form")));
            when(dao.findLatestPatientFormId("form", "2", "First", false)).thenReturn("7");
            when(dao.findLatestPatientFormId("form", "2", "Second", false)).thenReturn("0");
            when(dao.findLatestPatientFormId("form", "2", "ar1_99_12", false)).thenReturn("8");
            when(dao.findLatestPatientFormId("form", "2", "ar2_99_08", false)).thenReturn("0");
            when(dao.findPatientHistory("form", "2", false)).thenReturn(List.of(
                    new EncounterFormDao.HistoryRow(8, 2, day(2025, 1, 1), day(2025, 1, 1)),
                    new EncounterFormDao.HistoryRow(7, 2, day(2024, 1, 1), day(2024, 1, 1))));
            RowBlockDto dto = new FormBlockLoader(security, dao).load(info, 2);
            assertThat(dto.items()).extracting(RowBlockDto.Row::title).containsExactly("AR1", "First");
            assertThat(dto.items()).extracting(RowBlockDto.Row::date).containsExactly("2025-01-01", "2024-01-01");
        }

        /**
         * FrmData.getShortcutFormValue opens AR1 in the latest AR2005 record, else the latest AR
         * record, and AR2 in the latest AR record, before their own XML rows; the row is dated by
         * the record the link opens.
         */
        @ParameterizedTest(name = "AR2005 record started: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("should date the old antenatal forms by the record their latest link opens")
        void shouldDateAntenatalForms_byTheRecordTheirShortcutOpens(boolean ar2005Started) {
            allow("_form");
            EncounterFormDao dao = mock(EncounterFormDao.class);
            when(dao.findAll()).thenReturn(List.of(form("AR1", "form"), form("AR2", "form")));
            when(dao.findByFormName("AR2005")).thenReturn(List.of(form("AR2005", "formONAREnhanced")));
            when(dao.findByFormName("AR")).thenReturn(List.of(form("AR", "formONAR")));
            when(dao.findLatestPatientFormId("form", "2", "ar1_99_12", false)).thenReturn("8");
            when(dao.findLatestPatientFormId("form", "2", "ar2_99_08", false)).thenReturn("9");
            when(dao.findPatientHistory("form", "2", false)).thenReturn(List.of(
                    new EncounterFormDao.HistoryRow(9, 2, day(2023, 1, 1), day(2023, 1, 1)),
                    new EncounterFormDao.HistoryRow(8, 2, day(2024, 1, 1), day(2024, 1, 1))));
            try (MockedStatic<EctFormData> forms = mockStatic(EctFormData.class)) {
                forms.when(() -> EctFormData.getShortcutLatestPatientForm("2", "formONAREnhanced")).thenReturn(ar2005Started
                        ? new EctFormData.PatientForm("AR2005", 31, 2, day(2026, 3, 1), day(2026, 3, 3)) : null);
                forms.when(() -> EctFormData.getShortcutLatestPatientForm("2", "formONAR"))
                        .thenReturn(new EctFormData.PatientForm("AR", 21, 2, day(2025, 6, 1), day(2025, 6, 6)));

                RowBlockDto dto = new FormBlockLoader(security, dao).load(info, 2);

                assertThat(dto.items()).extracting(RowBlockDto.Row::title).containsExactly("AR1", "AR2");
                assertThat(dto.items()).extracting(RowBlockDto.Row::date)
                        .containsExactly(ar2005Started ? "2026-03-03" : "2025-06-06", "2025-06-06");
            }
        }

        @Test
        @DisplayName("should date an old antenatal form by its own XML row when no newer record is started")
        void shouldDateAntenatalForm_byItsOwnRowWhenNoNewerRecordExists() {
            allow("_form");
            EncounterFormDao dao = mock(EncounterFormDao.class);
            when(dao.findAll()).thenReturn(List.of(form("AR1", "form")));
            when(dao.findByFormName("AR2005")).thenReturn(List.of(form("AR2005", "formONAREnhanced")));
            when(dao.findByFormName("AR")).thenReturn(List.of(form("AR", "formONAR")));
            when(dao.findLatestPatientFormId("form", "2", "ar1_99_12", false)).thenReturn("8");
            when(dao.findPatientHistory("form", "2", false)).thenReturn(List.of(
                    new EncounterFormDao.HistoryRow(8, 2, day(2024, 1, 1), day(2024, 1, 1))));
            try (MockedStatic<EctFormData> forms = mockStatic(EctFormData.class)) {
                RowBlockDto dto = new FormBlockLoader(security, dao).load(info, 2);

                assertThat(dto.items()).extracting(RowBlockDto.Row::date).containsExactly("2024-01-01");
                forms.verify(() -> EctFormData.getShortcutLatestPatientForm("2", "formONAREnhanced"));
                forms.verify(() -> EctFormData.getShortcutLatestPatientForm("2", "formONAR"));
            }
        }

        @Test
        @DisplayName("should list each started form by its latest row, most recent first, flagging a requisition without a report")
        void shouldListStartedForms_mostRecentFirst() {
            allow("_form");
            Map<String, EctFormData.PatientForm> latest = Map.of(
                    "formRourke", new EctFormData.PatientForm("Rourke", 5, 2, day(2024, 1, 1), day(2024, 2, 2)),
                    FormBlockLoader.LAB_REQUISITION_TABLE,
                    new EctFormData.PatientForm("Lab Req", 7, 2, day(2025, 1, 1), day(2025, 3, 3)));
            FormBlockLoader loader = new FormBlockLoader(security, new FormBlockLoader.FormReads() {
                @Override
                public List<EncounterForm> encounterForms() {
                    return List.of(form("Rourke 2017", "formRourke"), form("Lab Req 2007", FormBlockLoader.LAB_REQUISITION_TABLE),
                            form("Never started", "formUnused"), form("Link only", ""));
                }

                @Override
                public EctFormData.PatientForm latestPatientForm(String demographicNo, String table, String formName) {
                    assertThat(demographicNo).isEqualTo("2");
                    return latest.get(table);
                }

                @Override
                public boolean hasLabReport(String requisitionFormId) {
                    return false;
                }
            });

            RowBlockDto dto = loader.load(info, 2);

            assertThat(dto.items()).extracting(RowBlockDto.Row::title).containsExactly("Lab Req 2007", "Rourke 2017");
            assertThat(dto.items().get(0).flags()).containsExactly(RowFlag.NO_REPORT);
            assertThat(dto.items().get(0).date()).isEqualTo("2025-03-03");
            assertThat(dto.items().get(1).flags()).isEmpty();
            assertThat(dto.items().get(1).path())
                    .isEqualTo("/form/forwardshortcutname?formname=Rourke+2017&demographic_no=2&formId=latest");
        }

        @Test
        @DisplayName("should answer NO_ACCESS when _form read is missing")
        void shouldReturnNoAccess_whenFormReadMissing() {
            FormBlockLoader loader = new FormBlockLoader(security, mock(FormBlockLoader.FormReads.class));

            assertThat(loader.load(info, 2).status()).isEqualTo(BlockStatus.NO_ACCESS);
        }
    }

    @Nested
    @DisplayName("eForms")
    class EForms {

        private final List<LoggedInInfo> loginsChecked = new ArrayList<>();

        private EFormData eform(int id, String name, String subject, String roleType, boolean latestOnly) {
            EFormData form = new EFormData();
            form.setId(id);
            form.setFormName(name);
            form.setSubject(subject);
            form.setRoleType(roleType);
            form.setShowLatestFormOnly(latestOnly);
            form.setFormDate(day(2025, 1, id));
            return form;
        }

        private EFormBlockLoader loader(List<EFormData> current, Set<Integer> latestIds) {
            return new EFormBlockLoader(security, new EFormBlockLoader.EFormReads() {
                @Override
                public List<EFormData> currentEForms(int demographicNo) {
                    return current;
                }

                @Override
                public List<EFormData> allowedFor(List<EFormData> forms, LoggedInInfo login) {
                    loginsChecked.add(login);
                    // Stands in for the legacy role check: a role type is visible only to this login.
                    return forms.stream().filter(f -> f.getRoleType() == null || login == info).toList();
                }

                @Override
                public boolean isLatestOfShowLatestOnly(Integer fdid) {
                    return latestIds.contains(fdid);
                }
            });
        }

        @Test
        @DisplayName("should filter by the login's roles and drop superseded show-latest-only copies")
        void shouldFilterByRoles_andDropSupersededCopies() {
            allow("_eform");
            EFormBlockLoader loader = loader(List.of(
                    eform(1, "Intake", "FAKE visit", null, false),
                    eform(2, "Restricted", "FAKE note", "doctor", false),
                    eform(3, "Latest only", "old", null, true),
                    eform(4, "Latest only", "new", null, true)), Set.of(4));

            RowBlockDto dto = loader.load(info, 2);

            assertThat(loginsChecked).containsExactly(info);
            assertThat(dto.items()).extracting(RowBlockDto.Row::title)
                    .containsExactly("Intake: FAKE visit", "Restricted: FAKE note", "Latest only: new");
            assertThat(dto.items().get(0).path()).isEqualTo("/eform/efmshowform_data?fdid=1");
            assertThat(dto.items().get(0).date()).isEqualTo("2025-01-01");
            assertThat(dto.items().get(0).details()).as("the form and its subject show on hover")
                    .containsExactly(new RowBlockDto.Detail("form", "Intake"), new RowBlockDto.Detail("subject", "FAKE visit"));
        }

        @Test
        @DisplayName("should filter as the legacy box does, by the provider number and live active roles")
        void shouldFilterByLiveRoles_asTheLegacyBox() {
            Secuserrole doctor = new Secuserrole();
            doctor.setRoleName("doctor");
            when(security.getRoles(info)).thenReturn(List.of(doctor));
            List<EFormData> forms = List.of(eform(2, "Restricted", "FAKE note", "doctor", false));
            List<EFormData> allowed = List.of(eform(1, "Intake", "FAKE visit", null, false));
            try (MockedStatic<EctDisplayEForm2Action> box = mockStatic(EctDisplayEForm2Action.class)) {
                box.when(() -> EctDisplayEForm2Action.filterRoles(forms, "999998", List.of("doctor"))).thenReturn(allowed);

                assertThat(new EFormBlockLoader.LegacyEFormReads(security).allowedFor(forms, info)).isSameAs(allowed);
            }
        }

        @Test
        @DisplayName("should leave role-restricted eForms out for a login without a provider number")
        void shouldFailClosed_withoutProviderNumber() {
            when(info.getLoggedInProviderNo()).thenReturn(null);
            List<EFormData> forms = List.of(eform(1, "Intake", "FAKE visit", null, false),
                    eform(2, "Restricted", "FAKE note", "doctor", false));

            assertThat(new EFormBlockLoader.LegacyEFormReads(security).allowedFor(forms, info))
                    .extracting(EFormData::getFormName).containsExactly("Intake");
        }

        @Test
        @DisplayName("should answer NO_ACCESS without listing eForms when _eform read is missing")
        void shouldReturnNoAccess_whenEformReadMissing() {
            EFormBlockLoader loader = loader(List.of(eform(1, "Intake", "FAKE visit", null, false)), Set.of());

            assertThat(loader.load(new ChartSpaceBlockContext(info, 2)).status())
                    .isEqualTo(BlockStatus.NO_ACCESS);
            assertThat(loginsChecked).isEmpty();
        }
    }
}
