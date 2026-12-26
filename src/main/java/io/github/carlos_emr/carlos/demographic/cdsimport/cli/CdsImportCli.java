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
package io.github.carlos_emr.carlos.demographic.cdsimport.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsImportException;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsInputException;

/** Process protocol and operator output only. Clinical meaning and completion remain authoritative in the shared engine. */
public final class CdsImportCli {
    private CdsImportCli() {}

    // Console reasons are a finite public contract. Unknown or attacker-supplied
    // exception text remains in protected diagnostics, even if it resembles a token.
    private static final Set<String> PUBLIC_REFUSALS =
            Set.of(
                    "IMPORT_BUSY",
                    "IMPORT_ALREADY_RUNNING",
                    "IMPORT_COORDINATOR_BUSY",
                    "IMPORT_COORDINATOR_LOST",
                    "IMPORT_RULESET_OR_OPTIONS_INCOMPATIBLE",
                    "IMPORT_CANCELLED",
                    "IMPORT_DISABLED",
                    "IMPORT_SCHEMA_NOT_READY",
                    "IMPORT_CLINICAL_ZONE_REQUIRED",
                    "IMPORT_CLINICAL_ZONE_INVALID",
                    "IMMUNIZATION_PREVENTION_CONFIG_UNAVAILABLE",
                    "IMPORT_RUNTIME_ZONE_MISMATCH",
                    "OWNER_FENCED",
                    "REVIEW_RESET_IN_PROGRESS",
                    "REVIEW_REQUIRED",
                    "REVIEW_WORKER_FATAL",
                    "SOURCE_REVISION_REVIEW_REQUIRED",
                    "SUBMISSION_OUTCOME_NOT_YET_KNOWN",
                    "CONTROL_COMMIT_OUTCOME_UNKNOWN",
                    "UNIT_COMMIT_OUTCOME_UNKNOWN",
                    "MAINTENANCE_OWNER_BUSY",
                    "LOCAL_MAINTENANCE_OWNER_BUSY",
                    "MAINTENANCE_MODE_NOT_ACTIVATED",
                    "MAINTENANCE_GUARD_NOT_READY",
                    "MAINTENANCE_RELEASE_REQUIRES_RECONCILIATION",
                    "GLOBAL_HOLDS_REMAIN",
                    // The worker reached no checkpoint for the stall window; resumable.
                    "IMPORT_WORKER_STALLED",
                    "CDS_INPUT_CANCELLED",
                    "CDS_INPUT_DISK_RESERVE",
                    "CDS_SOURCE_SNAPSHOT_FAILED",
                    "PREACCEPT_INDEX_TIMEOUT",
                    "PREACCEPT_INDEX_CANCELLED",
                    "CDS_XML_SCHEMA_INVALID",
                    "CDS_XML_READ_FAILED",
                    "CDS_CORRECTION_STAGE_INVALID",
                    "IMPORT_ABANDONED",
                    // A mistyped run ID, named rather than hidden as DETAILS_PROTECTED.
                    "RUN_NOT_FOUND",
                    "ABANDON_RUN_NOT_STOPPED",
                    "ABANDON_CANCEL_REQUIRED",
                    "ABANDON_RESUME_PENDING",
                    "ABANDON_REVIEW_PENDING",
                    "ABANDON_CONFIRMATION_MISMATCH",
                    "ABANDON_REASON_INVALID",
                    "ABANDON_EVIDENCE_UNAVAILABLE",
                    "ABANDON_UNSUPPORTED");

    private static final Set<String> PUBLIC_RELEASE_STATES =
            Set.of(
                    "NOT_APPLICABLE",
                    "RELEASE_PENDING",
                    "RELEASE_DEFERRED",
                    "REQUIRES_RECONCILIATION",
                    "RELEASED");

    /** The first PROGRESS line follows the start of an import by this long. */
    static final long FIRST_PROGRESS_MILLIS = 5_000L;

    /** Longest gap between PROGRESS lines on a long import. */
    static final long MAXIMUM_PROGRESS_MILLIS = 60_000L;

