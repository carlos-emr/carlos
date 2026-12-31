/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 */

package io.github.carlos_emr.carlos.waitinglist;

import java.util.Optional;

import org.springframework.stereotype.Component;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.model.WaitingList;
import io.github.carlos_emr.carlos.commn.model.WaitingListName;

/**
 * Finds the waiting list from which CARLOS offers to take a patient who has just got an appointment.
 *
 * @since 2026-12-31
 */
@Component
public class WaitingListPromptLoader {

    /** A waiting list as the question names it. */
    public record WaitingListEntry(int id, String name) {
    }

    private final WaitingListDao entries;
    private final WaitingListNameDao lists;

    public WaitingListPromptLoader(WaitingListDao entries, WaitingListNameDao lists) {
        this.entries = entries;
        this.lists = lists;
    }

    /** @return nothing also where the clinic takes patients off its lists by hand ({@code MANUALLY_CLEANUP_WL=yes}) */
    public Optional<WaitingListEntry> firstListOf(int patient) {
        if (patient <= 0 || CarlosProperties.getInstance().isPropertyActive("MANUALLY_CLEANUP_WL")
                || lists.countActiveWatingListNames() == 0) {
            return Optional.empty();
        }
        return entries.findByDemographic(patient).stream().findFirst()
                .map(row -> new WaitingListEntry(((WaitingList) row[1]).getListId(), ((WaitingListName) row[0]).getName()));
    }
}
