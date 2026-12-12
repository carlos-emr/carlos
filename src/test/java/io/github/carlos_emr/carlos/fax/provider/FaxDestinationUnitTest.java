/* Copyright (c) 2026 CARLOS Contributors. GPL version 2 or later. */
package io.github.carlos_emr.carlos.fax.provider;

import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;

@Tag("unit")
@DisplayName("Provider-aware fax destination validation")
class FaxDestinationUnitTest {
    @ParameterizedTest
    @CsvSource({"MIDDLEWARE,+16045550101;ext=22,6045550101", "SRFAX,+16045550101;ext=22,16045550101",
            "SRFAX,+49305550101123;ext=22,+49305550101123"})
    void shouldKeepProviderQueueFormat_forTypedFax(FaxConfig.ProviderType provider, String stored, String expected)
            throws Exception {
        var number = FaxDestination.readTyped(stored);
        String queued = FaxDestination.forQueue(number, provider);
        assertThat(queued).isEqualTo(expected);
        if (provider == FaxConfig.ProviderType.SRFAX) {
            assertThat(SRFaxProviderClient.normalizeDestinationNumber(queued))
                    .isEqualTo(expected.startsWith("+") ? "011" + expected.substring(1) : expected);
        }
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL,2222222222", "1111111111,2222222222", "missing,2222222222", "3333333333,3333333333"}, nullValues = "NULL")
    @DisplayName("should explicitly select the preferred usable sender or the first usable fallback")
    void shouldSelectUsableSender_whenPreferredIsUnavailable(String preferred, String expected) {
        java.util.List<FaxConfig> accounts = java.util.stream.Stream.of("1111111111", "2222222222", "3333333333")
                .map(number -> { FaxConfig account = new FaxConfig(); account.setFaxNumber(number); return account; }).toList();
        assertThat(FaxDestination.selectSenderNumber(accounts, java.util.Set.of("2222222222", "3333333333"), preferred))
                .isEqualTo(expected);
        assertThat(FaxDestination.selectSenderNumber(accounts, java.util.Set.of(), preferred)).isNull();
    }

    @org.junit.jupiter.api.Test
    @DisplayName("should widen fax destinations without changing existing numbers or null values")
    void shouldPreserveStoredDestinations_whenApplyingInternationalMigration() throws Exception {
        try (var connection = java.sql.DriverManager.getConnection(
                "jdbc:h2:mem:fax-destination-" + java.util.UUID.randomUUID() + ";MODE=MySQL");
             var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE faxes(id INT PRIMARY KEY, destination VARCHAR(11) DEFAULT NULL)");
            statement.execute("INSERT INTO faxes VALUES(1,'14165550100'),(2,NULL)");
            statement.execute(java.nio.file.Files.readString(java.nio.file.Path.of(
                    "database/mysql/migration/common/V1.0.20__widen_fax_destination_for_international_numbers.sql")));
            statement.execute("INSERT INTO faxes VALUES(3,'+123456789012345')");
            try (var rows = statement.executeQuery("SELECT destination FROM faxes ORDER BY id")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString(1)).isEqualTo("14165550100");
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString(1)).isNull();
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString(1)).isEqualTo("+123456789012345");
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"1234567", "12345678", "123456789", "1234567890123456", "!!!!!!!", "+1234567"})
    @DisplayName("should reject undialable SRFax destinations before queuing")
    void shouldRejectDestination_whenSrfaxCannotDial(String raw) {
        assertThatThrownBy(() -> FaxDestination.forQueue(raw, FaxConfig.ProviderType.SRFAX))
                .isInstanceOf(FaxProviderException.class);
    }

    @ParameterizedTest
    @CsvSource({"416-555-0100,14165550100,14165550100", "+1 (416) 555-0100,14165550100,14165550100",
            "+44 20 7946 0100,+442079460100,011442079460100",
            "011442079460100,+442079460100,011442079460100",
            "+123456789012345,+123456789012345,011123456789012345",
            "+44207946,+44207946,01144207946"})
    @DisplayName("should preserve international intent until a single provider normalization")
    void shouldPreserveDialingIntent_whenQueuingSrfax(String raw, String queued, String transmitted) throws Exception {
        assertThat(FaxDestination.forQueue(raw, FaxConfig.ProviderType.SRFAX)).isEqualTo(queued);
        assertThat(SRFaxProviderClient.normalizeDestinationNumber(queued)).isEqualTo(transmitted);
    }

    @ParameterizedTest
    @ValueSource(strings = {"555-0100", "+5550100"})
    @DisplayName("should retain seven-digit destinations for legacy middleware")
    void shouldKeepLegacyLocalNumbers_whenMiddlewareSelected(String raw) throws Exception {
        assertThat(FaxDestination.forQueue(raw, FaxConfig.ProviderType.MIDDLEWARE)).isEqualTo("5550100");
    }

    @ParameterizedTest
    @CsvSource({"13100123,3100123", "16045550123,6045550123"})
    void shouldKeepDomesticPrefixOnlyForExistingMiddlewareJobs(String queued, String canonical) throws Exception {
        var relay = FaxConfig.ProviderType.MIDDLEWARE;
        var submitted = FaxDestination.readTyped(queued);
        assertThat(FaxDestination.forQueue(submitted, relay)).isEqualTo(canonical);
        assertThat(FaxDestination.middlewareDestination(queued, FaxDestination.fromQueue(queued))).isEqualTo(queued);
        assertThat(FaxDestination.middlewareDestination(canonical, FaxDestination.fromQueue(canonical)))
                .isEqualTo(canonical);
    }

    @org.junit.jupiter.api.Test
    void shouldMatchProviderWorkPhone_byBaseAndKeepExactAccountIdentifiers() {
        var accounts = java.util.stream.Stream.of("4165550101", "4165550100", "14165550100")
                .map(number -> { var account = new FaxConfig(); account.setFaxNumber(number); return account; })
                .toList();
        var usable = java.util.Set.of("4165550101", "4165550100", "14165550100");
        assertThat(FaxDestination.selectSenderNumber(accounts, usable, "416-555-0100 ext. 22"))
                .isEqualTo("4165550100");
        assertThat(FaxDestination.selectSenderNumber(accounts, usable, "14165550100")).isEqualTo("14165550100");
        assertThat(FaxDestination.baseComparisonKey("416-555-0100 ext. 22"))
                .isEqualTo(FaxDestination.baseComparisonKey("14165550100"))
                .isEqualTo(FaxDestination.baseComparisonKey("4165550100"));
    }

    @org.junit.jupiter.api.Test
    void shouldSeparatePostedLinesFromContacts_whenALegacyLineStartsWithAnAccessCode() {
        var accounts = java.util.stream.Stream.of("4165550101", "0116834000", "6045550123")
                .map(line -> { var a = new FaxConfig(); a.setFaxNumber(line); return a; }).toList();
        var usable = java.util.Set.of("4165550101", "0116834000", "6045550123");
        assertThat(FaxDestination.selectContactSender(accounts, usable, "+6834000")).isEqualTo("4165550101");
        assertThat(FaxDestination.selectContactSender(accounts, usable, "0116834000")).isEqualTo("4165550101");
        assertThat(FaxDestination.selectContactSender(accounts, usable, "+6045550123")).isEqualTo("4165550101");
        assertThat(FaxDestination.selectContactSender(accounts, usable, "604-555-0123 office")).isEqualTo("6045550123");
        assertThat(FaxDestination.coverSender(accounts, "0116834000", "604-555-0123")).isEqualTo("0116834000");
        assertThat(FaxDestination.coverSender(accounts, "7785550123", "604-555-0123")).isNull();
        assertThat(FaxDestination.coverSender(accounts, null, "+16045550123;ext=09")).isEqualTo("6045550123");
        assertThat(FaxDestination.sameAccount("+6045550123", "6045550123")).isFalse();
        assertThat(FaxDestination.sameAccount("6045550123", "1 (604) 555-0123")).isTrue();
        assertThat(FaxDestination.sameAccount("6045550123", "+44 20 6045550123")).isFalse();
    }

    @org.junit.jupiter.api.Test
    void shouldRetainStoredAndLegacyDestinations_withoutApplyingTypedRepairs() throws Exception {
        var sr = FaxConfig.ProviderType.SRFAX;
        var relay = FaxConfig.ProviderType.MIDDLEWARE;
        assertThat(FaxDestination.forQueue(FaxDestination.storedContact("+2505551234"), sr)).isEqualTo("+2505551234");
        assertThatThrownBy(() -> FaxDestination.readTyped("+2505551234")).isInstanceOf(FaxNumberRefusedException.class);
        assertThat(FaxDestination.forQueue(FaxDestination.storedContact("+4402079460100"), sr)).isEqualTo("+4402079460100");
        assertThat(FaxDestination.forQueue("604-555-0123 office", sr)).isEqualTo("16045550123");
        assertThat(FaxDestination.forQueue("604-555-0123 x22", relay)).isEqualTo("6045550123");
        assertThat(FaxDestination.forQueue("+6834000", relay)).isEqualTo("0116834000");
        assertThat(FaxDestination.forQueue("16045550123", relay)).isEqualTo("16045550123");
        assertThat(FaxDestination.middlewareDestination("16045550123", FaxDestination.fromQueue("16045550123")))
                .isEqualTo("16045550123");
        assertThat(FaxDestination.middlewareDestination("+16045550123;ext=22",
                FaxDestination.fromQueue("+16045550123;ext=22"))).isEqualTo("6045550123");
        assertThat(FaxDestination.forQueue("+13100123", relay)).isEqualTo("3100123");
        assertThatThrownBy(() -> FaxDestination.forQueue("+13100123", sr)).isInstanceOf(FaxProviderException.class);
        assertThat(SRFaxProviderClient.normalizeDestinationNumber("+16045550123;ext=22")).isEqualTo("16045550123");
        assertThat(SRFaxProviderClient.normalizeDestinationNumber("+6045550123")).isEqualTo("0116045550123");
    }
}
