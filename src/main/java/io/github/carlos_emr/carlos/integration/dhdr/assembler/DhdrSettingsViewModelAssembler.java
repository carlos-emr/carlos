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

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrQueryProfile;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchMode;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConfig;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrGatewayTimeoutResolver;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSearchValidator;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.FieldError;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrNotice;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrSettingsViewModel;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.ResourceBundle;

/**
 * Builds the DHDR settings page's view model from DHDR's availability, which carries the stored
 * settings, and from a posted form that could not be saved. Pure: it reads nothing itself.
 *
 * @since 2026-12-08
 */
@Component
@Lazy
public class DhdrSettingsViewModelAssembler {

    /** The answer a settings page shows above its form. */
    public enum Outcome {
        /** The settings were saved. */
        SAVED("success"),
        /** The form matched the stored settings. */
        UNCHANGED(DhdrNotice.INFO),
        /** Someone else changed the settings first; the page shows theirs. */
        CONFLICT(DhdrNotice.WARNING),
        /** The posted form has problems; the page shows it again with them. */
        INVALID(DhdrNotice.DANGER),
        /** The settings could not be saved for a reason the user cannot correct. */
        FAILED(DhdrNotice.DANGER);

        private final String level;

        Outcome(String level) {
            this.level = level;
        }
    }

    private static final String KEY_PREFIX = "dhdr.settings.";

    /**
     * @param availability    DhdrAvailability DHDR's state, with the stored settings when they could be read
     * @param canWrite        boolean whether the user may save
     * @param posted          Map&lt;String, String&gt; a posted form to show again, or {@code null}
     *                        to show the stored settings
     * @param errors          List&lt;FieldError&gt; the posted form's problems; empty for none
     * @param outcome         Outcome the result to report, or {@code null}
     * @param gatewayTimeout  OptionalInt the gateway read timeout in force, empty when unknown
     * @param bundle          ResourceBundle the user's messages
     * @return DhdrSettingsViewModel the page's model
     */
    public DhdrSettingsViewModel assemble(DhdrAvailability availability, boolean canWrite,
            Map<String, String> posted, List<FieldError> errors, Outcome outcome, OptionalInt gatewayTimeout,
            ResourceBundle bundle) {
        Objects.requireNonNull(availability, "availability");
        Objects.requireNonNull(gatewayTimeout, "gatewayTimeout");
        List<FieldError> problems = errors == null ? List.of() : errors;
        DhdrNotice notice = outcome == null ? null
                : new DhdrNotice("settings", outcome.level, DhdrText.get(bundle, KEY_PREFIX + "outcome." + outcome.name()),
                        null, null, null, null, List.of(), List.of());
        String stateText = DhdrText.get(bundle, KEY_PREFIX + "state." + availability.state().name());
        List<String> missing = availability.missing().stream()
                .map(item -> DhdrText.get(bundle, KEY_PREFIX + "missing." + item.name()))
                .toList();

        DhdrSettings settings = availability.settings();
        if (settings == null) {
            return new DhdrSettingsViewModel(false,
                    DhdrText.get(bundle, KEY_PREFIX + "unreadable", DhdrAvailabilityResolver.MIGRATION),
                    canWrite, notice, List.of(), Map.of(), Map.of(), Map.of(), List.of(), List.of(),
                    availability.state().name(), stateText, missing, null, false);
        }

        List<String> messages = new ArrayList<>();
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError problem : problems) {
            String message = message(problem, bundle);
            messages.add(message);
            fieldErrors.putIfAbsent(problem.field(), message);
        }

        boolean low = gatewayTimeout.isPresent()
                && gatewayTimeout.getAsInt() < DhdrGatewayTimeoutResolver.RECOMMENDED_MINIMUM_SECONDS;
        String timeoutText = gatewayTimeout.isEmpty()
                ? DhdrText.get(bundle, KEY_PREFIX + "gatewayTimeout.unknown")
                : DhdrText.get(bundle, KEY_PREFIX + (low ? "gatewayTimeout.low" : "gatewayTimeout.ok"),
                        Integer.toString(gatewayTimeout.getAsInt()),
                        Integer.toString(DhdrGatewayTimeoutResolver.RECOMMENDED_MINIMUM_SECONDS));

