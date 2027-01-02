/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.List;

/**
 * Immutable page models for {@code DisplayHistory.jsp} and {@code HistoryIndex.jsp}.
 *
 * @since 2027-01-01
 */
public final class CarlosMeasurementHistoryViewModel {

    private CarlosMeasurementHistoryViewModel() {
    }

    /**
     * DataTables localization setting.
     *
     * @param url String path to the DataTables i18n JSON resource
     */
    public record DataTablesLanguage(String url) {
    }

    /**
     * Model for {@code DisplayHistory.jsp}.
     *
     * @param demographicNo      int patient demographic number
     * @param demo               String patient demographic number as text
     * @param patientNameAge     String formatted patient name, sex, and age
     * @param type               String measurement type code
     * @param historyPage        int zero-based page index
     * @param pageNumber         int one-based page number for display
     * @param moreReadings       boolean whether a following page of readings exists
     * @param canDelete          boolean whether the user holds {@code _flowsheet} write access
     * @param canPlot            boolean whether the first reading's type supports plotting
     * @param previousPageUrl    String URL for the previous page, or {@code null}
     * @param nextPageUrl        String URL for the next page, or {@code null}
     * @param historyIndexUrl    String URL for the patient's measurement history index
     * @param graphUrl           String URL for plotting this measurement type
     * @param dataTablesLanguage DataTablesLanguage localization JSON URL wrapper
     * @param rows               List of rendered measurement rows
     */
    public record HistoryPage(
            int demographicNo,
            String demo,
            String patientNameAge,
            String type,
            int historyPage,
            int pageNumber,
            boolean moreReadings,
            boolean canDelete,
            boolean canPlot,
            String previousPageUrl,
            String nextPageUrl,
            String historyIndexUrl,
            String graphUrl,
            DataTablesLanguage dataTablesLanguage,
            List<HistoryRow> rows) {

        public HistoryPage {
            rows = List.copyOf(rows);
        }
    }

    /**
     * One historical reading row on {@code DisplayHistory.jsp}.
     *
     * @param id               int measurement primary key
     * @param type             String measurement type code
     * @param typeDescription  String measurement type description tooltip
     * @param providerName     String formatted entering provider name
     * @param blankInstruction boolean {@code true} when legacy instruction equals {@code "NULL"}
     * @param measuringInstrc  String stored measuring instruction text
     * @param dataField        String stored measurement value
     * @param sourceLabUrl     String URL to the originating lab, or {@code null}
     * @param comments         String stored comments
     * @param dateObserved     String formatted observation date ({@code yyyy-MM-dd})
     * @param dateEntered      String formatted entry date ({@code yyyy-MM-dd})
     */
    public record HistoryRow(
            int id,
            String type,
            String typeDescription,
            String providerName,
            boolean blankInstruction,
            String measuringInstrc,
            String dataField,
            String sourceLabUrl,
            String comments,
            String dateObserved,
            String dateEntered) {
    }

    /**
     * Model for {@code HistoryIndex.jsp}.
     *
     * @param demographicNo      int patient demographic number
     * @param demo               String patient demographic number as text
     * @param type               String optional preselected type hidden input
     * @param errorMessages      List of popped session error messages
     * @param infoMessages       List of popped session info messages
     * @param dataTablesLanguage DataTablesLanguage localization JSON URL wrapper
     * @param rows               List of measurement types recorded for the patient
     */
    public record IndexPage(
            int demographicNo,
            String demo,
            String type,
            List<String> errorMessages,
            List<String> infoMessages,
            DataTablesLanguage dataTablesLanguage,
            List<IndexRow> rows) {

        public IndexPage {
            errorMessages = List.copyOf(errorMessages);
            infoMessages = List.copyOf(infoMessages);
            rows = List.copyOf(rows);
        }
    }

    /**
     * One measurement type row on {@code HistoryIndex.jsp}.
     *
     * @param type            String measurement type code
     * @param typeDescription String measurement type description
     * @param historyUrl      String URL to display the reading history for this type
     */
    public record IndexRow(String type, String typeDescription, String historyUrl) {
    }
}
