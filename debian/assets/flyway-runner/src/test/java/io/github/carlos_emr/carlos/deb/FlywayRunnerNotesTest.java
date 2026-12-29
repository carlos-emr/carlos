/* Copyright (c) 2026 CARLOS Contributors. GPL version 3 or later. */
package io.github.carlos_emr.carlos.deb;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.flywaydb.core.api.configuration.Configuration;
import org.flywaydb.core.api.logging.Log;
import org.flywaydb.core.api.logging.LogFactory;
import org.flywaydb.core.internal.proprietaryStubs.ErrorOverridesSupportStub;

/** Test launcher without a test-framework dependency, run against the deployed WAR's Flyway API during packaging. */
public final class FlywayRunnerNotesTest {
    private static final String INDEX = "DB: Duplicate key name 'existing_index' "
            + "(SQL State:  - Error Code: 1061)";
    private static final String COLUMN = "DB: Duplicate column name 'existing_column' "
            + "(SQL State:  - Error Code: 1060)";

    private static final String PROCEDURE = "DB: PROCEDURE carlos.carlos_cds_provider_index68 does not exist "
            + "(SQL State:  - Error Code: 1305)";
    private static final String ROSTER_PROCEDURE = "DB: PROCEDURE carlos.carlos_ensure_historical_roster_lookup "
            + "does not exist (SQL State:  - Error Code: 1305)";
    private static final String FORM_PROCEDURE = "DB: PROCEDURE carlos.carlos_widen_form_76 does not exist "
            + "(SQL State:  - Error Code: 1305)";
    private static final String ALERT_PROCEDURE = "DB: PROCEDURE carlos.carlos_patient_alert_text_1_0_59_92 "
            + "does not exist (SQL State:  - Error Code: 1305)";

    private static final String INVOICE_PROCEDURE = "DB: PROCEDURE carlos.carlos_check_invoice_88 does not exist "
            + "(SQL State:  - Error Code: 1305)";
    private static final String ANTENATAL_PROCEDURE = "DB: PROCEDURE carlos.carlos_check_antenatal_89 does not exist "
            + "(SQL State:  - Error Code: 1305)";
    private static final List<String> NATIVE_FORM_PROCEDURES = List.of(
            "carlos_check_native_form_store", "carlos_seed_native_form_source", "carlos_index_form_patients");

