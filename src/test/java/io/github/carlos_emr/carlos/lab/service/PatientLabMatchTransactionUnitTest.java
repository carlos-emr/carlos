/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultResponseDocDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDocsDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.all.upload.ProviderLabRouting;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.Collections;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Uses the service's Spring transaction manager and H2 commits, with injected write failures. */
@Tag("unit")
class PatientLabMatchTransactionUnitTest extends CarlosUnitTestBase {
    private JdbcTemplate jdbc;
    private CarlosDataSource dataSource;
    private DataSourceTransactionManager transactions;
    private Runnable queueFiling = () -> {};
    private MrpRoutingService service;
    private MockedStatic<CommonLabResultData> matching;
    private MockedConstruction<CommonLabResultData> versions;
    private MockedConstruction<ProviderLabRouting> routers;
    private ProviderLabRoutingDao routes;
    private io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao messages;
    private boolean failPatient;
    private boolean failSecondRoute;

    @org.junit.jupiter.api.BeforeAll
    static void warmUpPool() throws java.sql.SQLException {
        var warmup = new CarlosDataSource();
        warmup.setDriverClassName("org.h2.Driver");
        warmup.setUrl("jdbc:h2:mem:patient-mrp-warmup-" + java.util.UUID.randomUUID());
        try (var ignored = warmup.getConnection()) {
            // Warm H2 driver and Hikari pool initialization once outside the 1s per-test deadline.
        } finally {
            warmup.close();
        }
    }

