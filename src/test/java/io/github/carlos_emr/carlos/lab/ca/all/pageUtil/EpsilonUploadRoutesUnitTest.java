/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.FileUploadCheck;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.OscarKey;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.PublicKey;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.all.upload.HandlerClassFactory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.EpsilonHandler;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.temporal.EpsilonEnvelope;
import io.github.carlos_emr.carlos.temporal.TemporalPilotDao;
import io.github.carlos_emr.carlos.temporal.TemporalRehearsal;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.webserv.rest.LabService;
import io.github.carlos_emr.carlos.webserv.rest.to.model.Hl7TextMessageTo1;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.phase.PhaseInterceptorChain;
import org.apache.cxf.transport.http.AbstractHTTPDestination;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.dispatcher.multipart.UploadedFile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Exercises the controller methods through the real saver, checksum transaction, EPSILON
 * parser and router. The principals are synthetic. Persistence and filing are test doubles.
 */
@Tag("unit")
@Tag("lab")
class EpsilonUploadRoutesUnitTest extends CarlosUnitTestBase {
    private static final String PROVIDER = "999998";
    private static final String SERVICE = "SYNTHETIC_LAB";
    private static final String HEADER = "MSH|^~\\&|SYNTHETIC||||20251102120000||ORU^R01|A|P|2.3\r";
    private static final String FIRST = "PID|1||101||Alpha^Test\rOBR|1|||||20251102100000\r"
            + "OBX|1|NM|TEST^Demo||9|mg|||||F|||20251102013000.1000-0400\r";
    private static final String SECOND = "PID|2||102||Beta^Test\rOBR|1|||||20251102110000\r"
            + "OBX|1|NM|TEST^Demo||8|mg|||||F|||20251102013000.2000-0500\r";
    private static final String FILE = HEADER + FIRST + SECOND;
    private static KeyPair sender;
    private static KeyPair receiver;

    enum Route { REST_REQUEST, REST_SESSION, INTERNAL, SIGNED }

    @TempDir Path root;
    private Path documents;
    private final LoggedInInfo principal = new LoggedInInfo();
    private final RecordingTransactionManager transactions = new RecordingTransactionManager();
    private final List<FileUploadCheck> committed = new ArrayList<>();
    private final List<Hl7TextMessage> reports = new ArrayList<>();
    private final TemporalPilotDao evidence = mock(TemporalPilotDao.class);
    private final CarlosProperties settings = mock(CarlosProperties.class);
    private SecurityInfoManager permissions;
    private FileUploadCheckDao uploads;
    private PatientLabRoutingDao patients;
    private MrpRoutingService providers;
    private Object previousMessages;
    private Object previousInfo;

