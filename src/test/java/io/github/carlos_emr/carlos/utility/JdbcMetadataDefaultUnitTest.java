/*
 * Copyright (C) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility;

import org.mariadb.jdbc.Configuration;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.SQLException;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Tests driver selection and MariaDB option precedence using local fixtures. */
@Tag("unit")
class JdbcMetadataDefaultUnitTest extends CarlosUnitTestBase {
    private static final String URL = "jdbc:mysql://127.0.0.1/fixture";

    @Test
    void shouldRetainOrdinaryWarBehavior_withoutMetadataDefault() throws Exception {
        try (CarlosDataSource source = new CarlosDataSource()) {
            source.setUrl(URL);
            assertThat(source.getUrl()).startsWith("jdbc:mariadb://127.0.0.1/fixture?");
            assertThat(options(source)).containsKey("connectiontimezone").doesNotContainKey("useinformationschema");
        }
    }

    @Test
    void shouldApplyTheSameMetadataDefault_regardlessOfSetterOrder() throws Exception {
        try (CarlosDataSource before = new CarlosDataSource();
             CarlosDataSource after = new CarlosDataSource()) {
            before.setDefaultUseInformationSchema(false);before.setUrl(URL);
            after.setUrl(URL);after.setDefaultUseInformationSchema(false);
            assertThat(before.getUrl()).isEqualTo(after.getUrl());
            assertThat(options(before)).containsEntry("useinformationschema", "false");
        }
    }

    @Test
    void shouldRetainExplicitMetadataOption_overOperatorDefault() throws Exception {
        for (String query : new String[]{"useInformationSchema=true", "useInformationSchema=false",
                "%75seInformationSchema=%74rue", "USEINFORMATIONSCHEMA=false"}) {
            for (boolean defaultValue : new boolean[]{false, true}) {
                try (CarlosDataSource source = new CarlosDataSource()) {
                    source.setUrl(URL + "?" + query);source.setDefaultUseInformationSchema(defaultValue);
                    String expected = query.contains("true") || query.contains("%74rue") ? "true" : "false";
                    assertThat(options(source)).containsEntry("useinformationschema", expected)
                            .containsKey("connectiontimezone");
                }
            }
        }
    }

    @Test
    void shouldRecomputeFromOriginalUrl_whenMetadataDefaultChanges() throws Exception {
        try (CarlosDataSource source = new CarlosDataSource()) {
            source.setUrl(URL + "?serverTimezone=America/Toronto&connectTimeout=1234");
            String original = source.getUrl();
            source.setDefaultUseInformationSchema(false);
            assertThat(options(source)).containsEntry("useinformationschema", "false")
                    .containsEntry("connectiontimezone", "America/Toronto").containsEntry("connecttimeout", "1234");
            source.setDefaultUseInformationSchema(true);
            assertThat(options(source)).containsEntry("useinformationschema", "true");
            source.setDefaultUseInformationSchema(null);
            assertThat(source.getUrl()).isEqualTo(original);
        }
    }

    @Test
    void shouldApplyDefaultsOnce_whenUrlIsRepeatedOrReplaced() throws Exception {
        try (CarlosDataSource source = new CarlosDataSource()) {
            source.setDefaultUseInformationSchema(false);source.setUrl(URL);
            String first = source.getUrl();source.setUrl(URL);
            assertThat(source.getUrl()).isEqualTo(first);
            source.setUrl(URL + "?useInformationSchema=true");
            assertThat(source.getUrl()).contains("useInformationSchema=true").doesNotContain("useInformationSchema=false");
            source.setUrl(URL);
            assertThat(source.getUrl()).isEqualTo(first);
        }
    }

    @Test
    void shouldPreferExplicitDriverProperties_overUrlDefaults() throws Exception {
        try (CarlosDataSource source = new CarlosDataSource()) {
            source.setConnectionProperties("useInformationSchema=true;connectTimeout=1234");
            source.setDefaultUseInformationSchema(false);source.setUrl(URL);
            Properties properties = (Properties) ReflectionTestUtils.getField(source, "connectionProperties");
            var settings = MariaDbJdbcCompatibility.settings(source.getUrl(), properties);
            var effective = Configuration.parse(settings.url(), settings.properties());
            assertThat(source.getUrl()).contains("useInformationSchema=false");
            // MariaDB always uses information_schema; retain this legacy option without
            // pretending it changes the connector's metadata implementation.
            assertThat(effective.nonMappedOptions()).containsEntry("useInformationSchema", "true");
            assertThat(effective.connectTimeout()).isEqualTo(1234);
        }
    }

