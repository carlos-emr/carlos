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
package io.github.carlos_emr.carlos.lab.ca.all.upload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * HL7 upload routing with Provider Linking Rules on and off (issue #3971).
 */
@Tag("unit")
@Tag("lab")
@DisplayName("MessageUploader provider routing")
class MessageUploaderProviderRoutingUnitTest extends CarlosUnitTestBase {

    private ProviderLabRouting routing;
    private MrpRoutingService mrpRouting;

    @BeforeEach
    void setUp() {
        // MessageUploader resolves these in its static initializer.
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(RecycleBinDao.class);
        createAndRegisterMock(Hl7TextInfoDao.class);
        createAndRegisterMock(Hl7TextMessageDao.class);
        createAndRegisterMock(MeasurementsExtDao.class);
        createAndRegisterMock(MeasurementDao.class);
        createAndRegisterMock(FileUploadCheckDao.class);
        createAndRegisterMock(DemographicManager.class);
        routing = mock(ProviderLabRouting.class);
        mrpRouting = mock(MrpRoutingService.class);
        // Matched providers reach an active inbox unless a test says otherwise; FAKE-INACTIVE-* numbers
        // are deactivated with no forwarding rule, FAKE-FORWARDING-* are deactivated but forward to
        // an active covering provider.
        when(mrpRouting.reachesActiveInbox(anyString(), eq("HL7")))
                .thenAnswer(call -> !((String) call.getArgument(0)).startsWith("FAKE-INACTIVE"));
    }

    private static Set<String> providers(String... providerNos) {
        return new LinkedHashSet<>(List.of(providerNos));
    }

    @Test
    @DisplayName("should route only to the ordering providers when the rules are off")
    void shouldRouteOnlyToOrderingProviders_whenRulesAreOff() throws Exception {
        MessageUploader.routeToProviders("555", providers("201", "202"), "101", routing, mrpRouting, "999998");

        InOrder order = inOrder(routing);
        order.verify(routing).route("555", "201", "HL7");
        order.verify(routing).route("555", "202", "HL7");
        verifyNoMoreInteractions(routing);
        verify(mrpRouting, never()).routeUploadedLabToMrp(anyString(), any());
    }

    @Test
    @DisplayName("should also route to the MRP and audit it when the rules are on")
    void shouldAlsoRouteToMrp_whenRulesAreOn() throws Exception {
        when(mrpRouting.shouldRouteUploadToMrp("101")).thenReturn(true);

        MessageUploader.routeToProviders("555", providers("201"), "101", routing, mrpRouting, "999998");

        verify(routing).route("555", "201", "HL7");
        verify(routing, never()).route("555", "101", "HL7");
        verify(mrpRouting).routeUploadedLabToMrp("555", "999998");
    }

    @Test
    @DisplayName("should not route or audit twice when the MRP ordered the test")
    void shouldNotRouteTwice_whenMrpIsOrderingProvider() throws Exception {
        when(mrpRouting.shouldRouteUploadToMrp("101")).thenReturn(true);

        MessageUploader.routeToProviders("555", providers("101", "201"), "101", routing, mrpRouting, null);

        verify(routing).route("555", "101", "HL7");
        verify(routing).route("555", "201", "HL7");
        verifyNoMoreInteractions(routing);
        verify(mrpRouting, never()).routeUploadedLabToMrp(anyString(), any());
    }

    @Test
    @DisplayName("should skip the MRP when the rules decline it")
    void shouldSkipMrp_whenRulesDeclineIt() throws Exception {
        when(mrpRouting.shouldRouteUploadToMrp("0")).thenReturn(false);

        MessageUploader.routeToProviders("555", providers("201"), "0", routing, mrpRouting, null);

        verify(routing).route("555", "201", "HL7");
        verifyNoMoreInteractions(routing);
    }

    @Test
    @DisplayName("should keep the unmatched fallback to the MRP whatever the rules say")
    void shouldFallBackToMrp_whenNoProviderMatched() throws Exception {
        when(mrpRouting.routeUploadedFallbackToMrp("555", null)).thenReturn(true);
        MessageUploader.routeToProviders("555", providers(), "101", routing, mrpRouting, null);

        verify(mrpRouting).routeUploadedFallbackToMrp("555", null);
        verifyNoMoreInteractions(routing);
        verify(mrpRouting, never()).shouldRouteUploadToMrp(anyString());
    }

    @Test
    @DisplayName("should keep the unassigned inbox when neither a provider nor a patient matched")
    void shouldRouteToUnassigned_whenNothingMatched() throws Exception {
        MessageUploader.routeToProviders("555", providers(), "0", routing, mrpRouting, null);

        verify(routing).route("555", "0", "HL7");
        verifyNoMoreInteractions(routing);
    }
    @Test
    void shouldKeepUnassignedQueue_whenFallbackMrpIsInactive() throws Exception {
        MessageUploader.routeToProviders("555", providers(), "101", routing, mrpRouting, null);
        verify(routing).route("555", "0", "HL7");
        verifyNoMoreInteractions(routing);
    }

    @Test
    @DisplayName("should fall back to the MRP when every matched provider is inactive")
    void shouldFallBackToMrp_whenEveryMatchedProviderIsInactive() throws Exception {
        when(mrpRouting.routeUploadedFallbackToMrp("555", "999998")).thenReturn(true);

        MessageUploader.routeToProviders("555", providers("FAKE-INACTIVE-1"), "101", routing, mrpRouting, "999998");

        verify(routing, never()).route("555", "FAKE-INACTIVE-1", "HL7");
        verify(mrpRouting).routeUploadedFallbackToMrp("555", "999998");
        verifyNoMoreInteractions(routing);
    }

    @Test
    @DisplayName("should route to the unassigned inbox when the only match is inactive and no MRP is routable")
    void shouldRouteToUnassigned_whenOnlyMatchIsInactiveAndNoPatientMatched() throws Exception {
        MessageUploader.routeToProviders("555", providers("FAKE-INACTIVE-1"), "0", routing, mrpRouting, null);

        verify(routing).route("555", "0", "HL7");
        verifyNoMoreInteractions(routing);
    }

    @Test
    @DisplayName("should route only to the active providers when active and inactive providers matched")
    void shouldRouteOnlyToActiveProviders_whenSomeMatchesAreInactive() throws Exception {
        MessageUploader.routeToProviders("555", providers("FAKE-INACTIVE-1", "201"), "101", routing, mrpRouting, null);

        verify(routing).route("555", "201", "HL7");
        verifyNoMoreInteractions(routing);
        verify(mrpRouting, never()).routeUploadedFallbackToMrp(anyString(), any());
    }

    @Test
    @DisplayName("should route to an inactive provider whose forwarding rule reaches an active provider")
    void shouldRouteToInactiveProvider_whenTheyForwardToAnActiveProvider() throws Exception {
        MessageUploader.routeToProviders("555", providers("FAKE-FORWARDING-1"), "101", routing, mrpRouting, "999998");

        // The router applies the forwarding rule; the MRP fallback is not needed.
        verify(routing).route("555", "FAKE-FORWARDING-1", "HL7");
        verifyNoMoreInteractions(routing);
        verify(mrpRouting, never()).routeUploadedFallbackToMrp(anyString(), any());
    }

    @Test
    @DisplayName("should keep a forwarding inactive provider beside an active one and drop one with no rule")
    void shouldKeepForwardingProvider_whenMatchedBesideActiveAndUnforwardedProviders() throws Exception {
        MessageUploader.routeToProviders("555", providers("FAKE-INACTIVE-1", "FAKE-FORWARDING-1", "201"), "101",
                routing, mrpRouting, null);

        InOrder order = inOrder(routing);
        order.verify(routing).route("555", "FAKE-FORWARDING-1", "HL7");
        order.verify(routing).route("555", "201", "HL7");
        verifyNoMoreInteractions(routing);
        verify(mrpRouting, never()).routeUploadedFallbackToMrp(anyString(), any());
    }

    private static Hl7TextInfo labelled(String label) {
        Hl7TextInfo info = new Hl7TextInfo();
        info.setLabel(label);
        return info;
    }

    @Test
    void shouldCarryPreviousManualLabel_whenIncomingLabelIsBlank() {
        assertThat(MessageUploader.mergeLabLabels(List.of(labelled("Review with patient")), "  "))
                .isEqualTo("Review with patient");
        assertThat(MessageUploader.mergeLabLabels(List.of(labelled("Review with patient")), null))
                .isEqualTo("Review with patient");
    }

    @Test
    void shouldPreserveDistinctWholeLabels_whenIncomingTokenMatchesOnlySubstring() {
        assertThat(MessageUploader.mergeLabLabels(List.of(labelled("SALT | ALT follow-up | A+B")), "ALT | A+B"))
                .isEqualTo("SALT | ALT follow-up | ALT | A+B");
    }

    @Test
    void shouldDeduplicateWholeLabels_whenSeveralVersionsCarryTheSamePanels() {
        assertThat(MessageUploader.mergeLabLabels(
                List.of(labelled("Original | ALT"), labelled("Older | AST | ALT")), " ALT | New | ALT "))
                .isEqualTo("Older | AST | Original | ALT | New");
    }

    @Test
    void shouldHandleMissingLabels_whenNoVersionHasALabel() {
        assertThat(MessageUploader.mergeLabLabels(null, null)).isEmpty();
        assertThat(MessageUploader.mergeLabLabels(List.of(labelled(null), labelled(" | ")), " ")).isEmpty();
        assertThat(MessageUploader.mergeLabLabels(null, " AST | ALT ")).isEqualTo("AST | ALT");
    }

    private static MessageUploader uploader(ProviderDao providers) {
        return new MessageUploader(
                mock(PatientLabRoutingDao.class),
                mock(ProviderLabRoutingDao.class),
                mock(RecycleBinDao.class),
                mock(Hl7TextInfoDao.class),
                mock(Hl7TextMessageDao.class),
                mock(MeasurementsExtDao.class),
                mock(MeasurementDao.class),
                mock(FileUploadCheckDao.class),
                mock(DemographicManager.class),
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao.class),
                mock(MrpRoutingService.class),
                providers,
                mock(io.github.carlos_emr.carlos.commn.dao.LabRoutingLookupDao.class),
                mock(org.springframework.transaction.PlatformTransactionManager.class),
                mock(io.github.carlos_emr.carlos.utility.OscarAuditLogger.class));
    }

    @Test
    void shouldResolveEachSpireRecipientSeparately_whenNamesIncludeTitlesAndDegrees() {
        var providers = mock(ProviderDao.class);
        Provider first = new Provider();
        first.setProviderNo("101");
        first.setFirstName("Alice");
        Provider second = new Provider();
        second.setProviderNo("102");
        second.setFirstName("Bob");
        when(providers.getProviderLikeFirstLastName("%Alice%", "First")).thenReturn(List.of(first));
        when(providers.getProviderLikeFirstLastName("%Bob%", "Second")).thenReturn(List.of(second));

        var uploader = uploader(providers);
        assertThat(uploader.findProvidersForSpireLab(null)).isEmpty();
        assertThat(uploader.findProvidersForSpireLab(List.of(
                "Dr. Alice A First MD, Dr Bob Second M.D.", "Alice First"))).containsExactly("101", "102");
        verify(providers, never()).getProviderLikeFirstLastName("%Alice%", "Second");
    }

    @Test
    void shouldUseTheLegacyTitleLookupOnlyForAUniqueProvider_whenSpireNamesHaveNoDirectMatch() {
        var dao = mock(ProviderDao.class);
        Provider recipient = new Provider();
        recipient.setProviderNo("101");
        Provider another = new Provider();
        another.setProviderNo("102");
        when(dao.getProviderLikeFirstLastName("dr Alice", "First")).thenReturn(List.of(recipient));
        when(dao.getProviderLikeFirstLastName("dr Bob", "Second")).thenReturn(List.of(recipient, another));

        var names = java.util.Arrays.asList(null, "Dr. Alice First MD, Bob Second, Dr.");
        assertThat(uploader(dao).findProvidersForSpireLab(names)).containsExactly("101");
        verify(dao).getProviderLikeFirstLastName("dr Bob", "Second");
    }
}
