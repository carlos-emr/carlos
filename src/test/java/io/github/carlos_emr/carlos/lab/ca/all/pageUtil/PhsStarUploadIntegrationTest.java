/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import io.github.carlos_emr.carlos.lab.ca.all.upload.HandlerClassFactory;
import io.github.carlos_emr.carlos.lab.FileUploadCheck;
import io.github.carlos_emr.carlos.commn.dao.utils.AuthUtils;
import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.dao.OtherIdDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicArchive;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.DemographicExtArchive;
import java.lang.reflect.Field;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Sends PHS/STAR hospital messages through the integration reader and checksum service with the real
 * DAOs, and looks at what they leave in the chart and in the list of files already received.
 *
 * @since 2026-12-25
 */
@Tag("integration")
@Tag("lab")
@Tag("upload")
@Tag("hl7")
@Tag("demographic")
class PhsStarUploadIntegrationTest extends LabUploadPageTestBase {
    private static final Date STATUS_DATE = date(2025, 5, 5);

    private final List<Integer> patients = new ArrayList<>();
    private String chartNo;
    private Object originalOtherIdDao;

    @ParameterizedTest
    @ValueSource(strings = {"PHS", "PDFDOC", "FHIR_COMMUNICATION_REQUEST"})
    void shouldRefuseIntegrationReadersOnTheInteractiveUploadPage(String type) throws Exception {
        String message = adt("A08", mrn(), "FAKE-BLOCKED^FAKE-Chart", "19500203");
        assertThat(submitUpload(type, message, StandardCharsets.UTF_8)).isEqualTo("input");
        assertThat(request.getAttribute("filesStatusMap")).isNull();
        assertThat(storedMessages()).isEmpty();
    }

    private String deliver(String content) throws Exception {
        var saved = Files.writeString(documentDir.resolve(fileName), content, StandardCharsets.UTF_8);
        var login = AuthUtils.initLoginContext();
        var handler = HandlerClassFactory.getHandler("PHS");
        FileUploadCheck.StoreOutcome outcome;
        try {
            outcome = FileUploadCheck.storeSavedFileIfNew(saved.toFile(), documentDir.toFile(), fileName,
                    "999998", checksumId -> handler.parse(login, "PHS", saved.toString(), checksumId, "127.0.0.1") != null);
        } catch (RuntimeException rejected) {
            return "FAILED";
        }
        return switch (outcome) {
            case ALREADY_RECORDED -> "EXISTS";
            case STORED -> "COMPLETED";
            default -> handler.isNotApplied() ? "NOT_APPLIED" : "INVALID";
        };
    }

    @BeforeEach
    void usePresentBeans() throws Exception {
        chartNo = String.valueOf(100_000_000L + System.nanoTime() % 900_000_000L);
        // OtherIdManager keeps the DAO it found when it was loaded, which may be another test's mock.
        originalOtherIdDao = otherIdDao().get(null);
        otherIdDao().set(null, applicationContext.getBean(OtherIdDAO.class));
    }

    @AfterEach
    void removePatients() throws Exception {
        try {
            tx.executeWithoutResult(status -> {
                for (Integer patient : patients) {
                    for (String owned : List.of("DemographicExtArchive x where x.demographicNo",
                            "DemographicArchive x where x.demographicNo", "DemographicExt x where x.demographicNo",
                            "Demographic x where x.demographicNo")) {
                        em.createQuery("delete from " + owned + " = :patient").setParameter("patient", patient)
                                .executeUpdate();
                    }
                    em.createQuery("delete from OtherId x where x.tableName = 1 and x.tableId = :patient")
                            .setParameter("patient", patient.toString()).executeUpdate();
                }
            });
        } finally {
            otherIdDao().set(null, originalOtherIdDao);
        }
    }

    private static Field otherIdDao() throws NoSuchFieldException {
        Field dao = OtherIdManager.class.getDeclaredField("otherIdDao");
        dao.setAccessible(true);
        return dao;
    }