    @FunctionalInterface
    public interface RuntimeFactory {
        CdsCliRuntime open(
                CdsCliConfiguration config,
                CdsCliArguments arguments,
                CdsDelegationVerifier.Delegation delegation)
                throws Exception;
    }

    public static int run(
            String[] argv,
            Map<String, String> environment,
            PrintStream out,
            PrintStream err,
            RuntimeFactory factory) {
        if (argv.length == 1 && "--capabilities".equals(argv[0])) {
            try {
                CdsCliConfiguration config = CdsCliConfiguration.load(environment);
                if (Runtime.version().feature() != 25) throw new IOException("CDS_JAVA25_REQUIRED");
                out.println(
                        "{\"protocol\":1,\"java\":25,\"cliHeapMiB\":"
                                + config.heapMiB()
                                + ",\"submissionLookup\":true,\"operations\":[\"import\",\"status\",\"resume\",\"cancel\",\"report\",\"abandon\"]}");
                return out.checkError() ? 2 : 0;
            } catch (IOException | RuntimeException failure) {
                err.println(
                        "CDS_CONFIGURATION: a trusted production configuration and Java25 runtime are required");
                return 2;
            }
        }
        final CdsCliArguments arguments;
        try {
            arguments = CdsCliArguments.parse(argv);
        } catch (RuntimeException failure) {
            err.println("CDS_ARGUMENTS: invalid or conflicting arguments");
            return 1;
        }
        final CdsCliConfiguration config;
        try {
            config = CdsCliConfiguration.load(environment);
            if (Runtime.version().feature() != 25) throw new IOException("CDS_JAVA25_REQUIRED");
        } catch (IOException | RuntimeException failure) {
            err.println(
                    "CDS_CONFIGURATION: a trusted production configuration and Java25 runtime are required");
            return 2;
        }
        final CdsDelegationVerifier.Delegation delegation;
        try {
            delegation = CdsDelegationVerifier.verify(environment, arguments, argv, Instant.now());
        } catch (IOException | RuntimeException failure) {
            err.println("CDS_AUTHORIZATION: root-issued operator delegation could not be verified");
            return 3;
        }
        if (("import".equals(arguments.operation())
                        || "resume".equals(arguments.operation())
                        || "abandon".equals(arguments.operation()))
                && !Boolean.parseBoolean(
                        config.properties().getProperty("cds.import.enabled", "false"))) {
            err.println("CDS_REFUSED: import admission is disabled in production configuration");
            return 4;
        }
        return runAuthorized(config, arguments, delegation, out, err, factory);
    }

