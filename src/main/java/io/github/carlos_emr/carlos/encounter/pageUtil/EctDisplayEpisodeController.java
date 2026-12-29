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
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;

@PageController
public class EctDisplayEpisodeController extends EctDisplayController {

    private static final String cmd = "episode";
    private final EpisodeDao episodeDao;

    public EctDisplayEpisodeController(EpisodeDao episodeDao, SecurityInfoManager securityInfoManager,
            OscarAppointmentDao oscarAppointmentDao) {
        super(securityInfoManager, oscarAppointmentDao);
        this.episodeDao = episodeDao;
    }

    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, PageMessages messages,
            NavBarDisplayDAO Dao) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(request), "_newCasemgmt.episode",
                io.github.carlos_emr.carlos.managers.SecurityInfoManager.READ, bean.demographicNo)) {
            return true;
        } else {
            try {
                String appointmentNo = request.getParameter("appointment_no");

                //Set lefthand module heading and link
                String winName = "episode" + bean.demographicNo;
                String pathview, pathedit;

                pathview = request.getContextPath() + "/Episode?method=list&demographicNo=" + bean.demographicNo;
                pathedit = request.getContextPath() + "/Episode?method=edit&demographicNo=" + bean.demographicNo;


                String url;
                Dao.setLeftHeading(messages.text("global.episode"));
                Dao.setLeftPopup(500, 900, winName, pathview);

                //set right hand heading link
                winName = "AddEpisode" + bean.demographicNo;
                Dao.setRightPopup(500, 600, winName, pathedit);
                Dao.setRightHeadingID(cmd);


                List<Episode> episodes = episodeDao.findAllCurrent(Integer.parseInt(bean.demographicNo));

                for (Episode episode : episodes) {
                    NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
                    String itemHeader = StringUtils.maxLenString(episode.getDescription(), MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES);
                    item.setLinkTitle(itemHeader);
                    item.setTitle(SafeEncode.forHtmlContent(itemHeader));
                    item.setDate(episode.getStartDate());
                    long hash = NavBarDisplayDAO.popupWindowHash(winName);
                    url = "popupPage(500,900,'" + hash + "','" + request.getContextPath() + "/Episode?method=edit&episode.id=" + episode.getId() + "'); return false;";
                    item.setURL(url);
                    Dao.addItem(item);
                }

            } catch (Exception e) {
                MiscUtils.getLogger().error("Error", e);
                return false;
            }
            return true;
        }
    }

    public String getCmd() {
        return cmd;
    }

    @GetOrPostMapping("/encounter/displayEpisodes")
    @RequiresSignIn("checks _eChart for the patient; a box that needs a right the user lacks stays empty")
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/encounter/LeftNavBarError.jsp", onFailure = true)
    public String displayEpisodes(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws IOException, ServletException {
        return execute(request, response, messages);
    }
}