    @Test
    void shouldIgnoreOptionText_insideAnotherValue() throws Exception {
        try (CarlosDataSource source = new CarlosDataSource()) {
            source.setDefaultUseInformationSchema(false);
            source.setUrl(URL + "?label=useInformationSchema%3Dtrue");
            assertThat(options(source)).containsEntry("useinformationschema", "false")
                    .containsEntry("label", "useInformationSchema=true");
        }
    }

    @Test
    void shouldRejectMalformedEncoding_beforeApplyingDefaults() throws Exception {
        try (CarlosDataSource source = new CarlosDataSource()) {
            source.setDefaultUseInformationSchema(false);
            assertThatThrownBy(() -> source.setUrl(URL + "?%not-encoded=true")).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void shouldPreserveSignificantWhitespaceInDriverPropertyValues() throws Exception {
        try (var source = new CarlosDataSource()) {
            source.setUrl(URL);
            source.setConnectionProperties("user= fixture ;password=  ;trustStorePassword= ab=c ;"
                    + "clientCertificateKeyStorePassword= padded ;  =ignored");
            var factory = (CarlosDriverConnectionFactory) source.createConnectionFactory();
            assertThat(factory.properties()).containsEntry("user", " fixture ")
                    .containsEntry("password", "  ").containsEntry("trustStorePassword", " ab=c ")
                    .containsEntry("clientCertificateKeyStorePassword", " padded ").doesNotContainKey("");
        }
    }

    @Test
    void shouldPreferAnExplicitDriverAndCredentials_overTheClassNameAndConnectionProperties() throws Exception {
        try (var source = new CarlosDataSource()) {
            var explicit = new org.h2.Driver();
            source.setDriverClassName("missing.jdbc.Driver");
            source.setDriver(explicit);
            source.setUrl("jdbc:h2:mem:explicit_driver");
            source.setConnectionProperties("user=old;password=old; ;malformed; MODE = MariaDB ;TRACE_LEVEL_FILE=1");
            source.addConnectionProperty("TRACE_LEVEL_FILE", null);
            source.setUsername("fixture");
            source.setPassword("");
            var factory = (CarlosDriverConnectionFactory) source.createConnectionFactory();
            assertThat(factory.driver()).isSameAs(explicit).isSameAs(source.getDriver());
            assertThat(factory.properties()).containsEntry("user", source.getUsername())
                    .containsEntry("password", source.getPassword()).containsEntry("MODE", "MariaDB")
                    .doesNotContainKeys("malformed", "TRACE_LEVEL_FILE");
            source.setConnectionProperties(null);
            var reset = (CarlosDriverConnectionFactory) source.createConnectionFactory();
            assertThat(reset.properties()).doesNotContainKey("MODE");
            assertThat(factory.properties()).containsEntry("MODE", "MariaDB");
        }
    }

    /** A webapp-local driver without a JDBC service descriptor or static registration. */
    public static final class WebappDriver extends org.h2.Driver {}

    @Test
    void shouldOmitConnectionDetails_whenFormattingTheFactory() {
        var options = new Properties();
        options.setProperty("password", "fixture-password");
        var factory = new CarlosDriverConnectionFactory(new WebappDriver(), "jdbc:h2:mem:private", options);
        assertThat(factory.toString()).contains(WebappDriver.class.getName())
                .doesNotContain("fixture-password", "password", "private");
    }

    @Test
    void shouldInstantiateNamedDriver_whenDriverManagerHasNotRegisteredIt() throws Exception {
        Thread caller = Thread.currentThread();
        ClassLoader original = caller.getContextClassLoader();
        try (var source = new CarlosDataSource()) {
            source.setDriverClassName(WebappDriver.class.getName());
            source.setUrl("jdbc:h2:mem:named_driver");
            for (ClassLoader loader : new ClassLoader[]{original, new ClassLoader(original) {},
                    null, ClassLoader.getPlatformClassLoader()}) {
                caller.setContextClassLoader(loader);
                var factory = (CarlosDriverConnectionFactory) source.createConnectionFactory();
                assertThat(factory.driver()).isInstanceOf(WebappDriver.class);
                try (var connection = factory.createConnection()) {
                    assertThat(connection.isValid(1)).isTrue();
                }
            }
        } finally {
            caller.setContextClassLoader(original);
        }
    }

    @Test
    void shouldFailWithoutFallingBack_whenTheConfiguredClassIsInvalid() throws Exception {
        try (var source = new CarlosDataSource()) {
            assertThatThrownBy(source::createConnectionFactory).isInstanceOf(SQLException.class)
                    .hasMessageContaining("JDBC URL is not configured");
            source.setUrl("jdbc:h2:mem:invalid_driver");
            for (String name : new String[]{"missing.jdbc.Driver", String.class.getName()}) {
                source.setDriverClassName(name);
                assertThatThrownBy(source::createConnectionFactory).isInstanceOf(SQLException.class)
                        .hasMessageContaining("Cannot load the configured JDBC driver");
            }
            source.setUrl("jdbc:other:fixture");
            for (String name : new String[]{WebappDriver.class.getName(), "org.h2.Driver"}) {
                source.setDriverClassName(name);
                assertThatThrownBy(source::createConnectionFactory).isInstanceOf(SQLException.class)
                        .hasMessageContaining("does not accept");
            }
        }
    }

    @Test
    void shouldSelectCompatibilityDriver_forLegacyAndNativeClassNames() throws Exception {
        for (String configured : new String[]{"com.mysql.cj.jdbc.Driver", "com.mysql.jdbc.Driver", "org.mariadb.jdbc.Driver"}) {
            try (CarlosDataSource source = new CarlosDataSource()) {
                source.setDriverClassName(configured);
                assertThat(source.getDriverClassName()).isEqualTo(MariaDbCompatibilityDriver.class.getName());
            }
        }
    }

    @Test
    void shouldPreferExplicitCredentials_overEncodedUrlCredentials() throws Exception {
        Properties credentials = new Properties();
        credentials.setProperty("user", "configured-user");
        credentials.setProperty("password", "configured-password");
        var settings = MariaDbJdbcCompatibility.settings(URL
                + "?user=url-user&password=O%27Brien%26tail&connectTimeout=300", credentials);
        var effective = Configuration.parse(settings.url(), settings.properties());
        assertThat(effective.user()).isEqualTo("configured-user");
        assertThat(effective.password()).isEqualTo("configured-password");
        assertThat(effective.connectTimeout()).isEqualTo(300);
    }

    @Test
    void shouldRetainAnExplicitNativeTimezone_withoutAddingAJvmTimezoneDefault() throws Exception {
        try (var source = new CarlosDataSource()) {
            source.setUrl("jdbc:mariadb://127.0.0.1/fixture?timezone=UTC");
            assertThat(options(source)).containsEntry("timezone", "UTC").doesNotContainKey("connectiontimezone");
        }
    }

    @Test
    void shouldRefuseInvalidNativeSettings_beforeAddingTimezoneDefaults() throws Exception {
        try (var source = new CarlosDataSource()) {
            assertThatThrownBy(() -> source.setUrl("jdbc:mariadb://127.0.0.1/fixture?carlosLegacyMysqlScheme=false"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Invalid database connection configuration").hasNoCause();
        }
    }

    @Test
    void shouldRetainOtherDriversUrls_withoutAddingMariaDbOptions() throws Exception {
        try (var source = new CarlosDataSource()) {
            source.setUrl("jdbc:h2:mem:FAKE-unchanged-driver");
            assertThat(source.getUrl()).isEqualTo("jdbc:h2:mem:FAKE-unchanged-driver");
        }
    }

    private static java.util.Map<String, String> options(CarlosDataSource source) {
        var result = new java.util.HashMap<String, String>();
        for (String option : source.getUrl().substring(source.getUrl().indexOf('?') + 1).split("&")) {
            String[] pair = option.split("=", 2);
            String key = java.net.URLDecoder.decode(pair[0], java.nio.charset.StandardCharsets.UTF_8)
                    .toLowerCase(java.util.Locale.ROOT);
            String value = java.net.URLDecoder.decode(pair[1], java.nio.charset.StandardCharsets.UTF_8);
            assertThat(result.put(key, value)).as("duplicate URL option %s", key).isNull();
        }
        return result;
    }

}
