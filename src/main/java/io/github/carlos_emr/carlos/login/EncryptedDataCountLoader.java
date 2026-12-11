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
package io.github.carlos_emr.carlos.login;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.email.core.EmailConfigSecrets;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.env.PropertySourcesPropertyResolver;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.StringJoiner;

/**
 * Counts the stored records that hold data encrypted with the application key
 * {@code encryption.util.secret.key}, so {@link Startup} can tell a fresh install (nothing to
 * orphan: generate a key) from a server whose key has gone missing (refuse to start).
 *
 * <p>Startup runs before the Spring context, so this uses plain JDBC with the same {@code db_*}
 * settings, and the same URL assembly, as the {@code dataSource} bean in {@code spring_jpa.xml}.
 * It only ever runs {@code SELECT}s. It deliberately leaves the JDBC read-only routing flag unset:
 * a replication-aware driver can send read-only connections to a stale replica instead of the
 * application's source database.</p>
 *
 * <p>What is counted, one record per account, user or image:</p>
 * <ul>
 *   <li>{@code emailConfig.configDetails}: the JSON fields named by
 *       {@link EmailConfigSecrets#secretFieldNames()}.</li>
 *   <li>{@code fax_config.passwd} and {@code fax_config.faxPasswd} ({@code FaxConfig}).</li>
 *   <li>{@code property.value} where {@code name = 'teleplan_password'} ({@code TeleplanUserPassDAO}).
 *       The table is common to every province; only BC installs have the row.</li>
 *   <li>{@code sms_config.webhook_secret} and every value in the {@code sms_config.credentials} JSON
 *       ({@code SmsConfig}, Administration &gt; SMS). The table arrives with the SMS settings
 *       page; until then it is absent and counts as empty.</li>
 *   <li>{@code security.mfaSecret} ({@code MfaManagerImpl}).</li>
 *   <li>{@code DigitalSignature.signatureImage} ({@code DigitalSignatureManagerImpl}).</li>
 *   <li>{@code oneid_*} {@code {ONEID1}} encrypted columns ({@code oneid_profile_config},
 *       {@code oneid_auth_attempt}, {@code oneid_browser_grant}, {@code oneid_token_cleanup_queue},
 *       and {@code oneid_notification_outbox}). Absent on BC and pre-migration Ontario schemas,
 *       where they count cleanly as empty.</li>
 * </ul>
 *
 * <p>String values must pass
 * {@link EncryptionUtils#isWellFormedCiphertext(String)} (the {@code {ENC}} marker plus Base64 of at
 * least an IV and a GCM tag) or {@link OneIdEnvelopeCipher#isWellFormedCiphertext(String)} (the
 * {@code {ONEID1}} marker and binary v1 header). Signature images carry no marker, and their random
 * IV can start with any image magic bytes. Every signature long enough to be ciphertext is therefore
 * counted conservatively, including legacy plaintext images: without the key they cannot be safely
 * distinguished. Only byte lengths are fetched; image contents are not loaded or decoded.</p>
 *
 * <p>A table or column that this schema does not have (an empty schema before Flyway runs, an older
 * or partial schema) counts as holding nothing; one INFO line names every such place, so a
 * {@code db_name} that points at the wrong, empty schema is visible rather than looking like a
 * fresh install. Any other failure is reported in the result, never swallowed, so the caller can
 * refuse to start rather than guess.</p>
 *
 * <p><strong>Security:</strong> no stored value, credential, JSON or ciphertext is logged or put in
 * a failure description. Failures are described by SQLState, vendor error code and exception class
 * only: driver messages can echo connection settings.</p>
 *
 * @since 2026-09-29
 */
final class EncryptedDataCountLoader {

    private static final Logger logger = MiscUtils.getLogger();

    /**
     * SQLStates meaning "no such table or column". 42S02 and 42S22 are the X/Open codes MariaDB and
     * MySQL Connector/J report; 42S03 and 42S04 are H2's variants of 42S02.
     */
    private static final Set<String> ABSENT_OBJECT_STATES = Set.of("42S02", "42S03", "42S04", "42S22");

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /** The kinds of data encrypted with the application key, with operator-facing wording. */
    enum Kind {
        EMAIL_CREDENTIALS("email sender accounts",
                "re-enter the SMTP password or API key of each email sender account"),
        FAX_CREDENTIALS("fax accounts",
                "re-enter each fax account's password in Administration > Faxes > Configure Fax"),
        TELEPLAN_CREDENTIALS("Teleplan passwords",
                "re-enter the Teleplan password"),
        SMS_CREDENTIALS("SMS settings",
                "re-enter the SMS webhook secret and provider credentials in Administration > SMS > Configure SMS"),
        MFA_SECRETS("users with an MFA secret",
                "reset MFA for each of those users, who cannot log in until it is reset"),
        DIGITAL_SIGNATURES("stored digital signature images",
                "signature images encrypted with the old key cannot be recovered; legacy plaintext images are unaffected"),
        ONEID_CREDENTIALS("Ontario ONE ID encrypted records",
                "restore the ONE ID keyring or re-enter encrypted ONE ID and gateway secrets in Administration > ONE ID");

