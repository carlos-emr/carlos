/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.store;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.Query;
import jakarta.persistence.Tuple;
import java.util.List;
import java.util.Optional;
import java.util.StringJoiner;
import java.util.function.Supplier;
import org.hibernate.Session;
import org.hibernate.exception.SQLGrammarException;
import org.hibernate.query.NativeQuery;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** The caller's persistence context. Only dynamic relations and MariaDB-specific operations need native SQL. */
@Component
class FormPersistence {
    private static final List<String> KEPT_MODES = List.of("NO_BACKSLASH_ESCAPES", "ANSI_QUOTES", "PIPES_AS_CONCAT", "IGNORE_SPACE");

    @PersistenceContext
    EntityManager em;

    private Runnable outdated = () -> { };

    void whenOutdated(Runnable forget) {
        outdated = forget;
    }

    /** Verify writes against the database, never against Hibernate's copy of the submitted object. */
    <T> T insert(T entity) {
        em.persist(entity);
        em.flush();
        em.detach(entity);
        return entity;
    }

    private Query tupleQuery(String statement, List<?> values) {
        return bind(em.createNativeQuery(statement, Tuple.class), values);
    }

    <T> T scalar(String statement, List<?> values, Class<T> type) {
        var row = (Tuple) tupleQuery(statement, values).getSingleResult();
        return row.get(0, type);
    }

    <T> Optional<T> optionalScalar(String statement, List<?> values, Class<T> type) {
        var row = (Tuple) tupleQuery(statement, values).getSingleResultOrNull();
        return Optional.ofNullable(row).map(result -> result.get(0, type));
    }

    static <Q extends Query> Q bind(Q query, List<?> values) {
        for (int i = 0; i < values.size(); i++) query.setParameter(i + 1, values.get(i));
        return query;
    }

    @SuppressWarnings("unchecked")
    List<Tuple> rows(String statement, List<?> values) {
        return tupleQuery(statement, values).getResultList();
    }

    /** Explicit string scalars keep CHAR(1) empty strings distinct from nulls, including in XML copies. */
    @SuppressWarnings("unchecked")
    List<Tuple> textRows(MappedLayout.Selection selection) {
        var query = em.createNativeQuery(selection.statement(), Tuple.class);
        var nativeQuery = query.unwrap(NativeQuery.class);
        for (int i = 0; i < selection.columns().size(); i++) nativeQuery.addScalar("col" + i, String.class);
        return bind(query, selection.values()).getResultList();
    }

    String sessionMode() {
        return (String) em.createNativeQuery("SELECT @@SESSION.sql_mode").getSingleResult();
    }

    /**
     * Strict for this statement alone. Even an impossible date in an old record must survive a copy.
     * MariaDB resolves SET STATEMENT at prepare time, before it can bind a mode parameter. Only
     * constant mode names are emitted, preserving the session's parsing rules. All data stays bound.
     */
    static String strictMutation(String statement, String sessionMode) {
        var enabled = List.of(sessionMode.split(","));
        var modes = new StringJoiner(",", "SET STATEMENT sql_mode='", "' FOR ");
        modes.add("STRICT_ALL_TABLES").add("ALLOW_INVALID_DATES");
        for (String mode : KEPT_MODES) if (enabled.contains(mode)) modes.add(mode);
        return modes + statement;
    }

    int update(String statement, List<?> values) {
        // Use the caller's Hibernate session and a mutation-only query for the statement-scoped SQL mode.
        var mutation = em.unwrap(Session.class).createNativeMutationQuery(strictMutation(statement, sessionMode()));
        for (int i = 0; i < values.size(); i++) mutation.setParameter(i + 1, values.get(i));
        return mutation.executeUpdate();
    }

    /** The id is read on the same transaction-bound connection. Child rows need no generated key. */
    int insertRecord(String statement, List<?> values) {
        if (update(statement, values) != 1) throw new StoreRefusal(StoreRefusal.Code.ALTERED, "Expected one new record");
        return ((Number) em.createNativeQuery("SELECT LAST_INSERT_ID()").getSingleResult()).intValue();
    }

    <T> T read(Supplier<T> work) {
        try {
            return work.get();
        } catch (PersistenceException | DataAccessException failure) {
            if (failure instanceof SQLGrammarException) outdated.run();
            throw StoreRefusal.database(failure);
        }
    }

    <T> T write(Supplier<T> work) {
        if (!TransactionSynchronizationManager.isActualTransactionActive() || TransactionSynchronizationManager.isCurrentTransactionReadOnly()
                || !em.isJoinedToTransaction()) {
            throw new IllegalStateException("Form storage needs the caller's write transaction");
        }
        return read(() -> {
            // An earlier snapshot could hide a newer revision or receipt even after the patient lock.
            if (!"READ-COMMITTED".equals(em.createNativeQuery("SELECT @@SESSION.transaction_isolation").getSingleResult())) {
                throw new IllegalStateException("Form storage needs a READ COMMITTED transaction");
            }
            return work.get();
        });
    }
}
