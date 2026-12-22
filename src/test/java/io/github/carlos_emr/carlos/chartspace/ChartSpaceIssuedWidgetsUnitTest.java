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
package io.github.carlos_emr.carlos.chartspace;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ChartSpaceIssuedWidgets}: the widget definitions a session's pages were
 * given, so that a widget box reads the definition it was built from (#6446 review).
 *
 * @since 2026-12-11
 */
@Tag("unit")
@DisplayName("ChartSpaceIssuedWidgets")
class ChartSpaceIssuedWidgetsUnitTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static ChartSpaceLayout layoutOf(Map<String, ChartSpaceWidget> widgets) {
        return new ChartSpaceLayout(ChartSpaceLayout.CURRENT_VERSION, "default", List.of(),
                List.copyOf(widgets.keySet()), List.of(), Map.of(), widgets);
    }

    private static ChartSpaceWidget latest(String code) {
        return new ChartSpaceWidget("latestResult", "FAKE " + code, Map.of("code", code));
    }

    @Test
    @DisplayName("should give each widget's key and hold its type and settings under it")
    void shouldHoldEachDefinition_underItsKey() throws Exception {
        MockHttpSession session = new MockHttpSession();
        Map<String, ChartSpaceWidget> widgets = new LinkedHashMap<>();
        widgets.put("w1", latest("ECG"));
        widgets.put("w2", latest("HOLT"));

        Map<String, String> keys = ChartSpaceIssuedWidgets.issue(session, layoutOf(widgets));

        assertThat(keys).containsExactly(Map.entry("w1", ChartSpaceWidgetKey.of(widgets.get("w1"))),
                Map.entry("w2", ChartSpaceWidgetKey.of(widgets.get("w2"))));
        ChartSpaceIssuedWidgets issued = ChartSpaceIssuedWidgets.of(session).orElseThrow();
        String held = issued.definition(keys.get("w1")).orElseThrow();
        assertThat(JSON.readTree(held)).isEqualTo(JSON.readTree("{\"type\":\"latestResult\",\"settings\":{\"code\":\"ECG\"}}"));
        assertThat(issued.size()).isEqualTo(2);
    }

    @Test
    @DisplayName("should keep what earlier pages were given when a later layout reuses an id")
    void shouldKeepEarlierDefinitions_whenALaterLayoutReusesAnId() {
        MockHttpSession session = new MockHttpSession();
        String bloodPressure = ChartSpaceIssuedWidgets.issue(session, layoutOf(Map.of("w1", latest("ECG")))).get("w1");

        String weight = ChartSpaceIssuedWidgets.issue(session, layoutOf(Map.of("w1", latest("HOLT")))).get("w1");

        ChartSpaceIssuedWidgets issued = ChartSpaceIssuedWidgets.of(session).orElseThrow();
        assertThat(weight).isNotEqualTo(bloodPressure);
        assertThat(issued.definition(bloodPressure)).isPresent();
        assertThat(issued.definition(weight)).isPresent();
    }

    @Test
    @DisplayName("should hold at most the limit, giving up the least recently used first")
    void shouldGiveUpTheLeastRecentlyUsed_whenFull() {
        MockHttpSession session = new MockHttpSession();
        String first = ChartSpaceIssuedWidgets.issue(session, layoutOf(Map.of("w1", latest("ECG")))).get("w1");
        String second = ChartSpaceIssuedWidgets.issue(session, layoutOf(Map.of("w1", latest("HOLT")))).get("w1");
        ChartSpaceIssuedWidgets issued = ChartSpaceIssuedWidgets.of(session).orElseThrow();
        // The first is read again, so the second is now the least recently used.
        assertThat(issued.definition(first)).isPresent();

        for (int n = 0; n < ChartSpaceIssuedWidgets.MAX_DEFINITIONS - 1; n++) {
            ChartSpaceIssuedWidgets.issue(session, layoutOf(Map.of("w1",
                    new ChartSpaceWidget("latestResult", "FAKE", Map.of("code", "FAKE" + n)))));
        }

        assertThat(issued.size()).isEqualTo(ChartSpaceIssuedWidgets.MAX_DEFINITIONS);
        assertThat(issued.definition(second)).isEmpty();
        assertThat(issued.definition(first)).isPresent();
    }

    @Test
    @DisplayName("should hold nothing for a layout without widgets, or a session that was given none")
    void shouldHoldNothing_withoutWidgets() {
        MockHttpSession session = new MockHttpSession();

        assertThat(ChartSpaceIssuedWidgets.issue(session, layoutOf(Map.of()))).isEmpty();
        assertThat(session.getAttribute(ChartSpaceIssuedWidgets.SESSION_ATTRIBUTE)).isNull();
        assertThat(ChartSpaceIssuedWidgets.of(session)).isEmpty();
        assertThat(ChartSpaceIssuedWidgets.of(null)).isEmpty();
    }

    @Test
    @DisplayName("should hold nothing for a session that ended while the request ran")
    void shouldHoldNothing_forAnInvalidatedSession() {
        HttpSession ended = mock(HttpSession.class);
        when(ended.getAttribute(ChartSpaceIssuedWidgets.SESSION_ATTRIBUTE)).thenThrow(new IllegalStateException("invalidated"));

        assertThat(ChartSpaceIssuedWidgets.of(ended)).isEmpty();
    }

    @Test
    @DisplayName("should survive the session being written out and read back")
    void shouldSurvive_sessionSerialization() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String key = ChartSpaceIssuedWidgets.issue(session, layoutOf(Map.of("w1", latest("ECG")))).get("w1");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(session.getAttribute(ChartSpaceIssuedWidgets.SESSION_ATTRIBUTE));
        }

        Object restored;
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            restored = in.readObject();
        }

        assertThat(restored).isInstanceOf(ChartSpaceIssuedWidgets.class);
        assertThat(((ChartSpaceIssuedWidgets) restored).definition(key)).isPresent();
    }

    @Test
    @DisplayName("should retain all keys when two threads issue widgets concurrently on a fresh session")
    void shouldRetainAllKeys_whenTwoThreadsIssueOnAFreshSession() throws Exception {
        MockHttpSession session = new MockHttpSession();
        var barrier = new java.util.concurrent.CyclicBarrier(2);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> {
                barrier.await(5, java.util.concurrent.TimeUnit.SECONDS);
                return ChartSpaceIssuedWidgets.issue(session, layoutOf(Map.of("w1", latest("ECG")))).get("w1");
            });
            var second = pool.submit(() -> {
                barrier.await(5, java.util.concurrent.TimeUnit.SECONDS);
                return ChartSpaceIssuedWidgets.issue(session, layoutOf(Map.of("w1", latest("HOLT")))).get("w1");
            });
            String firstKey = first.get(5, java.util.concurrent.TimeUnit.SECONDS);
            String secondKey = second.get(5, java.util.concurrent.TimeUnit.SECONDS);
            ChartSpaceIssuedWidgets issued = ChartSpaceIssuedWidgets.of(session).orElseThrow();
            assertThat(issued.definition(firstKey)).isPresent();
            assertThat(issued.definition(secondKey)).isPresent();
        }
    }
}