        private final String label;
        private final String remedy;

        Kind(String label, String remedy) {
            this.label = label;
            this.remedy = remedy;
        }

        String label() {
            return label;
        }

        String remedy() {
            return remedy;
        }
    }

    /** Opens the connection to count with. The loader closes it. */
    @FunctionalInterface
    interface ConnectionSource {
        Connection open() throws SQLException, ClassNotFoundException;
    }

    /**
     * What was counted. {@link #failures()} names each place that could not be read; when it is not
     * empty the counts are only a lower bound.
     *
     * @param counts   records holding ciphertext, per kind; kinds with none are absent
     * @param failures sanitized descriptions of what could not be read
     */
    record Result(Map<Kind, Integer> counts, List<String> failures) {

        Result {
            Map<Kind, Integer> copy = new EnumMap<>(Kind.class);
            counts.forEach((kind, count) -> {
                if (count != null && count > 0) {
                    copy.put(kind, count);
                }
            });
            counts = Collections.unmodifiableMap(copy);
            failures = List.copyOf(failures);
        }

        /** @return records that may hold ciphertext, across all kinds */
        int total() {
            return counts.values().stream().mapToInt(Integer::intValue).sum();
        }

        /** @return true when signature images are the only kind found, in a complete check */
        boolean onlySignatures() {
            return complete() && counts.size() == 1 && counts.containsKey(Kind.DIGITAL_SIGNATURES);
        }

        /** @return true when every place was checked; signature counts remain conservative */
        boolean complete() {
            return failures.isEmpty();
        }

        /** @return e.g. {@code "email sender accounts: 2, fax accounts: 1"}, or {@code "none"} */
        String describeCounts() {
            if (counts.isEmpty()) {
                return "none";
            }
            StringJoiner joiner = new StringJoiner(", ");
            counts.forEach((kind, count) -> joiner.add(kind.label() + ": " + count));
            return joiner.toString();
        }

        /** @return the remedy for each kind found, joined into one sentence fragment */
        String describeRemedies() {
            StringJoiner joiner = new StringJoiner("; ");
            counts.keySet().forEach(kind -> joiner.add(kind.remedy()));
            return joiner.toString();
        }

        /** @return the unread places, e.g. {@code "fax_config.passwd (SQLState 42000, ...)"} */
        String describeFailures() {
            return String.join("; ", failures);
        }
    }

    /** A test on one result row: does its value hold ciphertext? */
    @FunctionalInterface
    private interface CiphertextTest {
        boolean matches(ResultSet row) throws SQLException;
    }

    /**
     * One read-only query. Column 1 is the row's primary key, so a record with several encrypted
     * columns (a fax account with both passwords) is counted once.
     */
    private record Probe(Kind kind, String location, String sql, List<String> parameters, CiphertextTest test) {
    }

    /** LIKE pattern for a value that starts with the {@code {ENC}} marker. */
    private static final String STARTS_WITH_MARKER = "{ENC}%";

    /** LIKE pattern for a value that starts with the {@code {ONEID1}} contextual envelope marker. */
    private static final String STARTS_WITH_ONEID1_MARKER = OneIdEnvelopeCipher.PREFIX + "%";

