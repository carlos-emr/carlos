/*
 * Copyright (C) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.config;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.demographic.cds.cli.CdsProcessPersistence;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.support.GenericApplicationContext;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Resolve the actual production Spring definitions without opening a database connection. */
@Tag("unit")
@ResourceLock("SYSTEM_PROPERTIES")
class JdbcDefaultsWiringUnitTest {
    @TempDir Path temporary;
    private static final String KEY = "db_default_use_information_schema";

    @Test
    void ordinaryWarRetainsDriverDefaults() throws Exception {
        assertThat(resolve(null, null, Map.of())).doesNotContain("useInformationSchema=");
    }

    @Test
    void debianDefaultAppliesToExistingOperatorFilesWithoutTheNewKey() throws Exception {
        assertThat(resolve(debianDefaults(), null, Map.of()))
                .contains("useInformationSchema=false");
    }

    @Test
    void operatorOverrideWins() throws Exception {
        assertThat(resolve(debianDefaults(), null, Map.of(KEY, "true")))
                .contains("useInformationSchema=true");
    }

    @Test
    void explicitEmptyOperatorValueDisablesTheDistributionDefault() throws Exception {
        assertThat(resolve(debianDefaults(), null, Map.of(KEY, ""))).doesNotContain("useInformationSchema=");
    }

    @Test
    void classpathCarlosPropertiesAlsoOutranksDistributionDefaults() throws Exception {
        assertThat(resolve(debianDefaults(), "\n" + KEY + "=true\n", Map.of()))
                .contains("useInformationSchema=true");
    }

    @Test
    void operatorValueOutranksClasspathOverride() throws Exception {
        assertThat(resolve(debianDefaults(), "\n" + KEY + "=true\n", Map.of(KEY, "")))
                .doesNotContain("useInformationSchema=");
    }

    @Test
    void jvmPropertyCannotSilentlyOverrideTheDocumentedPropertySources() throws Exception {
        String previous = System.getProperty(KEY);
        try {
            System.setProperty(KEY, "true");
            assertThat(resolve(debianDefaults(), null, Map.of())).contains("useInformationSchema=false");
        } finally {
            if (previous == null) System.clearProperty(KEY); else System.setProperty(KEY, previous);
        }
    }

    @Test
    void existingExplicitUrlOptionOutranksThePackageDefault() throws Exception {
        assertThat(resolve(debianDefaults(), null, Map.of("db_uri", "jdbc:mysql://127.0.0.1/",
                "db_name", "fixture?useInformationSchema=true")))
                .contains("useInformationSchema=true").doesNotContain("useInformationSchema=false");
    }

    @Test
    void invalidOperatorDefaultFailsBeanCreationInsteadOfBeingIgnored() {
        assertThatThrownBy(() -> resolve(debianDefaults(), null, Map.of(KEY, "invalid-boolean")))
                .isInstanceOf(org.springframework.beans.BeansException.class);
    }

    @Test
    void shouldUseDedicatedPoolAndStrictSessionSettings_whenBuildingTheCdsCli() throws Exception {
        var properties = new java.util.Properties();
        properties.setProperty("db_driver", "org.mariadb.jdbc.Driver");
        properties.setProperty("db_uri", "jdbc:mariadb://localhost/");
        properties.setProperty("db_name", "fixture");
        properties.setProperty("db_username", "fixture");
        properties.setProperty("db_password", "fixture");
        properties.setProperty("db_max_active", "32");
        properties.setProperty("db_max_wait", "20000");
        try (var cli = CdsProcessPersistence.dataSource(properties)) {
            assertThat(cli.isPoolInitialized()).isFalse();
            assertThat(cli.getMaxTotal()).isEqualTo(4);
            assertThat(cli.getMinIdle()).isZero();
            assertThat(cli.getMaxWaitDuration()).isEqualTo(java.time.Duration.ofSeconds(30));
            assertThat(cli.getValidationQueryTimeoutDuration()).isEqualTo(java.time.Duration.ofSeconds(10));
            assertThat(cli.isTestOnBorrow()).isTrue();
            assertThat(cli.isBoundedCdsConnections()).isTrue();
            assertThat(cli.getConnectionInitSqls()).singleElement().asString().contains("STRICT_ALL_TABLES");
        }
    }

