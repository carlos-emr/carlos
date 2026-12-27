/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.config;

import java.time.Duration;
import java.util.List;

import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.carlos_emr.carlos.commn.model.Provider;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.PostUpdateEventListener;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.cache.support.SimpleCacheManager;
import org.springframework.cache.transaction.TransactionAwareCacheManagerProxy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.transaction.ConfigurableTransactionManager;

/**
 * Application-level cache configuration using Spring Cache abstraction backed by Caffeine.
 *
 * <p>Provides individually tuned caches for high-traffic, read-heavy reference-data DAOs
 * (provider names, active-provider lists, appointment statuses, measurement types, and
 * lookup lists). These data sets change only through admin screens, making them excellent
 * candidates for short-to-medium TTL caching.</p>
 *
 * <p>The {@link CacheManager} returned by {@link #cacheManager()} is wrapped in a
 * {@link TransactionAwareCacheManagerProxy} so that puts and evictions are deferred until
 * the enclosing transaction commits. Without this wrapper a {@code @CacheEvict} inside a
 * transaction that later rolls back would still have evicted, and a {@code @Cacheable}
 * result captured mid-transaction would leak regardless of rollback.</p>
 *
 * <p>HTTP requests use request-local stores for tables also written outside Spring
 * (see {@link DaoCacheSupport#openRequestScope()}). The lifetimes below apply to shared
 * stores. Background authorization entries expire immediately unless the operator
 * explicitly enables single-node caching. Even then they live at most 30 seconds.</p>
 *
 * <p>Each cache is an individually sized {@link CaffeineCache} with its own
 * {@code maximumSize} and {@code expireAfterWrite} — there is no shared spec.</p>
 *
 * @since 2026-04-20
 */
@Configuration
@EnableCaching(proxyTargetClass = true)  // CGLIB proxies: consistent with proxy-target-class=true on <tx:annotation-driven> in applicationContext.xml
public class CacheConfig {

    // Cache-name constants referenced from every @Cacheable / @CacheEvict annotation and
    // from programmatic CacheManager.getCache(...) calls. Keeping these in one place means
    // a typo fails at compile time rather than at first cache access.
    public static final String PROVIDER_NAMES = "providerNames";
    public static final String ACTIVE_PROVIDERS = "activeProviders";
    public static final String ACTIVE_PROVIDER_SUMMARIES = "activeProviderSummaries";
    public static final String APPOINTMENT_STATUSES = "appointmentStatuses";
    public static final String MEASUREMENT_TYPES = "measurementTypes";
    public static final String LOOKUP_LISTS = "lookupLists";
    public static final String APPOINTMENT_TYPES = "appointmentTypes";
    public static final String SCHEDULE_TEMPLATE_CODES = "scheduleTemplateCodes";
    public static final String FACILITIES = "facilities";
    public static final String SEC_USER_ROLES = "secUserRoles";
    public static final String SEC_OBJ_PRIVILEGES = "secObjPrivileges";
    public static final String SEC_ROLES = "secRoles";
    public static final String PROPERTIES = "properties";
    public static final String PROVIDER_PREFERENCES = "providerPreferences";
    public static final String PROVIDERS = "providers";
    public static final String SYSTEM_PREFERENCES = "systemPreferences";
    public static final String MY_GROUPS = "myGroups";
    public static final String CLINIC = "clinic";
    public static final String ENCOUNTER_FORMS = "encounterForms";
    public static final String ISSUES = "issues";
    public static final String BILLING_CSS_STYLES = "billingCssStyles";
    public static final String CTL_BILLING_CONFIG = "ctlBillingConfig";
    public static final String BILLING_SERVICES = "billingServices";
    public static final String DIAGNOSTIC_CODES = "diagnosticCodes";

    private final Duration authorizationTtl;

    /**
     * Allows authorization entries to outlive a background lookup only when the operator
     * confirms that one JVM owns all invalidations. Zero expiry disables shared hits
     * without changing the request-local stores or the cache names used by writers.
     *
     * @param environment Spring deployment properties
     */
    public CacheConfig(Environment environment) {
        boolean singleNode = Boolean.parseBoolean(environment.getProperty("carlos.cache.singleNodeAuthorization"));
        authorizationTtl = singleNode ? Duration.ofSeconds(30) : Duration.ZERO;
    }

