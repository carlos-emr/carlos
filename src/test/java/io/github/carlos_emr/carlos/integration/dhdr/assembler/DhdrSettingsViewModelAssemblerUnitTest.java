/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.assembler;

import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrSettingsViewModelAssembler.Outcome;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrQueryProfile;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchMode;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.FieldError;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrNotice;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrSettingsViewModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.ListResourceBundle;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalInt;
import java.util.ResourceBundle;

import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.ALL_EVENTS_FROM_DATE;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.CMS_TOOLBAR_KEY;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.CONSENT_TARGETS;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.DEFAULT_RANGE_FROM_DAYS_AGO;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.DEFAULT_RANGE_TO_DAYS_AGO;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.DEFAULT_SEARCH_DAYS;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.DEFAULT_SEARCH_MODE;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.DISCLAIMER_INFO_URL;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.EAP_URL;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.ENABLED;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.ENDPOINT_VALUE;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.FHIR_ISSUER_TOOLBAR_KEY;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.FIELDS;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.INVALID;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.MAX_EVENTS;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.MIN_TOKEN_SECONDS_FOR_OVERRIDE;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.ODB_FORMULARY_URL;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.OUT_OF_RANGE;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.PAGE_SIZE;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.PCOI_TOOLBAR_KEY;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.QUERY_PROFILE;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.RANGE_ORDER;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.REQUIRED;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.REQUIRED_TO_ENABLE;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.SEARCH_DEADLINE_SECONDS;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.SERVICE_LABEL;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.TOO_LONG;
import static io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.VERSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

