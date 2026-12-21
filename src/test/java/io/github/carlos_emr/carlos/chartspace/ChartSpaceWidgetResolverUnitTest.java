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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ChartSpaceWidgetResolver}: a widget box reads the definition it was built
 * from, never another widget that has its id (#6446 review). The test widget type takes the codes
 * ECG (standing in for Blood pressure) and HOLT (Weight).
 *
 * @since 2026-12-11
 */
@Tag("unit")
@DisplayName("ChartSpaceWidgetResolver")
class ChartSpaceWidgetResolverUnitTest {

    private static final ChartSpaceWidget BLOOD_PRESSURE = new ChartSpaceWidget("latestResult", "Blood pressure", Map.of("code", "ECG"));
    private static final ChartSpaceWidget WEIGHT = new ChartSpaceWidget("latestResult", "Weight", Map.of("code", "HOLT"));

    private ChartSpaceLayoutService layouts;
    private ChartSpaceLayoutValidator validator;
    private ChartSpaceWidgetResolver resolver;
    private MockHttpSession session;

    @BeforeEach
    void setUp() {
        layouts = mock(ChartSpaceLayoutService.class);
        validator = new ChartSpaceLayoutValidator(ChartSpaceTestBlocks.resolver(),
                List.of(ChartSpaceTestBlocks.widgetType("latestResult", false)));
        resolver = new ChartSpaceWidgetResolver(layouts, validator);
        session = new MockHttpSession();
    }

    private static ChartSpaceLayout layoutWith(ChartSpaceWidget w1) {
        return new ChartSpaceLayout(ChartSpaceLayout.CURRENT_VERSION, "default", List.of(), List.of("w1"), List.of(),
                Map.of(), Map.of("w1", w1));
    }

    /** The provider's saved layout holds {@code w1}. */
    private void saved(ChartSpaceWidget w1) {
        when(layouts.resolve("999998")).thenReturn(new ChartSpaceLayoutService.Resolved(layoutWith(w1),
                ChartSpaceLayoutService.Source.PROVIDER, true));
    }

    private BiFunction<String, String, Optional<ChartSpaceWidgetResolver.Found>> finder() {
        return resolver.finder("999998", ChartSpaceIssuedWidgets.of(session).orElse(null));
    }

    @Test
    @DisplayName("should read the widget kept for one chart under a reused id, not the saved widget of that id")
    void shouldReadTheKeptWidget_whenItsIdIsReusedInTheSavedLayout() {
        saved(BLOOD_PRESSURE);
        // The template editor checked a layout for one chart that gives w1 to Weight.
        String weight = ChartSpaceIssuedWidgets.issue(session, layoutWith(WEIGHT)).get("w1");

        Optional<ChartSpaceWidgetResolver.Found> found = finder().apply("w1", weight);

        assertThat(found).isPresent();
        assertThat(found.get().widget().settings()).isEqualTo(Map.of("code", "HOLT"));
        assertThat(found.get().type().typeId()).isEqualTo("latestResult");
        verify(layouts, never()).resolve(anyString());
    }

    @Test
    @DisplayName("should keep reading what a window was given after another window saved another widget under its id")
    void shouldReadTheIssuedWidget_afterTheSavedLayoutChanged() {
        String bloodPressure = ChartSpaceIssuedWidgets.issue(session, layoutWith(BLOOD_PRESSURE)).get("w1");
        saved(WEIGHT);

        assertThat(finder().apply("w1", bloodPressure)).get()
                .extracting(found -> found.widget().settings()).isEqualTo(Map.of("code", "ECG"));
    }

    @Test
    @DisplayName("should read the saved widget whose key is sent when the session holds none")
    void shouldReadTheSavedWidget_whenTheSessionHoldsNone() {
        saved(BLOOD_PRESSURE);

        assertThat(finder().apply("w1", ChartSpaceWidgetKey.of(BLOOD_PRESSURE))).get()
                .extracting(found -> found.widget().settings()).isEqualTo(Map.of("code", "ECG"));
    }

    @Test
    @DisplayName("should find nothing, never the saved widget of that id, for a key neither the session nor the layout has")
    void shouldFindNothing_forAKeyOfAnotherWidget() {
        saved(BLOOD_PRESSURE);

        assertThat(finder().apply("w1", ChartSpaceWidgetKey.of(WEIGHT))).isEmpty();
        assertThat(finder().apply("w1", null)).as("no key: the id alone names nothing").isEmpty();
    }

    @Test
    @DisplayName("should check a held definition again, and not read one that no longer validates")
    void shouldFindNothing_whenAHeldDefinitionNoLongerValidates() {
        saved(BLOOD_PRESSURE);
        ChartSpaceWidget retired = new ChartSpaceWidget("latestResult", "FAKE", Map.of("code", "RETIRED"));
        String key = ChartSpaceIssuedWidgets.issue(session, layoutWith(retired)).get("w1");

        assertThat(finder().apply("w1", key)).isEmpty();
    }

    @Test
    @DisplayName("should look nothing up for an id that is not a widget id or a key that is not well formed")
    void shouldLookNothingUp_forMalformedInput() {
        saved(BLOOD_PRESSURE);
        BiFunction<String, String, Optional<ChartSpaceWidgetResolver.Found>> finder = finder();

        assertThat(finder.apply("allergies", ChartSpaceWidgetKey.of(BLOOD_PRESSURE))).isEmpty();
        assertThat(finder.apply(null, ChartSpaceWidgetKey.of(BLOOD_PRESSURE))).isEmpty();
        assertThat(finder.apply("w1", "not-a-key")).isEmpty();
        verify(layouts, never()).resolve(anyString());
    }

    @Test
    @DisplayName("should resolve the saved layout at most once for every widget of a request")
    void shouldResolveTheLayoutOnce_forEveryWidgetOfARequest() {
        saved(BLOOD_PRESSURE);
        BiFunction<String, String, Optional<ChartSpaceWidgetResolver.Found>> finder = finder();

        finder.apply("w1", ChartSpaceWidgetKey.of(BLOOD_PRESSURE));
        finder.apply("w2", ChartSpaceWidgetKey.of(WEIGHT));
        finder.apply("w3", ChartSpaceWidgetKey.of(BLOOD_PRESSURE));

        verify(layouts, times(1)).resolve("999998");
    }

    @Test
    @DisplayName("should tell a widget id from a block id")
    void shouldTellWidgetIds_fromOtherIds() {
        assertThat(ChartSpaceWidgetResolver.isWidgetId("w1")).isTrue();
        assertThat(ChartSpaceWidgetResolver.isWidgetId("w123456")).isTrue();
        assertThat(ChartSpaceWidgetResolver.isWidgetId("w0")).isFalse();
        assertThat(ChartSpaceWidgetResolver.isWidgetId("allergies")).isFalse();
        assertThat(ChartSpaceWidgetResolver.isWidgetId(null)).isFalse();
    }
}