    /*
     * Fixed SQL, no user input. The {ENC} and {ONEID1} patterns are bound as parameters, not
     * written as literals, so no driver can mistake the brace for a JDBC escape. LIKE only narrows
     * the rows fetched; each value is then checked exactly (utf8mb4_general_ci makes LIKE
     * case-insensitive, which only fetches more rows). JSON probes read every non-null document:
     * a valid JSON escape can hide any part of the marker from SQL LIKE while the runtime parser
     * still reads it as ciphertext.
     */
    private static final List<Probe> PROBES = List.of(
            new Probe(Kind.EMAIL_CREDENTIALS, "emailConfig.configDetails",
                    "SELECT id, configDetails FROM emailConfig WHERE configDetails IS NOT NULL",
                    List.of(),
                    row -> emailConfigHoldsCiphertext(row.getString(2))),
            new Probe(Kind.FAX_CREDENTIALS, "fax_config.passwd",
                    "SELECT id, passwd FROM fax_config WHERE passwd LIKE ?",
                    List.of(STARTS_WITH_MARKER),
                    row -> EncryptionUtils.isWellFormedCiphertext(row.getString(2))),
            new Probe(Kind.FAX_CREDENTIALS, "fax_config.faxPasswd",
                    "SELECT id, faxPasswd FROM fax_config WHERE faxPasswd LIKE ?",
                    List.of(STARTS_WITH_MARKER),
                    row -> EncryptionUtils.isWellFormedCiphertext(row.getString(2))),
            new Probe(Kind.TELEPLAN_CREDENTIALS, "property.value (teleplan_password)",
                    "SELECT id, value FROM property WHERE name = ? AND value LIKE ?",
                    List.of("teleplan_password", STARTS_WITH_MARKER), // NOSONAR java:S2068 - property name, not a credential
                    row -> EncryptionUtils.isWellFormedCiphertext(row.getString(2))),
            new Probe(Kind.SMS_CREDENTIALS, "sms_config.webhook_secret",
                    "SELECT id, webhook_secret FROM sms_config WHERE webhook_secret LIKE ?",
                    List.of(STARTS_WITH_MARKER),
                    row -> EncryptionUtils.isWellFormedCiphertext(row.getString(2))),
            // SmsConfig encrypts every credential value, under field names that depend on the provider.
            new Probe(Kind.SMS_CREDENTIALS, "sms_config.credentials",
                    "SELECT id, credentials FROM sms_config WHERE credentials IS NOT NULL",
                    List.of(),
                    row -> smsCredentialsHoldCiphertext(row.getString(2))),
            new Probe(Kind.MFA_SECRETS, "security.mfaSecret",
                    "SELECT security_no, mfaSecret FROM security WHERE mfaSecret LIKE ?",
                    List.of(STARTS_WITH_MARKER),
                    row -> EncryptionUtils.isWellFormedCiphertext(row.getString(2))),
            // A markerless ciphertext IV can match any image header. Do not infer plaintext
            // from that prefix and silently generate a replacement key over encrypted signatures.
            new Probe(Kind.DIGITAL_SIGNATURES, "DigitalSignature.signatureImage",
                    "SELECT id, OCTET_LENGTH(signatureImage)"
                            + " FROM DigitalSignature WHERE signatureImage IS NOT NULL",
                    List.of(),
                    row -> row.getLong(2) >= EncryptionUtils.MIN_CIPHERTEXT_BYTES),
            // Ontario ONE ID & ONE Access Gateway contextual {ONEID1} columns (absent on BC / pre-V1.0.83).
            new Probe(Kind.ONEID_CREDENTIALS, "oneid_profile_config.encrypted_secrets_json",
                    "SELECT id, encrypted_secrets_json FROM oneid_profile_config WHERE encrypted_secrets_json IS NOT NULL",
                    List.of(),
                    row -> oneIdSecretsHoldCiphertext(row.getString(2))),
            new Probe(Kind.ONEID_CREDENTIALS, "oneid_auth_attempt.encrypted_pkce_verifier",
                    "SELECT id, encrypted_pkce_verifier FROM oneid_auth_attempt WHERE encrypted_pkce_verifier LIKE ?",
                    List.of(STARTS_WITH_ONEID1_MARKER),
                    row -> OneIdEnvelopeCipher.isWellFormedCiphertext(row.getString(2))),
            new Probe(Kind.ONEID_CREDENTIALS, "oneid_auth_attempt.encrypted_nonce",
                    "SELECT id, encrypted_nonce FROM oneid_auth_attempt WHERE encrypted_nonce LIKE ?",
                    List.of(STARTS_WITH_ONEID1_MARKER),
                    row -> OneIdEnvelopeCipher.isWellFormedCiphertext(row.getString(2))),
            new Probe(Kind.ONEID_CREDENTIALS, "oneid_auth_attempt.encrypted_staged_payload",
                    "SELECT id, encrypted_staged_payload FROM oneid_auth_attempt WHERE encrypted_staged_payload LIKE ?",
                    List.of(STARTS_WITH_ONEID1_MARKER),
                    row -> OneIdEnvelopeCipher.isWellFormedCiphertext(row.getString(2))),
            new Probe(Kind.ONEID_CREDENTIALS, "oneid_browser_grant.encrypted_entitlements",
                    "SELECT id, encrypted_entitlements FROM oneid_browser_grant WHERE encrypted_entitlements LIKE ?",
                    List.of(STARTS_WITH_ONEID1_MARKER),
                    row -> OneIdEnvelopeCipher.isWellFormedCiphertext(row.getString(2))),
            new Probe(Kind.ONEID_CREDENTIALS, "oneid_browser_grant.encrypted_access_token",
                    "SELECT id, encrypted_access_token FROM oneid_browser_grant WHERE encrypted_access_token LIKE ?",
                    List.of(STARTS_WITH_ONEID1_MARKER),
                    row -> OneIdEnvelopeCipher.isWellFormedCiphertext(row.getString(2))),
            // Added by on/V1.0.84; absent, and counted as empty, on a schema that stops at V1.0.83.
            new Probe(Kind.ONEID_CREDENTIALS, "oneid_browser_grant.encrypted_launch_context",
                    "SELECT id, encrypted_launch_context FROM oneid_browser_grant WHERE encrypted_launch_context LIKE ?",
                    List.of(STARTS_WITH_ONEID1_MARKER),
                    row -> OneIdEnvelopeCipher.isWellFormedCiphertext(row.getString(2))),
            new Probe(Kind.ONEID_CREDENTIALS, "oneid_token_cleanup_queue.encrypted_access_token",
                    "SELECT id, encrypted_access_token FROM oneid_token_cleanup_queue WHERE encrypted_access_token LIKE ?",
                    List.of(STARTS_WITH_ONEID1_MARKER),
                    row -> OneIdEnvelopeCipher.isWellFormedCiphertext(row.getString(2))),
            new Probe(Kind.ONEID_CREDENTIALS, "oneid_token_cleanup_queue.encrypted_refresh_token",
                    "SELECT id, encrypted_refresh_token FROM oneid_token_cleanup_queue WHERE encrypted_refresh_token LIKE ?",
                    List.of(STARTS_WITH_ONEID1_MARKER),
                    row -> OneIdEnvelopeCipher.isWellFormedCiphertext(row.getString(2))),
            new Probe(Kind.ONEID_CREDENTIALS, "oneid_token_cleanup_queue.encrypted_id_token_hint",
                    "SELECT id, encrypted_id_token_hint FROM oneid_token_cleanup_queue WHERE encrypted_id_token_hint LIKE ?",
                    List.of(STARTS_WITH_ONEID1_MARKER),
                    row -> OneIdEnvelopeCipher.isWellFormedCiphertext(row.getString(2))),
            new Probe(Kind.ONEID_CREDENTIALS, "oneid_notification_outbox.encrypted_recipient",
                    "SELECT id, encrypted_recipient FROM oneid_notification_outbox WHERE encrypted_recipient LIKE ?",
                    List.of(STARTS_WITH_ONEID1_MARKER),
                    row -> OneIdEnvelopeCipher.isWellFormedCiphertext(row.getString(2))),
            new Probe(Kind.ONEID_CREDENTIALS, "oneid_notification_outbox.encrypted_payload",
                    "SELECT id, encrypted_payload FROM oneid_notification_outbox WHERE encrypted_payload LIKE ?",
                    List.of(STARTS_WITH_ONEID1_MARKER),
                    row -> OneIdEnvelopeCipher.isWellFormedCiphertext(row.getString(2))));

