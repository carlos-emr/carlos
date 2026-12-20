/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementsDeleted;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.DefaultGenericHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.GDMLHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unlink of an HL7 report against real DAOs, the real version chain, the real generic handler and
 * the transactional {@link LabPatientUnlinkService} bean (#6214): the readings the report filed are
 * archived with the routing change and their audit rows, a later match files them for the new
 * patient, and a failed audit write leaves the chart and the routing as they were.
 */
@Tag("integration")
@Tag("lab")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Isolated("Binds legacy HL7 static DAOs and the audit DAO to the real test context")
@DisplayName("Unlinking an HL7 report archives the readings it filed")
class LabPatientUnlinkServiceIntegrationTest extends CarlosTestBase {
    /** No handler is configured for this type, so the factory reads it with the generic handler. */
    private static final String TYPE = "SYNTHETIC-GENERIC";

    @Autowired PlatformTransactionManager transactions;
    @Autowired LabPatientUnlinkService unlink;
    @Autowired LabAssignmentReviewService review;
    @Autowired MrpRoutingService matching;
    @Autowired PatientLabRoutingDao routings;
    @Autowired MeasurementDao measurements;
    @Autowired Hl7TextMessageDao messages;
    @Autowired Hl7TextInfoDao infos;
    @Autowired DemographicDao demographics;
    @Autowired OscarLogDao logs;
    @PersistenceContext(unitName = "entityManagerFactory") EntityManager em;

    private final Map<Field, Object> saved = new LinkedHashMap<>();
    private final List<Integer> reports = new ArrayList<>();
    private final List<Integer> patients = new ArrayList<>();
    private TransactionTemplate tx;
    private LoggedInInfo actor;
    private int wrongPatient;
    private int rightPatient;
    private String accession;
    private String oldFilter;
    private Object previousLogs;

    @BeforeEach
    void prepareFixtures() throws Exception {
        tx = new TransactionTemplate(transactions);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        // A unit test may have initialised the legacy readers first with mocked Spring beans.
        for (Class<?> legacy : List.of(Hl7textResultsData.class, CommonLabResultData.class)) {
            for (Field field : legacy.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) && field.getName().endsWith("Dao")) {
                    Object bean = applicationContext.getBeanProvider(field.getType()).getIfUnique();
                    if (bean == null) continue;
                    field.setAccessible(true);
                    saved.put(field, field.get(null));
                    field.set(null, bean);
                }
            }
        }
        previousLogs = ReflectionTestUtils.getField(LogAction.class, "oscarLogDao");
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", logs);
        oldFilter = CarlosProperties.getInstance().getProperty("HL7_LAB_MEASUREMENT_FILTER");
        CarlosProperties.getInstance().setProperty("HL7_LAB_MEASUREMENT_FILTER", ".*");

        actor = new LoggedInInfo();
        Provider provider = new Provider();
        provider.setProviderNo("880011");
        actor.setLoggedInProvider(provider);

        accession = "UNLINK-" + UUID.randomUUID();
        tx.executeWithoutResult(status -> {
            em.createNativeQuery("CREATE TABLE IF NOT EXISTS providerLabRoutingLock (lab_no INT PRIMARY KEY)").executeUpdate();
            wrongPatient = patient("Wrong");
            rightPatient = patient("Right");
        });
    }

    private int patient(String firstName) {
        var demo = new Demographic();
        demo.setFirstName(firstName);
        demo.setLastName(accession);
        demo.setPrefName("");
        demo.setYearOfBirth("1980");
        demo.setMonthOfBirth("01");
        demo.setDateOfBirth("02");
        demo.setSex("F");
        demo.setPatientStatus("AC");
        demo.setProviderNo("999998");
        demographics.save(demo);
        patients.add(demo.getDemographicNo());
        return demo.getDemographicNo();
    }

    @AfterEach
    void removeFixtures() throws Exception {
        try {
            tx.executeWithoutResult(status -> {
                var ids = em.createQuery("select e.measurementId from MeasurementsExt e where e.keyVal='lab_no' and e.val in ?1", Integer.class)
                        .setParameter(1, reports.stream().map(String::valueOf).toList()).getResultList();
                if (!ids.isEmpty()) {
                    em.createQuery("delete from OscarLog l where l.content=?1 and l.contentId in ?2")
                            .setParameter(1, LogConst.CON_MEASUREMENT)
                            .setParameter(2, ids.stream().map(String::valueOf).toList()).executeUpdate();
                    em.createQuery("delete from MeasurementsExt e where e.measurementId in ?1").setParameter(1, ids).executeUpdate();
                    em.createQuery("delete from Measurement m where m.id in ?1").setParameter(1, ids).executeUpdate();
                    em.createQuery("delete from MeasurementsDeleted d where d.originalId in ?1").setParameter(1, ids).executeUpdate();
                }
                if (!reports.isEmpty()) {
                    em.createQuery("delete from OscarLog l where l.content='labPatientRouting' and l.contentId in ?1")
                            .setParameter(1, reports.stream().map(id -> "HL7:" + id).toList()).executeUpdate();
                    em.createQuery("delete from OscarLog l where l.content=?1 and l.contentId in ?2")
                            .setParameter(1, LogConst.CON_HL7_LAB)
                            .setParameter(2, reports.stream().map(String::valueOf).toList()).executeUpdate();
                    em.createQuery("delete from PatientLabRouting p where p.labType='HL7' and p.labNo in ?1").setParameter(1, reports).executeUpdate();
                    em.createQuery("delete from Hl7TextInfo h where h.labNumber in ?1").setParameter(1, reports).executeUpdate();
                    em.createQuery("delete from Hl7TextMessage h where h.id in ?1").setParameter(1, reports).executeUpdate();
                    for (int report : reports) {
                        em.createNativeQuery("delete from providerLabRoutingLock where lab_no = ?1").setParameter(1, report).executeUpdate();
                    }
                }
                if (!patients.isEmpty()) {
                    em.createQuery("delete from Demographic d where d.demographicNo in ?1").setParameter(1, patients).executeUpdate();
                }
            });
        } finally {
            if (oldFilter == null) CarlosProperties.getInstance().remove("HL7_LAB_MEASUREMENT_FILTER");
            else CarlosProperties.getInstance().setProperty("HL7_LAB_MEASUREMENT_FILTER", oldFilter);
            ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", previousLogs);
            for (var entry : saved.entrySet()) entry.getKey().set(null, entry.getValue());
        }
    }

    /**
     * A generic result message. The trigger event is not {@code R01}: the generic handler reads the
     * flat segment list HAPI builds for a structure it does not model.
     *
     * @param observations {@code code=value:status} for each OBX
     */
    private String body(String... observations) {
        String time = "20260310080000";
        StringBuilder body = new StringBuilder("MSH|^~\\&|SYNTHETIC|LAB|CARLOS|TEST|" + time + "||ORU^Z01|SYNTHETIC|P|2.3\r\n"
                + "PID||9999999999|9999999999||FAKE-UNLINK^Workflow||19800102|F\r\n"
                + "ORC|RE||" + accession + "\r\n"
                + "OBR|1||" + accession + "|CHEM^Synthetic panel||" + time + "|" + time + "\r\n");
        for (int i = 0; i < observations.length; i++) {
            String[] code = observations[i].split("=", 2);
            String[] value = code[1].split(":", 2);
            body.append("OBX|").append(i + 1).append("|NM|").append(code[0]).append("^Synthetic result ").append(code[0])
                    .append("||").append(value[0]).append("|mmol/L|3-8||||").append(value[1]).append("|||").append(time).append("\r\n");
        }
        return body.toString();
    }

    /** Stores, files and routes a report to a patient in the order {@code MessageUploader} does. */
    private int ingest(int patient, String... observations) {
        return routeReport(patient, true, observations);
    }

    private int routeReport(int patient, boolean fileReadings, String... observations) {
        return routeMessage(patient, fileReadings, TYPE, body(observations));
    }

    private int dynacarePart(int patient, String control, String code, String value, String flag) {
        String body = "MSH|^~\\&|GDML|QALAB|CARLOS|TEST|20260310080000||ORU^R01|" + control + "|P|2.3\r"
                + "PID||9999999999|" + accession + "||FAKE^SYNTHETIC||19800102|F\r"
                + "OBR|1|PLACER|" + accession + "|CHEM^Synthetic panel||20260310080000|20260310080000\r"
                + "OBX|1|NM|" + code + "||" + value + "|mmol/L|3-8|" + flag + "|||F|||20260310080000\r";
        return routeMessage(patient, true, "GDML", body);
    }

    private int routeMessage(int patient, boolean fileReadings, String type, String text) {
        return tx.execute(transaction -> {
            Hl7TextMessage message = new Hl7TextMessage();
            message.setType(type);
            message.setServiceName("Synthetic lab");
            message.setBase64EncodedeMessage(Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8)));
            messages.persist(message);
            int report = message.getId();
            reports.add(report);
            MessageHandler handler = Factory.getHandler(type, text);
            assertThat(handler).isInstanceOf(TYPE.equals(type) ? DefaultGenericHandler.class : GDMLHandler.class);
            var info = new Hl7TextInfo();
            info.setLabNumber(report);
            info.setAccessionNumber(TYPE.equals(type) ? accession : handler.getAccessionNum());
            info.setHealthNumber(handler.getHealthNum());
            info.setFirstName(handler.getFirstName());
            info.setLastName(handler.getLastName());
            info.setObrDate("2026-03-10 08:00:00");
            info.setReportStatus("F");
            info.setSendingFacility(handler.getPatientLocation());
            info.setFinalResultCount(handler.getOBXFinalResultCount());
            infos.persist(info);
            if (fileReadings) Hl7textResultsData.populateMeasurementsTable(Integer.toString(report), Integer.toString(patient));
            routings.persist(new PatientLabRouting(report, "HL7", patient));
            return report;
        });
    }

    private List<String> filed(int patient) {
        return tx.execute(status -> measurements.findByDemographicNo(patient).stream().map(Measurement::getDataField).sorted().toList());
    }

    private List<Integer> filedIds(int patient) {
        return tx.execute(status -> measurements.findByDemographicNo(patient).stream().map(Measurement::getId).sorted().toList());
    }

    private List<MeasurementsDeleted> archived(int patient) {
        return tx.execute(status -> em.createQuery("select d from MeasurementsDeleted d where d.demographicNo=?1", MeasurementsDeleted.class)
                .setParameter(1, patient).getResultList());
    }

    private String revision(int report) {
        return review.hl7Revision(report);
    }

    private List<Integer> routedTo(int report) {
        return tx.execute(status -> routings.findByLabNoAndLabType(report, "HL7").stream().map(PatientLabRouting::getDemographicNo).toList());
    }

    private List<OscarLog> audit(String action) {
        return tx.execute(status -> em.createQuery("select l from OscarLog l where l.action=?1 and l.content in ?2", OscarLog.class)
                .setParameter(1, action).setParameter(2, List.of(LogConst.CON_HL7_LAB, LogConst.CON_MEASUREMENT, "labPatientRouting")).getResultList()
                .stream().filter(row -> row.getProviderNo() != null && row.getProviderNo().equals("880011")).toList());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldKeepOnlyTheOtherPart_whenEitherPartOfASplitDynacareReportIsUnlinked(boolean removeFirst) {
        int glucose = dynacarePart(wrongPatient, "FIRST", "QAGLU^Glucose", "12", "H");
        int sodium = dynacarePart(wrongPatient, "NEXT", "QASOD^Sodium", "145", "N");
        dynacarePart(rightPatient, "OTHER", "QAGLU^Glucose", "5", "N");
        var unrelatedIds = filedIds(rightPatient);
        var combinedIds = filedIds(wrongPatient);
        assertThat(filed(wrongPatient)).containsExactly("12", "145");
        assertThat(infos.findLabId(sodium).getResultStatus()).isEqualTo("A");
        int removed = removeFirst ? glucose : sodium;
        int retained = removeFirst ? sodium : glucose;

        var result = unlink.unlinkReport(actor, removed, "incorrect match", "192.0.2.10", revision(removed));

        assertThat(result.archivedMeasurements()).isEqualTo(2);
        assertThat(routedTo(removed)).containsExactly(PatientLabRoutingDao.UNMATCHED);
        assertThat(routedTo(retained)).containsExactly(wrongPatient);
        assertThat(filed(wrongPatient)).containsExactly(removeFirst ? "145" : "12");
        assertThat(infos.findLabId(glucose).getResultStatus()).isEqualTo("A");
        assertThat(infos.findLabId(sodium).getResultStatus()).isNull();
        assertThat(archived(wrongPatient)).extracting(MeasurementsDeleted::getOriginalId).containsAll(combinedIds);
        assertThat(audit(LogConst.ARCHIVE)).extracting(OscarLog::getContentId)
                .containsExactlyInAnyOrderElementsOf(combinedIds.stream().map(String::valueOf).toList());
        assertThat(filedIds(rightPatient)).isEqualTo(unrelatedIds);
        assertThat(filed(rightPatient)).containsExactly("5");

        // A repeat unlink must leave the retained part and its provenance alone.
        var retainedIds = filedIds(wrongPatient);
        assertThat(unlink.unlinkReport(actor, removed, "retry", "192.0.2.10", revision(removed)).archivedMeasurements()).isZero();
        assertThat(filedIds(wrongPatient)).isEqualTo(retainedIds);
    }

    @Test
    void shouldRebuildAllRemainingParts_whenTheMiddleDynacareReportIsUnlinked() {
        int first = dynacarePart(wrongPatient, "FIRST", "QAGLU^Glucose", "5", "N");
        int middle = dynacarePart(wrongPatient, "MIDDLE", "QAK^Potassium", "7", "H");
        int last = dynacarePart(wrongPatient, "LAST", "QASOD^Sodium", "145", "N");
        assertThat(filed(wrongPatient)).containsExactly("145", "5", "7");
        assertThat(infos.findLabId(last).getResultStatus()).isEqualTo("A");

        unlink.unlinkReport(actor, middle, "incorrect match", "192.0.2.10", revision(middle));

        assertThat(filed(wrongPatient)).containsExactly("145", "5");
        assertThat(infos.findLabId(first).getResultStatus()).isNull();
        assertThat(infos.findLabId(middle).getResultStatus()).isEqualTo("A");
        assertThat(infos.findLabId(last).getResultStatus()).isNull();
        matching.matchSelectedPatientLab(Integer.toString(middle), "HL7", rightPatient, revision(middle), actor);
        assertThat(filed(rightPatient)).containsExactly("7");
        assertThat(filed(wrongPatient)).containsExactly("145", "5");
    }

    @Test
    void shouldRequireFreshReviewWhenFilingAddsReadingsWithoutUpdatingThePatientRoute() {
        int report = routeReport(wrongPatient, false, "7010=5.1:F");
        String opened = review.review(report, "HL7", actor).selected().revision();
        assertThat(revision(report)).isEqualTo(opened);
        tx.executeWithoutResult(status -> Hl7textResultsData.populateMeasurementsTable(
                Integer.toString(report), Integer.toString(wrongPatient)));
        assertThat(filed(wrongPatient)).containsExactly("5.1");

        assertThatThrownBy(() -> unlink.unlinkReport(actor, report, "incorrect match", "192.0.2.10", opened))
                .isInstanceOf(LabAssignmentReviewService.Changed.class);
        assertThatThrownBy(() -> matching.matchSelectedPatientLab(Integer.toString(report),
                "HL7", rightPatient, opened, actor)).isInstanceOf(LabAssignmentReviewService.Changed.class);
        assertThat(routedTo(report)).containsExactly(wrongPatient);
        assertThat(filed(wrongPatient)).containsExactly("5.1");
        assertThat(filed(rightPatient)).isEmpty();
        assertThat(archived(wrongPatient)).isEmpty();
        assertThat(audit(LogConst.UNLINK)).isEmpty();
        assertThat(audit("match patient")).isEmpty();

        String reopened = review.review(report, "HL7", actor).selected().revision();
        assertThat(reopened).isNotEqualTo(opened).isEqualTo(revision(report));
        assertThat(unlink.unlinkReport(actor, report, "incorrect match", "192.0.2.10", reopened)
                .archivedMeasurements()).isEqualTo(1);
    }

    @Test
    @DisplayName("should archive the report's readings and clear its routing when it is unlinked")
    void shouldArchiveReadingsAndClearRouting_whenReportIsUnlinked() {
        int report = ingest(wrongPatient, "7010=5.1:F", "7020=6.2:F");
        List<Integer> readings = filedIds(wrongPatient);
        assertThat(filed(wrongPatient)).containsExactly("5.1", "6.2");

        LabPatientUnlinkService.Result result = unlink.unlinkReport(actor, report, "incorrect match", "192.0.2.10", revision(report));

        assertThat(result).isEqualTo(new LabPatientUnlinkService.Result(true, wrongPatient, 2));
        assertThat(filed(wrongPatient)).isEmpty();
        assertThat(archived(wrongPatient)).extracting(MeasurementsDeleted::getOriginalId)
                .containsExactlyInAnyOrderElementsOf(readings);
        assertThat(archived(wrongPatient)).extracting(MeasurementsDeleted::getDataField).containsExactlyInAnyOrder("5.1", "6.2");
        assertThat(routedTo(report)).containsExactly(PatientLabRoutingDao.UNMATCHED);
        assertThat(audit(LogConst.UNLINK)).singleElement().satisfies(row -> {
            assertThat(row.getContentId()).isEqualTo(Integer.toString(report));
            assertThat(row.getDemographicId()).isEqualTo(wrongPatient);
            assertThat(row.getData()).isEqualTo("incorrect match");
        });
        assertThat(audit(LogConst.ARCHIVE)).hasSize(2).allSatisfy(row -> {
            assertThat(row.getContent()).isEqualTo(LogConst.CON_MEASUREMENT);
            assertThat(row.getDemographicId()).isEqualTo(wrongPatient);
            assertThat(row.getData()).isEqualTo("lab " + report + " unlinked");
            assertThat(row.getIp()).isEqualTo("192.0.2.10");
        }).extracting(OscarLog::getContentId)
                .containsExactlyInAnyOrderElementsOf(readings.stream().map(String::valueOf).toList());
    }

    @Test
    @DisplayName("should file the readings for the right patient when the unlinked report is matched again")
    void shouldFileReadingsForRightPatient_whenUnlinkedReportIsMatchedAgain() {
        int report = ingest(wrongPatient, "7010=5.1:F", "7020=6.2:F");
        unlink.unlinkReport(actor, report, "incorrect match", "192.0.2.10", revision(report));

        Boolean matched = tx.execute(status -> CommonLabResultData.updatePatientLabRouting(
                Integer.toString(report), Integer.toString(rightPatient), "HL7"));

        assertThat(matched).isTrue();
        assertThat(filed(rightPatient)).containsExactly("5.1", "6.2");
        assertThat(filed(wrongPatient)).isEmpty();
        assertThat(archived(wrongPatient)).hasSize(2);
        assertThat(routedTo(report)).containsExactly(rightPatient);
    }

    @Test
    @DisplayName("should leave the readings and the routing unchanged when an archive audit row cannot be written")
    void shouldLeaveChartUnchanged_whenArchiveAuditCannotBeWritten() {
        int report = ingest(wrongPatient, "7010=5.1:F", "7020=6.2:F");
        String requestedRevision = revision(report);
        failArchiveAudit();

        assertThatThrownBy(() -> unlink.unlinkReport(actor, report, "incorrect match", "192.0.2.10", requestedRevision))
                .isInstanceOf(PersistenceException.class)
                .hasMessage("synthetic audit failure");

        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", logs);
        assertThat(filed(wrongPatient)).containsExactly("5.1", "6.2");
        assertThat(archived(wrongPatient)).isEmpty();
        assertThat(routedTo(report)).containsExactly(wrongPatient);
        assertThat(audit(LogConst.UNLINK)).isEmpty();
    }

    @Test
    void shouldLeaveTheCombinedReadingsIntact_whenTheDetachedPartCannotBeRead() {
        int glucose = dynacarePart(wrongPatient, "FIRST", "QAGLU^Glucose", "12", "H");
        int sodium = dynacarePart(wrongPatient, "NEXT", "QASOD^Sodium", "145", "N");
        var before = filedIds(wrongPatient);
        String requestedRevision = revision(sodium);

        try (var factory = mockStatic(Factory.class)) {
            factory.when(() -> Factory.getHandler(Integer.toString(sodium))).thenReturn(null);
            assertThatThrownBy(() -> unlink.unlinkReport(actor, sodium, "incorrect match", "192.0.2.10", requestedRevision))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Cannot read the unlinked Dynacare report");
        }

        assertThat(filedIds(wrongPatient)).isEqualTo(before);
        assertThat(routedTo(glucose)).containsExactly(wrongPatient);
        assertThat(routedTo(sodium)).containsExactly(wrongPatient);
        assertThat(infos.findLabId(sodium).getResultStatus()).isEqualTo("A");
        assertThat(audit(LogConst.UNLINK)).isEmpty();
    }

    @Test
    void shouldRollBackTheRebuiltChartAndInboxFlag_whenTheSplitReportAuditFails() {
        int glucose = dynacarePart(wrongPatient, "FIRST", "QAGLU^Glucose", "12", "H");
        int sodium = dynacarePart(wrongPatient, "NEXT", "QASOD^Sodium", "145", "N");
        var before = filedIds(wrongPatient);
        int archivedBefore = archived(wrongPatient).size();
        String requestedRevision = revision(glucose);
        failArchiveAudit();

        assertThatThrownBy(() -> unlink.unlinkReport(actor, glucose, "incorrect match", "192.0.2.10", requestedRevision))
                .isInstanceOf(PersistenceException.class)
                .hasMessage("synthetic audit failure");

        assertThat(filedIds(wrongPatient)).isEqualTo(before);
        assertThat(archived(wrongPatient)).hasSize(archivedBefore);
        assertThat(routedTo(glucose)).containsExactly(wrongPatient);
        assertThat(infos.findLabId(sodium).getResultStatus()).isEqualTo("A");
        assertThat(audit(LogConst.UNLINK)).isEmpty();
    }

    private void failArchiveAudit() {
        OscarLogDao failing = mock(OscarLogDao.class);
        doAnswer(call -> {
            OscarLog event = call.getArgument(0);
            if (LogConst.ARCHIVE.equals(event.getAction())) throw new PersistenceException("synthetic audit failure");
            logs.persist(event);
            return null;
        }).when(failing).persist(any());
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", failing);
    }

    @Test
    void shouldFileTheCurrentResultWhenTheInitialFormShowsBothUnassignedSourceVersions() {
        int first = ingest(wrongPatient, "7010=5.1:F");
        int current = ingest(wrongPatient, "7010=7.3:C");
        unlink.unlinkReport(actor, first, "initial review", "192.0.2.10", revision(first));
        unlink.unlinkReport(actor, current, "initial review", "192.0.2.10", revision(current));
        var opened = review.review(first, "HL7", actor);
        assertThat(opened.alsoMatch()).containsExactly(current);
        matching.matchSelectedPatientLab(Integer.toString(first), "HL7", rightPatient, opened.matchRevision(), actor);
        assertThat(routedTo(first)).containsExactly(rightPatient);
        assertThat(routedTo(current)).containsExactly(rightPatient);
        assertThat(filed(rightPatient)).containsExactly("7.3");
        assertThat(filed(wrongPatient)).isEmpty();
    }

    @Test
    void shouldCompleteAPendingCorrectionOnTheSameChartWhenAnOlderMatchIsReconfirmed() {
        int original = ingest(rightPatient, "7010=5.1:F", "7020=9.5:F");
        int correction = routeReport(rightPatient, false, "7010=5.1:F", "7020=12.7:C");
        String correctionRevision = revision(correction);
        var correctionRoutedAt = routings.findByLabNoAndLabType(correction, "HL7").getFirst().getDateModified();
        assertThat(filed(rightPatient)).containsExactly("5.1", "9.5");

        var form = review.review(original, "HL7", actor);
        matching.matchSelectedPatientLab(Integer.toString(original), "HL7", rightPatient, form.matchRevision(), actor);

        assertThat(filed(rightPatient)).containsExactly("12.7", "5.1");
        assertThat(archived(rightPatient)).hasSize(2);
        assertThat(routings.findByLabNoAndLabType(correction, "HL7").getFirst().getDateModified()).isEqualTo(correctionRoutedAt);
        assertThat(revision(correction)).isNotEqualTo(correctionRevision);
    }

    @Test
    void shouldLeaveAnotherPatientsReportOutOfARecycledAccessionCorrection() {
        int selected = ingest(wrongPatient, "7010=5.1:F");
        int unrelated = ingest(rightPatient, "7010=8.8:F");
        tx.executeWithoutResult(status -> {
            var info = infos.findByLabId(unrelated).getFirst();
            info.setHealthNumber("1000000001");
            infos.merge(info);
        });
        var opened = review.review(selected, "HL7", actor);
        assertThat(opened.related()).isEmpty();
        int thirdChart = tx.execute(status -> patient("Third"));
        matching.matchSelectedPatientLab(Integer.toString(selected), "HL7", thirdChart, opened.matchRevision(), actor);
        assertThat(routedTo(selected)).containsExactly(thirdChart);
        assertThat(routedTo(unrelated)).containsExactly(rightPatient);
        assertThat(filed(rightPatient)).containsExactly("8.8");
        assertThat(filed(thirdChart)).containsExactly("5.1");
    }

    @Test
    void shouldKeepTheReportAndReadingsOnTheSourceWhenTheSelectedDestinationWasMerged() {
        int selected = ingest(wrongPatient, "7010=5.1:F");
        String selectedReport = Integer.toString(selected);
        String opened = review.review(selected, "HL7", actor).selected().revision();
        int mergeId = tx.execute(status -> {
            var merge = new DemographicMerged();
            merge.setDemographicNo(rightPatient);
            merge.setMergedTo(wrongPatient);
            merge.setLastUpdateUser(actor.getLoggedInProviderNo());
            merge.setLastUpdateDate(new Date());
            em.persist(merge);
            return merge.getId();
        });
        try {
            assertThatThrownBy(() -> matching.matchSelectedPatientLab(selectedReport, "HL7",
                    rightPatient, opened, actor)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("The selected patient chart is no longer available");
            assertThat(routedTo(selected)).containsExactly(wrongPatient);
            assertThat(filed(wrongPatient)).containsExactly("5.1");
            assertThat(filed(rightPatient)).isEmpty();
            assertThat(audit("match patient")).isEmpty();

            tx.executeWithoutResult(status -> {
                em.find(DemographicMerged.class, mergeId).setDeleted(1);
                em.find(Demographic.class, rightPatient).setPatientStatus(Demographic.PatientStatus.DE.name());
            });
            matching.matchSelectedPatientLab(Integer.toString(selected), "HL7", rightPatient, opened, actor);
            assertThat(routedTo(selected)).containsExactly(rightPatient);
            assertThat(filed(rightPatient)).containsExactly("5.1");
        } finally {
            tx.executeWithoutResult(status -> em.remove(em.find(DemographicMerged.class, mergeId)));
        }
    }

    @Test
    void shouldLeaveRelatedReportsForReviewAndRefuseAStaleSecondCorrection() {
        int earlier = ingest(wrongPatient, "7010=5.1:F");
        int selected = ingest(wrongPatient, "7010=7.3:C");
        var opened = review.review(selected, "HL7", actor);
        var colleague = new LoggedInInfo();
        var secondProvider = new Provider();
        secondProvider.setProviderNo("880012");
        colleague.setLoggedInProvider(secondProvider);
        var secondSession = review.review(selected, "HL7", colleague);
        assertThat(opened.related()).extracting(LabAssignmentReviewService.Report::number).containsExactly(earlier);
        assertThat(opened.related().getFirst().charts()).containsExactly(wrongPatient);
        assertThat(opened.selected().readings()).hasSize(1);
        matching.matchSelectedPatientLab(Integer.toString(selected), "HL7", rightPatient, opened.selected().revision(), actor);

        assertThatThrownBy(() -> matching.matchSelectedPatientLab(Integer.toString(selected), "HL7", wrongPatient,
                secondSession.selected().revision(), colleague)).isInstanceOf(LabAssignmentReviewService.Changed.class);
        assertThatThrownBy(() -> unlink.unlinkReport(colleague, selected, "stale unlink", "192.0.2.10",
                secondSession.selected().revision())).isInstanceOf(LabAssignmentReviewService.Changed.class);
        assertThat(routedTo(selected)).containsExactly(rightPatient);
        assertThat(routedTo(earlier)).containsExactly(wrongPatient);
        assertThat(filed(rightPatient)).containsExactly("7.3");
        assertThat(filed(wrongPatient)).isEmpty();
        assertThat(audit("match patient")).singleElement().satisfies(row -> {
            assertThat(row.getContentId()).isEqualTo("HL7:" + selected);
            assertThat(row.getDemographicId()).isEqualTo(rightPatient);
        });
    }

    @Test
    @DisplayName("should keep the current version's readings when an older version of the report is unlinked")
    void shouldKeepCurrentVersionReadings_whenOlderVersionIsUnlinked() {
        int original = ingest(wrongPatient, "7010=5.1:F", "7020=9.5:F");
        int correction = ingest(wrongPatient, "7010=5.1:F", "7020=12.7:C");
        assertThat(filed(wrongPatient)).containsExactly("12.7", "5.1");

        LabPatientUnlinkService.Result result = unlink.unlinkReport(actor, original, "older version", "192.0.2.10", revision(original));

        // Unlink stays a single-report operation: the original's values were already superseded.
        assertThat(result).isEqualTo(new LabPatientUnlinkService.Result(true, wrongPatient, 0));
        assertThat(filed(wrongPatient)).containsExactly("12.7", "5.1");
        assertThat(routedTo(original)).containsExactly(PatientLabRoutingDao.UNMATCHED);
        assertThat(routedTo(correction)).containsExactly(wrongPatient);
    }
}
