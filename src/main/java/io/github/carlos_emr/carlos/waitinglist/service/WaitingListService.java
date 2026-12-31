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
 * Modifications by CARLOS Contributors, 2026: rewritten from WLWaitingListUtil.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.waitinglist.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.WaitingList;
import io.github.carlos_emr.carlos.waitinglist.WaitingListAvailabilityService;

/**
 * Changes who stands on a waiting list, since when and with which note.
 *
 * <p>Nothing is deleted: an entry that is changed or taken off the list stays as history, and a change adds a new entry.
 * After each change the places are numbered again from 1, by the date of the request.</p>
 *
 * <p>Every change first locks the row of the list and only then reads its entries. So two changes of one list follow each
 * other, also from two servers, and no two patients get the same place. The lock lasts until the transaction ends, which
 * is the one of the caller if there is one.</p>
 *
 * @since 2026-12-31
 */
@Service
public class WaitingListService {

    /** Behind everybody, until the new entry gets its place. */
    private static final long LAST = Long.MAX_VALUE;

    private final WaitingListAvailabilityService availability;
    private final WaitingListNameDao lists;
    private final WaitingListDao entries;

    public WaitingListService(WaitingListAvailabilityService availability, WaitingListNameDao lists,
            WaitingListDao entries) {
        this.availability = availability;
        this.lists = lists;
        this.entries = entries;
    }

    /** Whether nothing or a day of the calendar, written as {@code yyyy-mm-dd}, was entered. */
    public static boolean isUsableDate(String entered) {
        if (StringUtils.isBlank(entered)) {
            return true;
        }
        try {
            LocalDate.parse(entered.trim());
            return true;
        } catch (DateTimeParseException _) {
            return false;
        }
    }

    /**
     * Adds a patient to a list that the user may choose from.
     *
     * @param since the date of the request as {@code yyyy-mm-dd}; nothing means today
     * @return {@code false} if the list is not offered to the user (any more); nothing was added then
     * @throws IllegalArgumentException if the note is too long or the date is none
     */
    @Transactional
    public boolean addIfOffered(ProviderPreference preference, int listId, int patient, String note, String since) {
        requireStorable(note, since);
        if (!availability.offers(preference, lists.lockForMembershipChange(listId))) {
            return false;
        }
        append(listId, patient, note, since);
        return true;
    }

    /**
     * Adds a patient to a list without asking whether the list is still offered.
     *
     * @throws IllegalArgumentException if the note is too long or the date is none
     */
    @Transactional
    public void add(int listId, int patient, String note, String since) {
        requireStorable(note, since);
        lists.lockForMembershipChange(listId);
        append(listId, patient, note, since);
    }

    private void append(int listId, int patient, String note, String since) {
        // Stored before the entries are read: reading an empty list for update also locks the place where the next entry of
        // the list beside it goes, and two adds could then wait for each other.
        entries.persist(entry(listId, patient, note, StringUtils.isBlank(since) ? new Date() : dayOf(since), LAST));
        lockAndNumber(listId);
    }

    /**
     * Takes a patient off a list. The list may also be retired or belong to another group: the page of the patient shows
     * all of them, and leaving a list adds nothing to it.
     *
     * @return {@code false} if waiting lists are switched off or there is no such list
     */
    @Transactional
    public boolean remove(int listId, int patient) {
        if (!availability.isFeatureEnabled() || lists.lockForMembershipChange(listId) == null) {
            return false;
        }
        retire(lockAndNumber(listId), patient);
        lockAndNumber(listId);
        return true;
    }

    /**
     * Stores another note or date for a patient who is on the list now. If somebody has taken the patient off the list in
     * the meantime, this does not undo it.
     *
     * @param since the date of the request as {@code yyyy-mm-dd}; if there is none, date and place stay as they are
     * @return {@code false} if the patient is not on the list now; nothing was stored then
     * @throws IllegalArgumentException if the note is too long or the date is none
     */
    @Transactional
    public boolean change(int listId, int patient, String note, String since) {
        requireStorable(note, since);
        lists.lockForMembershipChange(listId);
        List<WaitingList> replaced = retire(lockAndNumber(listId), patient);
        if (replaced.isEmpty()) {
            return false;
        }
        WaitingList last = replaced.getLast();
        replace(last, note, StringUtils.isBlank(since) ? last.getOnListSince() : dayOf(since));
        return true;
    }

    /**
     * Stores note and date for a patient who is on the list or was on it: this puts the patient back.
     *
     * @param since the date of the request as {@code yyyy-mm-dd}; nothing means today
     * @return {@code false} if the patient has never been on the list; nothing was stored then
     * @throws IllegalArgumentException if the note is too long or the date is none
     */
    @Transactional
    public boolean changeOrPutBack(int listId, int patient, String note, String since) {
        requireStorable(note, since);
        lists.lockForMembershipChange(listId);
        List<WaitingList> replaced = retire(lockAndNumber(listId), patient);
        if (replaced.isEmpty()) {
            replaced = entries.findByWaitingListIdAndDemographicId(listId, patient).stream()
                    .sorted(Comparator.comparing(WaitingList::getId)).toList();
        }
        if (replaced.isEmpty()) {
            return false;
        }
        replace(replaced.getLast(), note, StringUtils.isBlank(since) ? new Date() : dayOf(since));
        return true;
    }

    /** Numbers the places of a list again. */
    @Transactional
    public void putInOrder(int listId) {
        lists.lockForMembershipChange(listId);
        lockAndNumber(listId);
    }

    private void replace(WaitingList previous, String note, Date since) {
        entries.persist(entry(previous.getListId(), previous.getDemographicNo(), note, since, previous.getPosition()));
        lockAndNumber(previous.getListId());
    }

    /** Makes the entries of the patient history, and returns them. */
    private static List<WaitingList> retire(List<WaitingList> current, int patient) {
        List<WaitingList> own = current.stream().filter(entry -> entry.getDemographicNo() == patient).toList();
        own.forEach(entry -> entry.setHistory(true));
        return own;
    }

    /** The entries of the list in their order. No two have the same place, so that a new entry can take the one of another. */
    private List<WaitingList> lockAndNumber(int listId) {
        List<WaitingList> inOrder = entries.findByWaitingListIdForUpdate(listId);
        int place = 1;
        for (WaitingList entry : inOrder) {
            entry.setPosition(place++);
        }
        return inOrder;
    }

    private static WaitingList entry(int listId, int patient, String note, Date since, long position) {
        WaitingList entry = new WaitingList();
        entry.setListId(listId);
        entry.setDemographicNo(patient);
        entry.setNote(note);
        entry.setOnListSince(since);
        entry.setPosition(position);
        entry.setHistory(false);
        return entry;
    }

    /** The pages show these problems themselves; here nothing gets stored that the column would cut or lose. */
    private static void requireStorable(String note, String since) {
        List<String> tooLong = WaitingList.validateNoteLength(note);
        if (!tooLong.isEmpty()) {
            throw new IllegalArgumentException(String.join(" ", tooLong));
        }
        if (!isUsableDate(since)) {
            throw new IllegalArgumentException("The waiting list date is not a calendar date (yyyy-mm-dd).");
        }
    }

    private static Date dayOf(String entered) {
        return Date.from(LocalDate.parse(entered.trim()).atStartOfDay(ZoneId.systemDefault()).toInstant());
    }
}
