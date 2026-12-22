/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.mds.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Query;
import jakarta.persistence.Tuple;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

/**
 * The Inbox counts and patient list built by {@link CategoryData} must not drop patients whose HIN
 * is NULL when the HIN search field is blank; the result rows already include them.
 *
 * @since 2026-10-01
 */
@Tag("unit")
@Tag("lab")
@DisplayName("CategoryData patient-search HIN filter")
class CategoryDataPatientSearchUnitTest extends CarlosUnitTestBase {
    private void registerDateSearchService() {
        registerMock(io.github.carlos_emr.carlos.inboxhub.InboxDateSearchService.class,
                new io.github.carlos_emr.carlos.inboxhub.InboxDateSearchService(
                    mock(io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao.class)));
    }


    private final List<String> statements = new ArrayList<>();
    private final List<List<Object>> parameters = new ArrayList<>();
    private EntityManager entityManager;
    private Query query;

    @BeforeEach
    void captureQueries() {
        registerMock(io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver.class,
                new io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver(mock(SystemPreferencesDao.class)));
        EntityManagerFactory factory = mock(EntityManagerFactory.class);
        entityManager = mock(EntityManager.class);
        registerMock(EntityManagerFactory.class, factory);
        when(factory.createEntityManager()).thenReturn(entityManager);
        query = mock(Query.class);
        when(entityManager.createNativeQuery(anyString(), eq(Tuple.class))).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of());

        var dao = new io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao();
        org.springframework.test.util.ReflectionTestUtils.setField(dao, "entityManager", entityManager);
        registerMock(io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.class, dao);
        when(entityManager.createNativeQuery(anyString(), eq(Tuple.class))).thenAnswer(invocation -> {
            statements.add(invocation.getArgument(0));
            return query;
        });
    }

    private static CategoryData search(String healthNumber) {
        return new CategoryData("Synthetic", "", healthNumber, true, false, "", "N", "all", null, null);
    }

    private void runPatientSearchQueries(CategoryData data) throws Exception {
        data.getLabCountForPatientSearch();
        data.getAbnormalCount(true);
        data.getDocumentCountForPatientSearch();
        data.getHRMDocumentCountForPatient();
    }

    @Test
    @DisplayName("should not filter on HIN when the HIN field is blank")
    void shouldOmitHinCondition_whenHinFieldIsBlank() throws Exception {
        runPatientSearchQueries(search(""));

        assertThat(statements).hasSize(4).allSatisfy(sql -> assertThat(sql).doesNotContain("d.hin"));

    }

    @Test
    @DisplayName("should match the searched HIN when the HIN field is filled")
    void shouldMatchHin_whenHinFieldIsFilled() throws Exception {
        runPatientSearchQueries(search("12345"));

        assertThat(statements).hasSize(4);
        assertThat(statements.subList(0, 3)).allSatisfy(sql -> assertThat(sql).contains("AND d.hin like ?"));
        assertThat(statements.get(3)).contains("AND d.hin LIKE :patientHealthNumber");
        var values = ArgumentCaptor.forClass(Object.class);
        verify(query, org.mockito.Mockito.atLeast(3)).setParameter(org.mockito.ArgumentMatchers.anyInt(), values.capture());
        assertThat(values.getAllValues()).contains("%12345%");
    }
    @Test
    void shouldRetainCheckedSqlFailure_whenManagedCountQueryFails() {
        when(query.getResultList()).thenThrow(new jakarta.persistence.PersistenceException("synthetic failure"));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> search("").getLabCountForPatientSearch())
                .isInstanceOf(java.sql.SQLException.class)
                .hasCauseInstanceOf(jakarta.persistence.PersistenceException.class);
    }

    @Test
    void shouldRetainCheckedSqlFailure_whenCountTransactionCannotStart() {
        RecordingTransactionManager transactions = installTransactionalDao();
        CategoryData data = search("");
        transactions.failBegin = true;

        org.assertj.core.api.Assertions.assertThatThrownBy(data::getDocumentCountForPatientSearch)
                .isInstanceOf(java.sql.SQLException.class)
                .hasCauseInstanceOf(CannotCreateTransactionException.class);
        org.mockito.Mockito.verifyNoInteractions(query);
        assertThat(data.getPatients()).isEmpty();
    }

    @Test
    void shouldRetainCheckedSqlFailure_whenCountTransactionCannotComplete() {
        RecordingTransactionManager transactions = installTransactionalDao();
        transactions.failCommit = true;
        CategoryData data = search("");

        org.assertj.core.api.Assertions.assertThatThrownBy(data::getDocumentCountForPatientSearch)
                .isInstanceOf(java.sql.SQLException.class)
                .hasCauseInstanceOf(TransactionSystemException.class);
        verify(query).getResultList();
        assertThat(transactions.begun).isEqualTo(1);
        assertThat(data.getPatients()).isEmpty();
    }

    private RecordingTransactionManager installTransactionalDao() {
        var transactions = new RecordingTransactionManager();
        var dao = new io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao();
        org.springframework.test.util.ReflectionTestUtils.setField(dao, "entityManager", entityManager);
        var interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(transactions);
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        var proxy = new ProxyFactory(dao);
        proxy.addAdvice(interceptor);
        registerMock(io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.class,
                (io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao) proxy.getProxy());
        return transactions;
    }
}
