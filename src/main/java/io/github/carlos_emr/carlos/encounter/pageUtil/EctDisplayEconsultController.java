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

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.integration.launch.service.ContextualLaunchService;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

import org.springframework.beans.factory.ObjectProvider;

/**
 * Clean-room encounter left-navigation tile mapped to {@code encounter/displayEconsultation}
 * displaying imported eConsult documents for the active patient chart.
 *
 * <p>Enforces {@code _con r} privilege, retrieves eConsult documents via
 * {@link ConsultationManager#getEconsultDocuments(LoggedInInfo, int)}, and encodes every
 * rendered title through {@link SafeEncode#forHtmlContent(String)} after truncation so HTML
 * entities can never be split or bypassed.</p>
 *
 * <p>Every chart asks for this tile. Its links open {@code /econsult}, so they are offered only when
 * the launch is configured; without them and without a report the chart goes without the tile
 * ({@link #isLeftOutWhenUnused()}). The Documents boxes leave eConsult documents to it only for a
 * reader it lists them to ({@link #listsReports}).</p>
 *
 * @since 2026-12-21
 */
@PageController
public class EctDisplayEconsultController extends EctDisplayController {

    private static final String CMD = "eConsult";

    private final ConsultationManager consultationManager;
    private final ObjectProvider<ContextualLaunchService> contextualLaunchService;

    public EctDisplayEconsultController(
            SecurityInfoManager securityInfoManager,
            ConsultationManager consultationManager,
            OscarAppointmentDao oscarAppointmentDao,
            ObjectProvider<ContextualLaunchService> contextualLaunchService) {
        super(securityInfoManager, oscarAppointmentDao);
        this.consultationManager = consultationManager;
        this.contextualLaunchService = contextualLaunchService;
    }

    @Override
    public String getCmd() {
        return CMD;
    }

    @Override
    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, PageMessages messages,
            NavBarDisplayDAO dao) {
        LoggedInInfo loggedInInfo = getLoggedInInfo(request);
        if (bean == null) {
            return false;
        }
        String rawDemo = bean.getDemographicNo();
        if (rawDemo == null || rawDemo.isBlank()) {
            rawDemo = bean.demographicNo;
        }
        int demoNo = parsePositiveInt(rawDemo);
        if (demoNo <= 0) {
            return false;
        }
        if (!securityInfoManager.hasPrivilege(
                loggedInInfo, "_con", SecurityInfoManager.READ, String.valueOf(demoNo))
                || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demoNo)) {
            return false;
        }

        String contextPath = request.getContextPath() != null ? request.getContextPath() : "";
        dao.setLeftHeading(resolveHeading(messages));
        if (isLaunchConfigured()) {
            dao.setLeftPopup(700, 960, "eConsult" + demoNo, contextPath + "/econsult?demographicNo=" + demoNo);
            dao.setRightPopup(700, 960, "newEconsult" + demoNo, contextPath + "/econsult?demographicNo=" + demoNo);
            dao.setRightHeadingID(CMD);
        }

        if (!canReadReports(securityInfoManager, loggedInInfo, rawDemo)) {
            return true;
        }

        for (Document doc : newestFirst(consultationManager.getEconsultDocuments(loggedInInfo, demoNo))) {
            NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
            String rawDesc = reportTitle(doc);
            Date obsDate = reportDate(doc);
            String dateLabel = obsDate != null ? DateUtils.formatDate(obsDate, request.getLocale()) : "";

            String docUrl = "popupPage(700, 960, 'eConsultDoc" + doc.getDocumentNo() + "', '"
                    + contextPath + "/documentManager/ManageDocument?method=display&doc_no="
                    + doc.getDocumentNo() + "'); return false;";
            item.setURL(docUrl);
            item.setDate(obsDate);
            item.setLinkTitle(dateLabel.isEmpty() ? rawDesc : rawDesc + " (" + dateLabel + ")");
            item.setTitle(SafeEncode.forHtmlContent(
                    StringUtils.maxLenString(rawDesc, MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES)));
            dao.addItem(item);
        }
        return true;
    }

    @Override
    protected boolean isLeftOutWhenUnused() {
        return true;
    }

    /**
     * Whether the reader finds the patient's eConsult reports in this tile (and in ChartSpace's
     * eConsult block): the rights of {@link #canReadReports} and the chart's own gate for the module,
     * {@code _econsult}. When not, the Documents boxes list them.
     *
     * @param security      SecurityInfoManager resolving the reader's rights
     * @param reader        LoggedInInfo the signed-in user
     * @param demographicNo String the patient
     * @return boolean {@code true} when the reports are listed here for this reader
     */
    public static boolean listsReports(SecurityInfoManager security, LoggedInInfo reader, String demographicNo) {
        return canReadReports(security, reader, demographicNo)
                && canReadModuleObject(security, reader, "_econsult", demographicNo);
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
                .sorted(Comparator.comparing(EctDisplayEconsultController::reportDate,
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

    /** The launch state is a convenience here: when it cannot be read, the reports are still listed. */
    private boolean isLaunchConfigured() {
        try {
            return contextualLaunchService.getObject().isEnabled();
        } catch (RuntimeException e) {
            MiscUtils.getLogger().warn("eConsult launch state could not be read; the chart offers no launch link: {}",
                    LogSafe.exceptionTrace(e));
            return false;
        }
    }

    private String resolveHeading(PageMessages messages) {
        String key = "encounter.LeftNavBar.eConsult";
        try {
            String text = messages.text(key);
            return (text == null || text.isBlank() || key.equals(text)) ? "eConsult" : text;
        } catch (RuntimeException ignored) {
            return "eConsult";
        }
    }

    private static int parsePositiveInt(String raw) {
        if (raw == null || raw.isBlank() || !raw.trim().matches("^[0-9]{1,9}$")) {
            return -1;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    @GetOrPostMapping("/encounter/displayEconsultation")
    @RequiresSignIn("checks _eChart for the patient; a box that needs a right the user lacks stays empty")
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/encounter/LeftNavBarError.jsp", onFailure = true)
    public String displayEconsultation(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws IOException, ServletException {
        return execute(request, response, messages);
    }
}
