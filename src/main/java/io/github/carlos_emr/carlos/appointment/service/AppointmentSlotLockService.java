/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.appointment.service;

import java.text.ParseException;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.PageMonitorDao;
import io.github.carlos_emr.carlos.commn.model.PageMonitor;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Who has a time slot open in Add Appointment, and which of them may book it: the first one, until the page is closed
 * or has not been heard of for a while.
 *
 * <p>A slot is written as provider, date, start and end, for example {@code 999998|2026-10-19|10:00|10:15}.</p>
 *
 * @since 2026-12-29
 */
@Service
public class AppointmentSlotLockService {

    private static final String PAGE = "addappointment";

    private final PageMonitorDao monitors;

    public AppointmentSlotLockService(PageMonitorDao monitors) {
        this.monitors = monitors;
    }

    /** Somebody who has the slot open, as the page shows it to the others. */
    public record Viewer(boolean locked, boolean self, String providerName) {
    }

    /**
     * Notes that the user has a slot open, and locks it for the user unless somebody else has locked one that overlaps.
     *
     * <p>One caller at a time, and without a transaction around it: the next caller has to find what this one wrote.</p>
     *
     * @param seconds how long the note counts if the page does not call again
     * @return who had the slot, or one that overlaps, open before this call; nobody if the slot cannot be read
     */
    public synchronized List<Viewer> refresh(LoggedInInfo user, String slot, int seconds) {
        monitors.removePageNameKeepPageIdForProvider(PAGE, slot, user.getLoggedInProviderNo());
        monitors.updatePage(PAGE, slot);
        Optional<Slot> wanted = Slot.read(slot);
        if (wanted.isEmpty()) {
            return List.of();
        }
        List<PageMonitor> open = monitors.findByPageName(PAGE).stream()
                .filter(monitor -> Slot.read(monitor.getPageId()).filter(wanted.get()::overlaps).isPresent()).toList();
        String session = user.getSession().getId();
        PageMonitor own = open.stream().filter(monitor -> session.equals(monitor.getSession())).findFirst()
                .orElseGet(() -> newMonitor(user, slot));
        own.setLocked(open.stream().noneMatch(monitor -> monitor.isLocked() && !session.equals(monitor.getSession())));
        own.setTimeout(seconds);
        own.setUpdateDate(new Date());
        monitors.saveEntity(own);
        return open.stream().map(monitor -> new Viewer(monitor.isLocked(), monitor == own, monitor.getProviderName())).toList();
    }

    /** Frees the slot, because the user has closed the page. */
    public void release(LoggedInInfo user, String slot) {
        monitors.cancelPageIdForProvider(PAGE, slot, user.getLoggedInProviderNo());
    }

    private static PageMonitor newMonitor(LoggedInInfo user, String slot) {
        PageMonitor monitor = new PageMonitor();
        monitor.setPageName(PAGE);
        monitor.setPageId(slot);
        monitor.setSession(user.getSession().getId());
        monitor.setRemoteAddr(user.getIp());
        monitor.setProviderNo(user.getLoggedInProviderNo());
        monitor.setProviderName(user.getLoggedInProvider().getFormattedName());
        return monitor;
    }

    private record Slot(String providerNo, Date start, Date end) {

        static Optional<Slot> read(String text) {
            String[] parts = text.split("\\|");
            if (parts.length != 4) {
                return Optional.empty();
            }
            try {
                return Optional.of(new Slot(parts[0], time(parts[1], parts[2]), time(parts[1], parts[3])));
            } catch (ParseException e) {
                return Optional.empty();
            }
        }

        private static Date time(String day, String time) throws ParseException {
            return DateUtils.parseDateTime(day + " " + time + ":00", null);
        }

        boolean overlaps(Slot other) {
            return providerNo.equals(other.providerNo) && start.before(other.end) && other.start.before(end);
        }
    }
}
