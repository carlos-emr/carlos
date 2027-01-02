/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Original author: Dennis Warren, Company Colcamex Resources, Jun 4, 2012; revised Jun 6, 2012
 * <p>
 * Modifications by CARLOS Contributors, 2026: rewritten from QuickBillingBCFormBean.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.quickbilling;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import jakarta.servlet.http.HttpSession;

import org.springframework.web.util.WebUtils;

import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingSessionBean;

/**
 * The bills of quick billing that wait to be saved, in the session from the first one until all are saved. All have the
 * physician, the location and the day of the first one.
 *
 * @since 2012-06-04
 */
public final class QuickBillingQueue implements Serializable {

    static final String SESSION_ATTRIBUTE = "quickBillingBC";

    private static final long serialVersionUID = 2L;

    /** What all bills of the list have in common. */
    public record Header(String provider, String providerName, String location, LocalDate day) implements Serializable { }

    /** @param number tells the bills of one list apart */
    public record Entry(long number, BillingSessionBean bill) implements Serializable { }

    private final Serializable lock = new Object[0];
    private final ArrayList<Entry> entries = new ArrayList<>();
    private Header header;
    private long lastNumber;
    // A save does not go on in a session that is restored.
    private transient boolean saving;

    /** @return the list of this session, a new one if it has none */
    public static QuickBillingQueue of(HttpSession session) {
        synchronized (WebUtils.getSessionMutex(session)) {
            if (session.getAttribute(SESSION_ATTRIBUTE) instanceof QuickBillingQueue queue) {
                return queue;
            }
            QuickBillingQueue queue = new QuickBillingQueue();
            session.setAttribute(SESSION_ATTRIBUTE, queue);
            return queue;
        }
    }

    public Optional<Header> header() {
        synchronized (lock) {
            return Optional.ofNullable(header);
        }
    }

    /** @return the bills as they are at this moment */
    public List<Entry> entries() {
        synchronized (lock) {
            return List.copyOf(entries);
        }
    }

    /** @param shared what the bill was made with; the first one counts for the whole list */
    void add(Header shared, BillingSessionBean bill) {
        synchronized (lock) {
            if (header == null) {
                header = shared;
            }
            entries.add(new Entry(++lastNumber, bill));
        }
    }

    /** Takes a bill off the list, unless it is gone already or the list is being saved. */
    void remove(long number) {
        synchronized (lock) {
            if (!saving) {
                entries.removeIf(entry -> entry.number() == number);
            }
        }
    }

    /** @return the bills to save; none if another request is saving them. {@link #endSave} has to follow otherwise */
    Optional<List<Entry>> startSave() {
        synchronized (lock) {
            if (saving) {
                return Optional.empty();
            }
            saving = true;
            return Optional.of(List.copyOf(entries));
        }
    }

    /** Takes the saved bills off the list. What was added in the meantime and what could not be saved stays. */
    void endSave(List<Entry> saved) {
        synchronized (lock) {
            entries.removeAll(saved);
            saving = false;
            if (entries.isEmpty()) {
                header = null;
            }
        }
    }
}