    private final ConnectionSource connectionSource;

    EncryptedDataCountLoader(ConnectionSource connectionSource) {
        this.connectionSource = connectionSource;
    }

    /**
     * Builds a loader that connects with the {@code db_driver}, {@code db_uri}, {@code db_name},
     * {@code db_username} and {@code db_password} settings the application's data source uses.
     * Nested property references and defaults use Spring's resolution rules, with no JVM or
     * environment property sources, just like {@code OscarPropertyPlaceholderConfigurer}.
     *
     * @param properties the loaded application properties
     * @return a loader for that database
     */
    static EncryptedDataCountLoader fromProperties(Properties properties) {
        return new EncryptedDataCountLoader(() -> openConnection(properties));
    }

    /**
     * Counts the records holding ciphertext. Never throws: every failure is in the result.
     *
     * @return the counts, and what could not be read
     */
    Result load() {
        Connection connection;
        try {
            connection = connectionSource.open();
        } catch (Exception | LinkageError e) {
            // LinkageError: a driver class that fails to load or initialise.
            return new Result(Map.of(), List.of("database connection (" + describe(e) + ")"));
        }

        Map<Kind, Set<String>> found = new EnumMap<>(Kind.class);
        List<String> failures = new ArrayList<>();
        List<String> absent = new ArrayList<>();
        try {
            for (Probe probe : PROBES) {
                runProbe(connection, probe, found, failures, absent);
            }
        } finally {
            closeQuietly(connection);
        }
        if (!absent.isEmpty()) {
            // INFO, not DEBUG: on a schema with none of these tables (a wrong db_name, say), this line is
            // what tells it apart from a fresh install. Fixed table and column names only.
            logger.info("Encryption key check: not in this schema, counted as empty: {}",
                    String.join(", ", absent));
        }

        Map<Kind, Integer> counts = new EnumMap<>(Kind.class);
        found.forEach((kind, ids) -> counts.put(kind, ids.size()));
        return new Result(counts, failures);
    }

