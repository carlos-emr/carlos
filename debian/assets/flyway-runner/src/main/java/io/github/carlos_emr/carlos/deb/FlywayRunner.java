/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by the Free
 * Software Foundation; either version 3 of the License, or (at your option)
 * any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.deb;

import java.io.PrintStream;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.utility.MariaDbCompatibilityDriver;
import io.github.carlos_emr.carlos.utility.MariaDbJdbcCompatibility;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.CoreErrorCode;
import org.flywaydb.core.api.ErrorDetails;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.callback.Callback;
import org.flywaydb.core.api.callback.Context;
import org.flywaydb.core.api.callback.Event;
import org.flywaydb.core.api.exception.FlywayBlockStatementExecutionException;
import org.flywaydb.core.api.logging.Log;
import org.flywaydb.core.api.logging.LogCreator;
import org.flywaydb.core.api.logging.LogFactory;
import org.flywaydb.core.api.output.MigrateResult;
import org.flywaydb.core.internal.logging.slf4j.Slf4jLogCreator;
import org.flywaydb.core.internal.proprietaryStubs.ErrorOverridesSupportStub;

/**
 * Minimal Flyway front end for the Debian package's {@code carlos-ctl db-*} verbs.
 *
 * <p>The package deliberately does <em>not</em> ship the Flyway command-line
 * distribution. Flyway core, the MySQL/MariaDB module and the JDBC driver are
 * already inside the deployed CARLOS WAR (the application uses them for its
 * boot-time {@code carlos.flyway.onBoot} gate), and the migration set is on
 * that same WAR classpath at {@code db/migration}. Running against the WAR's
 * own jars and its own migration resources is what makes the history this
 * writes byte-for-byte acceptable to the validator the application runs at
 * startup — a separately downloaded CLI could drift from the deployed WAR and
 * turn every boot into a checksum failure.</p>
 *
 * <p>Credentials arrive in the environment ({@code FLYWAY_URL},
 * {@code FLYWAY_USER}, {@code FLYWAY_PASSWORD}), never on the command line:
 * any local user can read {@code /proc/&lt;pid&gt;/cmdline} while the process
 * runs, and this one connects to a database holding PHI.</p>
 *
 * <p>Usage: {@code FlywayRunner (info|validate|migrate|baseline|repair) locations}</p>
 *
 * @since 2026-08-20
 */
public final class FlywayRunner {

    /**
     * The genesis baseline of the CARLOS schema: common {@code V1} plus the
     * province {@code V1.0.1}/{@code V1.0.2} files. Adopting a pre-Flyway
     * OSCAR/OpenO datadir at plain {@code 1} would let Flyway re-run the
     * province files, and {@code V1.0.1} DROPs and recreates province tables —
     * data loss. Keep in lockstep with database/mysql/migration/flyway.conf.
     */
    private static final String BASELINE_VERSION = "1.0.2";
    private static final String BASELINE_DESCRIPTION = "CARLOS full genesis (V1 + province V1.0.1/V1.0.2)";

    private FlywayRunner() {
    }

    /**
     * Silence one INFO line OpenTelemetry emits on first use when an SDK is present.
     *
     * <p>This runner's classpath is the deployed WAR's. The OpenTelemetry SDK
     * used to arrive transitively through Selenium's remote driver, until
     * #5474 excluded it. Without the SDK this line no longer occurs. If it is
     * reintroduced, merely touching the API makes GlobalOpenTelemetry announce
     * that it found the autoconfigure SDK and is not using it:
     *
     * <pre>
     * INFO: AutoConfiguredOpenTelemetrySdk found on classpath but automatic
     * configuration is disabled. To enable, run your JVM with
     * -Dotel.java.global-autoconfigure.enabled=true
     * </pre>
     *
     * <p>It is advice for someone who wants telemetry, not a problem — but it
     * lands in the middle of `apt install` output, where the only other lines
     * are this package's own progress, and it has been read as an installation
     * error by more than one tester. Enabling autoconfiguration would silence
     * it too, but by starting an exporter this deployment never asked for.
     *
     * <p>The logger is named by string rather than by class so this stays
     * compilable, and harmless, if OpenTelemetry ever leaves the classpath.
     */
    // Held in a static field on purpose: LogManager keeps loggers WEAKLY, so a logger nothing
    // references can be collected — and recreated at default level — between this call and
    // Flyway's first touch of the OpenTelemetry API, making the suppressed INFO line reappear
    // intermittently under GC pressure.
    private static Logger openTelemetryLogger;

