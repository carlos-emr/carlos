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

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.EpisodeDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Episode;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.StringUtils;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;

@PageController
public class EctDisplayPregnancyController extends EctDisplayController {

    private static final String CMD = "pregnancy";
    private final transient EpisodeDao episodeDao;

    public EctDisplayPregnancyController(SecurityInfoManager securityInfoManager,
            EpisodeDao episodeDao,
            OscarAppointmentDao oscarAppointmentDao) {
        super(securityInfoManager, oscarAppointmentDao);
        this.episodeDao = episodeDao;
    }

    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, PageMessages messages,
            NavBarDisplayDAO dao) {
        SecurityInfoManager security = this.securityInfoManager;
        LoggedInInfo info = getLoggedInInfo(request);
        int patient = Integer.parseInt(EncounterPatientContext.requireDemographicNo(request));
        if (!security.isAllowedAccessToPatientRecord(info, patient)
                || !security.hasPrivilege(info, "_pregnancy", "r", patient)
                || !security.hasPrivilege(info, "_newCasemgmt.pregnancy", "r", patient)) return true;

        String root = request.getContextPath();
        String ofPatient = "?demographicNo=" + patient;
        String window = CMD + patient;
        dao.setLeftHeading(messages.text("global.pregnancy"));
        dao.setLeftPopup(500, 900, window, root + "/Pregnancy" + ofPatient);
        if (security.hasPrivilege(info, "_pregnancy", "w", patient)) {
            dao.setRightHeadingID("5");
            dao.setRightURL("return !showMenu('5', event);");
            dao.setMenuHeader("Pregnancy Type");
            String[][] types = {{"72892002", "Normal"}, {"47200007", "High Risk"}, {"16356006", "Multiple"}, {"34801009", "Ectopic"}};
            for (String[] type : types) {
                dao.addPopUpMenu(500, 900, "AddPregnancy" + patient, root + "/PregnancyNew" + ofPatient + "&code=" + type[0]);
                dao.addPopUpText(type[1]);
            }
        }
        List<String> codes = List.of("72892002", "47200007", "16356006", "34801009");
        for (Episode episode : episodeDao.findCurrentByCodeTypeAndCodes(patient, "SnomedCore", codes)) {
            addEpisode(dao, episode, root + "/PregnancyEdit" + ofPatient, window, false);
        }
        for (Episode episode : episodeDao.findCompletedByCodeTypeAndCodes(patient, "SnomedCore", codes)) {
            addEpisode(dao, episode, root + "/PregnancyEdit" + ofPatient, window, true);
        }
        return true;
    }

    private void addEpisode(NavBarDisplayDAO dao, Episode episode, String address, String window, boolean completed) {
        NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
        String title = StringUtils.maxLenString(episode.getDescription(), MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES);
        item.setTitle((completed ? "Completed: " : "") + SafeEncode.forHtmlContent(title == null ? "" : title));
        // LeftNavBarDisplay encodes the tooltip attribute; the title permits deliberate HTML.
        item.setLinkTitle(episode.getNotes() == null ? "" : episode.getNotes());
        item.setDate(episode.getStartDate());
        item.setURL("popupPage(500,900,'" + SafeEncode.forJavaScript(window) + "','"
                + SafeEncode.forJavaScript(address + "&episodeId=" + episode.getId()) + "'); return false;");
        dao.addItem(item);
    }

    public String getCmd() {
        return CMD;
    }

    @GetOrPostMapping("/encounter/displayPregnancies")
    @RequiresSignIn("checks _eChart for the patient; a box that needs a right the user lacks stays empty")
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/encounter/LeftNavBarError.jsp", onFailure = true)
    public String displayPregnancies(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws IOException, ServletException {
        return execute(request, response, messages);
    }
}
