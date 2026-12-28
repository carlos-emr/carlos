/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.tickler.dao;

import io.github.carlos_emr.carlos.commn.dao.TicklerCommentDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.TicklerUpdateDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.TicklerComment;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.managers.TicklerManagerImpl;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerEditVersion;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.IntConsumer;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * An edit or a status change compares what the user saw with the tickler as it is stored now. Its
 * transaction has already read something (rights, the tickler itself) when the row is locked, so
 * under REPEATABLE READ an ordinary read still shows the state from before a colleague's save.
 */
@Tag("integration")
@Tag("dao")
@Tag("tickler")
@Tag("update")
@DisplayName("Tickler read under its row lock")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TicklerDaoLockedReadIntegrationTest extends CarlosTestBase {
    private static final String STALE = "a colleague's change was not seen";

    @Autowired
    private TicklerDao ticklers;
    @Autowired
    private TicklerCommentDao comments;
    @Autowired
    private TicklerUpdateDao history;
    @Autowired
    private PlatformTransactionManager transactions;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entities;
    private final LoggedInInfo login = mock(LoggedInInfo.class);
    private String provider;
    private Integer patient;
    private Integer id;

    @BeforeEach
    void seed() {
        provider = "lk" + UUID.randomUUID().toString().substring(0, 4);
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            Demographic person = new Demographic();
            person.setFirstName("FAKE-Owned");
            person.setLastName("FAKE-Lock fixture");
            person.setSex("U");
            person.setPatientStatus("AC");
            entities.persist(person);
            patient = person.getDemographicNo();
            Provider owner = new Provider(provider, "FAKE-Lock fixture", "doctor", "M", "GP", "FAKE-Owned");
            owner.setStatus("1");
            entities.persist(owner);
            Tickler row = new Tickler();
            row.setDemographicNo(patient);
            row.setCreator(provider);
            row.setTaskAssignedTo(provider);
            row.setMessage("FAKE locked read fixture");
            ticklers.persist(row);
            entities.flush();
            id = row.getId();
        });
    }

    @AfterEach
    void removeFixture() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            entities.createQuery("delete from TicklerComment c where c.ticklerNo=:id").setParameter("id", id).executeUpdate();
            entities.createQuery("delete from TicklerUpdate t where t.ticklerNo=:id").setParameter("id", id).executeUpdate();
            entities.createQuery("delete from Tickler t where t.id=:id").setParameter("id", id).executeUpdate();
            entities.createQuery("delete from Demographic d where d.demographicNo=:id").setParameter("id", patient).executeUpdate();
            entities.createQuery("delete from Provider p where p.providerNo=:id").setParameter("id", provider).executeUpdate();
        });
    }

    /**
     * The last read of the row must be the one that takes the lock: a plain read after it returns the
     * older state on MariaDB. Its comments and history are read with joins, which H2 does not lock;
     * for those see the test with a colleague's comment, run against MariaDB.
     */
    @ParameterizedTest(name = "tickler already loaded: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should read the tickler with the statement that locks it")
    void shouldReadWithTheLockingStatement_forAnUpdate(boolean loaded) {
        List<String> statements = new ArrayList<>();
        StatementInspector record = sql -> {
            statements.add(sql);
            return sql;
        };
        try (Session session = entities.getEntityManagerFactory().unwrap(SessionFactory.class).withOptions()
                .statementInspector(record).openSession()) {
            TicklerDaoImpl dao = new TicklerDaoImpl();
            ReflectionTestUtils.setField(dao, "entityManager", session);
            session.beginTransaction();
            if (loaded) {
                assertThat(session.find(Tickler.class, id).getComments()).isEmpty();
            }
            statements.clear();

            assertThat(dao.findForUpdate(id).getId()).isEqualTo(id);

            session.getTransaction().rollback();
        }
        assertThat(statements).filteredOn(sql -> sql.contains(" from tickler ") && !sql.contains(" join "))
                .as("last read of the row").last().asString().contains("for update");
    }

    @ParameterizedTest(name = "tickler already loaded: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should refuse a status change when a colleague completed the task in the meantime")
    void shouldRefuseTheStatusChange_whenAColleagueChangedItMeanwhile(boolean loaded) {
        TicklerManager manager = manager();
        try (var audit = mockStatic(LogAction.class)) {
            afterAColleaguesSave(loaded, tickler -> {
                Tickler changed = ticklers.findForUpdate(tickler);
                changed.setStatus(Tickler.STATUS.D);
                ticklers.merge(changed);
            }, () -> assertThat(manager.updateStatusIfCurrent(login, id, provider, Tickler.STATUS.A, Tickler.STATUS.C))
                    .as(STALE).isEqualTo(TicklerManager.StatusChange.STALE));
        }

        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            assertThat(entities.find(Tickler.class, id).getStatus()).isEqualTo(Tickler.STATUS.D);
            assertThat(entities.createQuery("select count(t) from TicklerUpdate t where t.ticklerNo=:id", Long.class)
                    .setParameter("id", id).getSingleResult()).isZero();
        });
    }

    @ParameterizedTest(name = "tickler already loaded: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should see a comment a colleague added in the meantime")
    void shouldSeeTheNewComment_whenAColleagueCommentedMeanwhile(boolean loaded) {
        String rendered = new TransactionTemplate(transactions).execute(status -> TicklerEditVersion.of(ticklers.find(id)));

        afterAColleaguesSave(loaded, tickler -> {
            TicklerComment comment = new TicklerComment();
            comment.setTicklerNo(tickler);
            comment.setMessage("FAKE concurrent comment");
            comment.setProviderNo(provider);
            comments.persist(comment);
        }, () -> {
            Tickler current = ticklers.findForUpdate(id);
            assertThat(current.getComments()).as(STALE).hasSize(1);
            assertThat(TicklerEditVersion.of(current)).as(STALE).isNotEqualTo(rendered);
        });
    }

    /**
     * Runs {@code check} in a transaction whose snapshot was taken before {@code save} committed.
     * MariaDB from 11.6.2 refuses the locking read of a row changed since then, which loses nothing
     * either. H2 has no such stale read to repeat: there the check runs at its default level.
     */
    private void afterAColleaguesSave(boolean loaded, IntConsumer save, Runnable check) {
        TransactionTemplate reader = new TransactionTemplate(transactions);
        reader.setIsolationLevel(System.getenv("CARLOS_TEST_MARIADB_URL") == null
                ? TransactionDefinition.ISOLATION_READ_COMMITTED : TransactionDefinition.ISOLATION_REPEATABLE_READ);
        TransactionTemplate colleague = new TransactionTemplate(transactions);
        colleague.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        try {
            reader.executeWithoutResult(status -> {
                if (loaded) {
                    assertThat(entities.find(Tickler.class, id).getComments()).isEmpty();
                } else {
                    assertThat(entities.createQuery("select count(t) from Tickler t where t.id=:id", Long.class)
                            .setParameter("id", id).getSingleResult()).isEqualTo(1L);
                    assertThat(entities.createQuery("select count(c) from TicklerComment c where c.ticklerNo=:id", Long.class)
                            .setParameter("id", id).getSingleResult()).isZero();
                }
                colleague.executeWithoutResult(inner -> save.accept(id));
                check.run();
            });
        } catch (RuntimeException refused) {
            Throwable cause = refused;
            while (!(cause instanceof SQLException) && cause.getCause() != null) {
                cause = cause.getCause();
            }
            assertThat(cause).isInstanceOf(SQLException.class);
            assertThat(((SQLException) cause).getErrorCode()).as("record has changed since last read").isEqualTo(1020);
        }
    }

    private TicklerManager manager() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        TicklerManagerImpl manager = new TicklerManagerImpl();
        ReflectionTestUtils.setField(manager, "ticklerDao", ticklers);
        ReflectionTestUtils.setField(manager, "ticklerUpdateDao", history);
        ReflectionTestUtils.setField(manager, "securityInfoManager", security);
        return manager;
    }
}
