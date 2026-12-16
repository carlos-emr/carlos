/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.patientportal.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.PortalBookingOffer;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Offers get opaque ids, a retried prompt gets the same times, and replacements never exceed 8 on offer (#3850). */
@Tag("unit")
@Tag("patient-portal")
class PortalBookingOfferServiceUnitTest {
    private static final ZoneId ZONE = ZoneId.of("America/Toronto");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-10-08T16:00:00Z"), ZONE);
    private static final PortalBookingSettings SETTINGS = new PortalBookingSettings(
            Set.of('B'), 24, "phone", "main", true, 60);
    private static final LocalDate FROM = LocalDate.of(2026, 10, 19);

    private final PortalBookingOfferDao offers = mock(PortalBookingOfferDao.class);
    private final PortalOfferedSlotLoader loader = mock(PortalOfferedSlotLoader.class);
    private final io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao providers =
            mock(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class);
    private final PortalBookingOfferService service = new PortalBookingOfferService(offers, loader, providers, CLOCK);

    @org.junit.jupiter.api.BeforeEach
    void activeProvider() {
        io.github.carlos_emr.carlos.commn.model.Provider provider = new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setStatus("1");
        when(providers.getProvider("101")).thenReturn(provider);
    }

    @Test
    void shouldRefuse_whenTheProviderIsUnknownOrInactive() {
        when(offers.findByOperation("operation-1")).thenReturn(List.of());
        assertThatThrownBy(() -> service.offer("operation-1", 123, "999", FROM, FROM, 4, "999998", SETTINGS))
                .isInstanceOf(IllegalArgumentException.class);
        io.github.carlos_emr.carlos.commn.model.Provider gone = new io.github.carlos_emr.carlos.commn.model.Provider();
        gone.setStatus("0");
        when(providers.getProvider("102")).thenReturn(gone);
        assertThatThrownBy(() -> service.offer("operation-1", 123, "102", FROM, FROM, 4, "999998", SETTINGS))
                .isInstanceOf(IllegalArgumentException.class);
        verify(loader, never()).load(any(), any(), any(), anyInt(), anySet(), any(), any());
    }

    private static io.github.carlos_emr.carlos.commn.model.Provider provider(String number, String status,
            String last, String first) {
        io.github.carlos_emr.carlos.commn.model.Provider provider = new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setProviderNo(number);
        provider.setStatus(status);
        provider.setLastName(last);
        provider.setFirstName(first);
        return provider;
    }

    @Test
    void shouldListOnlyProvidersWithOpenTime_byNameForTheDialog() {
        when(providers.getActiveProviders(true)).thenReturn(List.of(
                provider("102", "1", "Zeta", "Zoe"),
                provider("101", "1", "Alpha", "Ann"),
                provider("103", "1", "Beta", "Bo")));
        // One bulk question for every candidate (not one per provider): 102, 101 and 103 asked together.
        when(loader.providersWithOpenTime(eq(List.of("102", "101", "103")), eq(FROM), eq(FROM.plusDays(13)),
                eq(SETTINGS), any())).thenReturn(Set.of("101", "102"));
        assertThat(service.offerableProviders(FROM, FROM.plusDays(13), SETTINGS))
                .containsExactly(new PortalBookingOfferService.OfferableProvider("101", "Alpha, Ann"),
                        new PortalBookingOfferService.OfferableProvider("102", "Zeta, Zoe"));
    }

    @Test
    void shouldLeaveOutAnInactiveProviderOrANumberTheActionWouldRefuse() {
        when(providers.getActiveProviders(true)).thenReturn(List.of(
                provider("101", "0", "Gone", "Gail"),
                provider("1234567", "1", "Toolong", "Tia"),
                provider("1 2", "1", "Spaced", "Sam"),
                provider(null, "1", "Nameless", "Nan")));
        when(loader.providersWithOpenTime(any(), any(), any(), any(), any()))
                .thenReturn(Set.of("101", "1234567", "1 2"));
        assertThat(service.offerableProviders(FROM, FROM.plusDays(13), SETTINGS)).isEmpty();
        // None of them is a candidate, so none is asked about.
        verify(loader).providersWithOpenTime(eq(List.of()), any(), any(), any(), any());
    }

    @Test
    void shouldAskOnceForAllProviders_whenTheCalendarIsMostlyEmpty() {
        // 50 active providers, none with a schedule in the window: one question, not fifty.
        List<io.github.carlos_emr.carlos.commn.model.Provider> fifty = new ArrayList<>();
        for (int number = 100; number < 150; number++) {
            fifty.add(provider(String.valueOf(number), "1", "Provider" + number, "Fake"));
        }
        when(providers.getActiveProviders(true)).thenReturn(fifty);
        when(loader.providersWithOpenTime(any(), any(), any(), any(), any())).thenReturn(Set.of());
        assertThat(service.offerableProviders(FROM, FROM.plusDays(91), SETTINGS)).isEmpty();
        verify(loader, org.mockito.Mockito.times(1)).providersWithOpenTime(any(), any(), any(), any(), any());
        verify(loader, never()).hasOpenTime(any(), any(), any(), any(), any());
    }

    @Test
    void shouldShowTheNumberWhenAProviderHasNoName_andReadNothingWhenNoCodesAreChosen() {
        when(providers.getActiveProviders(true)).thenReturn(List.of(provider("101", "1", " ", null)));
        when(loader.providersWithOpenTime(any(), any(), any(), any(), any())).thenReturn(Set.of("101"));
        assertThat(service.offerableProviders(FROM, FROM, SETTINGS)).extracting(
                PortalBookingOfferService.OfferableProvider::name).containsExactly("101");
        PortalBookingSettings none = new PortalBookingSettings(Set.of(), 24, "phone", "main", false, 60);
        assertThat(service.offerableProviders(FROM, FROM, none)).isEmpty();
        verify(providers, org.mockito.Mockito.times(1)).getActiveProviders(true);
    }

    @Test
    void shouldKeepReplacementsInsideAYear_forARefusedTimeFarAhead() {
        PortalBookingOffer refused = stored("slot-a", 123, 19, 9);
        refused.setStartTime(Date.from(ZonedDateTime.of(2027, 10, 1, 9, 0, 0, 0, ZONE).toInstant()));
        when(offers.findReplacements("operation-1", 11)).thenReturn(List.of());
        when(offers.findOpenForOperation(eq("operation-1"), any())).thenReturn(List.of());
        service.replacementsFor(refused, 7, 11, SETTINGS);
        ArgumentCaptor<LocalDate> from = ArgumentCaptor.forClass(LocalDate.class);
        ArgumentCaptor<LocalDate> to = ArgumentCaptor.forClass(LocalDate.class);
        verify(loader).load(eq("101"), from.capture(), to.capture(), eq(3), anySet(), eq(SETTINGS), any());
        // Near the refused time, not from today: a week before it, cut at a year from today.
        assertThat(from.getValue()).isEqualTo(LocalDate.of(2027, 9, 24));
        assertThat(to.getValue()).isEqualTo(LocalDate.of(2026, 10, 8).plusDays(PortalBookingOfferService.MAX_DAYS_AHEAD));
    }

    private static PortalOfferedSlotLoader.OpenTime time(int day, int hour) {
        return new PortalOfferedSlotLoader.OpenTime("101", ZonedDateTime.of(2026, 10, day, hour, 0, 0, 0, ZONE), 15, 'B');
    }

    private static PortalBookingOffer stored(String slotId, int demographicNo, int day, int hour) {
        PortalBookingOffer offer = new PortalBookingOffer();
        offer.setSlotId(slotId);
        offer.setDemographicNo(demographicNo);
        offer.setProviderNo("101");
        offer.setOperationId("operation-1");
        offer.setPromptId(7L);
        offer.setOfferedBy("999998");
        offer.setStartTime(Date.from(ZonedDateTime.of(2026, 10, day, hour, 0, 0, 0, ZONE).toInstant()));
        offer.setDurationMinutes(15);
        offer.setStatus(PortalBookingOffer.OFFERED);
        return offer;
    }

    @Test
    void shouldRecordOpaqueOffers_whenOfferingFreshTimes() {
        when(offers.findByOperation("operation-1")).thenReturn(List.of());
        when(loader.load(eq("101"), eq(FROM), eq(FROM.plusDays(13)), eq(4), anySet(), eq(SETTINGS), any()))
                .thenReturn(List.of(time(19, 9), time(20, 14)));
        var slots = service.offer("operation-1", 123, "101", FROM, FROM.plusDays(13), 4, "999998", SETTINGS);
        assertThat(slots).hasSize(2);
        assertThat(slots).allSatisfy(slot -> {
            // 32 random URL-safe characters: nothing readable about the provider, patient or time.
            assertThat(slot.slotId()).matches("[A-Za-z0-9_-]{32}");
            assertThat(slot.visitMode()).isEqualTo("phone");
            assertThat(slot.locationCode()).isEqualTo("main");
        });
        assertThat(slots.get(0).slotId()).isNotEqualTo(slots.get(1).slotId());
        assertThat(slots.get(0).startsAt().toString()).isEqualTo("2026-10-19T09:00-04:00");
        ArgumentCaptor<PortalBookingOffer> saved = ArgumentCaptor.forClass(PortalBookingOffer.class);
        verify(offers, org.mockito.Mockito.times(2)).persist(saved.capture());
        assertThat(saved.getAllValues()).allSatisfy(offer -> {
            assertThat(offer.getDemographicNo()).isEqualTo(123);
            assertThat(offer.getProviderNo()).isEqualTo("101");
            assertThat(offer.getOfferedBy()).isEqualTo("999998");
            assertThat(offer.getStatus()).isEqualTo(PortalBookingOffer.OFFERED);
            assertThat(offer.getChoiceId()).isNull();
        });
    }

    @Test
    void shouldResendTheSameTimes_whenThePromptIsRetried() {
        when(offers.findByOperation("operation-1")).thenReturn(List.of(stored("slot-a", 123, 19, 9)));
        var slots = service.offer("operation-1", 123, "101", FROM, FROM.plusDays(13), 4, "999998", SETTINGS);
        assertThat(slots).extracting(slot -> slot.slotId()).containsExactly("slot-a");
        verify(loader, never()).load(any(), any(), any(), anyInt(), anySet(), any(), any());
        verify(offers, never()).persist(any());
    }

    @Test
    void shouldRefuse_whenTheOperationWasUsedForAnotherPatient() {
        when(offers.findByOperation("operation-1")).thenReturn(List.of(stored("slot-a", 456, 19, 9)));
        assertThatThrownBy(() -> service.offer("operation-1", 123, "101", FROM, FROM, 4, "999998", SETTINGS))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldKeepAtMostEightOnOffer_whenReplacingARefusedPick() {
        PortalBookingOffer refused = stored("slot-a", 123, 19, 9);
        List<PortalBookingOffer> stillOpen = new ArrayList<>();
        for (int index = 0; index < 6; index++) {
            stillOpen.add(stored("open-" + index, 123, 21 + index, 10));
        }
        when(offers.findReplacements("operation-1", 11)).thenReturn(List.of());
        when(offers.findOpenForOperation(eq("operation-1"), any())).thenReturn(stillOpen);
        when(loader.load(eq("101"), any(), any(), eq(2), anySet(), eq(SETTINGS), any()))
                .thenReturn(List.of(time(20, 9), time(20, 14)));
        var replacements = service.replacementsFor(refused, 7, 11, SETTINGS);
        assertThat(replacements).hasSize(2);
        ArgumentCaptor<PortalBookingOffer> saved = ArgumentCaptor.forClass(PortalBookingOffer.class);
        verify(offers, org.mockito.Mockito.times(2)).persist(saved.capture());
        // Each replacement remembers the refused pick, so a retried report sends the same ones.
        assertThat(saved.getAllValues()).allSatisfy(offer -> {
            assertThat(offer.getChoiceId()).isEqualTo(11L);
            assertThat(offer.getPromptId()).isEqualTo(7L);
            // The booking-sync job offers these, not the staff member who sent the prompt.
            assertThat(offer.getOfferedBy()).isEqualTo("-1");
        });
        verify(providers, never()).getProvider(any());
    }

    /** Phone is the clinic default; video and in person are also enabled for a request. */
    private static final PortalBookingSettings SEVERAL_MODES = new PortalBookingSettings(
            Set.of('B'), 24, "phone", "main", true, 60, List.of("video", "in_person"));

    @Test
    void shouldStoreTheChosenVisitModeWithEachOffer_andShowIt() {
        when(offers.findByOperation("operation-1")).thenReturn(List.of());
        when(loader.load(eq("101"), eq(FROM), eq(FROM.plusDays(13)), eq(4), anySet(), eq(SEVERAL_MODES), any()))
                .thenReturn(List.of(time(19, 9), time(20, 14)));
        var slots = service.offer("operation-1", 123, "101", FROM, FROM.plusDays(13), 4, "999998", SEVERAL_MODES,
                "video");
        // The clinic default is phone; these times are offered as video, and say so.
        assertThat(slots).extracting(slot -> slot.visitMode()).containsExactly("video", "video");
        ArgumentCaptor<PortalBookingOffer> saved = ArgumentCaptor.forClass(PortalBookingOffer.class);
        verify(offers, org.mockito.Mockito.times(2)).persist(saved.capture());
        assertThat(saved.getAllValues()).extracting(PortalBookingOffer::getVisitMode)
                .containsExactly("video", "video");
    }

    @Test
    void shouldStoreTheClinicDefaultMode_whenNoneIsChosen_soALaterChangeOfTheDefaultCannotMoveIt() {
        when(offers.findByOperation("operation-1")).thenReturn(List.of());
        when(loader.load(eq("101"), eq(FROM), eq(FROM.plusDays(13)), eq(4), anySet(), eq(SEVERAL_MODES), any()))
                .thenReturn(List.of(time(19, 9)));
        var slots = service.offer("operation-1", 123, "101", FROM, FROM.plusDays(13), 4, "999998", SEVERAL_MODES);
        ArgumentCaptor<PortalBookingOffer> saved = ArgumentCaptor.forClass(PortalBookingOffer.class);
        verify(offers).persist(saved.capture());
        assertThat(saved.getValue().getVisitMode()).isEqualTo("phone");
        assertThat(slots).extracting(slot -> slot.visitMode()).containsExactly("phone");
    }

    @Test
    void shouldRefuseAVisitMode_theClinicHasNotEnabled() {
        when(offers.findByOperation("operation-1")).thenReturn(List.of());
        // SETTINGS enables only its default, phone.
        assertThatThrownBy(() -> service.offer("operation-1", 123, "101", FROM, FROM, 4, "999998", SETTINGS, "video"))
                .isInstanceOf(PortalOfferRefusedException.class);
        assertThatThrownBy(() -> service.offer("operation-1", 123, "101", FROM, FROM, 4, "999998", SEVERAL_MODES,
                "teleport")).isInstanceOf(PortalOfferRefusedException.class);
        verify(loader, never()).load(any(), any(), any(), anyInt(), anySet(), any(), any());
        verify(offers, never()).persist(any());
    }

    @Test
    void shouldShowAStoredOffersOwnMode_whenTheOperationIsRetried() {
        PortalBookingOffer video = stored("slot-a", 123, 19, 9);
        video.setVisitMode("video");
        PortalBookingOffer older = stored("slot-b", 123, 20, 9);
        when(offers.findByOperation("operation-1")).thenReturn(List.of(video, older));
        // A retry ignores the mode it is given; each offer keeps its own, and an offer with none
        // (made before the column) has the clinic's default.
        var slots = service.offer("operation-1", 123, "101", FROM, FROM.plusDays(13), 4, "999998", SEVERAL_MODES,
                "in_person");
        assertThat(slots).extracting(slot -> slot.visitMode()).containsExactly("video", "phone");
        verify(offers, never()).persist(any());
    }

    @Test
    void shouldKeepTheRefusedTimesMode_whenOfferingReplacements() {
        PortalBookingOffer refused = stored("slot-a", 123, 19, 9);
        refused.setVisitMode("video");
        when(offers.findReplacements("operation-1", 11)).thenReturn(List.of());
        when(offers.findOpenForOperation(eq("operation-1"), any())).thenReturn(List.of());
        when(loader.load(eq("101"), any(), any(), eq(3), anySet(), eq(SEVERAL_MODES), any()))
                .thenReturn(List.of(time(20, 9), time(20, 14)));
        var replacements = service.replacementsFor(refused, 7, 11, SEVERAL_MODES);
        // The clinic default is phone; the refused time was video, and so are its replacements.
        assertThat(replacements).extracting(slot -> slot.visitMode()).containsExactly("video", "video");
        ArgumentCaptor<PortalBookingOffer> saved = ArgumentCaptor.forClass(PortalBookingOffer.class);
        verify(offers, org.mockito.Mockito.times(2)).persist(saved.capture());
        assertThat(saved.getAllValues()).extracting(PortalBookingOffer::getVisitMode)
                .containsExactly("video", "video");
    }

    @Test
    void shouldGiveReplacementsTheClinicDefault_whenTheRefusedTimeHasNoMode() {
        PortalBookingOffer refused = stored("slot-a", 123, 19, 9);
        when(offers.findReplacements("operation-1", 11)).thenReturn(List.of());
        when(offers.findOpenForOperation(eq("operation-1"), any())).thenReturn(List.of());
        when(loader.load(eq("101"), any(), any(), eq(3), anySet(), eq(SEVERAL_MODES), any()))
                .thenReturn(List.of(time(20, 9)));
        var replacements = service.replacementsFor(refused, 7, 11, SEVERAL_MODES);
        ArgumentCaptor<PortalBookingOffer> saved = ArgumentCaptor.forClass(PortalBookingOffer.class);
        verify(offers).persist(saved.capture());
        assertThat(saved.getValue().getVisitMode()).isNull();
        assertThat(replacements).extracting(slot -> slot.visitMode()).containsExactly("phone");
    }

    @Test
    void shouldReuseReplacements_whenTheReportIsRetried() {
        when(offers.findReplacements("operation-1", 11)).thenReturn(List.of(stored("slot-b", 123, 20, 9)));
        assertThat(service.replacementsFor(stored("slot-a", 123, 19, 9), 7, 11, SETTINGS))
                .extracting(slot -> slot.slotId()).containsExactly("slot-b");
        verify(loader, never()).load(any(), any(), any(), anyInt(), anySet(), any(), any());
    }

    @Test
    void shouldOfferNoReplacement_whenEightAreAlreadyOnOffer() {
        List<PortalBookingOffer> full = new ArrayList<>();
        for (int index = 0; index < 8; index++) {
            full.add(stored("open-" + index, 123, 20 + index, 10));
        }
        when(offers.findReplacements("operation-1", 11)).thenReturn(List.of());
        when(offers.findOpenForOperation(eq("operation-1"), any())).thenReturn(full);
        assertThat(service.replacementsFor(stored("slot-a", 123, 19, 9), 7, 11, SETTINGS)).isEmpty();
        verify(offers, never()).persist(any());
    }
}
