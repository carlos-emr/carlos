/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.launch;

import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.cms.dao.CmsContextSessionDaoImpl;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsEndpoint;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsRealIdentity;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsUserContext;
import io.github.carlos_emr.carlos.integration.cms.model.CmsContextSession;
import io.github.carlos_emr.carlos.integration.cms.service.CmsContextLogPersister;
import io.github.carlos_emr.carlos.integration.cms.service.CmsContextSessionLoader;
import io.github.carlos_emr.carlos.integration.cms.service.CmsContextSessionPersister;
import io.github.carlos_emr.carlos.integration.cms.service.CmsEndpointResolver;
import io.github.carlos_emr.carlos.integration.cms.service.CmsEventComposer;
import io.github.carlos_emr.carlos.integration.cms.service.CmsResponseParser;
import io.github.carlos_emr.carlos.integration.cms.service.CmsUserContextLoader;
import io.github.carlos_emr.carlos.integration.cms.service.ContextManagementService;
import io.github.carlos_emr.carlos.integration.cms.service.ContextServiceHarness;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchRequest;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchResult;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchTarget;
import io.github.carlos_emr.carlos.integration.launch.service.ContextualLaunchService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDaoImpl;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantFixture;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchContext;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayClient;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayRequest;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayResponse;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayResponse.OutcomeCategory;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLaunchContextResolver;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.integration.smart.service.SmartEhrLaunchService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The first launch of a ONE ID connection, over a real database and the services' own transactions.
 * A transaction sees the database as it was at its first read, as on MariaDB, so a launch that runs in
 * one transaction cannot read back the topic it has just stored. Only the provincial gateway, the grant
 * check and the user and chart lookups are replaced.
 *
 * @since 2026-12-25
 */
@Tag("integration")
@Tag("cms")
@DisplayName("Contextual launch: the first launch of a ONE ID connection")
class ContextualLaunchConnectionIntegrationTest {

    private static final int PATIENT = 1001;
    private static final int OTHER_PATIENT = 1002;
    private static final String CREATE_TOPIC = "cms-create-hub-topic";
    private static final String USER_LOGIN = "cms-user-login";
    private static final String PATIENT_OPEN = "cms-patient-open";

    private final List<String> calls = Collections.synchronizedList(new ArrayList<>());
    private final AtomicInteger topics = new AtomicInteger();
    private final AtomicBoolean heldTransaction = new AtomicBoolean();
    private final SmartEhrLaunchService ehrLaunchService = mock(SmartEhrLaunchService.class);
    private final CmsEndpointResolver endpoints = mock(CmsEndpointResolver.class);
    private final CmsUserContextLoader users = mock(CmsUserContextLoader.class);
    private volatile String silent = "";
    private volatile String notSetUp = "";
    private SessionFactory database;
    private JpaTransactionManager transactions;
    private ContextualLaunchService launchService;

    @BeforeEach
    void setUp() {
        database = new Configuration().addAnnotatedClass(EReferralConfig.class)
                .addAnnotatedClass(CmsContextSession.class).addAnnotatedClass(OneIdBrowserGrant.class)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:launch" + UUID.randomUUID()
                        + ";MODE=MySQL;INIT=SET SESSION CHARACTERISTICS AS TRANSACTION ISOLATION LEVEL SNAPSHOT")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .buildSessionFactory();
        transactions = new JpaTransactionManager(database);

