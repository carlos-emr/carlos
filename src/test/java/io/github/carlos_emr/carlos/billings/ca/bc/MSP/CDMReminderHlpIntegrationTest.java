/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillingDates;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingCdmServiceCodesDao;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO.ReminderDates;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO.CdmPatientRow;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingCdmServiceCodes;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.support.IntegrationTestSeedService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** The job polls every few minutes. What it leaves behind is checked on real tickler rows. */
@Tag("integration")
@Tag("tickler")
@Transactional
@DisplayName("BC chronic-disease reminders over several polls")
class CDMReminderHlpIntegrationTest extends CarlosTestBase {

    private static final String DOCTOR = "999998";
    private static final String COLLEAGUE = "999999";
    private static final int DIABETIC = 880401;
    private static final int CARDIAC = 880402;
    private static final String DIABETES_DUE = "SERVICE CODE 14050 - Never billed for this patient";
    private static final String HEART_FAILURE_DUE = "SERVICE CODE 14051 - Never billed for this patient";

    @Autowired private TicklerManager ticklers;
    @Autowired private BillingmasterDAO persistedBills;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;

    private BillingmasterDAO bills = mock(BillingmasterDAO.class);
    private final List<CdmPatientRow> registry = new ArrayList<>();
    private final LoggedInInfo system = new LoggedInInfo();

    @BeforeEach
    void registerPatients() {
        for (String provider : List.of("-1", DOCTOR, COLLEAGUE)) {
            IntegrationTestSeedService.ensureProviderExists(entityManager, provider);
        }
        for (int patient : List.of(DIABETIC, CARDIAC)) {
            IntegrationTestSeedService.ensureDemographicExists(entityManager, patient);
        }
        registry.add(new CdmPatientRow(String.valueOf(DIABETIC), DOCTOR, "250"));
        registry.add(new CdmPatientRow(String.valueOf(CARDIAC), DOCTOR, "428"));
        Provider job = new Provider();
        job.setProviderNo("-1");
        system.setLoggedInProvider(job);
    }

    /** One round of the job, with the given setting of {@code CDM_ALERTS}. */
    private void poll(String... configuredCodes) throws Exception {
        pollWithRegistry(List.copyOf(registry), configuredCodes);
    }

    private void pollWithRegistry(List<CdmPatientRow> patients, String... configuredCodes) throws Exception {
        BillingCdmServiceCodesDao codes = mock(BillingCdmServiceCodesDao.class);
        when(codes.findAll()).thenReturn(List.of(new BillingCdmServiceCodes("250", "14050"),
                new BillingCdmServiceCodes("428", "14051")));
        DxresearchDAO diagnoses = mock(DxresearchDAO.class);
        when(diagnoses.findActiveCdmPatients(anyList())).thenReturn(patients);
        try (MockedStatic<SpringUtils> beans = mockStatic(SpringUtils.class, CALLS_REAL_METHODS)) {
            beans.when(() -> SpringUtils.getBean(BillingCdmServiceCodesDao.class)).thenReturn(codes);
            beans.when(() -> SpringUtils.getBean(DxresearchDAO.class)).thenReturn(diagnoses);
            beans.when(() -> SpringUtils.getBean(BillingmasterDAO.class)).thenReturn(bills);
            beans.when(() -> SpringUtils.getBean(TicklerManager.class)).thenReturn(ticklers);
            new CDMReminderHlp().manageCDMTicklers(system, "-1", configuredCodes);
        }
        entityManager.flush();
        entityManager.clear();
    }

    private void bill(int patient, String serviceCode, LocalDate serviceDate) {
        ReminderDates line = legacyBill(serviceDate == null ? null : serviceDate.format(DateTimeFormatter.BASIC_ISO_DATE));
        when(bills.findReminderDates(patient, serviceCode)).thenReturn(List.of(line));
    }

    private static Date at(LocalDate day, int hour, int minute) {
        return Date.from(day.atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant());
    }

