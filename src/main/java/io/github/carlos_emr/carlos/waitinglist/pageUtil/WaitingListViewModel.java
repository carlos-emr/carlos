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
 * Modifications by CARLOS Contributors, 2026: rewritten from WLWaitingListBeanHandler.java and WLPatientWaitingListBean.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.waitinglist.pageUtil;

import java.util.List;

/**
 * What the page of a waiting list shows.
 *
 * @param listId       0 if no list was chosen
 * @param listName     {@code null} if no list was chosen or there is none with this number
 * @param lists        the lists of the user's group, to choose from
 * @param rows         the patients on the list whom the user may see, in their order
 * @param providers    whom an appointment can be made with
 * @param today        as {@code yyyy-mm-dd}
 * @param mayEditNames  whether the user gets the link to the names of the lists
 * @param refused       the change that was not stored, or {@code null}
 * @param noteMaxLength maximum waiting-list note length in Unicode code points
 * @since 2026-12-31
 */
public record WaitingListViewModel(int listId, String listName, List<ListName> lists, List<Row> rows,
        List<Provider> providers, String today, boolean mayEditNames, Refused refused, int noteMaxLength) {

    public WaitingListViewModel {
        lists = List.copyOf(lists);
        rows = List.copyOf(rows);
        providers = List.copyOf(providers);
    }

    public record ListName(int id, String name) { }

    /** @param since the date of the request as {@code yyyy-mm-dd} */
    public record Row(int patient, String patientName, long position, String note, String since) { }

    public record Provider(String number, String name) { }

    /**
     * A change that was not stored, with what was typed, so that it is not lost.
     *
     * @param problems    what was wrong with the note or the date
     * @param dateRefused whether one of the problems is the date
     * @param entryGone   whether the patient has been taken off the list since the page was shown
     * @param index       the row that was changed, as the page that sent it showed it
     */
    public record Refused(List<String> problems, boolean dateRefused, boolean entryGone, int index, int patient,
            String note, String since) {

        public Refused {
            problems = List.copyOf(problems);
        }
    }
}
