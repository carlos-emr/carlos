/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.utility;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.webserv.rest.util.DemographicWriteConflict;
import java.sql.SQLException;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

@Tag("unit")
class DatabaseWriteConflictUnitTest {
    static Stream<Throwable> conflicts() {
        return Stream.of(new org.springframework.dao.ConcurrencyFailureException("concurrent update"),
                new jakarta.persistence.OptimisticLockException(), new jakarta.persistence.PessimisticLockException(),
                new jakarta.persistence.LockTimeoutException(), new SQLException("serialization failure", "40001"),
                new SQLException("snapshot changed", "HY000", 1020), new SQLException("lock timeout", "HY000", 1205));
    }

    @ParameterizedTest
    @MethodSource("conflicts")
    void shouldRecognizeWrappedConcurrencyFailures_byTypeOrDatabaseMetadata(Throwable cause) {
        var wrapped = new IllegalStateException("database write", cause);
        assertThat(DatabaseWriteConflict.isConflict(wrapped)).isTrue();
        assertThat(DemographicWriteConflict.isConflict(wrapped)).isTrue();
    }

    @Test
    void shouldDistinguishOtherWriteErrors_andBoundTheCauseWalk() {
        var failure = new SQLException("lock timeout", "23000", 1062);
        assertThat(DatabaseWriteConflict.isConflict(failure)).isFalse();
        assertThat(DatabaseWriteConflict.isConflict(null)).isFalse();
        var first = new RuntimeException();
        var second = new RuntimeException(first);
        first.initCause(second);
        assertThat(DatabaseWriteConflict.isConflict(first)).isFalse();
        Throwable wrapped = new SQLException("serialization failure", "40001");
        for (int i = 0; i < 15; i++) wrapped = new IllegalStateException(wrapped);
        assertThat(DatabaseWriteConflict.isConflict(wrapped)).isTrue();
        assertThat(DatabaseWriteConflict.isConflict(new IllegalStateException(wrapped))).isFalse();
    }
}
