/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.ereferral;

import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4RestService;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import jakarta.persistence.EntityManagerFactory;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Resource;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.hl7.fhir.r4.model.Task;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A search by status finds a referral under the status an application reads on it, whatever word CARLOS stored.
 * Runs on H2, and on MariaDB when {@code CARLOS_TEST_MARIADB_DAO=true}.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = FhirR4StatusSearchIntegrationTest.Config.class)
@Tag("integration")
@Tag("dao")
@Tag("mariadb-native")
@DisplayName("FHIR R4 search by status over the stored referrals")
class FhirR4StatusSearchIntegrationTest {

    /** Every word CARLOS stores for a referral, and words no version of it knows. */
    private static final List<String> REFERRAL_WORDS = List.of("draft", "active", "on-hold", "revoked", "completed",
            "entered-in-error", "unknown", "rejected", "Active", "", "FAKE-word");

    private static final List<String> TASK_WORDS = Arrays.asList("received", "accepted", "rejected", "in-progress",
            "on-hold", "completed", "cancelled", "failed", "Received", "requested", null, "", "FAKE-word");

    private static final SmartAuthorizationService.SmartPrincipal CLINICIAN =
            new SmartAuthorizationService.SmartPrincipal(
                    "g-status", "fake-app", "999998", 1, null, null, null, "user/*.rs", null, "NATIVE_MFA");

    @Autowired private EReferralRequestDao requestDao;
    @Autowired private PlatformTransactionManager transactions;

    private FhirR4RestService rest;