    private static void quietenOpenTelemetry() {
        openTelemetryLogger = Logger.getLogger("io.opentelemetry.api.GlobalOpenTelemetry");
        openTelemetryLogger.setLevel(Level.WARNING);
    }

    /**
     * Entry point invoked by {@code carlos-ctl db-migrate}.
     *
     * @param args {@code args[0]} is the Flyway command (info, validate,
     *             migrate, baseline or repair); {@code args[1]} is the
     *             comma-separated migration location list, restricted to the
     *             classpath locations this package ships.
     */
    public static void main(String[] args) {
        quietenOpenTelemetry();
        if (args.length < 2) {
            System.err.println("usage: FlywayRunner <info|validate|migrate|baseline|repair> <locations>");
            System.exit(2);
        }
        final String command = args[0];
        final String[] locations = args[1].split(",");
        // Only the migration sets this package ships. carlos-ctl passes
        // exactly these; refusing anything else (a filesystem: location above
        // all) means a compromised or confused caller cannot point a
        // root-credentialed migration run at arbitrary SQL on disk.
        for (String location : locations) {
            switch (location) {
                case "classpath:db/migration/common":
                case "classpath:db/migration/on":
                case "classpath:db/migration/bc":
                    break;
                default:
                    System.err.println("refusing migration location outside the packaged set: "
                            + location.replaceAll("[^\\x20-\\x7e]", "?"));
                    System.exit(2);
            }
        }

        final String url;
        try {
            url = jdbcUrl(requireEnv("FLYWAY_URL"));
        } catch (IllegalArgumentException invalid) {
            // A JDBC URL can contain credentials. Do not echo it or an
            // exception message while reporting an invalid configuration.
            System.err.println("invalid FLYWAY_URL: unsupported or malformed JDBC configuration");
            System.exit(2);
            return;
        }
        final String user = requireEnv("FLYWAY_USER");
        final String password = System.getenv("FLYWAY_PASSWORD");

        // Flyway resets LogFactory on each operation. Register its configured
        // console hook, rather than a one-time setLogCreator override that the
        // reset discards. Our delegate keeps the WAR's existing SLF4J backend.
        final ExistingObjectNotes notes = new ExistingObjectNotes(new Slf4jLogCreator());
        if ("migrate".equals(command)) {
            LogFactory.setFallbackLogCreator(notes);
        }
        final var configuration = Flyway.configure(FlywayRunner.class.getClassLoader())
                .loggers("migrate".equals(command) ? "console" : "auto")
                .driver(MariaDbCompatibilityDriver.class.getName())
                .dataSource(url, user, password == null ? "" : password)
                .locations(locations)
                .baselineVersion(BASELINE_VERSION)
                .baselineDescription(BASELINE_DESCRIPTION)
                // Never auto-baseline: stamping a non-empty pre-Flyway schema
                // during migrate is the data-loss trap described above. The
                // `baseline` verb is the explicit, operator-chosen path.
                .baselineOnMigrate(false)
                .validateOnMigrate(true)
                // Parity with the application's boot-time FlywaySchemaValidator
                // (src/.../db/FlywaySchemaValidator.java): without these, this
                // tool would ACCEPT a schema the boot gate then REJECTS —
                // carlos-ctl db-migrate/db-validate reporting success while the
                // service refuses to start. ignoreMigrationPatterns(empty)
                // makes validate fail when an older WAR meets a newer-migrated
                // database; failOnMissingLocations catches a truncated
                // classpath instead of silently validating against fewer
                // migrations.
                .ignoreMigrationPatterns(new String[0])
                .failOnMissingLocations(true)
                .cleanDisabled(true);
        if ("migrate".equals(command)) {
            // The replacement runs on Flyway's migration connection, one statement at a time.
            configuration.batch(false).callbacks(new GenesisNotesCompatibility(), notes.install);
        }
        final Flyway flyway = configuration.load();

        int exitCode = 0;
        try {
            switch (command) {
                case "info":
                    printInfo(flyway.info().all());
                    break;
                case "validate":
                    flyway.validate();
                    System.out.println("schema validates against the migrations shipped in this WAR");
                    break;
                case "migrate":
                    final MigrateResult result = flyway.migrate();
                    System.out.printf("applied %d migration(s); schema is at %s%n",
                            result.migrationsExecuted,
                            result.targetSchemaVersion == null ? "(unchanged)" : result.targetSchemaVersion);
                    break;
                case "baseline":
                    flyway.baseline();
                    System.out.println("stamped flyway_schema_history at " + BASELINE_VERSION);
                    break;
                case "repair":
                    flyway.repair();
                    System.out.println("repaired flyway_schema_history");
                    break;
                default:
                    // The raw argument is process input; strip anything
                    // non-printable rather than echoing it verbatim into a
                    // log a terminal will render.
                    System.err.println("unknown command: "
                            + command.replaceAll("[^\\x20-\\x7e]", "?"));
                    System.exit(2);
            }
        } catch (RuntimeException e) {
            // Flyway's own message is the useful part; a stack trace here only
            // buries it in the postinst output an operator has to read. The
            // command echo gets the same printable-ASCII filter as the
            // unknown-command branch — by the time execution reaches this
            // catch the switch has vetted it, but every stderr message that
            // includes process input follows one rule.
            System.err.println("flyway " + command.replaceAll("[^\\x20-\\x7e]", "?")
                    + " failed: " + e.getMessage());
            exitCode = 1;
        } finally {
            notes.printSummary(System.out);
        }
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    /** Preserve the JDBC URLs generated by previously installed carlos-ctl versions. */
    static String jdbcUrl(String configuredUrl) {
        if (!MariaDbJdbcCompatibility.isMariaDbUrl(configuredUrl)) {
            throw new IllegalArgumentException("Flyway requires a MySQL or MariaDB JDBC URL");
        }
        try {
            var settings = MariaDbJdbcCompatibility.settings(configuredUrl, new java.util.Properties());
            if (org.mariadb.jdbc.Configuration.parse(settings.url(), settings.properties()) == null) {
                throw new IllegalArgumentException("Invalid JDBC configuration");
            }
            return MariaDbJdbcCompatibility.normalizeUrl(configuredUrl);
        } catch (java.sql.SQLException invalid) {
            throw new IllegalArgumentException("Invalid JDBC configuration");
        }
    }

    /**
     * The published genesis scripts contain mysqldump's SQL_NOTES save and restore.
     * Use MariaDB's note_verbosity for those two statements on the migration
     * connection, leaving the original resources available for Flyway's checksums.
     */
    private static final class GenesisNotesCompatibility implements Callback {
        private static final Set<String> GENESIS_SCRIPTS = Set.of(
                "V1__baseline_schema.sql", "V1.0.1__on_schema.sql", "V1.0.2__on_data.sql",
                "V1.0.1__bc_schema.sql", "V1.0.2__bc_data.sql");

        @Override public boolean supports(Event event, Context context) {
            return event == Event.BEFORE_EACH_MIGRATE_STATEMENT && context.getMigrationInfo() != null
                    && GENESIS_SCRIPTS.contains(context.getMigrationInfo().getScript())
                    && replacementFor(context.getStatement().getSql()) != null;
        }

        @Override public boolean canHandleInTransaction(Event event, Context context) { return true; }

        @Override public String getCallbackName() { return "CARLOS genesis note settings"; }

        private static String replacementFor(String sql) {
            return switch (sql.strip()) {
                case "/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;" ->
                    "SET @CARLOS_SAVED_NOTE_VERBOSITY = @@SESSION.note_verbosity, SESSION note_verbosity = ''";
                case "/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;" ->
                    "SET SESSION note_verbosity = @CARLOS_SAVED_NOTE_VERBOSITY, @CARLOS_SAVED_NOTE_VERBOSITY = NULL";
                default -> null;
            };
        }

        @Override public void handle(Event event, Context context) {
            final String replacement = replacementFor(context.getStatement().getSql());
            try (var statement = context.getConnection().createStatement()) {
                statement.execute(replacement);
            } catch (SQLException failure) {
                throw new FlywayException("Could not set MariaDB note verbosity during genesis", failure);
            }
            throw new FlywayBlockStatementExecutionException(
                    new ErrorDetails(CoreErrorCode.FAULT, "Replaced legacy SQL_NOTES statement"),
                    "Applied the equivalent session note_verbosity setting");
        }
    }

    /**
     * Only a run that applied V1 itself has known empty legacy tables. Adoption, restart
     * and upgrade runs must keep their diagnostics, including row-size warnings.
     * Flyway calls AFTER_EACH_MIGRATE_STATEMENT before logging the statement's warnings.
     * With batching off we can require a single warning from one successful statement
     * and consume that context once. A change in logging order fails open.
     */
    static final class FreshInstallNotes implements Callback {
        private static final Pattern ROW_LIMIT = Pattern.compile(
                "DB: Row size too large \\(> ([1-9][0-9]{0,4})\\)\\. Changing some columns to TEXT or BLOB may help\\. "
                + "In current row format, BLOB prefix of 0 bytes is stored inline\\. \\(SQL State:  - Error Code: 139\\)");
        private static final Pattern SMART_TABLE = Pattern.compile(
                "CREATE TABLE IF NOT EXISTS `(fhir_smart_(?:client|launch_context|authorization|jti_replay|signing_key))` \\(");
        private static final Pattern PROVIDER_IDS = Pattern.compile(
                "DB: Unknown table '[^'\\r\\n]+\\.carlos_6912_provider_ids' \\(SQL State:  - Error Code: 1051\\)");
        private static final Pattern ONTARIO_REQUEST = Pattern.compile(
                "DB: Table '[^'\\r\\n]+\\.ereferral_request' doesn't exist \\(SQL State:  - Error Code: 1146\\)");
        private final Map<String, String> wideForms = new TreeMap<>();
        private boolean fresh;
        private boolean bc;
        private boolean ontario;
        private String script;
        private String firstLine;
        private int guardedTables;
        private boolean capacityChecked;

        @Override public boolean supports(Event event, Context context) {
            return event == Event.AFTER_EACH_MIGRATE || event == Event.AFTER_EACH_MIGRATE_STATEMENT
                    || event == Event.AFTER_EACH_MIGRATE_STATEMENT_ERROR;
        }

        @Override public boolean canHandleInTransaction(Event event, Context context) { return true; }

        @Override public String getCallbackName() { return "CARLOS fresh schema diagnostics"; }

        @Override public void handle(Event event, Context context) {
            script = null;
            if (context.getMigrationInfo() == null) return;
            String name = context.getMigrationInfo().getScript();
            if (event == Event.AFTER_EACH_MIGRATE) {
                if ("V1__baseline_schema.sql".equals(name)) fresh = true;
                if ("V1.0.1__bc_schema.sql".equals(name)) bc = true;
                if ("V1.0.1__on_schema.sql".equals(name)) ontario = true;
                return;
            }
            if (!fresh || event != Event.AFTER_EACH_MIGRATE_STATEMENT) return;
            var statement = context.getStatement();
            var diagnostics = statement.getWarnings();
            if (diagnostics == null || diagnostics.size() != 1) return;
            script = name;
            firstLine = statement.getSql().lines().map(String::strip)
                    .filter(line -> !line.isEmpty() && !line.startsWith("--")).findFirst().orElse("");
        }

        boolean summarize(String message) {
            String name = script;
            script = null;
            if (!fresh || name == null || message == null) return false;
            var limit = ROW_LIMIT.matcher(message);
            if (limit.matches()) {
                String form = wideForm(name, firstLine);
                if (form == null) return false;
                wideForms.put(form, limit.group(1));
                return true;
            }
            // V1.0.59.50 leaves the removal loop when SELECT INTO finds no more payload checks.
            if (name.equals("V1.0.59.50__cds_preparation_payload_capacity.sql")
                    && firstLine.equals("CALL carlos_cds_preparation_capacity_1_0_59_50();")
                    && message.equals("DB: No data - zero rows fetched, selected, or processed (SQL State:  - Error Code: 1329)")) {
                capacityChecked = true;
                return true;
            }
            boolean guarded = switch (name) {
                case "V1.0.59.81__fix_hibernate_schema_drift.sql", "V1.0.59.84__align_wcb_provider_no.sql" ->
                        firstLine.equals("DROP TEMPORARY TABLE IF EXISTS carlos_6912_provider_ids;")
                                && PROVIDER_IDS.matcher(message).matches();
                case "V1.0.59.83__appointment_search.sql" ->
                        firstLine.equals("CREATE TABLE IF NOT EXISTS AppointmentSearch (")
                                && alreadyExists(message, "AppointmentSearch");
                case "V1.0.59.114__smart_fhir_common_foundation.sql" -> {
                    var table = SMART_TABLE.matcher(firstLine);
                    yield bc ? firstLine.equals("ALTER TABLE IF EXISTS ereferral_request")
                            && ONTARIO_REQUEST.matcher(message).matches()
                            : ontario && table.matches() && alreadyExists(message, table.group(1));
                }
                default -> false;
            };
            if (guarded) guardedTables++;
            return guarded;
        }

        private static boolean alreadyExists(String message, String table) {
            return message.equals("DB: Table '" + table + "' already exists (SQL State:  - Error Code: 1050)");
        }

        private static String wideForm(String name, String ddl) {
            return switch (name) {
                case "V1.0.1__bc_schema.sql" -> ddl.matches("CREATE TABLE `formBCAR(?:2007|2012)?` \\(")
                        ? ddl.split("`")[1] : null;
                case "V1.0.6__restore_live_legacy_bc_tables_and_reference_data.sql" -> switch (ddl) {
                    case "CREATE TABLE IF NOT EXISTS `formBCClientChartChecklist` (" -> "formBCClientChartChecklist";
                    case "CREATE TABLE IF NOT EXISTS formBCNewBorn(" -> "formBCNewBorn";
                    default -> null;
                };
                case "V1.0.59.29__preserve_oscar19_text_capacity.sql" -> ddl.matches("ALTER TABLE `formBCAR(?:2007|2012)?`")
                        ? ddl.split("`")[1] : null;
                case "V1.0.59.31__restore_bcar2007_urine_culture_text.sql" ->
                        ddl.equals("ALTER TABLE `formBCAR2007`") ? "formBCAR2007" : null;
                default -> null;
            };
        }

        void printSummary(PrintStream output, int warnings) {
            if (!fresh) return;
            if (capacityChecked) output.println("schema setup: no legacy CDS payload size checks remain.");
            wideForms.forEach((form, limit) -> output.printf(
                    "schema setup: fully populated rows can exceed the InnoDB row limit (139) in %s "
                    + "(> %s bytes). Check row sizes before importing legacy forms.%n", form, limit));
            output.printf("schema setup: %d guarded table operation(s) skipped, %d migration warning(s).%n",
                    guardedTables, warnings);
        }
    }

    /**
     * Summarize the SQL warnings for idempotent DDL. MariaDB Connector/J omits
     * SQL states from warnings. Errors and all other warnings retain their levels.
     */
    static final class ExistingObjectNotes implements LogCreator {
        private static final Pattern INDEX = Pattern.compile(
                "DB: Duplicate key name '[^\\r\\n]+' \\(SQL State: (?:42000)? - Error Code: 1061\\)");
        private static final Pattern COLUMN = Pattern.compile(
                "DB: Duplicate column name '[^\\r\\n]+' \\(SQL State: (?:42S21)? - Error Code: 1060\\)");
        // Only the temporary routines explicitly dropped with IF EXISTS in the shipped scripts.
        private static final Pattern PROCEDURE = Pattern.compile(
                "DB: PROCEDURE [^\\r\\n]+\\.(?:carlos_index_contract_1_0_59_6|carlos_cds_provider_index68"
                + "|carlos_measurements_deleted_index_1_0_59_46|carlos_cds_laboratory_result_index_1_0_59_47"
                + "|carlos_cds_import_unit_index_1_0_59_48|carlos_cds_export_attempt_checkpoint_1_0_59_49"
                + "|carlos_cds_preparation_capacity_1_0_59_50|carlos_ensure_historical_roster_lookup"
                + "|carlos_widen_bpmh_drugs_57|carlos_widen_favorite_field_59|carlos_widen_favorites_59|carlos_widen_bpmh_note_60"
                + "|carlos_widen_prescription_method_61|carlos_widen_o19_text_63|carlos_widen_phone_71"
                + "|carlos_contact_engine_711|carlos_widen_phone_711|carlos_widen_form_76"
                + "|carlos_check_invoice_88|carlos_check_antenatal_89"
                + "|carlos_patient_alert_text_1_0_59_92|carlos_drop_shadow_index_1_0_59_93"
                + "|carlos_drop_shadow_index_1_0_59_94|carlos_drop_hl7_message_dup_1_0_59_95"
                + "|carlos_check_native_form_store|carlos_seed_native_form_source|carlos_index_form_patients) does not exist "
                + "\\(SQL State: (?:42000)? - Error Code: 1305\\)");
        private final LogCreator delegate;
        final FreshInstallNotes install = new FreshInstallNotes();
        private int warnings;
        private int indexes;
        private int columns;
        private int procedures;

        ExistingObjectNotes(LogCreator delegate) {
            this.delegate = delegate;
        }

        @Override
        public Log createLogger(Class<?> type) {
            final Log original = delegate.createLogger(type);
            // Match the SQL-warning emitter, not arbitrary application messages.
            // An upstream logger/format change leaves warnings visible by default.
            if (type != ErrorOverridesSupportStub.class) {
                return original;
            }
            return new Log() {
                @Override public boolean isDebugEnabled() { return original.isDebugEnabled(); }
                @Override public void debug(String message) { original.debug(message); }
                @Override public void info(String message) { original.info(message); }
                @Override public void notice(String message) { original.notice(message); }
                @Override public void error(String message) { original.error(message); }
                @Override public void error(String message, Exception exception) {
                    original.error(message, exception);
                }
                @Override public void warn(String message) {
                    if (install.summarize(message)) return;
                    if (message != null && INDEX.matcher(message).matches()) {
                        indexes++;
                    } else if (message != null && COLUMN.matcher(message).matches()) {
                        columns++;
                    } else if (message != null && PROCEDURE.matcher(message).matches()) {
                        procedures++;
                    } else {
                        warnings++;
                        original.warn(message);
                    }
                }
            };
        }

        void printSummary(PrintStream output) {
            if (indexes + columns > 0) {
                output.printf("schema setup: %d index(es) and %d column(s) were already present; "
                        + "kept their existing definitions.%n", indexes, columns);
            }
            if (procedures > 0) {
                output.printf("schema setup: %d temporary procedure(s) were already absent before creation.%n",
                        procedures);
            }
            install.printSummary(output, warnings);
        }
    }

    private static void printInfo(MigrationInfo[] all) {
        final List<MigrationInfo> infos = Arrays.asList(all);
        System.out.printf("%-12s %-10s %-60s %s%n", "VERSION", "STATE", "DESCRIPTION", "TYPE");
        for (MigrationInfo info : infos) {
            System.out.printf("%-12s %-10s %-60s %s%n",
                    info.getVersion() == null ? "" : info.getVersion().toString(),
                    info.getState().getDisplayName(),
                    info.getDescription(),
                    info.getType());
        }
    }

    private static String requireEnv(String name) {
        final String value = System.getenv(name);
        if (value == null || value.isEmpty()) {
            System.err.println(name + " must be set in the environment");
            System.exit(2);
        }
        return value;
    }
}
