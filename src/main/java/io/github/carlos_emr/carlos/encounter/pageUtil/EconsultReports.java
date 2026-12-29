/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

/**
 * The eConsult reports imported into a patient's chart: who may read them, and their order, date and title. The
 * panel of the eChart, the ChartSpace block and the two boxes with documents show the same reports by it.
 *
 * @since 2026-12-29
 */
public final class EconsultReports {

    private EconsultReports() {
    }

    /**
     * Whether the reader finds the patient's eConsult reports in their own tile (and in ChartSpace's
     * eConsult block): the rights of {@link #canReadReports} and the chart's own gate for the module,
     * {@code _econsult}. When not, the Documents boxes list them.
     *
     * @param security      SecurityInfoManager resolving the reader's rights
     * @param reader        LoggedInInfo the signed-in user
     * @param demographicNo String the patient
     * @return boolean {@code true} when the reports are listed there for this reader
     */
    public static boolean listsReports(SecurityInfoManager security, LoggedInInfo reader, String demographicNo) {
        return canReadReports(security, reader, demographicNo)
                && NavBarModuleAccess.canReadModuleObject(security, reader, "_econsult", demographicNo);
    }

    /**
     * Whether the reader may list and open the patient's eConsult reports. The rights without a patient
     * are those the managers and the document viewer ask for.
     *
     * @param security      SecurityInfoManager resolving the reader's rights
     * @param reader        LoggedInInfo the signed-in user
     * @param demographicNo String the patient
     * @return boolean {@code true} when every right is held and the patient's record is open to the reader
     */
    public static boolean canReadReports(SecurityInfoManager security, LoggedInInfo reader, String demographicNo) {
        int patient = parsePositiveInt(demographicNo);
        return patient > 0
                && security.hasPrivilege(reader, "_con", SecurityInfoManager.READ, String.valueOf(patient))
                && security.hasPrivilege(reader, "_con", SecurityInfoManager.READ, null)
                && security.hasPrivilege(reader, "_newCasemgmt.documents", SecurityInfoManager.READ, null)
                && security.hasPrivilege(reader, "_edoc", SecurityInfoManager.READ, null)
                && security.isAllowedAccessToPatientRecord(reader, patient);
    }

    /**
     * @param reports the patient's eConsult documents, or {@code null}
     * @return the numbered ones by {@link #reportDate}, newest first and undated last
     */
    public static List<Document> newestFirst(List<Document> reports) {
        return reports == null ? List.of() : reports.stream()
                .filter(report -> report != null && report.getDocumentNo() != null)
                .sorted(Comparator.comparing(EconsultReports::reportDate,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    /** @return the report's observation date, else the date it was stored, else {@code null} */
    public static Date reportDate(Document report) {
        return report.getObservationdate() != null ? report.getObservationdate() : report.getUpdatedatetime();
    }

    /** @return the report's stored description as plain text, or "eConsult" for a blank one */
    public static String reportTitle(Document report) {
        return report.getDocdesc() == null || report.getDocdesc().isBlank() ? "eConsult" : report.getDocdesc().trim();
    }

    static int parsePositiveInt(String raw) {
        if (raw == null || raw.isBlank() || !raw.trim().matches("^[0-9]{1,9}$")) {
            return -1;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }
}
