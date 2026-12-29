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
package io.github.carlos_emr.carlos.integration.dhdr.validator;

import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrSettingsUpdateCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrQueryProfile;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchMode;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConfig;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.FieldError;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.Result;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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

/**
 * How the DHDR settings form an administrator posts is read (plan section 13): every field's
 * rule, each error code at and just past each limit, the default-period modes, the consent target
 * list, the {@code https}-only links, and the order the errors come back in. The validator is
 * pure, so it is used as it is; every address and value is synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DhdrSettingsValidator")
class DhdrSettingsValidatorUnitTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final String TARGET = "https://fake.example/fhir/StructureDefinition/fake-dispense";
    /** {@code https://fake.example/}: 21 characters, to which a test adds a path of a chosen length. */
    private static final String ADDRESS_START = "https://fake.example/";

    private final DhdrSettingsValidator validator = new DhdrSettingsValidator();

    /** A form that passes every rule; each test changes what it is about. */
    private static Map<String, String> validForm() {
        Map<String, String> form = new HashMap<>();
        form.put(VERSION, "3");
        form.put(ENABLED, "true");
        form.put(SERVICE_LABEL, "FAKE DHDR Service");
        form.put(QUERY_PROFILE, "DOCUMENT_BUNDLE_2025");
        form.put(ENDPOINT_VALUE, "fake/dhdr-bundle");
        form.put(FHIR_ISSUER_TOOLBAR_KEY, "FHIR_iss");
        form.put(PCOI_TOOLBAR_KEY, "PCOI_url");
        form.put(CMS_TOOLBAR_KEY, "hub.url");
        form.put(CONSENT_TARGETS, TARGET);
        form.put(DEFAULT_SEARCH_MODE, "DAYS_BACK");
        form.put(DEFAULT_SEARCH_DAYS, "120");
        form.put(DEFAULT_RANGE_FROM_DAYS_AGO, "");
        form.put(DEFAULT_RANGE_TO_DAYS_AGO, "");
        form.put(ALL_EVENTS_FROM_DATE, "1900-01-01");
        form.put(PAGE_SIZE, "50");
        form.put(MAX_EVENTS, "1000");
        form.put(SEARCH_DEADLINE_SECONDS, "120");
        form.put(MIN_TOKEN_SECONDS_FOR_OVERRIDE, "300");
        form.put(DISCLAIMER_INFO_URL, "https://fake.example/disclaimer");
        form.put(ODB_FORMULARY_URL, "https://fake.example/formulary?din=FAKE");
        form.put(EAP_URL, "https://fake.example/eap#exceptional");
        return form;
    }

    /** The valid form with one field changed; {@code null} posts the field as absent. */
    private static Map<String, String> with(String field, String value) {
        Map<String, String> form = validForm();
        form.put(field, value);
        return form;
    }

    private Result validate(Map<String, String> form) {
        return validator.validate(form, TODAY);
    }

    private DhdrSettingsUpdateCommand accepted(Map<String, String> form) {
        Result result = validate(form);
        assertThat(result.errors()).isEmpty();
        assertThat(result.isValid()).isTrue();
        return result.command();
    }

    private void assertOnly(Map<String, String> form, FieldError expected) {
        Result result = validate(form);
        assertThat(result.isValid()).isFalse();
        assertThat(result.command()).isNull();
        assertThat(result.errors()).containsExactly(expected);
    }

    private static FieldError error(String field, String code) {
        return new FieldError(field, code, null, null);
    }

    private static FieldError outOfRange(String field, String min, String max) {
        return new FieldError(field, OUT_OF_RANGE, min, max);
    }

    /** An {@code https} address of exactly {@code length} characters, its path made of {@code fill}. */
    private static String addressOfLength(int length, char fill) {
        return ADDRESS_START + String.valueOf(fill).repeat(length - ADDRESS_START.length());
    }

    private static String toolbarKey(DhdrSettingsUpdateCommand command, String field) {
        return switch (field) {
            case FHIR_ISSUER_TOOLBAR_KEY -> command.fhirIssuerToolbarKey();
            case PCOI_TOOLBAR_KEY -> command.pcoiToolbarKey();
            case CMS_TOOLBAR_KEY -> command.cmsToolbarKey();
            default -> throw new IllegalArgumentException(field);
        };
    }

    private static int number(DhdrSettingsUpdateCommand command, String field) {
        return switch (field) {
            case PAGE_SIZE -> command.pageSize();
            case MAX_EVENTS -> command.maxEvents();
            case SEARCH_DEADLINE_SECONDS -> command.searchDeadlineSeconds();
            case MIN_TOKEN_SECONDS_FOR_OVERRIDE -> command.minTokenSecondsForOverride();
            default -> throw new IllegalArgumentException(field);
        };
    }

    private static String link(DhdrSettingsUpdateCommand command, String field) {
        return switch (field) {
            case DISCLAIMER_INFO_URL -> command.disclaimerInfoUrl();
            case ODB_FORMULARY_URL -> command.odbFormularyUrl();
            case EAP_URL -> command.eapUrl();
            default -> throw new IllegalArgumentException(field);
        };
    }

    @Nested
    @DisplayName("a valid form")
    class ValidForm {

        @Test
        @DisplayName("should read every value of a valid form into the command")
        void shouldReadEveryValue_forValidForm() {
            assertThat(accepted(validForm())).isEqualTo(new DhdrSettingsUpdateCommand(3L, true, "FAKE DHDR Service",
                    DhdrQueryProfile.DOCUMENT_BUNDLE_2025, "fake/dhdr-bundle", "FHIR_iss", "PCOI_url", "hub.url",
                    List.of(TARGET), new DhdrSearchDefault(DhdrSearchMode.DAYS_BACK, 120, null, null),
                    LocalDate.of(1900, 1, 1), 50, 1000, 120, 300, "https://fake.example/disclaimer",
                    "https://fake.example/formulary?din=FAKE", "https://fake.example/eap#exceptional"));
        }

        @Test
        @DisplayName("should trim the white space around every value before checking it")
        void shouldTrimValues_beforeChecking() {
            Map<String, String> form = validForm();
            form.put(VERSION, " 3 ");
            form.put(SERVICE_LABEL, "\t FAKE DHDR Service  ");
            form.put(QUERY_PROFILE, " DOCUMENT_BUNDLE_2023 ");
            form.put(ENDPOINT_VALUE, " fake/dhdr-bundle\n");
            form.put(FHIR_ISSUER_TOOLBAR_KEY, " FHIR_iss ");
            form.put(DEFAULT_SEARCH_MODE, " DATE_RANGE ");
            form.put(DEFAULT_RANGE_FROM_DAYS_AGO, " 30 ");
            form.put(DEFAULT_RANGE_TO_DAYS_AGO, " 0 ");
            form.put(ALL_EVENTS_FROM_DATE, " 2001-02-03 ");
            form.put(PAGE_SIZE, " 25 ");
            form.put(EAP_URL, " https://fake.example/eap ");

            DhdrSettingsUpdateCommand command = accepted(form);

            assertThat(command.expectedVersion()).isEqualTo(3L);
            assertThat(command.serviceLabel()).isEqualTo("FAKE DHDR Service");
            assertThat(command.queryProfile()).isEqualTo(DhdrQueryProfile.DOCUMENT_BUNDLE_2023);
            assertThat(command.endpointValue()).isEqualTo("fake/dhdr-bundle");
            assertThat(command.fhirIssuerToolbarKey()).isEqualTo("FHIR_iss");
            assertThat(command.defaultPeriod())
                    .isEqualTo(new DhdrSearchDefault(DhdrSearchMode.DATE_RANGE, null, 30, 0));
            assertThat(command.allEventsFromDate()).isEqualTo(LocalDate.of(2001, 2, 3));
            assertThat(command.pageSize()).isEqualTo(25);
            assertThat(command.eapUrl()).isEqualTo("https://fake.example/eap");
        }

        @Test
        @DisplayName("should ignore posted values that are not fields of the form")
        void shouldIgnoreUnknownParameters_whenPresent() {
            Map<String, String> form = validForm();
            form.put("CSRF-TOKEN", "FAKE-TOKEN");
            form.put("lastUpdateUser", "999997");

            assertThat(accepted(form)).isEqualTo(accepted(validForm()));
        }

        @Test
        @DisplayName("should require the posted values and today's date")
        void shouldRequireArguments_forValidate() {
            assertThatThrownBy(() -> validator.validate(null, TODAY)).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> validator.validate(validForm(), null)).isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("should list every field once, the version first and the last link last")
        void shouldListFields_inPageOrder() {
            assertThat(FIELDS).hasSize(21).doesNotHaveDuplicates();
            assertThat(FIELDS.get(0)).isEqualTo(VERSION);
            assertThat(FIELDS.get(FIELDS.size() - 1)).isEqualTo(EAP_URL);
        }
    }

    @Nested
    @DisplayName("Result and FieldError")
    class Values {

        @Test
        @DisplayName("should treat a missing error list as no errors, and a result without a command as invalid")
        void shouldTreatNullErrors_asNone() {
            Result empty = new Result(null, null);

            assertThat(empty.errors()).isEmpty();
            assertThat(empty.isValid()).isFalse();
        }

        @Test
        @DisplayName("should be valid only with a command and no errors, and keep its own copy of the errors")
        void shouldBeValid_onlyWithCommandAndNoErrors() {
            DhdrSettingsUpdateCommand command = accepted(validForm());
            List<FieldError> errors = new ArrayList<>(List.of(error(PAGE_SIZE, REQUIRED)));

            Result withErrors = new Result(command, errors);
            errors.clear();

            assertThat(new Result(command, List.of()).isValid()).isTrue();
            assertThat(withErrors.isValid()).isFalse();
            assertThat(withErrors.errors()).containsExactly(error(PAGE_SIZE, REQUIRED));
            assertThatThrownBy(() -> withErrors.errors().add(error(MAX_EVENTS, REQUIRED)))
                    .isInstanceOf(UnsupportedOperationException.class);
        }

        @Test
        @DisplayName("should require a field and a code for each error")
        void shouldRequireFieldAndCode_forFieldError() {
            assertThatThrownBy(() -> new FieldError(null, REQUIRED, null, null))
                    .isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> new FieldError(PAGE_SIZE, null, null, null))
                    .isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    @DisplayName("version")
    class Version {

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {" ", "abc", "-1", "+3", "3.0", "0x10", "1234567890123456789"})
        @DisplayName("should refuse a version that is absent or not a whole number of at most 18 digits")
        void shouldRejectVersion_whenNotWholeNumber(String version) {
            assertOnly(with(VERSION, version), error(VERSION, INVALID));
        }

        @ParameterizedTest
        @CsvSource({"0,0", "007,7", "999999999999999999,999999999999999999"})
        @DisplayName("should read a version of up to 18 digits")
        void shouldReadVersion_upToEighteenDigits(String posted, long expected) {
            assertThat(accepted(with(VERSION, posted)).expectedVersion()).isEqualTo(expected);
        }
    }

    @Nested
    @DisplayName("enabled")
    class Enabled {

        @Test
        @DisplayName("should switch DHDR on when the checkbox posts true")
        void shouldSwitchOn_whenTruePosted() {
            assertThat(accepted(validForm()).enabled()).isTrue();
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"false", "TRUE", "on", "1", "yes"})
        @DisplayName("should leave DHDR switched off for anything but the checkbox's own value")
        void shouldLeaveSwitchedOff_unlessTruePosted(String value) {
            assertThat(accepted(with(ENABLED, value)).enabled()).isFalse();
        }
    }

    @Nested
    @DisplayName("serviceLabel")
    class ServiceLabel {

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\t\n"})
        @DisplayName("should require a service name")
        void shouldRequireServiceLabel_whenBlank(String value) {
            assertOnly(with(SERVICE_LABEL, value), error(SERVICE_LABEL, REQUIRED));
        }

        @Test
        @DisplayName("should accept 64 characters, counted after trimming, and any printable text")
        void shouldAcceptServiceLabel_atLengthLimit() {
            String sixtyFour = "L".repeat(64);

            assertThat(accepted(with(SERVICE_LABEL, "  " + sixtyFour + "  ")).serviceLabel()).isEqualTo(sixtyFour);
            assertThat(accepted(with(SERVICE_LABEL, "Service FAKE \u00e9 l'Ontario")).serviceLabel())
                    .isEqualTo("Service FAKE \u00e9 l'Ontario");
        }

        @Test
        @DisplayName("should refuse a 65-character service name as too long")
        void shouldRejectServiceLabel_pastLengthLimit() {
            assertOnly(with(SERVICE_LABEL, "L".repeat(65)), error(SERVICE_LABEL, TOO_LONG));
        }

        @ValueSource(strings = {"FAKE\tService", "FAKE\u0000Service", "FAKE\nService", "FAKE\u001FService",
                "FAKE\u007FService"})
        @ParameterizedTest
        @DisplayName("should refuse a service name with a control character inside it")
        void shouldRejectServiceLabel_withControlCharacter(String value) {
            assertOnly(with(SERVICE_LABEL, value), error(SERVICE_LABEL, INVALID));
        }
    }

    @Nested
    @DisplayName("queryProfile")
    class QueryProfile {

        @ParameterizedTest
        @EnumSource(DhdrQueryProfile.class)
        @DisplayName("should accept each query shape this release knows")
        void shouldAcceptQueryProfile_forEachKnownShape(DhdrQueryProfile profile) {
            assertThat(accepted(with(QUERY_PROFILE, profile.name())).queryProfile()).isEqualTo(profile);
        }

        @ParameterizedTest
        @ValueSource(strings = {"document_bundle_2025", "DOCUMENT_BUNDLE_2099", "FAKE"})
        @DisplayName("should refuse a query shape this release does not know")
        void shouldRejectQueryProfile_whenUnknown(String value) {
            assertOnly(with(QUERY_PROFILE, value), error(QUERY_PROFILE, INVALID));
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"  "})
        @DisplayName("should require a query shape when the page's empty choice is posted")
        void shouldRequireQueryProfile_whenNoneChosen(String value) {
            assertOnly(with(QUERY_PROFILE, value), error(QUERY_PROFILE, REQUIRED));
        }
    }

    @Nested
    @DisplayName("endpointValue")
    class EndpointValue {

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"  "})
        @DisplayName("should require an endpoint value while DHDR is being switched on")
        void shouldRequireEndpoint_whenSwitchingOn(String value) {
            assertOnly(with(ENDPOINT_VALUE, value), error(ENDPOINT_VALUE, REQUIRED_TO_ENABLE));
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"  "})
        @DisplayName("should allow a blank endpoint value while DHDR stays switched off")
        void shouldAllowBlankEndpoint_whenSwitchedOff(String value) {
            Map<String, String> form = with(ENDPOINT_VALUE, value);
            form.remove(ENABLED);

            DhdrSettingsUpdateCommand command = accepted(form);

            assertThat(command.enabled()).isFalse();
            assertThat(command.endpointValue()).isNull();
        }

        @ParameterizedTest
        @ValueSource(strings = {"dhdr", "fake/dhdr-bundle", "a.b/c_d/~e-f", "FAKE/v2/Bundle"})
        @DisplayName("should accept plain path segments")
        void shouldAcceptEndpoint_ofPlainSegments(String value) {
            assertThat(accepted(with(ENDPOINT_VALUE, value)).endpointValue()).isEqualTo(value);
        }

        @ValueSource(strings = {"/fake/dhdr", "fake/dhdr/", "fake//dhdr", "../dhdr", "fake/../dhdr", ".hidden",
                "fake dhdr", "fake?x=1", "fake#x", "%2e%2e/dhdr", "https://fake.example/dhdr", "fake\\dhdr",
                "fake/dh\u00e9dr"})
        @ParameterizedTest
        @DisplayName("should refuse anything but plain path segments")
        void shouldRejectEndpoint_whenNotPlainSegments(String value) {
            assertOnly(with(ENDPOINT_VALUE, value), error(ENDPOINT_VALUE, INVALID));
        }

        @Test
        @DisplayName("should refuse a malformed endpoint value even while DHDR stays switched off")
        void shouldRejectEndpoint_whenSwitchedOff() {
            Map<String, String> form = with(ENDPOINT_VALUE, "/fake/dhdr");
            form.put(ENABLED, null);

            assertOnly(form, error(ENDPOINT_VALUE, INVALID));
        }

        @Test
        @DisplayName("should accept 255 characters and refuse 256")
        void shouldBoundEndpoint_atColumnLength() {
            assertThat(accepted(with(ENDPOINT_VALUE, "e".repeat(255))).endpointValue()).hasSize(255);
            assertOnly(with(ENDPOINT_VALUE, "e".repeat(256)), error(ENDPOINT_VALUE, INVALID));
        }
    }

    @Nested
    @DisplayName("toolbar keys")
    class ToolbarKeys {

        @ParameterizedTest
        @ValueSource(strings = {FHIR_ISSUER_TOOLBAR_KEY, PCOI_TOOLBAR_KEY, CMS_TOOLBAR_KEY})
        @DisplayName("should accept letters, digits and . _ : ~ -")
        void shouldAcceptToolbarKey_withEveryAllowedCharacter(String field) {
            assertThat(toolbarKey(accepted(with(field, "Az09._:~-")), field)).isEqualTo("Az09._:~-");
        }

        @ParameterizedTest
        @ValueSource(strings = {FHIR_ISSUER_TOOLBAR_KEY, PCOI_TOOLBAR_KEY, CMS_TOOLBAR_KEY})
        @DisplayName("should require each toolbar key")
        void shouldRequireToolbarKey_whenBlank(String field) {
            assertOnly(with(field, " "), error(field, REQUIRED));
            assertOnly(with(field, null), error(field, REQUIRED));
        }

        @ParameterizedTest
        @ValueSource(strings = {FHIR_ISSUER_TOOLBAR_KEY, PCOI_TOOLBAR_KEY, CMS_TOOLBAR_KEY})
        @DisplayName("should accept a key of 64 characters and refuse one of 65 as too long")
        void shouldBoundToolbarKey_atSixtyFourCharacters(String field) {
            assertThat(toolbarKey(accepted(with(field, "k".repeat(64))), field)).hasSize(64);
            assertOnly(with(field, "k".repeat(65)), error(field, TOO_LONG));
        }

        @ParameterizedTest
        @ValueSource(strings = {FHIR_ISSUER_TOOLBAR_KEY, PCOI_TOOLBAR_KEY, CMS_TOOLBAR_KEY})
        @DisplayName("should refuse a key with any other character")
        void shouldRejectToolbarKey_withOtherCharacters(String field) {
            for (String value : List.of("FHIR iss", "FHIR/iss", "FHIR=iss", "FHIR\"iss", "<FHIR>", "FHIR\u00e9",
                    "FHIR\u0001iss", "FHIR,iss")) {
                assertOnly(with(field, value), error(field, INVALID));
            }
        }
    }

    @Nested
    @DisplayName("consentTargets")
    class ConsentTargets {

        @Test
        @DisplayName("should read one target per line or comma, trimmed, without blanks or repeats")
        void shouldReadTargets_onePerLineOrComma() {
            String posted = " https://a.fake.example/p1 \r\n\r\nhttp://b.fake.example/p2,https://a.fake.example/p1\n"
                    + " , https://c.fake.example/p3 \n";

            assertThat(accepted(with(CONSENT_TARGETS, posted)).consentTargets()).containsExactly(
                    "https://a.fake.example/p1", "http://b.fake.example/p2", "https://c.fake.example/p3");
        }

        @Test
        @DisplayName("should accept the seeded http profile address")
        void shouldAcceptHttpTarget_forCanonicalProfile() {
            assertThat(accepted(with(CONSENT_TARGETS, DhdrConfig.DEFAULT_CONSENT_TARGET)).consentTargets())
                    .containsExactly(DhdrConfig.DEFAULT_CONSENT_TARGET);
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {" ", "\n\r\n", " , ,\n"})
        @DisplayName("should require at least one target")
        void shouldRequireTarget_whenNoneGiven(String value) {
            assertOnly(with(CONSENT_TARGETS, value), error(CONSENT_TARGETS, REQUIRED));
        }

        @ValueSource(strings = {"fake.example/p1", "ftp://fake.example/p1", "HTTPS://fake.example/p1",
                "https://fake.example/p1?x=1", "https://fake.example/p1#part", "https://user@fake.example/p1",
                "https:///p1", "https://fake.example/p 1", "https://fake.example/<p1>", "https://fake.example/\"p1\"",
                "https://fake.\u00e9xample/p1", "urn:fake:profile"})
        @ParameterizedTest
        @DisplayName("should refuse a target that is not an absolute http(s) address without query or fragment")
        void shouldRejectTarget_whenNotPlainAddress(String value) {
            assertOnly(with(CONSENT_TARGETS, value), error(CONSENT_TARGETS, INVALID));
        }

        @Test
        @DisplayName("should refuse the whole list when one target is not an address")
        void shouldRejectList_whenOneTargetInvalid() {
            assertOnly(with(CONSENT_TARGETS, TARGET + "\nftp://fake.example/p2"), error(CONSENT_TARGETS, INVALID));
        }

        @Test
        @DisplayName("should accept targets of 1,024 characters joined with commas and refuse 1,025 as too long")
        void shouldBoundTargets_atStoredLength() {
            String first = addressOfLength(512, 'a');
            String fits = addressOfLength(511, 'b');
            String overflows = addressOfLength(512, 'b');

            List<String> targets = accepted(with(CONSENT_TARGETS, first + "\n" + fits)).consentTargets();

            assertThat(String.join(",", targets)).hasSize(1024);
            assertOnly(with(CONSENT_TARGETS, first + "\n" + overflows), error(CONSENT_TARGETS, TOO_LONG));
        }
    }

    @Nested
    @DisplayName("default period")
    class DefaultPeriod {

        private Map<String, String> mode(String mode, String days, String from, String to) {
            Map<String, String> form = validForm();
            form.put(DEFAULT_SEARCH_MODE, mode);
            form.put(DEFAULT_SEARCH_DAYS, days);
            form.put(DEFAULT_RANGE_FROM_DAYS_AGO, from);
            form.put(DEFAULT_RANGE_TO_DAYS_AGO, to);
            return form;
        }

        @Test
        @DisplayName("should read a days-back default and ignore the range fields")
        void shouldReadDaysBack_ignoringRangeFields() {
            assertThat(accepted(mode("DAYS_BACK", "90", "abc", "-1")).defaultPeriod())
                    .isEqualTo(new DhdrSearchDefault(DhdrSearchMode.DAYS_BACK, 90, null, null));
        }

        @ParameterizedTest
        @ValueSource(ints = {1, 36_500})
        @DisplayName("should accept 1 and 36,500 days back")
        void shouldAcceptDaysBack_atBounds(int days) {
            assertThat(accepted(mode("DAYS_BACK", Integer.toString(days), "", "")).defaultPeriod().days())
                    .isEqualTo(days);
        }

        @ParameterizedTest
        @ValueSource(strings = {"0", "36501", "999999999"})
        @DisplayName("should refuse a number of days outside 1 to 36,500, with the bounds")
        void shouldRejectDaysBack_outsideBounds(String days) {
            assertOnly(mode("DAYS_BACK", days, "", ""), outOfRange(DEFAULT_SEARCH_DAYS, "1", "36500"));
        }

        @Test
        @DisplayName("should require the number of days for a days-back default, as a whole number")
        void shouldRequireDays_forDaysBack() {
            assertOnly(mode("DAYS_BACK", " ", "", ""), error(DEFAULT_SEARCH_DAYS, REQUIRED));
            assertOnly(mode("DAYS_BACK", "12.5", "", ""), error(DEFAULT_SEARCH_DAYS, INVALID));
        }

        @Test
        @DisplayName("should read a range as days ago and ignore the days-back field")
        void shouldReadRange_asDaysAgo() {
            assertThat(accepted(mode("DATE_RANGE", "abc", "30", "0")).defaultPeriod())
                    .isEqualTo(new DhdrSearchDefault(DhdrSearchMode.DATE_RANGE, null, 30, 0));
        }

        @ParameterizedTest
        @CsvSource({"0,0", "7,7", "36500,0", "36500,36500"})
        @DisplayName("should accept a range from 0 to 36,500 days ago whose start is no nearer than its end")
        void shouldAcceptRange_withinBounds(int from, int to) {
            assertThat(accepted(mode("DATE_RANGE", "", Integer.toString(from), Integer.toString(to))).defaultPeriod())
                    .isEqualTo(new DhdrSearchDefault(DhdrSearchMode.DATE_RANGE, null, from, to));
        }

        @Test
        @DisplayName("should refuse a range that starts nearer to today than it ends, on the start field")
        void shouldRejectRange_whenStartNearerThanEnd() {
            assertOnly(mode("DATE_RANGE", "", "5", "6"), new FieldError(DEFAULT_RANGE_FROM_DAYS_AGO, RANGE_ORDER, null,
                    null));
        }

        @ParameterizedTest
        @CsvSource({"36501,0,defaultRangeFromDaysAgo", "30,36501,defaultRangeToDaysAgo"})
        @DisplayName("should refuse either end past 36,500 days ago, with the bounds, and not check the order")
        void shouldRejectRangeEnd_pastBounds(String from, String to, String field) {
            assertOnly(mode("DATE_RANGE", "", from, to), outOfRange(field, "0", "36500"));
        }

        @Test
        @DisplayName("should report each end of a range on its own field")
        void shouldReportBothEnds_whenBothInvalid() {
            Result result = validate(mode("DATE_RANGE", "", " ", "x"));

            assertThat(result.errors()).containsExactly(error(DEFAULT_RANGE_FROM_DAYS_AGO, REQUIRED),
                    error(DEFAULT_RANGE_TO_DAYS_AGO, INVALID));
        }

        @Test
        @DisplayName("should read all available events without any number")
        void shouldReadAllEvents_withoutNumbers() {
            assertThat(accepted(mode("ALL_EVENTS", "", "x", "-1")).defaultPeriod())
                    .isEqualTo(new DhdrSearchDefault(DhdrSearchMode.ALL_EVENTS, null, null, null));
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"days_back", "LAST_YEAR"})
        @DisplayName("should refuse a mode it does not know and check no number for it")
        void shouldRejectMode_whenUnknown(String value) {
            assertOnly(mode(value, "abc", "x", "y"), error(DEFAULT_SEARCH_MODE, INVALID));
        }
    }

    @Nested
    @DisplayName("allEventsFromDate")
    class AllEventsFromDate {

        @ParameterizedTest
        @ValueSource(strings = {"1900-01-01", "2001-02-03", "2026-12-08"})
        @DisplayName("should accept a date from 1900-01-01 to today")
        void shouldAcceptEarliestDate_fromCenturyStartToToday(String value) {
            assertThat(accepted(with(ALL_EVENTS_FROM_DATE, value)).allEventsFromDate())
                    .isEqualTo(LocalDate.parse(value));
        }

        @ParameterizedTest
        @ValueSource(strings = {"1899-12-31", "2026-12-09", "2999-01-01"})
        @DisplayName("should refuse a date before 1900-01-01 or after today, with the bounds")
        void shouldRejectEarliestDate_outsideBounds(String value) {
            assertOnly(with(ALL_EVENTS_FROM_DATE, value), outOfRange(ALL_EVENTS_FROM_DATE, "1900-01-01", "2026-12-08"));
        }

        @Test
        @DisplayName("should take today from the caller")
        void shouldUseCallersToday_forUpperBound() {
            Result result = validator.validate(with(ALL_EVENTS_FROM_DATE, "2027-01-01"), LocalDate.of(2027, 1, 1));

            assertThat(result.isValid()).isTrue();
            assertThat(validator.validate(with(ALL_EVENTS_FROM_DATE, "2026-12-08"), LocalDate.of(2026, 12, 7)).errors())
                    .containsExactly(outOfRange(ALL_EVENTS_FROM_DATE, "1900-01-01", "2026-12-07"));
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {" "})
        @DisplayName("should require the date")
        void shouldRequireEarliestDate_whenBlank(String value) {
            assertOnly(with(ALL_EVENTS_FROM_DATE, value), error(ALL_EVENTS_FROM_DATE, REQUIRED));
        }

        @ParameterizedTest
        @ValueSource(strings = {"2026-02-30", "2026-2-3", "08/12/2026", "2026-12-08T00:00", "20261208", "yesterday"})
        @DisplayName("should refuse anything but a real date written yyyy-MM-dd")
        void shouldRejectEarliestDate_whenNotIsoDay(String value) {
            assertOnly(with(ALL_EVENTS_FROM_DATE, value), error(ALL_EVENTS_FROM_DATE, INVALID));
        }
    }

    @Nested
    @DisplayName("bounded numbers")
    class BoundedNumbers {

        @CsvSource({"pageSize,1,100", "maxEvents,1,10000", "searchDeadlineSeconds,30,180",
                "minTokenSecondsForOverride,90,480"})
        @ParameterizedTest
        @DisplayName("should accept each number at its lower and upper bound")
        void shouldAcceptNumber_atEachBound(String field, int min, int max) {
            assertThat(number(accepted(with(field, Integer.toString(min))), field)).isEqualTo(min);
            assertThat(number(accepted(with(field, Integer.toString(max))), field)).isEqualTo(max);
        }

        @CsvSource({"pageSize,1,100", "maxEvents,1,10000", "searchDeadlineSeconds,30,180",
                "minTokenSecondsForOverride,90,480"})
        @ParameterizedTest
        @DisplayName("should refuse each number just past either bound, with the bounds")
        void shouldRejectNumber_justPastEachBound(String field, int min, int max) {
            FieldError expected = outOfRange(field, Integer.toString(min), Integer.toString(max));

            assertOnly(with(field, Integer.toString(min - 1)), expected);
            assertOnly(with(field, Integer.toString(max + 1)), expected);
        }

        @ParameterizedTest
        @ValueSource(strings = {PAGE_SIZE, MAX_EVENTS, SEARCH_DEADLINE_SECONDS, MIN_TOKEN_SECONDS_FOR_OVERRIDE})
        @DisplayName("should require each number")
        void shouldRequireNumber_whenBlank(String field) {
            assertOnly(with(field, null), error(field, REQUIRED));
            assertOnly(with(field, "  "), error(field, REQUIRED));
        }

        @ParameterizedTest
        @ValueSource(strings = {PAGE_SIZE, MAX_EVENTS, SEARCH_DEADLINE_SECONDS, MIN_TOKEN_SECONDS_FOR_OVERRIDE})
        @DisplayName("should refuse anything but a whole number of at most nine digits")
        void shouldRejectNumber_whenNotWholeNumber(String field) {
            for (String value : List.of("abc", "-5", "+5", "1.5", "1e2", "1 000", "1234567890")) {
                assertOnly(with(field, value), error(field, INVALID));
            }
        }
    }

    @Nested
    @DisplayName("links")
    class Links {

        @ParameterizedTest
        @ValueSource(strings = {DISCLAIMER_INFO_URL, ODB_FORMULARY_URL, EAP_URL})
        @DisplayName("should accept an https address with a query and a fragment")
        void shouldAcceptLink_withQueryAndFragment(String field) {
            String value = "https://fake.example/a/b?c=d&e=f#g";

            assertThat(link(accepted(with(field, value)), field)).isEqualTo(value);
        }

        @ParameterizedTest
        @ValueSource(strings = {DISCLAIMER_INFO_URL, ODB_FORMULARY_URL, EAP_URL})
        @DisplayName("should accept 512 characters and refuse 513 as too long")
        void shouldBoundLink_atColumnLength(String field) {
            assertThat(link(accepted(with(field, addressOfLength(512, 'x'))), field)).hasSize(512);
            assertOnly(with(field, addressOfLength(513, 'x')), error(field, TOO_LONG));
        }

        @ParameterizedTest
        @ValueSource(strings = {DISCLAIMER_INFO_URL, ODB_FORMULARY_URL, EAP_URL})
        @DisplayName("should require each link")
        void shouldRequireLink_whenBlank(String field) {
            assertOnly(with(field, null), error(field, REQUIRED));
            assertOnly(with(field, " "), error(field, REQUIRED));
        }

        @ParameterizedTest
        @ValueSource(strings = {DISCLAIMER_INFO_URL, ODB_FORMULARY_URL, EAP_URL})
        @DisplayName("should refuse anything but an absolute https address with a host and no user")
        void shouldRejectLink_unlessPlainHttpsAddress(String field) {
            for (String value : List.of("http://fake.example/info", "HTTPS://fake.example/info", "javascript:alert(1)",
                    "data:text/html,x", "//fake.example/info", "fake.example/info", "https://", "https:///info",
                    "https://user:secret@fake.example/info", "https://fake.example/a b", "https://fake.example/\"x",
                    "https://fake.example/<x>", "https://fake.example/a\\b", "https://fake.\u00e9xample/info",
                    "https://fake.example/it's")) {
                assertOnly(with(field, value), error(field, INVALID));
            }
        }

        /**
         * The prescribing screen's script drops a link its own rule refuses, silently; every
         * address saved here must pass that rule, or the mandated coverage link never appears.
         * The character rule is read from the script itself, so a change on either side fails this.
         */
        @Test
        @DisplayName("should accept no character that the prescribing screen's script would drop")
        void shouldAcceptOnlyCharacters_theRxScreenScriptKeeps() throws Exception {
            String script = Files.readString(Path.of("src/main/webapp/share/javascript/dhdr/dhdr-rx-links.js"),
                    StandardCharsets.UTF_8);
            Matcher rule = Pattern.compile("var UNSAFE_ADDRESS = /(.+)/;").matcher(script);
            assertThat(rule.find()).as("UNSAFE_ADDRESS in dhdr-rx-links.js").isTrue();
            Pattern scriptRefuses = Pattern.compile(rule.group(1));
            int accepted = 0;
            for (char c = 0; c < 0x80; c++) {
                String value = "https://fake.example/a" + c + "b";
                if (DhdrSettingsValidator.isLinkAddress(value)) {
                    accepted++;
                    assertThat(scriptRefuses.matcher(value).find()).as("character U+%04X", (int) c).isFalse();
                }
            }
            assertThat(accepted).as("characters a saved link may carry").isGreaterThan(60);
        }

        /**
         * Hosts and ports, where {@code java.net.URI} and the browser's {@code new URL()} differ.
         * {@code scripts/dhdr-rx-links.test.js} checks that the script keeps every saved address
         * in the same file.
         */
        @Test
        @DisplayName("should save and refuse the shared address cases the prescribing screen's script is checked against")
        void shouldMatchSharedAddressCases_forHostsAndPorts() throws Exception {
            JsonNode cases = new ObjectMapper().readTree(
                    Path.of("scripts/fixtures/dhdr/rx-link-addresses.json").toFile());
            List<String> saved = new ArrayList<>();
            cases.get("saved").forEach(address -> saved.add(address.asText()));
            List<String> refused = new ArrayList<>();
            cases.get("refused").forEach(address -> refused.add(address.asText()));

            assertThat(saved).isNotEmpty().allMatch(DhdrSettingsValidator::isLinkAddress);
            assertThat(refused).isNotEmpty().noneMatch(DhdrSettingsValidator::isLinkAddress);
        }
    }

    @Nested
    @DisplayName("error order")
    class ErrorOrder {

        @Test
        @DisplayName("should report every problem at once, in the order of the form's fields")
        void shouldReportEveryProblem_inFormOrder() {
            Map<String, String> form = new HashMap<>();
            form.put(VERSION, "v1");
            form.put(ENABLED, "true");
            form.put(SERVICE_LABEL, " ");
            form.put(QUERY_PROFILE, "FAKE");
            form.put(FHIR_ISSUER_TOOLBAR_KEY, "FHIR iss");
            form.put(PCOI_TOOLBAR_KEY, "k".repeat(65));
            form.put(CONSENT_TARGETS, "ftp://fake.example/p");
            form.put(DEFAULT_SEARCH_MODE, "DATE_RANGE");
            form.put(DEFAULT_RANGE_FROM_DAYS_AGO, "x");
            form.put(DEFAULT_RANGE_TO_DAYS_AGO, "36501");
            form.put(ALL_EVENTS_FROM_DATE, "1899-12-31");
            form.put(PAGE_SIZE, "0");
            form.put(SEARCH_DEADLINE_SECONDS, "2m");
            form.put(MIN_TOKEN_SECONDS_FOR_OVERRIDE, "481");
            form.put(DISCLAIMER_INFO_URL, "http://fake.example/d");
            form.put(ODB_FORMULARY_URL, addressOfLength(513, 'o'));

            Result result = validate(form);

            assertThat(result.isValid()).isFalse();
            assertThat(result.command()).isNull();
            assertThat(result.errors()).containsExactly(
                    error(VERSION, INVALID),
                    error(SERVICE_LABEL, REQUIRED),
                    error(QUERY_PROFILE, INVALID),
                    error(ENDPOINT_VALUE, REQUIRED_TO_ENABLE),
                    error(FHIR_ISSUER_TOOLBAR_KEY, INVALID),
                    error(PCOI_TOOLBAR_KEY, TOO_LONG),
                    error(CMS_TOOLBAR_KEY, REQUIRED),
                    error(CONSENT_TARGETS, INVALID),
                    error(DEFAULT_RANGE_FROM_DAYS_AGO, INVALID),
                    outOfRange(DEFAULT_RANGE_TO_DAYS_AGO, "0", "36500"),
                    outOfRange(ALL_EVENTS_FROM_DATE, "1900-01-01", "2026-12-08"),
                    outOfRange(PAGE_SIZE, "1", "100"),
                    error(MAX_EVENTS, REQUIRED),
                    error(SEARCH_DEADLINE_SECONDS, INVALID),
                    outOfRange(MIN_TOKEN_SECONDS_FOR_OVERRIDE, "90", "480"),
                    error(DISCLAIMER_INFO_URL, INVALID),
                    error(ODB_FORMULARY_URL, TOO_LONG),
                    error(EAP_URL, REQUIRED));
            assertThat(result.errors()).extracting(FieldError::field)
                    .isSortedAccordingTo(Comparator.comparingInt(FIELDS::indexOf));
        }

        @Test
        @DisplayName("should give no command when any field has a problem")
        void shouldGiveNoCommand_whenOneFieldInvalid() {
            Result result = validate(with(EAP_URL, "http://fake.example/eap"));

            assertThat(result.command()).isNull();
            assertThat(result.isValid()).isFalse();
        }
    }
}
