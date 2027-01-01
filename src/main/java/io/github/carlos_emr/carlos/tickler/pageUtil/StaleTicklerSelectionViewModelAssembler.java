/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.tickler.pageUtil;

import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.tickler.pageUtil.StaleTicklerSelectionViewModel.Item;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Builds {@link StaleTicklerSelectionViewModel} from refused task numbers stored once in the session.
 *
 * @since 2027-01-01
 */
@Service
public class StaleTicklerSelectionViewModelAssembler {

    private static final int MAX_MESSAGE_LENGTH = 120;

    private final TicklerManager ticklerManager;

    public StaleTicklerSelectionViewModelAssembler(TicklerManager ticklerManager) {
        this.ticklerManager = ticklerManager;
    }

    /**
     * Reads and clears the refused tickler numbers from the session and prepares their notice rows.
     *
     * @param session existing HTTP session, or {@code null}
     * @param user    logged-in user
     * @return immutable stale-selection notice model
     */
    public StaleTicklerSelectionViewModel assemble(HttpSession session, LoggedInInfo user) {
        List<Integer> refused = TicklerRenderedStatus.takeRefused(session);
        List<Item> items = new ArrayList<>();
        for (Integer ticklerNo : refused) {
            Tickler tickler = ticklerManager.getTickler(user, ticklerNo);
            if (tickler == null) {
                continue;
            }
            String patientName = tickler.getDemographic() == null ? "" : tickler.getDemographic().getFormattedName();
            String message = tickler.getMessage() == null ? "" : tickler.getMessage();
            if (message.length() > MAX_MESSAGE_LENGTH) {
                message = message.substring(0, MAX_MESSAGE_LENGTH) + "\u2026";
            }
            String statusKey = tickler.getStatus() == Tickler.STATUS.C ? "tickler.ticklerMain.stComplete"
                    : tickler.getStatus() == Tickler.STATUS.D ? "tickler.ticklerMain.stDeleted"
                    : "tickler.ticklerMain.stActive";
            items.add(new Item(ticklerNo, patientName == null ? "" : patientName, message, statusKey));
        }
        return new StaleTicklerSelectionViewModel(TicklerRenderedStatus.PARAMETER, items);
    }
}
