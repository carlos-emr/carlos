/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreference;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreferencesDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BillingPreferencesService.Preferences;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDaoImpl;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManagerFactory;

/**
 * The stored billing preferences belong to the signed-in user. A row without a provider is a setting of the whole
 * clinic, and a save once stored every preference as such a row (issue #4936).
 *
 * @since 2026-12-31
 */
@DisplayName("The stored billing preferences of British Columbia")
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = BillingPreferencesServiceIntegrationTest.Config.class)
@Tag("integration")
@Tag("billing")
class BillingPreferencesServiceIntegrationTest {

    private static final String USER = "111111";
    private static final Preferences CHOSEN =
            new Preferences("222222", 2, true, "ER", "A", "CUSTOM", "FAKE payee", true);

    @Autowired private BillingPreferencesService preferences;
    @Autowired private RefusingPreferences records;
    @Autowired private ProviderDao providers;
    @Autowired private CtlBillingServiceDao forms;
    @Autowired private BillingBCDao locations;
    @Autowired private JdbcTemplate jdbc;
    private final LoggedInInfo user = mock(LoggedInInfo.class);

    @BeforeEach
    void startWithTheSettingsOfAColleague() {
        records.refuse(false);
        jdbc.update("DELETE FROM property");
        jdbc.update("DELETE FROM billing_preferences");
        store("default_billing_form", "GP", "333333");
        when(user.getLoggedInProviderNo()).thenReturn(USER);
        Provider named = new Provider();
        named.setFirstName("FAKE");
        named.setLastName("Provider");
        when(providers.getProvider(USER)).thenReturn(named);
    }

    private void store(String name, String value, String provider) {
        jdbc.update("INSERT INTO property (name, `value`, provider_no) VALUES (?, ?, ?)", name, value, provider);
    }

    /** Each setting as name, value and provider. */
    private List<String> settings() {
        return jdbc.query("SELECT name, `value` AS chosen, provider_no FROM property ORDER BY name, provider_no", (row, _) ->
                row.getString("name") + " " + row.getString("chosen") + " " + row.getString("provider_no"));
    }

    private List<String> referrals() {
        return jdbc.query("SELECT * FROM billing_preferences", (row, _) ->
                row.getInt("referral") + " " + row.getString("defaultPayeeNo") + " " + row.getString("providerNo"));
    }

    @Test
    void shouldStoreEveryPreference_underTheUser() {
        preferences.save(user, CHOSEN);

        assertThat(settings()).containsExactly("auto_populate_refer true 111111", "bc_default_service_location A 111111",
                "default_billing_form ER 111111", "default_billing_form GP 333333", "default_billing_provider 222222 111111",
                "invoice_payee_display_clinic true 111111", "invoice_payee_info FAKE payee 111111");
        assertThat(referrals()).containsExactly("2 CUSTOM 111111");
        assertThat(preferences.of(user)).isEqualTo(CHOSEN);
    }

    @Test
    void shouldChangeTheStoredRows_whenTheUserSavesAgain() {
        preferences.save(user, CHOSEN);

        preferences.save(user, new Preferences("clinicdefault", 1, false, "clinicdefault", "clinicdefault", "NONE", null, false));

        assertThat(settings()).containsExactly("auto_populate_refer false 111111",
                "bc_default_service_location clinicdefault 111111", "default_billing_form clinicdefault 111111",
                "default_billing_form GP 333333", "default_billing_provider clinicdefault 111111",
                "invoice_payee_display_clinic false 111111", "invoice_payee_info null 111111");
        assertThat(referrals()).containsExactly("1 NONE 111111");
    }

    @Test
    void shouldLeaveProviderAndLocation_whenNoneIsSent() {
        preferences.save(user, CHOSEN);

        preferences.save(user, new Preferences("", 2, true, "ER", null, "CUSTOM", "FAKE payee", true));

        assertThat(preferences.of(user)).isEqualTo(CHOSEN);
    }

    @Test
    void shouldStoreNothing_whenOneOfTheRowsIsRefused() {
        records.refuse(true);

        assertThatThrownBy(() -> preferences.save(user, CHOSEN)).isInstanceOf(IllegalStateException.class);

        assertThat(settings()).containsExactly("default_billing_form GP 333333");
        assertThat(referrals()).isEmpty();
    }

