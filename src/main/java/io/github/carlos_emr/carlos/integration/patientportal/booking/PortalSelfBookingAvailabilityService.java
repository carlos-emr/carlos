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

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.patientportal.booking.PortalSelfBookingSettings.Selection;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Reads the current availability for one clinic-approved provider and appointment type. */
@Service
public class PortalSelfBookingAvailabilityService {
    private final PortalOfferedSlotLoader slots;
    private final ProviderDao providers;
    private final Clock clock;

    @Autowired
    public PortalSelfBookingAvailabilityService(PortalOfferedSlotLoader slots, ProviderDao providers) {
        this(slots, providers, Clock.systemDefaultZone());
    }

    PortalSelfBookingAvailabilityService(PortalOfferedSlotLoader slots, ProviderDao providers, Clock clock) {
        this.slots = slots;
        this.providers = providers;
        this.clock = clock;
    }

    /** Availability for staff preview. There is no slot identifier or appointment hold. */
    public record AvailableTime(OffsetDateTime start, int durationMinutes) {}

    /**
     * Checks the syntax shared by the preview request and clinic allowlist.
     *
     * @param providerNo one to six ASCII letters, digits or hyphens, starting with a letter or digit
     * @param appointmentType one to 32 lowercase ASCII letters, digits or underscores, starting with a letter
     * @return whether both inputs have valid syntax
     */
    public static boolean validSelection(String providerNo, String appointmentType) {
        return Selection.valid(providerNo, appointmentType);
    }

    /**
     * Empty optional means the selection is unavailable under clinic policy.
     * A present empty list means the selection is allowed but has no current opening.
     */
    public Optional<List<AvailableTime>> preview(String providerNo, String appointmentType) {
        return preview(providerNo, appointmentType, PortalSelfBookingSettings.fromCarlosProperties());
    }

    Optional<List<AvailableTime>> preview(String providerNo, String appointmentType,
            Optional<PortalSelfBookingSettings> policy) {
        if (policy.isEmpty() || !validSelection(providerNo, appointmentType)) {
            return Optional.empty();
        }
        PortalSelfBookingSettings settings = policy.get();
        var codes = settings.allowedCodes().get(new Selection(providerNo, appointmentType));
        if (codes == null) {
            return Optional.empty();
        }
        Provider provider = providers.getProvider(providerNo);
        if (provider == null || !"1".equals(provider.getStatus())) {
            return Optional.empty();
        }
        ZonedDateTime now = ZonedDateTime.now(clock);
        return Optional.of(slots.loadAvailability(providerNo, now, now.plusHours(settings.leadHours()),
                        now.plusDays(settings.horizonDays()), settings.maxTimes(), codes)
                .stream()
                .map(time -> new AvailableTime(time.start().toOffsetDateTime(), time.durationMinutes()))
                .toList());
    }
}
