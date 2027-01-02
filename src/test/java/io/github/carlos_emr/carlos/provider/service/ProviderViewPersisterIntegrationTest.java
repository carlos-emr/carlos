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
package io.github.carlos_emr.carlos.provider.service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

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
import io.github.carlos_emr.carlos.commn.dao.ViewDao;
import io.github.carlos_emr.carlos.commn.model.View;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.support.TransactionalServices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

/**
 * Integration tests for {@link ProviderViewPersister} against real {@link ViewDao}
 * persistence in H2.
 *
 * @since 2026-12-04
 */
@DisplayName("ProviderViewPersister integration tests")
@Tag("integration")
@Tag("provider")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ProviderViewPersisterIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER = "990305";
    private static final String ROLE = "doctor";

    @Autowired
    private PlatformTransactionManager transactions;
    @Autowired
    private ViewDao viewDao;
    @Autowired
    private UserPropertyDAO preferences;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @AfterEach
    void removeRows() {
        new TransactionTemplate(transactions).executeWithoutResult(_ ->
                entityManager.createQuery("DELETE FROM View v WHERE v.providerNo = :number")
                        .setParameter("number", PROVIDER).executeUpdate());
    }

    private void save(ViewDao views, Map<String, String> settings) {
        TransactionalServices.around(new ProviderViewPersister(views, preferences), transactions)
                .save(View.TICKLER_VIEW, ROLE, PROVIDER, settings);
    }

    private Map<String, String> stored(String role) {
        return viewDao.getView(View.TICKLER_VIEW, role, PROVIDER).values().stream()
                .collect(Collectors.toMap(View::getName, View::getValue));
    }

    private long rows() {
        return entityManager.createQuery("SELECT COUNT(v) FROM View v WHERE v.providerNo = :number", Long.class)
                .setParameter("number", PROVIDER).getSingleResult();
    }

    @Test
    void shouldChangeTheStoredRow_whenASettingIsSavedAgain() {
        save(viewDao, Map.of("ticklerview", "A", "assignedTo", "all"));

        save(viewDao, Map.of("ticklerview", "C", "mrpview", "all"));

        assertThat(stored(ROLE)).isEqualTo(Map.of("ticklerview", "C", "assignedTo", "all", "mrpview", "all"));
        assertThat(rows()).isEqualTo(3);
        assertThat(stored("nurse")).isEmpty();
    }

    @Test
    void shouldKeepEverySettingAsItWas_whenOneCannotBeStored() {
        save(viewDao, Map.of("ticklerview", "A"));
        ViewDao failing = mock(ViewDao.class, AdditionalAnswers.delegatesTo(viewDao));
        doThrow(new IllegalStateException("FAKE failure")).when(failing).saveView(argThat(view -> "mrpview".equals(view.getName())));
        Map<String, String> changes = new LinkedHashMap<>();
        changes.put("ticklerview", "C");
        changes.put("mrpview", "all");

        assertThatIllegalStateException().isThrownBy(() -> save(failing, changes));

        assertThat(stored(ROLE)).isEqualTo(Map.of("ticklerview", "A"));
    }

    @Test
    void shouldLockTheProvider_beforeItReadsWhatIsStored() {
        UserPropertyDAO locks = mock(UserPropertyDAO.class);
        ViewDao views = mock(ViewDao.class);

        new ProviderViewPersister(views, locks).save(View.TICKLER_VIEW, ROLE, PROVIDER, Map.of("ticklerview", "A"));

        var order = inOrder(locks, views);
        order.verify(locks).lockProviderPreferences(PROVIDER);
        order.verify(views).getView(View.TICKLER_VIEW, ROLE, PROVIDER);
        order.verify(views).saveView(any());
    }
}
