/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.form.web;

import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.form.web.MeasurementModalPageViewModel.MeasurementModalSettings;

/**
 * Immutable view model for BC Antenatal Record 2020 pages 1 to 5 and Attachments (page 6).
 *
 * @param viewName           logical view name without extension (e.g., {@code formBCAR2020pg1})
 * @param pageNo             BC-AR 2020 page number (1..5, or 6 for Attachments)
 * @param demographicNo      patient demographic number
 * @param formId             saved revision ID, or {@code 0} for a new form
 * @param provNo             signed-in provider number written to {@code provNo}
 * @param providerNo         provider number written to {@code provider_no}
 * @param referralHospital   resolved referral hospital value for page 2
 * @param clinicalSingleLine whether imported e-chart notes are flattened to a single line (Attachments)
 * @param historyWarning     whether page 1 should prompt when opening a historical revision
 * @param values             immutable map of stored/default form field values keyed by field name
 * @param visitRows          immutable list of prenatal visit rows for pages 2 (1..14) and 3 (15..42)
 * @param settings           JSON-safe configuration serialized for {@code carlosBcar2020Page.js}
 * @param measurementModal   shared measurement modal configuration consumed when page 1 includes the modal fragment
 * @since 2027-01-01
 */
public record BcAr2020PageViewModel(
        String viewName,
        int pageNo,
        int demographicNo,
        int formId,
        String provNo,
        String providerNo,
        String referralHospital,
        boolean clinicalSingleLine,
        boolean historyWarning,
        Map<String, String> values,
        List<PrenatalVisitRow> visitRows,
        Map<String, Object> settings,
        MeasurementModalSettings measurementModal) {

    public BcAr2020PageViewModel {
        viewName = StringUtils.defaultString(viewName);
        provNo = StringUtils.defaultString(provNo);
        providerNo = StringUtils.defaultString(providerNo);
        referralHospital = StringUtils.defaultString(referralHospital);
        values = values == null ? Map.of() : Map.copyOf(values);
        visitRows = visitRows == null ? List.of() : List.copyOf(visitRows);
        settings = settings == null ? Map.of() : Map.copyOf(settings);
    }

    /**
     * Returns {@code "checked"} when the stored checkbox column equals {@code "X"}, otherwise {@code ""}.
     *
     * @param column String checkbox field name
     * @return String {@code "checked"} or {@code ""}
     */
    public String checked(String column) {
        return FormPageAssemblerSupport.checkedAttrMatching(values, column, "X");
    }

    /**
     * Immutable representation of a single row in Section 17 (Prenatal Visits) on pages 2 and 3.
     *
     * @param number    row number (1..42)
     * @param date      visit date value
     * @param ga        gestational age value
     * @param bp        blood pressure value
     * @param urine     urine value
     * @param wt        weight value
     * @param fundus    fundal height value
     * @param fhr       fetal heart rate value
     * @param fm        fetal movement value
     * @param position  presentation and position value
     * @param comments  comments value
     * @param nextVisit next visit value
     * @param initials  initials value
     * @since 2027-01-01
     */
    public record PrenatalVisitRow(
            int number,
            String date,
            String ga,
            String bp,
            String urine,
            String wt,
            String fundus,
            String fhr,
            String fm,
            String position,
            String comments,
            String nextVisit,
            String initials) {
    }
}
