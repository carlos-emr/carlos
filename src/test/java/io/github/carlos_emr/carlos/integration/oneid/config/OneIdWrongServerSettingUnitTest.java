/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.config;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuthorizationDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartLaunchContextDao;
import io.github.carlos_emr.carlos.integration.smart.service.SmartDirectOneIdVerifier;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.PropertyValue;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanDefinitionHolder;
import org.springframework.beans.factory.config.ConstructorArgumentValues.ValueHolder;
import org.springframework.beans.factory.config.RuntimeBeanReference;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.annotation.AnnotationConfigUtils;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.filter.DelegatingFilterProxy;

import java.lang.reflect.Executable;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * A mistake in a ONE ID server setting takes ONE ID away, not CARLOS. The shipped bean files are
 * loaded, and the two web filters of the server that reach ONE ID are started the way Tomcat starts
 * them. DAOs and beans from other files are mocks. FAKE values only.
 */
@Tag("unit")
@Tag("oneid")
@DisplayName("Starting CARLOS with a wrong ONE ID server setting")
class OneIdWrongServerSettingUnitTest {

    private static final String INTEGRATION = "io.github.carlos_emr.carlos.integration";
    private static final String CLINIC = "fake-clinic";

    private final Map<String, String> before = new HashMap<>();

    @BeforeEach
    void useAWorkingOntarioInstall() {
        set("billregion", "ON");
        set(OneIdDeploymentTrustRoots.PROP_DEPLOYMENT_ID, CLINIC);
        set(EncryptionUtils.SECRET_KEY_ENV_VAR, "FAKE-synthetic-master-key-material");
        set(OneIdDeploymentTrustRoots.PROP_ALLOWED_OIDC_ORIGINS, "");
        set(OneIdDeploymentTrustRoots.PROP_ALLOWED_GATEWAY_ORIGINS, "");
        set(OneIdDeploymentTrustRoots.PROP_KEYSTORE_DIR, System.getProperty("java.io.tmpdir"));
        set(OneIdDeploymentTrustRoots.PROP_KEYRING_DIR, "");
        set(OneIdDeploymentTrustRoots.PROP_KEYRING_FILE, "");
    }

    @AfterEach
    void putTheSettingsBack() {
        before.forEach((name, value) -> {
            if (value == null) {
                CarlosProperties.getInstance().remove(name);
            } else {
                CarlosProperties.getInstance().setProperty(name, value);
            }
        });
    }

    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource({
            "oneid.trust.allowedOrigins, login.fake.example.invalid",
            "oneid.gateway.allowedOrigins, http://gateway.fake.example.invalid",
            "oneid.keyring.file, missing-fake-oneid.keys"})
    @DisplayName("should start in Ontario, name the setting in the log and leave ONE ID unavailable")
    void shouldStartWithoutOneId_whenASettingIsWrong(String setting, String value) {
        set(setting, value);
        try (LogCapture logs = LogCapture.forLogger(INTEGRATION); GenericWebApplicationContext carlos = shipped()) {
            start(carlos);

            assertThat(logs.events().stream().filter(event -> event.getLevel() == Level.ERROR)
                    .map(event -> event.getMessage().getFormattedMessage()))
                    .isNotEmpty().allSatisfy(message -> assertThat(message).contains(setting).doesNotContain(value));
            // Neither the default addresses nor the derived key stand in for the wrong setting.
            for (String bean : List.of("oneIdProfileRuntimeLoader", "oneAccessGatewayClient", "oneIdCleanupScheduler",
                    "eReferralRetryScheduler")) {
                assertThatThrownBy(() -> carlos.getBean(bean)).as(bean).isInstanceOf(BeanCreationException.class);
            }
            assertThat(carlos.getBean(SmartDirectOneIdVerifier.class).verify(7L).refusalReason())
                    .isEqualTo("ONEID_ENFORCEMENT_UNAVAILABLE");
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"oneid.trust.allowedOrigins", "oneid.gateway.allowedOrigins", "oneid.keyring.file"})
    @DisplayName("should start outside Ontario without reading the setting")
    void shouldStartWithoutALookAtOneId_whenTheClinicIsOutsideOntario(String setting) {
        set("billregion", "BC");
        set(setting, "fake-wrong-value");
        try (LogCapture logs = LogCapture.forLogger(INTEGRATION); GenericWebApplicationContext carlos = shipped()) {
            start(carlos);

            assertThat(logs.events()).isEmpty();
            assertThat(carlos.getBeanFactory().containsSingleton("oneIdDeploymentTrustRoots")).isFalse();
            assertThat(carlos.getBeanFactory().containsSingleton("oneIdCleanupScheduler")).isFalse();
        }
    }

    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource({
            "oneid.trust.allowedOrigins, login.fake.example.invalid",
            "oneid.keyring.file, missing-fake-oneid.keys"})
    @DisplayName("should still end the ONE ID connections of a login whose password changes")
    void shouldRevokeTheGrantsOfALogin_whenASettingIsWrong(String setting, String value) {
        set(setting, value);
        try (GenericWebApplicationContext carlos = shipped()) {
            start(carlos);

            carlos.getBean(OneIdLifecycleInvalidationService.class)
                    .onAccountGrantsRevoked(990001, "PASSWORD_CHANGED", null, "999998", "192.0.2.7", null);

            verify(carlos.getBean(OneIdBrowserGrantDao.class)).revokeByDeploymentAndSecurityNo(
                    eq(OneIdExactBytes.toUtf8Bytes(CLINIC)), eq(990001), any());
            verify(carlos.getBean(SmartLaunchContextDao.class)).invalidateBySecurityNo(eq(990001), any());
            verify(carlos.getBean(SmartAuthorizationDao.class)).revokeBySecurityNo(eq(990001), eq("PASSWORD_CHANGED"), any());
        }
    }

