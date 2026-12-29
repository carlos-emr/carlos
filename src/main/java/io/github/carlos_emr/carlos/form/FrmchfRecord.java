/**
 * Copyright (c) 2007 Peter Hutten-Czapski based on OSCAR general requirements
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


package io.github.carlos_emr.carlos.form;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.sql.SQLException;
import java.util.Locale;

/**
 * JPA-backed form record for the Congestive Heart Failure (CHF) clinical form ({@code formchf}),
 * retaining the static sex-verification helpers referenced directly by {@code formchf.jsp}.
 */
public class FrmchfRecord extends ClinicalForm {
    /** Non-persisted property carrying the patient's current chart sex for eGFR verification. */
    public static final String CHART_SEX_PROPERTY = "chartSex";

    public FrmchfRecord() {
        super(ClinicalForms.CHF);
    }

    FrmchfRecord(ClinicalFormService service) {
        super(ClinicalForms.CHF, service);
    }

    /**
     * Normalizes a sex code to {@code "M"}, {@code "F"}, or {@code ""} when unrecognized.
     *
     * @param sex String raw demographic or form sex value
     * @return String normalized code ({@code "M"}, {@code "F"}, or empty string)
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static String normalizeSex(String sex) {
        if (sex == null) {
            return "";
        }
        return switch (sex.strip().toUpperCase(Locale.ROOT)) {
            case "M", "MALE" -> "M";
            case "F", "FEMALE" -> "F";
            default -> "";
        };
    }

    /**
     * Returns {@code true} when a reopened CHF record's stored sex disagrees with or lacks the
     * patient's valid chart sex ({@code M} or {@code F}), such as legacy records corrupted by the
     * historical {@code sex.value = "F"} assignment bug.
     *
     * @param recordSex String the sex stored on the CHF form row
     * @param chartSex  String the current chart sex from {@code demographic.sex}
     * @return boolean {@code true} if clinician verification is required before recalculating eGFR
     */
    public static boolean needsSexVerification(String recordSex, String chartSex) {
        String normalizedChart = normalizeSex(chartSex);
        if (normalizedChart.isEmpty()) {
            return false;
        }
        return !normalizedChart.equals(normalizeSex(recordSex));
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
