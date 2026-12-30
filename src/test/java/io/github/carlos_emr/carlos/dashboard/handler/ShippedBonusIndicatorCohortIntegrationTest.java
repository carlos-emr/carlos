/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.dashboard.handler;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.Date;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Runs the whole summary and the whole patient list of the shipped Ontario bonus indicators, as the
 * real query handlers bind them, over a small made-up clinic in an isolated H2 database.
 *
 * <p>The two must tell one story: the summary supplies the numbers a clinic claims from, and staff
 * recall patients from the list. {@link #onH2} translates only MariaDB spellings H2 does not know
 * (date functions, double-quoted strings) and fixes "today", so every condition, join and ordering is
 * the shipped text.</p>
 *
 * <p>The summaries of the ordinary cancer screening reports run here too: they judge the same tests.</p>
 *
 * @since 2026-12-25
 */
@Tag("integration")
@Tag("dashboard")
@DisplayName("Shipped Ontario bonus indicators over a made-up clinic in isolated H2")
class ShippedBonusIndicatorCohortIntegrationTest {

    private static final Path TEMPLATE_DIR = Paths.get("src", "main", "resources", "indicatorXMLTemplates");
    private static final String PROVIDER_NO = "999998";
    private static final String TODAY = "2026-12-24";
    private static final Pattern ONE_ROW_PER_PATIENT =
            Pattern.compile("GROUP BY d\\.demographic_no HAVING COUNT\\(d\\.demographic_no\\) > -1");

    private MockedStatic<SpringUtils> springUtils;
    private Connection connection;
    private int lastPatient;
    private int lastBill;

    @BeforeEach
    void createOwnedDatabase() throws SQLException {
        springUtils = Mockito.mockStatic(SpringUtils.class);
        springUtils.when(() -> SpringUtils.getBean(DashboardManager.class))
                .thenReturn(Mockito.mock(DashboardManager.class));
        springUtils.when(() -> SpringUtils.getBean(DemographicExtDao.class))
                .thenReturn(Mockito.mock(DemographicExtDao.class));
        // Closing this, the only connection, destroys the in-memory database, including on failure.
        connection = DriverManager.getConnection("jdbc:h2:mem:bonus_cohort_" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_UPPER=false;CASE_INSENSITIVE_IDENTIFIERS=TRUE;IGNORECASE=TRUE", "sa", "");
        try (Statement ddl = connection.createStatement()) {
            for (String function : List.of("STR_TO_DATE", "DATE_FORMAT", "DATE_SUB", "DATE_ADD", "DAYS_APART", "MONTHS_APART")) {
                ddl.execute("CREATE ALIAS " + function + " FOR \"" + MariaDbDates.class.getName() + "."
                        + function.toLowerCase(java.util.Locale.ROOT) + "\"");
            }
            ddl.execute("CREATE TABLE demographic (demographic_no INT PRIMARY KEY, last_name VARCHAR(30),"
                    + " first_name VARCHAR(30), year_of_birth CHAR(4), month_of_birth CHAR(2), date_of_birth CHAR(2),"
                    + " sex CHAR(1), patient_status VARCHAR(20), roster_status VARCHAR(20), provider_no VARCHAR(6))");
            ddl.execute("CREATE TABLE preventions (id INT AUTO_INCREMENT PRIMARY KEY, demographic_no INT NOT NULL,"
                    + " prevention_date TIMESTAMP, prevention_type VARCHAR(255), deleted CHAR(1) DEFAULT '0',"
                    + " refused CHAR(1) DEFAULT '0')");
            ddl.execute("CREATE TABLE preventionsExt (id INT AUTO_INCREMENT PRIMARY KEY,"
                    + " prevention_id INT NOT NULL, keyval VARCHAR(20), val VARCHAR(255))");
            ddl.execute("CREATE TABLE dxresearch (demographic_no INT, dxresearch_code VARCHAR(10), status CHAR(1))");
            ddl.execute("CREATE TABLE billing_on_cheader1 (id INT PRIMARY KEY, demographic_no INT, status CHAR(1))");
            ddl.execute("CREATE TABLE billing_on_item (id INT AUTO_INCREMENT PRIMARY KEY, ch1_id INT NOT NULL,"
                    + " service_code VARCHAR(20), service_date DATE, status CHAR(1))");
            ddl.execute("CREATE TABLE measurementMap (`name` VARCHAR(20), loinc_code VARCHAR(20))");
            ddl.execute("CREATE TABLE measurements (id INT AUTO_INCREMENT PRIMARY KEY, demographicNo INT NOT NULL,"
                    + " type VARCHAR(20), dataField VARCHAR(255), dateObserved TIMESTAMP)");
            ddl.execute("INSERT INTO measurementMap VALUES ('FOBTLAB', '58453-2')");
        }
    }

    @AfterEach
    void closeOwnedDatabase() throws SQLException {
        try {
            if (connection != null) {
                connection.close();
            }
        } finally {
            if (springUtils != null) {
                springUtils.close();
            }
        }
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "breast_cancer_bonus.xml, MAM",
            "cervical_cancer_bonus.xml, PAP",
            "colorectal_cancer_bonus.xml, FOBT",
            "colorectal_cancer_bonus.xml, COLONOSCOPY"
    })
    @DisplayName("should count a screening completed externally like one done in the clinic")
    void shouldCountScreening_whenCompletedExternally(String template, String type) throws Exception {
        prevention(patient("FAKE-external"), type, "2025-06-01", COMPLETED_EXTERNALLY);
        int both = patient("FAKE-both");
        prevention(both, type, "2025-06-01", COMPLETED);
        prevention(both, type, "2026-01-10", COMPLETED_EXTERNALLY);
        prevention(patient("FAKE-declined"), type, "2025-06-01", DECLINED);

        assertThat(summary(template)).isEqualTo(new Summary(2, 1));
        assertThat(column(template, "Status")).isEqualTo(Map.of(
                "FAKE-external", "Eligible", "FAKE-both", "Eligible", "FAKE-declined", "Refused"));
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "breast cancer.xml, MAM",
            "cervical_cancer.xml, PAP",
            "colorectal_cancer.xml, FOBT",
            "colorectal_cancer.xml, COLONOSCOPY"
    })
    @DisplayName("should count a screening completed externally in the ordinary cancer reports too")
    void shouldCountScreeningInOrdinaryReport_whenCompletedExternally(String template, String type) throws Exception {
        prevention(patient("FAKE-clinic"), type, "2025-06-01", COMPLETED);
        result("normal");
        prevention(patient("FAKE-external"), type, "2025-06-01", COMPLETED_EXTERNALLY);
        result("normal");
        // One result is enough, whichever entry was typed in first; "pending" is what the form suggests.
        int externalPending = patient("FAKE-external-pending");
        prevention(externalPending, type, "2025-06-01", COMPLETED_EXTERNALLY);
        result("pending");
        prevention(externalPending, type, "2025-07-01", COMPLETED);
        result("normal");
        int clinicPending = patient("FAKE-clinic-pending");
        prevention(clinicPending, type, "2025-07-01", COMPLETED);
        result("normal");
        prevention(clinicPending, type, "2025-06-01", COMPLETED_EXTERNALLY);
        result("pending");
        prevention(patient("FAKE-declined"), type, "2025-06-01", DECLINED);
        result("pending");
        prevention(patient("FAKE-ineligible"), type, "2025-06-01", INELIGIBLE);
        result("pending");
        patient("FAKE-unscreened");

        assertThat(summary(template)).isEqualTo(new Summary(4, 3));
    }

    @Test
    @DisplayName("ordinary colorectal screening excludes a patient with any matching non-deleted diagnosis")
    void shouldExcludePatientFromSummaryAndList_whenAnyDiagnosisMatches() throws Exception {
        int crohn = patient("FAKE-crohn");
        diagnosis(crohn, "401");
        diagnosis(crohn, "5551");
        prevention(crohn, "FOBT", "2025-06-01", COMPLETED);
        result("normal");
        update("INSERT INTO dxresearch VALUES (?, '5564', NULL)", patient("FAKE-colitis"));
        diagnosis(patient("FAKE-history"), "V1005");
        int deleted = patient("FAKE-deleted");
        update("INSERT INTO dxresearch VALUES (?, '5551', 'D')", deleted);
        prevention(deleted, "FOBT", "2025-06-01", COMPLETED);
        result("pending");
        result("normal");
        int other = patient("FAKE-other");
        diagnosis(other, "V10050");
        diagnosis(other, "1555");
        patient("FAKE-none");

        String template = "colorectal_cancer.xml";
        assertThat(summary(template)).isEqualTo(new Summary(1, 2));
        Map<String, String> list = column(template, "FOBT Prevention Status");
        assertThat(list.keySet()).containsExactly("FAKE-deleted", "FAKE-other", "FAKE-none");
        assertThat(list).containsEntry("FAKE-deleted", "normal");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "breast_cancer_bonus.xml, V4571",
            "cervical_cancer_bonus.xml, V4577",
            "colorectal_cancer_bonus.xml, 5551"
    })
    @DisplayName("screening bonus lists one row per patient in patient ID order despite repeated diagnoses")
    void shouldPreservePatientOrder_whenDiagnosisIsRepeated(String template, String code) throws Exception {
        patient("FAKE-z");
        int excluded = patient("FAKE-b");
        diagnosis(excluded, code);
        diagnosis(excluded, code);
        diagnosis(excluded, "401");
        patient("FAKE-a");

        assertThat(summary(template)).isEqualTo(new Summary(0, 2));
        Map<String, String> list = column(template, "Status");
        assertThat(list.keySet()).containsExactly("FAKE-z", "FAKE-b", "FAKE-a");
        assertThat(list).containsEntry("FAKE-b", "Ineligible");
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({"breast cancer.xml, MAM", "cervical_cancer.xml, PAP"})
    @DisplayName("should keep a screening open in the ordinary cancer reports until its result is known")
    void shouldNotCountScreeningInOrdinaryReport_withoutResult(String template, String type) throws Exception {
        prevention(patient("FAKE-pending"), type, "2025-06-01", COMPLETED);
        result("pending");
        prevention(patient("FAKE-external-pending"), type, "2025-06-01", COMPLETED_EXTERNALLY);
        result("pending");
        prevention(patient("FAKE-external-without-result"), type, "2025-06-01", COMPLETED_EXTERNALLY);

        assertThat(summary(template)).isEqualTo(new Summary(0, 3));
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "breast_cancer_bonus.xml, MAM, Q141A, V4571",
            "cervical_cancer_bonus.xml, PAP, Q140A, V4577",
            "colorectal_cancer_bonus.xml, FOBT, Q142A, V1005"
    })
    @DisplayName("should leave an excluded patient out of both columns, screened or not")
    void shouldCountExcludedPatientInNeitherColumn_forScreeningBonus(
            String template, String type, String exclusionCode, String exclusionDiagnosis) throws Exception {
        prevention(patient("FAKE-screened"), type, "2025-06-01", COMPLETED);
        patient("FAKE-unscreened");
        prevention(patient("FAKE-declined"), type, "2025-06-01", DECLINED);

        diagnosis(patient("FAKE-diagnosis"), exclusionDiagnosis);
        int screenedAndDiagnosis = patient("FAKE-screened-diagnosis");
        prevention(screenedAndDiagnosis, type, "2025-06-01", COMPLETED);
        diagnosis(screenedAndDiagnosis, exclusionDiagnosis);
        prevention(patient("FAKE-marked"), type, "2025-06-01", INELIGIBLE);
        bill(patient("FAKE-billed"), exclusionCode, "2025-02-01");
        int billedAfterTest = patient("FAKE-billed-after-test");
        prevention(billedAfterTest, type, "2025-06-01", COMPLETED);
        bill(billedAfterTest, exclusionCode, "2025-08-15");
        // A refusal is no screening, so its date says nothing about an exclusion billed before it.
        int billedThenDeclined = patient("FAKE-billed-then-declined");
        bill(billedThenDeclined, exclusionCode, "2025-02-01");
        prevention(billedThenDeclined, type, "2025-06-01", DECLINED);

        Summary counts = summary(template);
        Map<String, String> statuses = column(template, "Status");
        Map<String, String> codes = column(template, "Tracking / Exclusion Code");
        SoftAssertions.assertSoftly(softly -> {
            softly.assertThat(counts).isEqualTo(new Summary(1, 2));
            softly.assertThat(statuses).isEqualTo(Map.of(
                    "FAKE-screened", "Eligible", "FAKE-unscreened", "No Test", "FAKE-declined", "Refused",
                    "FAKE-diagnosis", "Ineligible", "FAKE-screened-diagnosis", "Ineligible", "FAKE-marked", "Ineligible",
                    "FAKE-billed", "Ineligible", "FAKE-billed-after-test", "Ineligible",
                    "FAKE-billed-then-declined", "Ineligible"));
            softly.assertThat(codes)
                    .containsEntry("FAKE-billed", exclusionCode)
                    .containsEntry("FAKE-billed-after-test", exclusionCode)
                    .containsEntry("FAKE-billed-then-declined", exclusionCode)
                    .containsEntry("FAKE-unscreened", "0");
        });
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "breast_cancer_bonus.xml, MAM, Q141A",
            "cervical_cancer_bonus.xml, PAP, Q140A"
    })
    @DisplayName("should keep a screening that follows an exclusion code billed before it")
    void shouldCountScreening_whenExclusionWasBilledBeforeIt(String template, String type, String exclusionCode)
            throws Exception {
        int patient = patient("FAKE-screened-later");
        bill(patient, exclusionCode, "2025-02-01");
        prevention(patient, type, "2025-06-01", COMPLETED);

        assertThat(summary(template)).isEqualTo(new Summary(1, 0));
        assertThat(column(template, "Status")).isEqualTo(Map.of("FAKE-screened-later", "Eligible"));
    }

    @ParameterizedTest(name = "{0}: claim {4}, item {5}")
    @CsvSource({
            "breast_cancer_bonus.xml, MAM, Q141A, X178A, D, D",
            "breast_cancer_bonus.xml, MAM, Q141A, X178A, B, D",
            "cervical_cancer_bonus.xml, PAP, Q140A, G365A, D, D",
            "cervical_cancer_bonus.xml, PAP, Q140A, G365A, D, B",
            "colorectal_cancer_bonus.xml, FOBT, Q142A, L179A, D, D",
            "colorectal_cancer_bonus.xml, FOBT, Q142A, L179A, B, D"
    })
    @DisplayName("should ignore the codes on a deleted claim or a deleted claim item")
    void shouldIgnoreBilledCodes_whenClaimIsDeleted(String template, String type, String exclusionCode,
            String serviceCode, String claimStatus, String itemStatus) throws Exception {
        int patient = patient("FAKE-deleted-claim");
        prevention(patient, type, "2025-02-10", COMPLETED);
        bill(patient, exclusionCode, "2025-08-15", claimStatus, itemStatus);
        bill(patient, serviceCode, "2025-08-15", claimStatus, itemStatus);
        bill(patient("FAKE-deleted-claim-only"), exclusionCode, "2025-08-15", claimStatus, itemStatus);
        // Claims without a status were not deleted.
        int excluded = patient("FAKE-claim-without-status");
        prevention(excluded, type, "2025-02-10", COMPLETED);
        bill(excluded, exclusionCode, "2025-08-15", null, null);

        Summary counts = summary(template);
        Map<String, String> statuses = column(template, "Status");
        Map<String, String> codes = column(template, "Tracking / Exclusion Code");
        Map<String, String> services = column(template, "Service Code");
        SoftAssertions.assertSoftly(softly -> {
            softly.assertThat(counts).isEqualTo(new Summary(1, 1));
            softly.assertThat(statuses).isEqualTo(Map.of("FAKE-deleted-claim", "Eligible",
                    "FAKE-deleted-claim-only", "No Test", "FAKE-claim-without-status", "Ineligible"));
            softly.assertThat(codes).isEqualTo(Map.of("FAKE-deleted-claim", "0",
                    "FAKE-deleted-claim-only", "0", "FAKE-claim-without-status", exclusionCode));
            softly.assertThat(services).containsEntry("FAKE-deleted-claim", "0");
        });
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "breast_cancer_bonus.xml, MAM, Last MAM Date",
            "cervical_cancer_bonus.xml, PAP, Last Date",
            "colorectal_cancer_bonus.xml, FOBT, Prevention Date",
            "colorectal_cancer_bonus.xml, COLONOSCOPY, Prevention Date"
    })
    @DisplayName("should use the most recent screening, not the one entered last")
    void shouldUseMostRecentScreening_whenOlderOneIsEnteredLater(String template, String type, String dateColumn)
            throws Exception {
        int backdated = patient("FAKE-older-entered-later");
        prevention(backdated, type, "2026-01-20", COMPLETED);
        prevention(backdated, type, "2023-12-01", COMPLETED_EXTERNALLY);
        // The last word on this patient is the test, although the older exclusion was typed in after it.
        int noLongerIneligible = patient("FAKE-older-exclusion");
        prevention(noLongerIneligible, type, "2026-01-20", COMPLETED);
        prevention(noLongerIneligible, type, "2023-12-01", INELIGIBLE);
        int sameDay = patient("FAKE-same-day");
        prevention(sameDay, type, "2026-01-20", INELIGIBLE);
        prevention(sameDay, type, "2026-01-20", COMPLETED);

        Summary counts = summary(template);
        Map<String, String> dates = column(template, dateColumn);
        Map<String, String> statuses = column(template, "Status");
        SoftAssertions.assertSoftly(softly -> {
            softly.assertThat(counts).isEqualTo(new Summary(3, 0));
            softly.assertThat(dates.values()).containsOnly("01-20-2026").hasSize(3);
            softly.assertThat(statuses.values()).containsOnly("Eligible").hasSize(3);
        });
    }

    @Test
    @DisplayName("should use the most recent stool test result among the measurements")
    void shouldUseMostRecentMeasurement_whenOlderOneIsEnteredLater() throws Exception {
        int patient = patient("FAKE-lab-results");
        measurement(patient, "FOBTLAB", "2026-01-20");
        measurement(patient, "FOBTLAB", "2023-12-01");

        assertThat(summary("colorectal_cancer_bonus.xml")).isEqualTo(new Summary(1, 0));
        assertThat(column("colorectal_cancer_bonus.xml", "Prevention Date"))
                .isEqualTo(Map.of("FAKE-lab-results", "01-20-2026"));
    }

    // The template writes the list twice: as display columns and in the query itself.
    @ParameterizedTest(name = "query as written: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("should show the most recent test when colonoscopy, stool test and lab result differ")
    void shouldShowMostRecentTest_whenKindsDiffer(boolean asWritten) throws Exception {
        int colonoscopyThenStool = patient("FAKE-colonoscopy-then-stool");
        prevention(colonoscopyThenStool, "COLONOSCOPY", "2023-11-01", COMPLETED);
        prevention(colonoscopyThenStool, "FOBT", "2026-02-01", COMPLETED);
        int stoolThenLab = patient("FAKE-stool-then-lab");
        prevention(stoolThenLab, "FOBT", "2023-12-01", COMPLETED);
        measurement(stoolThenLab, "FOBTLAB", "2026-02-01");
        int labThenColonoscopy = patient("FAKE-lab-then-colonoscopy");
        measurement(labThenColonoscopy, "FOBTLAB", "2023-12-01");
        prevention(labThenColonoscopy, "COLONOSCOPY", "2026-02-01", COMPLETED_EXTERNALLY);
        int sameDay = patient("FAKE-same-day");
        prevention(sameDay, "FOBT", "2026-02-01", COMPLETED);
        prevention(sameDay, "COLONOSCOPY", "2026-02-01", COMPLETED);
        // A test that was done is shown before a refusal of the other one, whichever came later.
        int declinedThenStool = patient("FAKE-declined-then-stool");
        prevention(declinedThenStool, "COLONOSCOPY", "2024-02-01", DECLINED);
        prevention(declinedThenStool, "FOBT", "2026-02-01", COMPLETED);
        int labThenDeclined = patient("FAKE-lab-then-declined");
        measurement(labThenDeclined, "FOBTLAB", "2026-02-01");
        prevention(labThenDeclined, "COLONOSCOPY", "2026-03-01", DECLINED);
        prevention(labThenDeclined, "FOBT", "2026-03-01", DECLINED);
        int bothDeclined = patient("FAKE-both-declined");
        prevention(bothDeclined, "COLONOSCOPY", "2024-02-01", DECLINED);
        prevention(bothDeclined, "FOBT", "2026-02-01", DECLINED);

        String template = "colorectal_cancer_bonus.xml";
        assertThat(summary(template)).isEqualTo(new Summary(6, 1));
        Map<String, String> tests = column(template, "Prevention", asWritten);
        Map<String, String> statuses = column(template, "Status", asWritten);
        Map<String, String> dates = column(template, "Prevention Date", asWritten);
        Map<String, String> onMarch31 = column(template, "March 31", asWritten);
        Map<String, String> onSeptember30 = column(template, "Sept 30", asWritten);
        Map<String, String> today = column(template, "Current", asWritten);
        SoftAssertions.assertSoftly(softly -> {
            softly.assertThat(tests).isEqualTo(Map.of(
                    "FAKE-colonoscopy-then-stool", "FOBT", "FAKE-stool-then-lab", "FOBT",
                    "FAKE-lab-then-colonoscopy", "Colonoscopy", "FAKE-same-day", "Colonoscopy",
                    "FAKE-declined-then-stool", "FOBT", "FAKE-lab-then-declined", "FOBT",
                    "FAKE-both-declined", "FOBT"));
            softly.assertThat(statuses).isEqualTo(Map.of(
                    "FAKE-colonoscopy-then-stool", "Eligible", "FAKE-stool-then-lab", "Eligible",
                    "FAKE-lab-then-colonoscopy", "Eligible", "FAKE-same-day", "Eligible",
                    "FAKE-declined-then-stool", "Eligible", "FAKE-lab-then-declined", "Eligible",
                    "FAKE-both-declined", "Refused"));
            softly.assertThat(dates).hasSize(7).allSatisfy((name, date) -> assertThat(date).isEqualTo("02-01-2026"));
            softly.assertThat(onMarch31).allSatisfy((name, months) -> assertThat(months).isEqualTo("1.9"));
            softly.assertThat(onSeptember30).allSatisfy((name, months) -> assertThat(months).isEqualTo("7.9"));
            softly.assertThat(today).allSatisfy((name, months) -> assertThat(months).isEqualTo("10.7"));
        });
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "breast_cancer_bonus.xml, MAM, Last MAM Date",
            "cervical_cancer_bonus.xml, PAP, Last Date",
            "colorectal_cancer_bonus.xml, FOBT, Prevention Date",
            "colorectal_cancer_bonus.xml, COLONOSCOPY, Prevention Date"
    })
    @DisplayName("should list a patient screened after March 31 as done, without changing the closed year")
    void shouldListScreeningAsDone_whenItIsAfterMarch31(String template, String type, String dateColumn)
            throws Exception {
        prevention(patient("FAKE-october"), type, "2026-10-05", COMPLETED);
        int counted = patient("FAKE-counted-and-october");
        prevention(counted, type, "2024-10-05", COMPLETED);
        prevention(counted, type, "2026-10-05", COMPLETED);
        int declined = patient("FAKE-declined-then-october");
        prevention(declined, type, "2025-06-01", DECLINED);
        prevention(declined, type, "2026-10-05", COMPLETED_EXTERNALLY);
        prevention(patient("FAKE-october-declined"), type, "2026-10-05", DECLINED);
        int excluded = patient("FAKE-excluded-and-october");
        prevention(excluded, type, "2025-06-01", INELIGIBLE);
        prevention(excluded, type, "2026-10-05", COMPLETED);
        patient("FAKE-unscreened");

        Summary counts = summary(template);
        Map<String, String> statuses = column(template, "Status");
        Map<String, String> dates = column(template, dateColumn);
        SoftAssertions.assertSoftly(softly -> {
            // The bonus is claimed for the year that closed on March 31.
            softly.assertThat(counts).isEqualTo(new Summary(1, 4));
            softly.assertThat(statuses).isEqualTo(Map.of(
                    "FAKE-october", "Done", "FAKE-counted-and-october", "Eligible",
                    "FAKE-declined-then-october", "Done", "FAKE-october-declined", "No Test",
                    "FAKE-excluded-and-october", "Ineligible", "FAKE-unscreened", "No Test"));
            softly.assertThat(dates).isEqualTo(Map.of(
                    "FAKE-october", "10-05-2026", "FAKE-counted-and-october", "10-05-2024",
                    "FAKE-declined-then-october", "10-05-2026", "FAKE-october-declined", "0",
                    "FAKE-excluded-and-october", "06-01-2025", "FAKE-unscreened", "0"));
        });
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "breast_cancer_bonus.xml, MAM, 1976-05-02",
            "cervical_cancer_bonus.xml, PAP, 2005-05-02",
            "colorectal_cancer_bonus.xml, FOBT, 1976-05-02"
    })
    @DisplayName("should list a screening after March 31 when the earlier one was below the age limit")
    void shouldListScreeningAsDone_whenEarlierOneWasTooYoung(String template, String type, String born)
            throws Exception {
        int patient = patient("FAKE-reached-the-age", born);
        prevention(patient, type, "2025-01-15", COMPLETED);
        prevention(patient, type, "2026-10-05", COMPLETED);

        assertThat(summary(template)).isEqualTo(new Summary(0, 1));
        assertThat(column(template, "Status")).isEqualTo(Map.of("FAKE-reached-the-age", "Done"));
    }

    @Test
    @DisplayName("should judge colonoscopy and stool tests together when one of them is after March 31")
    void shouldListOneScreeningPerPatient_whenTestsDiffer() throws Exception {
        int counted = patient("FAKE-stool-then-colonoscopy");
        prevention(counted, "FOBT", "2025-06-01", COMPLETED);
        prevention(counted, "COLONOSCOPY", "2026-10-05", COMPLETED);
        int lab = patient("FAKE-lab-then-stool");
        measurement(lab, "FOBTLAB", "2025-06-01");
        prevention(lab, "FOBT", "2026-10-05", COMPLETED);
        int declined = patient("FAKE-declined-then-stool");
        prevention(declined, "COLONOSCOPY", "2025-06-01", DECLINED);
        prevention(declined, "FOBT", "2026-10-05", COMPLETED);
        measurement(patient("FAKE-lab-october"), "FOBTLAB", "2026-10-05");
        int both = patient("FAKE-both-after");
        prevention(both, "COLONOSCOPY", "2026-06-10", COMPLETED);
        measurement(both, "FOBTLAB", "2026-10-05");

        String template = "colorectal_cancer_bonus.xml";
        assertThat(summary(template)).isEqualTo(new Summary(2, 3));
        assertThat(column(template, "Status")).isEqualTo(Map.of(
                "FAKE-stool-then-colonoscopy", "Eligible", "FAKE-lab-then-stool", "Eligible",
                "FAKE-declined-then-stool", "Done", "FAKE-lab-october", "Done", "FAKE-both-after", "Done"));
        assertThat(column(template, "Prevention")).isEqualTo(Map.of(
                "FAKE-stool-then-colonoscopy", "FOBT", "FAKE-lab-then-stool", "FOBT",
                "FAKE-declined-then-stool", "FOBT", "FAKE-lab-october", "FOBT", "FAKE-both-after", "FOBT"));
        assertThat(column(template, "Prevention Date")).isEqualTo(Map.of(
                "FAKE-stool-then-colonoscopy", "06-01-2025", "FAKE-lab-then-stool", "06-01-2025",
                "FAKE-declined-then-stool", "10-05-2026", "FAKE-lab-october", "10-05-2026",
                "FAKE-both-after", "10-05-2026"));
        assertThat(column(template, "Current")).containsEntry("FAKE-lab-october", "2.6")
                .containsEntry("FAKE-both-after", "2.6");
    }

    @Test
    @DisplayName("should count flu shots under every stored name, up to January 31 and wherever they were given")
    void shouldCountFluShot_forEverySeasonalRecord() throws Exception {
        prevention(patient("FAKE-november", BORN_1950), "Inf", "2025-11-10", COMPLETED);
        prevention(patient("FAKE-retired-name", BORN_1950), "Flu", "2025-11-10", COMPLETED);
        prevention(patient("FAKE-january", BORN_1950), "Inf", "2026-01-10", COMPLETED);
        prevention(patient("FAKE-last-day", BORN_1950), "Inf", "2026-01-31", COMPLETED);
        prevention(patient("FAKE-pharmacy", BORN_1950), "Inf", "2025-11-10", COMPLETED_EXTERNALLY);
        int given = patient("FAKE-given-then-declined", BORN_1950);
        prevention(given, "Inf", "2025-11-10", COMPLETED);
        prevention(given, "Inf", "2026-01-10", DECLINED);
        int noLonger = patient("FAKE-given-then-ineligible", BORN_1950);
        prevention(noLonger, "Inf", "2025-11-10", COMPLETED);
        prevention(noLonger, "Inf", "2026-01-10", INELIGIBLE);
        int excluded = patient("FAKE-ineligible-then-given", BORN_1950);
        prevention(excluded, "Inf", "2025-11-10", INELIGIBLE);
        prevention(excluded, "Inf", "2026-02-01", COMPLETED);
        int again = patient("FAKE-two-seasons", BORN_1950);
        prevention(again, "Inf", "2025-11-10", COMPLETED);
        prevention(again, "Inf", "2026-11-10", COMPLETED);
        prevention(patient("FAKE-february", BORN_1950), "Inf", "2026-02-01", COMPLETED);
        prevention(patient("FAKE-season-before", BORN_1950), "Inf", "2025-02-10", COMPLETED);
        prevention(patient("FAKE-declined", BORN_1950), "Inf", "2025-11-10", DECLINED);
        prevention(patient("FAKE-ineligible", BORN_1950), "Inf", "2025-11-10", INELIGIBLE);
        prevention(patient("FAKE-other-vaccine", BORN_1950), "Pneu-P-23", "2025-11-10", COMPLETED);

        String template = "flu_immunization_bonus.xml";
        Summary counts = summary(template);
        Map<String, String> statuses = column(template, "Status");
        Map<String, String> dates = column(template, "Last FLU Date");
        SoftAssertions.assertSoftly(softly -> {
            softly.assertThat(counts).isEqualTo(new Summary(8, 6));
            softly.assertThat(statuses).isEqualTo(Map.ofEntries(
                    Map.entry("FAKE-november", "Eligible"), Map.entry("FAKE-retired-name", "Eligible"),
                    Map.entry("FAKE-january", "Eligible"), Map.entry("FAKE-last-day", "Eligible"),
                    Map.entry("FAKE-pharmacy", "Eligible"), Map.entry("FAKE-given-then-declined", "Eligible"),
                    Map.entry("FAKE-given-then-ineligible", "Eligible"),
                    Map.entry("FAKE-ineligible-then-given", "Ineligible"),
                    Map.entry("FAKE-two-seasons", "Eligible"), Map.entry("FAKE-february", "Done"),
                    Map.entry("FAKE-season-before", "Not Done"), Map.entry("FAKE-declined", "Refused"),
                    Map.entry("FAKE-ineligible", "Ineligible"), Map.entry("FAKE-other-vaccine", "Not Done")));
            softly.assertThat(dates).containsEntry("FAKE-two-seasons", "11-10-2025")
                    .containsEntry("FAKE-given-then-declined", "11-10-2025")
                    .containsEntry("FAKE-given-then-ineligible", "11-10-2025").containsEntry("FAKE-february", "02-01-2026");
        });
    }

    @Test
    @DisplayName("should ignore a deleted flu claim")
    void shouldIgnoreFluCodes_whenClaimIsDeleted() throws Exception {
        for (String code : List.of("Q130A", "G590A")) {
            int patient = patient("FAKE-" + code, BORN_1950);
            prevention(patient, "Inf", "2025-11-10", COMPLETED);
            bill(patient, code, "2025-11-20", "D", "D");
            int billed = patient("FAKE-billed-" + code, BORN_1950);
            prevention(billed, "Inf", "2025-11-10", COMPLETED);
            bill(billed, code, "2025-11-20");
        }

        assertThat(column("flu_immunization_bonus.xml", "Tracking Code")).isEqualTo(Map.of("FAKE-Q130A", "0",
                "FAKE-G590A", "0", "FAKE-billed-Q130A", "Q130A", "FAKE-billed-G590A", "0"));
        assertThat(column("flu_immunization_bonus.xml", "Service Code")).isEqualTo(Map.of("FAKE-Q130A", "0",
                "FAKE-G590A", "0", "FAKE-billed-Q130A", "0", "FAKE-billed-G590A", "G590A"));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "current names, Rota-1, Men-C-C, MMR, Var, 0",
            "other current names, Rota-5, Men-C-C, MMR, Var, 0",
            "unspecified rotavirus, Rota, Men-C-C, MMR, Var, 0",
            "retired names, Rot, MenC-C, MMR, VZ, 0",
            "combined vaccine, Rota-1, Men-C-C, MMR-Var, MMR-Var, 0",
            "retired combined vaccine, Rota-1, Men-C-C, MMRV, MMRV, 0",
            "given elsewhere, Rota-1, Men-C-C, MMR, Var, 3"
    })
    @DisplayName("should count a fully immunized child whatever names the vaccines are stored under")
    void shouldCountImmunizedChild_forEveryStoredName(String label, String rotavirus, String meningococcal, String mmr,
            String varicella, String refused) throws Exception {
        immunize(patient("FAKE-child", "2023-03-15"), rotavirus, meningococcal, mmr, varicella, refused);
        immunize(patient("FAKE-mmr-declined", "2023-03-15"), rotavirus, meningococcal, null, null, refused);
        prevention(lastPatient, "MMR", "2024-04-01", DECLINED);
        prevention(lastPatient, "Var", "2024-04-01", INELIGIBLE);

        String template = "childhood_immunization_bonus.xml";
        assertThat(summary(template)).isEqualTo(new Summary(1, 1));
        assertThat(column(template, "Rot (2)")).isEqualTo(Map.of("FAKE-child", "2", "FAKE-mmr-declined", "2"));
        assertThat(column(template, "MenC-C (1)")).isEqualTo(Map.of("FAKE-child", "1", "FAKE-mmr-declined", "1"));
        assertThat(column(template, "MMR (1)")).isEqualTo(Map.of("FAKE-child", "1", "FAKE-mmr-declined", "refused"));
        assertThat(column(template, "VZ (1)")).isEqualTo(Map.of("FAKE-child", "1", "FAKE-mmr-declined", "refused"));
        assertThat(column(template, "DTaP (4)")).isEqualTo(Map.of("FAKE-child", "4", "FAKE-mmr-declined", "4"));
    }

    @Test
    @DisplayName("should cover children who are 30 to 42 months old on March 31")
    void shouldCoverChildren_from30To42Months() throws Exception {
        patient("FAKE-29-months", "2023-10-01");
        patient("FAKE-30-months", "2023-09-30");
        patient("FAKE-42-months", "2022-09-01");
        patient("FAKE-43-months", "2022-08-31");
        patient("FAKE-50-months", "2022-01-31");

        assertThat(summary("childhood_immunization_bonus.xml")).isEqualTo(new Summary(0, 2));
        assertThat(column("childhood_immunization_bonus.xml", "MMR (1)").keySet())
                .containsExactlyInAnyOrder("FAKE-30-months", "FAKE-42-months");
    }

    private static final String BORN_1950 = "1950-02-02";
    private static final String COMPLETED = "0";
    private static final String DECLINED = "1";
    private static final String INELIGIBLE = "2";
    private static final String COMPLETED_EXTERNALLY = "3";

    /** The two columns of the summary. */
    private record Summary(int eligible, int ineligible) {
    }

    private Summary summary(String template) throws Exception {
        IndicatorTemplateXML xml = load(template);
        IndicatorQueryHandler handler = new IndicatorQueryHandler();
        handler.setParameters(xml.getIndicatorParameters());
        handler.setRanges(xml.getIndicatorRanges());
        List<Map<String, String>> rows = run(handler.buildBoundQuery(xml.getIndicatorQuery()));
        assertThat(rows).hasSize(1);
        List<String> columns = List.copyOf(rows.getFirst().values());
        assertThat(columns).hasSize(2);
        return new Summary(Integer.parseInt(columns.get(0)), Integer.parseInt(columns.get(1)));
    }

    /** One column of the patient list, by patient last name. */
    private Map<String, String> column(String template, String title) throws Exception {
        return column(template, title, false);
    }

    /** As above; {@code asWritten} reads the select list of the query instead of the display columns. */
    private Map<String, String> column(String template, String title, boolean asWritten) throws Exception {
        IndicatorTemplateXML xml = load(template);
        DrilldownQueryHandler handler = new DrilldownQueryHandler();
        if (!asWritten) {
            handler.setColumns(xml.getDrilldownDisplayColumns());
        }
        handler.setParameters(xml.getDrilldownParameters(null));
        handler.setRanges(xml.getDrilldownRanges());
        List<Map<String, String>> displayed = run(handler.buildBoundQuery(xml.getDrilldownQuery()));
        Map<String, String> values = new LinkedHashMap<>();
        for (Map<String, String> row : displayed) {
            assertThat(row).containsKey(title);
            String name = row.get(asWritten ? "Name" : "Patient Name").split(",")[0];
            assertThat(values.put(name, row.get(title))).as("one row for %s", name).isNull();
        }
        return values;
    }

    private List<Map<String, String>> run(AbstractQueryHandler.BoundQuery bound) throws SQLException {
        List<Map<String, String>> found = new ArrayList<>();
        try (PreparedStatement query = connection.prepareStatement(onH2(bound.sql()))) {
            for (int i = 0; i < bound.parameters().size(); i++) {
                query.setObject(i + 1, bound.parameters().get(i));
            }
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) {
                    Map<String, String> row = new LinkedHashMap<>();
                    for (int i = 1; i <= rows.getMetaData().getColumnCount(); i++) {
                        row.put(rows.getMetaData().getColumnLabel(i), rows.getString(i));
                    }
                    found.add(row);
                }
            }
        }
        return found;
    }

    private static String onH2(String mariaDbSql) {
        String sql = mariaDbSql.replaceAll("(?m)--[^\\r\\n]*", " ").replaceAll("\\s+", " ");
        // Only the ordinary breast and cervical reports still need this H2 workaround.
        // Keep grouping intact for the bonus reports and both colorectal queries.
        if (sql.contains("IFNULL(dxr.dxresearch_code,-1) NOT LIKE")) {
            sql = ONE_ROW_PER_PATIENT.matcher(sql).replaceAll("");
        }
        // H2 would group this one by its own alias, an aggregate; one row per name stays one row.
        sql = sql.replace("MAX(`name`) AS 'name'", "`name`");
        return sql.replaceAll("\"([^\"]*)\"", "'$1'")
                .replaceAll("AS '([^']*)'", "AS \"$1\"")
                .replace("NOW()", "DATE '" + TODAY + "'")
                .replaceAll("\\bIF ?\\(", "CASEWHEN(")
                .replaceAll("\\bDATEDIFF\\(", "DAYS_APART(")
                .replace("TIMESTAMPDIFF( MONTH,", "MONTHS_APART(")
                .replaceAll(", INTERVAL (\\d+) MONTH *\\)", ", $1)")
                // MariaDB mixes text with the number 0 in one column; H2 would read the text as a number.
                .replaceAll(", ?0 ?\\)", ", '0')")
                .replace("IFNULL(dxr.dxresearch_code,-1)", "IFNULL(dxr.dxresearch_code,'-1')")
                .replaceAll("ELSE 0 END", "ELSE '0' END")
                .replaceAll("ELSE (IFNULL\\( \\w+\\.id, '0'\\)) END", "ELSE CAST($1 AS VARCHAR) END");
    }

    /** The MariaDB date functions the templates use, for the formats they use. */
    public static final class MariaDbDates {
        private MariaDbDates() {
        }

        public static Date str_to_date(String text, String format) {
            String[] part = text.split(",");
            return switch (format) {
                case "%d,%m,%Y" -> Date.valueOf(LocalDate.of(number(part[2]), number(part[1]), number(part[0])));
                case "%Y,%m,%d" -> Date.valueOf(LocalDate.of(number(part[0]), number(part[1]), number(part[2])));
                default -> throw new IllegalArgumentException(format);
            };
        }

        public static String date_format(String value, String format) {
            assertThat(format).isEqualTo("%m-%d-%Y");
            return value == null ? null : day(value).format(DateTimeFormatter.ofPattern("MM-dd-yyyy"));
        }

        public static Date date_sub(Date date, int months) {
            return date_add(date, -months);
        }

        public static Date date_add(Date date, int months) {
            return date == null ? null : Date.valueOf(date.toLocalDate().plusMonths(months));
        }

        public static Integer days_apart(String later, String earlier) {
            return later == null || earlier == null ? null
                    : (int) ChronoUnit.DAYS.between(day(earlier), day(later));
        }

        /** Completed months, as MariaDB counts them; H2 counts the month borders crossed. */
        public static int months_apart(Date earlier, Date later) {
            return (int) ChronoUnit.MONTHS.between(earlier.toLocalDate(), later.toLocalDate());
        }

        private static LocalDate day(String value) {
            return LocalDate.parse(value.substring(0, 10));
        }

        private static int number(String digits) {
            return Integer.parseInt(digits.trim());
        }
    }

    private static IndicatorTemplateXML load(String template) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        try (InputStream in = Files.newInputStream(TEMPLATE_DIR.resolve(template))) {
            IndicatorTemplateXML xml = new IndicatorTemplateXML(factory.newDocumentBuilder().parse(in));
            // Stands in for the logged-in provider alias so no LoggedInInfo is needed.
            xml.setProviderNo(PROVIDER_NO);
            return xml;
        }
    }

    /** An enrolled, active woman of 60, so she belongs to every cancer screening target group. */
    private int patient(String lastName) throws SQLException {
        return patient(lastName, "1966-02-02");
    }

    private int patient(String lastName, String born) throws SQLException {
        String[] birth = born.split("-");
        update("INSERT INTO demographic VALUES (?, ?, 'Test', ?, ?, ?, 'F', 'AC', 'RO', ?)",
                ++lastPatient, lastName, birth[0], birth[1], birth[2], PROVIDER_NO);
        return lastPatient;
    }

    private void prevention(int patient, String type, String date, String refused) throws SQLException {
        update("INSERT INTO preventions (demographic_no, prevention_type, prevention_date, refused) VALUES (?, ?, ?, ?)",
                patient, type, date + " 09:30:00", refused);
    }

    /** The result of the test entered last. */
    private void result(String value) throws SQLException {
        update("INSERT INTO preventionsExt (prevention_id, keyval, val) SELECT MAX(id), 'result', ? FROM preventions", value);
    }

    /** All doses the childhood report asks for; a null type is left out. */
    private void immunize(int patient, String rotavirus, String meningococcal, String mmr, String varicella,
            String refused) throws SQLException {
        for (String date : List.of("2023-05-20", "2023-07-20", "2023-09-20", "2024-09-20")) {
            prevention(patient, "DTaP-IPV-Hib", date, COMPLETED);
        }
        for (String date : List.of("2023-05-20", "2023-07-20", "2024-03-20")) {
            prevention(patient, "Pneu-C-13", date, COMPLETED);
        }
        prevention(patient, rotavirus, "2023-05-20", refused);
        prevention(patient, rotavirus, "2023-07-20", refused);
        prevention(patient, meningococcal, "2024-03-20", refused);
        if (mmr != null) {
            prevention(patient, mmr, "2024-04-01", refused);
        }
        if (varicella != null && !varicella.equals(mmr)) {
            prevention(patient, varicella, "2024-06-20", refused);
        }
    }

    private void measurement(int patient, String type, String date) throws SQLException {
        update("INSERT INTO measurements (demographicNo, type, dateObserved) VALUES (?, ?, ?)",
                patient, type, date + " 09:30:00");
    }

    private void diagnosis(int patient, String code) throws SQLException {
        update("INSERT INTO dxresearch VALUES (?, ?, 'A')", patient, code);
    }

    private void bill(int patient, String serviceCode, String date) throws SQLException {
        bill(patient, serviceCode, date, "B", "B");
    }

    private void bill(int patient, String serviceCode, String date, String claimStatus, String itemStatus)
            throws SQLException {
        update("INSERT INTO billing_on_cheader1 VALUES (?, ?, ?)", ++lastBill, patient, claimStatus);
        update("INSERT INTO billing_on_item (ch1_id, service_code, service_date, status) VALUES (?, ?, ?, ?)",
                lastBill, serviceCode, Date.valueOf(date), itemStatus);
    }

    private void update(String sql, Object... values) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) {
                statement.setObject(i + 1, values[i]);
            }
            statement.executeUpdate();
        }
    }
}
