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
 *
 * Modifications by CARLOS Contributors, 2026: extracted from encounter/formlist.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.encounter.data.FormListPageCalculator;
import io.github.carlos_emr.carlos.form.engine.history.ChartForms;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.history.HistoryEntry;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * Assembles {@link CarlosFormListViewModel} for the paginated chart Forms list
 * ({@code encounter/formlist.jsp}, issue #5684).
 */
@Component
public class CarlosFormListViewModelAssembler {

    private final FormHistory formHistory;

    /**
     * Creates the assembler with the form-history service.
     *
     * @param formHistory FormHistory used to read the patient's saved forms and problems
     */
    public CarlosFormListViewModelAssembler(FormHistory formHistory) {
        this.formHistory = formHistory;
    }

    /**
     * Loads and paginates all saved forms for a patient across every form type while preserving
     * per-type "(current)" highlight tracking across page boundaries.
     *
     * @param user        LoggedInInfo authenticated clinician
     * @param contextPath String servlet context path prefix for generated links
     * @param demoNo      String requested patient demographic identifier
     * @param provNo      String optional provider identifier carried into form and paging links
     * @param limit1      String optional start index request parameter
     * @param limit2      String optional page size request parameter
     * @return CarlosFormListViewModel ready for rendering
     * @throws IllegalArgumentException if {@code demoNo} is not a positive integer identifier
     * @throws SecurityException        if the user lacks permission to view the patient's forms
     */
    public CarlosFormListViewModel assemble(
            LoggedInInfo user,
            String contextPath,
            String demoNo,
            String provNo,
            String limit1,
            String limit2) {
        String patient = PatientRecordAccess.canonicalizePositiveDemographicNo(demoNo);
        if (patient == null) {
            throw new IllegalArgumentException("Invalid demographic_no");
        }
        String baseContext = Objects.toString(contextPath, "");
        ChartForms chartForms = formHistory.chart(user, Integer.parseInt(patient));

        // Sum every form type before calculating the page window so bounds and Next stay accurate.
        List<EctFormData.PatientForm[]> patientFormsByType = new ArrayList<>();
        int totalFormRows = 0;
        for (List<HistoryEntry> records : chartForms.byForm(EctFormData.CHART_ORDER)) {
            EctFormData.PatientForm[] pforms = records.stream()
                    .map(EctFormData.PatientForm::new)
                    .sorted(EctFormData.PatientForm.CREATED_DATE_COMPARATOR)
                    .toArray(EctFormData.PatientForm[]::new);
            patientFormsByType.add(pforms);
            totalFormRows += pforms.length;
        }
        FormListPageCalculator.Page formListPage = FormListPageCalculator.calculate(limit1, limit2, totalFormRows);

        List<CarlosFormListViewModel.Problem> problems = new ArrayList<>();
        for (HandlerProblem problem : chartForms.problems()) {
            problems.add(new CarlosFormListViewModel.Problem(problem.label(), problem.clinical()));
        }

        List<CarlosFormListViewModel.FormRow> rows = new ArrayList<>();
        int formRowIndex = 0;
        for (int j = 0; j < patientFormsByType.size(); j++) {
            EctFormData.PatientForm[] pforms = patientFormsByType.get(j);
            String currentCreated = "";
            for (int i = 0; i < pforms.length; i++, formRowIndex++) {
                EctFormData.PatientForm pfrm = pforms[i];
                String created = pfrm.getCreated();
                // Track "(current)" before skipping off-page rows so the next page's first row stays accurate.
                boolean currentRow = !Objects.equals(currentCreated, created);
                currentCreated = created;
                if (!formListPage.contains(formRowIndex)) {
                    continue;
                }
                String edited = pfrm.edited == null ? "" : pfrm.getEdited();
                String winName = pfrm.getFormName() + patient + created;
                long hash = Math.abs((long) winName.hashCode());
                String formUrl = buildFormUrl(baseContext, pfrm.jsp, provNo);
                rows.add(new CarlosFormListViewModel.FormRow(
                        pfrm.getFormName(),
                        created,
                        edited,
                        pfrm.problem,
                        hash + "started",
                        formUrl,
                        currentRow,
                        resolveRowClass(currentRow, j, i)));
            }
        }

        String previousUrl = buildPagingUrl(baseContext, patient, provNo, formListPage.previousOffset(), formListPage.size());
        String nextUrl = buildPagingUrl(baseContext, patient, provNo, formListPage.nextOffset(), formListPage.size());

        return new CarlosFormListViewModel(
                problems,
                rows,
                formListPage.hasPrevious(),
                formListPage.hasNext(),
                previousUrl,
                nextUrl);
    }

    private static String buildFormUrl(String contextPath, String rawPath, String provNo) {
        if (rawPath == null || rawPath.isEmpty()) {
            return "";
        }
        String path = provNo == null ? rawPath : LocalAddress.of(rawPath).with("provNo", provNo).toString();
        return contextPath + path;
    }

    private static String buildPagingUrl(String contextPath, String patient, String provNo, int limit1, int limit2) {
        LocalAddress paging = LocalAddress.of("/encounter/ViewFormlist")
                .with("demographic_no", patient);
        if (provNo != null) {
            paging.with("provider_no", provNo);
        }
        paging.with("limit1", limit1).with("limit2", limit2);
        return contextPath + paging;
    }

    private static String resolveRowClass(boolean currentRow, int typeIndex, int rowIndex) {
        if (currentRow) {
            return "formlist-row-current";
        }
        if (typeIndex % 2 == 0) {
            return rowIndex % 2 == 0 ? "formlist-row-weak" : "formlist-row-deep";
        }
        return rowIndex % 2 == 0 ? "formlist-row-white" : "formlist-row-alt";
    }
}