    /**
     * Creates and configures the application {@link CacheManager}.
     *
     * <p>The delegate {@link SimpleCacheManager} is initialized with individually tuned
     * Caffeine caches (with stats recording enabled), then wrapped in a
     * {@link TransactionAwareCacheService} (subclass of
     * {@link TransactionAwareCacheManagerProxy}) for transactional rollback safety and
     * intra-transaction read-your-own-writes consistency.</p>
     *
     * <h3>Cache catalogue</h3>
     * <table>
     *   <tr><th>Name</th><th>Max Size</th><th>TTL</th><th>Notes</th></tr>
     *   <tr><td>{@code providerNames}</td><td>500</td><td>15 min</td>
     *       <td>Keyed by {@code 'name:' + providerNo} and {@code 'nameLastFirst:' + providerNo}</td></tr>
     *   <tr><td>{@code activeProviders}</td><td>10</td><td>5 min</td>
     *       <td>Keyed by filter variant; small cardinality</td></tr>
     *   <tr><td>{@code activeProviderSummaries}</td><td>1</td><td>5 min</td>
     *       <td>Single summary DTO list; max=1 is deliberate — the caching method takes no
     *       arguments so Spring uses {@code SimpleKey.EMPTY} as the sole key. Do not raise
     *       the size without also giving the method a keyed signature.</td></tr>
     *   <tr><td>{@code appointmentStatuses}</td><td>64</td><td>30 min</td>
     *       <td>{@code 'all'}, {@code 'active'}, {@code 'status:X'} (normalized to first character)</td></tr>
     *   <tr><td>{@code measurementTypes}</td><td>10</td><td>60 min</td>
     *       <td>{@code 'allByType'}, {@code 'allByName'}, {@code 'allById'}</td></tr>
     *   <tr><td>{@code lookupLists}</td><td>50</td><td>30 min</td>
     *       <td>{@code 'allActive'}, {@code 'name:...'}</td></tr>
     *   <tr><td>{@code appointmentTypes}</td><td>20</td><td>30 min</td>
     *       <td>{@code 'all'}, {@code 'name:...'}</td></tr>
     *   <tr><td>{@code scheduleTemplateCodes}</td><td>50</td><td>30 min</td>
     *       <td>{@code 'all'}, {@code 'templateCodes'}, {@code 'codeChar:...'}</td></tr>
     *   <tr><td>{@code facilities}</td><td>3</td><td>15 min</td>
     *       <td>{@code 'active:true|false|null'}</td></tr>
     *   <tr><td>{@code secUserRoles}</td><td>1000</td><td>0 or 30 sec</td>
     *       <td>Per-provider active role assignments; evicted on role/provider writes and bypassed during CDS fresh-auth checks</td></tr>
     *   <tr><td>{@code secObjPrivileges}</td><td>2000</td><td>0 or 30 sec</td>
     *       <td>RBAC results by role and object or exact name set. Patient directives stay request-local. CDS fresh-auth checks bypass this cache.</td></tr>
     *   <tr><td>{@code secRoles}</td><td>100</td><td>0 or 30 sec</td>
     *       <td>Role catalogue and name lookups</td></tr>
     *   <tr><td>{@code properties}</td><td>5000</td><td>15 min</td>
     *       <td>Unified {@code property} table ({@code UserPropertyDAO} + {@code PropertyDao}) with negative-hit caching</td></tr>
     *   <tr><td>{@code providerPreferences}</td><td>500</td><td>15 min</td>
     *       <td>Per-provider {@code ProviderPreference} entities with deep-copied element collections</td></tr>
     *   <tr><td>{@code providers}</td><td>500</td><td>0 or 30 sec</td>
     *       <td>Per-provider {@code ProviderSummaryDTO} snapshots only</td></tr>
     *   <tr><td>{@code systemPreferences}</td><td>200</td><td>15 min</td>
     *       <td>Clinic-wide {@code SystemPreferences} lookups with negative-hit caching</td></tr>
     *   <tr><td>{@code myGroups}</td><td>100</td><td>15 min</td>
     *       <td>Provider schedule groups ({@code mygroup})</td></tr>
     *   <tr><td>{@code clinic}</td><td>4</td><td>30 min</td>
     *       <td>Single-row clinic profile ({@code clinic})</td></tr>
     *   <tr><td>{@code encounterForms}</td><td>150</td><td>30 min</td>
     *       <td>Encounter form registry ({@code encounterForm})</td></tr>
     *   <tr><td>{@code issues}</td><td>500</td><td>30 min</td>
     *       <td>Case management issue definitions ({@code issue})</td></tr>
     *   <tr><td>{@code billingCssStyles}</td><td>100</td><td>60 min</td>
     *       <td>Ontario billing CSS styles ({@code cssStyles})</td></tr>
     *   <tr><td>{@code ctlBillingConfig}</td><td>300</td><td>30 min</td>
     *       <td>Ontario billing form service/type/premium control tables</td></tr>
     *   <tr><td>{@code billingServices}</td><td>2000</td><td>60 min</td>
     *       <td>Fee schedule and service-code metadata ({@code billingservice})</td></tr>
     *   <tr><td>{@code diagnosticCodes}</td><td>2000</td><td>60 min</td>
     *       <td>Diagnostic code lookups and billing-form diagnostic mappings</td></tr>
     * </table>
     *
     * @return CacheManager transaction-aware cache manager wrapping the Caffeine caches
     */
    @Bean
    public CacheManager cacheManager() {
        SimpleCacheManager delegate = new SimpleCacheManager();
        delegate.setCaches(List.of(
                buildCache(PROVIDER_NAMES, 500, Duration.ofMinutes(15)),
                buildCache(ACTIVE_PROVIDERS, 10, Duration.ofMinutes(5)),
                buildCache(ACTIVE_PROVIDER_SUMMARIES, 1, Duration.ofMinutes(5)),
                buildCache(APPOINTMENT_STATUSES, 64, Duration.ofMinutes(30)),
                buildCache(MEASUREMENT_TYPES, 10, Duration.ofMinutes(60)),
                buildCache(LOOKUP_LISTS, 50, Duration.ofMinutes(30)),
                buildCache(APPOINTMENT_TYPES, 20, Duration.ofMinutes(30)),
                buildCache(SCHEDULE_TEMPLATE_CODES, 50, Duration.ofMinutes(30)),
                buildCache(FACILITIES, 3, Duration.ofMinutes(15)),
                buildCache(SEC_USER_ROLES, 1000, authorizationTtl),
                buildCache(SEC_OBJ_PRIVILEGES, 2000, authorizationTtl),
                buildCache(SEC_ROLES, 100, authorizationTtl),
                buildCache(PROPERTIES, 5000, Duration.ofMinutes(15)),
                buildCache(PROVIDER_PREFERENCES, 500, Duration.ofMinutes(15)),
                buildCache(PROVIDERS, 500, authorizationTtl),
                buildCache(SYSTEM_PREFERENCES, 200, Duration.ofMinutes(15)),
                buildCache(MY_GROUPS, 100, Duration.ofMinutes(15)),
                buildCache(CLINIC, 4, Duration.ofMinutes(30)),
                buildCache(ENCOUNTER_FORMS, 150, Duration.ofMinutes(30)),
                buildCache(ISSUES, 500, Duration.ofMinutes(30)),
                buildCache(BILLING_CSS_STYLES, 100, Duration.ofMinutes(60)),
                buildCache(CTL_BILLING_CONFIG, 300, Duration.ofMinutes(30)),
                buildCache(BILLING_SERVICES, 2000, Duration.ofMinutes(60)),
                buildCache(DIAGNOSTIC_CODES, 2000, Duration.ofMinutes(60))
        ));
        delegate.afterPropertiesSet();
        return new TransactionAwareCacheService(delegate);
    }

