/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.AdditionalAnswers;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.admin.web.ProviderRecordForm;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.ProviderBillCenterDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderSite;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.support.TransactionalServices;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** The whole record of a provider is stored, or nothing of it: shown with a real database and real transactions. */
@Tag("integration")
@Tag("admin")
@Tag("create")
@Tag("update")
@DisplayName("Storing the record of a provider")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ProviderRecordPersisterIntegrationTest extends CarlosTestBase {

    private static final String NUMBER = "720051";

    @Autowired
    private PlatformTransactionManager transactions;
    @Autowired
    private ProviderDao providers;
    @Autowired
    private ProviderBillCenterDao billCentres;
    @Autowired
    private ProviderSiteDao sites;
    @Autowired
    private UserPropertyDAO properties;
    @Autowired
    private CacheManager cacheManager;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private final UserAdminTargetValidator targets = mock(UserAdminTargetValidator.class);
    private final AccountAccessRevocationService access = mock(AccountAccessRevocationService.class);
    private final LoggedInInfo administrator = new LoggedInInfo();
    /** The numbers of three sites of the clinic. */
    private final List<Integer> clinicSites = new ArrayList<>();
    private MockedStatic<IsPropertiesOn> settings;

    @BeforeEach
    void useSites() {
        settings = mockStatic(IsPropertiesOn.class, CALLS_REAL_METHODS);
        settings.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
        when(targets.mayAdministerProvider(any(), any())).thenReturn(true);
        when(targets.mayAssignSites(any(), any())).thenReturn(true);
        administrator.setLoggedInProvider(new Provider("999998"));
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            for (String name : List.of("FAKE Persister A", "FAKE Persister B", "FAKE Persister C")) {
                Site site = new Site(name, name.substring(5), "white", (byte) 1);
                entityManager.persist(site);
                clinicSites.add(site.getSiteId());
            }
        });
    }

    @AfterEach
    void removeRows() {
        settings.close();
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            for (String rows : List.of("ProviderSite s WHERE s.id.providerNo", "ProviderBillCenter b WHERE b.providerNo",
                    "UserProperty p WHERE p.providerNo", "ProviderArchive a WHERE a.providerNo", "Provider p WHERE p.providerNo")) {
                entityManager.createQuery("DELETE FROM " + rows + " = :number").setParameter("number", NUMBER).executeUpdate();
            }
            entityManager.createQuery("DELETE FROM Site s WHERE s.siteId IN :numbers").setParameter("numbers", clinicSites)
                    .executeUpdate();
        });
        DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROPERTIES);
    }

    /** The numbers of the sites at these places. */
    private List<Integer> at(int... places) {
        return Arrays.stream(places).mapToObj(clinicSites::get).toList();
    }

    private ProviderRecordForm form(Map<String, Object> changes) {
        Map<String, Object> fields = new HashMap<>(Map.of("provider_no", NUMBER, "last_name", "FAKE-Persister",
                "first_name", "Ann", "provider_type", "doctor", "sex", "F", "specialty", "", "status", "1",
                "billcenter", "FC", "officialLastName", "FAKE-Official", "sites", at(0, 1)));
        fields.putAll(changes);
        return new ObjectMapper().convertValue(fields, ProviderRecordForm.class);
    }

    private ProviderRecordValidator validator() {
        return newController(ProviderRecordValidator.class, targets);
    }

    private ProviderRecordPersister persister(ProviderSiteDao siteDao) {
        return TransactionalServices.around(newController(ProviderRecordPersister.class, targets, access, siteDao), transactions);
    }

    /** The second site cannot be stored. Everything else of the record is written before the sites. */
    private ProviderSiteDao failingSites() {
        ProviderSiteDao failing = mock(ProviderSiteDao.class, AdditionalAnswers.delegatesTo(sites));
        doThrow(new IllegalStateException("FAKE failure")).when(failing)
                .persist(argThat((ProviderSite row) -> row != null && row.getId().getSiteId() == clinicSites.get(1)));
        return failing;
    }

    private boolean add(ProviderRecordForm form, ProviderSiteDao siteDao) {
        return persister(siteDao).add(administrator, validator().checkNew(administrator, form), form, () -> { });
    }

    private void change(ProviderRecordForm form, ProviderSiteDao siteDao) {
        persister(siteDao).update(administrator, validator().checkChange(administrator, form), form, null);
    }

    private List<Integer> storedSites() {
        return sites.findByProviderNo(NUMBER).stream().map(site -> site.getId().getSiteId()).sorted().toList();
    }

    private long versionsInTheHistory() {
        return entityManager.createQuery("SELECT count(a) FROM ProviderArchive a WHERE a.providerNo = :number", Long.class)
                .setParameter("number", NUMBER).getSingleResult();
    }

    @Test
    void shouldStoreEveryPart_ofANewProvider() {
        assertThat(add(form(Map.of()), sites)).isTrue();

        assertThat(providers.getProvider(NUMBER).getLastName()).isEqualTo("FAKE-Persister");
        assertThat(billCentres.find(NUMBER).getBillCenterCode()).isEqualTo("FC");
        assertThat(storedSites()).isEqualTo(at(0, 1));

        // The number is in use now.
        assertThat(add(form(Map.of("last_name", "FAKE-Second")), sites)).isFalse();
        assertThat(providers.getProvider(NUMBER).getLastName()).isEqualTo("FAKE-Persister");
    }

    @Test
    void shouldStoreNothing_whenAPartOfANewProviderFails() {
        ProviderRecordForm form = form(Map.of());
        ProviderSiteDao failing = failingSites();

        assertThatThrownBy(() -> add(form, failing)).isInstanceOf(IllegalStateException.class).hasMessage("FAKE failure");

        assertThat(providers.getProvider(NUMBER)).isNull();
        assertThat(billCentres.find(NUMBER)).isNull();
        assertThat(storedSites()).isEmpty();
    }

    @Test
    void shouldStoreEveryPart_ofAChange() {
        add(form(Map.of()), sites);

        change(form(Map.of("last_name", "FAKE-Changed", "billcenter", "GP", "sites", at(1, 2))), sites);

        assertThat(providers.getProvider(NUMBER).getLastName()).isEqualTo("FAKE-Changed");
        assertThat(billCentres.find(NUMBER).getBillCenterCode()).isEqualTo("GP");
        assertThat(properties.getStringValue(NUMBER, UserProperty.OFFICIAL_LAST_NAME)).isEqualTo("FAKE-Official");
        assertThat(storedSites()).isEqualTo(at(1, 2));
        assertThat(versionsInTheHistory()).isEqualTo(1);
    }

    @Test
    void shouldKeepTheRecordAsItWas_whenAPartOfAChangeFails() {
        add(form(Map.of("sites", at(0))), sites);
        new TransactionTemplate(transactions).executeWithoutResult(
                status -> properties.saveProp(NUMBER, UserProperty.OFFICIAL_LAST_NAME, "FAKE-Official"));
        ProviderRecordForm form = form(Map.of("last_name", "FAKE-Changed", "officialLastName", "FAKE-Changed",
                "billcenter", "GP", "sites", at(1)));
        ProviderSiteDao failing = failingSites();

        assertThatThrownBy(() -> change(form, failing)).isInstanceOf(IllegalStateException.class).hasMessage("FAKE failure");

        assertThat(providers.getProvider(NUMBER).getLastName()).isEqualTo("FAKE-Persister");
        assertThat(billCentres.find(NUMBER).getBillCenterCode()).isEqualTo("FC");
        assertThat(properties.getStringValue(NUMBER, UserProperty.OFFICIAL_LAST_NAME)).isEqualTo("FAKE-Official");
        assertThat(storedSites()).isEqualTo(at(0));
        assertThat(versionsInTheHistory()).isZero();
    }
}