    // FindSecBugs SQL_INJECTION_JDBC / SpotBugs SQL_PREPARED_STATEMENT_GENERATED_FROM_NONCONSTANT_STRING:
    // probe.sql() is only ever one of the fixed PROBES strings above, and every value is a bound
    // parameter; nothing from a request, the properties file or the database reaches the SQL.
    @SuppressFBWarnings(value = {"SQL_INJECTION_JDBC", "SQL_PREPARED_STATEMENT_GENERATED_FROM_NONCONSTANT_STRING"},
            justification = "SQL is one of the fixed PROBES constants; values are bound parameters")
    private static void runProbe(Connection connection, Probe probe, Map<Kind, Set<String>> found,
                                 List<String> failures, List<String> absent) {
        Set<String> ids = found.computeIfAbsent(probe.kind(), kind -> new HashSet<>());
        String tablePrefix = tableNamePrefix(probe.location());
        try (PreparedStatement statement = connection.prepareStatement(probe.sql())) {
            statement.setQueryTimeout(30);
            for (int i = 0; i < probe.parameters().size(); i++) {
                statement.setString(i + 1, probe.parameters().get(i));
            }
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    if (probe.test().matches(rows)) {
                        ids.add(tablePrefix + ":" + rows.getLong(1));
                    }
                }
            }
        } catch (SQLException e) {
            if (e.getSQLState() != null && ABSENT_OBJECT_STATES.contains(e.getSQLState())) {
                // Not in this schema (e.g. an older one without DigitalSignature): nothing is stored
                // there for a missing key to orphan.
                absent.add(probe.location());
                return;
            }
            failures.add(probe.location() + " (" + describe(e) + ")");
        } catch (RuntimeException e) {
            failures.add(probe.location() + " (" + describe(e) + ")");
        }
    }

    private static String tableNamePrefix(String location) {
        int dot = location.indexOf('.');
        return dot > 0 ? location.substring(0, dot) : location;
    }

    /**
     * True when {@code oneid_profile_config.encrypted_secrets_json} holds either a direct
     * {@code {ONEID1}} envelope or a JSON object whose string values hold a {@code {ONEID1}}
     * envelope.
     */
    private static boolean oneIdSecretsHoldCiphertext(String value) {
        if (OneIdEnvelopeCipher.isWellFormedCiphertext(value)) {
            return true;
        }
        JsonNode root = jsonObject(value);
        if (root == null) {
            return false;
        }
        for (JsonNode child : root) {
            if (child != null && child.isValueNode()
                    && OneIdEnvelopeCipher.isWellFormedCiphertext(child.asText())) {
                return true;
            }
        }
        return false;
    }

    /**
     * True when a {@code configDetails} value holds ciphertext in a credential field. A value that
     * is not a JSON object is not counted: no sender can read a credential out of it with any key.
     */
    private static boolean emailConfigHoldsCiphertext(String configDetails) {
        JsonNode root = jsonObject(configDetails);
        if (root == null) {
            return false;
        }
        for (String field : EmailConfigSecrets.secretFieldNames()) {
            if (holdsCiphertext(root.get(field))) {
                return true;
            }
        }
        return false;
    }

    /**
     * True when an {@code sms_config.credentials} value holds ciphertext in any field. Unlike email,
     * every value there is a credential, under names that depend on the provider, so no field list
     * is needed. A value that is not a JSON object is not counted, as for email.
     */
    private static boolean smsCredentialsHoldCiphertext(String credentials) {
        JsonNode root = jsonObject(credentials);
        if (root == null) {
            return false;
        }
        for (JsonNode value : root) {
            if (holdsCiphertext(value)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The parsed JSON object, or null when the value is blank or not a JSON object. The parser's
     * message can quote the value, so it is dropped, never logged.
     */
    private static JsonNode jsonObject(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        JsonNode root;
        try {
            root = OBJECT_MAPPER.readTree(json);
        } catch (Exception e) {
            return null;
        }
        return root != null && root.isObject() ? root : null;
    }

    private static boolean holdsCiphertext(JsonNode value) {
        return value != null && value.isValueNode() && EncryptionUtils.isWellFormedCiphertext(value.asText());
    }

    /** Connector/J connect timeout for the startup check, in milliseconds. */
    private static final String CONNECT_TIMEOUT_MILLIS = "15000";

    private static Connection openConnection(Properties properties) throws SQLException, ClassNotFoundException {
        // Spring resolves nested ${...} references in every dataSource setting. Resolve from the
        // same loaded application properties, without adding system properties or the environment,
        // so the guard cannot inspect a different database or reject otherwise valid credentials.
        MutablePropertySources sources = new MutablePropertySources();
        sources.addLast(new PropertiesPropertySource("carlosProperties", properties));
        PropertySourcesPropertyResolver resolver = new PropertySourcesPropertyResolver(sources);
        String driver = resolver.getProperty("db_driver");
        String uri = resolver.getProperty("db_uri");
        if (driver == null || driver.isBlank() || uri == null || uri.isBlank()) {
            throw new MissingSettingsException("db_driver or db_uri is not set");
        }
        String name = resolver.getProperty("db_name");
        registerDriver(driver.trim());
        String url = uri + (name == null ? "" : name);
        Properties connection = new Properties();
        putIfSet(connection, "user", resolver.getProperty("db_username"));
        putIfSet(connection, "password", resolver.getProperty("db_password"));
        if (url.startsWith("jdbc:mysql:") || url.startsWith("jdbc:mariadb:")) {
            // An unreachable host would otherwise hang startup until the OS gives up on TCP;
            // this check only runs when the key is missing, and it fails closed either way.
            connection.setProperty("connectTimeout", CONNECT_TIMEOUT_MILLIS);
            connection.setProperty("socketTimeout", "30000");
        }
        return DriverManager.getConnection(url, connection);
    }

    /**
     * Registers the configured driver through this webapp's class loader, as the data source
     * would: a driver in WEB-INF/lib is not visible to DriverManager's own service lookup. Only
     * known driver names are loaded, by literal; any other name is left to DriverManager, so a
     * configured string never chooses which class is loaded.
     */
    private static void registerDriver(String driver) throws ClassNotFoundException {
        switch (driver) {
            case "com.mysql.cj.jdbc.Driver" -> Class.forName("com.mysql.cj.jdbc.Driver");
            case "com.mysql.jdbc.Driver" -> Class.forName("com.mysql.jdbc.Driver");
            case "org.mariadb.jdbc.Driver" -> Class.forName("org.mariadb.jdbc.Driver");
            case "org.h2.Driver" -> Class.forName("org.h2.Driver");
            default -> logger.debug("Encryption key check: db_driver is not one it loads itself; relying on"
                    + " DriverManager");
        }
    }

    private static void putIfSet(Properties target, String key, String value) {
        if (value != null) {
            target.setProperty(key, value);
        }
    }

    private static void closeQuietly(Connection connection) {
        try {
            connection.close();
        } catch (SQLException | RuntimeException e) {
            logger.debug("Encryption key check: closing the connection failed ({})", describe(e));
        }
    }

    /** SQLState, vendor code and class only: driver messages can echo URLs and settings. */
    private static String describe(Throwable failure) {
        if (failure instanceof MissingSettingsException) {
            return failure.getMessage();
        }
        if (failure instanceof SQLException sqlException) {
            return "SQLState " + LogSafe.sanitize(String.valueOf(sqlException.getSQLState()))
                    + ", error " + sqlException.getErrorCode()
                    + ", " + failure.getClass().getName();
        }
        return failure.getClass().getName();
    }

    /** A connection that cannot be attempted; its message is fixed text and safe to show. */
    private static final class MissingSettingsException extends SQLException {
        private static final long serialVersionUID = 1L;

        MissingSettingsException(String message) {
            super(message);
        }
    }
}
