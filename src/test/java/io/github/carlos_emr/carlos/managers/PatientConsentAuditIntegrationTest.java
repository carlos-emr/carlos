/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.managers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.ConsentDao;
import io.github.carlos_emr.carlos.commn.dao.ConsentDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.ConsentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ConsentTypeDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDaoImpl;
import io.github.carlos_emr.carlos.commn.model.Consent;
import io.github.carlos_emr.carlos.commn.model.ConsentType;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManagerFactory;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/** A changed consent leaves an audit row under the patient that says what changed, or the change is not saved. */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = PatientConsentAuditIntegrationTest.Config.class)
@Tag("integration")
@Tag("consent")
@DisplayName("Audit trail of patient consents")
class PatientConsentAuditIntegrationTest extends CarlosUnitTestBase {
    /** Audit rows cannot be removed, so each case has a patient of its own. */
    private static final AtomicInteger NEXT_PATIENT = new AtomicInteger(550300);
    private static final String CHANGE = "PatientConsentManager.changeConsent";

    @Autowired private PatientConsentManager consents;
    @Autowired private ConsentDao consentDao;
    @Autowired private ConsentTypeDao consentTypeDao;
    @Autowired private OscarLogDao auditLog;
    private int patient;
    private LoggedInInfo user;
    private ConsentType email;

    @BeforeEach
    void useTheRealAuditLogger() {
        // The unit base silences audits; these cases need the real logger and a physical row.
        logActionMock.close();
        logActionMock = null;
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", auditLog);
        patient = NEXT_PATIENT.incrementAndGet();
        user = new LoggedInInfo();
        user.setLoggedInProvider(new Provider("999998"));
        email = new ConsentType();
        email.setType("electronic_communication_consent");
        email.setName("FAKE Email Consent");
        email.setActive(true);
        consentTypeDao.persist(email);
    }

    @AfterEach
    void restoreAuditDependency() {
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", null);
    }

    private List<OscarLog> changes() {
        return auditLog.findByDemographicId(patient).stream().filter(row -> CHANGE.equals(row.getAction()))
                .sorted(Comparator.comparing(OscarLog::getId)).toList();
    }

    @Test
    void shouldFileTheOldAndNewChoiceUnderThePatient_forEachChange() {
        consents.addEditConsentRecord(user, patient, email.getId(), true, false);
        Integer consentId = consentDao.findByDemographic(patient).getFirst().getId();
        consents.addEditConsentRecord(user, patient, email.getId(), true, true);
        // Every save of the Master Record posts the choice that is shown; it is not a change.
        consents.addEditConsentRecord(user, patient, email.getId(), true, true);
        consents.setConsent(user, patient, email.getId(), true);
        consents.setConsent(user, patient, email.getId(), false);
        consents.deleteConsent(user, patient, email.getId());

        assertThat(changes()).extracting(OscarLog::getData).satisfiesExactly(
                row -> assertThat(row).endsWith("Choice: none->opt-in"),
                row -> assertThat(row).endsWith("Choice: opt-in->opt-out"),
                row -> assertThat(row).endsWith("Choice: opt-out->opt-in"),
                row -> assertThat(row).endsWith("Choice: opt-in->opt-out"),
                row -> assertThat(row).endsWith("Choice: opt-out->cleared"));
        assertThat(changes()).allSatisfy(row -> {
            assertThat(row.getProviderNo()).isEqualTo("999998");
            assertThat(row.getContent()).isEqualTo("consent");
            assertThat(row.getContentId()).isEqualTo(consentId.toString());
            assertThat(row.getData()).contains("ConsentTypeId: " + email.getId(), "Consent: FAKE Email Consent");
        });
    }

    @Test
    void shouldKeepTheStoredChoice_whenTheAuditRowCannotBeWritten() {
        consents.addEditConsentRecord(user, patient, email.getId(), true, false);
        OscarLogDao failing = mock(OscarLogDao.class);
        var failure = new DataIntegrityViolationException("FAKE audit failure");
        doThrow(failure).when(failing).persist(ArgumentMatchers.<OscarLog>argThat(row -> CHANGE.equals(row.getAction())));
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", failing);

        assertThatThrownBy(() -> consents.addEditConsentRecord(user, patient, email.getId(), true, true)).isSameAs(failure);
        assertThatThrownBy(() -> consents.addConsent(user, patient, email.getId(), true, true)).isSameAs(failure);
        assertThatThrownBy(() -> consents.setConsent(user, patient, email.getId(), false)).isSameAs(failure);
        Consent stored = consentDao.findByDemographic(patient).getFirst();
        assertThatThrownBy(() -> consents.optoutConsent(user, stored)).isSameAs(failure);
        assertThatThrownBy(() -> consents.optoutConsent(user, stored.getId())).isSameAs(failure);
        assertThatThrownBy(() -> consents.optoutConsent(user, patient, email.getId())).isSameAs(failure);
        assertThatThrownBy(() -> consents.deleteConsent(user, patient, email.getId())).isSameAs(failure);

        assertThat(consentDao.findByDemographic(patient)).singleElement()
                .extracting(Consent::isOptout, Consent::isDeleted).containsExactly(false, false);
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    @Import({ConsentDaoImpl.class, ConsentTypeDaoImpl.class, OscarLogDaoImpl.class, PatientConsentManagerImpl.class})
    static class Config {
        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("consent_audit");
        }

        @Bean
        DataSource dataSource(IsolatedJpaTestDatabase database) {
            return database.dataSource();
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource,
                IsolatedJpaTestDatabase database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setManagedTypes(PersistenceManagedTypes.of(
                    Consent.class.getName(), ConsentType.class.getName(), OscarLog.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        SecurityInfoManager securityInfoManager() {
            SecurityInfoManager security = mock(SecurityInfoManager.class);
            when(security.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
            when(security.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
            return security;
        }
    }
}
