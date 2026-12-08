/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.integration.patientportal;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.utility.DocumentIdCalculator;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The read-only readiness check that must pass before a {@code clinic}-mode clinic can use myCarlos: one row per
 * precondition, each a pass or a fail with a fixed, value-free id (never a secret, a path or a configured value), so the
 * staff screens and the log can say what is missing without exposing configuration.
 *
 * <p>A failing row pauses the feature the same way switching it off does (the gate answers {@code false}; queued sends stay
 * {@code staged} and resume when the row passes). {@code demo} mode is exactly the synthetic milestone's behaviour and has
 * no readiness rows.
 *
 * <p>These rows are the preconditions CARLOS can verify from its own configuration and key material without a network call:
 * the portal connection settings (HTTPS origin, clinic id, certificate pins, service and assertion keys), the public base
 * for the mode, the go-live reference, and, for the sender, the job credentials, the stable document-ID secret and the
 * sealing keyring. Portal reachability with the pinned certificate, the published key inventory, the database migrations
 * and the security-object assignments are not rows here: each already fails closed where it is used, and checking them
 * ahead of use needs a portal or database probe that this check does not have.
 */
public final class PortalMyCarlosReadiness {
    public static final String GO_LIVE_REF_KEY = "patient_portal.mycarlos.go_live_ref";
    static final int MAX_GO_LIVE_REF = 200;

    /** What is being switched on: the staff approval route, or the sender (which also needs the sealing key material). */
    public enum Level { APPROVAL, SENDER }

    /** Row ids, also the suffix of the {@code mycarlos.mode.reason.*} message keys. */
    static final String PORTAL_SETTINGS = "portalSettings";
    static final String PUBLIC_BASE = "publicBase";
    static final String GO_LIVE_REF = "goLiveRef";
    static final String APPROVAL_JOB_KEY = "approvalJobKey";
    static final String DELIVERY_JOB_KEY = "deliveryJobKey";
    static final String DOCUMENT_ID_SECRET = "documentIdSecret";
    static final String SEALING_KEYRING = "sealingKeyring";

    /** One precondition and whether it holds. */
    public record Row(String id, boolean ok) {}

    /** The rows for one level; ready only when every row holds. */
    public record Result(Level level, List<Row> rows) {
        public Result { rows = List.copyOf(rows); }
        public boolean ready() { return rows.stream().allMatch(Row::ok); }
        /** The first failing row's id, or empty when ready. */
        public Optional<String> firstFailure() {
            return rows.stream().filter(row -> !row.ok()).map(Row::id).findFirst();
        }
    }

    /** What CARLOS can ask about its own configuration; the production implementation reads the real settings. */
    interface Facts {
        String property(String key);
        /** {@code true} when the portal connection settings load (HTTPS origin, clinic id, pins, keys). */
        boolean portalSettingsLoad();
        boolean jobKeyPresent(PortalJob job);
        boolean documentIdSecretPresent();
        boolean sealingKeyringLoads();
    }

    private static final Facts REAL = new Facts() {
        @Override public String property(String key) { return PatientPortalSettings.rawProperty(key); }
        @Override public boolean portalSettingsLoad() {
            try { PatientPortalSettings.fromCarlosProperties(); return true; } catch (RuntimeException failure) { return false; }
        }
        @Override public boolean jobKeyPresent(PortalJob job) {
            try { return PortalJobKey.fromCarlosProperties(job).isPresent(); } catch (RuntimeException failure) { return false; }
        }
        @Override public boolean documentIdSecretPresent() {
            try { return DocumentIdCalculator.fromCarlosProperties().isPresent(); } catch (RuntimeException failure) { return false; }
        }
        @Override public boolean sealingKeyringLoads() {
            try { PortalMyCarlosDeliveryKeyring.load(PatientPortalSettings.rawProperty(PortalMyCarlosDeliveryKeyring.PROPERTY));
                return true; } catch (RuntimeException failure) { return false; }
        }
    };
    /** What was last logged for each level, so a state is logged once, not on every request. */
    private static final AtomicReference<String> LAST_APPROVAL = new AtomicReference<>();
    private static final AtomicReference<String> LAST_SENDER = new AtomicReference<>();
    /** The facts the gates read: the real configuration, except in a test that supplies its own. */
    private static volatile Facts facts = REAL;

    private PortalMyCarlosReadiness() {}

