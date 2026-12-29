/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import java.util.Arrays;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/**
 * Independent export admission/delegation policy; import enablement never supplies export
 * authority.
 */
@Service
public class CdsExportConfigurationService {
    private final Properties properties;
    /**
     * {@code cds.export.enabled} as configured, read once. The properties are this service's own
     * copy and never change after construction, and every export checkpoint (several per captured
     * value) asks whether export is still enabled; the answer and its validation are unchanged.
     */
    private final String enabled;
    private final CdsExportClinicSettings clinic;
    private volatile long checked;
    private volatile boolean admitted;

    public CdsExportClinicSettings clinic() { return clinic; }

    /**
     * Invalidate this instance's cached admission result. The next managed {@link #enabled()} call
     * reloads the clinic policy. This method performs no file read or policy validation.
     */
    public synchronized void refresh() {
        checked = 0;
    }

    public CdsExportConfigurationService(@Qualifier("cdsExportProperties") Properties supplied) {
        properties = new Properties();
        properties.putAll(supplied);
        clinic = new CdsExportClinicSettings(properties);
        enabled = properties.getProperty("cds.export.enabled", "false").strip();
    }

    /** Same trusted server facility policy used by the active case-management note reader. */
    // FindSecBugs IMPROPER_UNICODE: Reads the server property FILTER_ON_FACILITY as true or false and refuses any other value; operator configuration, not user input.
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "reads the server property FILTER_ON_FACILITY as true or false and refuses any other value; operator configuration, not user input")
    public boolean filterNotesOnFacility() {
        try {
            return io.github.carlos_emr.CarlosProperties.clinicalSwitch(
                    "FILTER_ON_FACILITY", properties.getProperty("FILTER_ON_FACILITY", "false"));
        } catch (IllegalStateException invalidSetting) {
            throw new IllegalStateException("CDS_EXPORT_CONFIGURATION_INVALID", invalidSetting);
        }
    }

    public boolean enabled() {
        if (clinic.managed()) {
            // Checkpoints call this for each captured value. Publication and download also
            // re-read the uncached policy and require the full digest pinned at acceptance.
            long now = System.nanoTime();
            if (checked == 0 || now - checked >= 1_000_000_000L) {
                synchronized (this) {
                    try {
                        var policy = clinic.current();
                        admitted = policy != null && policy.enabled();
                        checked = now;
                    } catch (java.io.IOException invalid) {
                        throw new IllegalStateException("CDS_EXPORT_CONFIGURATION_INVALID");
                    }
                }
            }
            return admitted;
        }
        if (enabled.equals("true")) return true;
        if (!enabled.equals("false"))
            throw new IllegalStateException("CDS_EXPORT_CONFIGURATION_INVALID");
        return false;
    }

    /** Status/control remain available when new disclosure admission is disabled. */
    public void requireEnabled() {
        if (!enabled()) throw new IllegalStateException("CDS_EXPORT_ADMISSION_DISABLED");
    }

    /**
     * Dedicated foreground contexts force this false; durable browser acceptance still survives a
     * paused dispatcher.
     */
    public boolean workerEnabled() {
        String value = properties.getProperty("cds.export.worker.enabled", "true").strip();
        if (!Set.of("true", "false").contains(value)) {
            invalid();
        }
        return value.equals("true");
    }

    /**
     * How long a foreground command-line export that selects Reports leaves its unclaimed job to
     * the online web worker, which renders eForms, before running it in its own process
     * ({@code cds.export.cliRendererHandoffSeconds}, default 120, 0 to never hand off). A job the
     * CLI runs itself exports every eForm through its data summary, noted "rendered form
     * unavailable"; it is never held for that. Any whole number of seconds a {@code long} holds
     * is accepted: the setting changes only how a job is run.
     */
    public long cliRendererHandoffMillis() {
        String value = properties.getProperty("cds.export.cliRendererHandoffSeconds", "120").strip();
        try {
            if (!value.matches("[0-9]{1,19}")) invalid();
            return java.util.concurrent.TimeUnit.SECONDS.toMillis(Long.parseLong(value));
        } catch (NumberFormatException malformed) {
            throw new IllegalStateException("CDS_EXPORT_CONFIGURATION_INVALID");
        }
    }

    /**
     * The stall window: how long the engine thread of an attempt may pass no checkpoint before the
     * attempt is treated as dead and its lease is allowed to expire. It is not a budget for the
     * attempt: an export that keeps working is never stopped for how long its roster takes, and
     * nothing is truncated. Any positive number of milliseconds a {@code long} holds is accepted:
     * a longer window only waits longer for a worker that has stopped.
     */
    public long maxDurationMillis() {
        String value = properties.getProperty("cds.export.maxDurationMillis", "86400000").strip();
        try {
            if (!value.matches("[0-9]{1,19}")) invalid();
            long selected = Long.parseLong(value);
            if (selected < 1) invalid();
            return selected;
        } catch (NumberFormatException malformed) {
            throw new IllegalStateException("CDS_EXPORT_CONFIGURATION_INVALID");
        }
    }

    /**
     * Protected server input root; this is separate from clinical source/document and artifact
     * stores.
     */
    public java.nio.file.Path selectionRoot() {
        return configuredRoot("cds.export.selectionRoot");
    }

    /** Existing retained import storage is readable independently of new import admission. */
    public java.nio.file.Path retainedImportRoot() {
        return configuredRoot("cds.import.stagingRoot");
    }

    private java.nio.file.Path configuredRoot(String key) {
        String value = properties.getProperty(key, "");
        try {
            return io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportProtectedFiles
                    .absolute(value);
        } catch (java.io.IOException | RuntimeException malformed) {
            throw new IllegalStateException("CDS_EXPORT_CONFIGURATION_INVALID");
        }
    }

    /**
     * Additional to independently verified operator identity and every live provider/patient/domain
     * permission.
     */
    public void requireDelegation(String operator, String provider, Integer facility) {
        if (operator == null
                || !operator.matches("[A-Za-z_][A-Za-z0-9_.-]{0,63}\\$?")
                || provider == null
                || !provider.matches("[A-Za-z0-9_-]{1,16}")
                || facility != null && facility < 1) deny();
        String prefix = "cds.export.operator." + operator + ".";
        Set<String> providers = tokens(prefix + "providers");
        if (providers.stream().anyMatch(p -> !p.matches("[A-Za-z0-9_-]{1,16}"))) invalid();
        Set<String> facilities = tokens(prefix + "facilities");
        for (String configured : facilities) {
            try {
                if (!configured.matches("[1-9][0-9]{0,9}") || Integer.parseInt(configured) < 1)
                    invalid();
            } catch (NumberFormatException malformed) {
                invalid();
            }
        }
        // Distinct codes so an operator can tell a delegation that was never configured from one
        // that does not cover this provider or facility, and both from a clinical permission
        // refusal (CDS_EXPORT_AUTHORIZATION_DENIED). None of them names a provider or patient.
        if (providers.isEmpty())
            throw new SecurityException("CDS_EXPORT_DELEGATION_NOT_CONFIGURED");
        if (!providers.contains(provider)
                || !facilities.isEmpty()
                        && (facility == null || !facilities.contains(facility.toString())))
            throw new SecurityException("CDS_EXPORT_DELEGATION_DENIED");
    }

    /**
     * Unscoped metadata delegation does not inherit a deleted historical facility; restricted
     * grants still require their exact scope.
     */
    public Integer metadataFacility(String verifiedOperator, Integer historicalHint) {
        if (verifiedOperator == null
                || !verifiedOperator.matches("[A-Za-z_][A-Za-z0-9_.-]{0,63}\\$?")) deny();
        return tokens("cds.export.operator." + verifiedOperator + ".facilities").isEmpty()
                ? null
                : historicalHint;
    }

    private Set<String> tokens(String key) {
        String text = properties.getProperty(key, "").strip();
        if (text.isEmpty()) return Set.of();
        String[] values = text.split("[,\\s]+", -1);
        if (Arrays.stream(values).anyMatch(String::isEmpty)) invalid();
        return Arrays.stream(values).collect(Collectors.toUnmodifiableSet());
    }

    private static void invalid() {
        throw new IllegalStateException("CDS_EXPORT_CONFIGURATION_INVALID");
    }

    private static void deny() {
        throw new SecurityException("CDS_EXPORT_AUTHORIZATION_DENIED");
    }
}
