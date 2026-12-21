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
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Date;
import java.util.List;

/**
 * Clean-room encounter left-navigation tile mapped to {@code encounter/displayEconsultation}
 * displaying imported eConsult documents for the active patient chart.
 *
 * <p>Enforces {@code _con r} privilege, retrieves eConsult documents via
 * {@link ConsultationManager#getEconsultDocuments(LoggedInInfo, int)}, and encodes every
 * rendered title through {@link SafeEncode#forHtmlContent(String)} after truncation so HTML
 * entities can never be split or bypassed.</p>
 *
 * @since 2026-12-21
 */
public class EctDisplayEconsult2Action extends EctDisplayAction {

    private static final String CMD = "eConsult";

    private transient ConsultationManager consultationManager;

    /**
     * Resolves both collaborators from {@link SpringUtils} when the action is built, as the issue
     * #3043 constructor contract requires. Struts itself does not use this constructor: its Spring
     * object factory autowires the two-argument one.
     */
    public EctDisplayEconsult2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(ConsultationManager.class));
    }

    /**
     * Binds the given collaborators without any {@link SpringUtils} lookup. The security manager
     * goes through {@link EctDisplayAction#EctDisplayAction(SecurityInfoManager)}: assigning it
     * here instead would leave Java's implicit {@code super()} to fetch one from Spring first.
     *
     * @param securityInfoManager privilege and patient-record access checks
     * @param consultationManager source of the patient's eConsult documents
     */
    public EctDisplayEconsult2Action(
            SecurityInfoManager securityInfoManager,
            ConsultationManager consultationManager) {
        super(securityInfoManager);
        this.consultationManager = consultationManager;
    }

    @Override
    public String getCmd() {
        return CMD;
    }

    @Override
    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, NavBarDisplayDAO dao) {
        LoggedInInfo loggedInInfo = getLoggedInInfo(request);
        if (loggedInInfo == null || bean == null || securityInfoManager == null) {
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
        String heading = resolveHeading();
        dao.setLeftHeading(heading);
        dao.setLeftPopup(700, 960, "eConsult" + demoNo, contextPath + "/econsult?demographicNo=" + demoNo);
        dao.setRightPopup(700, 960, "newEconsult" + demoNo, contextPath + "/econsult?demographicNo=" + demoNo);
        dao.setRightHeadingID(CMD);

        ConsultationManager manager = resolveConsultationManager();
        if (manager == null) {
            return true;
        }

        List<Document> econsultDocs = manager.getEconsultDocuments(loggedInInfo, demoNo);
        if (econsultDocs == null) {
            return true;
        }
        for (Document doc : econsultDocs) {
            if (doc == null || doc.getDocumentNo() == null) {
                continue;
            }
            NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
            String rawDesc = (doc.getDocdesc() != null && !doc.getDocdesc().isBlank())
                    ? doc.getDocdesc().trim()
                    : "eConsult";
            Date obsDate = doc.getObservationdate() != null
                    ? doc.getObservationdate()
                    : doc.getUpdatedatetime();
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

    private ConsultationManager resolveConsultationManager() {
        if (this.consultationManager == null) {
            this.consultationManager = SpringUtils.getBean(ConsultationManager.class);
        }
        return this.consultationManager;
    }

    private String resolveHeading() {
        String key = "encounter.LeftNavBar.eConsult";
        try {
            String text = getText(key);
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
}
