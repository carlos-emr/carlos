/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import java.time.ZoneId;
import java.util.Set;

/**
 * The clinic zone supplied by a verified site record. No host or province
 * fallback. Check original settings before any launcher default is applied.
 * @param zone named time zone recorded for the clinic
 */
public record ClinicZone(ZoneId zone) {
    private static final Set<String> NAMED_ZONES = Set.copyOf(ZoneId.getAvailableZoneIds());

    /**
     * Validate the configured zone against the runtime zone database.
     * @param zone named time zone recorded for the clinic
     * @throws NullPointerException if the zone is null
     * @throws IllegalArgumentException if the ID is absent from the named zone database
     */
    public ClinicZone {
        requireNamed(zone);
    }

    static void requireNamed(ZoneId zone) {
        if (!NAMED_ZONES.contains(zone.getId())) {
            throw new IllegalArgumentException("A named time zone is required");
        }
    }

    /**
     * Require exact zone identities even where current offsets agree.
     * @param carlosTz original launcher value before any fallback
     * @param effectiveJvm time zone in the running application
     * @param cdsImport configured import zone name
     * @param cdsExport configured export zone name
     * @throws IllegalStateException if any setting is missing or differs from the verified site
     */
    public void verifySettings(String carlosTz, ZoneId effectiveJvm, String cdsImport, String cdsExport) {
        String expected = zone.getId();
        if (!expected.equals(carlosTz)) throw new IllegalStateException("CARLOS_TZ differs from clinic zone");
        if (!zone.equals(effectiveJvm)) throw new IllegalStateException("JVM differs from clinic zone");
        if (!expected.equals(cdsImport)) throw new IllegalStateException("CDS import differs from clinic zone");
        if (!expected.equals(cdsExport)) throw new IllegalStateException("CDS export differs from clinic zone");
    }
}
