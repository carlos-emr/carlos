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
package io.github.carlos_emr.carlos.hospitalReportManager.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.dao.IncomingLabRulesDao;
import io.github.carlos_emr.carlos.commn.model.IncomingLabRules;
import io.github.carlos_emr.carlos.commn.model.IncomingLabRulesType;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;

@Tag("unit")
@Tag("hrm")
@DisplayName("HrmProviderRoutingService")
class HrmProviderRoutingServiceUnitTest {

    private static final int REPORT = 7;

    private HRMDocumentToProviderDao routingDao;
    private IncomingLabRulesDao rulesDao;
    private HrmProviderRoutingService service;

    @BeforeEach
    void setUp() {
        routingDao = mock(HRMDocumentToProviderDao.class);
        rulesDao = mock(IncomingLabRulesDao.class);
        service = new HrmProviderRoutingService(routingDao, rulesDao, mock(HRMDocumentDao.class));
    }

    private static HRMDocumentToProvider routing(String providerNo) {
        HRMDocumentToProvider row = new HRMDocumentToProvider();
        row.setHrmDocumentId(REPORT);
        row.setProviderNo(providerNo);
        row.setSignedOff(0);
        return row;
    }

    private static IncomingLabRules rule(String forwardTo, String... types) {
        IncomingLabRules rule = new IncomingLabRules();
        rule.setFrwdProviderNo(forwardTo);
        ArrayList<IncomingLabRulesType> forwardTypes = new ArrayList<>();
        for (String type : types) {
            IncomingLabRulesType forwardType = new IncomingLabRulesType();
            forwardType.setType(type);
            forwardTypes.add(forwardType);
        }
        rule.setForwardTypes(forwardTypes);
        return rule;
    }

