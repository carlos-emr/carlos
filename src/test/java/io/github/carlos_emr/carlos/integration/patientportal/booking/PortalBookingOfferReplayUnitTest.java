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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.PortalBookingOffer;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalOfferedSlot;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A retried "send with open times" must answer with exactly the times it first offered, in the mode
 * it first offered them in, because the portal compares the original offer's digest and refuses a
 * retry that differs (review of #6427). The offer service runs here against an in-memory stand-in
 * for the offer table that behaves like the real one: the operation's rows in creation order, and
 * the replacement rows that share the operation.
 */
@Tag("unit")
@Tag("patient-portal")
class PortalBookingOfferReplayUnitTest {
    private static final ZoneId ZONE = ZoneId.of("America/Toronto");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-10-08T16:00:00Z"), ZONE);
    private static final LocalDate FROM = LocalDate.of(2026, 10, 19);
    private static final String OPERATION = "operation-1";
    private static final String STAFF = "999998";

    private final List<PortalBookingOffer> table = new ArrayList<>();
    private final PortalBookingOfferDao offers = mock(PortalBookingOfferDao.class);
    private final PortalOfferedSlotLoader loader = mock(PortalOfferedSlotLoader.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final PortalBookingOfferService service = new PortalBookingOfferService(offers, loader, providers, CLOCK);

    private static PortalBookingSettings clinic(String defaultMode, boolean sync, String... modes) {
        return new PortalBookingSettings(Set.of('B'), 24, defaultMode, "main", sync, 60, List.of(modes));
    }

    private static PortalOfferedSlotLoader.OpenTime time(int day, int hour) {
        return new PortalOfferedSlotLoader.OpenTime("101", ZonedDateTime.of(2026, 10, day, hour, 0, 0, 0, ZONE), 15, 'B');
    }

    @BeforeEach
    void anOfferTableAndAnActiveProvider() {
        Provider provider = new Provider();
        provider.setStatus("1");
        when(providers.getProvider("101")).thenReturn(provider);
        doAnswer(call -> {
            table.add(call.getArgument(0));
            return null;
        }).when(offers).persist(any(PortalBookingOffer.class));
        when(offers.findByOperation(anyString())).thenAnswer(call -> table.stream()
                .filter(offer -> offer.getOperationId().equals(call.getArgument(0))).toList());
        when(offers.findReplacements(anyString(), anyLong())).thenAnswer(call -> table.stream()
                .filter(offer -> offer.getOperationId().equals(call.getArgument(0))
                        && Long.valueOf((long) call.getArgument(1)).equals(offer.getChoiceId())
                        && PortalBookingOffer.OFFERED.equals(offer.getStatus())).toList());
        when(offers.findOpenForOperation(anyString(), any(Date.class))).thenAnswer(call -> table.stream()
                .filter(offer -> offer.getOperationId().equals(call.getArgument(0))
                        && PortalBookingOffer.OFFERED.equals(offer.getStatus())).toList());
    }

    private List<PatientPortalOfferedSlot> offerTwoTimes(PortalBookingSettings settings, String mode) {
        when(loader.load(any(), any(), any(), anyInt(), anySet(), any(), any()))
                .thenReturn(List.of(time(20, 9), time(21, 10)));
        return service.offer(OPERATION, 123, "101", FROM, FROM.plusDays(13), 2, STAFF, settings, mode);
    }

    @Test
    void shouldLockTheProviderBeforeReadingTheOperation_soConcurrentCopiesReplayOneSlotSet() {
        offerTwoTimes(clinic("phone", true), null);
        // The lock comes first: a concurrent copy of the request waits on it, then finds these slots and replays
        // them instead of recording a second set under the same operation.
        org.mockito.InOrder order = org.mockito.Mockito.inOrder(offers);
        order.verify(offers).lockProvider("101");
        order.verify(offers).findByOperation(OPERATION);
    }

    @Test
    void shouldReplayTheModeItWasOfferedIn_whenTheClinicDefaultChangesBeforeTheRetry() {
        // Offered with no mode of its own while the clinic default is phone ...
        List<PatientPortalOfferedSlot> first = offerTwoTimes(clinic("phone", true, "video"), null);
        assertThat(first).extracting(PatientPortalOfferedSlot::visitMode).containsOnly("phone");

        // ... the clinic then changes its default to video, and the lost response is retried.
        List<PatientPortalOfferedSlot> replay = service.offer(OPERATION, 123, "101", FROM, FROM.plusDays(13), 2,
                STAFF, clinic("video", true, "phone"), null);

        assertThat(replay).extracting(PatientPortalOfferedSlot::slotId)
                .containsExactlyElementsOf(first.stream().map(PatientPortalOfferedSlot::slotId).toList());
        assertThat(replay).extracting(PatientPortalOfferedSlot::visitMode).containsOnly("phone");
    }

    @Test
    void shouldReplayOnlyTheOriginalTimes_whenAReplacementWasMadeAfterARefusedPick() {
        PortalBookingSettings settings = clinic("phone", true);
        List<PatientPortalOfferedSlot> first = offerTwoTimes(settings, null);
        assertThat(first).hasSize(2);

        // The patient picks a time, the booking is refused, and the sync job offers a replacement.
        PortalBookingOffer refused = table.get(0);
        refused.setStatus(PortalBookingOffer.UNAVAILABLE);
        refused.setChoiceId(11L);
        when(loader.load(any(), any(), any(), anyInt(), anySet(), any(), any())).thenReturn(List.of(time(22, 11)));
        List<PatientPortalOfferedSlot> replacement = service.replacementsFor(refused, 7, 11, settings);
        assertThat(replacement).hasSize(1);
        assertThat(table).hasSize(3);

        // The operation's retry still carries the original two, which is all the portal's digest covers.
        List<PatientPortalOfferedSlot> replay = service.offer(OPERATION, 123, "101", FROM, FROM.plusDays(13), 2,
                STAFF, settings, null);
        assertThat(replay).extracting(PatientPortalOfferedSlot::slotId)
                .containsExactlyElementsOf(first.stream().map(PatientPortalOfferedSlot::slotId).toList());
    }

    @Test
    void shouldKeepTheOriginalsInTheReplay_evenWhenOneOfThemWasPicked() {
        PortalBookingSettings settings = clinic("phone", true);
        List<PatientPortalOfferedSlot> first = offerTwoTimes(settings, null);
        // A pick stamps its choice id on the original row it chose.
        table.get(1).setStatus(PortalBookingOffer.BOOKED);
        table.get(1).setChoiceId(12L);

        assertThat(service.offer(OPERATION, 123, "101", FROM, FROM.plusDays(13), 2, STAFF, settings, null))
                .extracting(PatientPortalOfferedSlot::slotId)
                .containsExactlyElementsOf(first.stream().map(PatientPortalOfferedSlot::slotId).toList());
    }

    @Test
    void shouldGiveAReplacementTheModeOfTheTimeItReplaces() {
        PortalBookingSettings settings = clinic("phone", true, "video");
        offerTwoTimes(settings, "video");
        PortalBookingOffer refused = table.get(0);
        refused.setStatus(PortalBookingOffer.UNAVAILABLE);
        refused.setChoiceId(11L);
        when(loader.load(any(), any(), any(), anyInt(), anySet(), any(), any())).thenReturn(List.of(time(22, 11)));

        // The clinic default has since moved to in person.
        List<PatientPortalOfferedSlot> replacement = service.replacementsFor(refused, 7, 11,
                clinic("in_person", true, "video"));

        assertThat(replacement).extracting(PatientPortalOfferedSlot::visitMode).containsOnly("video");
    }

    @Test
    void shouldRefuseNewTimes_whenBookingSyncIsOff() {
        assertThatThrownBy(() -> offerTwoTimes(clinic("phone", false), null))
                .isInstanceOfSatisfying(PortalOfferRefusedException.class,
                        refusal -> assertThat(refusal.reason()).isEqualTo("sync_off"));
        assertThat(table).isEmpty();
    }

    @Test
    void shouldStillReplayTheTimesAlreadyOffered_whenBookingSyncIsTurnedOffAfterwards() {
        List<PatientPortalOfferedSlot> first = offerTwoTimes(clinic("phone", true), null);

        List<PatientPortalOfferedSlot> replay = service.offer(OPERATION, 123, "101", FROM, FROM.plusDays(13), 2,
                STAFF, clinic("phone", false), null);

        assertThat(replay).hasSize(first.size());
    }

    @Test
    void shouldRefuseAMode_theClinicNoLongerLetsStaffChoose() {
        // The dialog showed video; the clinic has since limited the modes to phone and in person.
        assertThatThrownBy(() -> offerTwoTimes(clinic("phone", true, "in_person"), "video"))
                .isInstanceOfSatisfying(PortalOfferRefusedException.class,
                        refusal -> assertThat(refusal.reason()).isEqualTo("visit_mode_unavailable"));
        assertThat(table).isEmpty();
    }
}
