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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026.
 */

package io.github.carlos_emr.carlos.tickler.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Completes or deletes the ticklers that a user has ticked in a list. A deleted tickler stays on file with the status D.
 */
@Service
public class TicklerStatusService {

    private final TicklerManager ticklerManager;

    public TicklerStatusService(TicklerManager ticklerManager) {
        this.ticklerManager = ticklerManager;
    }

    /**
     * What became of the ticked ticklers.
     *
     * @param failed          how many could not be changed
     * @param changedByOthers the ticklers that were left alone, because somebody else had changed them since the list was
     *                        shown
     */
    public record Result(int failed, List<Integer> changedByOthers) {
    }

    /**
     * Gives the ticked ticklers a status.
     *
     * <p>Each tickler is a transaction of its own, that of {@link TicklerManager#updateStatusIfCurrent}: one that cannot be
     * changed does not undo the others, and the user learns how many failed.</p>
     *
     * @param ticked the numbers as the list sent them
     * @param shown  the status that the list showed for each number, as far as it is known
     */
    // No @Transactional: a failure in one tickler would mark a common transaction and undo all the others.
    public Result setStatus(LoggedInInfo user, List<String> ticked, Map<Integer, Tickler.STATUS> shown, Tickler.STATUS status) {
        List<Integer> changedByOthers = new ArrayList<>();
        int failed = 0;
        for (String number : ticked) {
            try {
                Tickler tickler = ticklerManager.getTickler(user, Integer.parseInt(number));
                if (tickler != null && ticklerManager.updateStatusIfCurrent(user, tickler.getId(), user.getLoggedInProviderNo(),
                        shown.get(tickler.getId()), status) == TicklerManager.StatusChange.STALE) {
                    changedByOthers.add(tickler.getId());
                }
            } catch (RuntimeException e) {
                MiscUtils.getLogger().error("The status of tickler {} could not be changed: {}", LogSafe.sanitize(number),
                        LogSafe.exceptionTrace(e));
                failed++;
            }
        }
        return new Result(failed, changedByOthers);
    }
}
