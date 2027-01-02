/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.hl7.handlers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Proxy;
import java.text.SimpleDateFormat;
import java.util.List;
import java.util.stream.Stream;

import ca.uhn.hl7v2.HL7Exception;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.OtherIdDAO;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.OtherId;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * PHS/STAR appointment messages (SIU S12 to S15) in every HL7 version the handler accepts. HAPI files
 * the patient, visit and resource segments in groups for the versions it has a SIU structure for, and
 * leaves the message flat for the others; both layouts carry the same appointment.
 */
@Tag("unit")
@Tag("hl7")
@Tag("appointment")
@DisplayName("PhsStarHandler appointment messages")
class PhsStarHandlerAppointmentUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 731;
    private static final int APPOINTMENT = 5501;
    private static final String PROVIDER = "999998";
    private static final List<String> VERSIONS =
            List.of("2.1", "2.2", "2.3", "2.3.1", "2.4", "2.5", "2.5.1", "2.6", "2.7");

    private DemographicDao demographicDao;
    private OscarAppointmentDao appointmentDao;
    private AppointmentArchiveDao archiveDao;
    private ProviderPreferenceDao preferenceDao;
    private MockedStatic<OtherIdManager> otherIds;
    private PhsStarHandler handler;

    static Stream<String> versions() {
        return VERSIONS.stream();
    }

    static Stream<Arguments> versionsWithRescheduleEvents() {
        return VERSIONS.stream().flatMap(version ->
                Stream.of(Arguments.of(version, "S13"), Arguments.of(version, "S14")));
    }

    /** The order of the standard's structure, the order of its own S13 example, and one RGS for each resource. */
    private static final List<String> RESOURCE_ORDERS = List.of("RGS AIS AIL AIP", "RGS AIP AIL", "RGS AIP AIL AIS",
            "RGS AIP RGS AIL", "RGS AIL RGS AIP", "RGS AIS RGS AIL AIP", "RGS AIS RGS AIP RGS AIL");

    static Stream<Arguments> versionsWithResourceOrders() {
        return VERSIONS.stream().flatMap(version ->
                RESOURCE_ORDERS.stream().map(order -> Arguments.of(version, order)));
    }

    /** An appointment on 29 December 2026 at 10:00 for 30 minutes; PV1-50 holds {@code visit}. */
    private static String message(String version, String event, String patientIds, String visit) {
        return appointment(version, event, patient(patientIds) + visit(visit) + resources("RGS AIS AIL AIP"));
    }

    private static String appointment(String version, String event, String segments) {
        return "MSH|^~\\&|TEST|CLINIC|CARLOS|CLINIC|202610011000||SIU^" + event + "|FAKE-CTRL-1|P|" + version + "\r"
                + "SCH|1|FAKE-PLACER~FAKE-BOOKING|||UNIT^FAKE Unit||FAKE knee review|FUP^Follow up|30|MIN|^^^202612291000\r"
                + segments;
    }

    private static String patient(String patientIds) {
        return "PID|1||" + patientIds + "||FAKE-SYNTHETIC^Patient||19800102|F|||1 FAKE Street^^Testville^ON^A1A 1A1^CAN"
                + "||4165550100|4165550101||||FAKE-ACC^^^TEST^AN\r";
    }

    private static String visit(String visit) {
        return "PV1|1|O" + "|".repeat(48) + visit + "\r";
    }

    private static String resources(String order) {
        StringBuilder segments = new StringBuilder();
        for (String name : order.split(" ")) {
            segments.append(switch (name) {
                case "RGS" -> "RGS|1";
                case "AIS" -> "AIS|1||FAKE-PROC^FAKE procedure|202612291000";
                case "AIL" -> "AIL|1||^^^^^^^^FAKE Room 4";
                case "AIP" -> "AIP|1||FAKE-STAR-77^FAKE-Doctor^Synthetic";
                default -> throw new IllegalArgumentException(name);
            }).append('\r');
        }
        return segments.toString();
    }

    @BeforeEach
    void setUp() {
        demographicDao = createAndRegisterMock(DemographicDao.class);
        appointmentDao = createAndRegisterMock(OscarAppointmentDao.class);
        archiveDao = createAndRegisterMock(AppointmentArchiveDao.class);
        preferenceDao = createAndRegisterMock(ProviderPreferenceDao.class);
        ProviderDao providerDao = createAndRegisterMock(ProviderDao.class);
        ProgramDao programDao = createAndRegisterMock(ProgramDao.class);
        createAndRegisterMock(AdmissionDao.class);
        DemographicExtDao demographicExtDao = createAndRegisterMock(DemographicExtDao.class);
        DemographicArchiveDao demographicArchiveDao = createAndRegisterMock(DemographicArchiveDao.class);
        DemographicExtArchiveDao demographicExtArchiveDao = createAndRegisterMock(DemographicExtArchiveDao.class);
        PhoneOriginalDao phoneOriginalDao = createAndRegisterMock(PhoneOriginalDao.class);
        PlatformTransactionManager transactions = createAndRegisterMock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setLastName("FAKE-SYNTHETIC");
        patient.setFirstName("Patient");
        when(demographicDao.getClientsByChartNo("FAKE-MRN-731")).thenReturn(List.of(patient));
        when(demographicDao.getClientByDemographicNo(PATIENT)).thenReturn(patient);
        when(providerDao.getProvider(PROVIDER)).thenReturn(new Provider(PROVIDER));

        registerMock(OtherIdDAO.class, currentOtherIdDao());
        otherIds = mockStatic(OtherIdManager.class);
        otherIds.when(() -> OtherIdManager.searchTable(OtherIdManager.PROVIDER, "STAR", "FAKE-STAR-77"))
                .thenReturn(new OtherId(OtherIdManager.PROVIDER, Integer.parseInt(PROVIDER), "STAR", "FAKE-STAR-77"));
        handler = new PhsStarHandler(demographicDao, appointmentDao, archiveDao, providerDao, programDao,
                transactions, demographicExtDao, demographicArchiveDao, demographicExtArchiveDao,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao.class),
                phoneOriginalDao, preferenceDao);
    }

    @AfterEach
    void tearDown() {
        otherIds.close();
    }

    /** OtherIdManager keeps the DAO it finds while it is loaded, and later tests register their own. */
    private static OtherIdDAO currentOtherIdDao() {
        return (OtherIdDAO) Proxy.newProxyInstance(OtherIdDAO.class.getClassLoader(), new Class<?>[] {OtherIdDAO.class},
                (proxy, method, arguments) -> method.invoke(SpringUtils.getBean(OtherIdDAO.class), arguments));
    }

    private Appointment booked(String key, String number) {
        Appointment appointment = new Appointment();
        appointment.setId(APPOINTMENT);
        appointment.setDemographicNo(PATIENT);
        appointment.setStatus("t");
        // The handler looks the appointment up by an int and by an Integer: two methods of the DAO.
        when(appointmentDao.find(APPOINTMENT)).thenReturn(appointment);
        when(appointmentDao.find(Integer.valueOf(APPOINTMENT))).thenReturn(appointment);
        otherIds.when(() -> OtherIdManager.searchTable(OtherIdManager.APPOINTMENT, key, number))
                .thenReturn(new OtherId(OtherIdManager.APPOINTMENT, APPOINTMENT, key, number));
        return appointment;
    }

    private void receive(String message) throws Exception {
        LoggedInInfo actor = new LoggedInInfo();
        actor.setLoggedInProvider(new Provider(PROVIDER));
        handler.init(message, actor, "127.0.0.1");
    }

    private void numberNewAppointments() {
        doAnswer(invocation -> {
            invocation.<Appointment>getArgument(0).setId(APPOINTMENT);
            return null;
        }).when(appointmentDao).persist(any());
    }

    private static void assertDetails(Appointment appointment) {
        SimpleDateFormat time = new SimpleDateFormat("HH:mm");
        assertThat(new SimpleDateFormat("yyyy-MM-dd").format(appointment.getAppointmentDate())).isEqualTo("2026-12-29");
        assertThat(time.format(appointment.getStartTime())).isEqualTo("10:00");
        assertThat(time.format(appointment.getEndTime())).isEqualTo("10:29");
        assertThat(appointment.getProviderNo()).isEqualTo(PROVIDER);
        assertThat(appointment.getLocation()).isEqualTo("FAKE Room 4");
        assertThat(appointment.getType()).isEqualTo("Follow up");
        assertThat(appointment.getReason()).isEqualTo("FAKE knee review");
        assertThat(appointment.getDemographicNo()).isEqualTo(PATIENT);
    }

    @ParameterizedTest(name = "HL7 {0}")
    @MethodSource("versions")
    void shouldBookTheAppointment_forEachVersion(String version) throws Exception {
        numberNewAppointments();

        receive(message(version, "S12", "FAKE-MRN-731^^^TEST^MR~FAKE-TMP^^^TEST^TAN", ""));

        ArgumentCaptor<Appointment> saved = ArgumentCaptor.forClass(Appointment.class);
        verify(appointmentDao).persist(saved.capture());
        assertDetails(saved.getValue());
        assertThat(saved.getValue().getStatus()).isEqualTo("t");
        otherIds.verify(() -> OtherIdManager.saveIdAppointment(APPOINTMENT, "patbooking_id", "FAKE-BOOKING"));
        otherIds.verify(() -> OtherIdManager.saveIdAppointment(APPOINTMENT, "TAN", "FAKE-TMP"));
        otherIds.verify(() -> OtherIdManager.saveIdAppointment(APPOINTMENT, "AN", "FAKE-ACC"));
        assertThat(handler.getProcedureName()).isEqualTo("FAKE-PROC");
    }

    @ParameterizedTest(name = "HL7 {0}")
    @MethodSource("versions")
    void shouldCreateThePatientFromTheMessage_forEachVersion(String version) throws Exception {
        numberNewAppointments();
        Demographic[] stored = new Demographic[1];
        doAnswer(invocation -> {
            stored[0] = invocation.getArgument(0);
            stored[0].setDemographicNo(PATIENT);
            return null;
        }).when(demographicDao).saveClient(any());

        receive(message(version, "S12", "FAKE-NEW-1^^^TEST^MR~9000000001^^^ON^JHN^^^20300131^^AB", ""));

        verify(appointmentDao).persist(any());
        assertThat(stored[0].getLastName()).isEqualTo("FAKE-SYNTHETIC");
        assertThat(stored[0].getFirstName()).isEqualTo("Patient");
        assertThat(stored[0].getSex()).isEqualTo("F");
        assertThat(stored[0].getFormattedDob()).isEqualTo("1980-01-02");
        assertThat(stored[0].getAddress()).contains("1 FAKE Street");
        assertThat(stored[0].getCity()).isEqualTo("Testville");
        assertThat(stored[0].getPhone()).contains("555");
        assertThat(stored[0].getPhone2()).contains("555");
        assertThat(stored[0].getChartNo()).isEqualTo("FAKE-NEW-1");
        assertThat(stored[0].getHin()).isEqualTo("9000000001");
        assertThat(stored[0].getVer()).isEqualTo("AB");
        assertThat(stored[0].getHcRenewDate()).isNotNull();
    }

    @ParameterizedTest(name = "HL7 {0}, {1}")
    @MethodSource("versionsWithRescheduleEvents")
    void shouldMoveTheAppointment_forEachVersion(String version, String event) throws Exception {
        Appointment appointment = booked("AN", "FAKE-ACC");

        receive(message(version, event, "FAKE-MRN-731^^^TEST^MR", ""));

        verify(archiveDao).archiveAppointment(appointment);
        verify(appointmentDao).merge(appointment);
        assertDetails(appointment);
    }

    @ParameterizedTest(name = "HL7 {0}, {1}")
    @MethodSource("versionsWithResourceOrders")
    void shouldBookTheAppointment_whateverTheOrderOfTheResources(String version, String order) throws Exception {
        numberNewAppointments();

        receive(appointment(version, "S12", patient("FAKE-MRN-731^^^TEST^MR") + visit("") + resources(order)));

        ArgumentCaptor<Appointment> saved = ArgumentCaptor.forClass(Appointment.class);
        verify(appointmentDao).persist(saved.capture());
        assertDetails(saved.getValue());
        assertThat(handler.getProcedureName()).isEqualTo(order.contains("AIS") ? "FAKE-PROC" : "");
    }

    @ParameterizedTest(name = "HL7 {0}, {1}")
    @MethodSource("versionsWithResourceOrders")
    void shouldMoveTheAppointment_whateverTheOrderOfTheResources(String version, String order) throws Exception {
        Appointment appointment = booked("AN", "FAKE-ACC");
        appointment.setLocation("FAKE old room");

        receive(appointment(version, "S13", patient("FAKE-MRN-731^^^TEST^MR") + visit("") + resources(order)));

        verify(appointmentDao).merge(appointment);
        assertDetails(appointment);
    }

    @ParameterizedTest(name = "HL7 {0}")
    @MethodSource("versions")
    void shouldUseTheFirstResourceOfEachKind_whenTheMessageHasSeveral(String version) throws Exception {
        numberNewAppointments();

        receive(appointment(version, "S12", patient("FAKE-MRN-731^^^TEST^MR") + visit("")
                + resources("RGS AIP AIL AIS")
                + "AIL|2||^^^^^^^^FAKE Room 5\rAIP|2||FAKE-STAR-78^FAKE-Nurse\r"
                + "RGS|2\rAIS|1||FAKE-PROC-2\rAIL|1||^^^^^^^^FAKE Room 6\rAIP|1||FAKE-STAR-79^FAKE-Nurse\r"));

        ArgumentCaptor<Appointment> saved = ArgumentCaptor.forClass(Appointment.class);
        verify(appointmentDao).persist(saved.capture());
        assertDetails(saved.getValue());
        assertThat(handler.getProcedureName()).isEqualTo("FAKE-PROC");
    }

    @ParameterizedTest(name = "HL7 {0}")
    @MethodSource("versions")
    void shouldCancelTheAppointment_byTheAccountNumberOfThePatient(String version) throws Exception {
        Appointment appointment = booked("AN", "FAKE-ACC");

        receive(message(version, "S15", "FAKE-MRN-731^^^TEST^MR", ""));

        verify(archiveDao).archiveAppointment(appointment);
        verify(appointmentDao).merge(appointment);
        assertThat(appointment.getStatus()).isEqualTo("C");
    }

    @ParameterizedTest(name = "HL7 {0}")
    @MethodSource("versions")
    void shouldCancelTheAppointment_byTheTemporaryAccountNumberOfTheVisit(String version) throws Exception {
        Appointment appointment = booked("TAN", "FAKE-VISIT");

        receive(message(version, "S15", "FAKE-MRN-731^^^TEST^MR", "FAKE-VISIT^^^TEST^TAN"));

        verify(appointmentDao).merge(appointment);
        verify(appointmentDao, never()).persist(any());
        assertThat(appointment.getStatus()).isEqualTo("C");
    }

    @ParameterizedTest(name = "HL7 {0}")
    @MethodSource("versions")
    void shouldCancelTheAppointment_whenTheVisitComesBeforeThePatient(String version) throws Exception {
        Appointment appointment = booked("TAN", "FAKE-VISIT");

        receive(appointment(version, "S15", visit("FAKE-VISIT^^^TEST^TAN") + patient("FAKE-MRN-731^^^TEST^MR")
                + resources("RGS AIS AIL AIP")));

        verify(appointmentDao).merge(appointment);
        assertThat(appointment.getStatus()).isEqualTo("C");
    }

    @Test
    void shouldFindTheAppointmentByTheAccountNumber_whenAPatientMessageSendsTheVisitOutOfPlace() throws Exception {
        Appointment appointment = booked("AN", "FAKE-ACC");

        receive("MSH|^~\\&|TEST|CLINIC|CARLOS|CLINIC|202610011000||ADT^A03|FAKE-CTRL-1|P|2.3\rEVN|A03|202610011000\r"
                + patient("FAKE-MRN-731^^^TEST^MR") + "DG1|1\r" + visit("FAKE-UNKNOWN-VISIT^^^TEST^TAN"));

        verify(appointmentDao).merge(appointment);
        assertThat(appointment.getStatus()).isEqualTo("E");
    }

    /** What a sender that states no length puts in SCH-9: nothing, the null of HL7, or 0. */
    @ParameterizedTest(name = "SCH-9 [{0}]")
    @ValueSource(strings = {"", "\"\"", "0"})
    void shouldBookOneSlotOfTheProvider_whenTheMessageStatesNoDuration(String duration) throws Exception {
        numberNewAppointments();
        slotsOf(20);

        receive(lasting(duration, message("2.4", "S12", "FAKE-MRN-731^^^TEST^MR", "")));

        ArgumentCaptor<Appointment> saved = ArgumentCaptor.forClass(Appointment.class);
        verify(appointmentDao).persist(saved.capture());
        assertThat(new SimpleDateFormat("HH:mm").format(saved.getValue().getEndTime())).isEqualTo("10:19");
    }

    @Test
    void shouldMoveToOneSlotOfTheProvider_whenTheMessageStatesNoDuration() throws Exception {
        Appointment appointment = booked("AN", "FAKE-ACC");
        slotsOf(20);

        receive(lasting("0", message("2.4", "S13", "FAKE-MRN-731^^^TEST^MR", "")));

        verify(appointmentDao).merge(appointment);
        assertThat(new SimpleDateFormat("HH:mm").format(appointment.getEndTime())).isEqualTo("10:19");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"S12", "S13"})
    void shouldRefuseANegativeDuration_beforeAnythingIsStored(String event) {
        booked("AN", "FAKE-ACC");

        assertThatThrownBy(() -> receive(lasting("-20", message("2.4", event, "FAKE-MRN-731^^^TEST^MR", ""))))
                .isInstanceOf(HL7Exception.class).hasMessageNotContaining("FAKE");

        verify(appointmentDao, never()).persist(any());
        verify(appointmentDao, never()).merge(any());
        verify(archiveDao, never()).archiveAppointment(any());
    }

    @Test
    void shouldStoreNoNewPatient_whenTheDurationIsNegative() {
        doAnswer(invocation -> {
            invocation.<Demographic>getArgument(0).setDemographicNo(PATIENT);
            return null;
        }).when(demographicDao).saveClient(any());

        assertThatThrownBy(() -> receive(lasting("-20", message("2.4", "S12", "FAKE-NEW-1^^^TEST^MR", ""))))
                .isInstanceOf(HL7Exception.class);

        verify(demographicDao, never()).saveClient(any());
    }

    private static String lasting(String duration, String message) {
        assertThat(message).contains("|30|MIN|");
        return message.replace("|30|MIN|", "|" + duration + "|MIN|");
    }

    private void slotsOf(int minutes) {
        ProviderPreference preference = new ProviderPreference();
        preference.setEveryMin(minutes);
        when(preferenceDao.find(PROVIDER)).thenReturn(preference);
    }

    static Stream<Arguments> versionsWithChangeEvents() {
        return VERSIONS.stream().flatMap(version -> Stream.of("S13", "S14", "S15").map(event -> Arguments.of(version, event)));
    }

    @ParameterizedTest(name = "HL7 {0}, {1}")
    @MethodSource("versionsWithChangeEvents")
    void shouldFail_whenNoAppointmentMatchesTheChange(String version, String event) {
        assertThatThrownBy(() -> receive(message(version, event, "FAKE-MRN-731^^^TEST^MR", "")))
                .isInstanceOf(HL7Exception.class).hasMessageNotContaining("FAKE");

        verify(appointmentDao, never()).merge(any());
        otherIds.verify(() -> OtherIdManager.searchTable(OtherIdManager.APPOINTMENT, "AN", "FAKE-ACC"));
    }

    @ParameterizedTest(name = "HL7 {0}, {1}")
    @MethodSource("versionsWithChangeEvents")
    void shouldFail_whenTheMatchedAppointmentNoLongerExists(String version, String event) {
        booked("AN", "FAKE-ACC");
        when(appointmentDao.find(APPOINTMENT)).thenReturn(null);
        when(appointmentDao.find(Integer.valueOf(APPOINTMENT))).thenReturn(null);

        assertThatThrownBy(() -> receive(message(version, event, "FAKE-MRN-731^^^TEST^MR", "")))
                .isInstanceOf(HL7Exception.class);
    }
}
