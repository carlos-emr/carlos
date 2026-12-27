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

package io.github.carlos_emr.carlos.form;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.sql.SQLException;
import java.util.Properties;

/**
 * JPA-backed form record for the Discharge Summary clinical form ({@code formDischargeSummary}),
 * retaining the CAISI record loader and action-URL contract used by
 * {@code formDischargeSummary.jsp} and {@code formDischargeSummaryPrint.jsp}.
 */
public class FrmDischargeSummaryRecord extends ClinicalForm {

    public FrmDischargeSummaryRecord() {
        super(ClinicalForms.DISCHARGE_SUMMARY);
    }

    FrmDischargeSummaryRecord(ClinicalFormService service) {
        super(ClinicalForms.DISCHARGE_SUMMARY, service);
    }

    @Override
    public Properties getCaisiFormRecord(int demographicNo, int existingID, int providerNo, int programNo) {
        return getCaisiFormRecord(demographicNo, existingID, Integer.toString(providerNo), programNo);
    }

    public Properties getCaisiFormRecord(int demographicNo, int existingID, String providerNo, int programNo) {
        return service().loadDischargeSummaryCaisi(demographicNo, existingID, providerNo, programNo);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public String findActionValue(String submit) throws SQLException {
        if (submit != null && submit.equalsIgnoreCase("print")) {
            return "print";
        } else if (submit != null && submit.equalsIgnoreCase("save")) {
            return "save";
        } else if (submit != null && submit.equalsIgnoreCase("exit")) {
            return "exit";
        } else {
            return "failure";
        }
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public String createActionURL(String where, String action, String demoId, String formId) throws SQLException {
        if (action.equalsIgnoreCase("print")) {
            return where + "?demoNo=" + demoId + "&formId=" + formId;
        } else if (action.equalsIgnoreCase("save")) {
            return where + "?demographic_no=" + demoId + "&formId=" + formId;
        } else {
            return where;
        }
    }
}