    private static Date date(int year, int month, int day) {
        return Date.from(LocalDate.of(year, month, day).atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    /** A deceased patient whose chart holds a full address, both telephone numbers and a cell phone. */
    private Demographic storedPatient() {
        return tx.execute(status -> {
            Demographic patient = new Demographic();
            patient.setLastName("FAKE-STORED");
            patient.setFirstName("FAKE-Chart");
            patient.setYearOfBirth("1950");
            patient.setMonthOfBirth("02");
            patient.setDateOfBirth("03");
            patient.setSex("F");
            patient.setChartNo(chartNo);
            patient.setAddress("1 FAKE Street");
            patient.setCity("Testville");
            patient.setProvince("ON");
            patient.setPostal("A1A 1A1");
            patient.setPhone("416-555-0100");
            patient.setPhone2("416-555-0101");
            patient.setHin("9000000001");
            patient.setHcType("ON");
            patient.setVer("AB");
            patient.setPatientStatus("DE");
            patient.setPatientStatusDate(STATUS_DATE);
            patient.setLastUpdateDate(date(2025, 5, 6));
            em.persist(patient);
            em.persist(new DemographicExt("999998", patient.getDemographicNo(), "demo_cell", "416-555-0102"));
            em.flush();
            patients.add(patient.getDemographicNo());
            return patient;
        });
    }

    private Demographic chart(Demographic patient) {
        return tx.execute(status -> {
            em.clear();
            return em.find(Demographic.class, patient.getDemographicNo());
        });
    }

    private <T> List<T> rows(Class<T> type, Demographic patient) {
        return tx.execute(status -> em.createQuery("select x from " + type.getSimpleName()
                        + " x where x.demographicNo = :patient order by x.id", type)
                .setParameter("patient", patient.getDemographicNo()).getResultList());
    }

    /** A patient message; {@code fields} are PID-7 and the ones after it. */
    private String adt(String event, String ids, String name, String fields) {
        return "MSH|^~\\&|TEST|CLINIC|CARLOS|CLINIC|202610011000||ADT^" + event + "|" + chartNo + "|P|2.3\n"
                + "EVN|" + event + "|202610011000\n"
                + "PID|1||" + ids + "||" + name + "||" + fields + "\n"
                + "PV1|1|O\n";
    }

    private String mrn() {
        return chartNo + "^^^TEST^MR";
    }

    @ParameterizedTest
    @ValueSource(strings = {"A08", "A31", "A04"})
    void shouldKeepWhatTheMessageLeavesOut_forAnUpdate(String event) throws Exception {
        Demographic patient = storedPatient();

        assertThat(deliver(adt(event, mrn(), "FAKE-CORRECTED^FAKE-Chart", "19500203"))).isEqualTo("COMPLETED");

        Demographic updated = chart(patient);
        assertThat(updated.getLastName()).isEqualTo("FAKE-CORRECTED");
        assertThat(updated.getAddress()).isEqualTo("1 FAKE Street");
        assertThat(updated.getCity()).isEqualTo("Testville");
        assertThat(updated.getProvince()).isEqualTo("ON");
        assertThat(updated.getPostal()).isEqualTo("A1A 1A1");
        assertThat(updated.getPhone()).contains("555").contains("0100");
        assertThat(updated.getPhone2()).contains("555").contains("0101");
        assertThat(updated.getSex()).isEqualTo("F");
        assertThat(updated.getPatientStatus()).as("a deceased patient stays deceased").isEqualTo("DE");
        assertThat(updated.getPatientStatusDate()).isEqualToIgnoringHours(STATUS_DATE);
        assertThat(updated.getHin()).isEqualTo("9000000001");
        assertThat(updated.getVer()).isEqualTo("AB");
    }

    @Test
    void shouldKeepTheNameAndBirthDate_whenTheMessageLeavesThemOut() throws Exception {
        Demographic patient = storedPatient();

        assertThat(deliver(adt("A08", mrn(), "", "|M"))).isEqualTo("COMPLETED");

        Demographic updated = chart(patient);
        assertThat(updated.getSex()).isEqualTo("M");
        assertThat(updated.getLastName()).isEqualTo("FAKE-STORED");
        assertThat(updated.getFirstName()).isEqualTo("FAKE-Chart");
        assertThat(updated.getFormattedDob()).isEqualTo("1950-02-03");
    }

    @Test
    void shouldStoreEveryValue_whenTheMessageCarriesThem() throws Exception {
        Demographic patient = storedPatient();

        assertThat(deliver(adt("A08", mrn() + "~9000000002^^^ON^JHN^^^20300131^^CD", "FAKE-MOVED^FAKE-New",
                "19510304|M|||2 FAKE Road^Unit 5^Newtown^BC^B2B 2B2^CAN||6045550110|6045550111"))).isEqualTo("COMPLETED");

        Demographic updated = chart(patient);
        assertThat(updated.getLastName()).isEqualTo("FAKE-MOVED");
        assertThat(updated.getFirstName()).isEqualTo("FAKE-New");
        assertThat(updated.getFormattedDob()).isEqualTo("1951-03-04");
        assertThat(updated.getSex()).isEqualTo("M");
        assertThat(updated.getAddress()).isEqualTo("2 FAKE Road Unit 5");
        assertThat(updated.getCity()).isEqualTo("Newtown");
        assertThat(updated.getProvince()).isEqualTo("BC");
        assertThat(updated.getPostal()).isEqualTo("B2B 2B2");
        assertThat(updated.getPhone()).contains("604").contains("0110");
        assertThat(updated.getPhone2()).contains("604").contains("0111");
        assertThat(updated.getHin()).isEqualTo("9000000002");
        assertThat(updated.getVer()).isEqualTo("CD");
        assertThat(updated.getPatientStatus()).isEqualTo("DE");
    }

    /** The chart holds "1 FAKE Street, Testville, ON, A1A 1A1" before each update. */
    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "'^^^ON',                            1 FAKE Street,        Testville, ON, A1A 1A1",
            "'^^^^B2B 2B2',                      1 FAKE Street,        Testville, ON, B2B 2B2",
            "'1 fake  street^^Testville^ON',     1 fake  street,       Testville, ON, A1A 1A1",
            "'1 FAKE St.',                       1 FAKE St.,           Testville, ON, A1A 1A1",
            "'1 FAKE Street^Unit 5',             1 FAKE Street Unit 5, Testville, ON, A1A 1A1",
            "'^Unit 5',                          1 FAKE Street,        Testville, ON, A1A 1A1",
            "'\"\"^Unit 5',                      Unit 5,               Testville, ON, A1A 1A1",
            "'\"\"^^Newtown',                    '',                   Newtown,   ON, A1A 1A1",
            "'2 FAKE Road^^Newtown^BC',          2 FAKE Road,          Newtown,   BC, A1A 1A1"})
    void shouldWriteOnlyTheAddressPartsSent_forAnUpdate(String sent, String address, String city, String province,
                                                        String postal) throws Exception {
        Demographic patient = storedPatient();

        assertThat(deliver(adt("A08", mrn(), "FAKE-STORED^FAKE-Chart", "19500203|F|||" + sent)))
                .isEqualTo("COMPLETED");

        Demographic updated = chart(patient);
        assertThat(updated.getAddress()).isEqualTo(address);
        assertThat(updated.getCity()).isEqualTo(city);
        assertThat(updated.getProvince()).isEqualTo(province);
        assertThat(updated.getPostal()).isEqualTo(postal);
    }

