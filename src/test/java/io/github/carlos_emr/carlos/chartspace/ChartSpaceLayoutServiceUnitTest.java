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
                    "labs", "hrm", "measurements", "consultations", "econsults", "forms", "eforms");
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

        /** The provider's stored layout as both a plain read and the locked read of a guarded write find it. */
        private void providerRow(String json) {
            ChartSpaceStoredLayout row = json == null ? null : stored("provider", json);
            when(storedLayouts.findProvider("999998")).thenReturn(row);
            when(storedLayouts.lockProvider("999998")).thenReturn(json);
        }

        /** The clinic's stored layout, as {@link #providerRow}. */
        private void clinicRow(String json) {
            ChartSpaceStoredLayout row = json == null ? null : stored("clinic", json);
            when(storedLayouts.findClinic()).thenReturn(row);
            when(storedLayouts.lockClinic()).thenReturn(json);
        }

        private ChartSpaceLayoutService.Versions versions() {
            return service.resolve("999998").versions();
        }

        private static ChartSpaceLayoutService.Resolved withoutVersions(ChartSpaceLayoutService.Resolved resolved) {
            return new ChartSpaceLayoutService.Resolved(resolved.layout(), resolved.source(), resolved.customised(),
                    resolved.unavailable());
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
            assertThat(versions()).as("nothing stored for either").isEqualTo(ChartSpaceLayoutService.Versions.NONE);

            providerRow(CUSTOM);
            String saved = versions().provider();
            assertThat(saved).hasSize(32).isEqualTo(versions().provider());

            providerRow(CUSTOM.replace("\"rows\":9", "\"rows\":8"));
            assertThat(versions().provider()).as("saved again in the same second").isNotEqualTo(saved);

            providerRow(null);
            providerHas("eyeCare");
            assertThat(versions().provider()).as("a preset chosen elsewhere").isNotEmpty();

            clinicHas("cardiology");
            String clinicPreset = versions().clinic();
            clinicRow(CUSTOM);
            assertThat(versions().clinic()).isNotEmpty().isNotEqualTo(clinicPreset);
        }

        @Test
        @DisplayName("should read the layout and its versions once each, so the two always belong together")
        void shouldPairLayoutAndVersions_fromOneRead() {
            ChartSpaceStoredLayout first = stored("provider", CUSTOM);
            ChartSpaceStoredLayout second = stored("provider", CUSTOM.replace("\"rows\":9", "\"rows\":8"));
            // Another window saves between two reads: a second read would see its layout.
            when(storedLayouts.findProvider("999998")).thenReturn(first, second);

            ChartSpaceLayoutService.Resolved resolved = service.resolve("999998");

            providerRow(CUSTOM);
            assertThat(resolved.layout().box("labs").rows()).isEqualTo(9);
            assertThat(resolved.versions().provider()).as("the version of the layout read, not of the newer one")
                    .isEqualTo(versions().provider());
        }

        @Test
        @DisplayName("should give no version or choice for a missing provider, and show a preset unchanged")
        void shouldGiveNoVersion_forMissingProvider() {
            assertThat(service.resolve(null).versions().provider()).isEmpty();
            assertThat(service.resolve(" ").versions().provider()).isEmpty();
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

            assertThat(withoutVersions(resolved)).isEqualTo(new ChartSpaceLayoutService.Resolved(ChartSpacePreset.EYE_CARE.layout(),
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

            assertThat(withoutVersions(service.resolve("999998"))).isEqualTo(new ChartSpaceLayoutService.Resolved(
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

            assertThat(withoutVersions(service.resolve("999998"))).isEqualTo(new ChartSpaceLayoutService.Resolved(
                    ChartSpacePreset.EYE_CARE.layout(), ChartSpaceLayoutService.Source.CLINIC, false, true));
        }

        @Test
        @DisplayName("should use Family practice when neither the provider nor the clinic chose a valid layout")
        void shouldUseBuiltInDefault_whenNothingValidIsStored() {
            clinicHas("not-a-layout");

            assertThat(withoutVersions(service.resolve("999998"))).isEqualTo(new ChartSpaceLayoutService.Resolved(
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
            String basedOn = versions().provider();

            var written = service.applyProviderPreset("999998", ChartSpacePreset.CARDIOLOGY, basedOn);

            assertThat(written.status()).isEqualTo(ChartSpaceLayoutService.WriteStatus.STORED);
            verify(storedLayouts).lockProvider("999998");
            verify(userProperties).saveProp("999998", ChartSpaceLayoutService.PROVIDER_PROPERTY, "cardiology");
            verify(storedLayouts).deleteProvider("999998");
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = "older")
        @DisplayName("should neither switch preset nor reset from a page based on another version, or on none")
        void shouldRefusePresetAndReset_whenBasedOnAnotherVersion(String basedOn) {
            providerRow(CUSTOM);

            var preset = service.applyProviderPreset("999998", ChartSpacePreset.CARDIOLOGY, basedOn);
            var reset = service.resetProviderLayout("999998", basedOn);

            assertThat(preset.status()).isEqualTo(ChartSpaceLayoutService.WriteStatus.CONFLICT);
            assertThat(reset.status()).isEqualTo(ChartSpaceLayoutService.WriteStatus.CONFLICT);
            assertThat(reset.now().versions().provider()).as("what is stored now").isEqualTo(versions().provider());
            verify(userProperties, never()).saveProp(anyString(), anyString(), anyString());
            verify(storedLayouts, never()).deleteProvider(anyString());
        }

        @Test
        @DisplayName("should lock the provider before checking, so a concurrent write is seen or waits")
        void shouldLockBeforeComparing_forEveryProviderWrite() {
            providerRow(CUSTOM);
            String basedOn = versions().provider();
            var order = org.mockito.Mockito.inOrder(storedLayouts, userProperties);

            service.saveProviderLayout("999998", CUSTOM, basedOn, "");

            order.verify(storedLayouts).lockProvider("999998");
            order.verify(userProperties).getProp("999998", ChartSpaceLayoutService.PROVIDER_PROPERTY);
            order.verify(storedLayouts).saveProvider(org.mockito.ArgumentMatchers.eq("999998"), anyString());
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
        @DisplayName("should store a provider's first layout as the validator wrote it, with an insert, never as submitted")
        void shouldStoreValidatedLayout_forProvider() {
            assertThat(service.saveProviderLayout("999998",
                    "{\"version\":2,\"left\":[\"labs\",\"x<script>\"],\"boxes\":{\"labs\":{\"color\":\"#ABCDEF\"}}}",
                    "", "").status()).isEqualTo(ChartSpaceLayoutService.WriteStatus.STORED);

            ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
            verify(storedLayouts).createProvider(org.mockito.ArgumentMatchers.eq("999998"), json.capture());
            verify(storedLayouts, never()).saveProvider(anyString(), anyString());
            assertThat(json.getValue()).doesNotContain("<script>").contains("\"color\":\"#abcdef\"");
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"{", "{\"version\":3}"})
        @DisplayName("should store nothing when a submitted layout is refused")
        void shouldStoreNothing_whenLayoutRefused(String json) {
            assertThat(service.saveProviderLayout("999998", json, "", "").status())
                    .isEqualTo(ChartSpaceLayoutService.WriteStatus.REFUSED);
            assertThat(service.saveClinicLayout(json, "999998", "").status())
                    .isEqualTo(ChartSpaceLayoutService.WriteStatus.REFUSED);
            verifyNothingStored();
        }

        private void verifyNothingStored() {
            verify(storedLayouts, never()).saveProvider(anyString(), anyString());
            verify(storedLayouts, never()).createProvider(anyString(), anyString());
            verify(storedLayouts, never()).saveClinic(anyString(), anyString());
            verify(storedLayouts, never()).createClinic(anyString(), anyString());
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = "older")
        @DisplayName("should refuse a save based on another version, or on none (an older page), storing nothing")
        void shouldRefuseSave_whenBasedOnAnotherVersion(String basedOn) {
            providerRow(CUSTOM);
            clinicRow(CUSTOM);

            var provider = service.saveProviderLayout("999998", CUSTOM, basedOn, versions().clinic());
            var clinic = service.saveClinicLayout(CUSTOM, "999998", basedOn);

            assertThat(provider.status()).isEqualTo(ChartSpaceLayoutService.WriteStatus.CONFLICT);
            assertThat(clinic.status()).isEqualTo(ChartSpaceLayoutService.WriteStatus.CONFLICT);
            assertThat(provider.now().versions()).as("answered with what is stored now").isEqualTo(versions());
            verifyNothingStored();
        }

        @Test
        @DisplayName("should check a save of the inherited clinic layout against the clinic version it was based on")
        void shouldRefuseInheritedSave_whenTheClinicLayoutChangedSince() {
            clinicRow(CUSTOM);
            ChartSpaceLayoutService.Versions shown = versions();
            assertThat(shown.provider()).as("nothing of their own").isEmpty();
            clinicRow(CUSTOM.replace("\"rows\":9", "\"rows\":7"));

            var written = service.saveProviderLayout("999998", CUSTOM, shown.provider(), shown.clinic());

            assertThat(written.status()).isEqualTo(ChartSpaceLayoutService.WriteStatus.CONFLICT);
            assertThat(written.now().layout().box("labs").rows()).as("the clinic layout now stored").isEqualTo(7);
            assertThat(service.saveProviderLayout("999998", CUSTOM, shown.provider(), null).status())
                    .as("and without the clinic's version").isEqualTo(ChartSpaceLayoutService.WriteStatus.CONFLICT);
            verifyNothingStored();

            assertThat(service.saveProviderLayout("999998", CUSTOM, "", versions().clinic()).status())
                    .isEqualTo(ChartSpaceLayoutService.WriteStatus.STORED);
            verify(storedLayouts).createProvider(org.mockito.ArgumentMatchers.eq("999998"), anyString());
        }

        @Test
        @DisplayName("should ignore the clinic's version once the provider has a layout of their own")
        void shouldIgnoreClinicVersion_whenTheProviderHasTheirOwnLayout() {
            providerRow(CUSTOM);
            clinicRow(CUSTOM);
            String basedOn = versions().provider();

            assertThat(service.saveProviderLayout("999998", CUSTOM, basedOn, "another clinic version").status())
                    .isEqualTo(ChartSpaceLayoutService.WriteStatus.STORED);
            verify(storedLayouts).saveProvider(org.mockito.ArgumentMatchers.eq("999998"), anyString());
            verify(storedLayouts, never()).createProvider(anyString(), anyString());
        }

        @Test
        @DisplayName("should store and reset the clinic layout only from its current version, creating a first one with an insert")
        void shouldGuardClinicWrites_withTheClinicVersion() {
            assertThat(service.saveClinicLayout(CUSTOM, "999998", "").status())
                    .isEqualTo(ChartSpaceLayoutService.WriteStatus.STORED);
            verify(storedLayouts).createClinic(anyString(), org.mockito.ArgumentMatchers.eq("999998"));

            clinicRow(CUSTOM);
            String current = versions().clinic();
            assertThat(service.saveClinicLayout(CUSTOM, "999998", current).status())
                    .isEqualTo(ChartSpaceLayoutService.WriteStatus.STORED);
            verify(storedLayouts).saveClinic(anyString(), org.mockito.ArgumentMatchers.eq("999998"));

            assertThat(service.resetClinicLayout("999998", "").status()).isEqualTo(ChartSpaceLayoutService.WriteStatus.CONFLICT);
            verify(storedLayouts, never()).deleteClinic();
            assertThat(service.resetClinicLayout("999998", current).status())
                    .isEqualTo(ChartSpaceLayoutService.WriteStatus.STORED);
            verify(storedLayouts).deleteClinic();
            verify(storedLayouts, never()).deleteProvider(anyString());
        }

        @Test
        @DisplayName("should refuse a clinic write based on the version from before the clinic's preset choice changed")
        void shouldRefuseClinicWrite_whenClinicPresetChangedSince() {
            clinicHas("eyeCare");
            clinicRow(CUSTOM);
            String withEyeCare = versions().clinic();
            assertThat(service.saveClinicLayout(CUSTOM, "999998", withEyeCare).status())
                    .as("the version the page showed, with the clinic's chosen preset")
                    .isEqualTo(ChartSpaceLayoutService.WriteStatus.STORED);

            // Another administrator switches the clinic's preset; the stored layout is unchanged.
            clinicHas("familyPractice");
            assertThat(versions().clinic()).isNotEqualTo(withEyeCare);
            assertThat(service.saveClinicLayout(CUSTOM, "999998", withEyeCare).status())
                    .isEqualTo(ChartSpaceLayoutService.WriteStatus.CONFLICT);
            assertThat(service.resetClinicLayout("999998", withEyeCare).status())
                    .isEqualTo(ChartSpaceLayoutService.WriteStatus.CONFLICT);
            verify(storedLayouts, never()).deleteClinic();
            assertThat(service.resetClinicLayout("999998", versions().clinic()).status())
                    .isEqualTo(ChartSpaceLayoutService.WriteStatus.STORED);
            verify(storedLayouts).deleteClinic();
        }

        @Test
        void shouldProtectOnlyAffectedScope_whenStoredWidgetIsUnavailable() {
            String unavailable = """
                    {"version":2,"widgets":{"w1":{"type":"futureWidget","settings":{"future":1}}},"left":["w1"]}
                    """;
            providerRow(unavailable);
            assertThat(service.resolve("999998").unavailable()).isTrue();
            assertThat(service.saveProviderLayout("999998", CUSTOM, versions().provider(), versions().clinic()).status())
                    .isEqualTo(ChartSpaceLayoutService.WriteStatus.REFUSED);
            verify(storedLayouts, never()).saveProvider(anyString(), anyString());
            assertThat(service.saveClinicLayout(CUSTOM, "999998", versions().clinic()).status())
                    .isEqualTo(ChartSpaceLayoutService.WriteStatus.STORED);

            clinicRow(unavailable);
            assertThat(service.saveClinicLayout(CUSTOM, "999998", versions().clinic()).status())
                    .isEqualTo(ChartSpaceLayoutService.WriteStatus.REFUSED);
            verify(storedLayouts, never()).saveClinic(anyString(), anyString());
        }

        @Test
        void shouldAllowNormalEdits_whenStoredWidgetsAreSupported() {
            providerRow(CUSTOM);
            assertThat(service.resolve("999998").unavailable()).isFalse();
            assertThat(service.saveProviderLayout("999998", CUSTOM, versions().provider(), null).status())
                    .isEqualTo(ChartSpaceLayoutService.WriteStatus.STORED);
            verify(storedLayouts).saveProvider(org.mockito.ArgumentMatchers.eq("999998"), anyString());
        }

        @Test
        void shouldWarnAndKeepNewerLayout_whenProviderPresetIsUsedAsFallback() {
            providerRow("{\"version\":3}");
            providerHas("eyeCare");
            assertThat(service.resolve("999998").unavailable()).isTrue();
            assertThat(service.saveProviderLayout("999998", CUSTOM, versions().provider(), null).status())
                    .isEqualTo(ChartSpaceLayoutService.WriteStatus.REFUSED);
            verify(storedLayouts, never()).saveProvider(anyString(), anyString());
        }

        @Test
        void shouldKeepStoredData_whenSubmittedWidgetCannotBeUsed() {
            String bad = """
                    {"version":2,"widgets":{"w7":{"type":"unavailable"}}}
                    """;
            assertThat(service.checkLayout(bad)).isEmpty();
            assertThat(service.saveProviderLayout("999998", bad, "", "").status())
                    .isEqualTo(ChartSpaceLayoutService.WriteStatus.REFUSED);
            assertThat(service.saveClinicLayout(bad, "999998", "").status())
                    .isEqualTo(ChartSpaceLayoutService.WriteStatus.REFUSED);
            verifyNothingStored();
        }

        @Test
        @DisplayName("should remove only the requested layout on reset")
        void shouldRemoveOnlyRequestedLayout_onReset() {
            service.resetProviderLayout("999998", "");
            verify(storedLayouts).deleteProvider("999998");
            verify(storedLayouts, never()).deleteClinic();

            service.resetClinicLayout("999998", "");
            verify(storedLayouts).deleteClinic();
        }

        @Test
        @DisplayName("should run every layout write at READ_COMMITTED to avoid InnoDB gap-lock deadlocks")
        void shouldUseReadCommittedIsolation_forAllLayoutWrites() throws Exception {
            var writeMethods = List.of(
                    ChartSpaceLayoutService.class.getMethod("saveProviderChoice", String.class, String.class),
                    ChartSpaceLayoutService.class.getMethod("applyProviderPreset", String.class, ChartSpacePreset.class, String.class),
                    ChartSpaceLayoutService.class.getMethod("saveProviderLayout", String.class, String.class, String.class, String.class),
                    ChartSpaceLayoutService.class.getMethod("saveClinicLayout", String.class, String.class, String.class),
                    ChartSpaceLayoutService.class.getMethod("resetProviderLayout", String.class, String.class),
                    ChartSpaceLayoutService.class.getMethod("resetClinicLayout", String.class, String.class));
            for (var method : writeMethods) {
                var tx = method.getAnnotation(org.springframework.transaction.annotation.Transactional.class);
                assertThat(tx).as(method.getName()).isNotNull();
                assertThat(tx.isolation()).as(method.getName())
                        .isEqualTo(org.springframework.transaction.annotation.Isolation.READ_COMMITTED);
            }
            var resolveTx = ChartSpaceLayoutService.class.getMethod("resolve", String.class)
                    .getAnnotation(org.springframework.transaction.annotation.Transactional.class);
            assertThat(resolveTx).isNotNull();
            assertThat(resolveTx.readOnly()).isTrue();
        }
    }
}