    @BeforeEach
    void setUp() {
        dataSource = new CarlosDataSource();
        dataSource.setDriverClassName("org.h2.Driver");
        dataSource.setUrl("jdbc:h2:mem:patient-mrp-" + java.util.UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
        dataSource.setMaxTotal(1);
        dataSource.setMaxWait(java.time.Duration.ofSeconds(1));
        transactions = new DataSourceTransactionManager(dataSource);
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("create table changes(kind varchar(20), report int)");
        var patientRoutes = createAndRegisterMock(PatientLabRoutingDao.class);
        messages = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class);
        when(messages.find(anyInt())).thenReturn(new io.github.carlos_emr.carlos.commn.model.Hl7TextMessage());
        createAndRegisterMock(QueueDocumentLinkDao.class);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        routes = createAndRegisterMock(ProviderLabRoutingDao.class);
        var demographics = mock(DemographicDao.class);
        var patient = new Demographic();
        patient.setProviderNo("101");
        when(demographics.getDemographicById(42)).thenReturn(patient);
        var providers = mock(ProviderDao.class);
        var provider = new Provider();
        provider.setStatus("1");
        when(providers.getProvider("101")).thenReturn(provider);
        var rules = mock(ProviderLinkingRulesService.class);
        when(rules.isEnabled()).thenReturn(true);
        var measurements = mock(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class);
        var review = new LabAssignmentReviewService(
                patientRoutes,
                measurements,
                security,
                mock(io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7PidDao.class),
                mock(io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7LinkDao.class),
                messages,
                mock(io.github.carlos_emr.carlos.commn.dao.MdsMSHDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.LabPatientPhysicianInfoDao.class),
                mock(io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7MessageDao.class));
        service = new MrpRoutingService(rules, demographics, providers, mock(HrmProviderRoutingService.class),
                transactions, routes, patientRoutes,
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao.class),
                measurements, messages, mock(Hl7TextInfoDao.class),
                review, mock(io.github.carlos_emr.carlos.lab.ca.all.LabMeasurementFilingService.class));
        versions = mockConstruction(CommonLabResultData.class, (mock, context) ->
                when(mock.getMatchingLabsForMutation("555", "HL7")).thenReturn("556,555,556"));
        matching = mockStatic(CommonLabResultData.class);
        matching.when(() -> CommonLabResultData.updatePatientLabRouting(java.util.List.of(556, 555), "42", "HL7")).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            var order = inOrder(routes);
            order.verify(routes).lockRoutingReport(555);
            order.verify(routes).lockRoutingReport(556);
            jdbc.update("insert into changes values('patient',555)");
            queueFiling.run();
            return !failPatient;
        });
        routers = mockConstruction(ProviderLabRouting.class, (mock, context) -> {
            when(mock.reconcileMrpRouting(anyInt(), eq("HL7"), eq(42), eq("101"))).thenAnswer(call -> {
                int report = call.getArgument(0);
                jdbc.update("insert into changes values('provider',?)", report);
                if (failSecondRoute && report == 556) throw new IllegalStateException("injected second-version failure");
                logActionMock.verifyNoInteractions();
                return true;
            });
        });
    }

    @AfterEach
    void tearDown() throws java.sql.SQLException {
        if (routers != null) routers.close();
        if (matching != null) matching.close();
        if (versions != null) versions.close();
        if (dataSource != null) {
            try {
                // Let Hikari close the last connection and dispose of the in-memory database.
                // SHUTDOWN invalidates a borrowed connection and races eviction against pool shutdown.
                if (jdbc != null) jdbc.execute("SET DB_CLOSE_DELAY 0");
            } finally {
                dataSource.close();
            }
        }
    }

    @Test
    void shouldRollbackPatientWrite_whenMatchReportsFailure() {
        failPatient = true;
        assertThatThrownBy(() -> service.matchPatientLab("555", "HL7", 42, "actor"))
                .isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("select count(*) from changes", Integer.class)).isZero();
        assertThat(routers.constructed()).isEmpty();
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRollbackPatientAndEveryVersion_whenLaterRoutingFails() {
        failSecondRoute = true;
        assertThatThrownBy(() -> service.matchPatientLab("555", "HL7", 42, "actor"))
                .isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("select count(*) from changes", Integer.class)).isZero();
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldReleaseTheManualMatchConnectionBeforeFiling() {
        createAndRegisterMock(ConsultDocsDao.class);
        createAndRegisterMock(ConsultResponseDocDao.class);
        createAndRegisterMock(EFormDocsDao.class);
        var infos = createAndRegisterMock(Hl7TextInfoDao.class);
        var report = new Hl7TextInfo();
        report.setLabNumber(555);
        report.setAccessionNumber("ACC-555");
        report.setObrDate("2026-03-10 08:00:00");
        when(infos.findByLabIdViaMagic(555)).thenReturn(Collections.singletonList(new Object[]{report, report}));
        var locks = mock(io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoChainLockDao.class);
        when(locks.lockByAccession(report.getAccessionNumber())).thenReturn(Collections.singletonList(report));
        when(locks.lockByLabNumber(555)).thenReturn(report);
        var patients = mock(PatientLabRoutingDao.class);
        when(patients.findByLabNoAndLabTypeForUpdate(555, "HL7"))
                .thenReturn(java.util.List.of(new io.github.carlos_emr.carlos.commn.model.PatientLabRouting(555, "HL7", 42)));
        var queue = mock(io.github.carlos_emr.carlos.commn.dao.LabMeasurementFilingQueueDao.class);
        when(queue.complete(555, 42)).thenAnswer(call -> {
            assertThat(jdbc.queryForObject("select count(*) from changes", Integer.class)).isEqualTo(3);
            jdbc.update("insert into changes values('filing',555)");
            return true;
        });
        var filing = new io.github.carlos_emr.carlos.lab.ca.all.LabMeasurementFilingService(transactions, locks,
                routes, patients, mock(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDao.class), queue);
        var result = new io.github.carlos_emr.carlos.lab.ca.all.LabMeasurementFilingDto(
                "555", 42, false, report.getAccessionNumber(), null, java.util.List.of());
        queueFiling = () -> filing.fileAfterCommit(result);
        service.matchPatientLab("555", "HL7", 42, "actor");

        verify(locks).lockByAccession(report.getAccessionNumber());
        verify(infos).findByLabIdViaMagic(555);
        verify(queue).enqueue(555, 42);
        verify(queue).complete(555, 42);
        assertThat(jdbc.queryForObject("select count(*) from changes where kind='filing'", Integer.class)).isEqualTo(1);
    }

    @Test
    void shouldCommitPatientAndEveryVersion_whenRoutingSucceeds() {
        service.matchPatientLab("555", "HL7", 42, "actor");
        assertThat(jdbc.queryForObject("select count(*) from changes", Integer.class)).isEqualTo(3);
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog("actor", "route to MRP",
                "providerLinkingRules", "HL7:555", null, "42", "mrp=101"));
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog("actor", "route to MRP",
                "providerLinkingRules", "HL7:556", null, "42", "mrp=101"));
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"DOC", "HRM", "hl7", "unknown"})
    void shouldRejectUnsupportedSource_beforePatientWrite(String source) {
        assertThatThrownBy(() -> service.matchPatientLab("555", source, 42, "actor"))
                .isInstanceOf(IllegalArgumentException.class);
        matching.verifyNoInteractions();
        verifyNoInteractions(routes);
    }

    @Test
    void shouldRejectUnknownReport_beforePatientWrite() {
        when(messages.find(555)).thenReturn(null);
        assertThatThrownBy(() -> service.matchPatientLab("555", "HL7", 42, "actor"))
                .isInstanceOf(IllegalArgumentException.class);
        matching.verifyNoInteractions();
        verifyNoInteractions(routes);
    }

    @Test
    void shouldFailWithoutChanges_whenSourceVersionLookupFails() {
        versions.close();
        versions = mockConstruction(CommonLabResultData.class, (mock, context) ->
                when(mock.getMatchingLabsForMutation("555", "HL7"))
                        .thenThrow(new IllegalStateException("source lookup failed")));
        assertThatThrownBy(() -> service.matchPatientLab("555", "HL7", 42, "actor"))
                .isInstanceOf(IllegalStateException.class);
        matching.verifyNoInteractions();
        verifyNoInteractions(routes);
    }

}
