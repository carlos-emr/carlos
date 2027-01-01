/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.oscarLab.ca.all.upload.handlers;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.PendingLabMeasurementFiling;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.lab.FileUploadCheck;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.utils.AuthUtils;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.PATHL7Handler;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RouteReportResults;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;

/** Exercises the real parser, JDBC lookup, JPA message storage and inbox routing for every fixture. */
@Tag("integration")
@Tag("lab")
@Tag("upload")
@Isolated("MessageUploader and HL7 result readers cache Spring beans in static fields")
class PATHHL7HandlerIntegrationTest extends CarlosTestBase {
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager em;
    @Autowired private Hl7TextMessageDao messages;
    @Autowired private Hl7TextInfoDao infos;
    @Autowired private ProviderLabRoutingDao routes;
    private final Map<Field, Object> originalBeans = new LinkedHashMap<>();

    @BeforeEach
    void bindRealUploaderDaos() throws Exception {
        // A unit test may have initialized either legacy class first with mocked Spring beans.
        // Routing reads the report's version chain through Hl7textResultsData (the unlink fence),
        // so a mocked message DAO left there answers for a report this test has just stored.
        for (Class<?> legacyClass : List.of(MessageUploader.class, Hl7textResultsData.class)) {
            for (Field field : legacyClass.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) && !Modifier.isFinal(field.getModifiers())
                        && (field.getName().endsWith("Dao") || field.getName().endsWith("Manager"))) {
                    field.setAccessible(true);
                    originalBeans.put(field, field.get(null));
                    field.set(null, applicationContext.getBean(field.getType()));
                }
            }
        }
        em.createNativeQuery("CREATE TABLE IF NOT EXISTS providerLabRoutingLock (lab_no INT PRIMARY KEY)").executeUpdate();
    }

    @AfterEach
    void restoreUploaderDaos() throws Exception {
        for (var entry : originalBeans.entrySet()) entry.getKey().set(null, entry.getValue());
    }

    @org.junit.jupiter.api.Test
    void shouldRouteOntarioSeparately_andPreserveSourceAndCorrections() throws Exception {
        String body = ExcellerisOntarioUploadUnitTest.fixtureBody();
        int original = routeOntario(body);
        int correction = routeOntario(body.replace("|7.4|", "|8.1|"));
        int retransmission = routeOntario(body);
        int otherPatient = routeOntario(body.replace("9999999998", "9999999997"));
        int otherFacility = routeOntario(body.replace("QAFACILITY", "OTHERFACILITY"));
        em.flush();
        em.clear();
        assertThat(infos.findLabId(original).getDiscipline()).isEqualTo(ExcellerisOntarioUploadUnitTest.DISCIPLINE);
        assertThat(messages.find(original).getType()).isEqualTo("ExcellerisON");
        assertThat(new String(Base64.getDecoder().decode(messages.find(original).getBase64EncodedeMessage()), StandardCharsets.UTF_8))
                .isEqualTo(body);
        assertThat(routes.findAllLabRoutingByIdandType(original, "HL7")).isNotEmpty();
        String[] matching = Hl7textResultsData.getMatchingLabs(String.valueOf(original)).split(",");
        assertThat(matching).containsExactlyInAnyOrder(String.valueOf(original), String.valueOf(correction), String.valueOf(retransmission));
        assertThat(Hl7textResultsData.currentMeasurementVersion(matching)).isEqualTo(String.valueOf(correction));
        assertThat(Hl7textResultsData.getMatchingLabs(String.valueOf(otherPatient))).isEqualTo(String.valueOf(otherPatient));
        assertThat(Hl7textResultsData.getMatchingLabs(String.valueOf(otherFacility))).isEqualTo(String.valueOf(otherFacility));
        // A legacy lab can reuse the same accession, patient and facility during a clinic transition.
        em.createNativeQuery("UPDATE hl7TextMessage SET type='PATHL7' WHERE lab_id=?1").setParameter(1, otherFacility).executeUpdate();
        em.createNativeQuery("UPDATE hl7TextInfo SET sending_facility='QAFACILITY' WHERE lab_no=?1").setParameter(1, otherFacility).executeUpdate();
        em.clear();
        assertThat(Hl7textResultsData.getMatchingLabs(String.valueOf(otherFacility))).isEqualTo(String.valueOf(otherFacility));
        assertThat(infos.findLabelHistory("FIXTURELABACCN", "ExcellerisON", "QAFACILITY", "9999999998"))
                .extracting("labNumber").containsExactlyInAnyOrder(original, correction, retransmission);
        // An Ontario history needs the accession, facility and health number; other feeds never see Ontario rows.
        assertThat(infos.findLabelHistory(" ", "ExcellerisON", "QAFACILITY", "9999999998")).isEmpty();
        assertThat(infos.findLabelHistory("FIXTURELABACCN", "ExcellerisON", " ", "9999999998")).isEmpty();
        assertThat(infos.findLabelHistory("FIXTURELABACCN", "ExcellerisON", "QAFACILITY", null)).isEmpty();
        assertThat(infos.findLabelHistory("FIXTURELABACCN", "PATHL7", null, null)).extracting("labNumber").containsExactly(otherFacility);
        // The GDML and BioTest version lookups share the accession column, so they skip Ontario reports too.
        assertThat(infos.getMatchingLabsByAccessionNo("FIXTURELABACCN")).extracting("lab_no_A").containsExactly(otherFacility);
        assertThat(infos.getMatchingLabs(body)).extracting("lab_no_A").containsOnly(otherFacility);
    }

    private MessageUploader uploader() {
        return new MessageUploader(
                applicationContext.getBean(PatientLabRoutingDao.class),
                routes,
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.RecycleBinDao.class),
                infos,
                messages,
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.managers.DemographicManager.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.lab.service.MrpRoutingService.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.LabRoutingLookupDao.class),
                applicationContext.getBean(org.springframework.transaction.PlatformTransactionManager.class),
                new io.github.carlos_emr.carlos.utility.OscarAuditLogger(
                        applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.OscarLogDao.class)));
    }

    @org.junit.jupiter.api.Test
    void shouldRefuseANewOntarioUploadBeforeStoringIt_whenItIsNotAnOruR01Event() throws Exception {
        String body = ExcellerisOntarioUploadUnitTest.fixtureBody().replace("|ORU^R01|", "|ADT^A01^ORU_R01|");
        long before = em.createQuery("select count(m) from Hl7TextMessage m", Long.class).getSingleResult();
        var result = new RouteReportResults();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> uploader().routeReport(
                        AuthUtils.initLoginContext(), "Ontario QA", "ExcellerisON", body, 983441, result))
                .isInstanceOf(ca.uhn.hl7v2.HL7Exception.class).hasMessageContaining("ORU^R01");
        assertThat(result.segmentId).isZero();
        assertThat(em.createQuery("select count(m) from Hl7TextMessage m", Long.class).getSingleResult()).isEqualTo(before);
    }

    private int routeOntario(String body) throws Exception {
        var result = new RouteReportResults();
        uploader().routeReport(AuthUtils.initLoginContext(), "Ontario QA", "ExcellerisON", body, 983441, result);
        assertThat(result.segmentId).isPositive();
        return result.segmentId;
    }

    static Stream<Arguments> labMessages() throws Exception {
        var fixtures = new ArrayList<Arguments>();
        InputStream resource = PATHHL7HandlerIntegrationTest.class.getResourceAsStream("/excelleris_test_lab_data.zip");
        assertThat(resource).as("required PATHL7 archive").isNotNull();
        try (ZipInputStream zip = new ZipInputStream(resource)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!entry.isDirectory() && entry.getName().endsWith(".txt")) {
                    fixtures.add(Arguments.of(entry.getName(), new String(zip.readAllBytes(), StandardCharsets.UTF_8)));
                }
            }
        }
        assertThat(fixtures).as("all six archived reports must be exercised").hasSize(6);
        return fixtures.stream();
    }

    @org.junit.jupiter.api.Test
    void shouldRejectTheBatch_whenAnEnvelopeMessageIsNotARecognizedReport(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir)
            throws Exception {
        var props = io.github.carlos_emr.CarlosProperties.getInstance();
        String documentDir = props.getProperty("DOCUMENT_DIR");
        props.setProperty("DOCUMENT_DIR", dir.toString());
        try {
            var uploader = new io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.ExcellerisOntarioHandler();
            java.nio.file.Path file = dir.resolve("ontario.xml");
            String report = "<Message><![CDATA[" + ExcellerisOntarioUploadUnitTest.fixtureBody() + "]]></Message>";
            // The success case runs the real parser and storage, not a stand-in for them.
            java.nio.file.Files.writeString(file, "<HL7Messages>" + report + "</HL7Messages>");
            assertThat(uploader.parse(AuthUtils.initLoginContext(), "Ontario QA", file.toString(), 983441, "", uploader(), null, null)).isEqualTo("success");
            assertThat(uploader.getLastLabNo()).isPositive();
            long stored = em.createQuery("select count(m) from Hl7TextMessage m", Long.class).getSingleResult();
            for (String unrecognized : List.of("This is not a laboratory report.", "MSH|^~\\&|QA|QA|||20260312||ADT^A01|1|P|2.3.1")) {
                java.nio.file.Files.writeString(file, "<HL7Messages><Message><![CDATA[" + unrecognized + "]]></Message></HL7Messages>");
                assertThat(uploader.parse(AuthUtils.initLoginContext(), "Ontario QA", file.toString(), 983441, "", uploader(), null, null)).isNull();
                assertThat(uploader.getLastLabNo()).isNull();
                assertThat(uploader.getRejectionReason()).isEqualTo("ExcellerisON message 1 could not be imported.");
                assertThat(em.createQuery("select count(m) from Hl7TextMessage m", Long.class).getSingleResult()).isEqualTo(stored);
            }
            // A recognized report first does not carry an unrecognized one after it; the upload
            // transaction then rolls the whole batch back (SignedLabImportService / LabUploadWs).
            java.nio.file.Files.writeString(file, "<HL7Messages>" + report
                    + "<Message><![CDATA[This is not a laboratory report.]]></Message></HL7Messages>");
            assertThat(uploader.parse(AuthUtils.initLoginContext(), "Ontario QA", file.toString(), 983441, "", uploader(), null, null)).isNull();
            assertThat(uploader.getLastLabNo()).isNull();
            assertThat(uploader.getRejectionReason()).isEqualTo("ExcellerisON message 2 could not be imported.");
        } finally {
            if (documentDir == null) props.remove("DOCUMENT_DIR"); else props.setProperty("DOCUMENT_DIR", documentDir);
        }
    }

    private static String pathMessage(String hin, String accession) {
        return String.join("\r",
                "MSH|^~\\&|PATHL7|TEST|CARLOS|TEST|20260310080000||ORU^R01|" + accession + "|P|2.3",
                "PID||" + hin + "|" + accession + "||FAKE-BATCH^SYNTHETIC||19800102|F",
                "ORC|RE||" + accession + "-01-00",
                "OBR|1||" + accession + "|CHEM^Synthetic panel||20260310080000|20260310080000",
                "OBX|1|NM|QT^Synthetic result||5|mmol/L|3-8|N|||F|||20260310080000", "");
    }

    private int chart(String hin) {
        Demographic patient = new Demographic();
        patient.setFirstName("SYNTHETIC");
        patient.setLastName("FAKE-BATCH");
        patient.setHin(hin);
        patient.setSex("F");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("02");
        patient.setPatientStatus("AC");
        patient.setProviderNo("999998");
        applicationContext.getBean(DemographicDao.class).save(patient);
        return patient.getDemographicNo();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRouteBothPathReportsToTheirOwnCharts_whenTheEnvelopeContainsFormatting(boolean formatted, @TempDir Path dir)
            throws Exception {
        int first = chart("9971871001");
        int second = chart("9971871002");
        hibernateTemplate.flush();
        var props = CarlosProperties.getInstance();
        String savedDirectory = props.getProperty("DOCUMENT_DIR");
        String service = "PATH7181";
        try {
            props.setProperty("DOCUMENT_DIR", dir.toString());
            Path file = dir.resolve("batch.xml");
            String separator = formatted ? "\n  " : "";
            String preamble = formatted ? "<!-- report batch -->\n<?source synthetic?>\n" : "";
            Files.writeString(file, preamble + "<HL7Messages>" + separator
                    + "<Message><![CDATA[" + pathMessage("9971871001", "QAPATHA") + "]]></Message>" + separator
                    + "<Message><![CDATA[" + pathMessage("9971871002", "QAPATHB") + "]]></Message>" + separator + "</HL7Messages>");
            var handler = new io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.PATHL7Handler();
            assertThat(handler.parse(AuthUtils.initLoginContext(), service, file.toString(), 7181, "", uploader(), null, null)).isEqualTo("success");
            assertThat(handler.getRejectionReason()).isNull();
            var routes = em.createQuery("""
                    select h.accessionNumber, p.demographicNo, m.id from Hl7TextMessage m
                    join Hl7TextInfo h on h.labNumber=m.id join PatientLabRouting p on p.labNo=m.id and p.labType='HL7'
                    where m.serviceName=:service order by m.id
                    """, Object[].class).setParameter("service", service).getResultList();
            assertThat(routes).hasSize(2);
            assertThat(routes.getFirst()[0]).isEqualTo("QAPATHA");
            assertThat(routes.getFirst()[1]).isEqualTo(first);
            assertThat(routes.getLast()).containsExactly("QAPATHB", second, handler.getLastLabNo());
        } finally {
            if (savedDirectory == null) props.remove("DOCUMENT_DIR"); else props.setProperty("DOCUMENT_DIR", savedDirectory);
        }
    }

    @org.junit.jupiter.api.Test
    void shouldReleaseChecksumAndRollBackEarlierPathReports_whenARetryableBatchFails(@TempDir Path dir) throws Exception {
        var props = CarlosProperties.getInstance();
        String savedDirectory = props.getProperty("DOCUMENT_DIR");
        try {
            props.setProperty("DOCUMENT_DIR", dir.toString());
            var handler = new io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.PATHL7Handler();
            Path file = dir.resolve("invalid-batch.xml");
            var uploader = uploader();
            for (String empty : List.of("<Wrong/>", "<HL7Messages/>", "unreadable XML")) {
                Files.writeString(file, empty);
                assertThat(handler.parse(AuthUtils.initLoginContext(), "PATH7181fail", file.toString(), 7181, "",
                        uploader, null, null)).isNull();
                assertThat(handler.getRejectionReason()).isEqualTo("Invalid PATHL7 message envelope.");
            }
            String report = "<Message><![CDATA[" + pathMessage("9971871009", "QAPATHFAIL") + "]]></Message>";
            Files.writeString(file, "<HL7Messages>" + report + "<Message/></HL7Messages>");
            var patients = applicationContext.getBean(PatientLabRoutingDao.class);
            var checksums = applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao.class);
            var txManager = applicationContext.getBean(org.springframework.transaction.PlatformTransactionManager.class);
            record RoutedPart(int lab, int chart) {}
            var rejectedParts = new ArrayList<RoutedPart>();
            for (int attempt = 0; attempt < 2; attempt++) {
                var result = FileUploadCheck.storeIfNew("invalid-batch.xml", () -> Files.newInputStream(file), "999998",
                        checksums, txManager,
                        id -> {
                            // The store owns a new transaction. Create the chart there so the uploader can see it.
                            int patient = chart("9971871009");
                            boolean accepted = handler.parse(AuthUtils.initLoginContext(), "PATH7181fail", file.toString(), id, "",
                                    uploader, null, null) != null;
                            int lab = em.createQuery("select h.labNumber from Hl7TextInfo h where h.accessionNumber='QAPATHFAIL'",
                                    Integer.class).getSingleResult();
                            assertThat(patients.findByLabNoAndLabType(lab, "HL7")).singleElement()
                                    .satisfies(row -> assertThat(row.getDemographicNo()).isEqualTo(patient));
                            assertThat(routes.findAllLabRoutingByIdandType(lab, "HL7")).isNotEmpty();
                            assertThat(em.find(PendingLabMeasurementFiling.class, lab)).isNotNull();
                            rejectedParts.add(new RoutedPart(lab, patient));
                            return accepted;
                        });
                assertThat(result).isEqualTo(FileUploadCheck.StoreOutcome.REJECTED);
                assertThat(handler.getRejectionReason()).isEqualTo("PATHL7 message 2 could not be imported.");
                assertThat(handler.getLastLabNo()).isNull();
                assertThat(em.createQuery("select m from Hl7TextMessage m where m.serviceName='PATH7181fail'").getResultList()).isEmpty();
                RoutedPart part = rejectedParts.get(attempt);
                assertThat(infos.findLabId(part.lab())).isNull();
                assertThat(patients.findByLabNoAndLabType(part.lab(), "HL7")).isEmpty();
                assertThat(routes.findAllLabRoutingByIdandType(part.lab(), "HL7")).isEmpty();
                assertThat(em.find(PendingLabMeasurementFiling.class, part.lab())).isNull();
                assertThat(em.createQuery("select m.id from Measurement m where m.demographicId=?1", Integer.class)
                        .setParameter(1, part.chart()).getResultList()).isEmpty();
            }
        } finally {
            if (savedDirectory == null) props.remove("DOCUMENT_DIR"); else props.setProperty("DOCUMENT_DIR", savedDirectory);
        }
    }

    @ParameterizedTest(name = "should persist and route PATHL7 report {0}")
    @MethodSource("labMessages")
    void shouldPersistAndRoutePathl7LabMessage_whenArchiveContainsReport(String fixture, String body) throws Exception {
        PATHL7Handler parser = new PATHL7Handler();
        parser.init(body);
        RouteReportResults result = new RouteReportResults();
        uploader().routeReport(AuthUtils.initLoginContext(), "PATHHL7HandlerTest", "PATHL7", body, 983440, result);
        em.flush();
        em.clear();

        assertThat(result.segmentId).as(fixture).isPositive();
        var stored = messages.find(result.segmentId);
        assertThat(stored).isNotNull();
        assertThat(stored.getType()).isEqualTo("PATHL7");
        assertThat(new String(Base64.getDecoder().decode(stored.getBase64EncodedeMessage()), StandardCharsets.UTF_8))
                .isEqualTo(body);
        var info = infos.findLabId(result.segmentId);
        assertThat(info).isNotNull();
        assertThat(info.getAccessionNumber()).isEqualTo(parser.getAccessionNum());
        assertThat(info.getLabel()).as("complete panel label, including the fixture exceeding 255 characters")
                .isEqualTo(parser.getLabel().trim());
        assertThat(routes.findAllLabRoutingByIdandType(result.segmentId, "HL7"))
                .as("uploaded result must reach an inbox").isNotEmpty();
    }
}
