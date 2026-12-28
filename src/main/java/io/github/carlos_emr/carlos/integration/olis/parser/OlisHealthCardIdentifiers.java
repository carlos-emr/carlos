/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.parser;

import io.github.carlos_emr.carlos.demographic.cds.contract.CdsHealthCardAuthority;
import io.github.carlos_emr.carlos.integration.cms.support.OntarioHealthCards;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PatientSnapshot;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Collects repeated identifiers for one patient without mixing the details of different cards. */
final class OlisHealthCardIdentifiers {
    static final String ISSUER_CONFLICT = "OLIS_CARD_ISSUER_CONFLICT";
    private final Map<String, String> issuers = new HashMap<>();
    private final Map<String, String> versions = new HashMap<>();
    private final Set<String> conflicting = new HashSet<>();
    private String selected = "";

    /**
     * A fallback identifier can supply missing details even when another field selects the
     * number. The same number may appear on either side of an unrelated historical identifier.
     */
    void add(String raw, String issuer, String version, boolean fallback) {
        String number = PatientSnapshot.canonicalHin(raw);
        if (number.isEmpty()) return;
        // Ontario versions can have one or two letters. Keep all twelve digits of an NL card.
        String digits = OntarioHealthCards.digits(number);
        if (digits != null && number.length() > digits.length()) {
            if (version.isEmpty()) version = number.substring(digits.length());
            number = digits;
        }
        if (!fallback || selected.isEmpty()) selected = number;
        if (!issuer.isEmpty()) {
            String previous = known(issuers.get(number));
            String current = known(issuer);
            if (previous != null && current != null && !previous.equals(current)) {
                conflicting.add(number);
            } else if (previous == null) {
                // History and search compare different deliveries, so retain the same spelling
                // we used for the conflict check even when this message states only one issuer.
                issuers.put(number, current == null ? issuer : current);
            }
        }
        if (!version.isEmpty()) {
            if (fallback) versions.putIfAbsent(number, version);
            else versions.put(number, version);
        }
    }

    private static String known(String issuer) {
        return CdsHealthCardAuthority.known("NF".equals(issuer) ? "NL" : issuer);
    }

    String number() {
        // A historical number with conflicting issuers need not prevent use of a different, unambiguous card.
        if (conflicting.contains(selected)) {
            throw new OlisParseException(ISSUER_CONFLICT, "The same health number has conflicting issuing provinces");
        }
        return selected;
    }

    String issuer() {
        return issuers.getOrDefault(selected, "");
    }

    String version() {
        return versions.getOrDefault(selected, "");
    }
}