    @Test
    void shouldUseFiniteLimits_whenPoolSettingsAreAbsent() throws Exception {
        var defaults = resolveConfig(null, null, Map.of());
        assertThat(defaults.maxTotal()).isEqualTo(32);
        assertThat(defaults.waitMillis()).isEqualTo(20_000L);
        assertThat(defaults.validate()).isFalse();
        assertThat(defaults.trace()).isFalse();
        assertThat(defaults.reports()).isEqualTo(4);
        assertThat(defaults.waitingReports()).isEqualTo(20);
        var optedIn = resolveConfig(null, null, Map.of(
                "db_test_on_borrow", "true", "db_capture_acquisition_traces", "true"));
        assertThat(optedIn.validate()).isTrue();
        assertThat(optedIn.trace()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"-1,0,32,20000", "0,-1,32,20000", "1,1,1,250", "12,249,12,250",
            "3,250,3,250", "45,90000,45,90000"})
    void shouldNormalizeOnlyUnsupportedOperatorLimits(int active, long wait, int maximum, long millis)
            throws Exception {
        var config = resolveConfig(debianDefaults(), null,
                Map.of("db_max_active", Integer.toString(active), "db_max_wait", Long.toString(wait)));
        assertThat(config.maxTotal()).isEqualTo(maximum);
        assertThat(config.waitMillis()).isEqualTo(millis);
    }

    @ParameterizedTest
    @CsvSource({"0,-1,4,20", "65,101,4,20", "1,0,1,0", "64,100,64,100"})
    void shouldStartWithTheDefaultReportLimits_whenAnOperatorLimitIsOutOfRange(int active, int waiting, int reports,
            int waitingReports) throws Exception {
        var config = resolveConfig(debianDefaults(), null, Map.of("db_report_max_active", Integer.toString(active),
                "db_report_max_waiting", Integer.toString(waiting)));
        assertThat(config.reports()).isEqualTo(reports);
        assertThat(config.waitingReports()).isEqualTo(waitingReports);
    }

    private byte[] debianDefaults() throws Exception {
        return Files.readAllBytes(Path.of("debian/assets/jdbc-defaults.properties"));
    }

    private String resolve(byte[] defaults, String classpathOverride, Map<String, String> operator) throws Exception {
        return resolveConfig(defaults, classpathOverride, operator).url();
    }

    private record PoolConfig(String url, int maxTotal, long waitMillis, boolean validate, boolean trace,
                              int reports, int waitingReports) {}

    private PoolConfig resolveConfig(byte[] defaults, String classpathOverride, Map<String, String> operator)
            throws Exception {
        ClassLoader parent = getClass().getClassLoader();
        Path defaultsPath = temporary.resolve("jdbc-defaults.properties");
        if (defaults != null) Files.write(defaultsPath, defaults);
        Path propertiesPath = temporary.resolve("carlos.properties");
        if (classpathOverride != null) {
            try (InputStream original = parent.getResourceAsStream("carlos.properties")) {
                assertThat(original).isNotNull();
                Files.writeString(propertiesPath, new String(original.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8) + classpathOverride);
            }
        }
        ClassLoader resources = new ClassLoader(parent) {
            @Override public URL getResource(String name) {
                try {
                    if (defaults != null && name.equals("jdbc-defaults.properties")) return defaultsPath.toUri().toURL();
                    if (classpathOverride != null && name.equals("carlos.properties")) return propertiesPath.toUri().toURL();
                } catch (java.net.MalformedURLException impossible) { throw new IllegalStateException(impossible); }
                return super.getResource(name);
            }
        };
        CarlosProperties privateProperties = mock(CarlosProperties.class);
        when(privateProperties.get(any())).thenAnswer(call -> operator.get(call.getArgument(0)));
        try (MockedStatic<CarlosProperties> singleton = mockStatic(CarlosProperties.class);
             GenericApplicationContext context = new GenericApplicationContext()) {
            singleton.when(CarlosProperties::getInstance).thenReturn(privateProperties);
            context.setClassLoader(resources);
            XmlBeanDefinitionReader reader = new XmlBeanDefinitionReader(context);
            reader.registerBeanDefinitions(onlyBean("/applicationContext.xml", "propertyConfigurer"), null);
            reader.registerBeanDefinitions(onlyBean("/spring_jpa.xml", "dataSource"), null);
            context.refresh();
            CarlosDataSource source = context.getBean("dataSource", CarlosDataSource.class);
            assertThat(source.getNumActive()).isZero();
            return new PoolConfig(source.getUrl(), source.getMaxTotal(), source.getMaxWaitMillis(),
                    source.isTestOnBorrow(), source.isCaptureAcquisitionTraces(),
                    source.getReportMaxActive(), source.getReportMaxWaiting());
        }
    }

    private Document onlyBean(String resource, String id) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newDefaultInstance();
        factory.setNamespaceAware(true);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        Document document;
        try (InputStream input = getClass().getResourceAsStream(resource)) {
            assertThat(input).isNotNull();document = factory.newDocumentBuilder().parse(input);
        }
        Element root = document.getDocumentElement();
        for (Node child = root.getFirstChild(); child != null;) {
            Node next = child.getNextSibling();
            if (!(child instanceof Element element) || !id.equals(element.getAttribute("id"))) root.removeChild(child);
            child = next;
        }
        return document;
    }
}
