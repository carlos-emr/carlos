/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 */
package io.github.carlos_emr.carlos.eform.viewmodel;

import java.util.List;

/**
 * Immutable page model for the eForm Generator ({@code eformGenerator.jsp}).
 *
 * @param indivicaPrintEnabled     whether {@code eform_generator_indivica_print_enabled} is active
 * @param indivicaFaxEnabled       whether {@code eform_generator_indivica_fax_enabled} is active
 * @param indivicaSignatureEnabled whether {@code eform_generator_indivica_signature_enabled} is active
 * @param imageNames               sorted filenames from the configured eForm images directory
 * @param dbTagNames               available {@code oscarDB} tag names from {@code EFormLoader}
 * @param settings                 values passed to the external generator script as JSON
 * @since 2027-01-01
 */
public record EFormGeneratorViewModel(
        boolean indivicaPrintEnabled,
        boolean indivicaFaxEnabled,
        boolean indivicaSignatureEnabled,
        List<String> imageNames,
        List<String> dbTagNames,
        Settings settings) {

    public EFormGeneratorViewModel {
        imageNames = imageNames == null ? List.of() : List.copyOf(imageNames);
        dbTagNames = dbTagNames == null ? List.of() : List.copyOf(dbTagNames);
    }

    public boolean isIndivicaPrintEnabled() {
        return indivicaPrintEnabled;
    }

    public boolean isIndivicaFaxEnabled() {
        return indivicaFaxEnabled;
    }

    public boolean isIndivicaSignatureEnabled() {
        return indivicaSignatureEnabled;
    }

    public List<String> getImageNames() {
        return imageNames;
    }

    public List<String> getDbTagNames() {
        return dbTagNames;
    }

    public Settings getSettings() {
        return settings;
    }

    /**
     * Client-side settings serialized as JSON onto the generator root element.
     *
     * @param contextPath              servlet context path
     * @param indivicaPrintEnabled     print feature flag
     * @param indivicaFaxEnabled       fax feature flag
     * @param indivicaSignatureEnabled signature feature flag
     * @param calendarLangFile         localized calendar script filename (e.g. {@code calendar-en.js})
     * @param loadImageAgainMessage    localized message prefix for reloading an image
     * @param loadImageAgainSuffix     localized message suffix for reloading an image
     * @param stampRefusedMessage      localized message when a signature stamp is refused
     * @param ticklerNotCreatedMessage localized warning when a tickler cannot be created
     * @param layoutSavedMessage       localized layout saved notice
     * @param layoutNotSavedMessage    localized layout save failure notice
     * @param layoutNotRestoredMessage localized layout restore failure notice
     */
    public record Settings(
            String contextPath,
            boolean indivicaPrintEnabled,
            boolean indivicaFaxEnabled,
            boolean indivicaSignatureEnabled,
            String calendarLangFile,
            String loadImageAgainMessage,
            String loadImageAgainSuffix,
            String stampRefusedMessage,
            String ticklerNotCreatedMessage,
            String layoutSavedMessage,
            String layoutNotSavedMessage,
            String layoutNotRestoredMessage) {
    }
}