    /** The check for {@code level} against the real configuration; logs the outcome once when it changes. */
    static Result check(Level level) {
        return checkAndLog(level, facts);
    }

    /** {@link #check(Level, Facts)}, writing one audit entry when the outcome for this level differs from the last one written. */
    static Result checkAndLog(Level level, Facts facts) {
        Result result = check(level, facts);
        record(level, "clinic", result.ready() ? "ready" : "failed:" + result.firstFailure().orElse(""),
                goLiveReference(facts.property(GO_LIVE_REF_KEY)));
        return result;
    }

    /**
     * A gate answered "not enabled" (the mode is off, or a switch is off): returns {@code false} after recording it, so
     * switching off leaves one audit entry. A JVM that starts with the feature off has nothing to report, so only a
     * change away from a state that was recorded on is logged; an install that never uses myCarlos writes nothing.
     */
    static boolean off(Level level) {
        record(level, modeWord(), "off", null);
        return false;
    }

    /**
     * The approval gate's own switches are on: the portal is configured, delivery is on and the approval switch is
     * {@code true}. Under an enabled mode, the approval gate is then off only because its readiness check failed.
     */
    static boolean approvalSwitchesOn() {
        return PatientPortalSettings.isConfigured() && PortalMyCarlosDeliverySettings.isEnabled()
                && "true".equals(PatientPortalSettings.rawProperty(PortalMyCarlosStaffApprovalService.ENABLED));
    }

    /** A gate answered "enabled" in demo mode: returns {@code true} after recording it, once per change. */
    static boolean demo(Level level) {
        record(level, "demo", "ready", null);
        return true;
    }

    /** The mode as a fixed word for the log, never the configured text: {@code invalid} for an unknown value. */
    private static String modeWord() {
        try {
            return PortalMyCarlosMode.mode().name().toLowerCase(Locale.ROOT);
        } catch (RuntimeException invalid) {
            return "invalid";
        }
    }

    // IMPROPER_UNICODE is a false positive: only the Level enum's own name is lower-cased, with Locale.ROOT.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "enum constant name, folded with Locale.ROOT")
    private static void record(Level level, String mode, String outcome, String goLiveRef) {
        String state = mode + " " + outcome;
        String previous = (level == Level.APPROVAL ? LAST_APPROVAL : LAST_SENDER).getAndSet(state);
        if (state.equals(previous) || (previous == null && "off".equals(outcome))) return;
        PortalMyCarlosAuditTrail.readiness(mode, level.name().toLowerCase(Locale.ROOT), outcome, goLiveRef);
    }

    /** Test seam: forget what was last logged, so the next outcome is logged again. */
    static void forgetLoggedOutcomes() {
        LAST_APPROVAL.set(null);
        LAST_SENDER.set(null);
    }

    /** Test seam: the gates read {@code replacement} instead of the real configuration; {@code null} restores it. */
    static void useFacts(Facts replacement) {
        facts = replacement == null ? REAL : replacement;
    }

    /** The check against {@code facts}; the public base is read from the same facts. */
    static Result check(Level level, Facts facts) {
        List<Row> rows = new ArrayList<>();
        rows.add(new Row(PORTAL_SETTINGS, facts.portalSettingsLoad()));
        rows.add(new Row(PUBLIC_BASE, PortalMyCarlosMode.acceptable(PortalMyCarlosMode.Mode.CLINIC,
                facts.property(PortalInviteSettings.PUBLIC_BASE_URL_KEY))));
        rows.add(new Row(GO_LIVE_REF, goLiveReference(facts.property(GO_LIVE_REF_KEY)) != null));
        rows.add(new Row(APPROVAL_JOB_KEY, facts.jobKeyPresent(PortalJob.DEVICE_APPROVAL_SYNC)));
        if (level == Level.SENDER) {
            rows.add(new Row(DELIVERY_JOB_KEY, facts.jobKeyPresent(PortalJob.DELIVERY_SYNC)));
            rows.add(new Row(DOCUMENT_ID_SECRET, facts.documentIdSecretPresent()));
            rows.add(new Row(SEALING_KEYRING, facts.sealingKeyringLoads()));
        }
        return new Result(level, rows);
    }

