/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

import java.util.List;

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
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDaoImpl;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManagerFactory;

/**
 * The default billing form of several groups changes for all of them or for none.
 *
 * @since 2026-12-31
 */
@DisplayName("The default billing form of the groups")
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = GroupBillingFormServiceIntegrationTest.Config.class)
@Tag("integration")
class GroupBillingFormServiceIntegrationTest {

    private static final List<String> CHOSEN = List.of("FAKE A");
    private static final List<String> OTHERS = List.of("FAKE B");

    private static final LoggedInInfo USER = new LoggedInInfo();

    @Autowired private GroupBillingFormService service;
    @Autowired private RefusingGroups groups;
    @Autowired private UserAdminTargetValidator targets;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void storeGroups() {
        reset(targets);
        groups.refuseToClear(false);
        jdbc.update("DELETE FROM mygroup");
        for (String row : List.of("FAKE A,101,GP", "FAKE A,102,GP", "FAKE B,103,MFP", "FAKE C,104,GP")) {
            jdbc.update("INSERT INTO mygroup (mygroup_no, provider_no, default_billing_form) VALUES (?, ?, ?)",
                    (Object[]) row.split(","));
        }
    }

    private List<String> stored() {
        return jdbc.queryForList("SELECT CONCAT(mygroup_no, ' ', provider_no, ' ', COALESCE(default_billing_form, '-'))"
                + " FROM mygroup ORDER BY provider_no", String.class);
    }

    @Test
    void shouldChangeEveryMember_ofTheChosenAndReleasedGroups() {
        service.setDefault(USER, "MFP", List.of("FAKE A"), List.of("FAKE B", "FAKE C"));

        assertThat(stored()).containsExactly("FAKE A 101 MFP", "FAKE A 102 MFP", "FAKE B 103 -", "FAKE C 104 GP");
    }

    @Test
    void shouldChangeNoGroup_whenOneOfThemCannotBeStored() {
        List<String> before = stored();
        groups.refuseToClear(true);

        assertThatThrownBy(() -> service.setDefault(USER, "MFP", CHOSEN, OTHERS))
                .hasMessage("FAKE failure");

        assertThat(stored()).isEqualTo(before);
    }

    @Test
    void shouldChangeNoGroup_whenAMemberOfTheLastOneWorksAtOtherSites() {
        List<String> before = stored();
        when(targets.isSiteScoped(any())).thenReturn(true);
        when(targets.sharesActiveSiteWith(any(), anyString())).thenReturn(true);
        when(targets.sharesActiveSiteWith(any(), eq("103"))).thenReturn(false);

        assertThatThrownBy(() -> service.setDefault(USER, "MFP", CHOSEN, OTHERS))
                .isInstanceOf(SecurityException.class);

        assertThat(stored()).isEqualTo(before);
    }

    static class RefusingGroups extends MyGroupDaoImpl {
        private volatile boolean refuses;

        public void refuseToClear(boolean refuse) {
            refuses = refuse;
        }

        @Override
        public void clearDefaultBillingForm(String groupNo, String billingForm) {
            super.clearDefaultBillingForm(groupNo, billingForm);
            if (refuses) {
                throw new IllegalStateException("FAKE failure");
            }
        }
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("group_billing_form");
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
            factory.setManagedTypes(PersistenceManagedTypes.of(MyGroup.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        RefusingGroups groups() {
            return new RefusingGroups();
        }

        @Bean
        UserAdminTargetValidator targets() {
            return mock(UserAdminTargetValidator.class);
        }

        @Bean
        GroupBillingFormService groupBillingFormService(RefusingGroups groups, UserAdminTargetValidator targets) {
            return new GroupBillingFormService(groups, targets);
        }
    }
}