/**
 * What the DHDR settings page is given to show (plan sections 11.5 and 13): the stored settings
 * or, after a refused save, the form exactly as posted; each outcome's notice level and wording;
 * one message per problem with the first one beside its field; the notice that names the
 * migration while the settings cannot be read; and the gateway read timeout, with a warning while
 * it is under the recommended minimum. A small in-memory bundle checks the keys and placeholders;
 * one test checks that the English bundle has every key the page uses. Every value is synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DhdrSettingsViewModelAssembler")
class DhdrSettingsViewModelAssemblerUnitTest {

    private static final String KEY = "dhdr.settings.";
    private static final String TARGET_1 = "http://fake.example/fhir/StructureDefinition/fake-dispense";
    private static final String TARGET_2 = "https://fake.example/fhir/StructureDefinition/fake-other";
    private static final OptionalInt OK_TIMEOUT = OptionalInt.of(60);

    /** A few words with placeholders, so that the keys and the values put into them can be checked. */
    private static final ResourceBundle WORDS = new ListResourceBundle() {
        @Override
        protected Object[][] getContents() {
            return new Object[][] {
                    {KEY + "outcome.SAVED", "Saved."},
                    {KEY + "state.AVAILABLE", "Available"},
                    {KEY + "state.NOT_SET_UP", "Not set up"},
                    {KEY + "state.SCHEMA_NOT_READY", "Unreadable"},
                    {KEY + "missing.ENDPOINT_VALUE", "No endpoint."},
                    {KEY + "missing.ONE_ID_PROFILE", "No profile."},
                    {KEY + "unreadable", "Apply {0}."},
                    {KEY + "label.serviceLabel", "Service name"},
                    {KEY + "label.pageSize", "Page size"},
                    {KEY + "error.REQUIRED", "{0}: enter a value."},
                    {KEY + "error.OUT_OF_RANGE", "{0}: from {1} to {2}."},
                    {KEY + "error.INVALID", "{0}: not valid."},
                    {KEY + "error.version", "Reload the page."},
                    {KEY + "gatewayTimeout.ok", "Timeout {0} s."},
                    {KEY + "gatewayTimeout.low", "Timeout {0} s, under {1} s."},
                    {KEY + "gatewayTimeout.unknown", "Timeout unknown."},
                    {KEY + "hint.length", "Up to {0}."},
                    {KEY + "hint.range", "From {0} to {1}."},
                    {KEY + "hint.rangeDefault", "0 to {0}."},
                    {KEY + "hint.allEventsFromDate", "From {0}."},
                    {KEY + "hint.pageSize", "{0} to {1} per page."},
                    {KEY + "hint.deadline", "{0} to {1} s."},
                    {KEY + "hint.minToken", "{0} to {1} s left."},
                    {KEY + "hint.link", "https, up to {0}."}
            };
        }
    };

    /** A bundle without any DHDR wording: each text reads as its own key. */
    private static final ResourceBundle NO_WORDS = new ListResourceBundle() {
        @Override
        protected Object[][] getContents() {
            return new Object[0][];
        }
    };

    private final DhdrSettingsViewModelAssembler assembler = new DhdrSettingsViewModelAssembler();

    private static DhdrSettings settings(DhdrSearchDefault period) {
        return new DhdrSettings(true, "FAKE DHDR Service", DhdrQueryProfile.DOCUMENT_BUNDLE_2023, "fake/dhdr-bundle",
                "FHIR_iss", "PCOI_url", "hub.url", List.of(TARGET_1, TARGET_2), period, LocalDate.of(2001, 2, 3), 25,
                500, 90, 240, "https://fake.example/disclaimer", "https://fake.example/formulary",
                "https://fake.example/eap", 7L);
    }

    private static DhdrSettings settings() {
        return settings(new DhdrSearchDefault(DhdrSearchMode.DAYS_BACK, 90, null, null));
    }

    private DhdrSettingsViewModel stored(DhdrAvailability availability) {
        return assembler.assemble(availability, true, null, List.of(), null, OK_TIMEOUT, WORDS);
    }

    private DhdrSettingsViewModel withErrors(List<FieldError> errors) {
        return assembler.assemble(DhdrAvailability.available(settings()), true, Map.of(), errors, Outcome.INVALID,
                OK_TIMEOUT, WORDS);
    }

    private DhdrSettingsViewModel withTimeout(OptionalInt timeout) {
        return assembler.assemble(DhdrAvailability.available(settings()), true, null, List.of(), null, timeout, WORDS);
    }

    @Nested
    @DisplayName("stored settings")
    class StoredSettings {

        @Test
        @DisplayName("should show every stored value when no form was posted")
        void shouldShowStoredValues_whenNothingPosted() {
            DhdrSettingsViewModel model = stored(DhdrAvailability.available(settings()));

            assertThat(model.settingsReadable()).isTrue();
            assertThat(model.unreadableNotice()).isNull();
            assertThat(model.errors()).isEmpty();
            assertThat(model.fieldErrors()).isEmpty();
            assertThat(model.values()).containsOnlyKeys(FIELDS).contains(
                    entry(VERSION, "7"),
                    entry(ENABLED, "true"),
                    entry(SERVICE_LABEL, "FAKE DHDR Service"),
                    entry(QUERY_PROFILE, "DOCUMENT_BUNDLE_2023"),
                    entry(ENDPOINT_VALUE, "fake/dhdr-bundle"),
                    entry(FHIR_ISSUER_TOOLBAR_KEY, "FHIR_iss"),
                    entry(PCOI_TOOLBAR_KEY, "PCOI_url"),
                    entry(CMS_TOOLBAR_KEY, "hub.url"),
                    entry(CONSENT_TARGETS, TARGET_1 + "\n" + TARGET_2),
                    entry(DEFAULT_SEARCH_MODE, "DAYS_BACK"),
                    entry(DEFAULT_SEARCH_DAYS, "90"),
                    entry(DEFAULT_RANGE_FROM_DAYS_AGO, ""),
                    entry(DEFAULT_RANGE_TO_DAYS_AGO, ""),
                    entry(ALL_EVENTS_FROM_DATE, "2001-02-03"),
                    entry(PAGE_SIZE, "25"),
                    entry(MAX_EVENTS, "500"),
                    entry(SEARCH_DEADLINE_SECONDS, "90"),
                    entry(MIN_TOKEN_SECONDS_FOR_OVERRIDE, "240"),
                    entry(DISCLAIMER_INFO_URL, "https://fake.example/disclaimer"),
                    entry(ODB_FORMULARY_URL, "https://fake.example/formulary"),
                    entry(EAP_URL, "https://fake.example/eap"));
        }

        @Test
        @DisplayName("should show a stored range as its two numbers of days ago")
        void shouldShowRange_asDaysAgo() {
            DhdrSettingsViewModel model = stored(DhdrAvailability.available(
                    settings(new DhdrSearchDefault(DhdrSearchMode.DATE_RANGE, 120, 30, 0))));

            assertThat(model.values()).contains(entry(DEFAULT_SEARCH_MODE, "DATE_RANGE"),
                    entry(DEFAULT_RANGE_FROM_DAYS_AGO, "30"), entry(DEFAULT_RANGE_TO_DAYS_AGO, "0"));
        }

        @Test
        @DisplayName("should leave the range blank for all available events")
        void shouldShowBlankRange_forAllEvents() {
            DhdrSettingsViewModel model = stored(DhdrAvailability.disabled(
                    settings(new DhdrSearchDefault(DhdrSearchMode.ALL_EVENTS, 120, null, null))));

            assertThat(model.values()).contains(entry(DEFAULT_SEARCH_MODE, "ALL_EVENTS"),
                    entry(DEFAULT_RANGE_FROM_DAYS_AGO, ""), entry(DEFAULT_RANGE_TO_DAYS_AGO, ""));
        }

        @Test
        @DisplayName("should offer the stored days back when the default is a range or all events")
        void shouldOfferStoredDays_whenDefaultNotDaysBack() {
            DhdrSettingsViewModel range = stored(DhdrAvailability.available(
                    settings(new DhdrSearchDefault(DhdrSearchMode.DATE_RANGE, 45, 30, 0))));
            DhdrSettingsViewModel all = stored(DhdrAvailability.available(
                    settings(new DhdrSearchDefault(DhdrSearchMode.ALL_EVENTS, 60, null, null))));
            DhdrSettingsViewModel none = stored(DhdrAvailability.available(
                    settings(new DhdrSearchDefault(DhdrSearchMode.ALL_EVENTS, null, null, null))));

            assertThat(range.values()).contains(entry(DEFAULT_SEARCH_DAYS, "45"));
            assertThat(all.values()).contains(entry(DEFAULT_SEARCH_DAYS, "60"));
            assertThat(none.values()).contains(entry(DEFAULT_SEARCH_DAYS, "120"));
        }

        @Test
        @DisplayName("should show a value the row does not have as blank")
        void shouldShowBlank_forMissingStoredValues() {
            DhdrSettings sparse = new DhdrSettings(false, "FAKE DHDR Service", null, null, "FHIR_iss", "PCOI_url",
                    "hub.url", List.of(), DhdrSearchDefault.STANDARD, LocalDate.of(1900, 1, 1), 50, 1000, 120, 300,
                    null, null, null, 0L);

            DhdrSettingsViewModel model = stored(DhdrAvailability.disabled(sparse));

            assertThat(model.values()).contains(entry(VERSION, "0"), entry(ENABLED, "false"),
                    entry(QUERY_PROFILE, ""), entry(ENDPOINT_VALUE, ""), entry(CONSENT_TARGETS, ""),
                    entry(DISCLAIMER_INFO_URL, ""), entry(ODB_FORMULARY_URL, ""), entry(EAP_URL, ""));
        }
    }

    @Nested
    @DisplayName("posted form")
    class PostedForm {

        @Test
        @DisplayName("should show the form exactly as posted, every field present and nothing else")
        void shouldShowPostedValues_whenFormPosted() {
            Map<String, String> posted = new HashMap<>();
            posted.put(SERVICE_LABEL, "  FAKE typed label  ");
            posted.put(PAGE_SIZE, "0");
            posted.put(CONSENT_TARGETS, "ftp://fake.example/p1\nhttps://fake.example/p2");
            posted.put(EAP_URL, null);
            posted.put("CSRF-TOKEN", "FAKE-TOKEN");

            DhdrSettingsViewModel model = assembler.assemble(DhdrAvailability.available(settings()), true, posted,
                    List.of(), Outcome.INVALID, OK_TIMEOUT, WORDS);

            assertThat(model.values()).containsOnlyKeys(FIELDS).contains(
                    entry(SERVICE_LABEL, "  FAKE typed label  "),
                    entry(PAGE_SIZE, "0"),
                    entry(CONSENT_TARGETS, "ftp://fake.example/p1\nhttps://fake.example/p2"),
                    entry(EAP_URL, ""),
                    entry(VERSION, ""),
                    entry(ENABLED, "false"),
                    entry(MAX_EVENTS, ""));
        }

        @Test
        @DisplayName("should show the switch on when the posted form had it on")
        void shouldShowSwitchOn_whenTruePosted() {
            DhdrSettingsViewModel model = assembler.assemble(DhdrAvailability.available(settings()), true,
                    Map.of(ENABLED, "true"), List.of(), Outcome.INVALID, OK_TIMEOUT, WORDS);

            assertThat(model.values()).contains(entry(ENABLED, "true"));
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"on", "TRUE", "false"})
        @DisplayName("should show the switch off for anything but the checkbox's own value")
        void shouldShowSwitchOff_unlessTruePosted(String value) {
            Map<String, String> posted = new HashMap<>();
            posted.put(ENABLED, value);

            DhdrSettingsViewModel model = assembler.assemble(DhdrAvailability.available(settings()), true, posted,
                    List.of(), Outcome.INVALID, OK_TIMEOUT, WORDS);

            assertThat(model.values()).contains(entry(ENABLED, "false"));
        }
    }

    @Nested
    @DisplayName("outcome")
    class OutcomeNotice {

        @CsvSource({"SAVED,success", "UNCHANGED,info", "CONFLICT,warning", "INVALID,danger", "FAILED,danger"})
        @ParameterizedTest
        @DisplayName("should report each outcome at its level with its own wording")
        void shouldReportOutcome_withLevelAndText(Outcome outcome, String level) {
            DhdrSettingsViewModel model = assembler.assemble(DhdrAvailability.available(settings()), true, null,
                    List.of(), outcome, OK_TIMEOUT, NO_WORDS);

            DhdrNotice notice = model.outcome();
            assertThat(notice.kind()).isEqualTo("settings");
            assertThat(notice.level()).isEqualTo(level);
            assertThat(notice.text()).isEqualTo(KEY + "outcome." + outcome.name());
            assertThat(notice.code()).isNull();
            assertThat(notice.severity()).isNull();
            assertThat(notice.supportRef()).isNull();
            assertThat(notice.at()).isNull();
            assertThat(notice.items()).isEmpty();
            assertThat(notice.actions()).isEmpty();
        }

        @Test
        @DisplayName("should word the outcome from the user's bundle")
        void shouldWordOutcome_fromBundle() {
            DhdrSettingsViewModel model = assembler.assemble(DhdrAvailability.available(settings()), true, null,
                    List.of(), Outcome.SAVED, OK_TIMEOUT, WORDS);

            assertThat(model.outcome().text()).isEqualTo("Saved.");
        }

        @Test
        @DisplayName("should show no notice without an outcome")
        void shouldShowNoNotice_withoutOutcome() {
            assertThat(stored(DhdrAvailability.available(settings())).outcome()).isNull();
        }
    }

    @Nested
    @DisplayName("field errors")
    class FieldErrors {

        @Test
        @DisplayName("should word every problem in order and put the first of each field beside it")
        void shouldWordEveryError_inOrder() {
            DhdrSettingsViewModel model = withErrors(List.of(
                    new FieldError(SERVICE_LABEL, REQUIRED, null, null),
                    new FieldError(PAGE_SIZE, OUT_OF_RANGE, "1", "100"),
                    new FieldError(PAGE_SIZE, INVALID, null, null)));

            assertThat(model.errors()).containsExactly("Service name: enter a value.", "Page size: from 1 to 100.",
                    "Page size: not valid.");
            assertThat(model.fieldErrors()).containsOnly(entry(SERVICE_LABEL, "Service name: enter a value."),
                    entry(PAGE_SIZE, "Page size: from 1 to 100."));
        }

        @Test
        @DisplayName("should word any version problem as a form that did not come from the page")
        void shouldWordVersionError_asReload() {
            DhdrSettingsViewModel model = withErrors(List.of(new FieldError(VERSION, INVALID, null, null)));

            assertThat(model.errors()).containsExactly("Reload the page.");
            assertThat(model.fieldErrors()).containsOnly(entry(VERSION, "Reload the page."));
        }

        @Test
        @DisplayName("should show the key of a message the bundle lacks")
        void shouldShowKey_whenBundleLacksWording() {
            DhdrSettingsViewModel model = withErrors(List.of(new FieldError(MAX_EVENTS, TOO_LONG, null, null)));

            assertThat(model.errors()).containsExactly(KEY + "error.TOO_LONG");
        }

        @Test
        @DisplayName("should treat a missing error list as no errors")
        void shouldTreatNullErrors_asNone() {
            DhdrSettingsViewModel model = withErrors(null);

            assertThat(model.errors()).isEmpty();
            assertThat(model.fieldErrors()).isEmpty();
        }
    }

    @Nested
    @DisplayName("unreadable settings")
    class Unreadable {

        @Test
        @DisplayName("should show only the migration notice, the state and the outcome while unreadable")
        void shouldShowMigrationNotice_whenSettingsUnreadable() {
            DhdrSettingsViewModel model = assembler.assemble(DhdrAvailability.schemaNotReady(), true,
                    Map.of(PAGE_SIZE, "25"), List.of(new FieldError(PAGE_SIZE, REQUIRED, null, null)), Outcome.FAILED,
                    OptionalInt.of(10), WORDS);

            assertThat(model.settingsReadable()).isFalse();
            assertThat(model.unreadableNotice()).isEqualTo("Apply " + DhdrAvailabilityResolver.MIGRATION + ".");
            assertThat(model.canWrite()).isTrue();
            assertThat(model.outcome().level()).isEqualTo(DhdrNotice.DANGER);
            assertThat(model.errors()).isEmpty();
            assertThat(model.fieldErrors()).isEmpty();
            assertThat(model.values()).isEmpty();
            assertThat(model.hints()).isEmpty();
            assertThat(model.queryProfiles()).isEmpty();
            assertThat(model.searchModes()).isEmpty();
            assertThat(model.state()).isEqualTo("SCHEMA_NOT_READY");
            assertThat(model.stateText()).isEqualTo("Unreadable");
            assertThat(model.missing()).isEmpty();
            assertThat(model.gatewayTimeoutText()).isNull();
            assertThat(model.gatewayTimeoutLow()).isFalse();
        }

        @Test
        @DisplayName("should keep the reader's write right on the unreadable page")
        void shouldKeepWriteRight_whenSettingsUnreadable() {
            DhdrSettingsViewModel model = assembler.assemble(DhdrAvailability.schemaNotReady(), false, null,
                    List.of(), null, OptionalInt.empty(), WORDS);

            assertThat(model.canWrite()).isFalse();
            assertThat(model.outcome()).isNull();
        }
    }

    @Nested
    @DisplayName("gateway timeout")
    class GatewayTimeout {

        @Test
        @DisplayName("should say the timeout cannot be shown without an active profile")
        void shouldSayTimeoutUnknown_withoutProfile() {
            DhdrSettingsViewModel model = withTimeout(OptionalInt.empty());

            assertThat(model.gatewayTimeoutText()).isEqualTo("Timeout unknown.");
            assertThat(model.gatewayTimeoutLow()).isFalse();
        }

        @ParameterizedTest
        @ValueSource(ints = {60, 65})
        @DisplayName("should state a timeout of at least the recommended 60 seconds without a warning")
        void shouldStateTimeout_atOrAboveRecommended(int seconds) {
            DhdrSettingsViewModel model = withTimeout(OptionalInt.of(seconds));

            assertThat(model.gatewayTimeoutText()).isEqualTo("Timeout " + seconds + " s.");
            assertThat(model.gatewayTimeoutLow()).isFalse();
        }

        @ParameterizedTest
        @ValueSource(ints = {15, 59})
        @DisplayName("should warn about a timeout under the recommended 60 seconds, naming both")
        void shouldWarnTimeoutLow_belowRecommended(int seconds) {
            DhdrSettingsViewModel model = withTimeout(OptionalInt.of(seconds));

            assertThat(model.gatewayTimeoutText()).isEqualTo("Timeout " + seconds + " s, under 60 s.");
            assertThat(model.gatewayTimeoutLow()).isTrue();
        }
    }

    @Nested
    @DisplayName("state, choices and hints")
    class StateAndChoices {

        @Test
        @DisplayName("should word the state and each missing item, in order")
        void shouldDescribeState_withMissingItems() {
            DhdrSettingsViewModel model = stored(DhdrAvailability.notSetUp(
                    List.of(DhdrAvailability.Missing.ENDPOINT_VALUE, DhdrAvailability.Missing.ONE_ID_PROFILE),
                    settings()));

            assertThat(model.state()).isEqualTo("NOT_SET_UP");
            assertThat(model.stateText()).isEqualTo("Not set up");
            assertThat(model.missing()).containsExactly("No endpoint.", "No profile.");
        }

        @Test
        @DisplayName("should offer every query shape and default mode, in their declared order")
        void shouldOfferChoices_inDeclaredOrder() {
            DhdrSettingsViewModel model = stored(DhdrAvailability.available(settings()));

            assertThat(model.queryProfiles()).containsExactlyElementsOf(
                    Arrays.stream(DhdrQueryProfile.values()).map(Enum::name).toList());
            assertThat(model.searchModes()).containsExactly("DAYS_BACK", "DATE_RANGE", "ALL_EVENTS");
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("should pass the user's write right through")
        void shouldPassWriteRight_through(boolean canWrite) {
            DhdrSettingsViewModel model = assembler.assemble(DhdrAvailability.available(settings()), canWrite, null,
                    List.of(), null, OK_TIMEOUT, WORDS);

            assertThat(model.canWrite()).isEqualTo(canWrite);
        }

        @Test
        @DisplayName("should give each limited field a hint with the validator's bounds")
        void shouldGiveHints_withValidatorBounds() {
            Map<String, String> hints = stored(DhdrAvailability.available(settings())).hints();

            assertThat(hints).containsOnlyKeys(SERVICE_LABEL, ENDPOINT_VALUE, FHIR_ISSUER_TOOLBAR_KEY, PCOI_TOOLBAR_KEY,
                    CMS_TOOLBAR_KEY, CONSENT_TARGETS, DEFAULT_SEARCH_DAYS, DEFAULT_RANGE_FROM_DAYS_AGO,
                    DEFAULT_RANGE_TO_DAYS_AGO, ALL_EVENTS_FROM_DATE, PAGE_SIZE, MAX_EVENTS, SEARCH_DEADLINE_SECONDS,
                    MIN_TOKEN_SECONDS_FOR_OVERRIDE, DISCLAIMER_INFO_URL, ODB_FORMULARY_URL, EAP_URL);
            assertThat(hints).contains(
                    entry(SERVICE_LABEL, "Up to 64."),
                    entry(ENDPOINT_VALUE, KEY + "hint.endpointValue"),
                    entry(FHIR_ISSUER_TOOLBAR_KEY, KEY + "hint.toolbarKey"),
                    entry(CMS_TOOLBAR_KEY, KEY + "hint.toolbarKey"),
                    entry(DEFAULT_SEARCH_DAYS, "From 1 to 36500."),
                    entry(DEFAULT_RANGE_FROM_DAYS_AGO, "0 to 36500."),
                    entry(ALL_EVENTS_FROM_DATE, "From 1900-01-01."),
                    entry(PAGE_SIZE, "1 to 100 per page."),
                    entry(MAX_EVENTS, "From 1 to 10000."),
                    entry(SEARCH_DEADLINE_SECONDS, "30 to 180 s."),
                    entry(MIN_TOKEN_SECONDS_FOR_OVERRIDE, "90 to 480 s left."),
                    entry(DISCLAIMER_INFO_URL, "https, up to 512."),
                    entry(EAP_URL, "https, up to 512."));
        }
    }

    @Nested
    @DisplayName("English bundle")
    class EnglishBundle {

        @Test
        @DisplayName("should find every text the page uses in the English bundle, with each placeholder filled")
        void shouldFindEveryText_inEnglishBundle() {
            ResourceBundle english = ResourceBundle.getBundle(DhdrText.BUNDLE, Locale.ENGLISH);
            List<FieldError> everyError = new ArrayList<>();
            for (String field : FIELDS) {
                for (String code : List.of(REQUIRED, TOO_LONG, INVALID, REQUIRED_TO_ENABLE, RANGE_ORDER)) {
                    everyError.add(new FieldError(field, code, null, null));
                }
                everyError.add(new FieldError(field, OUT_OF_RANGE, "1", "100"));
            }
            List<DhdrAvailability> everyState = List.of(DhdrAvailability.notOntario(),
                    DhdrAvailability.schemaNotReady(), DhdrAvailability.disabled(settings()),
                    DhdrAvailability.notSetUp(List.of(DhdrAvailability.Missing.values()), settings()),
                    DhdrAvailability.available(settings()));
            List<String> texts = new ArrayList<>();

            for (DhdrAvailability availability : everyState) {
                for (Outcome outcome : Outcome.values()) {
                    for (OptionalInt timeout : List.of(OptionalInt.empty(), OptionalInt.of(15), OK_TIMEOUT)) {
                        DhdrSettingsViewModel model = assembler.assemble(availability, true, null, everyError, outcome,
                                timeout, english);
                        texts.add(model.outcome().text());
                        texts.add(model.stateText());
                        texts.addAll(model.missing());
                        texts.addAll(model.errors());
                        texts.addAll(model.hints().values());
                        if (model.settingsReadable()) {
                            texts.add(model.gatewayTimeoutText());
                        } else {
                            texts.add(model.unreadableNotice());
                        }
                    }
                }
            }

            assertThat(texts).isNotEmpty().allSatisfy(text -> assertThat(text).isNotBlank()
                    .doesNotContain(KEY).doesNotContainPattern("\\{\\d}"));
            assertThat(texts).anySatisfy(text -> assertThat(text).contains(DhdrAvailabilityResolver.MIGRATION));
        }
    }

    @Nested
    @DisplayName("arguments")
    class Arguments {

        @Test
        @DisplayName("should require the availability and the timeout")
        void shouldRequireAvailabilityAndTimeout_forAssemble() {
            assertThatThrownBy(() -> assembler.assemble(null, true, null, List.of(), null, OK_TIMEOUT, WORDS))
                    .isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> assembler.assemble(DhdrAvailability.available(settings()), true, null, List.of(),
                    null, null, WORDS)).isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("should list the same fields as the validator posts")
        void shouldUseValidatorFields_forValues() {
            assertThat(stored(DhdrAvailability.available(settings())).values().keySet())
                    .containsExactlyInAnyOrderElementsOf(DhdrSettingsValidator.FIELDS);
        }
    }
}
