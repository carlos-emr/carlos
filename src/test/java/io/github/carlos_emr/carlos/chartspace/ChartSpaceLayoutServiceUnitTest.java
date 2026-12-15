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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.commn.dao.ChartSpaceStoredLayoutDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.ChartSpaceStoredLayout;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.UserProperty;

/**
 * Unit tests for ChartSpace layouts (#4349): the presets ({@link ChartSpacePreset}) and which layout
 * a provider sees ({@link ChartSpaceLayoutService}): their customised layout, else their preset
 * choice, else the clinic's customised default, else the clinic's preset, else Family practice.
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
                    .containsExactly("familyPractice", "eyeCare", "cardiology");
            assertThat(ChartSpacePreset.DEFAULT).isEqualTo(ChartSpacePreset.FAMILY_PRACTICE);
        }

        @Test
        @DisplayName("should lay Family practice out as the legacy eChart's columns")
        void shouldLayFamilyPracticeOut_asTheLegacyEchart() {
            ChartSpaceLayout layout = ChartSpacePreset.FAMILY_PRACTICE.layout();
            assertThat(layout.left()).containsExactly("familyDoctor", "preventions", "ticklers", "messenger", "documents",
                    "labs", "hrm", "measurements", "consultations", "forms", "eforms");
            assertThat(layout.top()).containsExactly("socialHistory", "medicalHistory", "concerns", "reminders");
            assertThat(layout.right()).containsExactly("diseaseRegistry", "familyHistory", "allergies", "medications",
                    "otherMeds", "riskFactors", "unresolvedIssues", "resolvedIssues", "dsAlerts", "careTeam");
            assertThat(layout.boxes()).isEmpty();
            assertThat(layout.version()).isEqualTo(ChartSpaceLayout.CURRENT_VERSION);
            assertThat(layout.preset()).isEqualTo("familyPractice");
        }

        @Test
        @DisplayName("should put the cardiac tests first on the right in Cardiology, with the GP-only boxes off")
        void shouldPutCardiacTestsFirst_inCardiology() {
            ChartSpaceLayout layout = ChartSpacePreset.CARDIOLOGY.layout();
            assertThat(layout.right()).startsWith("w1", "w2", "w3", "w4", "w5", "w6", "w7", "diseaseRegistry");
            assertThat(layout.widgets().values()).extracting(ChartSpaceWidget::settings).containsExactly(
                    Map.of("mtype", "ECG"), Map.of("mtype", "ECHO"), Map.of("mtype", "EST"), Map.of("mtype", "SECHO"),
                    Map.of("mtype", "HOLT"), Map.of("mtype", "ANGIO"),
                    Map.of("mtypes", List.of("CAC", "CAROT", "ABI", "CMRI", "MIBI")));
            for (String id : List.of("preventions", "socialHistory", "medicalHistory", "concerns", "reminders", "allergies",
                    "careTeam")) {
                assertThat(layout.box(id).mode()).as(id).isEqualTo(ChartSpaceBoxMode.OFF);
            }
            assertThat(layout.box("reminders").mode()).as("reminders are not a cardiology box").isEqualTo(ChartSpaceBoxMode.OFF);
            assertThat(layout.box("w1").mode()).as("a test with no result follows the empty-box rule").isEqualTo(ChartSpaceBoxMode.AUTO);
        }

        @Test
        @DisplayName("should tuck Preventions into More boxes in Eye care")
        void shouldTuckPreventions_inEyeCare() {
            assertThat(ChartSpacePreset.EYE_CARE.layout().box("preventions").mode()).isEqualTo(ChartSpaceBoxMode.TUCK);
        }

        @Test
        @DisplayName("should place every built block exactly once in each preset, and only built blocks")
        void shouldPlaceEveryBuiltBlockOnce_inEachPreset() {
            for (ChartSpacePreset preset : ChartSpacePreset.values()) {
                ChartSpaceLayout layout = preset.layout();
                List<String> placed = Stream.of(layout.top(), layout.left(), layout.right())
                        .flatMap(List::stream).toList();
                assertThat(placed).as(preset.id()).doesNotHaveDuplicates()
                        .containsExactlyInAnyOrderElementsOf(Stream.concat(ChartSpaceTestBlocks.BUILT.stream(),
                                layout.widgets().keySet().stream()).toList());
                assertThat(layout.top()).as(preset.id()).hasSizeLessThanOrEqualTo(ChartSpaceLayoutValidator.TOP_MAX);
                if (layout.widgets().isEmpty()) {
                    // A preset with widgets is checked with the real widget types in ChartSpaceWidgetTypesUnitTest.
                    assertThat(ChartSpaceTestBlocks.validator().normalise(layout)).as(preset.id() + " is already valid")
                            .isEqualTo(layout);
                }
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

        private static final String CUSTOM = "{\"version\":2,\"preset\":\"eyeCare\",\"left\":[\"labs\"],"
                + "\"right\":[\"allergies\"],\"boxes\":{\"labs\":{\"rows\":9}}}";

        private UserPropertyDAO userProperties;
        private SystemPreferencesDao systemPreferences;
        private ChartSpaceStoredLayoutDao storedLayouts;
        private ChartSpaceLayoutService service;

        @BeforeEach
        void setUp() {
            userProperties = mock(UserPropertyDAO.class);
            systemPreferences = mock(SystemPreferencesDao.class);
            storedLayouts = mock(ChartSpaceStoredLayoutDao.class);
            service = new ChartSpaceLayoutService(userProperties, systemPreferences, storedLayouts,
                    ChartSpaceTestBlocks.validator());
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

        private ChartSpaceStoredLayout stored(String scope, String json) {
            ChartSpaceStoredLayout row = mock(ChartSpaceStoredLayout.class);
            when(row.getScope()).thenReturn(scope);
            when(row.getLayoutJson()).thenReturn(json);
            return row;
        }

        @Test
        @DisplayName("should use the provider's customised layout over every other level")
        void shouldUseProviderCustomisedLayout_overEveryOtherLevel() {
            ChartSpaceStoredLayout row1 = stored("provider", CUSTOM);
            when(storedLayouts.findProvider("999998")).thenReturn(row1);
            providerHas("familyPractice");
            ChartSpaceStoredLayout row2 = stored("clinic", CUSTOM);
            when(storedLayouts.findClinic()).thenReturn(row2);
            clinicHas("familyPractice");

            ChartSpaceLayoutService.Resolved resolved = service.resolve("999998");

            assertThat(resolved.source()).isEqualTo(ChartSpaceLayoutService.Source.PROVIDER);
            assertThat(resolved.customised()).isTrue();
            assertThat(resolved.preset()).isEqualTo(ChartSpacePreset.EYE_CARE);
            assertThat(resolved.layout().left()).containsExactly("labs");
            assertThat(resolved.layout().box("labs").rows()).isEqualTo(9);
        }

        @Test
        @DisplayName("should version a layout by what is stored, so another window's save changes it")
        void shouldChangeVersion_whenTheStoredLayoutOrChoiceChanges() {
            assertThat(service.providerVersion("999998")).as("nothing of their own").isEmpty();
            assertThat(service.clinicVersion()).as("nothing stored for the clinic").isEmpty();

            ChartSpaceStoredLayout first = stored("provider", CUSTOM);
            when(storedLayouts.findProvider("999998")).thenReturn(first);
            String saved = service.providerVersion("999998");
            assertThat(saved).hasSize(32).isEqualTo(service.providerVersion("999998"));

            ChartSpaceStoredLayout second = stored("provider", CUSTOM.replace("\"rows\":9", "\"rows\":8"));
            when(storedLayouts.findProvider("999998")).thenReturn(second);
            assertThat(service.providerVersion("999998")).as("saved again in the same second").isNotEqualTo(saved);

            when(storedLayouts.findProvider("999998")).thenReturn(null);
            providerHas("eyeCare");
            assertThat(service.providerVersion("999998")).as("a preset chosen elsewhere").isNotEmpty();

            clinicHas("cardiology");
            String clinicPreset = service.clinicVersion();
            ChartSpaceStoredLayout clinic = stored("clinic", CUSTOM);
            when(storedLayouts.findClinic()).thenReturn(clinic);
            assertThat(service.clinicVersion()).isNotEmpty().isNotEqualTo(clinicPreset);
            assertThat(service.versions("999998"))
                    .isEqualTo(new ChartSpaceLayoutService.Versions(service.providerVersion("999998"), service.clinicVersion()));
        }

        @Test
        @DisplayName("should give no version or choice for a missing provider, and show a preset unchanged")
        void shouldGiveNoVersion_forMissingProvider() {
            assertThat(service.providerVersion(null)).isEmpty();
            assertThat(service.providerVersion(" ")).isEmpty();
            assertThat(service.providerChoice(" ")).isEmpty();
            assertThat(service.providerChoice("999998")).as("nothing stored").isEmpty();
            providerHas("eyeCare");
            assertThat(service.providerChoice("999998")).contains(ChartSpacePreset.EYE_CARE);
            assertThat(service.presetLayout(ChartSpacePreset.EYE_CARE).left())
                    .isEqualTo(ChartSpacePreset.EYE_CARE.layout().left());
        }

        @Test
        @DisplayName("should use the provider's preset choice over the clinic's customised layout")
        void shouldUseProviderChoice_overClinicCustomisedLayout() {
            providerHas("eyeCare");
            ChartSpaceStoredLayout row3 = stored("clinic", CUSTOM);
            when(storedLayouts.findClinic()).thenReturn(row3);

            ChartSpaceLayoutService.Resolved resolved = service.resolve("999998");

            assertThat(resolved).isEqualTo(new ChartSpaceLayoutService.Resolved(ChartSpacePreset.EYE_CARE.layout(),
                    ChartSpaceLayoutService.Source.PROVIDER, false));
        }

        @Test
        @DisplayName("should use the clinic's customised layout over the clinic's preset choice")
        void shouldUseClinicCustomisedLayout_overClinicPreset() {
            ChartSpaceStoredLayout row4 = stored("clinic", CUSTOM);
            when(storedLayouts.findClinic()).thenReturn(row4);
            clinicHas("familyPractice");

            ChartSpaceLayoutService.Resolved resolved = service.resolve("999998");

            assertThat(resolved.source()).isEqualTo(ChartSpaceLayoutService.Source.CLINIC);
            assertThat(resolved.customised()).isTrue();
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "unknown"})
        @DisplayName("should fall back to the clinic's preset when the provider chose none or a value is unknown")
        void shouldUseClinicDefault_whenProviderChoiceBlankOrUnknown(String stored) {
            providerHas(stored);
            clinicHas("eyeCare");

            assertThat(service.resolve("999998")).isEqualTo(new ChartSpaceLayoutService.Resolved(
                    ChartSpacePreset.EYE_CARE.layout(), ChartSpaceLayoutService.Source.CLINIC, false));
        }

        @ParameterizedTest
        @ValueSource(strings = {"not json", "{\"version\":1,\"right\":[\"labs\"]}", "[]"})
        @DisplayName("should skip a stored layout that is not valid and use the next level")
        void shouldSkipInvalidStoredLayout_andUseNextLevel(String json) {
            ChartSpaceStoredLayout row5 = stored("provider", json);
            when(storedLayouts.findProvider("999998")).thenReturn(row5);
            ChartSpaceStoredLayout row6 = stored("clinic", json);
            when(storedLayouts.findClinic()).thenReturn(row6);
            clinicHas("eyeCare");

            assertThat(service.resolve("999998")).isEqualTo(new ChartSpaceLayoutService.Resolved(
                    ChartSpacePreset.EYE_CARE.layout(), ChartSpaceLayoutService.Source.CLINIC, false, true));
        }

        @Test
        @DisplayName("should use Family practice when neither the provider nor the clinic chose a valid layout")
        void shouldUseBuiltInDefault_whenNothingValidIsStored() {
            clinicHas("not-a-layout");

            assertThat(service.resolve("999998")).isEqualTo(new ChartSpaceLayoutService.Resolved(
                    ChartSpacePreset.FAMILY_PRACTICE.layout(), ChartSpaceLayoutService.Source.BUILT_IN, false));
            assertThat(service.clinicDefault().storedInvalid()).isTrue();
            assertThat(service.clinicDefault().chosen()).isFalse();
        }

        @Test
        @DisplayName("should never look up a provider's own layout without a provider")
        void shouldSkipProviderLevels_withoutProvider() {
            assertThat(service.resolve(" ").source()).isEqualTo(ChartSpaceLayoutService.Source.BUILT_IN);
            verify(storedLayouts, never()).findProvider(anyString());
        }

        @Test
        @DisplayName("should store a known preset id and a blank for the clinic default")
        void shouldStoreKnownIdOrBlank_forLayoutChoice() {
            assertThat(service.saveProviderChoice("999998", "eyeCare")).isTrue();
            verify(userProperties).saveProp("999998", ChartSpaceLayoutService.PROVIDER_PROPERTY, "eyeCare");

            assertThat(service.saveProviderChoice("999998", "")).isTrue();
            verify(userProperties).saveProp("999998", ChartSpaceLayoutService.PROVIDER_PROPERTY, "");
        }

        @Test
        @DisplayName("should remove the provider's customised layout when they choose a different preset")
        void shouldRemoveCustomisedLayout_whenProviderChoiceChanges() {
            providerHas("familyPractice");

            service.saveProviderChoice("999998", "eyeCare");

            verify(storedLayouts).deleteProvider("999998");
        }

        @Test
        @DisplayName("should keep the provider's customised layout when Preferences is saved with the same choice")
        void shouldKeepCustomisedLayout_whenProviderChoiceUnchanged() {
            providerHas("eyeCare");

            service.saveProviderChoice("999998", "eyeCare");

            verify(storedLayouts, never()).deleteProvider(anyString());
        }

        @Test
        @DisplayName("should store the preset and remove the customised layout when switched from the editor, even unchanged")
        void shouldStorePresetAndRemoveLayout_whenAppliedFromEditor() {
            providerHas("cardiology");

            service.applyProviderPreset("999998", ChartSpacePreset.CARDIOLOGY);

            verify(userProperties).saveProp("999998", ChartSpaceLayoutService.PROVIDER_PROPERTY, "cardiology");
            verify(storedLayouts).deleteProvider("999998");
        }

        @Test
        @DisplayName("should ignore an unknown id and an absent field rather than store them")
        void shouldIgnoreChoice_whenUnknownOrAbsent() {
            assertThat(service.saveProviderChoice("999998", "<script>")).isFalse();
            assertThat(service.saveProviderChoice("999998", null)).isFalse();
            verify(userProperties, never()).saveProp(anyString(), anyString(), anyString());
            verify(storedLayouts, never()).deleteProvider(anyString());
        }

        @Test
        @DisplayName("should store a provider's layout as the validator wrote it, never as submitted")
        void shouldStoreValidatedLayout_forProvider() {
            assertThat(service.saveProviderLayout("999998",
                    "{\"version\":2,\"left\":[\"labs\",\"x<script>\"],\"boxes\":{\"labs\":{\"color\":\"#ABCDEF\"}}}"))
                    .isPresent();

            ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
            verify(storedLayouts).saveProvider(org.mockito.ArgumentMatchers.eq("999998"), json.capture());
            assertThat(json.getValue()).doesNotContain("<script>").contains("\"color\":\"#abcdef\"");
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"{", "{\"version\":3}"})
        @DisplayName("should store nothing when a submitted layout is refused")
        void shouldStoreNothing_whenLayoutRefused(String json) {
            assertThat(service.saveProviderLayout("999998", json)).isEmpty();
            assertThat(service.saveClinicLayout(json, "999998")).isEmpty();
            verify(storedLayouts, never()).saveProvider(anyString(), anyString());
            verify(storedLayouts, never()).saveClinic(anyString(), anyString());
        }

        @Test
        void shouldProtectOnlyAffectedScope_whenStoredWidgetIsUnavailable() {
            String unavailable = """
                    {"version":2,"widgets":{"w1":{"type":"futureWidget","settings":{"future":1}}},"left":["w1"]}
                    """;
            ChartSpaceStoredLayout provider = stored("provider", unavailable);
            when(storedLayouts.findProvider("999998")).thenReturn(provider);
            assertThat(service.resolve("999998").unavailable()).isTrue();
            assertThat(service.saveProviderLayout("999998", CUSTOM)).isEmpty();
            verify(storedLayouts, never()).saveProvider(anyString(), anyString());
            assertThat(service.saveClinicLayout(CUSTOM, "999998")).isPresent();

            ChartSpaceStoredLayout clinic = stored("clinic", unavailable);
            when(storedLayouts.findClinic()).thenReturn(clinic);
            assertThat(service.saveClinicLayout(CUSTOM, "999998")).isEmpty();
            verify(storedLayouts).saveClinic(anyString(), anyString());
        }

        @Test
        void shouldAllowNormalEdits_whenStoredWidgetsAreSupported() {
            ChartSpaceStoredLayout row = stored("provider", CUSTOM);
            when(storedLayouts.findProvider("999998")).thenReturn(row);
            assertThat(service.resolve("999998").unavailable()).isFalse();
            assertThat(service.saveProviderLayout("999998", CUSTOM)).isPresent();
            verify(storedLayouts).saveProvider(org.mockito.ArgumentMatchers.eq("999998"), anyString());
        }

        @Test
        void shouldWarnAndKeepNewerLayout_whenProviderPresetIsUsedAsFallback() {
            ChartSpaceStoredLayout row = stored("provider", "{\"version\":3}");
            when(storedLayouts.findProvider("999998")).thenReturn(row);
            providerHas("eyeCare");
            assertThat(service.resolve("999998").unavailable()).isTrue();
            assertThat(service.saveProviderLayout("999998", CUSTOM)).isEmpty();
            verify(storedLayouts, never()).saveProvider(anyString(), anyString());
        }

        @Test
        void shouldKeepStoredData_whenSubmittedWidgetCannotBeUsed() {
            String bad = """
                    {"version":2,"widgets":{"w7":{"type":"unavailable"}}}
                    """;
            assertThat(service.checkLayout(bad)).isEmpty();
            assertThat(service.saveProviderLayout("999998", bad)).isEmpty();
            assertThat(service.saveClinicLayout(bad, "999998")).isEmpty();
            verify(storedLayouts, never()).saveProvider(anyString(), anyString());
            verify(storedLayouts, never()).saveClinic(anyString(), anyString());
        }

        @Test
        @DisplayName("should store the clinic layout with the administrator who saved it")
        void shouldStoreClinicLayout_withAdministrator() {
            assertThat(service.saveClinicLayout(CUSTOM, "999998")).isPresent();

            verify(storedLayouts).saveClinic(anyString(), org.mockito.ArgumentMatchers.eq("999998"));
        }

        @Test
        @DisplayName("should remove only the requested layout on reset")
        void shouldRemoveOnlyRequestedLayout_onReset() {
            service.resetProviderLayout("999998");
            verify(storedLayouts).deleteProvider("999998");
            verify(storedLayouts, never()).deleteClinic();

            service.resetClinicLayout();
            verify(storedLayouts).deleteClinic();
        }
    }
}
