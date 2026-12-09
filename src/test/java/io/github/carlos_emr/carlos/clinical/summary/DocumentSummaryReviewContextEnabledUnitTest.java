/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.Properties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

/**
 * The reviewed document route's on switch, {@link DocumentSummaryReviewContext#enabled()}: every route operation
 * answers 404 unless it is true. It needs all four settings, exactly: the review switch, the Canadian region, the
 * document summary switch and the generation switch. Until this class the action tests mocked the context, so
 * nothing ran the real method (review SHOULD 6; local-route design v2 §3, "real tests of load").
 *
 * @since 2026-12-04
 */
@Tag("unit")
class DocumentSummaryReviewContextEnabledUnitTest extends CarlosUnitTestBase {
    private static final String[] SWITCHES = {
        DocumentSummaryReviewSession.ENABLED,
        DocumentSummaryService.ENABLED_PROPERTY,
        ClinicalSummaryGenerationService.ENABLED_PROPERTY,
    };
    private final CarlosProperties properties = mock(CarlosProperties.class);
    private final Properties settings = new Properties();
    private MockedStatic<CarlosProperties> carlosProperties;

    @BeforeEach
    void setUp() {
        carlosProperties = mockStatic(CarlosProperties.class);
        carlosProperties.when(CarlosProperties::getInstance).thenReturn(properties);
        when(properties.getProperty(anyString(), anyString()))
                .thenAnswer(call -> settings.getProperty(call.getArgument(0), call.getArgument(1)));
        for (String key : SWITCHES) settings.setProperty(key, "true");
        settings.setProperty(DocumentSummaryReviewSession.REGION, "CA");
    }

    @AfterEach
    void tearDown() {
        carlosProperties.close();
    }

    @Test
    void shouldBeOn_whenAllFourSettingsAreSet() {
        assertThat(DocumentSummaryReviewContext.enabled()).isTrue();
    }

    @Test
    void shouldBeOff_forAFreshInstallWithNoSettings() {
        settings.clear();
        assertThat(DocumentSummaryReviewContext.enabled()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        DocumentSummaryReviewSession.ENABLED,
        DocumentSummaryService.ENABLED_PROPERTY,
        ClinicalSummaryGenerationService.ENABLED_PROPERTY,
    })
    void shouldBeOff_whenAnyOneSwitchIsMissingOrNotExactlyTrue(String key) {
        settings.remove(key);
        assertThat(DocumentSummaryReviewContext.enabled()).as("%s missing", key).isFalse();
        for (String value : new String[] {"false", "TRUE", "yes", "1", " true"}) {
            settings.setProperty(key, value);
            assertThat(DocumentSummaryReviewContext.enabled()).as("%s=%s", key, value).isFalse();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "ca", "US", "ON", "CA "})
    void shouldBeOff_withAnyRegionButExactlyCa(String region) {
        settings.setProperty(DocumentSummaryReviewSession.REGION, region);
        assertThat(DocumentSummaryReviewContext.enabled()).isFalse();
        settings.remove(DocumentSummaryReviewSession.REGION);
        assertThat(DocumentSummaryReviewContext.enabled()).isFalse();
    }
}
