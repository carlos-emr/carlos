/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsLogPage;
import io.github.carlos_emr.carlos.integration.cms.model.CmsContextLog;
import io.github.carlos_emr.carlos.integration.cms.service.CmsContextLogLoader;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrTransactionLogCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrTransactionLogDao;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrTransactionLogPages;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrTransactionLog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The two lists of the transaction log page (DHDR15.01, CM07.01): the DHDR list counted, clamped
 * and read with every filter, the Context Management list read through its own loader without
 * the outcome filter, and the names of every listed user read in one call. Every value is
 * synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DhdrTransactionLogLoader")
class DhdrTransactionLogLoaderUnitTest {

    private static final ZoneId ZONE = ZoneId.of("America/Toronto");
    private static final String PROVIDER = "999998";
    private static final Integer DEMO = 90001;
    private static final String OUTCOME = "CONSENT_BLOCKED";
    private static final String REFERENCE = "FAKE-REF-1";
    private static final LocalDate FROM_DAY = LocalDate.of(2026, 12, 1);
    private static final LocalDate TO_DAY = LocalDate.of(2026, 12, 8);
    private static final Instant FROM = Instant.parse("2026-12-01T05:00:00Z");
    private static final Instant TO = Instant.parse("2026-12-09T05:00:00Z");
    private static final int PAGE_SIZE = DhdrTransactionLogLoader.PAGE_SIZE;

    private final DhdrTransactionLogDao logDao = mock(DhdrTransactionLogDao.class);
    private final CmsContextLogLoader cmsLogLoader = mock(CmsContextLogLoader.class);
    private final ProviderDao providerDao = mock(ProviderDao.class);
    private final DhdrTransactionLogLoader loader =
            new DhdrTransactionLogLoader(logDao, cmsLogLoader, providerDao, ZONE);

