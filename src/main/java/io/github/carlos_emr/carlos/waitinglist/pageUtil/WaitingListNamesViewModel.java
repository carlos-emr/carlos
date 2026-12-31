/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: rewritten from WLWaitingListNameBean.java and WLEditWaitingListNameForm.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.waitinglist.pageUtil;

import java.util.List;

import io.github.carlos_emr.carlos.waitinglist.pageUtil.WaitingListViewModel.ListName;

/**
 * What the page with the names of the waiting lists shows.
 *
 * @param lists      the lists of the user's group
 * @param selectedId the list that is chosen already to be renamed, or 0
 * @param message    what became of the last change, or {@code null}
 * @param newName    what was typed as the name of a new list and not stored
 * @param otherName  what was typed as another name of a list and not stored
 * @param nameLimit  how many characters a name may have
 * @since 2026-12-31
 */
public record WaitingListNamesViewModel(List<ListName> lists, int selectedId, String message, String newName,
        String otherName, int nameLimit) {

    public WaitingListNamesViewModel {
        lists = List.copyOf(lists);
    }
}
