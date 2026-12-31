/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.log;

import io.github.carlos_emr.carlos.app.tracing.RequestNumber;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.utility.DbConnectionFilter;

/**
 * No one should be calling / using this class except the LogAction.java class.
 */
class AddLogExecutorTask implements Runnable {

    private final Runnable task;

    /** The task belongs to the request that creates it: what it logs has the number of that request. */
    public AddLogExecutorTask(OscarLog oscarLog) {
        task = RequestNumber.carry(() -> write(oscarLog));
    }

    public void run() {
        task.run();
    }

    private static void write(OscarLog oscarLog) {
        try {
            LogAction.addLogSynchronous(oscarLog);
        } finally {
            DbConnectionFilter.releaseAllThreadDbResources();
        }
    }
}