    @BeforeEach
    void setUp() {
        when(cmsLogLoader.page(any(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new CmsLogPage(List.of(), 0, 0));
    }

    private static DhdrTransactionLogCommand filtered(int dhdrPage, int cmsPage) {
        return new DhdrTransactionLogCommand(FROM_DAY, TO_DAY, PROVIDER, DEMO, OUTCOME, REFERENCE, dhdrPage, cmsPage);
    }

    private static DhdrTransactionLogCommand unfiltered() {
        return new DhdrTransactionLogCommand(null, null, null, null, null, null, 0, 0);
    }

    private static DhdrTransactionLog dhdrRow(long id, String providerNo) {
        DhdrTransactionLog row = new DhdrTransactionLog();
        row.setId(id);
        row.setProviderNo(providerNo);
        return row;
    }

    private static CmsContextLog cmsRow(long id, String providerNo) {
        CmsContextLog row = new CmsContextLog();
        row.setId(id);
        row.setProviderNo(providerNo);
        return row;
    }

    private static Provider provider(String providerNo, String first, String last) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        provider.setFirstName(first);
        provider.setLastName(last);
        return provider;
    }

    @Test
    @DisplayName("should count and read the DHDR list with every filter, the days read at the clinic")
    void shouldReadDhdrList_withEveryFilter() {
        List<DhdrTransactionLog> rows = List.of(dhdrRow(1, null), dhdrRow(2, null));
        when(logDao.countFiltered(PROVIDER, DEMO, OUTCOME, REFERENCE, FROM, TO)).thenReturn(120L);
        when(logDao.findFiltered(PROVIDER, DEMO, OUTCOME, REFERENCE, FROM, TO, 50, PAGE_SIZE)).thenReturn(rows);

        DhdrTransactionLogPages pages = loader.load(filtered(1, 0));

        assertThat(pages.dhdr().rows()).containsExactlyElementsOf(rows);
        assertThat(pages.dhdr().total()).isEqualTo(120);
        assertThat(pages.dhdr().page()).isEqualTo(1);
        assertThat(pages.dhdr().pageSize()).isEqualTo(PAGE_SIZE);
    }

    @Test
    @DisplayName("should show the last DHDR page when the page asked for is past the end")
    void shouldClampDhdrPage_whenPastEnd() {
        when(logDao.countFiltered(any(), any(), any(), any(), any(), any())).thenReturn(60L);

        DhdrTransactionLogPages pages = loader.load(filtered(9, 0));

        verify(logDao).findFiltered(PROVIDER, DEMO, OUTCOME, REFERENCE, FROM, TO, 50, PAGE_SIZE);
        assertThat(pages.dhdr().page()).isEqualTo(1);
    }

    @Test
    @DisplayName("should not read DHDR rows when none match")
    void shouldSkipDhdrFind_whenTotalZero() {
        when(logDao.countFiltered(any(), any(), any(), any(), any(), any())).thenReturn(0L);

        DhdrTransactionLogPages pages = loader.load(filtered(3, 0));

        verify(logDao, never()).findFiltered(any(), any(), any(), any(), any(), any(), anyInt(), anyInt());
        assertThat(pages.dhdr().rows()).isEmpty();
        assertThat(pages.dhdr().page()).isZero();
    }

    @Test
    @DisplayName("should read the Context Management list on its own page and without the outcome filter")
    void shouldReadCmsList_withoutOutcome() {
        List<CmsContextLog> rows = List.of(cmsRow(5, null));
        when(cmsLogLoader.page(PROVIDER, DEMO, REFERENCE, FROM, TO, 4, PAGE_SIZE))
                .thenReturn(new CmsLogPage(rows, 175, 3));

        DhdrTransactionLogPages pages = loader.load(filtered(0, 4));

        verify(cmsLogLoader).page(PROVIDER, DEMO, REFERENCE, FROM, TO, 4, PAGE_SIZE);
        assertThat(pages.cms().rows()).containsExactlyElementsOf(rows);
        assertThat(pages.cms().total()).isEqualTo(175);
        assertThat(pages.cms().page()).isEqualTo(3);
        assertThat(pages.cms().pageSize()).isEqualTo(PAGE_SIZE);
    }

    @Test
    @DisplayName("should pass no bounds and no filters when none are given")
    void shouldPassNulls_whenUnfiltered() {
        loader.load(unfiltered());

        verify(logDao).countFiltered(null, null, null, null, null, null);
        verify(cmsLogLoader).page(null, null, null, null, null, 0, PAGE_SIZE);
    }

    @Test
    @DisplayName("should read the names of the users of both lists in one call")
    void shouldReadUserNames_fromBothLists() {
        when(logDao.countFiltered(any(), any(), any(), any(), any(), any())).thenReturn(3L);
        when(logDao.findFiltered(any(), any(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(List.of(dhdrRow(1, "999998"), dhdrRow(2, "999997"), dhdrRow(3, null)));
        when(cmsLogLoader.page(any(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new CmsLogPage(List.of(cmsRow(4, "999996"), cmsRow(5, "999998")), 2, 0));
        when(providerDao.getProviders(any(String[].class))).thenReturn(List.of(
                provider("999998", " FAKE-Doctor ", " FAKE-Provider"),
                provider("999997", null, "FAKE-Other"),
                provider("999996", " ", null),
                provider(null, "FAKE-Nobody", "FAKE-Nobody")));

        DhdrTransactionLogPages pages = loader.load(unfiltered());

        ArgumentCaptor<String[]> asked = ArgumentCaptor.forClass(String[].class);
        verify(providerDao).getProviders(asked.capture());
        assertThat(asked.getValue()).containsExactly("999998", "999997", "999996");
        assertThat(pages.userNames()).containsOnly(
                entry("999998", "FAKE-Doctor FAKE-Provider"),
                entry("999997", "FAKE-Other"));
    }

    @Test
    @DisplayName("should not look up users when both lists are empty")
    void shouldSkipProviderLookup_whenBothListsEmpty() {
        DhdrTransactionLogPages pages = loader.load(filtered(0, 0));

        verifyNoInteractions(providerDao);
        assertThat(pages.userNames()).isEmpty();
    }

    @Test
    @DisplayName("should not look up users when no listed row names one")
    void shouldSkipProviderLookup_whenRowsHaveNoUser() {
        when(logDao.countFiltered(any(), any(), any(), any(), any(), any())).thenReturn(1L);
        when(logDao.findFiltered(any(), any(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(List.of(dhdrRow(1, null)));

        loader.load(unfiltered());

        verifyNoInteractions(providerDao);
    }

    @Test
    @DisplayName("should refuse a missing command")
    void shouldRefuse_whenCommandMissing() {
        assertThatThrownBy(() -> loader.load(null)).isInstanceOf(NullPointerException.class);
        verifyNoInteractions(logDao, cmsLogLoader, providerDao);
    }
}
