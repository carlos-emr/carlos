/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.tickler.pageUtil;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;

/** What a list of ticklers says about the status it showed. */
@Tag("unit")
@Tag("tickler")
@DisplayName("Rendered status of the ticked ticklers")
class TicklerRenderedStatusUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldReadRenderedStatuses_fromTheBulkFormsSingleField() {
        assertThat(TicklerRenderedStatus.read("123:A, 124:C,125:D")).containsExactlyInAnyOrderEntriesOf(Map.of(
                123, Tickler.STATUS.A, 124, Tickler.STATUS.C, 125, Tickler.STATUS.D));
    }

    @Test
    void shouldIgnoreMalformedPairs_whenReadingRenderedStatuses() {
        assertThat(TicklerRenderedStatus.read("123:A,abc:A,124:X,:C,125,126:C")).containsExactlyInAnyOrderEntriesOf(Map.of(
                123, Tickler.STATUS.A, 126, Tickler.STATUS.C));
        assertThat(TicklerRenderedStatus.read(null)).isEmpty();
    }

    @Test
    void shouldRememberRefusedTasksOnce_forTheNextListRendering() {
        MockHttpSession session = new MockHttpSession();
        TicklerRenderedStatus.rememberRefused(session, List.of());
        assertThat(TicklerRenderedStatus.takeRefused(session)).isEmpty();

        TicklerRenderedStatus.rememberRefused(session, List.of(7, 9));

        assertThat(TicklerRenderedStatus.takeRefused(session)).containsExactly(7, 9);
        assertThat(TicklerRenderedStatus.takeRefused(session)).isEmpty();
        assertThat(TicklerRenderedStatus.takeRefused(null)).isEmpty();
    }
}