    private static ReminderDates legacyBill(String serviceDate) {
        return new ReminderDates(serviceDate, null);
    }

    private void saveLine(String stored, int invoiceNo, String status) {
        Billingmaster line = new Billingmaster();
        line.setServiceDate(stored);
        line.setBillingNo(invoiceNo);
        line.setDemographicNo(DIABETIC);
        line.setBillingCode("14050");
        line.setBillingstatus(status);
        entityManager.persist(line);
    }

    private int invoiceLine(String stored, int invoicePatient, LocalDate day) {
        Billing invoice = new Billing();
        invoice.setProviderNo(DOCTOR);
        invoice.setDemographicNo(invoicePatient);
        invoice.setBillingDate(day == null ? null : java.sql.Date.valueOf(day));
        entityManager.persist(invoice);
        saveLine(stored, invoice.getId(), "A");
        return invoice.getId();
    }

    /** Every reminder ever made for the two patients, oldest first. */
    private List<Tickler> reminders() {
        return entityManager.createQuery("select t from Tickler t where t.demographicNo in (:patients) order by t.id",
                Tickler.class).setParameter("patients", List.of(DIABETIC, CARDIAC)).getResultList();
    }

    @Test
    @DisplayName("a reminder that is still right stays the same row, poll after poll")
    void shouldLeaveTheReminderAlone_whileItIsStillRight() throws Exception {
        poll("250", "428");
        List<Integer> made = reminders().stream().map(Tickler::getId).toList();

        for (int round = 0; round < 4; round++) {
            poll("250", "428");
        }

        assertThat(made).hasSize(2);
        assertThat(reminders()).extracting(Tickler::getId, Tickler::getStatus).containsExactly(
                tuple(made.get(0), Tickler.STATUS.A), tuple(made.get(1), Tickler.STATUS.A));
    }

    @Test
    @DisplayName("a missing registry leaves the existing reminders open")
    void shouldKeepReminders_whenRegistryLookupReturnsNull() throws Exception {
        poll("250");
        int made = reminders().getFirst().getId();

        pollWithRegistry(null, "250");

        assertThat(reminders()).extracting(Tickler::getId, Tickler::getStatus)
                .containsExactly(tuple(made, Tickler.STATUS.A));
    }

    @Test
    @DisplayName("only the reminder of a service that was billed meanwhile is closed")
    void shouldCloseTheReminder_whenTheServiceWasBilled() throws Exception {
        poll("250", "428");
        bill(DIABETIC, "14050", LocalDate.now());

        poll("250", "428");

        assertThat(reminders()).extracting(Tickler::getMessage, Tickler::getStatus).containsExactly(
                tuple(DIABETES_DUE, Tickler.STATUS.D), tuple(HEART_FAILURE_DUE, Tickler.STATUS.A));
    }

    @Test
    @DisplayName("a malformed service date leaves the latest readable bill and the next patient in the poll")
    void shouldUseTheLatestReadableBill_whenOneDateIsMalformed() throws Exception {
        LocalDate lastBilled = LocalDate.now().minusDays(400);
        ReminderDates last = legacyBill(lastBilled.format(DateTimeFormatter.BASIC_ISO_DATE));
        ReminderDates older = legacyBill(lastBilled.minusDays(30).format(DateTimeFormatter.BASIC_ISO_DATE));
        ReminderDates today = legacyBill(LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE));
        when(bills.findReminderDates(DIABETIC, "14050"))
                .thenReturn(List.of(legacyBill("bad-date"), last, older))
                .thenReturn(List.of(today, legacyBill(""), last));

        poll("250", "428");
        assertThat(reminders()).extracting(Tickler::getMessage)
                .containsExactly(lastBilledOn(lastBilled), HEART_FAILURE_DUE);

