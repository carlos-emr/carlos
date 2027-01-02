/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityAuditDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdUaoAuthorityDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityAudit;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdUaoAuthority;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoAssignmentService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoAuditService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuthorizationDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartLaunchContextDao;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * The page on which an administrator assigns organisations (UAO) to clinicians, on the real tables:
 * what the audit keeps of each change (OntarioMD SSO06.03 asks who changed whose assignment, what
 * changed, and what it was before), and which assignments are refused. The transaction of the change
 * is committed or rolled back, so the test runs outside one. FAKE data only.
 */
@Tag("integration")
@Tag("oneid")
@Tag("security")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("Assigning an organisation to a clinician, and the record kept of it")
class OneIdAdminUaoIntegrationTest extends CarlosTestBase {

    private static final String DEPLOYMENT = "synthetic-uao-deployment";
    private static final String CLINICIAN = "900201";
    private static final String CLINICIAN_WITH_TWO_LOGINS = "900202";
    private static final String ORGANISATION = "2.16.840.1.113883.3.239.9:100000000001";

    @Autowired private ProviderDao providerDao;
    @Autowired private SecurityDao securityDao;
    @Autowired private OneIdUaoAuthorityDao uaoDao;
    @Autowired private OneIdSecurityAuditDao auditDao;
    @Autowired private OneIdBrowserGrantDao grantDao;
    @Autowired private OneIdTokenCleanupQueueDao cleanupDao;
    @Autowired private PlatformTransactionManager transactionManager;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private OneIdSecurityAuditService auditService;
    private Security administrator;
    private Security clinician;

    @BeforeEach
    void createFakeUsers() {
        auditService = transactional(new OneIdSecurityAuditService(auditDao, Clock.systemUTC()));
        administrator = inTransaction(() -> persistUser("900200", "fakeuaoadmin"));
        clinician = inTransaction(() -> persistUser(CLINICIAN, "fakeuaoclinician"));
        inTransaction(() -> {
            persistUser(CLINICIAN_WITH_TWO_LOGINS, "fakeuaofirst");
            return persistLogin(CLINICIAN_WITH_TWO_LOGINS, "fakeuaosecond");
        });
    }

    @AfterEach
    void removeEverythingAgain() {
        inTransaction(() -> {
            entityManager.createQuery("DELETE FROM OneIdUaoAuthority u").executeUpdate();
            entityManager.createQuery("DELETE FROM OneIdSecurityAudit a WHERE a.deploymentId = :deployment")
                    .setParameter("deployment", OneIdExactBytes.toUtf8Bytes(DEPLOYMENT)).executeUpdate();
            entityManager.createQuery("DELETE FROM Security s WHERE s.userName LIKE 'fakeuao%'").executeUpdate();
            return entityManager.createQuery("DELETE FROM Provider p WHERE p.providerNo LIKE '9002__'").executeUpdate();
        });
    }

    @Test
    @DisplayName("should record who changed whose assignment, the organisation, and the state before and after")
    void shouldRecordTheWholeChange_forSaveAndRenameAndDeactivate() throws Exception {
        post("save", CLINICIAN, ORGANISATION, "FAKE Clinic", false);
        post("save", CLINICIAN, ORGANISATION, "FAKE Family Clinic", true);
        post("deactivate", CLINICIAN, ORGANISATION, null, false);

        assertThat(auditRows()).allSatisfy(row -> {
            assertThat(row.getEventType()).isEqualTo("ONEID_UAO_UPDATED");
            assertThat(row.getOutcome()).isEqualTo("SUCCESS");
            assertThat(row.getActorSecurityNo()).isEqualTo(administrator.getSecurityNo());
            assertThat(row.getSecurityNo()).isEqualTo(clinician.getSecurityNo());
        });
        String who = "provider=" + CLINICIAN + ";org=" + ORGANISATION;
        assertThat(auditRows()).extracting(OneIdSecurityAudit::getReasonCode, OneIdSecurityAudit::getDetailSummary)
                .containsExactly(
                        tuple("save", who
                                + ";before=(none);after=(active=true,default=false,name=\"FAKE Clinic\")"),
                        tuple("save", who
                                + ";before=(active=true,default=false,name=\"FAKE Clinic\")"
                                + ";after=(active=true,default=true,name=\"FAKE Family Clinic\")"),
                        tuple("deactivate", who
                                + ";before=(active=true,default=true,name=\"FAKE Family Clinic\")"
                                + ";after=(active=false,default=true,name=\"FAKE Family Clinic\")"));
    }

