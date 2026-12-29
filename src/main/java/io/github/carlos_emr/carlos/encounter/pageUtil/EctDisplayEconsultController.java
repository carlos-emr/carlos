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
import java.util.Date;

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
 * reader it lists them to ({@link EconsultReports#listsReports}).</p>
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
        int demoNo = EconsultReports.parsePositiveInt(rawDemo);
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

        if (!EconsultReports.canReadReports(securityInfoManager, loggedInInfo, rawDemo)) {
            return true;
        }

        for (Document doc : EconsultReports.newestFirst(consultationManager.getEconsultDocuments(loggedInInfo, demoNo))) {
            NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
            String rawDesc = EconsultReports.reportTitle(doc);
            Date obsDate = EconsultReports.reportDate(doc);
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

    @GetOrPostMapping("/encounter/displayEconsultation")
    @RequiresSignIn("checks _eChart for the patient; a box that needs a right the user lacks stays empty")
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/encounter/LeftNavBarError.jsp", onFailure = true)
    public String displayEconsultation(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws IOException, ServletException {
        return execute(request, response, messages);
    }
}
