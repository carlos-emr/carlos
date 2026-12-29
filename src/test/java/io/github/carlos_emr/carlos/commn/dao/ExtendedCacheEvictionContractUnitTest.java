/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.config.CacheConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.core.annotation.AnnotatedElementUtils;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the write-side eviction and copy-on-read contract across all extended single-node
 * cached {@link AbstractDaoImpl} DAOs added in {@link CacheConfig}.
 *
 * <p>Every cached DAO extending {@link AbstractDaoImpl} must override all inherited write
 * overloads with all-entries {@link CacheEvict} covering every cache its table feeds (and
 * {@code beforeInvocation = true} for non-atomic batch methods), and must never use
 * {@link Cacheable} directly on entity-returning methods.</p>
 *
 * @since 2026-12-24
 */
@DisplayName("Extended single-node DAO cache eviction contract")
@Tag("unit")
@Tag("dao")
@Tag("fast")
@Tag("cache")
class ExtendedCacheEvictionContractUnitTest {

    static Stream<Arguments> cachedDaos() {
        return Stream.of(
                Arguments.of(SecObjPrivilegeDaoImpl.class, new String[]{CacheConfig.SEC_OBJ_PRIVILEGES}),
                Arguments.of(SecRoleDaoImpl.class, new String[]{CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES}),
                Arguments.of(UserPropertyDAOImpl.class, new String[]{CacheConfig.PROPERTIES}),
                Arguments.of(PropertyDaoImpl.class, new String[]{CacheConfig.PROPERTIES}),
                Arguments.of(ProviderPreferenceDaoImpl.class, new String[]{CacheConfig.PROVIDER_PREFERENCES}),
                Arguments.of(SystemPreferencesDaoImpl.class, new String[]{CacheConfig.SYSTEM_PREFERENCES}),
                Arguments.of(MyGroupDaoImpl.class, new String[]{CacheConfig.MY_GROUPS}),
                Arguments.of(ClinicDAOImpl.class, new String[]{CacheConfig.CLINIC}),
                Arguments.of(EncounterFormDaoImpl.class, new String[]{CacheConfig.ENCOUNTER_FORMS}),
                Arguments.of(CSSStylesDaoImpl.class, new String[]{CacheConfig.BILLING_CSS_STYLES}),
                Arguments.of(CtlBillingServiceDaoImpl.class, new String[]{CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES}),
                Arguments.of(CtlBillingTypeDaoImpl.class, new String[]{CacheConfig.CTL_BILLING_CONFIG}),
                Arguments.of(CtlBillingServicePremiumDaoImpl.class, new String[]{CacheConfig.CTL_BILLING_CONFIG}),
                Arguments.of(BillingServiceDaoImpl.class, new String[]{CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}),
                Arguments.of(DiagnosticCodeDaoImpl.class, new String[]{CacheConfig.DIAGNOSTIC_CODES}),
                Arguments.of(CtlDiagCodeDaoImpl.class, new String[]{CacheConfig.DIAGNOSTIC_CODES}));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cachedDaos")
    @DisplayName("should evict all required caches from every inherited AbstractDaoImpl write overload")
    void shouldEvictRequiredCaches_fromEveryInheritedWriteOverload(Class<?> daoClass, String[] expectedCaches) {
        Class<?> modelClass = modelClassOf(daoClass);
        List<Method> writes = inheritedWriteMethods();
        assertThat(writes)
                .as("AbstractDaoImpl write methods discovered")
                .hasSizeGreaterThanOrEqualTo(17);

        for (Method inherited : writes) {
            Method override = overrideIn(daoClass, inherited, modelClass);
            assertThat(override)
                    .as("%s must override %s so its eviction runs at the proxied boundary",
                            daoClass.getSimpleName(), describe(inherited))
                    .isNotNull();

            CacheEvict evict = AnnotatedElementUtils.findMergedAnnotation(override, CacheEvict.class);
            assertThat(evict)
                    .as("%s.%s must be annotated @CacheEvict", daoClass.getSimpleName(), describe(inherited))
                    .isNotNull();
            assertThat(evict.cacheNames())
                    .as("%s.%s must evict required caches", daoClass.getSimpleName(), describe(inherited))
                    .contains(expectedCaches);
            assertThat(evict.allEntries())
                    .as("%s.%s must evict all entries", daoClass.getSimpleName(), describe(inherited))
                    .isTrue();
            if (commitsAsItGoes(inherited)) {
                assertThat(evict.beforeInvocation())
                        .as("%s.%s commits sub-batches as it goes, so it must evict before invocation",
                                daoClass.getSimpleName(), describe(inherited))
                        .isTrue();
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cachedDaos")
    @DisplayName("should not use @Cacheable on copy-on-read cached DAOs")
    void shouldNotUseCacheable_forExtendedCachedDaos(Class<?> daoClass, String[] expectedCaches) {
        for (Method method : daoClass.getDeclaredMethods()) {
            assertThat(AnnotatedElementUtils.hasAnnotation(method, Cacheable.class))
                    .as("%s.%s must read caches through CacheManager and return copies, not @Cacheable",
                            daoClass.getSimpleName(), method.getName())
                    .isFalse();
        }
    }

    private static List<Method> inheritedWriteMethods() {
        List<Method> writes = new ArrayList<>();
        for (Method method : AbstractDaoImpl.class.getDeclaredMethods()) {
            if (Modifier.isPublic(method.getModifiers()) && !method.isSynthetic() && isWrite(method.getName())) {
                writes.add(method);
            }
        }
        return writes;
    }

    private static boolean isWrite(String name) {
        return name.equals("persist") || name.equals("merge") || name.equals("remove")
                || name.equals("saveEntity") || name.startsWith("batch");
    }

    private static boolean commitsAsItGoes(Method method) {
        return method.getName().startsWith("batch") && !method.getName().endsWith("Atomically");
    }

    private static Method overrideIn(Class<?> daoClass, Method inherited, Class<?> modelClass) {
        Type[] genericTypes = inherited.getGenericParameterTypes();
        Class<?>[] parameterTypes = new Class<?>[genericTypes.length];
        for (int i = 0; i < genericTypes.length; i++) {
            parameterTypes[i] = erasureFor(genericTypes[i], inherited.getParameterTypes()[i], modelClass);
        }
        try {
            Method override = daoClass.getDeclaredMethod(inherited.getName(), parameterTypes);
            return override.isBridge() ? null : override;
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    private static Class<?> erasureFor(Type genericType, Class<?> rawType, Class<?> modelClass) {
        if (genericType instanceof TypeVariable<?>) {
            return modelClass;
        }
        return rawType;
    }

    private static Class<?> modelClassOf(Class<?> daoClass) {
        Type superclass = daoClass.getGenericSuperclass();
        assertThat(superclass)
                .as("%s must extend AbstractDaoImpl<Model>", daoClass.getSimpleName())
                .isInstanceOf(ParameterizedType.class);
        ParameterizedType parameterized = (ParameterizedType) superclass;
        assertThat(parameterized.getRawType()).isEqualTo(AbstractDaoImpl.class);
        return (Class<?>) parameterized.getActualTypeArguments()[0];
    }

    private static String describe(Method method) {
        StringBuilder sb = new StringBuilder(method.getName()).append('(');
        Class<?>[] types = method.getParameterTypes();
        for (int i = 0; i < types.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(types[i].getSimpleName());
        }
        return sb.append(')').toString();
    }
}
