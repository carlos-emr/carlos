/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import org.hibernate.engine.spi.EntityKey;
import org.hibernate.engine.spi.PersistenceContext;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.engine.spi.SessionImplementor;
import org.hibernate.metamodel.spi.MappingMetamodelImplementor;
import org.hibernate.persister.entity.EntityPersister;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("EmailLogDaoImpl Unit Tests")
class EmailLogDaoImplUnitTest extends CarlosUnitTestBase {

    private final EmailLogDaoImpl dao = new EmailLogDaoImpl();

    @Test
    @DisplayName("should ignore non-numeric demographicNo when querying")
    void shouldIgnore_whenDemographicNoIsNonNumeric() {
        Date now = new Date();
        Query query = wireQueryMock();

        dao.getEmailStatusByDateDemographicSenderStatus(now, now, "not-a-number", null, null);

        verify(query).setParameter(1, (Object) null);
    }

    @Test
    @DisplayName("should ignore invalid emailStatus when querying")
    void shouldIgnore_whenEmailStatusIsInvalid() {
        Date now = new Date();
        Query query = wireQueryMock();

        dao.getEmailStatusByDateDemographicSenderStatus(now, now, null, null, "BOUNCED");

        verify(query).setParameter(2, (Object) null);
    }

    @Test
    @DisplayName("should reject outbox persistence when log or demographic identifier is missing")
    void shouldRejectOutboxPersist_whenDemographicIsMissing() {
        EntityManager entityManager = mock(EntityManager.class);
        ReflectionTestUtils.setField(dao, "entityManager", entityManager);

        EmailLog withoutDemographic = new EmailLog();
        EmailLog withoutDemographicNo = new EmailLog();
        withoutDemographicNo.setDemographic(new Demographic());

        assertThatThrownBy(() -> dao.persistForCurrentRecipients(null))
                .isInstanceOf(EmailLogDao.RecipientsChangedException.class);
        assertThatThrownBy(() -> dao.persistForCurrentRecipients(withoutDemographic))
                .isInstanceOf(EmailLogDao.RecipientsChangedException.class);
        assertThatThrownBy(() -> dao.persistForCurrentRecipients(withoutDemographicNo))
                .isInstanceOf(EmailLogDao.RecipientsChangedException.class);
        verifyNoInteractions(entityManager);
    }

    @Test
    @DisplayName("should lock only the demographic row via native SQL when verifying recipients")
    void shouldLockOnlyDemographicRow_whenPersistingForCurrentRecipients() {
        EntityManager entityManager = mock(EntityManager.class);
        Query nativeQuery = mock(Query.class);
        when(entityManager.createNativeQuery(
                "SELECT email FROM demographic WHERE demographic_no = ?1 FOR UPDATE", String.class))
                .thenReturn(nativeQuery);
        when(nativeQuery.setParameter(1, 42)).thenReturn(nativeQuery);
        when(nativeQuery.getResultList()).thenReturn(List.of("fake.patient@example.com"));
        ReflectionTestUtils.setField(dao, "entityManager", entityManager);

        Demographic patient = new Demographic();
        patient.setDemographicNo(42);
        EmailLog log = new EmailLog();
        log.setDemographic(patient);
        log.setToEmail(new String[] {"fake.patient@example.com"});

        dao.persistForCurrentRecipients(log);

        verify(nativeQuery).setParameter(1, 42);
        verify(entityManager).persist(log);
        verify(entityManager).flush();
        verify(entityManager, never()).find(any(), any(), any(LockModeType.class));
        verify(entityManager, never()).refresh(any(), any(LockModeType.class));
    }

    @Test
    @DisplayName("should evict a cached log before the single-table locking read without calling refresh")
    @SuppressWarnings("unchecked")
    void shouldEvictCachedLogAndReadWithLock_whenFindingFresh() {
        EntityManager entityManager = mock(EntityManager.class);
        SessionImplementor session = mock(SessionImplementor.class);
        SessionFactoryImplementor factory = mock(SessionFactoryImplementor.class);
        MappingMetamodelImplementor metamodel = mock(MappingMetamodelImplementor.class);
        PersistenceContext persistenceContext = mock(PersistenceContext.class);
        EntityPersister persister = mock(EntityPersister.class);
        EntityKey key = mock(EntityKey.class);
        TypedQuery<EmailLog> typedQuery = mock(TypedQuery.class);

        EmailLog stale = new EmailLog();
        EmailLog fresh = new EmailLog();
        fresh.setStatus(EmailLog.EmailStatus.RESOLVED);

        when(entityManager.unwrap(SessionImplementor.class)).thenReturn(session);
        when(session.getFactory()).thenReturn(factory);
        when(factory.getMappingMetamodel()).thenReturn(metamodel);
        when(session.getPersistenceContextInternal()).thenReturn(persistenceContext);
        when(metamodel.getEntityDescriptor(EmailLog.class)).thenReturn(persister);
        when(session.generateEntityKey(77, persister)).thenReturn(key);
        when(persistenceContext.getProxy(key)).thenReturn(null);
        when(persistenceContext.getEntity(key)).thenReturn(stale);
        when(entityManager.createQuery("SELECT e FROM EmailLog e WHERE e.id = :id", EmailLog.class))
                .thenReturn(typedQuery);
        when(typedQuery.setParameter("id", 77)).thenReturn(typedQuery);
        when(typedQuery.setLockMode(LockModeType.PESSIMISTIC_READ)).thenReturn(typedQuery);
        when(typedQuery.getResultList()).thenReturn(List.of(fresh));
        ReflectionTestUtils.setField(dao, "entityManager", entityManager);

        assertThat(dao.findFresh(null)).isNull();
        EmailLog result = dao.findFresh(77);

        assertThat(result).isSameAs(fresh);
        InOrder order = inOrder(entityManager, typedQuery);
        order.verify(entityManager).detach(stale);
        order.verify(entityManager).createQuery("SELECT e FROM EmailLog e WHERE e.id = :id", EmailLog.class);
        order.verify(typedQuery).setLockMode(LockModeType.PESSIMISTIC_READ);
        order.verify(typedQuery).getResultList();
        verify(entityManager, never()).refresh(any());
        verify(entityManager, never()).find(any(), any());
    }

    @Test
    @DisplayName("should treat an unconfirmed log with a null timestamp as not still sending")
    void shouldReturnFalseForIsStillSending_whenTimestampIsNull() {
        EmailLog log = new EmailLog();
        log.setStatus(EmailLog.EmailStatus.UNCONFIRMED);
        log.setTimestamp(null);

        assertThat(log.isStillSending()).isFalse();
    }

    private Query wireQueryMock() {
        EntityManager entityManager = mock(EntityManager.class);
        Query query = mock(Query.class);
        when(entityManager.createQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyInt(), nullable(Object.class))).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of());
        ReflectionTestUtils.setField(dao, "entityManager", entityManager);
        return query;
    }
}