    static int runAuthorized(
            CdsCliConfiguration config,
            CdsCliArguments arguments,
            CdsDelegationVerifier.Delegation delegation,
            PrintStream out,
            PrintStream err,
            RuntimeFactory factory) {
        CdsCliRuntime runtime = null;
        int outcome = 2;
        try {
            line(out, Map.of("event", "INITIALIZING", "operation", arguments.operation()));
            runtime = factory.open(config, arguments, delegation);
            outcome = operate(runtime, arguments, delegation, out, err);
        } catch (CdsCliBootstrapException bootstrap) {
            err.println(
                    "CDS_BOOTSTRAP: production runtime initialization failed; original submission outcome remains in durable state");
            err.println(
                    bootstrap.diagnostic() == null
                            ? "CDS_DIAGNOSTIC: protected startup evidence could not be delivered"
                            : "CDS_DIAGNOSTIC: protected startup evidence="
                                    + bootstrap.diagnostic());
            outcome = 2;
        } catch (SecurityException denied) {
            err.println("CDS_AUTHORIZATION: operator/provider/source access denied");
            outcome = 3;
        } catch (CdsImportException | CdsInputException refused) {
            String code =
                    refused instanceof CdsImportException engine
                            ? engine.getCode()
                            : ((CdsInputException) refused).code();
            boolean uncertain =
                    refused instanceof CdsImportException engine && engine.isOutcomeUnknown();
            if (code == null
                    || code.length() > 96
                    || !code.matches("[A-Z][A-Z0-9_]{0,95}")
                    || !PUBLIC_REFUSALS.contains(code)) {
                code = "DETAILS_PROTECTED";
            }
            err.println("CDS_REASON: safeCode=" + code + " outcomeUnknown=" + uncertain);
            err.println(
                    !uncertain && arguments.submissionKey() == null
                            ? "CDS_INCOMPLETE: import was refused, failed or requires reconciliation; inspect the durable run"
                            : "CDS_INCOMPLETE: submission outcome is not yet known; retain original source and submission evidence before retrying");
            outcome = 4;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            err.println("CDS_INTERRUPTED: inspect the durable run before resuming");
            outcome = 130;
        } catch (Exception failure) {
            // Never print raw exception messages: source paths, XML values and SQL
            // diagnostics may contain PHI. The protected run/report carries detail.
            err.println("CDS_RUNTIME: operation failed; inspect durable run state before retrying");
            var evidence = CdsCliLogging.operationFailure(config.properties(), failure);
            err.println(
                    evidence.protectedPath() == null
                            ? "CDS_DIAGNOSTIC: protected operation evidence could not be delivered"
                            : "CDS_DIAGNOSTIC: protected operation evidence="
                                    + evidence.protectedPath());
            if (evidence.technicalJson() != null)
                err.println("CDS_TECHNICAL: " + evidence.technicalJson());
            outcome = 2;
        } finally {
            if (runtime != null) {
                try {
                    runtime.close();
                } catch (Exception cleanupFailure) {
                    err.println(
                            "CDS_CLEANUP: process resources did not retire cleanly; clinical results remain in durable run state");
                    if (outcome == 0) outcome = 2;
                }
            }
        }
        return outcome;
        // Fatal Errors intentionally propagate to the process supervisor. They
        // never become a fabricated clean completion or a retry of a clinical unit.
    }

    private static int operate(
            CdsCliRuntime runtime,
            CdsCliArguments arguments,
            CdsDelegationVerifier.Delegation delegation,
            PrintStream out,
            PrintStream err)
            throws Exception {
        String run = runtime.resolveRunId(arguments.runId());
        if ("import".equals(arguments.operation())) {
            line(out, Map.of("event", "SUBMISSION", "submissionKey", delegation.nonce()));
            run = runtime.accept();
            // Emit the durable run handle before any clinical unit starts.
            line(out, Map.of("event", "ACCEPTED", "runId", run));
        }
        runtime.observe(run, arguments.operation());
        if ("import".equals(arguments.operation()) || "resume".equals(arguments.operation())) {
            execute(runtime, run, "resume".equals(arguments.operation()), out, err);
        } else if ("cancel".equals(arguments.operation())) runtime.cancel(run);
        else if ("abandon".equals(arguments.operation()))
            runtime.abandon(run, arguments.confirmation(), arguments.reason());
        Map<String, Object> summary = runtime.summary(run);
        line(out, consoleSummary(summary, arguments.operation(), "RESULT"));
        if (("import".equals(arguments.operation()) || "resume".equals(arguments.operation()))
                && !Boolean.TRUE.equals(summary.get("cleanComplete")))
            technical(runtime, run, err);
        if ("report".equals(arguments.operation())) line(out, runtime.reports(run));
        if (out.checkError() || err.checkError()) {
            err.println(
                    "CDS_DELIVERY: console delivery failed; clinical results remain in durable run state");
            return 2;
        }
        if ("status".equals(arguments.operation()) || "report".equals(arguments.operation()))
            return 0;
        if ("cancel".equals(arguments.operation())) return 4;
        if ("abandon".equals(arguments.operation())) {
            // An abandoned import is closed for good, never completed: exit 4, never 0.
            err.println(
                    "CDS_ABANDONED: the import is closed without completing; its released charts"
                            + " keep only the data committed before it stopped and need clinical"
                            + " reconciliation against the original source");
            return 4;
        }
        return Boolean.TRUE.equals(summary.get("cleanComplete")) ? 0 : 4;
    }

