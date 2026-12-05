/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.PMmodule.service;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.PMmodule.web.formbean.ClientSearchFormBean;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.QueryPage;
import io.github.carlos_emr.carlos.commn.model.Demographic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ClientManagerImpl#searchClientPage(ClientSearchFormBean, int, int, boolean)}.
 *
 * @since 2026-12-03
 */
@Tag("unit")
@Tag("pmmodule")
@DisplayName("ClientManagerImpl paged client search")
class ClientManagerImplSearchPageUnitTest {

    @Test
    void shouldDelegatePagedSearchCriteriaAndSort_toDemographicDao() {
        DemographicDao demographicDao = mock(DemographicDao.class);
        ClientSearchFormBean criteria = new ClientSearchFormBean();
        criteria.setLastName("Smith");
        Demographic client = new Demographic();
        client.setDemographicNo(101);
        QueryPage<Demographic> expected = new QueryPage<>(List.of(client), 15L, 2, 10);
        when(demographicDao.searchClientPage(criteria, 2, 1, true)).thenReturn(expected);

        ClientManagerImpl manager = new ClientManagerImpl();
        manager.setDemographicDao(demographicDao);

        QueryPage<Demographic> actual = manager.searchClientPage(criteria, 2, 1, true);

        assertThat(actual).isSameAs(expected);
        verify(demographicDao).searchClientPage(criteria, 2, 1, true);
    }

    @Test
    void shouldReturnEmptyPage_whenDaoFindsNoMatchingClients() {
        DemographicDao demographicDao = mock(DemographicDao.class);
        ClientSearchFormBean criteria = new ClientSearchFormBean();
        QueryPage<Demographic> empty = new QueryPage<>(List.of(), 0L, 0, 25);
        when(demographicDao.searchClientPage(criteria, 0, 0, false)).thenReturn(empty);

        ClientManagerImpl manager = new ClientManagerImpl();
        manager.setDemographicDao(demographicDao);

        QueryPage<Demographic> actual = manager.searchClientPage(criteria, 0, 0, false);

        assertThat(actual).isSameAs(empty);
        assertThat(actual.rows()).isEmpty();
        assertThat(actual.total()).isZero();
        verify(demographicDao).searchClientPage(criteria, 0, 0, false);
    }
}