        poll("250", "428");
        assertThat(reminders()).extracting(Tickler::getMessage, Tickler::getStatus).containsExactly(
                tuple(lastBilledOn(lastBilled), Tickler.STATUS.D), tuple(HEART_FAILURE_DUE, Tickler.STATUS.A));
    }

    @ParameterizedTest
    @ValueSource(strings = {"uuuu/M/d", "uuuu-M-d", "uuuu.M.d", "uu/M/d", "uu-MM-dd", "uuMMdd"})
    @DisplayName("a recent Adjust Bill date supersedes an earlier compact date")
    void shouldUseTheRecentServiceDate_whenAnAdjustedBillKeptTheTypedDate(String format) throws Exception {
        LocalDate today = LocalDate.now();
        LocalDate januaryFifth = today.withDayOfYear(5);
        LocalDate recent = januaryFifth.isAfter(today) ? januaryFifth.minusYears(1) : januaryFifth;
        ReminderDates older = legacyBill(today.minusDays(400).format(DateTimeFormatter.BASIC_ISO_DATE));
        ReminderDates adjusted = legacyBill(recent.format(DateTimeFormatter.ofPattern(format)));
        when(bills.findReminderDates(DIABETIC, "14050"))
                .thenReturn(List.of(older, adjusted));

        poll("250", "428");

        assertThat(reminders()).extracting(Tickler::getMessage).containsExactly(HEART_FAILURE_DUE);
    }

    @Test
    @DisplayName("a truncated date needs a matching invoice for the same patient")
    void shouldIgnoreTruncatedDates_whenTheInvoiceDoesNotConfirmTheDay() throws Exception {
        LocalDate lastBilled = LocalDate.now().minusDays(400);
        LocalDate january = LocalDate.now().withDayOfYear(15);
        String year = String.valueOf(january.getYear());
        bills = persistedBills;
        saveLine(lastBilled.format(DateTimeFormatter.BASIC_ISO_DATE), 0, "A");
        saveLine(year + "/1/1", 0, "A");
        for (String status : List.of("D", "R", "F")) {
            saveLine(LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE), 0, status);
        }
        invoiceLine(year + "/01/", DIABETIC, null);
        invoiceLine(year + "/01/", DIABETIC, january.plusMonths(1));
        invoiceLine(year + "/1/0", DIABETIC, january);
        invoiceLine(year + "/1/0", DIABETIC, january.plusMonths(1).withDayOfMonth(5));
        invoiceLine(year + "/1/0", CARDIAC, january.withDayOfMonth(5));
        invoiceLine(year + "/1/2", DIABETIC, january);
        invoiceLine(year + "/1/1", CARDIAC, january);
        entityManager.flush();
        entityManager.clear();

        poll("250", "428");

        assertThat(reminders()).extracting(Tickler::getMessage)
                .containsExactly(lastBilledOn(lastBilled), HEART_FAILURE_DUE);
    }

    @ParameterizedTest
    @CsvSource({"uuuu/MM/dd,15", "uuuu/M/d,15", "uuuu/M/dd,5", "uuuu-M-dd,1", "uuuu.M.dd,9"})
    @DisplayName("a truncated Adjust Bill date takes its day from a matching invoice")
    void shouldUseTheInvoiceDay_whenTheServiceDateWasCutShort(String format, int day) throws Exception {
        LocalDate january = LocalDate.now().withDayOfYear(day);
        LocalDate recent = january.isAfter(LocalDate.now()) ? january.minusYears(1) : january;
        LocalDate earlier = recent.minusYears(2);
        DateTimeFormatter typed = DateTimeFormatter.ofPattern(format);
        bills = persistedBills;
        saveLine(earlier.minusDays(30).format(DateTimeFormatter.BASIC_ISO_DATE), 0, "A");
        invoiceLine(earlier.format(typed).substring(0, 8), DIABETIC, earlier);
        entityManager.flush();
        entityManager.clear();

        poll("250", "428");
        assertThat(reminders()).extracting(Tickler::getMessage)
                .containsExactly(lastBilledOn(earlier), HEART_FAILURE_DUE);

        invoiceLine(recent.format(typed).substring(0, 8), DIABETIC, recent);
        entityManager.flush();
        entityManager.clear();
        poll("250", "428");
        assertThat(reminders()).extracting(Tickler::getMessage, Tickler::getStatus).containsExactly(
                tuple(lastBilledOn(earlier), Tickler.STATUS.D), tuple(HEART_FAILURE_DUE, Tickler.STATUS.A));
    }

    @Test
    void shouldContinueToTheNextPatient_whenTheInvoiceHasAPartialZeroDate() throws Exception {
        LocalDate earlier = LocalDate.now().minusDays(400);
        String stored = "2026/02/";
        if ("true".equals(System.getenv("CARLOS_TEST_MARIADB_DAO"))) {
            bills = persistedBills;
            saveLine(earlier.format(DateTimeFormatter.BASIC_ISO_DATE), 0, "A");
            int invoice = invoiceLine(stored, DIABETIC, null);
            entityManager.flush();
            entityManager.createNativeQuery("update billing set billing_date='2026-02-00' where billing_no=?1")
                    .setParameter(1, invoice).executeUpdate();
            entityManager.clear();
            assertThat(bills.findReminderDates(DIABETIC, "14050"))
                    .contains(new ReminderDates(stored, "2026-02-00"));
        } else {
            // H2 cannot store a partial-zero DATE. Supply the text returned by MariaDB.
            when(bills.findReminderDates(DIABETIC, "14050")).thenReturn(List.of(
                    legacyBill(earlier.format(DateTimeFormatter.BASIC_ISO_DATE)),
                    new ReminderDates(stored, "2026-02-00")));
        }

        poll("250", "428");

        assertThat(reminders()).extracting(Tickler::getMessage)
                .containsExactly(lastBilledOn(earlier), HEART_FAILURE_DUE);
    }

    @Test
    @DisplayName("bills without a usable date neither close a reminder nor trigger a never-billed reminder")
    void shouldLeaveRemindersAlone_whenNoBillHasAReadableDate() throws Exception {
        LocalDate lastBilled = LocalDate.now().minusDays(400);
        registry.add(new CdmPatientRow(String.valueOf(DIABETIC), DOCTOR, "428"));
        when(bills.findReminderDates(CARDIAC, "14051"))
                .thenReturn(List.of(legacyBill("bad-date"), legacyBill("00000000"), legacyBill("20210230"),
                        legacyBill("2021/1/1"), legacyBill("2021/1/0"),
                        new ReminderDates("2021/1/0", ""), new ReminderDates("2021/1/0", "2021-1-05")));
        bill(DIABETIC, "14050", lastBilled);
        poll("250", "428");
        int made = reminders().getFirst().getId();

        bill(DIABETIC, "14050", null);
        bill(DIABETIC, "14051", LocalDate.now());
        poll("250", "428");

        assertThat(reminders().getFirst().getId()).isEqualTo(made);
        assertThat(reminders()).extracting(Tickler::getDemographicNo, Tickler::getMessage, Tickler::getStatus)
                .containsExactly(tuple(DIABETIC, lastBilledOn(lastBilled), Tickler.STATUS.A),
                        tuple(DIABETIC, HEART_FAILURE_DUE, Tickler.STATUS.D));
    }

    @Test
    @DisplayName("a reminder whose text is out of date is replaced once")
    void shouldReplaceTheReminder_whenItsTextIsOutOfDate() throws Exception {
        poll("250");
        LocalDate lastBilled = LocalDate.now().minusDays(400);
        bill(DIABETIC, "14050", lastBilled);

        poll("250");
        poll("250");

        assertThat(reminders()).extracting(Tickler::getMessage, Tickler::getStatus).containsExactly(
                tuple(DIABETES_DUE, Tickler.STATUS.D), tuple(lastBilledOn(lastBilled), Tickler.STATUS.A));
    }

    /**
     * Counting whole days from the elapsed time loses one while the clock is an hour ahead of the billing date's.
     * A bill late in the day has the same effect, at any hour and in any time zone this test runs in.
     */
    @Test
    @DisplayName("the text names the day of the bill, not a day counted back from the time of the poll")
    void shouldNameTheDayOfTheBill_whateverTheTimeOfThePoll() throws Exception {
        LocalDate lastBilled = LocalDate.now().minusDays(400);
        bill(DIABETIC, "14050", lastBilled);
        String compact = lastBilled.format(DateTimeFormatter.BASIC_ISO_DATE);
        try (MockedStatic<BcBillingDates> dates = mockStatic(BcBillingDates.class, CALLS_REAL_METHODS)) {
            dates.when(() -> BcBillingDates.dateOrNull(compact)).thenReturn(at(lastBilled, 23, 59));
            poll("250");
        }

        assertThat(reminders()).extracting(Tickler::getMessage).containsExactly(lastBilledOn(lastBilled));
    }

    @Test
    @DisplayName("the reminders of a code that was taken out of the setting are closed")
    void shouldCloseTheReminder_whenItsCodeIsNoLongerConfigured() throws Exception {
        poll("250", "428");

        poll("428");

        assertThat(reminders()).extracting(Tickler::getMessage, Tickler::getStatus).containsExactly(
                tuple(DIABETES_DUE, Tickler.STATUS.D), tuple(HEART_FAILURE_DUE, Tickler.STATUS.A));
    }

    @Test
    @DisplayName("the reminder follows the patient to another doctor")
    void shouldGiveTheReminderToTheNewDoctor_whenThePatientChangedDoctor() throws Exception {
        poll("250");
        registry.set(0, new CdmPatientRow(String.valueOf(DIABETIC), COLLEAGUE, "250"));

        poll("250");
        poll("250");

        assertThat(reminders()).extracting(Tickler::getTaskAssignedTo, Tickler::getStatus).containsExactly(
                tuple(DOCTOR, Tickler.STATUS.D), tuple(COLLEAGUE, Tickler.STATUS.A));
    }

    @Test
    @DisplayName("a reminder that a user handed to a colleague stays with the colleague")
    void shouldLeaveTheReminderAlone_whenAUserReassignedIt() throws Exception {
        poll("250");
        reminders().get(0).setTaskAssignedTo(COLLEAGUE);
        entityManager.flush();

        poll("250");

        assertThat(reminders()).extracting(Tickler::getTaskAssignedTo, Tickler::getStatus)
                .containsExactly(tuple(COLLEAGUE, Tickler.STATUS.A));
    }

    @Test
    @DisplayName("a reminder that a user postponed is waited for, not made a second time")
    void shouldLeaveTheReminderAlone_whenAUserPostponedIt() throws Exception {
        poll("250");
        int made = reminders().get(0).getId();

        for (int months = 6; months <= 18; months += 6) {
            Date postponedTo = at(LocalDate.now().plusMonths(months), 0, 0);
            entityManager.find(Tickler.class, made).setServiceDate(postponedTo);
            entityManager.flush();

            poll("250");
            poll("250");

            assertThat(reminders()).extracting(Tickler::getId, Tickler::getStatus, t -> t.getServiceDate().getTime())
                    .containsExactly(tuple(made, Tickler.STATUS.A, postponedTo.getTime()));
        }
    }

    @Test
    @DisplayName("a reminder that a user completed is not made again within the year")
    void shouldStaySilent_afterAUserCompletedTheReminder() throws Exception {
        poll("250", "428");
        completeReminderOf(DIABETIC);

        poll("250", "428");
        poll("250", "428");

        assertThat(reminders()).extracting(Tickler::getMessage, Tickler::getStatus).containsExactly(
                tuple(DIABETES_DUE, Tickler.STATUS.C), tuple(HEART_FAILURE_DUE, Tickler.STATUS.A));
    }

    @Test
    @DisplayName("a reminder that a user completed stays silent when the patient changed doctor")
    void shouldStaySilent_whenThePatientChangedDoctorAfterCompletion() throws Exception {
        poll("250");
        completeReminderOf(DIABETIC);
        registry.set(0, new CdmPatientRow(String.valueOf(DIABETIC), COLLEAGUE, "250"));

        poll("250");

        assertThat(reminders()).extracting(Tickler::getStatus).containsExactly(Tickler.STATUS.C);
    }

    @Test
    @DisplayName("a year after a reminder was completed the service is reminded of again, once")
    void shouldRemindAgain_whenTheYearAfterCompletionIsOver() throws Exception {
        poll("250");
        completeReminderOf(DIABETIC);
        moveCompletionTo(LocalDate.now().minusDays(364));
        poll("250");
        assertThat(reminders()).extracting(Tickler::getStatus).containsExactly(Tickler.STATUS.C);

        moveCompletionTo(LocalDate.now().minusDays(367));
        poll("250");
        poll("250");

        assertThat(reminders()).extracting(Tickler::getMessage, Tickler::getStatus).containsExactly(
                tuple(DIABETES_DUE, Tickler.STATUS.C), tuple(DIABETES_DUE, Tickler.STATUS.A));
    }

    @Test
    @DisplayName("a completed reminder that a user opened again is left open")
    void shouldLeaveTheReminderAlone_whenAUserReopenedIt() throws Exception {
        poll("250");
        int made = completeReminderOf(DIABETIC);
        ticklers.updateStatus(system, made, DOCTOR, Tickler.STATUS.A);

        poll("250");

        assertThat(reminders()).extracting(Tickler::getId, Tickler::getStatus)
                .containsExactly(tuple(made, Tickler.STATUS.A));
    }

    @Test
    @DisplayName("a note of staff that begins like a reminder is no reminder of this job")
    void shouldLeaveOtherTicklersAlone_whenTheyBeginLikeAReminder() throws Exception {
        Tickler own = new Tickler();
        own.setDemographicNo(DIABETIC);
        own.setMessage("SERVICE CODE 14050 - Never billed for this patient? FAKE note: ask MSP");
        own.setCreator(COLLEAGUE);
        own.setTaskAssignedTo(COLLEAGUE);
        entityManager.persist(own);

        poll("428");

        assertThat(reminders()).extracting(Tickler::getCreator, Tickler::getStatus).containsExactly(
                tuple(COLLEAGUE, Tickler.STATUS.A), tuple(DOCTOR, Tickler.STATUS.A));
    }

    /** Completes the patient's only reminder as a user does, and returns its number. */
    private int completeReminderOf(int patient) {
        int made = reminders().stream().filter(t -> t.getDemographicNo() == patient).findFirst().orElseThrow().getId();
        ticklers.completeTickler(system, made, DOCTOR);
        entityManager.flush();
        entityManager.clear();
        return made;
    }

    private void moveCompletionTo(LocalDate day) {
        entityManager.createQuery("update TicklerUpdate u set u.updateDate = :day where u.status = :completed")
                .setParameter("day", at(day, 0, 0)).setParameter("completed", Tickler.STATUS.C).executeUpdate();
        entityManager.clear();
    }

    @Test
    @DisplayName("a tickler of a user that mentions a service code is no reminder of this job")
    void shouldLeaveOtherTicklersAlone_whenTheyMentionAServiceCode() throws Exception {
        Tickler own = new Tickler();
        own.setDemographicNo(DIABETIC);
        own.setMessage("FAKE note: ask about SERVICE CODE 14050");
        own.setCreator(COLLEAGUE);
        own.setTaskAssignedTo(COLLEAGUE);
        entityManager.persist(own);

        poll("428");

        assertThat(reminders()).extracting(Tickler::getCreator, Tickler::getStatus).containsExactly(
                tuple(COLLEAGUE, Tickler.STATUS.A), tuple(DOCTOR, Tickler.STATUS.A));
    }

    private static String lastBilledOn(LocalDate day) {
        return "SERVICE CODE 14050 - Last Billed On: " + new SimpleDateFormat("dd-MMM-yy").format(at(day, 0, 0));
    }
}
