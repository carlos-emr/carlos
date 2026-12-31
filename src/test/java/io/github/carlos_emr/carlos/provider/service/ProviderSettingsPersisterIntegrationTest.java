/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.provider.service;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.AdditionalAnswers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.support.TransactionalServices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

/** The settings of one window are stored together, or none of them: shown with a real database and real transactions. */
@Tag("integration")
@Tag("provider")
@Tag("update")
@DisplayName("Storing the settings of a provider")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ProviderSettingsPersisterIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER = "720052";

    @Autowired
    private PlatformTransactionManager transactions;
    @Autowired
    private UserPropertyDAO properties;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @AfterEach
    void removeRows() {
        new TransactionTemplate(transactions).executeWithoutResult(_ ->
                entityManager.createQuery("DELETE FROM UserProperty p WHERE p.providerNo = :number")
                        .setParameter("number", PROVIDER).executeUpdate());
    }

    private ProviderSettingsPersister persister(UserPropertyDAO dao) {
        return TransactionalServices.around(new ProviderSettingsPersister(dao), transactions);
    }

    /** The settings in this order. */
    private static Map<String, String> settings(String... namesAndValues) {
        Map<String, String> settings = new LinkedHashMap<>();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            settings.put(namesAndValues[i], namesAndValues[i + 1]);
        }
        return settings;
    }

    private Map<String, String> stored() {
        return new HashMap<>(properties.getProviderPropertiesAsMap(PROVIDER));
    }

    @Test
    void shouldStoreEverySettingAndRemoveTheReplacedOnes_afterLockingTheProvider() {
        persister(properties).save(PROVIDER, settings("FAKE-first", "a", "FAKE-old", "b"));
        UserPropertyDAO watched = mock(UserPropertyDAO.class, AdditionalAnswers.delegatesTo(properties));

        persister(watched).save(PROVIDER, settings("FAKE-first", "c", "FAKE-second", "d"), List.of("FAKE-old", "FAKE-never"));

        assertThat(stored()).isEqualTo(Map.of("FAKE-first", "c", "FAKE-second", "d"));
        var order = inOrder(watched);
        order.verify(watched).lockProviderPreferences(PROVIDER);
        order.verify(watched).getProp(PROVIDER, "FAKE-old");
        order.verify(watched).saveProp(PROVIDER, "FAKE-first", "c");
    }

    @Test
    void shouldKeepEverySettingAsItWas_whenOneCannotBeStored() {
        Map<String, String> before = settings("FAKE-first", "a", "FAKE-old", "b");
        persister(properties).save(PROVIDER, before);
        UserPropertyDAO failing = mock(UserPropertyDAO.class, AdditionalAnswers.delegatesTo(properties));
        doThrow(new IllegalStateException("FAKE failure")).when(failing).saveProp(eq(PROVIDER), eq("FAKE-second"), anyString());
        ProviderSettingsPersister persister = persister(failing);
        Map<String, String> changes = settings("FAKE-first", "c", "FAKE-second", "d");
        List<String> replaced = List.of("FAKE-old");

        assertThatIllegalStateException().isThrownBy(() -> persister.save(PROVIDER, changes, replaced));

        assertThat(stored()).isEqualTo(before);
    }

    @Test
    void shouldRemoveTheNamedSettings_andNoOthers() {
        persister(properties).save(PROVIDER, settings("FAKE-first", "a", "FAKE-old", "b"));

        persister(properties).remove(PROVIDER, List.of("FAKE-old", "FAKE-never"));

        assertThat(stored()).isEqualTo(Map.of("FAKE-first", "a"));
    }
}
