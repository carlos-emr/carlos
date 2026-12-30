/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.ca.on;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.data.CategoryData;
import io.github.carlos_emr.carlos.mds.data.PatientInfo;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * The inbox list and the inbox totals of the lab types that keep their reports in tables of their
 * own (CML, MDS, PathNet), read from the database. All data is synthetic.
 */
@Tag("integration")
@Tag("lab")
@Tag("query")
@DisplayName("CML, MDS and PathNet labs in the inbox")
@Transactional
class InboxLegacyLabsIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER = "667701";
    private static final String COLLEAGUE = "667702";
    private static final int CHART = 1_900_667_710;
    private static final int OTHER_CHART = 1_900_667_711;
    private static final int FIRST = 1_900_667_720;

    private enum Type {
        CML("CML", "CML_LABS"), MDS("MDS", "MDS_LABS"), PATHNET("BCP", "PATHNET_LABS");

        private final String code;
        private final String setting;

        Type(String code, String setting) {
            this.code = code;
            this.setting = setting;
        }
    }

    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager em;
    @Autowired private SystemPreferencesDao preferences;
    @Autowired @Qualifier("dataSource") private DataSource database;

    private final Properties settings = CarlosProperties.getInstance();
    private final Properties before = new Properties();
    private MockedStatic<SpringUtils> spring;

    @BeforeEach
    void settingsAndCharts() throws Exception {
        before.putAll(settings);
        for (Type type : Type.values()) settings.remove(type.setting);
        chart(CHART, "FAKE-Amber", "Ada");
        chart(OTHER_CHART, "FAKE-Birch", "Ben");

        // The HL7 counts use a hint only MariaDB knows; these tests are about the other lab types.
        var hl7Counts = mock(InboxCategoryDao.class);
        var none = new InboxCategoryDao.Counts(0, List.of());
        when(hl7Counts.count(any(), any(), any())).thenReturn(none);
        when(hl7Counts.count(any(), any(), any(), any())).thenReturn(none);
        spring = mockStatic(SpringUtils.class, CALLS_REAL_METHODS);
        spring.when(() -> SpringUtils.getBean(InboxCategoryDao.class)).thenReturn(hl7Counts);
    }

    @AfterEach
    void restoreSettings() {
        spring.close();
        settings.clear();
        settings.putAll(before);
    }

    private void run(String sql, Object... values) {
        var query = em.createNativeQuery(sql);
        for (int i = 0; i < values.length; i++) query.setParameter(i + 1, values[i]);
        query.executeUpdate();
    }

    private void chart(int number, String last, String first) {
        run("INSERT INTO demographic (demographic_no, last_name, first_name, hin, sex) VALUES (?1, ?2, ?3, NULL, 'F')",
                number, last, first);
    }

    private void enable(Type type) {
        settings.setProperty(type.setting, "yes");
    }

    /** Stores a report the way the type's importer leaves it, dated {@code day} and received {@code received}. */
    private void report(Type type, int number, LocalDate day, LocalDate received, boolean abnormal, String last, String first) {
        Timestamp dated = Timestamp.valueOf(day.atTime(9, 30));
        Timestamp stored = Timestamp.valueOf(received.atTime(16, 45));
        switch (type) {
            case CML -> {
                String compact = day.format(DateTimeFormatter.BASIC_ISO_DATE);
                run("INSERT INTO labReportInformation (id, print_date, print_time) VALUES (?1, ?2, '09:30')", number, compact);
                run("INSERT INTO labPatientPhysicianInfo (id, labReportInfo_id, accession_num, service_date, patient_first_name,"
                        + " patient_last_name, patient_sex, patient_health_num, lab_status, collection_date, lastUpdateDate)"
                        + " VALUES (?1, ?1, ?2, ?3, ?4, ?5, 'F', '0000000000', 'F', ?6, ?7)",
                        number, "C" + number, compact, first, last,
                        day.format(DateTimeFormatter.ofPattern("dd MMM yy", Locale.ENGLISH)), stored);
                run("INSERT INTO labTestResults (labPatientPhysicianInfo_id, line_type, test_name, abn) VALUES (?1, 'C', 'FAKE TSH', ?2)",
                        number, abnormal ? "A" : "N");
            }
            case MDS -> {
                run("INSERT INTO mdsMSH (segmentID, dateTime, messageConID, demographic_no) VALUES (?1, ?2, ?3, 0)",
                        number, dated, "M" + number + "-1");
                run("INSERT INTO mdsPID (segmentID, patientName, sex, healthNumber) VALUES (?1, ?2, 'F', '0000000000')",
                        number, last + "^" + first);
                run("INSERT INTO mdsZFR (segmentID, reportFormStatus, abnormalFlag) VALUES (?1, '1', ?2)", number, abnormal ? "1" : "0");
            }
            case PATHNET -> {
                // The message, patient and order numbers of a real import differ from one another.
                run("INSERT INTO hl7_message (message_id, date_time) VALUES (?1, ?2)", number, stored);
                run("INSERT INTO hl7_msh (msh_id, message_id, date_time_of_message) VALUES (?1, ?2, ?3)", number + 1000, number, dated);
                run("INSERT INTO hl7_pid (pid_id, message_id, patient_name, external_id, sex) VALUES (?1, ?2, ?3, '0000000000', 'F')",
                        number + 2000, number, last + "^" + first);
                run("INSERT INTO hl7_orc (pid_id, filler_order_number, ordering_provider) VALUES (?1, ?2, '00000^FAKE^DOCTOR')",
                        number + 2000, "P" + number);
                run("INSERT INTO hl7_obr (obr_id, pid_id, diagnostic_service_sect_id) VALUES (?1, ?2, 'CHEM')", number + 3000, number + 2000);
                run("INSERT INTO hl7_obx (obr_id, abnormal_flags, observation_result_status) VALUES (?1, ?2, 'F')",
                        number + 3000, abnormal ? "HH" : "N");
            }
        }
    }

    private void route(Type type, int number, String provider, String status, String changed) {
        run("INSERT INTO providerLabRouting (provider_no, lab_no, lab_type, status, timestamp) VALUES (?1, ?2, ?3, ?4, ?5)",
                provider, number, type.code, status, Timestamp.valueOf(changed + " 08:00:00"));
    }

    private void link(String type, int number, int patient) {
        run("INSERT INTO patientLabRouting (demographic_no, lab_no, lab_type, created) VALUES (?1, ?2, ?3, ?4)",
                patient, number, type, new Timestamp(System.currentTimeMillis()));
    }

    private int newReport(Type type, int offset, String day, boolean abnormal, Integer patient) {
        int number = FIRST + offset;
        report(type, number, LocalDate.parse(day), LocalDate.parse(day), abnormal, "FAKE-Cedar" + offset, "Cleo");
        route(type, number, PROVIDER, "N", day);
        if (patient != null) link(type.code, number, patient);
        return number;
    }

    /** One inbox request; every field is the value the inbox pages send when the user asks for nothing. */
    private static final class Search {
        private String provider = PROVIDER;
        private String patient;
        private String first = "";
        private String last = "";
        private String status = "N";
        private Boolean abnormal;
        private String from = "";
        private String to = "";
        private Date changedSince;
        private int page;
        private int size = 20;
    }

    private static Date date(String day) {
        return day.isEmpty() ? null : java.sql.Date.valueOf(day);
    }

    private static List<LabResultData> rows(Search search) {
        return new CommonLabResultData().populateLabResultsData(null, search.provider, search.patient, search.first, search.last,
                "", search.status, true, search.page, search.size, false, search.abnormal, date(search.from), date(search.to),
                search.changedSince);
    }

    private static List<Integer> listed(Search search) {
        return rows(search).stream().map(row -> Integer.valueOf(row.getSegmentID())).toList();
    }

    private static CategoryData totals(Search search) throws Exception {
        var totals = new CategoryData(search.last, search.first, "", !(search.last + search.first).isEmpty(),
                !"-1".equals(search.provider), search.provider, search.status,
                search.abnormal == null ? "all" : search.abnormal ? "abnormalOnly" : "normalOnly", search.from, search.to);
        totals.populateCountsAndPatients();
        return totals;
    }

    @ParameterizedTest
    @EnumSource(Type.class)
    void shouldListAndCountANewReport_whenItsTypeIsOn(Type type) throws Exception {
        enable(type);
        int lab = newReport(type, 0, "2026-01-10", true, CHART);

        assertThat(rows(new Search())).singleElement().satisfies(row -> {
            assertThat(row.getLabType()).isEqualTo(type.code);
            assertThat(row.getSegmentID()).isEqualTo(String.valueOf(lab));
            assertThat(row.getAcknowledgedStatus()).isEqualTo("N");
            assertThat(row.getPatientName()).contains("FAKE-Cedar0").contains("Cleo");
            assertThat(row.getDateObj()).isEqualTo(Timestamp.valueOf("2026-01-10 09:30:00"));
            assertThat(row.getResultStatus()).as("the lists mark a result as abnormal by this value").isEqualTo("A");
            assertThat(row.isAttachmentUnavailable()).isFalse();
        });
        assertThat(totals(new Search()).getTotalLabs()).isEqualTo(1);
        assertThat(totals(new Search()).getTotalNumDocs()).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(Type.class)
    void shouldLeaveTheTypeOut_whenItsSettingIsOff(Type type) throws Exception {
        newReport(type, 0, "2026-01-10", true, CHART);

        assertThat(rows(new Search())).isEmpty();
        assertThat(totals(new Search()).getTotalLabs()).isZero();
    }

    @Test
    void shouldListAndCountTheOtherLabs_whenPathnetIsOnWithoutItsTables() throws Exception {
        enable(Type.CML);
        enable(Type.PATHNET);
        // Only the BC schema has the PathNet tables, but every settings file offers the setting.
        renamePathnetTables("", "_absent");
        try {
            int lab = newReport(Type.CML, 0, "2026-01-10", true, CHART);

            assertListedAndCounted(new Search(), lab);
            var filtered = new Search();
            filtered.last = "amber";
            filtered.abnormal = true;
            assertListedAndCounted(filtered, lab);
        } finally {
            renamePathnetTables("_absent", "");
        }
    }

    /** Uses a connection of its own: a change of the schema would commit the test's transaction. */
    private void renamePathnetTables(String from, String to) throws SQLException {
        try (var connection = database.getConnection(); var statement = connection.createStatement()) {
            for (String table : List.of("hl7_message", "hl7_msh", "hl7_pid", "hl7_orc", "hl7_obr", "hl7_obx")) {
                statement.execute("ALTER TABLE " + table + from + " RENAME TO " + table + to);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(Type.class)
    void shouldListEachReportOnce_acrossPages(Type type) {
        enable(type);
        int oldest = newReport(type, 0, "2026-01-10", false, CHART);
        int newest = newReport(type, 1, "2026-01-14", false, CHART);
        int sameDay = newReport(type, 2, "2026-01-12", false, CHART);
        int sameDayLater = newReport(type, 3, "2026-01-12", false, null);
        // A second route of the same doctor is still one report in the list.
        route(type, sameDay, PROVIDER, "N", "2026-01-12");
        var search = new Search();
        search.size = 2;

        assertThat(listed(search)).containsExactly(newest, sameDayLater);
        search.page = 1;
        assertThat(listed(search)).containsExactly(sameDay, oldest);
        search.page = 2;
        assertThat(listed(search)).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(Type.class)
    void shouldListAndCountTheSameReports_forEachFilter(Type type) throws Exception {
        enable(type);
        int abnormal = newReport(type, 0, "2026-01-10", true, CHART);
        int unmatched = newReport(type, 1, "2026-01-12", false, 0);
        int february = newReport(type, 2, "2026-02-03", false, OTHER_CHART);
        int signed = FIRST + 3;
        report(type, signed, LocalDate.parse("2026-01-14"), LocalDate.parse("2026-01-14"), false, "FAKE-Cedar3", "Cleo");
        route(type, signed, PROVIDER, "A", "2026-01-15");
        link(type.code, signed, CHART);
        int colleagues = FIRST + 4;
        report(type, colleagues, LocalDate.parse("2026-01-13"), LocalDate.parse("2026-01-13"), false, "FAKE-Cedar4", "Cleo");
        route(type, colleagues, COLLEAGUE, "N", "2026-01-13");

        var search = new Search();
        assertThat(listed(search)).containsExactly(february, unmatched, abnormal);
        var totals = totals(search);
        assertThat(List.of(totals.getTotalLabs(), totals.getUnmatchedLabs(), totals.getAbnormalCount(), totals.getNormalCount()))
                .as("all, without a chart, abnormal, normal").containsExactly(3, 1, 1, 2);
        assertThat(totals.getPatientList()).extracting(PatientInfo::getId, PatientInfo::getLabCount)
                .containsExactly(tuple(CHART, 1), tuple(OTHER_CHART, 1));

        search.status = "A";
        assertListedAndCounted(search, signed);
        search.status = "";
        assertListedAndCounted(search, february, signed, unmatched, abnormal);
        search = new Search();
        search.provider = "-1";
        assertListedAndCounted(search, february, colleagues, unmatched, abnormal);
        search = new Search();
        search.abnormal = true;
        assertListedAndCounted(search, abnormal);
        search.abnormal = false;
        assertListedAndCounted(search, february, unmatched);
        search = new Search();
        search.from = "2026-01-10";
        search.to = "2026-01-12";
        assertListedAndCounted(search, unmatched, abnormal);
        search.from = "2026-01-11";
        search.to = "";
        assertListedAndCounted(search, february, unmatched);
        search = new Search();
        search.last = "amber";
        search.first = "AD";
        assertListedAndCounted(search, abnormal);
    }

    private static void assertListedAndCounted(Search search, Integer... expected) throws Exception {
        assertThat(listed(search)).containsExactly(expected);
        assertThat(totals(search).getTotalLabs()).isEqualTo(expected.length);
    }

    @ParameterizedTest
    @EnumSource(Type.class)
    void shouldKeepToTheChartAskedFor_whenOneIsNamed(Type type) {
        enable(type);
        int matched = newReport(type, 0, "2026-01-10", false, CHART);
        int zero = newReport(type, 1, "2026-01-12", false, 0);
        int unlinked = newReport(type, 2, "2026-01-13", false, null);
        // Another lab type's report with the same number belongs to somebody else.
        link("HL7", unlinked, CHART);

        var search = new Search();
        search.patient = String.valueOf(CHART);
        assertThat(listed(search)).containsExactly(matched);
        search.patient = "0";
        assertThat(listed(search)).containsExactly(unlinked, zero);
        search.patient = "";
        assertThat(listed(search)).as("no chart named").containsExactly(unlinked, zero, matched);
        search.patient = "x";
        assertThat(listed(search)).isEmpty();
        search.patient = null;
        search.last = "cedar2";
        assertThat(listed(search)).as("a lab without a chart is found by its own name").containsExactly(unlinked);
        search.last = "cedar0";
        assertThat(listed(search)).as("a lab in a chart is found by the chart's name").isEmpty();
    }

    @ParameterizedTest
    @EnumSource(Type.class)
    void shouldListOnlyRecentAcknowledgements_whenAskedForToday(Type type) {
        enable(type);
        for (int offset = 0; offset < 2; offset++) {
            report(type, FIRST + offset, LocalDate.parse("2026-01-10"), LocalDate.parse("2026-01-10"), false, "FAKE-Cedar", "Cleo");
            route(type, FIRST + offset, PROVIDER, "A", offset == 0 ? "2026-01-11" : "2026-03-05");
        }
        var search = new Search();
        search.status = "A";
        search.changedSince = Timestamp.valueOf("2026-03-05 00:00:00");

        assertThat(listed(search)).containsExactly(FIRST + 1);
    }

    @ParameterizedTest
    @EnumSource(value = Type.class, names = {"CML", "PATHNET"})
    void shouldSearchByTheDateReceived_whenTheClinicChoseThat(Type type) throws Exception {
        enable(type);
        var preference = new SystemPreferences();
        preference.setName(SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType.name());
        preference.setValue("receivedCreated");
        preferences.persist(preference);
        em.flush();
        report(type, FIRST, LocalDate.parse("2026-01-10"), LocalDate.parse("2026-03-05"), false, "FAKE-Cedar", "Cleo");
        route(type, FIRST, PROVIDER, "N", "2026-03-05");

        var search = new Search();
        search.from = "2026-03-05";
        search.to = "2026-03-05";
        assertListedAndCounted(search, FIRST);
        assertThat(rows(search).getFirst().getDateTime()).startsWith("2026-03-05 16:45");
        search.from = "2026-01-10";
        search.to = "2026-01-10";
        assertListedAndCounted(search);
    }

    @Test
    void shouldKeepAReportInTheList_whenItsDetailsCannotBeRead() throws Exception {
        enable(Type.PATHNET);
        int damaged = newReport(Type.PATHNET, 0, "2026-01-12", false, null);
        int sound = newReport(Type.PATHNET, 1, "2026-01-10", false, null);
        run("DELETE FROM hl7_orc WHERE pid_id = ?1", damaged + 2000);

        assertThat(rows(new Search())).extracting(LabResultData::getSegmentID, LabResultData::getLabType,
                        LabResultData::getAcknowledgedStatus, LabResultData::isAttachmentUnavailable)
                .containsExactly(tuple(String.valueOf(damaged), "BCP", "N", true), tuple(String.valueOf(sound), "BCP", "N", false));
        assertThat(rows(new Search()).getFirst().isFinal()).as("nothing is known of its status").isFalse();
        assertThat(totals(new Search()).getTotalLabs()).isEqualTo(2);
    }

    @ParameterizedTest
    @EnumSource(Type.class)
    void shouldNotCountAReport_whenItsChartIsLocked(Type type) throws Exception {
        enable(type);
        int open = newReport(type, 0, "2026-01-10", true, CHART);
        int locked = newReport(type, 1, "2026-01-12", true, OTHER_CHART);
        // The same number names another report in every other lab type.
        link("HL7", open, OTHER_CHART);
        link("HL7", locked, CHART);
        var user = mock(LoggedInInfo.class);
        var security = mock(SecurityInfoManager.class);
        when(security.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(security.hasPrivilegeReadOnly(eq(user), eq("_lab"), eq("r"), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, CHART)).thenReturn(true);

        var search = new Search();
        var totals = new CategoryData("", "", "", false, true, PROVIDER, "N", "all", "", "");
        totals.setPatientFilter(CategoryData.visibilityFor(security, user));
        totals.populateCountsAndPatients();

        assertThat(listed(search)).as("the list withholds the locked chart's row itself").containsExactly(locked, open);
        assertThat(totals.getTotalLabs()).isEqualTo(1);
        assertThat(totals.getAbnormalCount()).isEqualTo(1);
        assertThat(totals.getPatientList()).extracting(PatientInfo::getId).containsExactly(CHART);
    }

    @Test
    void shouldAddTheTypesTogether_whenSeveralAreOn() throws Exception {
        for (Type type : Type.values()) {
            enable(type);
            newReport(type, 0, "2026-01-10", type == Type.MDS, CHART);
        }

        assertThat(rows(new Search())).extracting(LabResultData::getLabType).containsExactlyInAnyOrder("CML", "MDS", "BCP");
        var totals = totals(new Search());
        assertThat(totals.getTotalLabs()).isEqualTo(3);
        assertThat(totals.getAbnormalCount()).isEqualTo(1);
        assertThat(totals.getPatientList()).extracting(PatientInfo::getId, PatientInfo::getLabCount).containsExactly(tuple(CHART, 3));
    }
}
