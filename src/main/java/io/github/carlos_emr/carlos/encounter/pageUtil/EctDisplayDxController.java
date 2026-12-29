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

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBean;
import io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBeanHandler;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.text.DateFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Vector;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class EctDisplayDxController extends EctDisplayController {
    private String cmd = "Dx";

    final transient PartialDateDao partialDateDao;

    /**
     * Constructs an {@code EctDisplayDxController} resolving collaborators via {@link SpringUtils}.
     */
    public EctDisplayDxController() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(PartialDateDao.class));
    }

    /**
     * Constructs an {@code EctDisplayDxController} with explicit collaborator dependencies.
     *
     * @param securityInfoManager SecurityInfoManager for patient and privilege checks
     * @param partialDateDao PartialDateDao for partial date formatting lookups
     */
    public EctDisplayDxController(SecurityInfoManager securityInfoManager,
            PartialDateDao partialDateDao) {
        super(securityInfoManager);
        this.partialDateDao = partialDateDao;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, NavBarDisplayDAO Dao) {

        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(request), "_dxresearch", "r", null)) {
            return true; //Dx link won't show up on new CME screen.
        } else {

            //set lefthand module heading and link
            String winName = "Disease" + bean.demographicNo;
            String dxPath = request.getContextPath() + "/oscarResearch/dxresearch/setupDxResearch?demographicNo=" + bean.demographicNo + "&providerNo=" + bean.providerNo + "&quickList=";
            Dao.setLeftHeading(getText("encounter.LeftNavBar.DxRegistry"));
            Dao.setLeftPopup(580, 900, winName, dxPath);

            //set righthand link to same as left so we have visual consistency with other modules
            Dao.setRightPopup(580, 900, winName, dxPath);
            Dao.setRightHeadingID(cmd);  //no menu so set div id to unique id for this action

            //grab all of the diseases associated with patient and add a list item for each
            String dbFormat = "yyyy-MM-dd";

            DateFormat formatter = new SimpleDateFormat(dbFormat);
            DateFormat formatter2 = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

            String serviceDateStr;
            Date date;
            dxResearchBeanHandler hd = new dxResearchBeanHandler(bean.demographicNo);
            Vector diseases = hd.getDxResearchBeanVector();

            for (int idx = 0; idx < diseases.size(); ++idx) {
                NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
                dxResearchBean dxBean = (dxResearchBean) diseases.get(idx);

                if (!dxBean.getStatus().equals("A"))
                    continue;

                if (dxBean.getStatus() != null && dxBean.getStatus().equalsIgnoreCase("C")) {
                    item.setColour("000000");
                }

                String dateStr = dxBean.getEnd_date();
                String startDate = dxBean.getStart_date();

                try {
                    date = formatter.parse(dateStr);
                    if (startDate.length() == 4 || startDate.length() == 7) {
                        serviceDateStr = partialDateDao.getDatePartial(startDate, PartialDate.DXRESEARCH, Integer.parseInt(dxBean.getDxResearchNo()), PartialDate.DXRESEARCH_STARTDATE);
                    } else {
                        Date sDate = formatter.parse(startDate);
                        serviceDateStr = DateUtils.formatDate(sDate, request.getLocale());
                    }
                    item.setDate(date);
                } catch (ParseException ex) {
                    MiscUtils.getLogger().debug("EctDisplayDxAction: Error creating date " + ex.getMessage());
                    serviceDateStr = startDate;
                    //date = new Date(System.currentTimeMillis());
                    date = null;
                }


                String strTitle = StringUtils.maxLenString(dxBean.getDescription(), MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES);

                item.setTitle(SafeEncode.forHtmlContent(strTitle));
                item.setLinkTitle(dxBean.getDescription() + " " + serviceDateStr);
                item.setURL("return false;");
                Dao.addItem(item);
            }
            Dao.sortItems(NavBarDisplayDAO.DATESORT_ASC);
            return true;
        }
    }

    public String getCmd() {
        return cmd;
    }

    @RequestMapping(path = "/encounter/displayDisease", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/encounter/LeftNavBarError.jsp", onFailure = true)
    public String displayDisease() throws IOException, ServletException {
        return execute();
    }
}
