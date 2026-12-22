/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 *
 * Maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.utility;

import org.junit.jupiter.api.*;
import static org.assertj.core.api.Assertions.*;

/**
 * Unit tests for {@link DeamonThreadFactory} daemon thread creation.
 *
 * @since 2026-03-31
 */
@DisplayName("DeamonThreadFactory Unit Tests")
@Tag("unit") @Tag("fast") @Tag("utility")
class DeamonThreadFactoryUnitTest {

    @Test
    @DisplayName("should create daemon threads")
    void shouldCreateDaemonThreads_forTheFactoryContract() {
        DeamonThreadFactory factory = new DeamonThreadFactory("test-thread", Thread.NORM_PRIORITY);
        Thread thread = factory.newThread(() -> {});
        assertThat(thread.isDaemon()).isTrue();
    }

    @Test
    @DisplayName("should create non-null thread")
    void shouldCreateNonNullThread_forARunnable() {
        DeamonThreadFactory factory = new DeamonThreadFactory("test-thread", Thread.NORM_PRIORITY);
        Thread thread = factory.newThread(() -> {});
        assertThat(thread).isNotNull();
    }

    @Test
    @DisplayName("should implement ThreadFactory")
    void shouldImplementThreadFactory_forTheTypeContract() {
        assertThat(new DeamonThreadFactory("test-thread", Thread.NORM_PRIORITY)).isInstanceOf(java.util.concurrent.ThreadFactory.class);
    }
}