    @Test
    @DisplayName("should run the clean-up and the referral retries when the settings are right")
    void shouldRunTheSchedulers_whenTheSettingsAreRight() throws InterruptedException {
        try (LogCapture logs = LogCapture.forLogger(INTEGRATION)) {
            GenericWebApplicationContext carlos = shipped();
            try (carlos) {
                start(carlos);

                assertThat(logs.events()).noneMatch(event -> event.getLevel().isMoreSpecificThan(Level.WARN));
                assertThat(carlos.getBeanFactory().containsSingleton("oneIdCleanupScheduler")).isTrue();
                assertThat(carlos.getBeanFactory().containsSingleton("eReferralRetryScheduler")).isTrue();
                assertThat(threads("carlos-oneid-cleanup")).isEqualTo(1);
                assertThat(carlos.getBean(SmartDirectOneIdVerifier.class).verify(7L).refusalReason())
                        .isNotEqualTo("ONEID_ENFORCEMENT_UNAVAILABLE");
            }
        }
        assertThatThreadsEnd("carlos-oneid-cleanup");
    }

    private static void start(GenericWebApplicationContext carlos) {
        assertThatCode(carlos::refresh).as("application context").doesNotThrowAnyException();
        carlos.getServletContext().setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, carlos);
        for (String filter : List.of("fhirSmartProtocol", "fhirSmartAuthorize")) {
            assertThatCode(() -> new DelegatingFilterProxy().init(
                    new MockFilterConfig(carlos.getServletContext(), filter))).as(filter).doesNotThrowAnyException();
        }
    }

    private static GenericWebApplicationContext shipped() {
        GenericWebApplicationContext carlos = new GenericWebApplicationContext(new MockServletContext());
        // SMART uses @Autowired to obtain the lazy ONE ID verifier dependency.
        AnnotationConfigUtils.registerAnnotationConfigProcessors(carlos);
        XmlBeanDefinitionReader reader = new XmlBeanDefinitionReader(carlos);
        reader.loadBeanDefinitions("classpath:applicationContextOneId.xml", "classpath:applicationContextSmart.xml",
                "classpath:applicationContextEReferral.xml");
        for (String name : carlos.getBeanDefinitionNames()) {
            BeanDefinition bean = carlos.getBeanDefinition(name);
            String type = bean.getBeanClassName();
            if (type != null && type.startsWith(INTEGRATION + ".") && type.contains(".dao.")) {
                // SMART and eReferral declare their DAOs in the same files as their services.
                carlos.getBeanFactory().registerSingleton(name, mock(typeOf(bean)));
            } else {
                mockReferencesToOtherFiles(carlos, bean);
            }
        }
        return carlos;
    }

    /** A bean defined outside these three files becomes a mock of the type its place asks for. */
    private static void mockReferencesToOtherFiles(GenericWebApplicationContext carlos, BeanDefinition bean) {
        if (bean.getBeanClassName() == null || bean.getFactoryMethodName() != null) {
            return;
        }
        List<ValueHolder> arguments = bean.getConstructorArgumentValues().getGenericArgumentValues();
        for (int i = 0; i < arguments.size(); i++) {
            int place = i;
            mockIfElsewhere(carlos, arguments.get(i).getValue(), () -> Stream.of(typeOf(bean).getConstructors())
                    .filter(constructor -> constructor.getParameterCount() == arguments.size())
                    .map(Executable::getParameterTypes).map(types -> types[place]).findFirst().orElseThrow());
        }
        for (PropertyValue property : bean.getPropertyValues()) {
            mockIfElsewhere(carlos, property.getValue(), () -> BeanUtils
                    .getPropertyDescriptor(typeOf(bean), property.getName()).getPropertyType());
        }
    }

    private static void mockIfElsewhere(GenericWebApplicationContext carlos, Object value, Supplier<Class<?>> type) {
        if (value instanceof BeanDefinitionHolder inner) {
            mockReferencesToOtherFiles(carlos, inner.getBeanDefinition());
        } else if (value instanceof RuntimeBeanReference other && !carlos.containsBeanDefinition(other.getBeanName())) {
            registerMock(carlos, other.getBeanName(), type.get());
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void registerMock(GenericWebApplicationContext carlos, String name, Class<?> type) {
        Supplier<?> supplier = () -> mock(type);
        carlos.registerBean(name, (Class) type, supplier, definition -> definition.setLazyInit(true));
    }

    private static Class<?> typeOf(BeanDefinition bean) {
        try {
            return Class.forName(bean.getBeanClassName());
        } catch (ClassNotFoundException missing) {
            throw new IllegalStateException(missing);
        }
    }

    /** The server only interrupts its threads when it closes; each ends a moment later. */
    private static void assertThatThreadsEnd(String name) throws InterruptedException {
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (name.equals(thread.getName())) {
                thread.join(Duration.ofSeconds(10));
            }
        }
        assertThat(threads(name)).isZero();
    }

    private static long threads(String name) {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(thread -> thread.isAlive() && name.equals(thread.getName())).count();
    }

    private void set(String name, String value) {
        before.putIfAbsent(name, CarlosProperties.getInstance().getProperty(name));
        CarlosProperties.getInstance().setProperty(name, value);
    }
}
