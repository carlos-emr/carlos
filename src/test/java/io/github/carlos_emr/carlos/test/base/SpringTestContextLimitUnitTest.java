/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.test.base;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.cache.ContextCacheUtils;

/**
 * Guards {@code src/test/resources/spring.properties}.
 *
 * <p>Spring keeps every test context until its cache is full, and most contexts here hold a complete
 * Hibernate setup. At Spring's own limit of 32 they filled about half of a test JVM's 2 GB heap, and
 * CI jobs that run all tests in two JVMs ended with {@code OutOfMemoryError}.</p>
 *
 * @since 2026-12-25
 */
@Tag("unit")
@DisplayName("Spring test context limit")
class SpringTestContextLimitUnitTest {

    @Test
    @DisplayName("a test JVM should keep only a few Spring contexts in memory")
    void shouldKeepFewContexts_forOneTestJvm() {
        assertThat(ContextCacheUtils.retrieveMaxCacheSize()).isBetween(2, 10);
    }
}
