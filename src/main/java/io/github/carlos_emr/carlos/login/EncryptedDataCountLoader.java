/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.login;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.env.PropertySourcesPropertyResolver;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.StringJoiner;

/**
 * Counts the stored records that only the application key {@code encryption.util.secret.key} can
 * read, so that a start without the key can tell a new installation from one that lost its key.
 *
 * <p>It runs before the Spring context exists, so it opens its own connection with the
 * {@code db_*} settings of the {@code dataSource} bean ({@code spring_jpa.xml}). It only reads, and
 * hands out names and numbers, never a stored value.</p>
 *
 * <p>Add a place here when something new is encrypted with that key for good. Sign-ins, tokens and
 * notices in progress (the other {@code encrypted_*} columns of ONE ID) are left out: they expire,
 * and nobody has to enter them again.</p>
 *
 * @since 2026.08
 */
public final class EncryptedDataCountLoader {

    /** Start of a value from {@code EncryptionUtils.encrypt}; an MCEDT password has a prefix before it. */
    private static final String APPLICATION_ENVELOPE = "%{ENC}%";
    /** Start of a value sealed with the ONE ID key, which is derived from the application key by default. */
    private static final String ONE_ID_ENVELOPE = "{ONEID1}%";

    /** SQLStates for a table or column that this schema does not have; the last three are H2's. */
    private static final Set<String> NOT_IN_THIS_SCHEMA = Set.of("42S02", "42S22", "42S03", "42S04");

    /**
     * One kind of data.
     *
     * @param label    String what an administrator calls it
     * @param envelope String LIKE pattern bound to every {@code ?} of the source
     * @param source   String table and condition of one query over fixed names
     */
    private record Kind(String label, String envelope, String source) {
    }

    private static final List<Kind> KINDS = List.of(
            new Kind("email accounts", APPLICATION_ENVELOPE, "emailConfig t WHERE t.configDetails LIKE ?"),
            new Kind("fax accounts", APPLICATION_ENVELOPE, "fax_config t WHERE t.passwd LIKE ? OR t.faxPasswd LIKE ?"),
            new Kind("Teleplan and MCEDT passwords", APPLICATION_ENVELOPE, "property t"
                    + " WHERE t.name IN ('teleplan_password', 'mcedt_account_password') AND t.value LIKE ?"),
            new Kind("users with multi-factor authentication", APPLICATION_ENVELOPE, "security t WHERE t.mfaSecret LIKE ?"),
            new Kind("HRM connections", APPLICATION_ENVELOPE, "hrm_sftp_config t WHERE t.encrypted_ssh_private_key LIKE ?"
                    + " OR t.encrypted_ssh_passphrase LIKE ? OR t.encrypted_aes_decryption_key LIKE ?"),
            new Kind("OLIS connections", APPLICATION_ENVELOPE, "olis_config t WHERE t.encrypted_mtls_keystore LIKE ?"
                    + " OR t.encrypted_mtls_password LIKE ? OR t.encrypted_wss_keystore LIKE ?"
                    + " OR t.encrypted_wss_password LIKE ? OR t.encrypted_client_secret LIKE ?"),
            new Kind("SMART signing keys", APPLICATION_ENVELOPE,
                    "fhir_smart_signing_key t WHERE t.encrypted_private_jwk LIKE ?"),
            new Kind("eReferral credentials", APPLICATION_ENVELOPE,
                    "ereferral_credential_vault t WHERE t.encrypted_value LIKE ?"),
            new Kind("ONE ID connections", ONE_ID_ENVELOPE, "oneid_profile_config t WHERE t.encrypted_secrets_json LIKE ?"),
            // An encrypted image has no marker. Its random first bytes can look like those of a plain
            // image, so every image that is long enough to be encrypted (IV and tag) counts.
            new Kind("signature images (older ones may be unencrypted)", null,
                    "DigitalSignature t WHERE OCTET_LENGTH(t.signatureImage) >= 28"));

    private EncryptedDataCountLoader() {
    }

    /**
     * Counts what is stored, one per account, user or image.
     *
     * @param settings Properties the application's settings
     * @return String for example {@code "fax accounts: 2, HRM connections: 1"}; empty when nothing is stored
     * @throws SQLException if the database cannot be reached or read; its message may repeat settings
     */
    // SQL_INJECTION_JDBC, SQL_PREPARED_STATEMENT_GENERATED_FROM_NONCONSTANT_STRING: the text is one of
    // the fixed KINDS above; nothing from a request, the settings or the database reaches it.
    @SuppressFBWarnings(value = {"SQL_INJECTION_JDBC", "SQL_PREPARED_STATEMENT_GENERATED_FROM_NONCONSTANT_STRING"},
            justification = "The SQL text is one of the fixed KINDS; the pattern is a bound parameter")
    public static String describe(Properties settings) throws SQLException {
        String oneIdKeyFile = settings.getProperty(OneIdDeploymentTrustRoots.PROP_KEYRING_FILE);
        boolean oneIdHasItsOwnKey = oneIdKeyFile != null && !oneIdKeyFile.isBlank();
        StringJoiner found = new StringJoiner(", ");
        try (Connection connection = connect(settings)) {
            for (Kind kind : KINDS) {
                if (oneIdHasItsOwnKey && ONE_ID_ENVELOPE.equals(kind.envelope())) {
                    continue;
                }
                try (PreparedStatement query = connection.prepareStatement("SELECT COUNT(*) FROM " + kind.source())) { // NOSONAR java:S2077 - one of the fixed KINDS; the pattern is bound
                    for (int i = 1; i <= kind.source().chars().filter(c -> c == '?').count(); i++) {
                        query.setString(i, kind.envelope());
                    }
                    try (ResultSet row = query.executeQuery()) {
                        if (row.next() && row.getLong(1) > 0) {
                            found.add(kind.label() + ": " + row.getLong(1));
                        }
                    }
                } catch (SQLException e) {
                    // The other province's schema, or an empty one: nothing is stored there.
                    if (e.getSQLState() == null || !NOT_IN_THIS_SCHEMA.contains(e.getSQLState())) {
                        throw e;
                    }
                }
            }
        }
        return found.toString();
    }

    private static Connection connect(Properties settings) throws SQLException {
        // Spring fills ${...} in these settings from the same file when it creates the data source.
        MutablePropertySources sources = new MutablePropertySources();
        sources.addLast(new PropertiesPropertySource("settings", settings));
        PropertySourcesPropertyResolver resolver = new PropertySourcesPropertyResolver(sources);
        DriverManagerDataSource database = new DriverManagerDataSource();
        try {
            database.setDriverClassName(resolver.getProperty("db_driver", ""));
            database.setUrl(resolver.getProperty("db_uri", "") + resolver.getProperty("db_name", ""));
            database.setUsername(resolver.getProperty("db_username"));
            database.setPassword(resolver.getProperty("db_password"));
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw new SQLException("A db_* setting is missing or wrong", e);
        }
        return database.getConnection();
    }
}