    /** The second one also says which kind of address it is about. */
    @ParameterizedTest
    @ValueSource(strings = {"\"\"", "\"\"^^^^^^H"})
    void shouldClearTheWholeAddress_whenTheNullStandsForAllOfIt(String sent) throws Exception {
        Demographic patient = storedPatient();

        assertThat(deliver(adt("A08", mrn(), "FAKE-STORED^FAKE-Chart", "19500203|F|||" + sent)))
                .isEqualTo("COMPLETED");

        Demographic updated = chart(patient);
        assertThat(updated.getAddress()).isEmpty();
        assertThat(updated.getCity()).as("a part of an address that is gone").isEmpty();
        assertThat(updated.getProvince()).isNull();
        assertThat(updated.getPostal()).isEmpty();
    }

    @Test
    void shouldClearTheValues_forTheExplicitNullOfHl7() throws Exception {
        Demographic patient = storedPatient();

        assertThat(deliver(adt("A31", mrn() + "~\"\"^^^ON^JHN", "\"\"^\"\"",
                "\"\"|\"\"|||\"\"^\"\"^\"\"^\"\"^\"\"||\"\"|\"\""))).isEqualTo("COMPLETED");

        Demographic updated = chart(patient);
        assertThat(updated.getAddress()).isEmpty();
        assertThat(updated.getCity()).isEmpty();
        assertThat(updated.getProvince()).isNull();
        assertThat(updated.getPostal()).isEmpty();
        assertThat(updated.getSex()).isEmpty();
        assertThat(updated.getPhone()).isEmpty();
        assertThat(updated.getPhone2()).isEmpty();
        assertThat(updated.getLastName()).as("a chart needs a name").isEqualTo("FAKE-STORED");
        assertThat(updated.getFirstName()).isEqualTo("FAKE-Chart");
        assertThat(updated.getFormattedDob()).as("and a birth date").isEqualTo("1950-02-03");
        assertThat(updated.getHin()).isEqualTo("9000000001");
    }

    @Test
    void shouldKeepTheReplacedVersion_whenAMessageChangesTheChart() throws Exception {
        Demographic patient = storedPatient();

        assertThat(deliver(adt("A08", mrn(), "FAKE-MOVED^FAKE-Chart",
                "19500203|F|||2 FAKE Road^^Newtown^BC^B2B 2B2||6045550110"))).isEqualTo("COMPLETED");

        assertThat(chart(patient).getCity()).isEqualTo("Newtown");
        DemographicArchive replaced = assertThat(rows(DemographicArchive.class, patient)).singleElement().actual();
        assertThat(replaced.getLastName()).isEqualTo("FAKE-STORED");
        assertThat(replaced.getAddress()).isEqualTo("1 FAKE Street");
        assertThat(replaced.getCity()).isEqualTo("Testville");
        assertThat(replaced.getPhone()).contains("0100");
        assertThat(replaced.getLastUpdateDate()).as("the time of the version itself").isBefore(date(2025, 6, 1));
        assertThat(rows(DemographicExtArchive.class, patient)).as("the history of the chart also reads the cell phone")
                .singleElement().satisfies(cell -> {
                    assertThat(cell.getArchiveId()).isEqualTo(replaced.getId());
                    assertThat(cell.getKey()).isEqualTo("demo_cell");
                    assertThat(cell.getValue()).contains("0102");
                });
    }

