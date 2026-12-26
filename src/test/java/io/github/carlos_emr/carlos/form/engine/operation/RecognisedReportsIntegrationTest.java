/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.operation;

import static io.github.carlos_emr.carlos.form.engine.operation.OperationFixture.told;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.lab.ca.all.FiledMeasurementDto;
import io.github.carlos_emr.carlos.lab.ca.all.LabMeasurementFilingDto;
import io.github.carlos_emr.carlos.lab.ca.all.LabMeasurementFilingService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.MeasurementManagerImpl;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** What a form offers after CARLOS itself has filed two reports, of which the second one takes the result back. */
@DisplayName("COR-199: a result that a second report takes back")
@Tag("integration")
class RecognisedReportsIntegrationTest extends CarlosTestBase {
    private static final String TYPE = "FAKELDL";

    private final OperationFixture fixture = new OperationFixture();
    @Autowired
    private LabMeasurementFilingService filing;
    @Autowired
    private MeasurementDao measurements;
    @Autowired
    private MeasurementsExtDao details;
    @Autowired
    @Qualifier("transactionAwareDataSource")
    private DataSource source;
    @Autowired
    private PlatformTransactionManager transactions;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entities;

    /** A migration adds this table, so the schema that Hibernate generates does not have it. */
    @BeforeEach
    void addLockTable() {
        var setup = new TransactionTemplate(transactions);
        setup.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        setup.executeWithoutResult(_ -> entities.createNativeQuery("CREATE TABLE IF NOT EXISTS providerLabRoutingLock (lab_no INT PRIMARY KEY)").executeUpdate());
    }

    /** @param sent when the laboratory sent the report */
    private void file(String sent, String accession, String status) {
        var message = new Hl7TextMessage();
        message.setType("FAKE");
        message.setServiceName("FAKE");
        message.setBase64EncodedeMessage(Base64.getEncoder().encodeToString(("MSH|^~\\&|FAKE|LAB|||" + sent + "||ORU^R01").getBytes(StandardCharsets.UTF_8)));
        entities.persist(message);
        entities.flush();
        int number = message.getId();
        var report = new Hl7TextInfo();
        report.setLabNumber(number);
        report.setAccessionNumber(accession);
        report.setFirstName("FAKE");
        report.setLastName("FAKE");
        report.setObrDate("2026-02-03 08:00:00");
        report.setReportStatus("F");
        report.setFinalResultCount(1);
        hibernateTemplate.save(report);
        var routing = new PatientLabRouting();
        routing.setLabNo(number);
        routing.setLabType(PatientLabRoutingDao.HL7);
        routing.setDemographicNo(OperationFixture.PATIENT);
        entities.persist(routing);
        hibernateTemplate.flush();
        entities.flush();

        var result = new Measurement();
        result.setType(TYPE);
        result.setDemographicId(OperationFixture.PATIENT);
        result.setProviderNo("0");
        result.setDataField("4.1");
        result.setMeasuringInstruction("");
        result.setComments("");
        result.setAppointmentNo(0);
        result.setDateObserved(Row.stored(LocalDate.of(2026, 2, 3)));
        var filed = new LabMeasurementFilingDto(Integer.toString(number), OperationFixture.PATIENT, false, accession, null,
                List.of(new FiledMeasurementDto(result, Map.of("lab_no", Integer.toString(number), "olis_status", status))));
        // As the public entrance does it, but inside the transaction of the test, which is rolled back.
        assertThat(ReflectionTestUtils.<Object>invokeMethod(filing, "file", filed)).hasToString("FILED");
        entities.flush();
        hibernateTemplate.flush();
    }

    private OperationResult read(boolean isList) throws Exception {
        entities.clear();
        var laboratory = new ReportedLabResults(source);
        var manager = new MeasurementManagerImpl();
        ReflectionTestUtils.setField(manager, "securityInfoManager", fixture.security);
        ReflectionTestUtils.setField(manager, "measurementDao", measurements);
        ReflectionTestUtils.setField(manager, "measurementsExtDao", details);
        var operation = isList ? new MeasurementHistoryOperation(fixture.security, manager, details, laboratory) : new MeasurementLatestOperation(fixture.security, manager, details, laboratory);
        try (var audit = mockStatic(LogAction.class)) {
            return operation.execute(fixture.reading(), Map.of("types", List.of(TYPE), "instructions", List.of("")));
        }
    }

    @Test
    void shouldOnlyHaveTheWithdrawnResult_whenTheReportsAreVersionsOfOne() throws Exception {
        file("20260204093000", "FAKE-ACC-1", "F");
        assertThat(read(false).rows()).singleElement().satisfies(row -> assertThat(row).containsEntry("value", "4.1"));
        file("20260205093000", "FAKE-ACC-1", "W");

        assertThat(read(true).rows()).singleElement().satisfies(row -> assertThat(row).doesNotContainKey("value").containsEntry("status", "withdrawn"));
        assertThat(told(read(false))).isEqualTo("FAKELDL from 2026-02-03: This result is not offered, because the laboratory marked it as \"wrong\".");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"20260205093000|the laboratory later marked it as \"wrong\".", "20260205|another report marks it as \"wrong\", and it is not clear which one counts."})
    void shouldHoldBackTheFirstResult_whenTheReportsAreNotRecognisedAsVersions(String sent, String told) throws Exception {
        file("20260204093000", "FAKE-ACC-2", "F");
        file(sent, "FAKE-ACC-3", "W");

        assertThat(read(true).rows()).hasSize(2).noneMatch(row -> row.containsKey("value"));
        assertThat(read(false)).satisfies(newest -> {
            assertThat(newest.rows()).singleElement().satisfies(row -> assertThat(row).doesNotContainKey("value").containsEntry("status", "final"));
            assertThat(told(newest)).isEqualTo("FAKELDL 4.1 from 2026-02-03: This result is not offered, because " + told);
        });
    }
}