        EReferralConfig config = new EReferralConfig();
        config.setEnabled(true);
        config.setContextualLaunchEnabled(true);
        config.setFhirBaseUrl("https://emr.example.test/carlos/fhir/r4");
        config.setOtnhubLaunchUrl("https://otnhub.example.test/econsult/launch");
        config.setAllowedPartnerOrigins("https://otnhub.example.test");
        config.setLastUpdateUser("999998");
        config.setLastUpdateDate(ContextServiceHarness.NOW);
        OneIdBrowserGrant grant = OneIdBrowserGrantFixture.newGrant("ACTIVE", 1, ContextServiceHarness.NOW);
        EReferralConfigDao configDao = dao(new EReferralConfigDao());
        OneIdBrowserGrantDaoImpl grantDao = dao(new OneIdBrowserGrantDaoImpl());
        CmsContextSessionDaoImpl sessionDao = dao(new CmsContextSessionDaoImpl());
        configDao.persist(config);
        grantDao.persist(grant);

        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), eq("r"), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        OneIdRegistrationProfile profile = mock(OneIdRegistrationProfile.class);
        when(profile.getGatewayClientId()).thenReturn("FAKE-gateway-client");
        var verified = new OneIdGrantEnforcementService.VerifiedGatewayGrant(new OneIdProfileConfig(), profile, grant);
        OneIdGrantEnforcementService enforcement = mock(OneIdGrantEnforcementService.class);
        when(enforcement.resolveGatewayGrant(any())).thenReturn(
                new OneIdGrantEnforcementService.GatewayGrantDecision(verified, null));
        OneIdLaunchContext oneIdContext = new OneIdLaunchContext(grant.getId(), "FAKE-UAO-001", "FAKE Clinic",
                OneIdLaunchParameters.EMPTY, ContextServiceHarness.NOW.plusSeconds(600),
                ContextServiceHarness.NOW.plusSeconds(600));
        OneIdLaunchContextResolver contextResolver = mock(OneIdLaunchContextResolver.class);
        when(contextResolver.resolve(verified)).thenReturn(Optional.of(oneIdContext));
        when(endpoints.resolve(eq("hub.url"), any())).thenReturn(CmsEndpoint.of("https://cms.example.test", "/cms/v1"));
        when(users.load(eq("999998"), eq(oneIdContext), any())).thenReturn(ContextServiceHarness.user());
        DemographicDao patients = mock(DemographicDao.class);
        Demographic patient = patient(PATIENT, "9876543210");
        Demographic otherPatient = patient(OTHER_PATIENT, "1234567890");
        when(patients.getDemographicById(PATIENT)).thenReturn(patient);
        when(patients.getDemographicById(OTHER_PATIENT)).thenReturn(otherPatient);
        when(ehrLaunchService.createEhrLaunch(any(), anyInt(), any(), any(), any(), anyString())).thenReturn(
                new SmartEhrLaunchService.IssuedLaunch("FAKE-launch-handle", ContextServiceHarness.NOW.plusSeconds(180),
                        "https://emr.example.test/carlos/fhir/r4"));
        OneAccessGatewayClient gateway = mock(OneAccessGatewayClient.class);
        when(gateway.execute(any(), any())).thenAnswer(call -> receive(call.getArgument(1)));

        ContextManagementService contextService = new ContextManagementService(gateway, new CmsEventComposer(),
                new CmsResponseParser(), proxy(new CmsContextSessionLoader(sessionDao, grantDao)),
                proxy(new CmsContextSessionPersister(sessionDao, grantDao)), mock(CmsContextLogPersister.class),
                ContextServiceHarness.CLOCK);
        launchService = proxy(new ContextualLaunchService(new SmartFeatureAvailability(() -> "ON"), configDao,
                enforcement, contextResolver, contextService, endpoints, users, ehrLaunchService,
                new SmartOriginValidator(), patients, mock(ProviderDao.class), security, null,
                ContextServiceHarness.CLOCK));
        launchService.setDemographicMergedDao(mock(DemographicMergedDao.class));
    }

    @AfterEach
    void tearDown() {
        database.close();
    }

    @Test
    @DisplayName("should send the clinician and the patient on the first launch, with no transaction held")
    void shouldSendUserAndPatient_onFirstLaunch() {
        ContextualLaunchResult result = launch(PATIENT);

        assertThat(calls).containsExactly(CREATE_TOPIC, USER_LOGIN, PATIENT_OPEN);
        assertThat(result.status()).isEqualTo(ContextualLaunchResult.Status.READY);
        assertThat(result.launchUrl()).endsWith("&cms_topic=FAKE-topic-1");
        assertThat(heldTransaction).as("a transaction open during a provincial call").isFalse();
    }

    @Test
    @DisplayName("should create one topic when two first launches start together")
    void shouldCreateOneTopic_whenTwoLaunchesStartTogether() throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        List<ContextualLaunchResult> results = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(2)) {
            var running = executor.invokeAll(List.<Callable<ContextualLaunchResult>>of(
                    () -> launchAfter(start, PATIENT), () -> launchAfter(start, OTHER_PATIENT)));
            for (var launch : running) {
                results.add(launch.get());
            }
        }

        assertThat(calls).filteredOn(CREATE_TOPIC::equals).hasSize(1);
        assertThat(results).extracting(ContextualLaunchResult::cmsHubTopic)
                .containsExactly("FAKE-topic-1", "FAKE-topic-1");
    }

    @Test
    @DisplayName("should not open eConsult when the context service confirms no topic for the clinician")
    void shouldNotLaunch_whenTopicIsNotCreated() {
        expectRefusalWhile(CREATE_TOPIC);
    }

    @Test
    @DisplayName("should not open eConsult when the context service does not confirm the clinician")
    void shouldNotLaunch_whenUserIsNotConfirmed() {
        expectRefusalWhile(USER_LOGIN);
    }

    @ParameterizedTest
    @EnumSource(value = CmsEndpoint.Problem.class, names = {"ADDRESS_INVALID", "ORIGIN_NOT_ALLOWED"})
    @DisplayName("should not open eConsult, and say which setting is wrong, when the service's address may not be used")
    void shouldNameSetting_whenServiceAddressIsRefused(CmsEndpoint.Problem problem) {
        when(endpoints.resolve(eq("hub.url"), any())).thenReturn(CmsEndpoint.unusable(problem));

        expectNotLaunched("CONTEXT_SERVICE_NOT_SET_UP", problem.name());
        assertThat(calls).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {CREATE_TOPIC, USER_LOGIN, PATIENT_OPEN})
    @DisplayName("should not open eConsult, and say that settings are missing, when the gateway may not call the service")
    void shouldNameSetting_whenGatewayIsNotSetUp(String operation) {
        notSetUp = operation;

        expectNotLaunched("CONTEXT_SERVICE_NOT_SET_UP", "GATEWAY_SETTINGS");
    }

    @Test
    @DisplayName("should not open eConsult, and name what the clinician's own record lacks")
    void shouldNameMissingItems_whenUserRecordIsIncomplete() {
        when(users.load(eq("999998"), any(), any())).thenReturn(new CmsUserContext("999998", "FAKE-UAO-001",
                "FAKE Clinic", List.of(" "), "FAKE-Doc",
                CmsRealIdentity.without(CmsRealIdentity.Kind.NOT_REGULATED), null, "en"));

        expectNotLaunched("USER_CONTEXT_INCOMPLETE", "PRACTITIONER_GIVEN_NAME");
        assertThat(calls).containsExactly(CREATE_TOPIC);
    }

    @Test
    @DisplayName("should open eConsult without a topic when the connection names no context service")
    void shouldLaunchWithoutTopic_whenConnectionNamesNoService() {
        when(endpoints.resolve(eq("hub.url"), any())).thenReturn(
                CmsEndpoint.unusable(CmsEndpoint.Problem.ADDRESS_MISSING));

        ContextualLaunchResult result = launch(PATIENT);

        assertThat(result.status()).isEqualTo(ContextualLaunchResult.Status.READY);
        assertThat(result.launchUrl()).doesNotContain("cms_topic");
        assertThat(calls).isEmpty();
    }

    private void expectNotLaunched(String category, String missing) {
        ContextualLaunchResult result = launch(PATIENT);

        assertThat(result.status()).isEqualTo(ContextualLaunchResult.Status.UNAVAILABLE);
        assertThat(result.errorCategory()).isEqualTo(category);
        assertThat(result.missingItems()).containsExactly(missing);
        org.mockito.Mockito.verify(ehrLaunchService, org.mockito.Mockito.never())
                .createEhrLaunch(any(), anyInt(), any(), any(), any(), any());
    }

    private void expectRefusalWhile(String unanswered) {
        silent = unanswered;

        ContextualLaunchResult result = launch(PATIENT);

        assertThat(result.status()).isEqualTo(ContextualLaunchResult.Status.UNAVAILABLE);
        assertThat(result.errorCategory()).isEqualTo("PATIENT_CONTEXT_NOT_CONFIRMED");
        org.mockito.Mockito.verify(ehrLaunchService, org.mockito.Mockito.never())
                .createEhrLaunch(any(), anyInt(), any(), any(), any(), any());

        silent = "";
        assertThat(launch(PATIENT).launchUrl()).as("trying again").contains("cms_topic=FAKE-topic-");
    }

    private ContextualLaunchResult launchAfter(CyclicBarrier start, int demographicNo) throws Exception {
        start.await();
        return launch(demographicNo);
    }

    private ContextualLaunchResult launch(int demographicNo) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/econsult");
        request.getSession(true);
        return launchService.prepareLaunch(request, clinician(), new ContextualLaunchRequest(
                ContextualLaunchTarget.OTNHUB_ECONSULT, demographicNo, null, null, null, "corr-" + demographicNo));
    }

    /** The provincial side: a new topic on each request for one, and an acknowledgement of each event. */
    private OneAccessGatewayResponse receive(OneAccessGatewayRequest sent) throws InterruptedException {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            heldTransaction.set(true);
        }
        String operation = sent.getOperationName();
        calls.add(operation);
        if (operation.equals(notSetUp)) {
            return OneAccessGatewayResponse.builder(OutcomeCategory.PREFLIGHT_DENIED)
                    .preflightReasonCode("UNSUBSCRIBED_GATEWAY_SERVICE").build();
        }
        if (operation.equals(silent)) {
            return OneAccessGatewayResponse.builder(OutcomeCategory.TIMEOUT).supportRef("GW-TO").build();
        }
        if (!CREATE_TOPIC.equals(operation)) {
            return OneAccessGatewayResponse.builder(OutcomeCategory.SUCCESS).httpStatus(204).supportRef("GW-OK").build();
        }
        // Long enough for a second launch to look for the topic before this one is stored.
        Thread.sleep(300);
        return OneAccessGatewayResponse.builder(OutcomeCategory.SUCCESS).httpStatus(200).supportRef("GW-OK")
                .bodyBytes(("{\"success\":true,\"hub.topic\":\"FAKE-topic-" + topics.incrementAndGet() + "\"}")
                        .getBytes(StandardCharsets.UTF_8)).build();
    }

    private <T> T dao(T target) {
        ReflectionTestUtils.setField(target, "entityManager",
                SharedEntityManagerCreator.createSharedEntityManager(database));
        return proxy(target);
    }

    @SuppressWarnings("unchecked")
    private <T> T proxy(T target) {
        ProxyFactory factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (T) factory.getProxy();
    }

    private static LoggedInInfo clinician() {
        Security login = new Security();
        login.setSecurityNo(42);
        login.setProviderNo("999998");
        LoggedInInfo info = new LoggedInInfo();
        info.setLoggedInSecurity(login);
        info.setLoggedInProvider(new Provider("999998"));
        return info;
    }

    private static Demographic patient(int demographicNo, String healthCardNumber) {
        Demographic patient = new Demographic();
        patient.setDemographicNo(demographicNo);
        patient.setHin(healthCardNumber);
        patient.setHcType("ON");
        patient.setFirstName("FAKE-Patient");
        patient.setLastName("FAKE-Record");
        patient.setSex("F");
        patient.setYearOfBirth("1985");
        patient.setMonthOfBirth("04");
        patient.setDateOfBirth("12");
        return patient;
    }
}
