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
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrEndpointResolver;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Reads and checks the DHDR settings an administrator posts (plan section 13). Pure: it looks at
 * the posted values and today's date and nothing else.
 *
 * <p>The rules: a service label of 1 to 64 characters; a query shape this release knows; an
 * endpoint value of plain path segments, required while DHDR is switched on; toolbar keys of 1 to
 * 64 letters, digits and {@code . _ : ~ -}; one or more consent targets, each an absolute
 * {@code http} or {@code https} address without a query of at most 512 characters, 1,024
 * characters in all; a default
 * period of 1 to {@value DhdrSearchValidator#MAX_DAYS_BACK} days back, or "from N days ago to M
 * days ago" with N no smaller than M, or all available events; an early date from 1900-01-01 to
 * today; a page size of {@value #MIN_PAGE_SIZE} to {@value #MAX_PAGE_SIZE}; an event limit of
 * {@value #MIN_MAX_EVENTS} to {@value #MAX_MAX_EVENTS}; a search deadline of
 * {@value #MIN_DEADLINE_SECONDS} to {@value #MAX_DEADLINE_SECONDS} seconds; a minimum token life
 * of {@value #MIN_TOKEN_SECONDS} to {@value #MAX_TOKEN_SECONDS} seconds; and three {@code https}
 * links of at most 512 characters.</p>
 *
 * <p>The deadline's upper bound keeps every search inside the packaged web server's 300-second
 * limit (plan section 5.1). The token bound is the time a consent override needs: the prompt, the
 * viewlet and the search sent again (section 6.5).</p>
 *
 * @since 2026-12-08
 */
@Component
@Lazy
public class DhdrSettingsValidator {

    /** The form's field names, which are also the names of its request parameters. */
    public static final String VERSION = "version";
    public static final String ENABLED = "enabled";
    public static final String SERVICE_LABEL = "serviceLabel";
    public static final String QUERY_PROFILE = "queryProfile";
    public static final String ENDPOINT_VALUE = "endpointValue";
    public static final String FHIR_ISSUER_TOOLBAR_KEY = "fhirIssuerToolbarKey";
    public static final String PCOI_TOOLBAR_KEY = "pcoiToolbarKey";
    public static final String CMS_TOOLBAR_KEY = "cmsToolbarKey";
    public static final String CONSENT_TARGETS = "consentTargets";
    public static final String DEFAULT_SEARCH_MODE = "defaultSearchMode";
    public static final String DEFAULT_SEARCH_DAYS = "defaultSearchDays";
    public static final String DEFAULT_RANGE_FROM_DAYS_AGO = "defaultRangeFromDaysAgo";
    public static final String DEFAULT_RANGE_TO_DAYS_AGO = "defaultRangeToDaysAgo";
    public static final String ALL_EVENTS_FROM_DATE = "allEventsFromDate";
    public static final String PAGE_SIZE = "pageSize";
    public static final String MAX_EVENTS = "maxEvents";
    public static final String SEARCH_DEADLINE_SECONDS = "searchDeadlineSeconds";
    public static final String MIN_TOKEN_SECONDS_FOR_OVERRIDE = "minTokenSecondsForOverride";
    public static final String DISCLAIMER_INFO_URL = "disclaimerInfoUrl";
    public static final String ODB_FORMULARY_URL = "odbFormularyUrl";
    public static final String EAP_URL = "eapUrl";

    /** Every field the form posts, in the order the page shows them. */
    public static final List<String> FIELDS = List.of(VERSION, ENABLED, SERVICE_LABEL, QUERY_PROFILE,
            ENDPOINT_VALUE, FHIR_ISSUER_TOOLBAR_KEY, PCOI_TOOLBAR_KEY, CMS_TOOLBAR_KEY, CONSENT_TARGETS,
            DEFAULT_SEARCH_MODE, DEFAULT_SEARCH_DAYS, DEFAULT_RANGE_FROM_DAYS_AGO, DEFAULT_RANGE_TO_DAYS_AGO,
            ALL_EVENTS_FROM_DATE, PAGE_SIZE, MAX_EVENTS, SEARCH_DEADLINE_SECONDS, MIN_TOKEN_SECONDS_FOR_OVERRIDE,
            DISCLAIMER_INFO_URL, ODB_FORMULARY_URL, EAP_URL);

    /** A value is needed and none was given. */
    public static final String REQUIRED = "REQUIRED";
    /** The value is longer than the field holds. */
    public static final String TOO_LONG = "TOO_LONG";
    /** The value is not of the form the field takes. */
    public static final String INVALID = "INVALID";
    /** A number or date outside the field's bounds; the error carries them. */
    public static final String OUT_OF_RANGE = "OUT_OF_RANGE";
    /** DHDR is being switched on without an endpoint value. */
    public static final String REQUIRED_TO_ENABLE = "REQUIRED_TO_ENABLE";
    /** A range default whose start is nearer to today than its end. */
    public static final String RANGE_ORDER = "RANGE_ORDER";

    public static final int MAX_SERVICE_LABEL_LENGTH = 64;
    public static final int MAX_TOOLBAR_KEY_LENGTH = 64;
    public static final int MAX_CONSENT_TARGETS_LENGTH = 1024;
    public static final int MAX_LINK_LENGTH = 512;
    public static final int MIN_PAGE_SIZE = 1;
    public static final int MAX_PAGE_SIZE = 100;
    public static final int MIN_MAX_EVENTS = 1;
    public static final int MAX_MAX_EVENTS = 10_000;
    public static final int MIN_DEADLINE_SECONDS = 30;
    public static final int MAX_DEADLINE_SECONDS = 180;
    public static final int MIN_TOKEN_SECONDS = 90;
    public static final int MAX_TOKEN_SECONDS = 480;

    private static final Pattern TOOLBAR_KEY = Pattern.compile("^[A-Za-z0-9._:~-]+$");
    private static final Pattern WHOLE_NUMBER = Pattern.compile("^[0-9]{1,9}$");
    private static final Pattern VERSION_NUMBER = Pattern.compile("^[0-9]{1,18}$");
    /** An IPv4 address written the one way a browser shows it: four parts of 0 to 255, no leading zeros. */
    private static final Pattern DOTTED_QUAD = Pattern.compile(
            "^(25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])(\\.(25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])){3}$");
    /** A last label that makes a browser read the whole host as an IPv4 address: digits, or 0x hex. */
    private static final Pattern NUMBER_LABEL = Pattern.compile("^([0-9]+|0[xX][0-9A-Fa-f]*)$");
    /** A punycode label, which a browser decodes and drops when it does not decode cleanly. */
    private static final Pattern PUNYCODE_LABEL = Pattern.compile("^[xX][nN]--");
    private static final DateTimeFormatter ISO_DAY =
            DateTimeFormatter.ofPattern("uuuu-MM-dd", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);

    /**
     * One problem with one field.
     *
     * @param field String the field, one of {@link #FIELDS}
     * @param code  String the problem, one of the codes this class declares
     * @param min   String the lower bound, for {@link #OUT_OF_RANGE}; otherwise {@code null}
     * @param max   String the upper bound, for {@link #OUT_OF_RANGE}; otherwise {@code null}
     */
    public record FieldError(String field, String code, String min, String max) {

        /** Requires the field and the code. */
        public FieldError {
            Objects.requireNonNull(field, "field");
            Objects.requireNonNull(code, "code");
        }
    }

    /**
     * The settings read from a form, or the reasons they could not be.
     *
     * @param command DhdrSettingsUpdateCommand the settings, or {@code null} when there are errors
     * @param errors  List&lt;FieldError&gt; the problems, in the order of the form's fields
     */
    public record Result(DhdrSettingsUpdateCommand command, List<FieldError> errors) {

        /** Copies the list. */
        public Result {
            errors = errors == null ? List.of() : List.copyOf(errors);
        }

        /**
         * @return boolean whether the settings can be saved
         */
        public boolean isValid() {
            return errors.isEmpty() && command != null;
        }
    }

    /**
     * Reads the settings a form posted.
     *
     * @param posted Map&lt;String, String&gt; the posted values by field name; a field that was
     *               not posted is absent or {@code null}
     * @param today  LocalDate today's date at the clinic
     * @return Result the settings, or the problems
     */
    public Result validate(Map<String, String> posted, LocalDate today) {
        Objects.requireNonNull(posted, "posted");
        Objects.requireNonNull(today, "today");
        List<FieldError> errors = new ArrayList<>();

        String versionText = trimmed(posted.get(VERSION));
        Long version = versionText != null && VERSION_NUMBER.matcher(versionText).matches()
                ? Long.valueOf(versionText) : null;
        if (version == null) {
            errors.add(error(VERSION, INVALID));
        }
        // A checkbox posts its value only when ticked.
        boolean enabled = "true".equals(posted.get(ENABLED));

        String serviceLabel = text(posted, SERVICE_LABEL, MAX_SERVICE_LABEL_LENGTH, errors);
        DhdrQueryProfile queryProfile = DhdrQueryProfile.fromCode(posted.get(QUERY_PROFILE)).orElse(null);
        if (queryProfile == null) {
            // The page offers an empty choice while no known shape is stored, so none is saved unasked.
            errors.add(error(QUERY_PROFILE, trimmed(posted.get(QUERY_PROFILE)) == null ? REQUIRED : INVALID));
        }
        String endpointValue = endpointValue(posted.get(ENDPOINT_VALUE), enabled, errors);
        String fhirKey = toolbarKey(posted, FHIR_ISSUER_TOOLBAR_KEY, errors);
        String pcoiKey = toolbarKey(posted, PCOI_TOOLBAR_KEY, errors);
        String cmsKey = toolbarKey(posted, CMS_TOOLBAR_KEY, errors);
        List<String> consentTargets = consentTargets(posted.get(CONSENT_TARGETS), errors);
        DhdrSearchDefault defaultPeriod = defaultPeriod(posted, errors);
        LocalDate allEventsFrom = allEventsFrom(posted.get(ALL_EVENTS_FROM_DATE), today, errors);
        Integer pageSize = bounded(posted, PAGE_SIZE, MIN_PAGE_SIZE, MAX_PAGE_SIZE, errors);
        Integer maxEvents = bounded(posted, MAX_EVENTS, MIN_MAX_EVENTS, MAX_MAX_EVENTS, errors);
        Integer deadline = bounded(posted, SEARCH_DEADLINE_SECONDS, MIN_DEADLINE_SECONDS, MAX_DEADLINE_SECONDS, errors);
        Integer minToken = bounded(posted, MIN_TOKEN_SECONDS_FOR_OVERRIDE, MIN_TOKEN_SECONDS, MAX_TOKEN_SECONDS, errors);
        String disclaimerUrl = link(posted, DISCLAIMER_INFO_URL, errors);
        String formularyUrl = link(posted, ODB_FORMULARY_URL, errors);
        String eapUrl = link(posted, EAP_URL, errors);

        if (!errors.isEmpty()) {
            return new Result(null, inFormOrder(errors));
        }
        return new Result(new DhdrSettingsUpdateCommand(version, enabled, serviceLabel, queryProfile, endpointValue,
                fhirKey, pcoiKey, cmsKey, consentTargets, defaultPeriod, allEventsFrom, pageSize, maxEvents,
                deadline, minToken, disclaimerUrl, formularyUrl, eapUrl), List.of());
    }

    private static String endpointValue(String raw, boolean enabled, List<FieldError> errors) {
        String value = trimmed(raw);
        if (value == null) {
            if (enabled) {
                errors.add(error(ENDPOINT_VALUE, REQUIRED_TO_ENABLE));
            }
            return null;
        }
        if (!DhdrEndpointResolver.isPlainEndpointValue(value)) {
            errors.add(error(ENDPOINT_VALUE, INVALID));
            return null;
        }
        return value;
    }

    private static String text(Map<String, String> posted, String field, int maxLength, List<FieldError> errors) {
        String value = trimmed(posted.get(field));
        if (value == null) {
            errors.add(error(field, REQUIRED));
            return null;
        }
        if (value.length() > maxLength) {
            errors.add(error(field, TOO_LONG));
            return null;
        }
        if (hasControlCharacter(value)) {
            errors.add(error(field, INVALID));
            return null;
        }
        return value;
    }

    private static String toolbarKey(Map<String, String> posted, String field, List<FieldError> errors) {
        String value = text(posted, field, MAX_TOOLBAR_KEY_LENGTH, errors);
        if (value != null && !TOOLBAR_KEY.matcher(value).matches()) {
            errors.add(error(field, INVALID));
            return null;
        }
        return value;
    }

    /** One target per line; commas also separate targets, because the stored value is comma-separated. */
    private static List<String> consentTargets(String raw, List<FieldError> errors) {
        List<String> targets = new ArrayList<>();
        if (raw != null) {
            for (String part : raw.split("[\\r\\n,]+")) {
                String target = part.trim();
                if (!target.isEmpty() && !targets.contains(target)) {
                    targets.add(target);
                }
            }
        }
        if (targets.isEmpty()) {
            errors.add(error(CONSENT_TARGETS, REQUIRED));
            return List.of();
        }
        if (String.join(",", targets).length() > MAX_CONSENT_TARGETS_LENGTH) {
            errors.add(error(CONSENT_TARGETS, TOO_LONG));
            return List.of();
        }
        for (String target : targets) {
            if (!isAddress(target, false)) {
                errors.add(error(CONSENT_TARGETS, INVALID));
                return List.of();
            }
        }
        return targets;
    }

    private static DhdrSearchDefault defaultPeriod(Map<String, String> posted, List<FieldError> errors) {
        DhdrSearchMode mode = DhdrSearchMode.fromCode(posted.get(DEFAULT_SEARCH_MODE)).orElse(null);
        if (mode == null) {
            errors.add(error(DEFAULT_SEARCH_MODE, INVALID));
            return null;
        }
        return switch (mode) {
            case DAYS_BACK -> {
                Integer days = bounded(posted, DEFAULT_SEARCH_DAYS, 1, DhdrSearchValidator.MAX_DAYS_BACK, errors);
                yield days == null ? null : new DhdrSearchDefault(DhdrSearchMode.DAYS_BACK, days, null, null);
            }
            case DATE_RANGE -> {
                Integer from = bounded(posted, DEFAULT_RANGE_FROM_DAYS_AGO, 0, DhdrSearchValidator.MAX_DAYS_BACK, errors);
                Integer to = bounded(posted, DEFAULT_RANGE_TO_DAYS_AGO, 0, DhdrSearchValidator.MAX_DAYS_BACK, errors);
                if (from == null || to == null) {
                    yield null;
                }
                if (from < to) {
                    errors.add(error(DEFAULT_RANGE_FROM_DAYS_AGO, RANGE_ORDER));
                    yield null;
                }
                yield new DhdrSearchDefault(DhdrSearchMode.DATE_RANGE, null, from, to);
            }
            case ALL_EVENTS -> new DhdrSearchDefault(DhdrSearchMode.ALL_EVENTS, null, null, null);
        };
    }

    private static LocalDate allEventsFrom(String raw, LocalDate today, List<FieldError> errors) {
        String value = trimmed(raw);
        if (value == null) {
            errors.add(error(ALL_EVENTS_FROM_DATE, REQUIRED));
            return null;
        }
        LocalDate date;
        try {
            date = LocalDate.parse(value, ISO_DAY);
        } catch (DateTimeParseException notADate) {
            errors.add(error(ALL_EVENTS_FROM_DATE, INVALID));
            return null;
        }
        if (date.isBefore(DhdrSearchValidator.EARLIEST_DATE) || date.isAfter(today)) {
            errors.add(new FieldError(ALL_EVENTS_FROM_DATE, OUT_OF_RANGE,
                    DhdrSearchValidator.EARLIEST_DATE.toString(), today.toString()));
            return null;
        }
        return date;
    }

    private static Integer bounded(Map<String, String> posted, String field, int min, int max, List<FieldError> errors) {
        String value = trimmed(posted.get(field));
        if (value == null) {
            errors.add(error(field, REQUIRED));
            return null;
        }
        if (!WHOLE_NUMBER.matcher(value).matches()) {
            errors.add(error(field, INVALID));
            return null;
        }
        int number = Integer.parseInt(value);
        if (number < min || number > max) {
            errors.add(new FieldError(field, OUT_OF_RANGE, Integer.toString(min), Integer.toString(max)));
            return null;
        }
        return number;
    }

    private static String link(Map<String, String> posted, String field, List<FieldError> errors) {
        String value = trimmed(posted.get(field));
        if (value == null) {
            errors.add(error(field, REQUIRED));
            return null;
        }
        if (value.length() > MAX_LINK_LENGTH) {
            errors.add(error(field, TOO_LONG));
            return null;
        }
        if (!isAddress(value, true)) {
            errors.add(error(field, INVALID));
            return null;
        }
        return value;
    }

    /**
     * Whether a stored link would be accepted by this page: an {@code https} address with a host
     * name or plain IPv4 address, a port, if any, from 1 to 65535, no user information and no
     * space, quote, angle bracket, backslash or control character, of at most
     * {@value #MAX_LINK_LENGTH} characters. The prescribing screen shows a coverage link
     * only when this holds, whatever was written to the database.
     *
     * @param value String the stored address, or {@code null}
     * @return boolean {@code true} when the address is a link this page would save
     */
    public static boolean isLinkAddress(String value) {
        return value != null && isAddress(value, true);
    }

    /**
     * An absolute address with a host and no user information, written with a lower-case scheme.
     * A link must be {@code https} and may carry a query or fragment; a consent target is a
     * canonical profile address, {@code http} or {@code https}, with neither.
     */
    private static boolean isAddress(String value, boolean link) {
        if (value.length() > MAX_LINK_LENGTH || hasUnsafeCharacter(value)) {
            return false;
        }
        boolean schemeAllowed = link
                ? value.startsWith("https://")
                : value.startsWith("https://") || value.startsWith("http://");
        if (!schemeAllowed) {
            return false;
        }
        try {
            URI uri = new URI(value);
            return uri.getHost() != null && isPlainHost(uri.getHost()) && uri.getRawUserInfo() == null
                    && (uri.getPort() == -1 || (uri.getPort() >= 1 && uri.getPort() <= 65535))
                    && (link || (uri.getRawQuery() == null && uri.getRawFragment() == null));
        } catch (URISyntaxException malformed) {
            return false;
        }
    }

    /**
     * A host the browser reads as written. {@code java.net.URI} keeps some hosts that the
     * prescribing screen's {@code new URL()} refuses or reads as another address: a number past
     * 4294967295, hex or short IPv4 forms, punycode that does not decode, an IPv6 zone. A link
     * saved here that the script then dropped would leave the mandated coverage link missing
     * without a word, so only names and plain IPv4 addresses are accepted. The cases both sides
     * are checked against are in {@code scripts/fixtures/dhdr/rx-link-addresses.json}.
     */
    private static boolean isPlainHost(String host) {
        if (host.isEmpty() || host.startsWith("[")) {
            return false;
        }
        if (DOTTED_QUAD.matcher(host).matches()) {
            return true;
        }
        String[] labels = (host.endsWith(".") ? host.substring(0, host.length() - 1) : host).split("\\.", -1);
        for (String label : labels) {
            if (label.isEmpty() || PUNYCODE_LABEL.matcher(label).find()) {
                return false;
            }
        }
        return !NUMBER_LABEL.matcher(labels[labels.length - 1]).matches();
    }

    private static List<FieldError> inFormOrder(List<FieldError> errors) {
        List<FieldError> ordered = new ArrayList<>(errors);
        ordered.sort((a, b) -> Integer.compare(FIELDS.indexOf(a.field()), FIELDS.indexOf(b.field())));
        return ordered;
    }

    private static FieldError error(String field, String code) {
        return new FieldError(field, code, null, null);
    }

    private static String trimmed(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static boolean hasControlCharacter(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < ' ' || c == 0x7F) {
                return true;
            }
        }
        return false;
    }

    /**
     * Spaces, control characters, anything outside ASCII, and the characters that end an attribute
     * or tag. The prescribing screen's {@code dhdr-rx-links.js} refuses the same printable
     * characters ({@code UNSAFE_ADDRESS}); were this rule looser, a link saved here would be
     * dropped there without a word, and the mandated coverage link would not appear.
     */
    private static boolean hasUnsafeCharacter(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c <= ' ' || c >= 0x7F || c == '\\' || c == '"' || c == '\'' || c == '<' || c == '>') {
                return true;
            }
        }
        return false;
    }
}