    @BeforeEach
    void setUp() {
        SmartFeatureAvailability ontario = mock(SmartFeatureAvailability.class);
        when(ontario.isOntarioBillingRegion()).thenReturn(true);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(security.hasPrivilegeReadOnly(any(), any(), any(), any())).thenReturn(true);
        when(security.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        rest = new FhirR4RestService(ReferralTestPolicy.enabled(ontario), ReferralTestPolicy.charts(), null, null, requestDao, null, null,
                security, null);
        rest.setDemographicMergedDao(mock(DemographicMergedDao.class));
        TransactionTemplate transaction = new TransactionTemplate(transactions);
        transaction.executeWithoutResult(status ->
                requestDao.findAll(0, 1000).forEach(row -> requestDao.remove(row.getId())));
        transaction.executeWithoutResult(status -> {
            for (int i = 0; i < REFERRAL_WORDS.size(); i++) {
                save("fake-sr-" + i, REFERRAL_WORDS.get(i), "received", null);
                save("fake-waiting-" + i, REFERRAL_WORDS.get(i), "received", LocalDateTime.of(2026, 12, 1, 8, 0));
            }
            for (int i = 0; i < TASK_WORDS.size(); i++) {
                save("fake-task-" + i, "active", TASK_WORDS.get(i), null);
            }
        });
    }

    @ParameterizedTest(name = "of one patient: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should find every referral under the status it is returned with, and nowhere else")
    void shouldFindAReferral_underItsReturnedStatus(boolean ofOnePatient) {
        Map<String, List<String>> returned = new TreeMap<>();
        for (Resource resource : search("ServiceRequest", ofOnePatient, Map.of())) {
            returned.computeIfAbsent(((ServiceRequest) resource).getStatus().toCode(), code -> new ArrayList<>())
                    .add(resource.getIdElement().getIdPart());
        }
        assertThat(returned.keySet()).contains("draft", "active", "on-hold", "revoked", "completed",
                "entered-in-error", "unknown");
        // A refusal and an application are of the performer: the request stays active and its Task says so.
        assertThat(returned.get("active")).contains("fake-sr-" + REFERRAL_WORDS.indexOf("rejected"))
                .noneMatch(id -> id.startsWith("fake-waiting-"));
        assertThat(returned.get("on-hold")).as("a change of its content waits for a clinician")
                .contains(waiting("active"), waiting("rejected"), waiting(""), waiting("FAKE-word"));
        assertThat(returned.get("completed")).contains(waiting("completed"));

        for (ServiceRequest.ServiceRequestStatus status : ServiceRequest.ServiceRequestStatus.values()) {
            String code = Objects.requireNonNullElse(status.toCode(), "?");
            assertThat(idsWith("ServiceRequest", ofOnePatient, code)).as(code)
                    .containsExactlyElementsOf(returned.getOrDefault(code, List.of()));
        }
        assertThat(idsWith("ServiceRequest", ofOnePatient, "rejected")).isEmpty();
    }

    @ParameterizedTest(name = "of one patient: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should find every Task under the status it is returned with, and nowhere else")
    void shouldFindATask_underItsReturnedStatus(boolean ofOnePatient) {
        Map<String, List<String>> returned = new TreeMap<>();
        for (Resource resource : search("Task", ofOnePatient, Map.of())) {
            returned.computeIfAbsent(((Task) resource).getStatus().toCode(), code -> new ArrayList<>())
                    .add(resource.getIdElement().getIdPart());
        }

        for (Task.TaskStatus status : Task.TaskStatus.values()) {
            String code = Objects.requireNonNullElse(status.toCode(), "?");
            assertThat(idsWith("Task", ofOnePatient, code)).as(code)
                    .containsExactlyElementsOf(returned.getOrDefault(code, List.of()));
        }
    }

    @Test
    @DisplayName("should judge a referral named by its id by the returned status as well")
    void shouldUseTheReturnedStatus_forANamedReferral() {
        String rejected = "fake-sr-" + REFERRAL_WORDS.indexOf("rejected");

        assertThat(ids(search("ServiceRequest", false, Map.of("_id", rejected, "status", "active"))))
                .containsExactly(rejected);
        assertThat(search("ServiceRequest", false, Map.of("_id", rejected, "status", "rejected"))).isEmpty();
        String unreported = "fake-task-" + TASK_WORDS.indexOf(null);
        assertThat(ids(search("Task", false, Map.of("focus", "ServiceRequest/" + unreported, "status", "requested"))))
                .containsExactly("task-" + unreported);
    }

    @Test
    @DisplayName("should judge a referral with a waiting change that is named by its id as on hold")
    void shouldReturnOnHold_forANamedReferralWithAWaitingChange() {
        assertThat(ids(search("ServiceRequest", false, Map.of("_id", waiting("active"), "status", "on-hold"))))
                .containsExactly(waiting("active"));
        assertThat(search("ServiceRequest", false, Map.of("_id", waiting("active"), "status", "active"))).isEmpty();
        assertThat(ids(search("ServiceRequest", false, Map.of("_id", waiting("completed"), "status", "completed"))))
                .containsExactly(waiting("completed"));
    }

    @Test
    @DisplayName("should accept a status together with its code system")
    void shouldReadTheCodeSystem_ofAStatus() {
        List<String> plain = idsWith("ServiceRequest", true, "on-hold");

        assertThat(plain).contains("fake-sr-" + REFERRAL_WORDS.indexOf("on-hold"));
        assertThat(idsWith("ServiceRequest", true, "http://hl7.org/fhir/request-status|on-hold")).isEqualTo(plain);
        assertThat(idsWith("ServiceRequest", true, "http://hl7.org/fhir/task-status|on-hold")).isEmpty();
        assertThat(idsWith("Task", true, "http://hl7.org/fhir/task-status|accepted")).hasSize(1);
    }

    /** The referral that holds this word and a change that waits for a clinician. */
    private static String waiting(String word) {
        return "fake-waiting-" + REFERRAL_WORDS.indexOf(word);
    }

    private List<String> idsWith(String type, boolean ofOnePatient, String status) {
        return ids(search(type, ofOnePatient, Map.of("status", status)));
    }

    private List<Resource> search(String type, boolean ofOnePatient, Map<String, String> criteria) {
        Map<String, String> sent = new HashMap<>(criteria);
        sent.put("_count", "100");
        if (ofOnePatient) {
            sent.put("patient", "7");
        }
        Bundle found = rest.searchResources(CLINICIAN, type, sent, "https://emr.example.test/fhir/r4", "corr");
        assertThat(found.getTotal()).isEqualTo(found.getEntry().size());
        return found.getEntry().stream().map(Bundle.BundleEntryComponent::getResource).toList();
    }

    private static List<String> ids(List<Resource> resources) {
        return resources.stream().map(resource -> resource.getIdElement().getIdPart()).toList();
    }

    private void save(String id, String status, String taskStatus, LocalDateTime correctionReceived) {
        EReferralRequest row = new EReferralRequest();
        row.setFhirServiceRequestId(id);
        row.setDemographicNo(7);
        row.setProviderNo("999998");
        row.setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
        row.setActorRole("RMS_TARGET");
        row.setStatus(status);
        row.setTaskStatus(taskStatus);
        row.setPendingCorrectionAt(correctionReceived);
        row.setRevoked(false);
        row.setCreatedAt(LocalDateTime.of(2026, 12, 1, 9, 0));
        row.setLastUpdateDate(LocalDateTime.of(2026, 12, 1, 9, 0));
        requestDao.persist(row);
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close") IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("fhir_status_search");
        }

        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(IsolatedJpaTestDatabase database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(database.dataSource());
            factory.setManagedTypes(PersistenceManagedTypes.of(EReferralRequest.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean EReferralRequestDao requestDao() {
            return new EReferralRequestDao();
        }
    }
}
