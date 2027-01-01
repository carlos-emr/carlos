/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Query;
import org.hibernate.dialect.MariaDBDialect;
import org.hibernate.engine.jdbc.spi.JdbcServices;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Exercise the production engine check independently of H2's transactional tables. */
@Tag("unit")
@Tag("casemgmt")
class CaseManagementDraftStorageUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @CsvSource({"0,false", "1,false", "2,true"})
    void shouldRequireBothInnoDbTables_whenSavingANewNoteFromADraft(long matchingTables, boolean supported) {
        var dao = new CaseManagementTmpSaveDaoImpl();
        dao.entityManager = mock(EntityManager.class);
        var factory = mock(EntityManagerFactory.class);
        var sessionFactory = mock(SessionFactoryImplementor.class);
        var jdbc = mock(JdbcServices.class);
        when(dao.entityManager.getEntityManagerFactory()).thenReturn(factory);
        when(factory.unwrap(SessionFactoryImplementor.class)).thenReturn(sessionFactory);
        when(sessionFactory.getJdbcServices()).thenReturn(jdbc);
        when(jdbc.getDialect()).thenReturn(new MariaDBDialect());
        var query = mock(Query.class);
        when(dao.entityManager.createNativeQuery(contains("information_schema.TABLES"))).thenReturn(query);
        when(query.getSingleResult()).thenReturn(matchingTables);

        assertThat(dao.supportsTransactionalNoteSave()).isEqualTo(supported);
    }
}