    @BeforeAll
    static void syntheticKeys() throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        sender = generator.generateKeyPair();
        receiver = generator.generateKeyPair();
    }

    @BeforeEach
    void setUp() throws Exception {
        documents = Files.createDirectory(root.resolve("documents"));
        when(settings.getProperty("DOCUMENT_DIR")).thenReturn(documents.toString());
        when(settings.getProperty(anyString(), anyString())).thenAnswer(call -> call.getArgument(1));
        principal.setLoggedInProvider(new Provider(PROVIDER));
        permissions = createAndRegisterMock(SecurityInfoManager.class);
        registerMock(PlatformTransactionManager.class, transactions);
        uploads = createAndRegisterMock(FileUploadCheckDao.class);
        when(uploads.findByMd5Sum(anyString())).thenAnswer(call -> committed.stream()
                .filter(row -> row.getMd5sum().equals(call.getArgument(0))).toList());
        doAnswer(call -> {
            FileUploadCheck row = call.getArgument(0);
            row.setId(transactions.begun);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { committed.add(row); }
            });
            return null;
        }).when(uploads).persist(any());

        setUpRouter();
    }

    private void setUpRouter() throws Exception {
        // Resolve legacy static DAO fields even when the router is initialized by this test.
        createAndRegisterMock(RecycleBinDao.class);
        createAndRegisterMock(MeasurementsExtDao.class);
        createAndRegisterMock(MeasurementDao.class);
        createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(ConsultDocsDao.class);
        createAndRegisterMock(ConsultResponseDocDao.class);
        createAndRegisterMock(EFormDocsDao.class);
        createAndRegisterMock(DemographicMergedDao.class);
        createAndRegisterMock(SecObjPrivilegeDao.class);
        patients = createAndRegisterMock(PatientLabRoutingDao.class);
        Map<Integer, Integer> routedPatients = new HashMap<>();
        doAnswer(call -> {
            PatientLabRouting route = call.getArgument(0);
            routedPatients.put(route.getLabNo(), route.getDemographicNo());
            return null;
        }).when(patients).persist(any());
        providers = createAndRegisterMock(MrpRoutingService.class);
        when(providers.routeUploadedFallbackToMrp(anyString(), eq(PROVIDER))).thenReturn(true);
        var lookup = createAndRegisterMock(LabRoutingLookupDao.class);
        when(lookup.findHl7Patients(eq("Alpha"), eq("Test"), any(), any(), any(), anyBoolean()))
                .thenReturn(List.of(new LabRoutingLookupDao.Patient(101, "201")));
        when(lookup.findHl7Patients(eq("Beta"), eq("Test"), any(), any(), any(), anyBoolean()))
                .thenReturn(List.of(new LabRoutingLookupDao.Patient(102, "202")));
        var messages = createAndRegisterMock(Hl7TextMessageDao.class);
        var infos = createAndRegisterMock(Hl7TextInfoDao.class);
        previousMessages = ReflectionTestUtils.getField(MessageUploader.class, "hl7TextMessageDao");
        previousInfo = ReflectionTestUtils.getField(MessageUploader.class, "hl7TextInfoDao");
        ReflectionTestUtils.setField(MessageUploader.class, "hl7TextMessageDao", messages);
        ReflectionTestUtils.setField(MessageUploader.class, "hl7TextInfoDao", infos);
        doAnswer(call -> {
            Hl7TextMessage message = call.getArgument(0);
            reports.add(message);
            ReflectionTestUtils.setField(message, "id", reports.size());
            return null;
        }).when(messages).persist(any(Hl7TextMessage.class));
        var queue = createAndRegisterMock(LabMeasurementFilingQueueDao.class);
        when(queue.rehearsal(any())).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            return call.<LabMeasurementFilingQueueDao.RehearsalWork<?>>getArgument(0).execute(evidence);
        });
        when(evidence.source(anyInt())).thenAnswer(call -> {
            int id = call.getArgument(0);
            Hl7TextMessage message = reports.get(id - 1);
            return new TemporalPilotDao.Source(id, id, routedPatients.getOrDefault(id, 0), message.getFileUploadCheckId(),
                    Base64.getDecoder().decode(message.getBase64EncodedeMessage()));
        });
    }

    @AfterEach
    void restoreRouter() {
        ReflectionTestUtils.setField(MessageUploader.class, "hl7TextMessageDao", previousMessages);
        ReflectionTestUtils.setField(MessageUploader.class, "hl7TextInfoDao", previousInfo);
    }

    @ParameterizedTest
    @EnumSource(Route.class)
    void shouldRequireLabWriteBeforeSaving(Route route) throws Exception {
        if (route == Route.INTERNAL || route == Route.SIGNED) {
            assertThatThrownBy(() -> submit(route, FILE)).isInstanceOf(SecurityException.class)
                    .hasMessageContaining("_lab");
        } else {
            assertThat(submit(route, FILE)).isEqualTo("403");
        }
        verify(permissions).hasPrivilege(principal, "_lab", "w", isRest(route) ? "" : null);
        verifyNoInteractions(uploads, patients, evidence);
        assertThat(documents).isEmptyDirectory();
        assertThat(transactions.begun).isZero();
    }

    @ParameterizedTest
    @EnumSource(Route.class)
    void shouldRouteBothPatientsOnceAndDiscardDuplicate(Route route) throws Exception {
        allow(route);
        try (var filing = mockStatic(Hl7textResultsData.class)) {
            assertThat(submit(route, FILE)).isEqualTo(route == Route.INTERNAL ? "COMPLETED" : "200");
            assertThat(submit(route, FILE)).isEqualTo(route == Route.INTERNAL ? "EXISTS" : "409");
            filing.verify(() -> Hl7textResultsData.populateMeasurementsTable("1", "101"));
            filing.verify(() -> Hl7textResultsData.populateMeasurementsTable("2", "102"));
            filing.verifyNoMoreInteractions();
        }
        assertThat(transactions.lastIsolationLevel).isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
        assertThat(transactions.rollbacks).isZero();
        assertThat(committed).singleElement().satisfies(row -> {
            assertThat(row.getProviderNo()).isEqualTo(route == Route.SIGNED ? "0" : PROVIDER);
            assertThat(documents.resolve(row.getFilename())).hasBinaryContent(FILE.getBytes(UTF_8));
        });
        try (var files = Files.list(documents)) { assertThat(files.count()).isOne(); }
        var envelope = ArgumentCaptor.forClass(EpsilonEnvelope.class);
        verify(evidence).claim(envelope.capture(), eq(1));
        var file = envelope.getValue();
        assertThat(file.bytes()).isEqualTo(FILE.getBytes(UTF_8));
        assertThat(file.fragments()).hasSize(2);
        assertThat(reports).hasSize(2);
        var routes = ArgumentCaptor.forClass(PatientLabRouting.class);
        verify(patients, times(2)).persist(routes.capture());
        String service = switch (route) {
            case SIGNED -> SERVICE;
            case INTERNAL -> "InsideLabUpload2Action";
            default -> "LabService";
        };
        for (int i = 0; i < 2; i++) {
            int lab = i + 1;
            var fragment = file.fragments().get(i);
            var report = reports.get(i);
            assertThat(report.getServiceName()).isEqualTo(service);
            assertThat(report.getType()).isEqualTo("EPSILON");
            assertThat(report.getFileUploadCheckId()).isOne();
            assertThat(Base64.getDecoder().decode(report.getBase64EncodedeMessage()))
                    .isEqualTo(fragment.body().getBytes(UTF_8));
            assertThat(fragment.patient()).isEqualTo(lab);
            assertThat(fragment.results().getFirst().clock().raw()).isEqualTo(
                    i == 0 ? "20251102013000.1000-0400" : "20251102013000.2000-0500");
            assertThat(routes.getAllValues().get(i)).extracting(PatientLabRouting::getLabNo,
                    PatientLabRouting::getLabType, PatientLabRouting::getDemographicNo)
                    .containsExactly(lab, "HL7", 101 + i);
            verify(evidence).capture(argThat(src -> src.lab() == lab && src.patient() == 100 + lab),
                    same(file), same(fragment));
            verify(providers).routeUploadedFallbackToMrp(Integer.toString(lab), PROVIDER);
        }
    }

    @ParameterizedTest
    @EnumSource(Route.class)
    void shouldRollBackBothPatientsAndAllowRetryWhenSecondCaptureFails(Route route) throws Exception {
        allow(route);
        doNothing().doThrow(new IllegalStateException("synthetic capture failure")).doNothing()
                .when(evidence).capture(any(), any(), any());
        try (var filing = mockStatic(Hl7textResultsData.class)) {
            assertFailure(route, FILE);
            assertThat(reports).hasSize(2);
            filing.verify(() -> Hl7textResultsData.populateMeasurementsTable("1", "101"));
            filing.verifyNoMoreInteractions();
            assertThat(submit(route, FILE)).isEqualTo(route == Route.INTERNAL ? "COMPLETED" : "200");
            filing.verify(() -> Hl7textResultsData.populateMeasurementsTable("3", "101"));
            filing.verify(() -> Hl7textResultsData.populateMeasurementsTable("4", "102"));
        }
        assertThat(transactions.commits).isOne();
        assertThat(committed).extracting(FileUploadCheck::getId).containsExactly(2);
        verify(evidence).claim(any(), eq(2));
    }

    @ParameterizedTest
    @EnumSource(Route.class)
    void shouldRejectTruncatedSecondPatientBeforeRouting(Route route) throws Exception {
        allow(route);
        assertFailure(route, FILE.stripTrailing());
        verifyNoInteractions(evidence, patients, providers);
        assertThat(reports).isEmpty();
    }

    @Test
    void shouldWithholdBothPatientsWhenLastObservationIsRestricted() throws Exception {
        allow(Route.SIGNED);
        assertFailure(Route.SIGNED, HEADER + FIRST + SECOND.replace("F|||", "F||R|"));
        verify(evidence).claim(any(), eq(1));
        verifyNoInteractions(patients, providers);
        assertThat(reports).isEmpty();
    }

    @Test
    void shouldRetainEnvelopeHandlerWhenUploadXmlCannotLoad() {
        try (var mode = mockStatic(TemporalRehearsal.class);
             var xml = mockStatic(XmlUtils.class)) {
            mode.when(TemporalRehearsal::enabled).thenReturn(true);
            xml.when(XmlUtils::createSecureSAXBuilder).thenThrow(new IllegalStateException("missing config"));
            assertThat(HandlerClassFactory.getHandler("EPSILON")).isInstanceOf(EpsilonHandler.class);
        }
    }

    @Test
    void shouldRejectGenericClinicalParserBeforeWritingReports() throws Exception {
        allow(Route.REST_REQUEST);
        Path mapping = Files.writeString(root.resolve("types.xml"), "<message-configuration/>");
        when(settings.getProperty("LAB_TYPES")).thenReturn(mapping.toString());
        assertFailure(Route.REST_REQUEST, FILE);
        verify(evidence).claim(any(), eq(1));
        assertThat(reports).isEmpty();
    }

    private void allow(Route route) {
        when(permissions.hasPrivilege(principal, "_lab", "w", isRest(route) ? "" : null)).thenReturn(true);
    }

    private static boolean isRest(Route route) {
        return route == Route.REST_REQUEST || route == Route.REST_SESSION;
    }

    private void assertFailure(Route route, String body) throws Exception {
        assertThat(submit(route, body)).isEqualTo(route == Route.INTERNAL ? "FAILED" : "500");
        assertThat(transactions.rollbacks).isOne();
        assertThat(transactions.commits).isZero();
        assertThat(committed).isEmpty();
        assertThat(documents).isEmptyDirectory();
    }

    private String submit(Route route, String body) throws Exception {
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        if (route == Route.REST_REQUEST) {
            LoggedInInfo.setLoggedInInfoIntoRequest(request, principal);
        } else {
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), principal);
            request.getSession().setAttribute("user", PROVIDER);
        }
        try (var properties = mockStatic(CarlosProperties.class);
             var mode = mockStatic(TemporalRehearsal.class);
             var servlet = mockStatic(ServletActionContext.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(settings);
            mode.when(TemporalRehearsal::enabled).thenReturn(true);
            var rehearsal = mock(TemporalRehearsal.class);
            mode.when(TemporalRehearsal::configured).thenReturn(rehearsal);
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            byte[] bytes = body.getBytes(UTF_8);
            String name = "synthetic-" + transactions.begun + ".hl7";
            if (isRest(route)) {
                return submitRest(request, route, bytes, name);
            }
            // Use the active validator root even when Surefire changes java.io.tmpdir after JVM startup.
            Path file = Files.createTempFile(Path.of(System.getProperty("java.io.tmpdir")), "epsilon-", ".hl7");
            try {
                var part = mock(UploadedFile.class);
                when(part.getContent()).thenReturn(file.toFile());
                when(part.getOriginalName()).thenReturn(name);
                if (route == Route.INTERNAL) {
                    Files.write(file, bytes);
                    request.setParameter("type", "EPSILON");
                    var action = new InsideLabUpload2Action();
                    action.withUploadedFiles(List.of(part));
                    assertThat(action.execute()).isEqualTo("success");
                    return ((Map<?, ?>) request.getAttribute("filesStatusMap")).get(name).toString();
                }
                return submitSigned(request, response, part, file, bytes);
            } finally {
                Files.deleteIfExists(file);
            }
        }
    }

    private String submitRest(MockHttpServletRequest request, Route route, byte[] bytes, String name) {
        var message = new MessageImpl();
        message.put(AbstractHTTPDestination.HTTP_REQUEST, request);
        try (var chain = mockStatic(PhaseInterceptorChain.class)) {
            chain.when(PhaseInterceptorChain::getCurrentMessage).thenReturn(message);
            var service = new LabService();
            injectDependency(service, "securityInfoManager", permissions);
            var input = new Hl7TextMessageTo1();
            input.setFileName(name);
            input.setType("EPSILON");
            input.setBase64EncodedeMessage(Base64.getEncoder().encodeToString(bytes));
            try (var result = service.uploadHl7Lab(input, request)) {
                if (route == Route.REST_REQUEST) assertThat(request.getSession(false)).isNull();
                if (result.getStatus() == 200) assertThat(result.getEntity()).isSameAs(input);
                return Integer.toString(result.getStatus());
            }
        }
    }

    private String submitSigned(MockHttpServletRequest request, MockHttpServletResponse response,
            UploadedFile part, Path file, byte[] bytes) throws Exception {
        var senderRow = new PublicKey();
        senderRow.setType("EPSILON");
        senderRow.setBase64EncodedPublicKey(Base64.getEncoder().encodeToString(sender.getPublic().getEncoded()));
        when(createAndRegisterMock(PublicKeyDao.class).find(SERVICE)).thenReturn(senderRow);
        var receiverRow = new OscarKey();
        receiverRow.setPrivateKey(Base64.getEncoder().encodeToString(receiver.getPrivate().getEncoded()));
        when(createAndRegisterMock(OscarKeyDao.class).find("oscar")).thenReturn(receiverRow);
        var key = SyntheticLabTransport.newMessageKey();
        Files.write(file, SyntheticLabTransport.encrypt(key, bytes));
        request.setParameter("service", SERVICE);
        request.setParameter("key", SyntheticLabTransport.wrap(receiver, key));
        request.setParameter("signature", SyntheticLabTransport.sign(sender, bytes));
        request.setParameter("use_http_response_code", "true");
        var action = new LabUpload2Action();
        action.withUploadedFiles(List.of(part));
        action.execute();
        if (response.getStatus() != 200) assertThat(request.getAttribute("audit")).isEqualTo("");
        return Integer.toString(response.getStatus());
    }
}
