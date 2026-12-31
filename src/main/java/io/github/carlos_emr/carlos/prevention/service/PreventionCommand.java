/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prevention.service;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A prevention as somebody has entered it.
 *
 * @param patient      the canonical number of the patient
 * @param recordId     the record to change or to delete; {@code null} for a new one
 * @param date         a day, a month or a year
 * @param providerNo   {@code -1} for somebody who is not a user, who is named by {@code providerName}
 * @param neverRemind  whether there shall be no reminder
 * @param snomedId     the vaccine without a brand
 * @param brand        the vaccine of a brand; {@code null} if none was chosen
 * @param lot          the lot, which is one of the details too
 * @param details      what is stored beside the record, by its name
 */
public record PreventionCommand(String patient, String recordId, String type, String date, String providerNo,
        String providerName, String given, String nextDate, boolean neverRemind, String snomedId, String brand, String lot,
        Map<String, String> details) {

    /** The prevention was given here. */
    public static final String GIVEN = "given";
    /** The prevention was given by somebody else. */
    public static final String GIVEN_ELSEWHERE = "given_ext";

    /**
     * The type of the injections that the RH form records. It is no type of the page with the preventions, so
     * {@code PreventionItems.xml} does not list it.
     */
    public static final String INJECTION = "RH";

    public PreventionCommand {
        details = Collections.unmodifiableMap(new LinkedHashMap<>(details));
    }

    public boolean isInjection() {
        return INJECTION.equals(type);
    }
}
