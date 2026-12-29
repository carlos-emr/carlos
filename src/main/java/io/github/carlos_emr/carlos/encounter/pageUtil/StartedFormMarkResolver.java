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
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.form.engine.history.HistoryEntry;
import io.github.carlos_emr.carlos.form.engine.operation.HistoryMarkResolver;
import io.github.carlos_emr.carlos.form.engine.operation.HistoryMarkResolver.Mark;
import io.github.carlos_emr.carlos.lab.LabRequestReportLink;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Whether a started form still waits for its answer, for the chart's forms box and the ChartSpace forms
 * block. The 2007 laboratory requisition is not a form package, so its report is looked up here; every
 * other form answers through the operation that its package names.
 *
 * @since 2026-12-29
 */
@Service
public class StartedFormMarkResolver {

    private static final Logger logger = MiscUtils.getLogger();

    private final HistoryMarkResolver packages;

    public StartedFormMarkResolver(HistoryMarkResolver packages) {
        this.packages = packages;
    }

    /** Whether a requisition still waits for its report. */
    public Mark mark(LoggedInInfo user, HistoryEntry form) {
        if (form.formId() == null && form.ref().source().equals("formLabReq07")) { // not a package yet
            try {
                return LabRequestReportLink.getLinkByRequestId("formLabReq07", (long) form.ref().id()).get("report_id") == null ? Mark.WAITING : Mark.NONE;
            } catch (RuntimeException failure) {
                logger.warn("The report of a requisition could not be looked up: {}", LogSafe.exceptionTrace(failure));
                return Mark.UNKNOWN;
            }
        }
        return packages.mark(user, form);
    }
}