        return new DhdrSettingsViewModel(true, null, canWrite, notice, messages, fieldErrors,
                posted == null ? storedValues(settings) : postedValues(posted),
                hints(bundle),
                Arrays.stream(DhdrQueryProfile.values()).map(Enum::name).toList(),
                Arrays.stream(DhdrSearchMode.values()).map(Enum::name).toList(),
                availability.state().name(), stateText, missing, timeoutText, low);
    }

    /** The version field's only problem is a form that did not come from this page as rendered. */
    private static String message(FieldError problem, ResourceBundle bundle) {
        if (DhdrSettingsValidator.VERSION.equals(problem.field())) {
            return DhdrText.get(bundle, KEY_PREFIX + "error.version");
        }
        String label = DhdrText.get(bundle, KEY_PREFIX + "label." + problem.field());
        return DhdrText.get(bundle, KEY_PREFIX + "error." + problem.code(), label, problem.min(), problem.max());
    }

    private static Map<String, String> storedValues(DhdrSettings settings) {
        Map<String, String> values = new LinkedHashMap<>();
        DhdrSearchDefault period = settings.defaultPeriod();
        values.put(DhdrSettingsValidator.VERSION, Long.toString(settings.version()));
        values.put(DhdrSettingsValidator.ENABLED, Boolean.toString(settings.enabled()));
        values.put(DhdrSettingsValidator.SERVICE_LABEL, settings.serviceLabel());
        values.put(DhdrSettingsValidator.QUERY_PROFILE,
                settings.queryProfile() == null ? "" : settings.queryProfile().name());
        values.put(DhdrSettingsValidator.ENDPOINT_VALUE, text(settings.endpointValue()));
        values.put(DhdrSettingsValidator.FHIR_ISSUER_TOOLBAR_KEY, settings.fhirIssuerToolbarKey());
        values.put(DhdrSettingsValidator.PCOI_TOOLBAR_KEY, settings.pcoiToolbarKey());
        values.put(DhdrSettingsValidator.CMS_TOOLBAR_KEY, settings.cmsToolbarKey());
        values.put(DhdrSettingsValidator.CONSENT_TARGETS, String.join("\n", settings.consentTargets()));
        values.put(DhdrSettingsValidator.DEFAULT_SEARCH_MODE, period.mode().name());
        // A range or "all events" default keeps the stored days (the persister leaves them), so an
        // administrator switching back to days-back is offered the earlier number, not the standard.
        values.put(DhdrSettingsValidator.DEFAULT_SEARCH_DAYS, Integer.toString(
                period.days() != null && period.days() > 0 ? period.days() : DhdrConfig.DEFAULT_SEARCH_DAYS));
        values.put(DhdrSettingsValidator.DEFAULT_RANGE_FROM_DAYS_AGO,
                period.mode() == DhdrSearchMode.DATE_RANGE ? Integer.toString(period.rangeFromDaysAgo()) : "");
        values.put(DhdrSettingsValidator.DEFAULT_RANGE_TO_DAYS_AGO,
                period.mode() == DhdrSearchMode.DATE_RANGE ? Integer.toString(period.rangeToDaysAgo()) : "");
        values.put(DhdrSettingsValidator.ALL_EVENTS_FROM_DATE, settings.allEventsFromDate().toString());
        values.put(DhdrSettingsValidator.PAGE_SIZE, Integer.toString(settings.pageSize()));
        values.put(DhdrSettingsValidator.MAX_EVENTS, Integer.toString(settings.maxEvents()));
        values.put(DhdrSettingsValidator.SEARCH_DEADLINE_SECONDS, Integer.toString(settings.searchDeadlineSeconds()));
        values.put(DhdrSettingsValidator.MIN_TOKEN_SECONDS_FOR_OVERRIDE,
                Integer.toString(settings.minTokenSecondsForOverride()));
        values.put(DhdrSettingsValidator.DISCLAIMER_INFO_URL, text(settings.disclaimerInfoUrl()));
        values.put(DhdrSettingsValidator.ODB_FORMULARY_URL, text(settings.odbFormularyUrl()));
        values.put(DhdrSettingsValidator.EAP_URL, text(settings.eapUrl()));
        return values;
    }

    /** The form as posted, so that nothing the administrator typed is lost to a problem elsewhere. */
    private static Map<String, String> postedValues(Map<String, String> posted) {
        Map<String, String> values = new LinkedHashMap<>();
        for (String field : DhdrSettingsValidator.FIELDS) {
            values.put(field, text(posted.get(field)));
        }
        values.put(DhdrSettingsValidator.ENABLED, Boolean.toString("true".equals(posted.get(DhdrSettingsValidator.ENABLED))));
        return values;
    }

    private static Map<String, String> hints(ResourceBundle bundle) {
        Map<String, String> hints = new LinkedHashMap<>();
        String maxDays = Integer.toString(DhdrSearchValidator.MAX_DAYS_BACK);
        hints.put(DhdrSettingsValidator.SERVICE_LABEL, DhdrText.get(bundle, KEY_PREFIX + "hint.length",
                Integer.toString(DhdrSettingsValidator.MAX_SERVICE_LABEL_LENGTH)));
        hints.put(DhdrSettingsValidator.ENDPOINT_VALUE, DhdrText.get(bundle, KEY_PREFIX + "hint.endpointValue"));
        String toolbarHint = DhdrText.get(bundle, KEY_PREFIX + "hint.toolbarKey");
        hints.put(DhdrSettingsValidator.FHIR_ISSUER_TOOLBAR_KEY, toolbarHint);
        hints.put(DhdrSettingsValidator.PCOI_TOOLBAR_KEY, toolbarHint);
        hints.put(DhdrSettingsValidator.CMS_TOOLBAR_KEY, toolbarHint);
        hints.put(DhdrSettingsValidator.CONSENT_TARGETS, DhdrText.get(bundle, KEY_PREFIX + "hint.consentTargets"));
        hints.put(DhdrSettingsValidator.DEFAULT_SEARCH_DAYS, range(bundle, "1", maxDays));
        hints.put(DhdrSettingsValidator.DEFAULT_RANGE_FROM_DAYS_AGO,
                DhdrText.get(bundle, KEY_PREFIX + "hint.rangeDefault", maxDays));
        hints.put(DhdrSettingsValidator.DEFAULT_RANGE_TO_DAYS_AGO, DhdrText.get(bundle, KEY_PREFIX + "hint.rangeTo"));
        hints.put(DhdrSettingsValidator.ALL_EVENTS_FROM_DATE, DhdrText.get(bundle, KEY_PREFIX + "hint.allEventsFromDate",
                DhdrSearchValidator.EARLIEST_DATE.toString()));
        hints.put(DhdrSettingsValidator.PAGE_SIZE, DhdrText.get(bundle, KEY_PREFIX + "hint.pageSize",
                Integer.toString(DhdrSettingsValidator.MIN_PAGE_SIZE), Integer.toString(DhdrSettingsValidator.MAX_PAGE_SIZE)));
        hints.put(DhdrSettingsValidator.MAX_EVENTS, range(bundle, Integer.toString(DhdrSettingsValidator.MIN_MAX_EVENTS),
                Integer.toString(DhdrSettingsValidator.MAX_MAX_EVENTS)));
        hints.put(DhdrSettingsValidator.SEARCH_DEADLINE_SECONDS, DhdrText.get(bundle, KEY_PREFIX + "hint.deadline",
                Integer.toString(DhdrSettingsValidator.MIN_DEADLINE_SECONDS),
                Integer.toString(DhdrSettingsValidator.MAX_DEADLINE_SECONDS)));
        hints.put(DhdrSettingsValidator.MIN_TOKEN_SECONDS_FOR_OVERRIDE, DhdrText.get(bundle, KEY_PREFIX + "hint.minToken",
                Integer.toString(DhdrSettingsValidator.MIN_TOKEN_SECONDS),
                Integer.toString(DhdrSettingsValidator.MAX_TOKEN_SECONDS)));
        String linkHint = DhdrText.get(bundle, KEY_PREFIX + "hint.link",
                Integer.toString(DhdrSettingsValidator.MAX_LINK_LENGTH));
        hints.put(DhdrSettingsValidator.DISCLAIMER_INFO_URL, linkHint);
        hints.put(DhdrSettingsValidator.ODB_FORMULARY_URL, linkHint);
        hints.put(DhdrSettingsValidator.EAP_URL, linkHint);
        return hints;
    }

    private static String range(ResourceBundle bundle, String min, String max) {
        return DhdrText.get(bundle, KEY_PREFIX + "hint.range", min, max);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
