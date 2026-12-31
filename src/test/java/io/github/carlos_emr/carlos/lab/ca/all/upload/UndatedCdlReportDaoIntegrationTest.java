/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.upload;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.List;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.Session;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * CDL reports that were stored without a date get the laboratory time from the original message.
 * The migration reads the stored message with functions that only MariaDB has.
 *
 * @since 2026-12-25
 */
@Tag("integration")
@Tag("dao")
@Tag("lab")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_DAO", matches = "true")
class UndatedCdlReportDaoIntegrationTest extends CarlosTestBase {

    private static final Path MIGRATIONS = Path.of("database/mysql/migration/common");

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager em;

    /** An order for each collection time; {@code -} stands for an order without one. */
    private static String report(String collected, String admitted, String lineEnd) {
        StringBuilder report = new StringBuilder("MSH|^~\\&|FAKELAB|QALAB|CARLOS|TEST|20260310080000||ORU^R01|FAKE1|P|2.3" + lineEnd
                + "PID|1||9999999999||FAKE^\u00c9LODIE||19800102|F" + lineEnd
                + "PV1|1|O" + "|".repeat(17) + "FAKE-ACC" + "|".repeat(25) + (admitted == null ? "" : admitted) + lineEnd);
        for (String time : collected.split(",")) {
            report.append("OBR|1||FAKE1|CHEM^Synthetic panel^^CHEMISTRY|||").append(time.equals("-") ? "" : time).append(lineEnd)
                    .append("OBX|1|NM|K^Potassium||4.1|mmol/L|3.5-5.0||||F").append(lineEnd);
        }
        return report.toString();
    }

    private static String encoded(String report) {
        return Base64.getEncoder().encodeToString(report.getBytes(StandardCharsets.UTF_8));
    }

    private int store(String type, String message, String date) {
        Hl7TextMessage stored = new Hl7TextMessage();
        stored.setType(type);
        stored.setServiceName("FAKE");
        stored.setBase64EncodedeMessage(message);
        em.persist(stored);
        Hl7TextInfo info = new Hl7TextInfo();
        info.setLabNumber(stored.getId());
        info.setAccessionNumber("FAKE-ACC-UNDATED");
        info.setReportStatus("F");
        em.persist(info);
        em.flush();
        // The entity would turn an empty text into NULL.
        em.createNativeQuery("UPDATE hl7TextInfo SET obr_date = ?1 WHERE lab_no = ?2").setParameter(1, date)
                .setParameter(2, stored.getId()).executeUpdate();
        return stored.getId();
    }

    private String dateOf(int lab) {
        return (String) em.createNativeQuery("SELECT obr_date FROM hl7TextInfo WHERE lab_no = ?1").setParameter(1, lab)
                .getSingleResult();
    }

    /** Twice, because a second run must not change what the first one stored. */
    private void migrate() throws Exception {
        List<Path> files;
        try (Stream<Path> all = Files.list(MIGRATIONS)) {
            files = all.filter(file -> file.getFileName().toString().startsWith("V1.0.59.120__")).toList();
        }
        assertThat(files).hasSize(1);
        em.unwrap(Session.class).doWork(connection -> {
            for (int run = 0; run < 2; run++) {
                ScriptUtils.executeSqlScript(connection, new FileSystemResource(files.get(0)));
            }
        });
        em.clear();
    }

    @ParameterizedTest(name = "collected {0}, admitted {1}: {2}")
    @CsvSource({"20260309081500,20260301073000,2026-03-09 08:15:00", "202603090815,20260301073000,2026-03-09 08:15:00",
            "2026030908,20260301073000,2026-03-09 08:00:00", "20260309081,20260301073000,2026-03-09 08:00:00",
            "20260309,20260301073000,2026-03-09 00:00:00", "202603,20260301073000,2026-03-01 00:00:00",
            "2026,20260301073000,2026-01-01 00:00:00", "202600,20260301073000,2026-01-01 00:00:00",
            "202603-0500,20260301073000,2026-03-01 00:00:00",
            "20260309081500.25^X,20260301073000,2026-03-09 08:15:00", "20260309240000,20260301073000,2026-03-10 00:00:00",
            "20260309.5,20260301073000,2026-03-09 00:00:00", "2026030908150,20260301073000,2026-03-09 08:15:00",
            "20260309241,20260301073000,2026-03-10 00:00:00", "'2026030999,20260309081500',20260301073000,2026-03-09 08:15:00",
            "2026030999,20260301073000,2026-03-01 07:30:00", "202603090860,20260301073000,2026-03-01 07:30:00",
            "20260309081560,20260301073000,2026-03-01 07:30:00", "202603092401,20260301073000,2026-03-01 07:30:00",
            "202603090,20260301073000,2026-03-01 07:30:00", "202603090815001,20260301073000,2026-03-01 07:30:00",
            "20260309 noon,20260301073000,2026-03-01 07:30:00", "20260300,20260301073000,2026-03-01 07:30:00",
            "19000229,20260301073000,2026-03-01 07:30:00", "20000229,20260301073000,2000-02-29 00:00:00",
            "20260229,20260301073000,2026-03-01 07:30:00", "20240229,20260301073000,2024-02-29 00:00:00",
            "'20260229,20260309081500',20260301073000,2026-03-09 08:15:00",
            "20260230,20260301073000,2026-03-01 07:30:00", "20261131081500,20260301073000,2026-03-01 07:30:00",
            "202613,20260301073000,2026-03-01 07:30:00", "'-,20260309081500',20260301073000,2026-03-09 08:15:00",
            "'unknown,20260309081500',20260301073000,2026-03-09 08:15:00", "-,20260301073000,2026-03-01 07:30:00",
            "2026-03-09,20260301073000,2026-03-01 07:30:00", "-,20260301,2026-03-01 00:00:00"})
    void shouldDateTheReport_likeTheReaderOfCdlReports(String collected, String admitted, String expected) throws Exception {
        assertDates(collected, admitted, expected, expected);
    }