    /** Register once the transaction managers and cache infrastructure are initialized. */
    @Bean
    SmartInitializingSingleton cacheTransactionListener(ObjectProvider<ConfigurableTransactionManager> managers) {
        return () -> {
            if (cacheManager() instanceof TransactionAwareCacheService listener) {
                managers.forEach(manager -> manager.addListener(listener));
            }
        };
    }

    /**
     * Hibernate can flush a managed provider without an explicit DAO write.
     * Use the transaction-aware caches so rollback preserves the previous snapshots.
     */
    @Bean
    SmartInitializingSingleton providerCacheInvalidation(
            @Qualifier("entityManagerFactory") ObjectProvider<EntityManagerFactory> factories) {
        return () -> factories.ifAvailable(factory -> {
            CacheManager manager = cacheManager();
            PostUpdateEventListener listener = event -> {
                if (event.getEntity() instanceof Provider) {
                    manager.getCache(PROVIDER_NAMES).clear();
                    manager.getCache(ACTIVE_PROVIDERS).clear();
                    manager.getCache(ACTIVE_PROVIDER_SUMMARIES).clear();
                    manager.getCache(PROVIDERS).clear();
                    manager.getCache(SEC_USER_ROLES).clear();
                }
            };
            factory.unwrap(SessionFactoryImplementor.class).getEventListenerRegistry()
                    .appendListeners(EventType.POST_UPDATE, listener);
        });
    }

    private static CaffeineCache buildCache(String name, long maximumSize, Duration ttl) {
        return new CaffeineCache(name,
                Caffeine.newBuilder()
                        .maximumSize(maximumSize)
                        .expireAfterWrite(ttl)
                        .recordStats()
                        .build());
    }
}
