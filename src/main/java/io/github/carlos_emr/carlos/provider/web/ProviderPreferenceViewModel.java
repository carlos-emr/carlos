/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.provider.web;

import java.util.List;

/**
 * The part of the Preferences page that is stored in the row of the provider, not as single settings.
 *
 * @param startHour      the first hour of the schedule
 * @param endHour        the last hour of the schedule
 * @param everyMin       the length of a place in the schedule in minutes
 * @param groupNo        the group that the schedule shows, empty for none
 * @param billingForm    the bill form that opens, {@code no} for none
 * @param dxCode         the diagnostic code of a new bill, empty for none
 * @param printsQrCodes  whether a prescription is printed with a QR code
 * @param linkNameLength how many characters of a form's name an appointment shows
 * @param encounterForms all forms that an appointment can link
 * @param eForms         all eForms that an appointment can link
 * @param quickLinks     the provider's own links on an appointment
 * @since 2026-12-31
 */
public record ProviderPreferenceViewModel(String startHour, String endHour, String everyMin, String groupNo, String billingForm,
        String dxCode, boolean printsQrCodes, int linkNameLength, List<Choice> encounterForms, List<Choice> eForms,
        List<Link> quickLinks) {

    public ProviderPreferenceViewModel {
        encounterForms = List.copyOf(encounterForms);
        eForms = List.copyOf(eForms);
        quickLinks = List.copyOf(quickLinks);
    }

    /** A box of a list, with the value that it sends and the name that it shows. */
    public record Choice(String value, String name, boolean ticked) {
    }

    public record Link(String name, String url) {
    }
}