    @Test
    @DisplayName("should add an unsigned routing row for a provider not yet routed")
    void shouldAddUnsignedRoutingRow_whenProviderIsNotRouted() {
        assertThat(service.assignProvider(REPORT, "101", null)).isTrue();

        verify(routingDao).persist(argThat((HRMDocumentToProvider row) -> row.getHrmDocumentId() == REPORT
                && "101".equals(row.getProviderNo()) && row.getSignedOff() == 0));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    @DisplayName("should refuse a blank provider before reading or writing anything")
    void shouldRefuseBeforeAnyWrite_whenProviderIsBlank(String providerNo) {
        // A row for no provider is in nobody's inbox, and the assignment would still delete the
        // unclaimed rows: the report would leave every inbox. A patient without an MRP reaches
        // this through "send to MRP".
        assertThatThrownBy(() -> service.assignProvider(REPORT, providerNo, null))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(routingDao, rulesDao);
    }

    @Test
    @DisplayName("should not add a second row for a provider already routed")
    void shouldNotDuplicateRouting_whenProviderIsAlreadyRouted() {
        when(routingDao.findByHrmDocumentIdAndProviderNoList(REPORT, "101")).thenReturn(List.of(routing("101")));

        assertThat(service.assignProvider(REPORT, "101", null)).isFalse();

        verify(routingDao, never()).persist(any());
        verify(routingDao, never()).merge(any());
    }

    @Test
    @DisplayName("should apply only the provider's HRM forwarding rules, once each")
    void shouldApplyHrmForwardingRules_forEachForwardProviderOnce() {
        when(rulesDao.findCurrentByProviderNo("101")).thenReturn(List.of(
                rule("202", "HL7", "HRM"),
                rule("303", "HL7", "DOC"),
                rule("404", "HRM")));
        when(routingDao.findByHrmDocumentIdAndProviderNoList(REPORT, "404")).thenReturn(List.of(routing("404")));

        service.assignProvider(REPORT, "101", null);

        verify(routingDao).persist(argThat((HRMDocumentToProvider row) -> "101".equals(row.getProviderNo())));
        verify(routingDao).persist(argThat((HRMDocumentToProvider row) -> "202".equals(row.getProviderNo())));
        verify(routingDao, never()).persist(argThat((HRMDocumentToProvider row) -> "303".equals(row.getProviderNo())));
        verify(routingDao, never()).persist(argThat((HRMDocumentToProvider row) -> "404".equals(row.getProviderNo())));
        // One hop only: the forwarded provider's own rules are not followed.
        verify(rulesDao, never()).findCurrentByProviderNo("202");
    }

    @Test
    @DisplayName("should delete every unclaimed (-1) row in bulk once a provider holds the report")
    void shouldBulkDeleteUnclaimedRows_whenProviderIsAssigned() {
        // Bulk, not EntityManager.remove(): the caller's report lock has these rows loaded in
        // HRMDocument.matchedProviders, and removing one of them fails the next flush.
        service.assignProvider(REPORT, "101", null);

        verify(routingDao).deleteByHrmDocumentIdAndProviderNo(REPORT, "-1");
        verify(routingDao, never()).remove(any(HRMDocumentToProvider.class));
    }

    @Test
    @DisplayName("should tolerate a DAO that answers null lists")
    void shouldTolerateNullLists_fromLegacyDao() {
        when(routingDao.findByHrmDocumentIdAndProviderNoList(anyInt(), anyString())).thenReturn(null);
        when(rulesDao.findCurrentByProviderNo("101")).thenReturn(null);

        assertThat(service.assignProvider(REPORT, "101", null)).isTrue();

        verify(routingDao).persist(any(HRMDocumentToProvider.class));
        verify(routingDao, never()).findByHrmDocumentIdAndProviderNo(eq(REPORT), anyString());
    }

    // Sign-off: shared by the HRM viewer's "Sign-Off" and the Inbox's bulk "File" (issue #6990).

    private static final Date SIGNED_AT = new Date(1_797_000_000_000L);

    @Test
    @DisplayName("should sign off every row the provider holds for the report and count those that were unsigned")
    void shouldSignOffEveryRowOfTheProvider_whenSeveralExist() {
        HRMDocumentToProvider unsigned = routing("101");
        HRMDocumentToProvider alreadySigned = routing("101");
        alreadySigned.setSignedOff(1);
        when(routingDao.findByHrmDocumentIdAndProviderNoList(REPORT, "101")).thenReturn(List.of(unsigned, alreadySigned));

        assertThat(service.setSignedOff(REPORT, "101", 1, SIGNED_AT)).isEqualTo(1);

        for (HRMDocumentToProvider row : List.of(unsigned, alreadySigned)) {
            assertThat(row.getSignedOff()).isEqualTo(1);
            assertThat(row.getSignedOffTimestamp()).isEqualTo(SIGNED_AT);
            verify(routingDao).refresh(row);
            verify(routingDao).merge(row);
        }
        verify(routingDao, never()).persist(any());
    }

    @Test
    @DisplayName("should claim the unclaimed (-1) rows for a provider who has no row of their own")
    void shouldClaimUnclaimedRows_whenProviderHasNone() {
        HRMDocumentToProvider unclaimed = routing("-1");
        when(routingDao.findByHrmDocumentIdAndProviderNoList(REPORT, "-1")).thenReturn(List.of(unclaimed));

        assertThat(service.setSignedOff(REPORT, "101", 1, SIGNED_AT)).isEqualTo(1);

        assertThat(unclaimed.getProviderNo()).isEqualTo("101");
        assertThat(unclaimed.getSignedOff()).isEqualTo(1);
        verify(routingDao).merge(unclaimed);
        verify(routingDao, never()).persist(any());
    }

    @Test
    @DisplayName("should create a signed-off row, counted as no inbox change, when the report has no row to update")
    void shouldCreateSignedOffRow_whenReportHasNoRowForProvider() {
        assertThat(service.setSignedOff(REPORT, "101", 1, SIGNED_AT)).isZero();

        verify(routingDao).persist(argThat((HRMDocumentToProvider row) -> row.getHrmDocumentId() == REPORT
                && "101".equals(row.getProviderNo()) && row.getSignedOff() == 1
                && SIGNED_AT.equals(row.getSignedOffTimestamp())));
        verify(routingDao, never()).merge(any());
    }

    @Test
    @DisplayName("should create the signed-off row when the DAO answers null for both lookups")
    void shouldCreateSignedOffRow_whenLegacyDaoAnswersNullLists() {
        when(routingDao.findByHrmDocumentIdAndProviderNoList(anyInt(), anyString())).thenReturn(null);

        assertThat(service.setSignedOff(REPORT, "101", 1, SIGNED_AT)).isZero();

        verify(routingDao).findByHrmDocumentIdAndProviderNoList(REPORT, "-1");
        verify(routingDao).persist(argThat((HRMDocumentToProvider row) -> row.getHrmDocumentId() == REPORT
                && "101".equals(row.getProviderNo()) && row.getSignedOff() == 1));
        verify(routingDao, never()).merge(any());
    }

    @Test
    @DisplayName("should not count a row whose stored state is NULL: the inbox never listed it")
    void shouldNotCountRow_whenItsStoredStateIsNull() {
        HRMDocumentToProvider legacy = routing("101");
        legacy.setSignedOff(null);
        when(routingDao.findByHrmDocumentIdAndProviderNoList(REPORT, "101")).thenReturn(List.of(legacy));

        assertThat(service.setSignedOff(REPORT, "101", 1, SIGNED_AT)).isZero();

        assertThat(legacy.getSignedOff()).isEqualTo(1);
    }

    @Test
    @DisplayName("should count nothing when a sign-off is withdrawn")
    void shouldCountNothing_whenSignOffIsWithdrawn() {
        HRMDocumentToProvider signed = routing("101");
        signed.setSignedOff(1);
        when(routingDao.findByHrmDocumentIdAndProviderNoList(REPORT, "101")).thenReturn(List.of(signed));

        assertThat(service.setSignedOff(REPORT, "101", 0, SIGNED_AT)).isZero();

        assertThat(signed.getSignedOff()).isZero();
        verify(routingDao).merge(signed);
    }

    @Test
    @DisplayName("should refuse a state the inbox cannot show, before reading or writing anything")
    void shouldRefuseBeforeAnyRead_whenStateIsNeitherZeroNorOne() {
        // The DAO treats 2 as "any", so a row stored as 2 matches neither inbox view.
        assertThatThrownBy(() -> service.setSignedOff(REPORT, "101", 2, SIGNED_AT))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(routingDao);
    }
}
