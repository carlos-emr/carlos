/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.commn.dao.utils.EntityDataGenerator;
import io.github.carlos_emr.carlos.config.CacheConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.cache.interceptor.SimpleKey;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Integration tests for {@link UserPropertyDAO} covering property lookups
 * by provider number and name, demographic properties, and map-based retrieval.
 *
 * <p>Migrated from legacy {@code UserPropertyDAOTest} (JUnit 4 / DaoTestFixtures).</p>
 *
 * @since 2026-03-07
 * @see UserPropertyDAO
 */
@DisplayName("UserPropertyDAO Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("userProperty")
@Transactional
public class UserPropertyDAOIntegrationTest extends CarlosTestBase {

    private static final AtomicInteger UNIQUE_SEQUENCE = new AtomicInteger();

    @Autowired
    private UserPropertyDAO userPropertyDAO;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private UserProperty createProperty(String providerNo, String name, String value) throws Exception {
        UserProperty prop = new UserProperty();
        EntityDataGenerator.generateTestDataForModelClass(prop);
        prop.setProviderNo(providerNo);
        prop.setName(name);
        prop.setValue(value);
        userPropertyDAO.persist(prop);
        return prop;
    }

    private String uniqueProviderNo() {
        return String.format("U%05d", UNIQUE_SEQUENCE.incrementAndGet());
    }

    private String uniqueName(String prefix) {
        return prefix + "-" + UNIQUE_SEQUENCE.incrementAndGet();
    }

    @Test
    void shouldTreatNullResultsAsAbsent_whenLookingUpAContactProperty() {
        UserPropertyDAOImpl dao = new UserPropertyDAOImpl();
        dao.entityManager = mock(EntityManager.class);
        Query query = mock(Query.class);
        when(dao.entityManager.createQuery(anyString())).thenReturn(query);
        when(query.getResultList()).thenReturn(null);
        assertThat(dao.getProp("999998", "rxPhone")).isNull();
    }

    @Test
    void shouldReturnTheFirstMatchingRow_whenLegacySingleLineSettingsAreDuplicated() throws Exception {
        String provider = uniqueProviderNo();
        createProperty(provider, UserProperty.CPP_SINGLE_LINE, "yes");
        createProperty(provider, UserProperty.CPP_SINGLE_LINE, "no");
        userPropertyDAO.flush();
        List<UserProperty> rows = new ArrayList<>();
        UserProperty selected = observeQueryRows(rows).getProp(provider, UserProperty.CPP_SINGLE_LINE);
        assertThat(rows).extracting(UserProperty::getValue).containsExactlyInAnyOrder("yes", "no");
        assertThat(selected.getId()).isEqualTo(rows.getFirst().getId());
    }

    @Test
    void shouldKeepTheLastValueInTheProviderScan_whenLegacyDisplaySettingsAreDuplicated() throws Exception {
        String provider = uniqueProviderNo();
        createProperty(provider, UserProperty.CPP_SINGLE_LINE, "yes");
        createProperty(provider, UserProperty.CPP_SINGLE_LINE, "no");
        userPropertyDAO.flush();
        List<UserProperty> rows = new ArrayList<>();
        Map<String, String> properties = observeQueryRows(rows).getProviderPropertiesAsMap(provider);
        assertThat(rows).extracting(UserProperty::getValue).containsExactlyInAnyOrder("yes", "no");
        assertThat(properties).containsOnly(entry(UserProperty.CPP_SINGLE_LINE, rows.getLast().getValue()));
    }

    // Record the list returned to the DAO. Repeating an unordered query could produce a different order.
    private UserPropertyDAO observeQueryRows(List<UserProperty> rows) {
        UserPropertyDAOImpl dao = new UserPropertyDAOImpl();
        dao.entityManager = mock(EntityManager.class);
        when(dao.entityManager.createQuery(anyString())).thenAnswer(call -> {
            Query query = entityManager.createQuery(call.getArgument(0, String.class));
            return mock(Query.class, invocation -> {
                Object result = delegatesTo(query).answer(invocation);
                if ("getResultList".equals(invocation.getMethod().getName())) {
                    ((List<?>) result).forEach(row -> rows.add(UserProperty.class.cast(row)));
                }
                return result == query ? invocation.getMock() : result;
            });
        });
        return dao;
    }

    @Nested
    @DisplayName("getProp(providerNo, name)")
    class GetPropByProviderAndName {

        @Test
        @Tag("read")
        @DisplayName("should return property matching provider number and name")
        void shouldReturnProperty_whenProviderNoAndNameMatch() throws Exception {
            String matchingProviderNo = uniqueProviderNo();
            String otherProviderNo = uniqueProviderNo();
            String matchingName = uniqueName("alpha");
            UserProperty prop1 = createProperty(matchingProviderNo, matchingName, "val1");
            createProperty(otherProviderNo, uniqueName("bravo"), "val2");
            userPropertyDAO.flush();

            UserProperty result = userPropertyDAO.getProp(matchingProviderNo, matchingName);

            assertThat(result).isNotNull();
            assertThat(result.getId()).isEqualTo(prop1.getId());
        }

        @Test
        @Tag("read")
        @DisplayName("should return the oldest row when the provider has duplicate rows for the name")
        void shouldReturnOldestRow_whenNameIsDuplicated() throws Exception {
            String providerNo = uniqueProviderNo();
            String name = uniqueName("dup");
            UserProperty oldest = createProperty(providerNo, name, "first");
            createProperty(providerNo, name, "second");
            userPropertyDAO.flush();

            assertThat(userPropertyDAO.getProp(providerNo, name).getId()).isEqualTo(oldest.getId());
        }

        @Test
        @Tag("update")
        @DisplayName("should save into the duplicate row that getProviderPropertiesByNames reads")
        void shouldUpdateOldestDuplicate_whenSavingByProviderAndName() throws Exception {
            String providerNo = uniqueProviderNo();
            String name = uniqueName("dupSave");
            createProperty(providerNo, name, null);
            createProperty(providerNo, name, "true");
            userPropertyDAO.flush();

            userPropertyDAO.saveProp(providerNo, name, "false");
            userPropertyDAO.flush();

            assertThat(userPropertyDAO.getProviderPropertiesByNames(providerNo, List.of(name)))
                    .containsExactly(entry(name, "false"));
        }

        @Test
        @Tag("read")
        @DisplayName("should return null when no property matches provider and name")
        void shouldReturnNull_whenNoPropertyMatchesProviderAndName() throws Exception {
            createProperty(uniqueProviderNo(), uniqueName("alpha"), "val1");
            userPropertyDAO.flush();

            UserProperty result = userPropertyDAO.getProp(uniqueProviderNo(), uniqueName("missing"));
            assertThat(result).isNull();
        }

        @Test
        @Tag("read")
        @DisplayName("should bypass stale cache entry when reading uncached or saving by provider and name")
        void shouldBypassStaleCache_whenReadingOrSavingProviderProperty() {
            String providerNo = uniqueProviderNo();
            String name = uniqueName("cachedProp");
            ConcurrentMapCacheManager cacheManager = new ConcurrentMapCacheManager(CacheConfig.PROPERTIES);
            UserProperty stale = new UserProperty();
            stale.setId(1);
            stale.setProviderNo(providerNo);
            stale.setName(name);
            stale.setValue("stale");
            cacheManager.getCache(CacheConfig.PROPERTIES).put(new SimpleKey("up:pn:", providerNo, name), stale);

            UserProperty fresh = new UserProperty();
            fresh.setId(2);
            fresh.setProviderNo(providerNo);
            fresh.setName(name);
            fresh.setValue("fresh");

            UserPropertyDAOImpl dao = new UserPropertyDAOImpl();
            dao.setCacheManager(cacheManager);
            dao.entityManager = mock(EntityManager.class);
            Query query = mock(Query.class);
            when(dao.entityManager.createQuery(anyString())).thenReturn(query);
            when(query.getResultList()).thenReturn(List.of(fresh));

            assertThat(dao.getPropUncached(providerNo, name).getValue()).isEqualTo("fresh");
            dao.saveProp(providerNo, name, "updated");

            assertThat(fresh.getValue()).isEqualTo("updated");
            verify(dao.entityManager).merge(fresh);
        }
    }

    @Nested
    @DisplayName("getProp(name)")
    class GetPropByName {

        @Test
        @Tag("read")
        @DisplayName("should return property matching name")
        void shouldReturnProperty_whenNameMatches() throws Exception {
            String matchingName = uniqueName("alpha");
            UserProperty prop1 = createProperty(uniqueProviderNo(), matchingName, "val1");
            createProperty(uniqueProviderNo(), uniqueName("bravo"), "val2");
            userPropertyDAO.flush();

            UserProperty result = userPropertyDAO.getProp(matchingName);

            assertThat(result).isNotNull();
            assertThat(result.getId()).isEqualTo(prop1.getId());
        }
    }

    @Nested
    @DisplayName("getDemographicProperties")
    class GetDemographicProperties {

        @Test
        @Tag("query")
        @DisplayName("should return all properties for a given provider number")
        void shouldReturnAllProperties_forGivenProviderNo() throws Exception {
            String matchingProviderNo = uniqueProviderNo();
            String otherProviderNo = uniqueProviderNo();
            UserProperty prop1 = createProperty(matchingProviderNo, uniqueName("name1"), "val1");
            createProperty(otherProviderNo, uniqueName("name2"), "val2");
            UserProperty prop3 = createProperty(matchingProviderNo, uniqueName("name3"), "val3");
            userPropertyDAO.flush();

            List<UserProperty> result = userPropertyDAO.getDemographicProperties(matchingProviderNo);

            assertThat(result).hasSize(2);
            assertThat(result).extracting(UserProperty::getId)
                    .containsExactlyInAnyOrder(prop1.getId(), prop3.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty list when no properties exist for provider")
        void shouldReturnEmptyList_whenNoPropertiesExistForProvider() throws Exception {
            createProperty(uniqueProviderNo(), uniqueName("name1"), "val1");
            userPropertyDAO.flush();

            List<UserProperty> result = userPropertyDAO.getDemographicProperties(uniqueProviderNo());
            assertThat(result).isEmpty();
        }
    }

    @Nested
    @DisplayName("getProviderPropertiesAsMap")
    class GetProviderPropertiesAsMap {

        @Test
        @Tag("query")
        @DisplayName("should return properties as name-value map for provider")
        void shouldReturnPropertiesAsMap_forGivenProviderNo() throws Exception {
            String matchingProviderNo = uniqueProviderNo();
            String otherProviderNo = uniqueProviderNo();
            String firstName = uniqueName("alpha");
            String secondName = uniqueName("bravo");
            createProperty(matchingProviderNo, firstName, "Value1");
            createProperty(matchingProviderNo, secondName, "Value2");
            createProperty(otherProviderNo, uniqueName("charlie"), "Value3");
            userPropertyDAO.flush();

            Map<String, String> result = userPropertyDAO.getProviderPropertiesAsMap(matchingProviderNo);

            assertThat(result).hasSize(2);
            assertThat(result).containsEntry(firstName, "Value1");
            assertThat(result).containsEntry(secondName, "Value2");
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty map when no properties exist for provider")
        void shouldReturnEmptyMap_whenNoPropertiesExistForProvider() throws Exception {
            createProperty(uniqueProviderNo(), uniqueName("alpha"), "Value1");
            userPropertyDAO.flush();

            Map<String, String> result = userPropertyDAO.getProviderPropertiesAsMap(uniqueProviderNo());
            assertThat(result).isEmpty();
        }
    }

    @Nested
    @DisplayName("getProviderPropertiesByNames")
    class GetProviderPropertiesByNames {

        @Test
        @Tag("query")
        @DisplayName("should return only the named properties of the given provider")
        void shouldReturnOnlyNamedProperties_forGivenProvider() throws Exception {
            String providerNo = uniqueProviderNo();
            String wanted = uniqueName("wanted");
            String alsoWanted = uniqueName("alsoWanted");
            String unwanted = uniqueName("unwanted");
            createProperty(providerNo, wanted, "true");
            createProperty(providerNo, alsoWanted, "false");
            createProperty(providerNo, unwanted, "x");
            createProperty(uniqueProviderNo(), wanted, "otherProvider");
            userPropertyDAO.flush();

            Map<String, String> result = userPropertyDAO.getProviderPropertiesByNames(providerNo,
                    List.of(wanted, alsoWanted, uniqueName("absent")));

            assertThat(result).containsOnly(entry(wanted, "true"), entry(alsoWanted, "false"));
        }

        @Test
        @Tag("query")
        @DisplayName("should resolve a duplicated name to its oldest row")
        void shouldResolveDuplicatedName_toOldestRow() throws Exception {
            String providerNo = uniqueProviderNo();
            String name = uniqueName("dup");
            createProperty(providerNo, name, "first");
            createProperty(providerNo, name, "second");
            userPropertyDAO.flush();

            assertThat(userPropertyDAO.getProviderPropertiesByNames(providerNo, List.of(name)))
                    .containsExactly(entry(name, "first"));
        }

        @Test
        @Tag("query")
        @DisplayName("should keep an oldest duplicate whose value is NULL")
        void shouldKeepOldestDuplicate_whenItsValueIsNull() throws Exception {
            String providerNo = uniqueProviderNo();
            String name = uniqueName("dupNull");
            createProperty(providerNo, name, null);
            createProperty(providerNo, name, "true");
            userPropertyDAO.flush();

            Map<String, String> result = userPropertyDAO.getProviderPropertiesByNames(providerNo, List.of(name));

            assertThat(result).containsOnlyKeys(name);
            assertThat(result.get(name)).isNull();
        }

        @Test
        @Tag("query")
        @DisplayName("should return an empty map for no names or no provider without querying")
        void shouldReturnEmptyMap_forNoNamesOrNoProvider() {
            assertThat(userPropertyDAO.getProviderPropertiesByNames(uniqueProviderNo(), List.of())).isEmpty();
            assertThat(userPropertyDAO.getProviderPropertiesByNames(uniqueProviderNo(), null)).isEmpty();
            assertThat(userPropertyDAO.getProviderPropertiesByNames(null, List.of("x"))).isEmpty();
        }
    }

    @Test
    void shouldShowAndSelectTheLowestId_whenContactPropertiesAreDuplicated() throws Exception {
        String provider = uniqueProviderNo();
        UserProperty unrelated = createProperty(provider, "RXPHONE", "other setting");
        userPropertyDAO.flush();
        assertThat(userPropertyDAO.getProp(provider, "rxPhone")).isNull();
        UserProperty first = createProperty(provider, "rxPhone", "legacy desk");
        UserProperty second = createProperty(provider, "rxPhone", "6045550123");
        userPropertyDAO.flush();
        assertThat(userPropertyDAO.getProp(provider, "rxPhone").getId()).isEqualTo(first.getId());
        assertThat(userPropertyDAO.getProviderPropertiesAsMap(provider)).containsEntry("rxPhone", "legacy desk");
        assertThat(UserProperty.displayedValues(List.of(second, first, unrelated)))
                .containsEntry("rxPhone", "legacy desk").containsEntry("RXPHONE", "other setting");
    }

    @Test
    void shouldReplaceAllAccountRows_whenMcedtPasswordChanges() throws Exception {
        entityManager.createNativeQuery("CREATE TABLE IF NOT EXISTS providerLabRoutingLock (lab_no INT PRIMARY KEY)")
                .executeUpdate();
        String name = UserProperty.MCEDT_ACCOUNT_PASSWORD;
        String prefix = UserProperty.MCEDT_PASSWORD_PREFIX + "{ENC}";
        userPropertyDAO.replaceMcedtPassword(prefix + "first");
        entityManager.flush();
        entityManager.clear();
        assertThat(userPropertyDAO.getProp(name).getValue()).isEqualTo(prefix + "first");
        createProperty(null, name, "duplicate");
        userPropertyDAO.replaceMcedtPassword(prefix + "second");
        entityManager.flush();
        entityManager.clear();
        assertThat(entityManager.createQuery("SELECT p.value FROM UserProperty p WHERE p.name = :name", String.class)
                .setParameter("name", name).getResultList()).containsExactly(prefix + "second", prefix + "second");
    }

    @Test
    void shouldRefusePlaintext_whenReplacingMcedtPassword() {
        assertThatThrownBy(() -> userPropertyDAO.replaceMcedtPassword("plaintext"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
