/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import io.github.carlos_emr.carlos.config.TransactionAwareCacheService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Checks that the database decides which object names match an authorization query. */
@Tag("unit")
@Tag("dao")
class SecObjPrivilegeDaoCacheUnitTest {

    @Test
    @DisplayName("should preserve accent-insensitive database matches across batch and single directive lookups")
    void shouldKeepDatabaseMatches_whenStoredNameDiffersFromRequestedName() {
        var dao = new SecObjPrivilegeDaoImpl();
        dao.entityManager = mock(EntityManager.class);
        dao.setCacheManager(new TransactionAwareCacheService(
                new ConcurrentMapCacheManager(CacheConfig.SEC_OBJ_PRIVILEGES)));
        // MariaDB utf8mb4_general_ci matches the ASCII query to this stored spelling.
        var grant = new SecObjPrivilege();
        grant.setId(new SecObjPrivilegePrimaryKey("cacheRole", "_éChart$42"));
        grant.setPrivilege("r");
        Query query = mock(Query.class);
        when(dao.entityManager.createQuery(contains("s.id.objectName IN"))).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of(grant));
        var single = List.of("_eChart$42");
        assertThat(dao.findByObjectNames(single)).extracting(SecObjPrivilege::getPrivilege).containsExactly("r");
        try (var _ = DaoCacheSupport.openRequestScope()) {
            var batch = dao.findByObjectNames(List.of("_eChart$42", "_admin"));
            batch.getFirst().setPrivilege("w");
            var reordered = dao.findByObjectNames(List.of("_admin", "_eChart$42", "_admin"));
            assertThat(reordered).extracting(SecObjPrivilege::getPrivilege).containsExactly("r");
            assertThat(dao.findByObjectNames(single)).extracting(SecObjPrivilege::getPrivilege).containsExactly("r");
        }
        verify(query, times(3)).getResultList();
        verify(query, times(2)).setParameter(1, single);
    }
}
