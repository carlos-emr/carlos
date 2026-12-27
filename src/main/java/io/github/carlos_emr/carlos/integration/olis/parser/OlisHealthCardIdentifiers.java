/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.parser;

import io.github.carlos_emr.carlos.demographic.cds.contract.CdsHealthCardAuthority;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PatientSnapshot;
import java.util.HashMap;
import java.util.Map;

/** Collects repeated identifiers for one patient without mixing the details of different cards. */
final class OlisHealthCardIdentifiers {
    private final Map<String, String> issuers = new HashMap<>();
    private final Map<String, String> versions = new HashMap<>();
    private String selected = "";

    /**
     * A fallback identifier can supply missing details even when another field selects the
     * number. The same number may appear on either side of an unrelated historical identifier.
     */
    void add(String raw, String issuer, String version, boolean fallback) {
        String number = PatientSnapshot.canonicalHin(raw);
        if (number.isEmpty()) return;
        // Only a letter suffix is a version. Newfoundland and Labrador numbers use all twelve digits.
        if (number.matches("\\d{10}[A-Z]{2}")) {
            if (version.isEmpty()) version = number.substring(10);
            number = number.substring(0, 10);
        }
        if (!fallback || selected.isEmpty()) selected = number;
        if (!issuer.isEmpty()) {
            String previous = issuers.get(number);
            if (previous == null || !known(previous) || (!fallback && known(issuer))) {
                issuers.put(number, issuer);
            }
        }
        if (!version.isEmpty()) {
            if (fallback) versions.putIfAbsent(number, version);
            else versions.put(number, version);
        }
    }

    private static boolean known(String issuer) {
        return "NF".equals(issuer) || CdsHealthCardAuthority.known(issuer) != null;
    }

    String number() {
        return selected;
    }

    String issuer() {
        return issuers.getOrDefault(selected, "");
    }

    String version() {
        return versions.getOrDefault(selected, "");
    }
}