    public static void main(String[] args) {
        RecordingLog sink = new RecordingLog();
        FlywayRunner.ExistingObjectNotes notes = new FlywayRunner.ExistingObjectNotes(type -> sink);
        Log logger = notes.createLogger(ErrorOverridesSupportStub.class);
        require(summary(notes).isEmpty(), "no notes must produce no summary");
        logger.warn(INDEX);
        logger.warn(COLUMN);
        logger.warn(PROCEDURE);
        logger.warn(ROSTER_PROCEDURE);
        logger.warn(PROCEDURE.replace("carlos_cds_provider_index68", "carlos_widen_bpmh_drugs_57"));
        logger.warn(PROCEDURE.replace("carlos_cds_provider_index68", "carlos_widen_favorite_field_59"));
        logger.warn(PROCEDURE.replace("carlos_cds_provider_index68", "carlos_widen_favorites_59"));
        logger.warn(PROCEDURE.replace("carlos_cds_provider_index68", "carlos_widen_bpmh_note_60"));
        logger.warn(PROCEDURE.replace("carlos_cds_provider_index68", "carlos_widen_prescription_method_61"));
        logger.warn(PROCEDURE.replace("carlos_cds_provider_index68", "carlos_widen_o19_text_63"));
        logger.warn(PROCEDURE.replace("carlos_cds_provider_index68", "carlos_widen_phone_71"));
        logger.warn(PROCEDURE.replace("carlos_cds_provider_index68", "carlos_contact_engine_711"));
        logger.warn(PROCEDURE.replace("carlos_cds_provider_index68", "carlos_widen_phone_711"));
        logger.warn(FORM_PROCEDURE);
        logger.warn(ALERT_PROCEDURE);
        logger.warn(INVOICE_PROCEDURE);
        logger.warn(ANTENATAL_PROCEDURE);
        logger.warn(PROCEDURE.replace("carlos_cds_provider_index68", "carlos_drop_shadow_index_1_0_59_93"));
        logger.warn(PROCEDURE.replace("carlos_cds_provider_index68", "carlos_drop_shadow_index_1_0_59_94"));
        logger.warn(PROCEDURE.replace("carlos_cds_provider_index68", "carlos_drop_hl7_message_dup_1_0_59_95"));
        for (String name : NATIVE_FORM_PROCEDURES) logger.warn(PROCEDURE.replace("carlos_cds_provider_index68", name));
        require(sink.events.isEmpty(), "expected existing-object notes must not look like warnings");
        require(summary(notes).equals("schema setup: 1 index(es) and 1 column(s) were already present; "
                + "kept their existing definitions." + System.lineSeparator()
                + "schema setup: 21 temporary procedure(s) were already absent before creation."
                + System.lineSeparator()), "summary must explain the no-ops");

        // Only the exact message/state/code combination is an expected note.
        // Real data collisions, truncation, unknown columns and format changes
        // must remain visible rather than being caught by an overbroad filter.
        List<String> warnings = List.of(
                "DB: Duplicate entry '1' for key 'PRIMARY' (SQL State: 23000 - Error Code: 1062)",
                "DB: Data truncated for column 'value' (SQL State: 01000 - Error Code: 1265)",
                "DB: Unknown column 'missing' (SQL State: 42S22 - Error Code: 1054)",
                PROCEDURE.replace("carlos_cds_provider_index68", "unknown_routine"),
                PROCEDURE.replace("carlos_cds_provider_index68", "carlos_drop_shadow_index_1_0_59_95"),
                PROCEDURE.replace("carlos_cds_provider_index68", "carlos_drop_hl7_message_dup_1_0_59_95_local"),
                ROSTER_PROCEDURE.replace("roster_lookup", "roster_lookup_clinic"),
                PROCEDURE.replace("carlos_cds_provider_index68", "carlos_widen_bpmh_drugs_57_clinic"),
                PROCEDURE.replace("carlos_cds_provider_index68", "carlos_widen_favorites_590"),
                PROCEDURE.replace("carlos_cds_provider_index68", "carlos_widen_bpmh_note_600"),
                PROCEDURE.replace("carlos_cds_provider_index68", "carlos_widen_prescription_method_61_clinic"),
                PROCEDURE.replace("carlos_cds_provider_index68", "carlos_widen_o19_text_63_clinic"),
                PROCEDURE.replace("carlos_cds_provider_index68", "carlos_widen_phone_71_clinic"),
                PROCEDURE.replace("carlos_cds_provider_index68", "carlos_contact_engine_711_clinic"),
                PROCEDURE.replace("carlos_cds_provider_index68", "carlos_widen_phone_711_clinic"),
                PROCEDURE.replace("carlos_cds_provider_index68", "carlos_drop_shadow_index_1_0_59_93_clinic"),
                FORM_PROCEDURE.replace("form_76", "form_760"),
                FORM_PROCEDURE.replace("form_76", "form_76_clinic"),
                FORM_PROCEDURE.replace("1305", "1304"),
                ALERT_PROCEDURE.replace("1_0_59_92", "1_0_59_92_local"),
                INVOICE_PROCEDURE.replace("invoice_88", "invoice_880"),
                ANTENATAL_PROCEDURE.replace("antenatal_89", "antenatal_89_local"),
                INVOICE_PROCEDURE.replace("1305", "1304"),
                ANTENATAL_PROCEDURE.replace("State:  ", "State: 45000 "),
                PROCEDURE.replace("carlos_cds_provider_index68", "carlos_check_native_form_store_clinic"),
                PROCEDURE.replace("carlos_cds_provider_index68", "carlos_seed_native_form_sources"),
                PROCEDURE.replace("carlos_cds_provider_index68", "carlos_index_form_patients_2"),
                PROCEDURE.replace("carlos_cds_provider_index68", "carlos_widen_form_numbers_109"),
                FORM_PROCEDURE.replace("State:  ", "State: 45000 "),
                PROCEDURE.replace("1305", "1304"), INDEX.replace("State:  ", "State: 01000 "),
                COLUMN.replace("1060", "1062"),
                "different prefix: " + INDEX, INDEX + " more details", "duplicate key", "DB: other warning");
        for (String warning : warnings) {
            logger.warn(warning);
            require(sink.events.getLast().equals("warn:" + warning), "warning must pass through: " + warning);
        }
        require(sink.events.size() == warnings.size(), "all unexpected warnings must be forwarded");

        // Error paths are never filtered, even when their text matches a note.
        logger.error(INDEX);
        require(sink.events.getLast().equals("error:" + INDEX), "duplicate index errors must pass through");
        Exception cause = new IllegalStateException("migration failed");
        logger.error(PROCEDURE);
        require(sink.events.getLast().equals("error:" + PROCEDURE), "missing procedure errors must pass through");
        Exception callFailure = new IllegalStateException("form procedure failed");
        logger.error(FORM_PROCEDURE, callFailure);
        require(sink.events.getLast().equals("error:" + FORM_PROCEDURE) && sink.cause == callFailure,
                "failed form procedure calls must retain their exception");
        logger.error(FORM_PROCEDURE);
        require(sink.events.getLast().equals("error:" + FORM_PROCEDURE), "missing form procedure errors must pass through");
        logger.error(INVOICE_PROCEDURE);
        require(sink.events.getLast().equals("error:" + INVOICE_PROCEDURE), "missing invoice procedure errors must pass through");
        logger.error(ANTENATAL_PROCEDURE, cause);
        require(sink.events.getLast().equals("error:" + ANTENATAL_PROCEDURE) && sink.cause == cause,
                "missing antenatal procedure errors must retain their exception");
        logger.error(COLUMN, cause);
        require(sink.events.getLast().equals("error:" + COLUMN) && sink.cause == cause,
                "duplicate column errors must retain their exception");
        logger.debug("debug");
        logger.info("info");
        logger.notice("notice");
        require(logger.isDebugEnabled(), "debug setting must remain unchanged");
        require(sink.events.subList(sink.events.size() - 3, sink.events.size())
                .equals(List.of("debug:debug", "info:info", "notice:notice")), "other levels must pass through");

        // Other Flyway/application logger categories keep their original object.
        require(notes.createLogger(FlywayRunnerNotesTest.class) == sink, "other logger categories must be untouched");
        sink.warn(INDEX);
        require(sink.events.getLast().equals("warn:" + INDEX), "other categories must retain duplicate warnings");
        // Exercise Flyway's real logging lifecycle too: a direct setLogCreator
        // override passes decorator-only tests but disappears during migrate.
        Configuration configuration = (Configuration) Proxy.newProxyInstance(
                Configuration.class.getClassLoader(), new Class<?>[] {Configuration.class},
                (proxy, method, arguments) -> {
                    if ("getLoggers".equals(method.getName())) {
                        return new String[] {"console"};
                    }
                    throw new AssertionError("unexpected configuration access: " + method.getName());
                });
        RecordingLog resetSink = new RecordingLog();
        FlywayRunner.ExistingObjectNotes resetNotes = new FlywayRunner.ExistingObjectNotes(type -> resetSink);
        LogFactory.setFallbackLogCreator(resetNotes);
        LogFactory.setConfiguration(configuration);
        LogFactory.getLog(ErrorOverridesSupportStub.class).warn(INDEX.replace("State:  ", "State: 42000 "));
        // RE-FETCH after the reset rather than reusing the reference above: what
        // has to survive is the LOOKUP, because Flyway asks LogFactory for its
        // logger again on each operation. Logging through a logger obtained
        // before the reset would still reach the old decorator and pass even if
        // the reset handed Flyway an undecorated one.
        LogFactory.setConfiguration(configuration);
        Log refetched = LogFactory.getLog(ErrorOverridesSupportStub.class);
        refetched.warn(COLUMN);
        refetched.warn(FORM_PROCEDURE.replace("State:  ", "State: 42000 "));
        refetched.warn(INVOICE_PROCEDURE.replace("State:  ", "State: 42000 "));
        refetched.warn(ANTENATAL_PROCEDURE.replace("State:  ", "State: 42000 "));
        require(resetSink.events.isEmpty(), "expected notes must remain summarized after configuration resets");
        require(summary(resetNotes).contains("1 index(es) and 1 column(s)"), "both notes must survive reset");
        require(summary(resetNotes).contains("3 temporary procedure(s)"), "explicit procedure state of all form notes must be recognized");
        refetched.warn("retained warning after reset");
        require(resetSink.events.equals(List.of("warn:retained warning after reset")),
                "real warnings must still pass through after a reset");
        System.out.println("PASS Flyway existing-object notes, warnings, errors, delegation and configuration resets");
    }

    private static String summary(FlywayRunner.ExistingObjectNotes notes) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        notes.printSummary(new PrintStream(bytes, true, StandardCharsets.UTF_8));
        return bytes.toString(StandardCharsets.UTF_8);
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class RecordingLog implements Log {
        final List<String> events = new ArrayList<>();
        Exception cause;
        @Override public boolean isDebugEnabled() { return true; }
        @Override public void debug(String message) { events.add("debug:" + message); }
        @Override public void info(String message) { events.add("info:" + message); }
        @Override public void notice(String message) { events.add("notice:" + message); }
        @Override public void warn(String message) { events.add("warn:" + message); }
        @Override public void error(String message) { events.add("error:" + message); }
        @Override public void error(String message, Exception exception) {
            events.add("error:" + message);
            cause = exception;
        }
    }
}
