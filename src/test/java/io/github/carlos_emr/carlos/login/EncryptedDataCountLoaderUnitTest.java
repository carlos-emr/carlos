/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.login;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
@Tag("read")
class EncryptedDataCountLoaderUnitTest {

    private static final String DATABASE = "encrypted_data_count";

    private Connection database;
    private Properties settings;

    @BeforeEach
    void openDatabase() throws SQLException {
        database = DriverManager.getConnection("jdbc:h2:mem:" + DATABASE, "sa", "");
        settings = new Properties();
        settings.setProperty("db_driver", "org.h2.Driver");
        settings.setProperty("db_uri", "jdbc:h2:mem:");
        settings.setProperty("db_name", DATABASE);
        settings.setProperty("db_username", "sa");
        settings.setProperty("db_password", "");
    }

    @AfterEach
    void closeDatabase() throws SQLException {
        database.close();
    }

    @ParameterizedTest(name = "{0}.{1}")
    @CsvSource(delimiter = '|', textBlock = """
            emailConfig                | configDetails                | {"username":"FAKE","password":"{ENC}RkFLRQ=="} | email accounts: 1
            fax_config                 | passwd                       | {ENC}RkFLRQ==         | fax accounts: 1
            fax_config                 | faxPasswd                    | {ENC}RkFLRQ==         | fax accounts: 1
            security                   | mfaSecret                    | {ENC}RkFLRQ==         | users with multi-factor authentication: 1
            hrm_sftp_config            | encrypted_ssh_private_key    | {ENC}RkFLRQ==         | HRM connections: 1
            hrm_sftp_config            | encrypted_ssh_passphrase     | {ENC}RkFLRQ==         | HRM connections: 1
            hrm_sftp_config            | encrypted_aes_decryption_key | {ENC}RkFLRQ==         | HRM connections: 1
            olis_config                | encrypted_mtls_keystore      | {ENC}RkFLRQ==         | OLIS connections: 1
            olis_config                | encrypted_mtls_password      | {ENC}RkFLRQ==         | OLIS connections: 1
            olis_config                | encrypted_wss_keystore       | {ENC}RkFLRQ==         | OLIS connections: 1
            olis_config                | encrypted_wss_password       | {ENC}RkFLRQ==         | OLIS connections: 1
            olis_config                | encrypted_client_secret      | {ENC}RkFLRQ==         | OLIS connections: 1
            fhir_smart_signing_key     | encrypted_private_jwk        | {ENC}RkFLRQ==         | SMART signing keys: 1
            ereferral_credential_vault | encrypted_value              | {ENC}RkFLRQ==         | eReferral credentials: 1
            oneid_profile_config       | encrypted_secrets_json       | {ONEID1}RkFLRQ==      | ONE ID connections: 1
            """)
    void shouldCountTheRecord_whenItsSecretIsEncrypted(String table, String column, String secret, String expected)
            throws SQLException {
        // Every column of the real table that is read, so that only the one under test holds a secret.
        execute("CREATE TABLE " + table + " (configDetails TEXT, passwd TEXT, faxPasswd TEXT, mfaSecret TEXT,"
                + " encrypted_ssh_private_key TEXT, encrypted_ssh_passphrase TEXT, encrypted_aes_decryption_key TEXT,"
                + " encrypted_mtls_keystore TEXT, encrypted_mtls_password TEXT, encrypted_wss_keystore TEXT,"
                + " encrypted_wss_password TEXT, encrypted_client_secret TEXT, encrypted_private_jwk TEXT,"
                + " encrypted_value TEXT, encrypted_secrets_json TEXT)");
        execute("INSERT INTO " + table + " (" + column + ") VALUES ('" + secret + "'), ('FAKE-plain'), (''), (NULL)");

        assertThat(EncryptedDataCountLoader.describe(settings)).isEqualTo(expected);
    }

    @Test
    void shouldCountOnlyTheTwoAccountPasswords_fromTheSharedPropertyTable() throws SQLException {
        execute("CREATE TABLE property (name TEXT, \"VALUE\" TEXT)");
        execute("INSERT INTO property VALUES ('teleplan_password', '{ENC}RkFLRQ=='),"
                + " ('mcedt_account_password', '{MCEDT:1}{ENC}RkFLRQ=='), ('mcedt_account_password', 'FAKE-plain'),"
                + " ('FAKE_note', '{ENC} is a word here')");
        // The name of the column is a reserved word in H2 only.
        settings.setProperty("db_name", DATABASE + ";NON_KEYWORDS=VALUE");

        assertThat(EncryptedDataCountLoader.describe(settings)).isEqualTo("Teleplan and MCEDT passwords: 2");
    }

    @Test
    void shouldCountEverySignatureImage_thatIsLongEnoughToBeEncrypted() throws SQLException {
        execute("CREATE TABLE DigitalSignature (signatureImage BLOB)");
        execute("INSERT INTO DigitalSignature VALUES (X'" + "ff".repeat(28) + "'), (X'" + "ff".repeat(27) + "'), (NULL)");

        assertThat(EncryptedDataCountLoader.describe(settings))
                .isEqualTo("signature images (older ones may be unencrypted): 1");
    }

    @Test
    void shouldNotCountOneIdSecrets_whenOneIdHasItsOwnKeyFile() throws SQLException {
        execute("CREATE TABLE oneid_profile_config (encrypted_secrets_json TEXT)");
        execute("INSERT INTO oneid_profile_config VALUES ('{ONEID1}RkFLRQ==')");
        settings.setProperty("oneid.keyring.file", "/etc/carlos-emr/FAKE-keyring.properties");

        assertThat(EncryptedDataCountLoader.describe(settings)).isEmpty();
    }

    @Test
    void shouldFindNothing_whenTheSchemaIsStillEmpty() throws SQLException {
        assertThat(EncryptedDataCountLoader.describe(settings)).isEmpty();
    }

    @Test
    void shouldReadTheDatabaseOfTheApplication_whenItsSettingsReferToOthers() throws SQLException {
        execute("CREATE TABLE fax_config (passwd TEXT, faxPasswd TEXT)");
        execute("INSERT INTO fax_config VALUES ('{ENC}RkFLRQ==', '{ENC}RkFLRQ==')");
        settings.setProperty("clinic", DATABASE);
        settings.setProperty("db_name", "${clinic}");

        assertThat(EncryptedDataCountLoader.describe(settings)).isEqualTo("fax accounts: 1");
    }

    @ParameterizedTest
    @CsvSource({"db_driver, ''", "db_uri, ''", "db_driver, FAKE.Driver", "db_password, ${missing}", "db_username, wrong"})
    void shouldThrow_whenTheDatabaseCannotBeAsked(String name, String value) {
        settings.setProperty(name, value);

        assertThatThrownBy(() -> EncryptedDataCountLoader.describe(settings)).isInstanceOf(SQLException.class);
    }

    @Test
    void shouldThrow_whenOnePlaceCannotBeRead() throws SQLException {
        // Any other error than a missing table must not read as "nothing stored".
        execute("CREATE TABLE damaged (passwd TEXT)");
        execute("CREATE VIEW fax_config AS SELECT CAST(passwd AS INT) AS passwd, passwd AS faxPasswd FROM damaged");
        execute("INSERT INTO damaged VALUES ('FAKE')");

        assertThatThrownBy(() -> EncryptedDataCountLoader.describe(settings)).isInstanceOf(SQLException.class);
    }

    private void execute(String sql) throws SQLException {
        try (Statement statement = database.createStatement()) {
            statement.execute(sql);
        }
    }
}