    /**
     * The go-live reference as it may be logged and shown: free text naming the approval (for example the id of the signed
     * portal readiness record), 1 to 200 printable characters, no control characters. {@code null} when absent or unusable.
     * It is not machine-verifiable and is not pretended to be: its value is that it is logged and visible.
     */
    static String goLiveReference(String raw) {
        if (raw == null) return null;
        String value = raw.strip();
        if (value.isEmpty() || value.length() > MAX_GO_LIVE_REF) return null;
        for (int i = 0; i < value.length(); i++) {
            if (Character.isISOControl(value.charAt(i))) return null;
        }
        return value;
    }

    /** What the staff screens show: exactly one state, and for {@link Kind#PAUSED} the reason's message key suffix. */
    public enum Kind { NOT_ENABLED, DEMO, ENABLED, PAUSED }

    /**
     * The pages read this record with EL, which on a record calls the method named exactly like the property
     * ({@code ${staffState.stateKey}} is {@code stateKey()}) and never a {@code getX()} getter.
     */
    public record StaffState(Kind kind, String reason) {
        /** The message key for the state line, {@code mycarlos.mode.state.*}. */
        public String stateKey() { return "mycarlos.mode.state." + switch (kind) {
            case NOT_ENABLED -> "notEnabled";
            case DEMO -> "demo";
            case ENABLED -> "enabled";
            case PAUSED -> "paused"; }; }
        /** The message key for the reason, {@code mycarlos.mode.reason.*}, or {@code null} when there is none. */
        public String reasonKey() { return reason == null ? null : "mycarlos.mode.reason." + reason; }
    }

    static final String REASON_SWITCH_OFF = "switchOff";
    static final String REASON_CONFIGURATION = "configuration";

    /**
     * The one state a staff screen shows for {@code level}; never throws. {@code Not enabled}: the mode is off.
     * {@code Demo}: the synthetic milestone, labelled so. {@code Enabled}: every gate on and readiness green.
     * {@code Paused}: something that was switched on is not available (a gate is off, the configuration is invalid, or a
     * readiness row fails), with the reason.
     */
    public static StaffState staffState(Level level) {
        try {
            // The gate itself decides on or off, so the line staff see can never disagree with whether the feature
            // works; the reasons below only explain an off gate. A configuration error (a mistyped mode or switch) is
            // Paused, never an exception, so the patient's Portal page and the send page still render.
            boolean enabled;
            boolean gateRefused = false;
            try {
                enabled = level == Level.APPROVAL ? PortalMyCarlosStaffApprovalService.isEnabled()
                        : PortalMyCarlosDeliveryApplicationService.isEnabled();
            } catch (RuntimeException refused) {
                enabled = false;
                gateRefused = true;
            }
            var mode = PortalMyCarlosMode.mode();
            if (enabled) return new StaffState(mode == PortalMyCarlosMode.Mode.CLINIC ? Kind.ENABLED : Kind.DEMO, null);
            if (gateRefused) {
                // The gate refuses a public base its mode does not allow (a real name under demo, localhost under
                // clinic) as a configuration error; say which setting it is when it is that one.
                boolean wrongBase = mode != PortalMyCarlosMode.Mode.OFF && !PortalMyCarlosMode.acceptable(mode,
                        PatientPortalSettings.rawProperty(PortalInviteSettings.PUBLIC_BASE_URL_KEY));
                return new StaffState(Kind.PAUSED, wrongBase ? PUBLIC_BASE : REASON_CONFIGURATION);
            }
            if (mode == PortalMyCarlosMode.Mode.OFF) return new StaffState(Kind.NOT_ENABLED, null);
            if (!approvalSwitchesOn()
                    || (level == Level.SENDER && !"true".equals(PatientPortalSettings.rawProperty(PortalMyCarlosDeliveryApplicationService.ENABLED)))) {
                return new StaffState(Kind.PAUSED, REASON_SWITCH_OFF);
            }
            if (!PortalMyCarlosMode.acceptable(mode, PatientPortalSettings.rawProperty(PortalInviteSettings.PUBLIC_BASE_URL_KEY))) {
                return new StaffState(Kind.PAUSED, PUBLIC_BASE);
            }
            if (mode == PortalMyCarlosMode.Mode.DEMO) return new StaffState(Kind.PAUSED, REASON_CONFIGURATION);
            Result result = check(level);
            return new StaffState(Kind.PAUSED, result.firstFailure().orElse(REASON_CONFIGURATION));
        } catch (RuntimeException failure) {
            return new StaffState(Kind.PAUSED, REASON_CONFIGURATION);
        }
    }
}