    @Test
    @DisplayName("should name the clinician by provider number only when two logins belong to them")
    void shouldLeaveTheAccountEmpty_whenTheClinicianHasTwoLogins() throws Exception {
        post("save", CLINICIAN_WITH_TWO_LOGINS, ORGANISATION, "FAKE Clinic", false);

        assertThat(auditRows()).singleElement().satisfies(row -> {
            assertThat(row.getSecurityNo()).isNull();
            assertThat(row.getActorSecurityNo()).isEqualTo(administrator.getSecurityNo());
            assertThat(row.getDetailSummary()).startsWith("provider=" + CLINICIAN_WITH_TWO_LOGINS + ";");
        });
    }

    @Test
    @DisplayName("should keep both states readable in the record when the names are as long as they may be")
    void shouldKeepBothStates_whenTheNamesAreVeryLong() throws Exception {
        String longOrganisation = "1".repeat(128);
        post("save", CLINICIAN, longOrganisation, "FAKE old " + "a".repeat(246), false);
        post("save", CLINICIAN, longOrganisation, "FAKE new " + "b".repeat(246), false);
        post("deactivate", CLINICIAN, longOrganisation, null, false);

        assertThat(auditRows().get(1).getDetailSummary()).hasSizeLessThanOrEqualTo(512)
                .startsWith("provider=" + CLINICIAN + ";org=" + longOrganisation
                        + ";before=(active=true,default=false,name=\"FAKE old a")
                .contains("...\");after=(active=true,default=false,name=\"FAKE new b")
                .endsWith("...\")");
        assertThat(auditRows().get(2).getDetailSummary()).contains(";after=(active=false,");
    }

    @Test
    @DisplayName("should leave the assignment as it was when the record of the change cannot be written")
    void shouldLeaveTheAssignmentUnchanged_whenTheRecordCannotBeWritten() throws Exception {
        post("save", CLINICIAN, ORGANISATION, "FAKE Clinic", false);
        OneIdSecurityAuditDao failing = mock(OneIdSecurityAuditDao.class);
        doThrow(new IllegalStateException("synthetic audit failure")).when(failing).persist(any());
        auditService = new OneIdSecurityAuditService(failing, Clock.systemUTC());

        int renamed = answer(uaoDao, "save", CLINICIAN, ORGANISATION, "FAKE Other", true,
                page -> page.response.getStatus());
        int added = answer(uaoDao, "save", CLINICIAN, "100000000009", "FAKE New", false,
                page -> page.response.getStatus());
        assertThat(List.of(renamed, added)).containsOnly(500);
        verify(failing, times(2)).persist(any());

        assertThat(assignments()).singleElement().satisfies(row -> {
            assertThat(row.getFriendlyName()).isEqualTo("FAKE Clinic");
            assertThat(row.isDefaultAuthority()).isFalse();
        });
    }