    @Test
    void shouldKeepTheOriginalMigrationResult_whenNewUploadsConvertTheOffsetToServerTime() throws Exception {
        // V1.0.59.120 predates the offset correction and records the lab's wall time.
        String serverTime = Instant.parse("2026-03-09T13:15:00Z").atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        assertDates("20260309081500-0500", "20260301073000", "2026-03-09 08:15:00", serverTime);
    }

    private void assertDates(String collected, String admitted, String migrated, String uploaded) throws Exception {
        for (String lineEnd : List.of("\r", "\n", "\r\n")) {
            for (String missing : new String[]{null, ""}) {
                String report = report(collected, admitted, lineEnd);
                int lab = store("CDL", encoded(report), missing);

                migrate();

                assertThat(dateOf(lab)).isEqualTo(migrated);
                assertThat(MessageUploader.observationDateForStorage(Factory.getHandler("CDL", report))).isEqualTo(uploaded);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"-", "unknown", "2026-03-09", "20260230081500", "00000000", "026"})
    void shouldLeaveTheReportUndated_withoutAReadableDate(String collected) throws Exception {
        int lab = store("CDL", encoded(report(collected, null, "\r")), null);

        migrate();

        assertThat(dateOf(lab)).isNull();
    }

    @Test
    void shouldChangeNothing_forOtherOrUnreadableReports() throws Exception {
        String report = report("20260309081500", "20260301073000", "\r");
        int dated = store("CDL", encoded(report), "2026-01-02 00:00:00");
        int otherFeed = store("GDML", encoded(report), null);
        int unreadable = store("CDL", "this is no Base64 text!", null);
        int notHl7 = store("CDL", encoded("a remark about OBR|1||FAKE1|CHEM|||20260309081500"), null);

        migrate();

        assertThat(dateOf(dated)).isEqualTo("2026-01-02 00:00:00");
        assertThat(dateOf(otherFeed)).isNull();
        assertThat(dateOf(unreadable)).isNull();
        assertThat(dateOf(notHl7)).isNull();
    }

    @Test
    void shouldLinkTheCorrectedReportToTheFirstOne_onceBothAreDated() throws Exception {
        String report = report("20260309081500", "20260301073000", "\r");
        String first = String.valueOf(store("CDL", encoded(report), null));
        String corrected = String.valueOf(store("CDL", encoded(report.replace("4.1", "3.9")), null));
        // Both lab IDs are filed to the same chart. Only their missing collection dates prevent linking.
        em.persist(new PatientLabRouting(Integer.parseInt(first), "HL7", 111));
        em.persist(new PatientLabRouting(Integer.parseInt(corrected), "HL7", 111));
        assertThat(Hl7textResultsData.getMatchingLabs(corrected)).as("as the reports are stored").isEqualTo(corrected);

        migrate();

        assertThat(Hl7textResultsData.getMatchingLabs(first)).isEqualTo(first + "," + corrected);
        assertThat(Hl7textResultsData.getMatchingLabs(corrected)).isEqualTo(first + "," + corrected);
    }

    @Test
    void shouldKeepTheSqlMode_ofTheConnection() throws Exception {
        String before = (String) em.createNativeQuery("SELECT @@SESSION.sql_mode").getSingleResult();

        migrate();

        assertThat(em.createNativeQuery("SELECT @@SESSION.sql_mode").getSingleResult()).isEqualTo(before);
    }
}
