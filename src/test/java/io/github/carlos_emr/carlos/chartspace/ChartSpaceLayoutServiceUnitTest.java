/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.UserProperty;

/**
 * Unit tests for ChartSpace layouts (#4349): the presets ({@link ChartSpacePreset}) and which one a
 * provider sees ({@link ChartSpaceLayoutService}): their choice, else the clinic default, else
 * Family practice.
 *
 * @since 2026-11-30
 */
@Tag("unit")
@DisplayName("ChartSpace layouts")
class ChartSpaceLayoutServiceUnitTest {

    @Nested
    @DisplayName("presets")
    class Presets {

        @Test
        @DisplayName("should keep the stored ids stable, with Family practice the default")
        void shouldKeepStoredIdsStable_withFamilyPracticeDefault() {
            assertThat(Stream.of(ChartSpacePreset.values()).map(ChartSpacePreset::id))
                    .containsExactly("familyPractice", "eyeCare");
            assertThat(ChartSpacePreset.DEFAULT).isEqualTo(ChartSpacePreset.FAMILY_PRACTICE);
        }

        @Test
        @DisplayName("should lay Family practice out as the legacy eChart's columns")
        void shouldLayFamilyPracticeOut_asTheLegacyEchart() {
            ChartSpaceLayout layout = ChartSpacePreset.FAMILY_PRACTICE.layout();
            assertThat(layout.left()).containsExactly("preventions", "ticklers", "documents", "labs", "measurements",
                    "consultations", "forms", "eforms");
            assertThat(layout.right()).containsExactly("allergies", "medications");
            assertThat(layout.version()).isEqualTo(ChartSpaceLayout.CURRENT_VERSION);
        }

        @Test
        @DisplayName("should place every built block exactly once in each preset, and only built blocks")
        void shouldPlaceEveryBuiltBlockOnce_inEachPreset() {
            Set<String> built = Set.of(AllergyBlockLoader.BLOCK_ID, MedicationBlockLoader.BLOCK_ID,
                    PreventionBlockLoader.BLOCK_ID, DocumentBlockLoader.BLOCK_ID, LabBlockLoader.BLOCK_ID,
                    TicklerBlockLoader.BLOCK_ID, MeasurementBlockLoader.BLOCK_ID, ConsultationBlockLoader.BLOCK_ID,
                    FormBlockLoader.BLOCK_ID, EFormBlockLoader.BLOCK_ID);
            for (ChartSpacePreset preset : ChartSpacePreset.values()) {
                ChartSpaceLayout layout = preset.layout();
                List<String> placed = Stream.of(layout.top(), layout.left(), layout.right(), layout.hidden())
                        .flatMap(List::stream).toList();
                assertThat(placed).as(preset.id()).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(built);
                assertThat(layout.top()).as(preset.id()).hasSizeLessThanOrEqualTo(4);
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"en", "es", "fr", "pl", "pt_BR"})
        @DisplayName("should name every preset in every resource bundle")
        void shouldNameEveryPreset_inEveryBundle(String locale) throws IOException {
            Properties bundle = new Properties();
            try (InputStream in = getClass().getClassLoader()
                    .getResourceAsStream("oscarResources_" + locale + ".properties")) {
                assertThat(in).as(locale).isNotNull();
                bundle.load(in);
            }
            for (ChartSpacePreset preset : ChartSpacePreset.values()) {
                assertThat(bundle.getProperty(preset.labelKey())).as(locale + " " + preset.labelKey()).isNotBlank();
            }
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"FamilyPractice", "family practice", "constructor", "../eyeCare"})
        @DisplayName("should find no preset for a missing or differently spelled id")
        void shouldFindNoPreset_forUnknownId(String id) {
            assertThat(ChartSpacePreset.fromId(id)).isEmpty();
        }

        @Test
        @DisplayName("should find a preset by its exact id, ignoring surrounding blanks")
        void shouldFindPreset_byExactId() {
            assertThat(ChartSpacePreset.fromId(" eyeCare ")).contains(ChartSpacePreset.EYE_CARE);
        }
    }

    @Nested
    @DisplayName("resolution and saving")
    class Resolution {

        private UserPropertyDAO userProperties;
        private SystemPreferencesDao systemPreferences;
        private ChartSpaceLayoutService service;

        @BeforeEach
        void setUp() {
            userProperties = mock(UserPropertyDAO.class);
            systemPreferences = mock(SystemPreferencesDao.class);
            service = new ChartSpaceLayoutService(userProperties, systemPreferences);
        }

        private void providerHas(String value) {
            UserProperty property = new UserProperty();
            property.setValue(value);
            when(userProperties.getProp("999998", ChartSpaceLayoutService.PROVIDER_PROPERTY)).thenReturn(property);
        }

        private void clinicHas(String value) {
            when(systemPreferences.findPreferenceByName(SystemPreferences.CHARTSPACE_PREFERENCE_KEYS.chartspace_default_layout))
                    .thenReturn(new SystemPreferences("chartspace_default_layout", value));
        }

        @Test
        @DisplayName("should use the provider's own choice over the clinic default")
        void shouldUseProviderChoice_overClinicDefault() {
            providerHas("eyeCare");
            clinicHas("familyPractice");

            assertThat(service.resolve("999998")).isEqualTo(
                    new ChartSpaceLayoutService.Resolved(ChartSpacePreset.EYE_CARE, ChartSpaceLayoutService.Source.PROVIDER));
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "unknown"})
        @DisplayName("should fall back to the clinic default when the provider chose none or a value is unknown")
        void shouldUseClinicDefault_whenProviderChoiceBlankOrUnknown(String stored) {
            providerHas(stored);
            clinicHas("eyeCare");

            assertThat(service.resolve("999998")).isEqualTo(
                    new ChartSpaceLayoutService.Resolved(ChartSpacePreset.EYE_CARE, ChartSpaceLayoutService.Source.CLINIC));
        }

        @Test
        @DisplayName("should use Family practice when neither the provider nor the clinic chose a valid layout")
        void shouldUseBuiltInDefault_whenNothingValidIsStored() {
            clinicHas("not-a-layout");

            assertThat(service.resolve("999998")).isEqualTo(new ChartSpaceLayoutService.Resolved(
                    ChartSpacePreset.FAMILY_PRACTICE, ChartSpaceLayoutService.Source.BUILT_IN));
            assertThat(service.clinicDefault().storedInvalid()).isTrue();
            assertThat(service.clinicDefault().chosen()).isFalse();
        }

        @Test
        @DisplayName("should store a known preset id and a blank for the clinic default")
        void shouldStoreKnownIdOrBlank() {
            assertThat(service.saveProviderChoice("999998", "eyeCare")).isTrue();
            verify(userProperties).saveProp("999998", ChartSpaceLayoutService.PROVIDER_PROPERTY, "eyeCare");

            assertThat(service.saveProviderChoice("999998", "")).isTrue();
            verify(userProperties).saveProp("999998", ChartSpaceLayoutService.PROVIDER_PROPERTY, "");
        }

        @Test
        @DisplayName("should ignore an unknown id and an absent field rather than store them")
        void shouldIgnoreUnknownOrAbsentChoice() {
            assertThat(service.saveProviderChoice("999998", "<script>")).isFalse();
            assertThat(service.saveProviderChoice("999998", null)).isFalse();
            verify(userProperties, never()).saveProp(anyString(), anyString(), anyString());
        }
    }
}
