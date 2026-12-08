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
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.dao.utils.EntityDataGenerator;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderSite;
import io.github.carlos_emr.carlos.commn.model.ProviderSitePK;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for {@link ProviderSiteDao} covering create,
 * findByProviderNo, findActiveProvidersWithSites, and
 * findActiveProvidersBySharedSites.
 *
 * <p>Migrated from legacy {@code ProviderSiteDaoTest} (JUnit 4 / DaoTestFixtures).</p>
 *
 * @since 2026-03-07
 * @see ProviderSiteDao
 */
@DisplayName("ProviderSite Dao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("provider")
@Transactional
public class ProviderSiteDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private ProviderSiteDao dao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    /**
     * Creates a provider record in the database to satisfy FK constraints on providersite.
     */
    private void ensureProviderExists(String providerNo) {
        ensureProviderExists(providerNo, "Test", "Provider", "1");
    }

    /**
     * Creates a provider record in the database to satisfy FK constraints on providersite.
     */
    private void ensureProviderExists(String providerNo, String firstName, String lastName, String status) {
        String sql = "INSERT INTO provider (provider_no, first_name, last_name, provider_type, sex, specialty, status) "
                + "VALUES (?, ?, ?, 'doctor', 'M', 'GP', ?) ON DUPLICATE KEY UPDATE "
                + "first_name=VALUES(first_name), last_name=VALUES(last_name), provider_type=VALUES(provider_type), "
                + "sex=VALUES(sex), specialty=VALUES(specialty), status=VALUES(status)";
        entityManager.createNativeQuery(sql)
                .setParameter(1, providerNo)
                .setParameter(2, firstName)
                .setParameter(3, lastName)
                .setParameter(4, status)
                .executeUpdate();
        entityManager.flush();
    }

    /**
     * Creates a site record in the database to satisfy FK constraints on providersite.
     */
    private void ensureSiteExists(int siteId) {
        String sql = "INSERT INTO site (site_id, name, short_name, bg_color, status) VALUES (?, 'Test Site', 'TS', '#FFFFFF', 1) "
                + "ON DUPLICATE KEY UPDATE name=VALUES(name), short_name=VALUES(short_name), "
                + "bg_color=VALUES(bg_color), status=VALUES(status)";
        entityManager.createNativeQuery(sql)
                .setParameter(1, siteId)
                .executeUpdate();
        entityManager.flush();
    }

    /**
     * Creates a providersite record in the database to satisfy site-scoped provider lookups.
     */
    private void ensureProviderSiteExists(String providerNo, int siteId) {
        ensureSiteExists(siteId);

        ProviderSite providerSite = new ProviderSite();
        providerSite.setId(new ProviderSitePK(providerNo, siteId));
        dao.persist(providerSite);
        entityManager.flush();
    }

    @Nested
    @DisplayName("Create operations")
    class CreateOperations {

        @Test
        @Tag("create")
        @DisplayName("should persist provider site with composite key")
        void shouldPersistProviderSite_whenValidDataProvided() throws Exception {
            ProviderSite entity = new ProviderSite();
            entity.setId(new ProviderSitePK());
            entity.getId().setProviderNo("000001");
            entity.getId().setSiteId(1);
            ensureProviderExists("000001");
            ensureSiteExists(1);
            dao.persist(entity);

            assertThat(entity.getId()).isNotNull();
            ProviderSite found = dao.find(entity.getId());
            assertThat(found).isNotNull();
            assertThat(found.getId().getProviderNo()).isEqualTo("000001");
            assertThat(found.getId().getSiteId()).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("findByProviderNo")
    class FindByProviderNo {

        @Test
        @Tag("read")
        @DisplayName("should return sites for the given provider number")
        void shouldReturnSites_whenProviderNoMatches() throws Exception {
            String providerNo1 = "101";
            String providerNo2 = "202";

            ProviderSite ps1 = new ProviderSite();
            EntityDataGenerator.generateTestDataForModelClass(ps1);
            ps1.setId(new ProviderSitePK());
            ps1.getId().setProviderNo(providerNo1);
            ensureProviderExists(providerNo1);
            ensureSiteExists(ps1.getId().getSiteId());
            dao.persist(ps1);

            ProviderSite ps2 = new ProviderSite();
            EntityDataGenerator.generateTestDataForModelClass(ps2);
            ps2.setId(new ProviderSitePK());
            ps2.getId().setProviderNo(providerNo2);
            ensureProviderExists(providerNo2);
            ensureSiteExists(ps2.getId().getSiteId());
            dao.persist(ps2);

            List<ProviderSite> result = dao.findByProviderNo(providerNo1);

            assertThat(result).hasSize(1);
            assertThat(result).containsExactly(ps1);
        }

        @Test
        @Tag("read")
        @DisplayName("should return empty list when no sites match provider number")
        void shouldReturnEmptyList_whenNoSitesForProvider() throws Exception {
            List<ProviderSite> result = dao.findByProviderNo("999999");
            assertThat(result).isEmpty();
        }

        @Test
        @Tag("read")
        @DisplayName("should return multiple sites for same provider")
        void shouldReturnMultipleSites_whenProviderHasMultiple() throws Exception {
            String providerNo = "303";

            ProviderSite ps1 = new ProviderSite();
            EntityDataGenerator.generateTestDataForModelClass(ps1);
            ps1.setId(new ProviderSitePK());
            ps1.getId().setProviderNo(providerNo);
            ps1.getId().setSiteId(10);
            ensureProviderExists(providerNo);
            ensureSiteExists(10);
            dao.persist(ps1);

            ProviderSite ps2 = new ProviderSite();
            EntityDataGenerator.generateTestDataForModelClass(ps2);
            ps2.setId(new ProviderSitePK());
            ps2.getId().setProviderNo(providerNo);
            ps2.getId().setSiteId(20);
            ensureSiteExists(20);
            dao.persist(ps2);

            List<ProviderSite> result = dao.findByProviderNo(providerNo);

            assertThat(result).hasSize(2);
            assertThat(result).extracting(ps -> ps.getId().getProviderNo())
                    .containsOnly(providerNo);
            assertThat(result).extracting(ps -> ps.getId().getSiteId())
                    .containsExactlyInAnyOrder(10, 20);
        }
    }

    @Nested
    @DisplayName("findActiveProvidersWithSites")
    class FindActiveProvidersWithSites {

        @Test
        @Tag("read")
        @DisplayName("should return empty list when no active providers with sites exist")
        void shouldReturnEmptyList_whenNoActiveProvidersWithSites() throws Exception {
            List<Provider> result = dao.findActiveProvidersWithSites("100");

            assertThat(result).isEmpty();
        }
    }

    @Nested
    @DisplayName("findActiveProvidersBySharedSites")
    class FindActiveProvidersBySharedSites {

        @Test
        @Tag("read")
        @DisplayName("should return active same-site providers without requiring a billing number")
        void shouldReturnActiveProviders_whenProvidersShareSites() {
            String currentProvider = "710001";
            String sameSiteProvider = "710002";
            String inactiveSameSiteProvider = "710003";
            String otherSiteProvider = "710004";
            String systemSameSiteProvider = "-71005";
            String inactiveSiteOnlyProvider = "710006";

            ensureProviderExists(currentProvider, "Current", "Provider", "1");
            ensureProviderExists(sameSiteProvider, "Blank", "Billing", "1");
            ensureProviderExists(inactiveSameSiteProvider, "Inactive", "Provider", "0");
            ensureProviderExists(otherSiteProvider, "Other", "Site", "1");
            ensureProviderExists(systemSameSiteProvider, "System", "Provider", "1");
            ensureProviderExists(inactiveSiteOnlyProvider, "InactiveSite", "Provider", "1");

            ensureSiteExists(7101);
            ensureSiteExists(7102);
            ensureProviderSiteExists(currentProvider, 7101);
            ensureProviderSiteExists(sameSiteProvider, 7101);
            ensureProviderSiteExists(inactiveSameSiteProvider, 7101);
            ensureProviderSiteExists(otherSiteProvider, 7102);
            ensureProviderSiteExists(systemSameSiteProvider, 7101);

            // Inactive site (status = 0) shared between currentProvider and inactiveSiteOnlyProvider
            entityManager.createNativeQuery(
                    "INSERT INTO site (site_id, name, short_name, bg_color, status) VALUES (?, 'Inactive Site', 'IS', '#CCCCCC', 0) "
                            + "ON DUPLICATE KEY UPDATE status=VALUES(status)")
                    .setParameter(1, 7103)
                    .executeUpdate();
            entityManager.flush();
            ProviderSite currentInactivePs = new ProviderSite();
            currentInactivePs.setId(new ProviderSitePK(currentProvider, 7103));
            dao.persist(currentInactivePs);
            ProviderSite otherInactivePs = new ProviderSite();
            otherInactivePs.setId(new ProviderSitePK(inactiveSiteOnlyProvider, 7103));
            dao.persist(otherInactivePs);
            entityManager.flush();

            List<Provider> result = dao.findActiveProvidersBySharedSites(currentProvider);

            assertThat(result)
                    .extracting(Provider::getProviderNo)
                    .contains(currentProvider, sameSiteProvider)
                    .doesNotContain(inactiveSameSiteProvider, otherSiteProvider, systemSameSiteProvider, inactiveSiteOnlyProvider);
            assertThat(result)
                    .filteredOn(provider -> sameSiteProvider.equals(provider.getProviderNo()))
                    .singleElement()
                    .satisfies(provider -> assertThat(provider.getOhipNo()).isBlank());
        }
    }
}