    @Test
    @DisplayName("should take the record back when the change it describes is rolled back")
    void shouldTakeTheRecordBack_whenTheChangeIsRolledBack() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            auditService.recordInTransaction(DEPLOYMENT, "ONEID_UAO_UPDATED", "SUCCESS", "save", null,
                    administrator.getSecurityNo(), null, null, null, "synthetic");
            status.setRollbackOnly();
        });

        assertThat(auditRows()).isEmpty();
    }

    @ParameterizedTest(name = "provider number {0} is refused")
    @ValueSource(strings = {"900299", CLINICIAN + "1", " " + CLINICIAN + "9 "})
    @DisplayName("should refuse a number that is no provider's, and one with a digit too many")
    void shouldRefuseTheAssignment_whenNoProviderHasTheNumber(String typed) throws Exception {
        assertThat(post("save", typed, ORGANISATION, "FAKE Clinic", false))
                .isEqualTo("oneid.admin.uao.error.providerUnknown");

        assertThat(assignments()).isEmpty();
        assertThat(auditRows()).isEmpty();
    }

    @Test
    @DisplayName("should refuse an organisation identifier or name that its column would cut short")
    void shouldRefuseTheAssignment_whenAValueIsLongerThanItsColumn() throws Exception {
        // 65 two-byte letters: 65 characters, but 130 bytes in the byte-exact column.
        for (String identifier : List.of("1".repeat(129), "\u00e9".repeat(65))) {
            assertThat(post("save", CLINICIAN, identifier, "FAKE Clinic", false))
                    .isEqualTo("oneid.admin.uao.error.uaoUpiTooLong");
        }
        assertThat(post("save", CLINICIAN, ORGANISATION, "F".repeat(256), false))
                .isEqualTo("oneid.admin.uao.error.friendlyNameTooLong");

        assertThat(assignments()).isEmpty();
        assertThat(auditRows()).isEmpty();
    }

    @Test
    @DisplayName("should say that there is nothing to deactivate when the clinician has no such assignment")
    void shouldSayThereIsNothingToDeactivate_whenTheAssignmentDoesNotExist() throws Exception {
        assertThat(post("deactivate", CLINICIAN, ORGANISATION, null, false))
                .isEqualTo("oneid.admin.uao.error.assignmentNotFound");

        assertThat(assignments()).isEmpty();
        assertThat(auditRows()).isEmpty();
    }

    @Test
    @DisplayName("should still let an administrator deactivate an assignment stored for a number that is nobody's")
    void shouldDeactivateTheAssignment_whenItsProviderDoesNotExist() throws Exception {
        inTransaction(() -> {
            OneIdUaoAuthority stray = new OneIdUaoAuthority();
            stray.setProviderNo("900299");
            stray.setUaoUpiExact(OneIdExactBytes.toUtf8Bytes(ORGANISATION));
            stray.setFriendlyName("FAKE Clinic");
            stray.setUpdatedAt(Instant.now());
            uaoDao.persist(stray);
            return stray;
        });

        assertThat(post("deactivate", "900299", ORGANISATION, null, false)).isNull();

        assertThat(assignments()).singleElement().satisfies(row -> assertThat(row.isActive()).isFalse());
    }

    @Test
    @DisplayName("should keep the name that a colleague stores while the assignment is being deactivated")
    void shouldKeepTheNewName_whenAColleagueRenamesDuringTheDeactivation() throws Exception {
        post("save", CLINICIAN, ORGANISATION, "FAKE Clinic", false);
        OneIdUaoAuthorityDao afterTheColleague = mock(OneIdUaoAuthorityDao.class, delegatesTo(uaoDao));
        doAnswer(call -> {
            // The colleague is ready before this change gets hold of the row.
            TransactionTemplate colleague = new TransactionTemplate(transactionManager);
            colleague.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            colleague.executeWithoutResult(_ -> rename("FAKE Family Clinic"));
            return uaoDao.findForUpdate(call.getArgument(0), call.getArgument(1));
        }).when(afterTheColleague).findForUpdate(any(), any());

        assertThat(post(afterTheColleague, "deactivate", CLINICIAN, ORGANISATION, null, false)).isNull();

        assertThat(assignments()).singleElement().satisfies(row -> {
            assertThat(row.isActive()).isFalse();
            assertThat(row.getFriendlyName()).isEqualTo("FAKE Family Clinic");
        });
        assertThat(auditRows().getLast().getDetailSummary())
                .contains(";before=(active=true,default=false,name=\"FAKE Family Clinic\")");
    }

    private void rename(String name) {
        entityManager.createQuery("UPDATE OneIdUaoAuthority u SET u.friendlyName = :name")
                .setParameter("name", name).executeUpdate();
    }

    /** Posts the form as the administrator and returns the error key the page shows, if any. */
    private String post(String operation, String providerNo, String organisation, String name, boolean byDefault)
            throws Exception {
        return post(uaoDao, operation, providerNo, organisation, name, byDefault);
    }

    private String post(OneIdUaoAuthorityDao assignments, String operation, String providerNo, String organisation,
            String name, boolean byDefault) throws Exception {
        return answer(assignments, operation, providerNo, organisation, name, byDefault, page -> {
            assertThat(page.response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/oneid/uao.jsp");
            String errorKey = (String) page.shown("oneIdUaoErrorKey");
            assertThat(page.shown("oneIdUaoSuccess")).isEqualTo(errorKey == null ? Boolean.TRUE : null);
            return errorKey;
        });
    }

    private <T> T answer(OneIdUaoAuthorityDao assignments, String operation, String providerNo, String organisation,
            String name, boolean byDefault, Function<OneIdAdminPages, T> wanted) throws Exception {
        OneIdDeploymentTrustRoots roots = mock(OneIdDeploymentTrustRoots.class);
        when(roots.getDeploymentId()).thenReturn(DEPLOYMENT);
        OneIdProfileRuntimeLoader loader = mock(OneIdProfileRuntimeLoader.class);
        when(loader.getTrustRoots()).thenReturn(roots);
        OneIdUaoAssignmentService changes = transactional(new OneIdUaoAssignmentService(assignments, grantDao,
                cleanupDao, new SmartGrantRevocationCollaborator(new SmartFeatureAvailability(() -> "ON"),
                        mock(SmartAuthorizationDao.class), mock(SmartLaunchContextDao.class), Clock.systemUTC()),
                new OneIdUaoAuditService(auditService, securityDao), providerDao, Clock.systemUTC()));
        Map<String, String> form = new HashMap<>(Map.of("providerNo", providerNo, "uaoUpi", organisation,
                "defaultAuthority", String.valueOf(byDefault)));
        Optional.ofNullable(name).ifPresent(given -> form.put("friendlyName", given));
        try (OneIdAdminPages page = new OneIdAdminPages(OneIdAdminUaoController.class,
                _ -> new OneIdAdminUaoController(providerOf(loader), providerOf(uaoDao), providerOf(changes)))) {
            page.signInAs(administrator);
            page.grantOnly("_admin.oneid.config", "w");
            page.post("save".equals(operation) ? "/admin/oneId/uaoSave" : "/admin/oneId/uaoDeactivate", form);
            return wanted.apply(page);
        }
    }

    /** The context has no bean of these services; the proxy gives them the transactions they ask for. */
    @SuppressWarnings("unchecked") // The proxy is a subclass of the class of the service.
    private <T> T transactional(T service) {
        ProxyFactory proxy = new ProxyFactory(service);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactionManager, new AnnotationTransactionAttributeSource()));
        return (T) proxy.getProxy();
    }

    private List<OneIdUaoAuthority> assignments() {
        return inTransaction(() -> uaoDao.findAllOrdered());
    }

    private List<OneIdSecurityAudit> auditRows() {
        return inTransaction(() -> auditDao.findFiltered(
                OneIdExactBytes.toUtf8Bytes(DEPLOYMENT), null, null, null, 0, 50)).stream()
                .sorted(Comparator.comparing(OneIdSecurityAudit::getId)).toList();
    }

    private <T> T inTransaction(Supplier<T> work) {
        return new TransactionTemplate(transactionManager).execute(_ -> work.get());
    }

    private Security persistUser(String providerNo, String userName) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        provider.setLastName("FAKE-" + userName);
        provider.setFirstName("FAKE");
        provider.setProviderType("doctor");
        provider.setSex("");
        provider.setSpecialty("");
        provider.setStatus("1");
        entityManager.persist(provider);
        return persistLogin(providerNo, userName);
    }

    private Security persistLogin(String providerNo, String userName) {
        Security security = new Security();
        security.setUserName(userName);
        security.setPassword("FAKE-not-a-hash");
        security.setProviderNo(providerNo);
        security.setBExpireset(0);
        security.setBLocallockset(0);
        security.setBRemotelockset(0);
        entityManager.persist(security);
        return security;
    }
}
