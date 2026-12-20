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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrPatientIdentity;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchMode;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchPeriod;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrPatientIdentityLoader;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSearchDefaultResolver;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrDisplayDates;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrMessages;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSearchValidator;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrHistoryViewModel;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.TreeMap;

/**
 * The DHDR page as it opens for one patient (plan section 11.3): the CARLOS side of the identity,
 * the period of the first search, whether DHDR is set up and what is missing if not, the
 * disclaimer, and the labels the page's scripts use. Presentation only; it writes nothing.
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class DhdrHistoryViewModelAssembler {

    /** The labels handed to the page's scripts: every key of the DHDR page. */
    static final String SCRIPT_LABEL_PREFIX = "dhdr.history.";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final DhdrPatientIdentityLoader identityLoader;
    private final DhdrSearchDefaultResolver defaultResolver;

    /**
     * @param identityLoader  DhdrPatientIdentityLoader reads the CARLOS patient
     * @param defaultResolver DhdrSearchDefaultResolver picks the first search's period
     */
    public DhdrHistoryViewModelAssembler(
            DhdrPatientIdentityLoader identityLoader, DhdrSearchDefaultResolver defaultResolver) {
        this.identityLoader = Objects.requireNonNull(identityLoader, "identityLoader");
        this.defaultResolver = Objects.requireNonNull(defaultResolver, "defaultResolver");
    }

    /**
     * @param demographicNo  int the patient, whom the caller may access
     * @param providerNo     String the signed-in user
     * @param availability   DhdrAvailability DHDR's state; DHDR must be enabled
     * @param canSaveDefault boolean whether the user may save their own default
     * @param locale         Locale the page's language
     * @param today          LocalDate today's date at the clinic
     * @return Optional&lt;DhdrHistoryViewModel&gt; the page, or empty when the patient record does not exist
     */
    public Optional<DhdrHistoryViewModel> assemble(int demographicNo, String providerNo, DhdrAvailability availability,
            boolean canSaveDefault, Locale locale, LocalDate today) {
        Objects.requireNonNull(availability, "availability");
        Objects.requireNonNull(locale, "locale");
        Objects.requireNonNull(today, "today");
        Optional<DhdrPatientIdentity> patient = identityLoader.load(demographicNo);
        if (patient.isEmpty()) {
            return Optional.empty();
        }
        ResourceBundle bundle = ResourceBundle.getBundle(DhdrText.BUNDLE, locale);
        DhdrSettings settings = availability.settings();
        DhdrSearchDefault first = defaultResolver.resolve(
                providerNo, settings == null ? null : settings.defaultPeriod(), today);
        DhdrSearchPeriod period = first.toPeriod(today);
        LocalDate rangeFrom;
        LocalDate rangeTo;
        if (period.mode() == DhdrSearchMode.DATE_RANGE) {
            rangeFrom = period.from();
            rangeTo = period.to();
        } else {
            rangeFrom = today.minusDays(dayCount(first));
            rangeTo = today;
        }
        List<String> missing = new ArrayList<>();
        if (!availability.isAvailable()) {
            for (DhdrAvailability.Missing item : availability.missing()) {
                missing.add(DhdrText.get(bundle, SCRIPT_LABEL_PREFIX + "label.setup." + item.name()));
            }
        }
        String url = settings == null || settings.disclaimerInfoUrl() == null ? "" : settings.disclaimerInfoUrl().trim();
        return Optional.of(new DhdrHistoryViewModel(
                demographicNo,
                locale,
                settings == null || settings.serviceLabel() == null ? "DHDR" : settings.serviceLabel(),
                patientName(patient.get()),
                DhdrIdentityComparisons.compare(patient.get(), null, bundle, today),
                availability.isAvailable(),
                missing,
                first.mode().name(),
                String.valueOf(dayCount(first)),
                DhdrDisplayDates.date(rangeFrom),
                DhdrDisplayDates.date(rangeTo),
                DhdrDisplayDates.date(today),
                DhdrDisplayDates.date(today.plusDays(1)),
                DhdrDisplayDates.date(DhdrSearchValidator.EARLIEST_DATE),
                DhdrSearchValidator.MAX_DAYS_BACK,
                canSaveDefault,
                DhdrMessages.disclaimerBeforeLink(),
                url,
                DhdrMessages.disclaimerAfterLink(),
                labelsJson(bundle)));
    }

    /** The days shown in the days-back field: the default's own, else the standard 120. */
    private static int dayCount(DhdrSearchDefault value) {
        return value.mode() == DhdrSearchMode.DAYS_BACK ? value.days() : DhdrSearchDefault.STANDARD.days();
    }

    private static String patientName(DhdrPatientIdentity patient) {
        String last = Objects.toString(patient.familyName(), "").trim();
        String first = patient.givenNames().isEmpty() ? "" : patient.givenNames().get(0).trim();
        if (!last.isEmpty() && !first.isEmpty()) {
            return last + ", " + first;
        }
        return last.isEmpty() ? first : last;
    }

    /**
     * The DHDR page's labels as one JSON object, which the page puts in an HTML-attribute-encoded
     * data attribute for its scripts.
     */
    static String labelsJson(ResourceBundle bundle) {
        Map<String, String> labels = new TreeMap<>();
        for (Enumeration<String> keys = bundle.getKeys(); keys.hasMoreElements(); ) {
            String key = keys.nextElement();
            if (key.startsWith(SCRIPT_LABEL_PREFIX)) {
                labels.put(key.substring(SCRIPT_LABEL_PREFIX.length()), bundle.getString(key));
            }
        }
        labels.put("mandated.noRecords", DhdrMessages.NO_RECORDS);
        labels.put("mandated.consentBlocked", DhdrMessages.CONSENT_BLOCKED);
        labels.put("mandated.consentRefused", DhdrMessages.CONSENT_REFUSED);
        labels.put("mandated.consentCancelled", DhdrMessages.CONSENT_CANCELLED);
        try {
            return JSON.writeValueAsString(Collections.unmodifiableMap(labels));
        } catch (JsonProcessingException cannotHappen) {
            throw new IllegalStateException("labels could not be written as JSON", cannotHappen);
        }
    }
}