    private static void execute(
            CdsCliRuntime runtime, String run, boolean resume, PrintStream out, PrintStream err)
            throws Exception {
        AtomicBoolean finished = new AtomicBoolean();
        Thread owner = Thread.currentThread();
        Thread hook =
                new Thread(
                        () -> {
                            owner.interrupt();
                            try {
                                runtime.cancel(run);
                            } catch (Exception unavailable) {
                                err.println(
                                        "CDS_INTERRUPTED: cancellation requires durable reconciliation");
                            }
                        },
                        "cds-cli-cancellation");
        Thread progress =
                new Thread(
                        () -> {
                            long delay = 0;
                            while (!finished.get()) {
                                try {
                                    delay = nextProgressDelayMillis(delay);
                                    Thread.sleep(delay);
                                    if (!finished.get())
                                        line(
                                                out,
                                                consoleSummary(
                                                        runtime.summary(run),
                                                        resume ? "resume" : "import",
                                                        "PROGRESS"));
                                } catch (InterruptedException stopped) {
                                    Thread.currentThread().interrupt();
                                    return;
                                } catch (Exception unavailable) {
                                    err.println(
                                            "CDS_PROGRESS: progress unavailable; final durable receipt remains authoritative");
                                    return;
                                }
                            }
                        },
                        "cds-cli-progress");
        progress.setDaemon(true);
        Runtime.getRuntime().addShutdownHook(hook);
        try {
            progress.start();
            runtime.execute(run, resume);
        } finally {
            finished.set(true);
            progress.interrupt();
            try {
                Runtime.getRuntime().removeShutdownHook(hook);
            } catch (IllegalStateException shuttingDown) {
                /* The signal supervisor is already retiring this process. */
            }
            progress.join(2000);
        }
    }

    /**
     * Spaces PROGRESS lines out as an import runs longer: 5s, 10s, 20s, 40s, then every minute. Each line reads
     * the durable run summary, so a slow import does not spend a growing share of its statements on
     * reporting; the RESULT line and the durable run state stay authoritative either way.
     *
     * @param previousMillis the previous delay, or zero before the first line
     * @return the delay before the next PROGRESS line
     */
    static long nextProgressDelayMillis(long previousMillis) {
        if (previousMillis < FIRST_PROGRESS_MILLIS) return FIRST_PROGRESS_MILLIS;
        return Math.min(MAXIMUM_PROGRESS_MILLIS, previousMillis * 2);
    }