    private String temporaryNumber(Demographic patient) {
        return tx.execute(status -> OtherIdManager.getDemoOtherId(patient.getDemographicNo(), "TMR"));
    }

    @Test
    void shouldFindThePatientByTheTemporaryNumber_afterAnUpdateNamedIt() throws Exception {
        Demographic patient = storedPatient();
        String temporary = "T" + chartNo;

        assertThat(deliver(adt("A08", mrn() + "~" + temporary + "^^^TEST^TMR", "FAKE-STORED^FAKE-Chart",
                "19500203|F"))).isEqualTo("COMPLETED");
        assertThat(temporaryNumber(patient)).isEqualTo(temporary);

        assertThat(deliver(adt("A08", temporary + "^^^TEST^TMR", "FAKE-SECOND^FAKE-Chart", "19500203|F")))
                .isEqualTo("COMPLETED");
        assertThat(chart(patient).getLastName()).isEqualTo("FAKE-SECOND");
    }

    @Test
    void shouldReplaceTheTemporaryNumber_whenAnUpdateNamesAnother() throws Exception {
        Demographic patient = storedPatient();
        String update = adt("A08", mrn() + "~T1" + chartNo + "^^^TEST^TMR", "FAKE-STORED^FAKE-Chart", "19500203|F");

        assertThat(deliver(update)).isEqualTo("COMPLETED");
        assertThat(deliver(update.replace("~T1", "~T2"))).isEqualTo("COMPLETED");
        assertThat(deliver(update.replace("~T1" + chartNo + "^^^TEST^TMR", "")))
                .as("an update without a temporary number").isEqualTo("COMPLETED");

        assertThat(temporaryNumber(patient)).isEqualTo("T2" + chartNo);
    }

    @ParameterizedTest
    @ValueSource(strings = {"A08", "A31", "A04"})
    void shouldApplyTheSameFileLater_whenThePatientWasNotOnFile(String event) throws Exception {
        String update = adt(event, mrn(), "FAKE-CORRECTED^FAKE-Chart", "19500203|F");

        assertThat(deliver(update)).as("nothing was stored, and it is not said to be").isEqualTo("NOT_APPLIED");
        assertNothingLeftBehind();
        assertThat(deliver(update)).as("a second try before the patient is added").isEqualTo("NOT_APPLIED");

        Demographic patient = storedPatient();
        assertThat(deliver(update)).as("the same file, now that the patient is on file").isEqualTo("COMPLETED");
        assertThat(chart(patient).getLastName()).isEqualTo("FAKE-CORRECTED");
        assertThat(deliver(update)).as("an applied file is still remembered").isEqualTo("EXISTS");
    }

    @ParameterizedTest
    @ValueSource(strings = {"S13", "S14", "S15"})
    void shouldAcceptTheSameFileAgain_whenItsAppointmentWasNotBookedYet(String event) throws Exception {
        storedPatient();
        String change = "MSH|^~\\&|TEST|CLINIC|CARLOS|CLINIC|202610011000||SIU^" + event + "|" + chartNo + "|P|2.4\n"
                + "SCH|1|FAKE-PLACER~FAKE-BOOKING|||UNIT^FAKE Unit||FAKE review|FUP^Follow up|30|MIN|^^^202612291000\n"
                + "PID|1||" + mrn() + "||FAKE-STORED^FAKE-Chart||19500203|F||||||||||ACC" + chartNo + "^^^TEST^AN\n";

        assertThat(deliver(change)).as("the change of an appointment nobody has booked").isEqualTo("FAILED");
        assertNothingLeftBehind();
        assertThat(deliver(change)).as("the file is not refused as a duplicate").isEqualTo("FAILED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"A03", "A04"})
    void shouldAcceptTheMessage_forAWalkInWithoutABooking(String event) throws Exception {
        storedPatient();

        assertThat(deliver(adt(event, mrn(), "FAKE-STORED^FAKE-Chart", "19500203|F||||||||||ACC" + chartNo
                + "^^^TEST^AN"))).isEqualTo("COMPLETED");
    }
}