    @Test
    void shouldKeepTheOwnChoiceOfTheReferral_whileTheClinicFillsItInForEverybody() {
        store("auto_populate_refer", "true", null);
        store("auto_populate_refer", "true", USER);

        preferences.save(user, new Preferences("clinicdefault", 1, false, "clinicdefault", "clinicdefault", "NONE", null, false));

        assertThat(settings()).contains("auto_populate_refer true 111111", "auto_populate_refer true null");
    }

    /** A stored record gives every later bill of the provider a referral type. */
    @Test
    void shouldStoreNothing_whenThePreferencesAreRead() {
        assertThat(preferences.of(user)).isEqualTo(new Preferences("clinicdefault", 3, false, null, "clinicdefault", "NONE",
                "FAKE Provider", false));

        assertThat(settings()).containsExactly("default_billing_form GP 333333");
        assertThat(referrals()).isEmpty();
        verify(providers, never()).getProvider("333333");
    }

    /** What stands on the receipt of a private bill under "make payable to". */
    @ParameterizedTest
    @CsvSource({"CUSTOM, FAKE payee", "222222, 'FAKE-Colleague, Given'", "444444, ''", "NONE, ''", "'', ''"})
    void shouldNameThePayeeOfReceipts_asTheProviderChose(String payee, String printed) {
        when(providers.getProvider("222222"))
                .thenReturn(new Provider("222222", "FAKE-Colleague", null, null, null, "Given"));
        assertThat(preferences.payeeOfReceipts(USER)).as("before the first choice").isEmpty();

        preferences.save(user, new Preferences("", 3, false, "GP", null, payee, "FAKE payee", false));

        assertThat(preferences.payeeOfReceipts(USER)).isEqualTo(printed);
        assertThat(preferences.payeeOfReceipts("333333")).as("of a colleague").isEmpty();
    }

    @Test
    void shouldOfferTheDefaultOfTheClinic_whereAChoiceCanBeLeftOpen() {
        Provider colleague = new Provider("222222", "FAKE-Colleague", null, null, null, "Given");
        when(providers.getProvidersWithNonEmptyOhip(user)).thenReturn(List.of(colleague));
        when(providers.getBillableProvidersInBC(user)).thenReturn(List.of(colleague));
        when(forms.getAllServiceTypes()).thenReturn(List.<Object[]>of(new Object[]{"FAKE form", "GP"}));
        when(locations.findBillingVisits(anyString())).thenReturn(List.<Object[]>of(new Object[]{"A", "FAKE office"}));

        assertThat(preferences.billingProviders(user)).extracting(Provider::getProviderNo).containsExactly("222222", "clinicdefault");
        assertThat(preferences.payees(user)).extracting(Provider::getProviderNo).containsExactly("222222", "CUSTOM", "NONE");
        assertThat(preferences.billingForms()).extracting(BillingFormData.BillingForm::getFormCode)
                .containsExactly("clinicdefault", "GP");
        assertThat(preferences.serviceLocations()).extracting(BillingFormData.BillingVisit::getVisitType)
                .containsExactly("clinicdefault", "A");
    }

    /** Refuses the record that is written last. */
    static class RefusingPreferences extends BillingPreferencesDAO {
        private boolean refuse;

        /** A method: the test holds a proxy, whose fields are not those of the DAO. */
        public void refuse(boolean refuse) {
            this.refuse = refuse;
        }

        @Override
        public void persist(AbstractModel<?> preference) {
            if (refuse) throw new IllegalStateException("FAKE failure");
            super.persist(preference);
        }
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("bc_preferences");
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
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource, IsolatedJpaTestDatabase database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setManagedTypes(PersistenceManagedTypes.of(Property.class.getName(), BillingPreference.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        RefusingPreferences records() {
            return new RefusingPreferences();
        }

        @Bean
        PropertyDaoImpl settings() {
            return new PropertyDaoImpl();
        }

        @Bean
        ProviderDao providers() {
            return mock(ProviderDao.class);
        }

        @Bean
        CtlBillingServiceDao forms() {
            return mock(CtlBillingServiceDao.class);
        }

        @Bean
        BillingBCDao locations() {
            return mock(BillingBCDao.class);
        }

        @Bean
        BillingPreferencesService preferences(RefusingPreferences records, PropertyDaoImpl settings, ProviderDao providers,
                CtlBillingServiceDao forms, BillingBCDao locations) {
            return new BillingPreferencesService(records, settings, providers, forms, locations);
        }
    }
}
