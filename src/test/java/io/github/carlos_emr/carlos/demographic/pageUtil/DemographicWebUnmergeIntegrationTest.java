/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.RecycleBin;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.demographic.service.DemographicMergeService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceContext;
import java.util.Date;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** The actual web action/helper/DAO transactions, observed over another JDBC connection (#6004). */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = DemographicWebUnmergeIntegrationTest.Config.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Tag("integration")
@Tag("mariadb-native")
class DemographicWebUnmergeIntegrationTest {
    private static final String SEARCH = "redirect:/admin/DemographicMergeRecord?outcome=";

    @Autowired private DataSource dataSource;
    @Autowired private DemographicDao patients;
    @Autowired private DemographicMergedDao merges;
    @Autowired private SecObjPrivilegeDao privileges;
    @Autowired private RecycleBinDao recycle;
    @Autowired private OscarLogDao audits;
    @Autowired private PlatformTransactionManager transactionManager;
    @PersistenceContext private EntityManager em;
    private JdbcTemplate sql;
    private LoggedInInfo actor;
    private SecurityInfoManager security;
    private RecycleBinDao selectedRecycle;
    private Object previousAuditDao;
    private boolean auditDaoOverridden;
    private int parent;
    private int first;
    private int second;
    private int untouched;

    @BeforeEach
    void prepareOwnedRecords() throws Exception {
        sql = new JdbcTemplate(dataSource);
        if (!"flyway".equals(System.getenv("CARLOS_TEST_MARIADB_SCHEMA"))) {
            sql.execute("CREATE TABLE IF NOT EXISTS admission(client_id INT, admission_status VARCHAR(20), program_id INT)");
            sql.execute("CREATE TABLE IF NOT EXISTS program(id INT, type VARCHAR(20))");
            sql.execute("CREATE TABLE IF NOT EXISTS health_safety(demographic_no INT)");
            sql.execute("CREATE TABLE IF NOT EXISTS lst_gender(code VARCHAR(10), description VARCHAR(100))");
        }
        var provider = new Provider();
        provider.setProviderNo("999998");
        actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProvider()).thenReturn(provider);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        when(actor.getIp()).thenReturn("127.0.0.1");
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(actor, "_demographic", "w", null)).thenReturn(true);
        when(security.hasPrivilege(eq(actor), eq("_demographic"), eq("w"), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(eq(actor), anyInt())).thenReturn(true);
        selectedRecycle = recycle;
        previousAuditDao = ReflectionTestUtils.getField(LogAction.class, "oscarLogDao");
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", audits);
        auditDaoOverridden = true;
        var ids = new TransactionTemplate(transactionManager).execute(status -> {
            var people = new java.util.ArrayList<Integer>();
            for (int i = 0; i < 4; i++) {
                var person = new Demographic();
                person.setFirstName("Synthetic"); person.setLastName("WebUnmerge6004");
                person.setPrefName(""); person.setSex("M");
                em.persist(person);
                people.add(person.getDemographicNo());
            }
            for (int child : people.subList(1, 4)) {
                var link = new DemographicMerged();
                link.setDemographicNo(child); link.setMergedTo(people.getFirst());
                link.setDeleted(0); link.setLastUpdateUser("999998"); link.setLastUpdateDate(new Date());
                em.persist(link);
                var restriction = new SecObjPrivilege();
                restriction.setId(new SecObjPrivilegePrimaryKey("_all", "_eChart$" + child));
                restriction.setPrivilege("|or|"); restriction.setPriority(0); restriction.setProviderNo(Provider.SYSTEM_PROVIDER_NO);
                em.persist(restriction);
            }
            return people;
        });
        parent = ids.getFirst();
        first = ids.get(1); second = ids.get(2); untouched = ids.get(3);
    }

    @AfterEach
    void restoreAuditDependency() {
        if (auditDaoOverridden) {
            ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", previousAuditDao);
        }
    }

    private String unmerge(String requestProvider, String... ids) throws Exception {
        var request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setParameter("provider_no", requestProvider); request.setParameter("records", ids);
        try (var beans = mockStatic(SpringUtils.class);
             var session = mockStatic(LoggedInInfo.class);
             MockedStatic<LogAction> log = mockStatic(LogAction.class, CALLS_REAL_METHODS)) {
            beans.when(() -> SpringUtils.getBean(DemographicMergedDao.class)).thenReturn(merges);
            beans.when(() -> SpringUtils.getBean(SecObjPrivilegeDao.class)).thenReturn(privileges);
            beans.when(() -> SpringUtils.getBean(RecycleBinDao.class)).thenReturn(selectedRecycle);
            session.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(actor);
            // Keep the legacy best-effort executor out of this isolated database. Strict audit
            // calls remain real and must join the transaction that owns the data change.
            log.when(() -> LogAction.addLog(any(LoggedInInfo.class), anyString(), anyString(),
                    anyString(), anyString(), anyString())).thenAnswer(invocation -> null);
            String page = PageRequests.answer(new DemographicMergeRecordController(
                    new DemographicMergeService(security, patients, transactionManager)), "unmerge", security, request, new MockHttpServletResponse());
            assertThat(page).startsWith(SEARCH);
            return page.substring(SEARCH.length());
        }
    }

    private long active(int patient) {
        return sql.queryForObject("SELECT COUNT(*) FROM demographic_merged WHERE demographic_no=? AND deleted=0", Long.class, patient);
    }

    private long restrictions(int patient) {
        return sql.queryForObject("SELECT COUNT(*) FROM secObjPrivilege WHERE roleUserGroup='_all' AND objectName=?", Long.class, "_eChart$" + patient);
    }

    private long recycled(int patient) {
        return sql.queryForObject("SELECT COUNT(*) FROM recyclebin WHERE keyword=?", Long.class, "_all|_eChart$" + patient);
    }

    private long logged(int patient) {
        return sql.queryForObject("SELECT COUNT(*) FROM log WHERE action='DemographicMerged.UnMerge' AND demographic_no=?", Long.class, patient);
    }

    private void assertStillMerged(int patient) {
        assertThat(active(patient)).isEqualTo(1);
        assertThat(restrictions(patient)).isEqualTo(1);
        assertThat(recycled(patient)).isZero();
        assertThat(logged(patient)).isZero();
    }

    @Test
    void shouldUseAuthenticatedAttribution_whenTheRequestSuppliesAnotherProvider() throws Exception {
        assertThat(unmerge("777777", Integer.toString(first))).isEqualTo("successUnMerge");
        assertThat(sql.queryForObject("SELECT provider_no FROM recyclebin WHERE keyword=?", String.class,
                "_all|_eChart$" + first)).isEqualTo("999998");
        assertThat(logged(first)).isEqualTo(1);
        assertThat(sql.queryForObject(
                "SELECT provider_no FROM log WHERE action='DemographicMerged.UnMerge' AND demographic_no=?",
                String.class, first)).isEqualTo("999998");
        assertStillMerged(untouched);
    }

    @Test
    void shouldRollbackEveryParticipant_whenTheLaterRecycleWriteFails() {
        selectedRecycle = mock(RecycleBinDao.class);
        var writes = new AtomicInteger();
        doAnswer(invocation -> {
            if (writes.incrementAndGet() == 2) throw new DataIntegrityViolationException("Synthetic second recycle failure");
            recycle.persist(invocation.getArgument(0));
            return null;
        }).when(selectedRecycle).persist(any(RecycleBin.class));
        assertThatThrownBy(() -> unmerge("999998", Integer.toString(first), Integer.toString(second)))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessage("Synthetic second recycle failure");
        assertThat(writes.get()).isEqualTo(2);
        assertStillMerged(first); assertStillMerged(second); assertStillMerged(untouched);
    }

    @Test
    void shouldRollbackEveryParticipant_whenALaterStorageValueIsMalformed() {
        selectedRecycle = mock(RecycleBinDao.class);
        var writes = new AtomicInteger();
        doAnswer(invocation -> {
            if (writes.incrementAndGet() == 2) throw new NumberFormatException("Synthetic malformed stored value");
            recycle.persist(invocation.getArgument(0));
            return null;
        }).when(selectedRecycle).persist(any(RecycleBin.class));
        Throwable failure = org.assertj.core.api.Assertions.catchThrowable(() ->
                unmerge("999998", Integer.toString(first), Integer.toString(second)));
        assertThat(writes.get()).isEqualTo(2);
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertThat(failure).isInstanceOf(NumberFormatException.class),
                () -> assertStillMerged(first), () -> assertStillMerged(second), () -> assertStillMerged(untouched));
    }

    @Test
    void shouldRollbackEveryParticipant_whenTheLaterAuditWriteFails() {
        var failing = mock(OscarLogDao.class);
        var writes = new AtomicInteger();
        doAnswer(invocation -> {
            if (writes.incrementAndGet() == 2) throw new DataIntegrityViolationException("Synthetic second audit failure");
            audits.persist(invocation.getArgument(0));
            return null;
        }).when(failing).persist(any(OscarLog.class));
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", failing);
        assertThatThrownBy(() -> unmerge("999998", Integer.toString(first), Integer.toString(second)))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessage("Synthetic second audit failure");
        assertThat(writes.get()).isEqualTo(2);
        assertStillMerged(first); assertStillMerged(second); assertStillMerged(untouched);
    }

    @Test
    void shouldCommitOnlySelectedParticipants_whenTheBatchSucceeds() throws Exception {
        assertThat(unmerge("999998", Integer.toString(first), Integer.toString(second))).isEqualTo("successUnMerge");
        assertThat(active(first)).isZero(); assertThat(active(second)).isZero();
        assertThat(restrictions(first)).isZero(); assertThat(restrictions(second)).isZero();
        assertThat(recycled(first)).isEqualTo(1); assertThat(recycled(second)).isEqualTo(1);
        assertThat(logged(first)).isEqualTo(1); assertThat(logged(second)).isEqualTo(1);
        assertStillMerged(untouched);
    }

    @Test
    void shouldRefuseARepeatedUnmerge_withoutAnotherAuditOrRecycleWrite() throws Exception {
        assertThat(unmerge("999998", Integer.toString(first))).isEqualTo("successUnMerge");
        assertThat(unmerge("999998", Integer.toString(first))).isEqualTo("failureUnMerge");
        assertThat(active(first)).isZero();
        assertThat(recycled(first)).isEqualTo(1);
        assertThat(logged(first)).isEqualTo(1);
        assertStillMerged(second); assertStillMerged(untouched);
    }

    @Test
    void shouldPreserveEarlierUnmergeAttribution_whenAnActiveLinkIsRemoved() throws Exception {
        int historicalId = new TransactionTemplate(transactionManager).execute(status -> {
            var historical = new DemographicMerged();
            historical.setDemographicNo(first);
            historical.setMergedTo(untouched);
            historical.setDeleted(1);
            historical.setLastUpdateUser("999997");
            historical.setLastUpdateDate(java.sql.Date.valueOf("2005-04-01"));
            em.persist(historical);
            return historical.getId();
        });
        String history = "SELECT deleted, lastUpdateUser, lastUpdateDate FROM demographic_merged WHERE id=?";
        var previous = sql.queryForMap(history, historicalId);

        assertThat(unmerge("999998", Integer.toString(first))).isEqualTo("successUnMerge");

        assertThat(active(first)).isZero();
        assertThat(sql.queryForMap(history, historicalId)).isEqualTo(previous);
        assertThat(logged(first)).isEqualTo(1);
    }

    @Test
    void shouldRefuseTheEntireSelection_whenALaterPatientIsNoLongerMerged() throws Exception {
        sql.update("UPDATE demographic_merged SET deleted=1 WHERE demographic_no=?", second);
        assertThat(unmerge("999998", Integer.toString(first), Integer.toString(second))).isEqualTo("failureUnMerge");
        assertStillMerged(first); assertStillMerged(untouched);
        assertThat(active(second)).isZero();
        assertThat(restrictions(second)).isEqualTo(1);
        assertThat(recycled(second)).isZero();
        assertThat(logged(second)).isZero();
    }

    @Test
    void shouldCanonicalizeAndDeduplicate_whenSelectedIdsHaveEquivalentSpellings() throws Exception {
        assertThat(unmerge("777777", "0" + first, "+" + first, Integer.toString(first))).isEqualTo("successUnMerge");
        assertThat(active(first)).isZero(); assertThat(restrictions(first)).isZero();
        assertThat(recycled(first)).isEqualTo(1); assertThat(logged(first)).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT provider_no FROM recyclebin WHERE keyword=?", String.class,
                "_all|_eChart$" + first)).isEqualTo("999998");
        assertStillMerged(second); assertStillMerged(untouched);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0", "-1", "not-a-number", "2147483648", " ", ""})
    void shouldRefuseTheWholeSelection_whenAnyIdIsInvalid(String invalid) throws Exception {
        assertThat(unmerge("999998", Integer.toString(first), invalid)).isEqualTo("failureUnMerge");
        assertStillMerged(first); assertStillMerged(second); assertStillMerged(untouched);
    }

    @Test
    void shouldRefuseTheWholeSelection_whenAnyPatientIsMissing() throws Exception {
        assertThat(unmerge("999998", Integer.toString(first), Integer.toString(Integer.MAX_VALUE))).isEqualTo("failureUnMerge");
        assertStillMerged(first); assertStillMerged(second); assertStillMerged(untouched);
    }

    @Test
    void shouldKeepTheFailureOutcome_whenTheSelectionIsEmpty() throws Exception {
        assertThat(unmerge("999998")).isEqualTo("failureUnMerge");
        assertStillMerged(first); assertStillMerged(second); assertStillMerged(untouched);
    }

    @Test
    void shouldPreserveIndependentAndLegacyRestrictions_whenLinksAreRemoved() throws Exception {
        sql.update("UPDATE secObjPrivilege SET provider_no=?, privilege=? WHERE objectName=?", "999997", "|o|", "_eChart$" + first);
        sql.update("UPDATE secObjPrivilege SET provider_no=? WHERE objectName=?", "0", "_eChart$" + second);

        assertThat(unmerge("999998", Integer.toString(first), Integer.toString(second))).isEqualTo("successUnMerge");

        assertThat(active(first)).isZero();
        assertThat(active(second)).isZero();
        assertThat(sql.queryForObject("SELECT privilege FROM secObjPrivilege WHERE objectName=?", String.class, "_eChart$" + first)).isEqualTo("|o|");
        assertThat(sql.queryForObject("SELECT privilege FROM secObjPrivilege WHERE objectName=?", String.class, "_eChart$" + second)).isEqualTo("|or|");
        assertThat(recycled(first)).isZero();
        assertThat(recycled(second)).isZero();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldKeepAConcurrentRestrictionChange_whenAuthorizationAlreadyLoadedTheMergeRule(boolean deleted) throws Exception {
        var key = new SecObjPrivilegePrimaryKey("_all", "_eChart$" + first);
        var edit = new TransactionTemplate(transactionManager);
        edit.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        doAnswer(invocation -> {
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                assertThat(privileges.find(key).getProviderNo()).isEqualTo(Provider.SYSTEM_PROVIDER_NO);
                edit.executeWithoutResult(status -> {
                    if (deleted) {
                        sql.update("DELETE FROM secObjPrivilege WHERE roleUserGroup=? AND objectName=?", "_all", key.getObjectName());
                    } else {
                        sql.update("UPDATE secObjPrivilege SET provider_no=? WHERE roleUserGroup=? AND objectName=?",
                                "999997", "_all", key.getObjectName());
                    }
                });
            }
            return true;
        }).when(security).isAllowedAccessToPatientRecord(actor, first);

        assertThat(unmerge("999998", Integer.toString(first))).isEqualTo("successUnMerge");
        assertThat(active(first)).isZero();
        if (deleted) {
            assertThat(privileges.find(key)).isNull();
        } else {
            assertThat(privileges.find(key).getProviderNo()).isEqualTo("999997");
        }
        assertThat(recycled(first)).isZero();
    }

    @Test
    void shouldRefuseUnmergeWithoutChangingChildren_whenTheStoredParentIsRestricted() {
        when(security.isAllowedAccessToPatientRecord(actor, parent)).thenReturn(false);
        assertThatThrownBy(() -> unmerge("999998", Integer.toString(first), Integer.toString(second)))
                .isInstanceOf(SecurityException.class);
        assertStillMerged(first);
        assertStillMerged(second);
    }

    @Test
    void shouldRefuseBeforeWrites_whenTheCallerLacksWritePrivilege() {
        when(security.hasPrivilege(actor, "_demographic", "w", null)).thenReturn(false);
        assertThatThrownBy(() -> unmerge("999998", Integer.toString(first))).isInstanceOf(SecurityException.class);
        assertStillMerged(first); assertStillMerged(second); assertStillMerged(untouched);
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close") IsolatedJpaTestDatabase ownedDatabase() throws Exception {
            return new IsolatedJpaTestDatabase("web_unmerge_6004");
        }
        @Bean DataSource dataSource(IsolatedJpaTestDatabase database) { return database.dataSource(); }
        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource, IsolatedJpaTestDatabase database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setManagedTypes(PersistenceManagedTypes.of(Demographic.class.getName(), DemographicMerged.class.getName(),
                    Provider.class.getName(), OscarLog.class.getName(), SecObjPrivilege.class.getName(), RecycleBin.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }
        @Bean PlatformTransactionManager transactionManager(EntityManagerFactory factory) { return new JpaTransactionManager(factory); }
        @Bean DemographicDao demographicDao() { return new DemographicDaoImpl(); }
        @Bean DemographicMergedDao demographicMergedDao() { return new DemographicMergedDaoImpl(); }
        @Bean SecObjPrivilegeDao privilegeDao() { return new SecObjPrivilegeDaoImpl(); }
        @Bean RecycleBinDao recycleDao() { return new RecycleBinDaoImpl(); }
        @Bean OscarLogDao auditDao() { return new OscarLogDaoImpl(); }
    }
}
