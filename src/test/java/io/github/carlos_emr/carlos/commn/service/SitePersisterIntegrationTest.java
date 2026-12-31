/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.SiteDaoImpl;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderSite;
import io.github.carlos_emr.carlos.commn.model.RSchedule;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.persistence.EntityManagerFactory;

/**
 * A site is stored with the schedules that name it, and next to a colleague who changes the site as well.
 *
 * @since 2026-12-31
 */
@DisplayName("Saving a site")
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = SitePersisterIntegrationTest.Config.class)
@Tag("integration")
class SitePersisterIntegrationTest {

    @Autowired private SitePersister persister;
    @Autowired private InterruptedSites sites;
    @Autowired private ProviderSiteDao providerSites;
    @Autowired private JdbcTemplate jdbc;

    private int stored;

    @BeforeEach
    void storeSite() {
        sites.beforeWriting(() -> { });
        sites.afterWriting(() -> { });
        // Ontario names the site on its bills as well; the entity of a bill would bring half of the billing with it.
        jdbc.execute("CREATE TABLE IF NOT EXISTS billing_on_cheader1 (clinic VARCHAR(30))");
        // Made by hand as well: H2 does not take the column "hour" that Hibernate would ask for.
        jdbc.execute("CREATE TABLE IF NOT EXISTS scheduledate (sdate DATE, provider_no VARCHAR(6), available CHAR(1), "
                + "priority CHAR(1), reason VARCHAR(255), status CHAR(1))");
        jdbc.update("DELETE FROM site");
        jdbc.update("DELETE FROM scheduledate");
        jdbc.update("INSERT INTO site (name, short_name, bg_color, city, status) "
                + "VALUES ('FAKE North', 'FNORTH', '#C0FFEE', 'Faketown', 1)");
        jdbc.update("INSERT INTO scheduledate (sdate, provider_no, available, priority, reason, status) "
                + "VALUES ('2027-01-04', '999998', '1', 'b', 'FAKE North', 'A')");
        stored = jdbc.queryForObject("SELECT site_id FROM site", Integer.class);
    }

    /** The DAO of the sites still fetches two other ones itself. */
    private boolean rename(int siteId) {
        try (var beans = mockStatic(SpringUtils.class)) {
            beans.when(() -> SpringUtils.getBean(ProviderSiteDao.class)).thenReturn(providerSites);
            beans.when(() -> SpringUtils.getBean(ProviderDao.class)).thenReturn(mock(ProviderDao.class));
            return persister.change(siteId, site -> site.setName("FAKE North renamed"), new MockHttpServletRequest());
        }
    }

    private void assertSite(String name, String city) {
        assertThat(jdbc.queryForList("SELECT name, city FROM site")).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("name", name).containsEntry("city", city));
        assertThat(jdbc.queryForObject("SELECT reason FROM scheduledate", String.class)).isEqualTo(name);
    }

    @Test
    @DisplayName("should give the new name to the schedules of the site as well")
    void shouldRenameTheSchedules_withTheSite() {
        assertThat(rename(stored)).isTrue();

        assertSite("FAKE North renamed", "Faketown");
    }

    @Test
    @DisplayName("should store nothing when there is no such site")
    void shouldStoreNothing_whenThereIsNoSuchSite() {
        assertThat(rename(stored + 1)).isFalse();

        assertSite("FAKE North", "Faketown");
    }

    @Test
    @DisplayName("should leave the schedules when the site cannot be stored")
    void shouldLeaveTheSchedules_whenTheSiteCannotBeStored() {
        sites.afterWriting(() -> {
            throw new IllegalStateException("FAKE failure");
        });

        assertThatThrownBy(() -> rename(stored)).hasMessage("FAKE failure");

        assertSite("FAKE North", "Faketown");
    }

    @Test
    @DisplayName("should keep what a colleague changes while the site is saved")
    void shouldKeepTheChangeOfAColleague_whenBothSaveAtTheSameTime() throws Exception {
        try (ExecutorService colleague = Executors.newSingleThreadExecutor()) {
            AtomicReference<Future<Integer>> writing = new AtomicReference<>();
            sites.beforeWriting(() -> {
                writing.set(colleague.submit(() ->
                        jdbc.update("UPDATE site SET city = 'Newville' WHERE site_id = ?", stored)));
                try {
                    writing.get().get(1, TimeUnit.SECONDS);
                } catch (TimeoutException _) {
                    // The colleague waits until the site is saved.
                } catch (InterruptedException | ExecutionException failure) {
                    throw new IllegalStateException(failure);
                }
            });

            rename(stored);
            assertThat(writing.get().get(20, TimeUnit.SECONDS)).isOne();
        }

        assertSite("FAKE North renamed", "Newville");
    }

    /** Lets something happen after the site was read, and after it was written but not yet committed. */
    static class InterruptedSites extends SiteDaoImpl {
        private volatile Runnable beforeWriting = () -> { };
        private volatile Runnable afterWriting = () -> { };

        public void beforeWriting(Runnable action) {
            beforeWriting = action;
        }

        public void afterWriting(Runnable action) {
            afterWriting = action;
        }

        @Override
        public void save(Site site) {
            beforeWriting.run();
            super.save(site);
            afterWriting.run();
        }
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("site_persister");
        }

        @Bean
        DataSource dataSource(IsolatedJpaTestDatabase database) {
            return database.dataSource();
        }

        @Bean
        JdbcTemplate jdbc(DataSource dataSource) {
            return new JdbcTemplate(dataSource);
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource,
                IsolatedJpaTestDatabase database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setManagedTypes(PersistenceManagedTypes.of(Site.class.getName(), Provider.class.getName(),
                    ProviderSite.class.getName(), Appointment.class.getName(), RSchedule.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        InterruptedSites siteDao() {
            return new InterruptedSites();
        }

        @Bean
        ProviderSiteDao providerSiteDao() {
            return new ProviderSiteDaoImpl();
        }

        @Bean
        SitePersister sitePersister(InterruptedSites sites) {
            return new SitePersister(sites);
        }
    }
}
