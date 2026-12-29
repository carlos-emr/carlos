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
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class EctDisplayMsgController extends EctDisplayController {

    private static final String cmd = "msgs";
    private final transient MessagingManager messagingManager;

    /**
     * Constructs an {@code EctDisplayMsgController} resolving collaborators via {@link SpringUtils}.
     */
    public EctDisplayMsgController() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(MessagingManager.class));
    }

    /**
     * Constructs an {@code EctDisplayMsgController} with explicit collaborator dependencies.
     *
     * @param securityInfoManager SecurityInfoManager for patient and privilege checks
     * @param messagingManager MessagingManager for demographic message lookups
     */
    public EctDisplayMsgController(SecurityInfoManager securityInfoManager,
            MessagingManager messagingManager) {
        super(securityInfoManager);
        this.messagingManager = messagingManager;
    }

    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, NavBarDisplayDAO Dao) {
        LoggedInInfo loggedInInfo = getLoggedInInfo(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", "r", null)) {
            return true; //Oscar message link won't show up on new CME screen.
        } else {
            //set text for lefthand module title
            Dao.setLeftHeading(getText("encounter.LeftNavBar.Messages"));

            //set link for lefthand module title
            String winName = "ViewMsg" + bean.demographicNo;
            Dao.setLeftPopup(600, 900, winName, request.getContextPath() + "/messenger/DisplayDemographicMessages?orderby=date&boxType=3&demographic_no=" + bean.demographicNo + "&providerNo=" + bean.providerNo + "&userName=" + SafeEncode.forUriComponent(bean.userName));

            //set the right hand heading link
            winName = "SendMsg" + bean.demographicNo;
            Dao.setRightPopup(700, 960, winName, request.getContextPath() + "/messenger/SendDemoMessage?demographic_no=" + bean.demographicNo);
            Dao.setRightHeadingID(cmd);  //no menu so set div id to unique id for this action

            // set lefthand data link
            int demographicNo = Integer.parseInt(bean.demographicNo);
            List<MessageTbl> messageTblList = messagingManager.getMessagesLinkedToDemographic(loggedInInfo, demographicNo);
            int msgId;
            String msgSubject;
            String msgDate;
            String url;
            int hash;

            for (MessageTbl message : messageTblList) {
                msgId = message.getId();
                msgSubject = message.getSubject();
                Date date = message.getDate();
                NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
                item.setDate(date);
                hash = winName.hashCode();
                hash = hash < 0 ? hash * -1 : hash;

                msgDate = new SimpleDateFormat("dd-M-yyyy", request.getLocale()).format(date);

                // The chart's patient goes with the message: a provider who is neither its sender nor a
                // recipient may read a message linked to a chart they can open, and ViewMessage checks
                // that link against the patient named here (#6934).
                url = "popupPage(600,900,'" + hash + "','" + request.getContextPath() + "/messenger/ViewMessage?from=encounter&boxType=0&messageID=" + msgId
                        + "&demographic_no=" + demographicNo + "'); return false;";
                item.setURL(url);
                // The navbar prints titles as HTML; a subject is typed by whoever sent the message (#7107).
                item.setTitle(SafeEncode.forHtmlContent(StringUtils.maxLenString(msgSubject, MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES)));
                item.setLinkTitle(msgSubject + " " + msgDate);
                Dao.addItem(item);
            }

            return true;
        }
    }

    public String getCmd() {
        return cmd;
    }

    @RequestMapping(path = "/encounter/displayMessages", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/encounter/LeftNavBarError.jsp", onFailure = true)
    public String displayMessages() throws IOException, ServletException {
        return execute();
    }
}
