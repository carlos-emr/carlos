/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026.
 * The steps that lock and free a slot come from PageMonitoring2Action.java.
 */
package io.github.carlos_emr.carlos.appointment.service;

import java.text.ParseException;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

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

    private final Object lock = new Object();
    private final PageMonitorDao monitors;
    private final TransactionTemplate transaction;

    /**
     * Creates an appointment slot lock service.
     *
     * @param monitors PageMonitorDao storing active slot locks
     * @param transactionManager PlatformTransactionManager committing each refresh inside the monitor lock
     */
    public AppointmentSlotLockService(PageMonitorDao monitors, PlatformTransactionManager transactionManager) {
        this.monitors = monitors;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** Somebody who has the slot open, as the page shows it to the others. */
    public record Viewer(boolean locked, boolean self, String providerName) {
    }

    /**
     * Notes that the user has a slot open, and locks it for the user unless somebody else has locked one that overlaps.
     *
     * <p>One caller at a time, with the database transaction started and committed inside the monitor lock so the next
     * caller observes what this one wrote.</p>
     *
     * @param user LoggedInInfo the user holding the page open
     * @param slot String the slot descriptor ({@code providerNo|date|start|end})
     * @param seconds int how long the note counts if the page does not call again
     * @return List&lt;Viewer&gt; who had the slot, or one that overlaps, open before this call; empty if the slot cannot be read
     */
    public List<Viewer> refresh(LoggedInInfo user, String slot, int seconds) {
        synchronized (lock) {
            return transaction.execute(_ -> refreshInTransaction(user, slot, seconds));
        }
    }

    private List<Viewer> refreshInTransaction(LoggedInInfo user, String slot, int seconds) {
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

    /**
     * Frees the slot, because the user has closed the page.
     *
     * @param user LoggedInInfo the user closing the page
     * @param slot String the slot descriptor to release
     */
    @Transactional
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