    private static Map<String, Object> consoleSummary(
            Map<String, Object> summary, String operation, String event) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("event", event);
        result.put("operation", operation);
        for (String key :
                new String[] {
                    "runId",
                    "state",
                    "dryRun",
                    "discoveryComplete",
                    "inventoryState",
                    "discoveredFiles",
                    "patientXmlFiles",
                    "sourceBytes",
                    "sourcePatientsIdentified",
                    "sourcePatients",
                    "targetCopiesPlanned",
                    "expectedPatients",
                    "expectedUnits",
                    "plannedUnits",
                    "committedUnits",
                    "alreadyCompleteUnits",
                    "pendingUnits",
                    "outcomes",
                    "categories",
                    "blockingDiagnostics",
                    "clinicalComplete",
                    "reportState",
                    "reportsDelivered",
                    "cleanupState",
                    "cleanupComplete",
                    "cleanComplete",
                    "operationTerminal",
                    "reviewVersion",
                    "reviewState",
                    "reviewId",
                    "pendingReviewCount",
                    "inactiveDraftCount",
                    "reviewErrorCode"
                }) {
            if (summary.containsKey(key)) result.put(key, summary.get(key));
        }
        for (String key :
                java.util.List.of(
                        "resumeRequested", "maintenanceReleasePending", "maintenanceActive")) {
            Object value = summary.get(key);
            if (value instanceof Boolean) result.put(key, value);
        }
        Object releaseState = summary.get("maintenanceReleaseState");
        if (releaseState instanceof String state && PUBLIC_RELEASE_STATES.contains(state)) {
            result.put("maintenanceReleaseState", state);
        }
        return result;
    }

    /**
     * Names the cause of a stopped run on the console: the stopping diagnostic's code and its
     * protected failure evidence, which holds only exception types, SQL states and bounded class
     * and method frames (never a message, SQL text, path or patient value). Unavailable evidence
     * never changes the durable outcome or the exit status.
     */
    private static void technical(CdsCliRuntime runtime, String run, PrintStream err) {
        try {
            var technical = runtime.failureEvidence(run);
            if (technical == null) return;
            String json =
                    new com.fasterxml.jackson.databind.ObjectMapper()
                            .writeValueAsString(technicalLine(technical));
            if (json.length() <= 65536) err.println("CDS_TECHNICAL: " + json);
        } catch (Exception unavailable) {
            err.println("CDS_DIAGNOSTIC: protected failure evidence of this run is unavailable");
        }
    }

    private static final java.util.regex.Pattern TECHNICAL_TYPE =
            java.util.regex.Pattern.compile("[A-Za-z_$][A-Za-z0-9_.$]{0,511}");
    private static final java.util.regex.Pattern TECHNICAL_FRAME =
            java.util.regex.Pattern.compile("[A-Za-z_$][A-Za-z0-9_.$/]*#[A-Za-z0-9_$<>]+:-?[0-9]+");
    private static final java.util.regex.Pattern TECHNICAL_CODE =
            java.util.regex.Pattern.compile("[A-Z][A-Z0-9_]{0,95}");

    /**
     * The stopping diagnostic in the one {@code CDS_TECHNICAL} shape every CDS one-shot command
     * prints and the installed qualification harness reads ({@code CdsProcessLogging}): {@code
     * code=CDS_OPERATION_FAILED}, {@code clinicalAcceptance=RECONCILE_DURABLE_STATE} and at most
     * 16 {@code causes} of exception type, SQLState, vendor code and at most 32 class/method
     * frames in all. The diagnostic's own stable code and stage ride beside them as {@code
     * diagnosticCode} and {@code stage}. A cause type or frame outside that grammar is replaced
     * or left out rather than printed, so one unusual frame never costs the whole cause chain.
     */
    static Map<String, Object> technicalLine(Map<String, Object> technical) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("code", "CDS_OPERATION_FAILED");
        line.put("clinicalAcceptance", "RECONCILE_DURABLE_STATE");
        if (technical.get("code") instanceof String code && TECHNICAL_CODE.matcher(code).matches())
            line.put("diagnosticCode", code);
        if (technical.get("stage") instanceof String stage && TECHNICAL_CODE.matcher(stage).matches())
            line.put("stage", stage);
        var causes = new java.util.ArrayList<Map<String, Object>>();
        int frames = 0;
        if (technical.get("evidence") instanceof Map<?, ?> evidence
                && evidence.get("causes") instanceof java.util.List<?> sources) {
            for (Object source : sources) {
                if (causes.size() == 16) break;
                if (!(source instanceof Map<?, ?> cause)) continue;
                Map<String, Object> selected = new LinkedHashMap<>();
                selected.put(
                        "type",
                        cause.get("type") instanceof String type
                                        && TECHNICAL_TYPE.matcher(type).matches()
                                ? type
                                : "java.lang.Throwable");
                if (cause.get("sqlState") instanceof String state && state.matches("[A-Z0-9]{5}"))
                    selected.put("sqlState", state);
                if (cause.get("vendorCode") instanceof Integer vendor)
                    selected.put("vendorCode", vendor);
                var kept = new java.util.ArrayList<String>();
                if (cause.get("frames") instanceof java.util.List<?> listed)
                    for (Object frame : listed) {
                        if (frames == 32) break;
                        if (frame instanceof String text
                                && text.length() <= 1024
                                && TECHNICAL_FRAME.matcher(text).matches()) {
                            kept.add(text);
                            frames++;
                        }
                    }
                selected.put("frames", kept);
                causes.add(selected);
            }
        }
        line.put("causes", causes);
        return line;
    }

    private static void line(PrintStream out, Map<String, Object> value) throws IOException {
        // This branch is never loaded by --capabilities. Rows contain bounded
        // operational metadata only; datasets/reports never ride a byte array.
        String json = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(value);
        if (json.length() > 65536) throw new IOException("CDS_CONSOLE_METADATA_LIMIT");
        out.println(json);
        if (out.checkError()) throw new IOException("CDS_CONSOLE_DELIVERY");
    }
}
