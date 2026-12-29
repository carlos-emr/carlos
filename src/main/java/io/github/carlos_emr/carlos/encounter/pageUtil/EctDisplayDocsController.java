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
import io.github.carlos_emr.carlos.util.plugin.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao.DocumentType;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.EDocUtil.EDocSort;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.util.StringUtils;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.*;

@PageController
public class EctDisplayDocsController extends EctDisplayController {
    private static Logger logger = MiscUtils.getLogger();

    private static final String cmd = "docs";
    private final UserPropertyDAO userPropertyDAO;

    public EctDisplayDocsController(UserPropertyDAO userPropertyDAO, SecurityInfoManager securityInfoManager,
            OscarAppointmentDao oscarAppointmentDao) {
        super(securityInfoManager, oscarAppointmentDao);
        this.userPropertyDAO = userPropertyDAO;
    }

    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, PageMessages messages,
            NavBarDisplayDAO Dao) {

        LoggedInInfo loggedInInfo = getLoggedInInfo(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "r", null)) {
            return true; // documents link won't show up on new CME screen.
        } else {

            String omitTypeStr = request.getParameter("omit");
            // The eConsult box lists the imported eConsult reports. A reader who does not get that box
            // finds them here, so a report is never missing from the chart without a word.
            if (EctDisplayEconsultController.listsReports(securityInfoManager, loggedInInfo, bean.demographicNo)) {
                omitTypeStr += ("," + DocumentType.ECONSULT.getName());
            }
            String[] omitTypes = new String[0];
            if (omitTypeStr != null) {
                omitTypes = omitTypeStr.split(",");
            }
            // add for inbox manager
            boolean inboxflag = IsPropertiesOn.propertiesOn("inboxmnger");
            // set lefthand module heading and link
            String winName = "docs" + bean.demographicNo;
            String leftPath;

            Dao.setLeftHeading(messages.text("encounter.Index.msgDocuments"));
            if (inboxflag) {
                leftPath = request.getContextPath() + "/mod/docmgmtComp/DocList?method=list&&demographic_no=" + bean.demographicNo;
                Dao.setLeftPopup(600, 1024, winName, leftPath);
                Dao.setLeftHeading(messages.text("encounter.Index.inboxManager"));
            } else {
                leftPath = request.getContextPath() + "/documentManager/ViewDocumentReport?"
                        + "function=demographic&doctype=lab&functionid=" + SafeEncode.forUriComponent(bean.demographicNo);
                Dao.setLeftPopup(500, 1115, winName, leftPath);
            }

            // set the right hand heading link to call addDocument in index jsp
            winName = "addDoc" + bean.demographicNo;

            if (inboxflag) {
                Dao.setRightPopup(300, 600, winName, request.getContextPath() + "/mod/docmgmtComp/FileUpload?method=newupload&demographic_no=" + bean.demographicNo);
            } else {
                Dao.setRightPopup(500, 1115, winName, request.getContextPath() + "/documentManager/ViewDocumentReport?"
                        + "function=demographic&doctype=lab&functionid=" + SafeEncode.forUriComponent(bean.demographicNo)
                        + "&mode=add&parentAjaxId=" + SafeEncode.forUriComponent(cmd));
            }
            Dao.setRightHeadingID(cmd); // no menu so set div id to unique id for this action

            ArrayList<EDoc> docList = EDocUtil.listDocs(loggedInInfo, "demographic", bean.demographicNo, null, EDocUtil.PRIVATE, EDocSort.OBSERVATIONDATE, "active");
            UserProperty grouping = userPropertyDAO.getProp(
                    loggedInInfo.getLoggedInProviderNo(), UserProperty.ECHART_GROUP_DOCUMENTS_BY_TYPE);
            boolean fileByType = grouping != null && "true".equals(
                    org.apache.commons.lang3.StringUtils.trimToEmpty(grouping.getValue()));
            Dao.setFiledInFolders(fileByType);
            String untypedFolder = fileByType ? messages.text("encounter.LeftNavBar.docs.otherFolder") : "";
            String serviceDateStr = "";
            String key;
            String title;
            long hash;
            String BGCOLOUR = request.getParameter("hC");
            String url;
            Date date;

            // sort complete list by date descending
            sortByDate(docList);

            boolean isURLjavaScript;
            for (int i = 0; i < docList.size(); i++) {
                isURLjavaScript = false;
                EDoc curDoc = docList.get(i);
                String dispFilename = org.apache.commons.lang3.StringUtils.trimToEmpty(curDoc.getFileName());
                String dispStatus = String.valueOf(curDoc.getStatus());

                boolean skip = false;
                for (int x = 0; x < omitTypes.length; x++) {
                    if (omitTypes[x].equals(curDoc.getType())) {
                        skip = true;
                        break;
                    }
                }
                if (skip) continue;

                if (dispStatus.equals("A")) dispStatus = "active";
                else if (dispStatus.equals("H")) dispStatus = "html";

                String dispDocNo = curDoc.getDocId();
                // The navbar prints titles as HTML, so the stored description is encoded after the
                // urgent marker is added; the urgent branch used to replace the encoded title with the
                // raw description (#7107).
                String rawTitle = EDocUtil.getDocUrgentFlag(dispDocNo) ? "!" + curDoc.getDescription() : curDoc.getDescription();
                title = SafeEncode.forHtml(StringUtils.maxLenString(rawTitle, MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES));

                NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
                date = observationDate(curDoc.getObservationDate());
                serviceDateStr = date == null ? "" : DateUtils.formatDate(date, request.getLocale());

                String user = getProviderNo(request);
                item.setDate(date);
                hash = NavBarDisplayDAO.popupWindowHash(winName);

                if (inboxflag) {
                    String path = IsPropertiesOn.getProperty("DOCUMENT_DIR");
 		    url = "popupPage(700,800,'" + hash + "', '" + request.getContextPath() + "/mod/docmgmtComp/FillARForm?method=showInboxDocDetails&path=" + SafeEncode.forJavaScript(path) + "&demoNo=" + SafeEncode.forJavaScript(bean.demographicNo) + "&name=" + SafeEncode.forJavaScript(dispFilename) + "'); return false;";
                    isURLjavaScript = true;
                } else if (curDoc.isPDF()) {
                    url = "popupPage(window.screen.width,window.screen.height,'" + hash + "','" + request.getContextPath() + "/documentManager/ViewShowDocument?inWindow=true&segmentID=" + SafeEncode.forJavaScript(dispDocNo) + "'); return false;";
                    isURLjavaScript = true;
                } else {
                    url = "popupPage(700,800,'" + hash + "', '" + request.getContextPath() + "/documentManager/ManageDocument?method=display&doc_no=" + SafeEncode.forJavaScript(dispDocNo) + "&providerNo=" + SafeEncode.forJavaScript(user) + "'); return false;";
                }

                // LeftNavBarDisplay.jsp attribute-encodes the link title itself, so it gets the raw
                // description: the HTML-encoded title would show as "&amp;" in the tooltip.
                item.setLinkTitle(rawTitle + serviceDateStr);
                item.setTitle(title);
                key = StringUtils.maxLenString(curDoc.getDescription(), MAX_LEN_KEY, CROP_LEN_KEY, ELLIPSES) + "(" + serviceDateStr + ")";
                if (inboxflag) {
                    if (!EDocUtil.getDocReviewFlag(dispDocNo)) item.setColour("FF0000");
                }
                Dao.addAutoCompleteItem(key, url, BGCOLOUR);
                item.setURL(url);
                item.setURLJavaScript(true);

                if ("true".equals(curDoc.getAbnormal())) {
                    item.setColour("red");
                }

                if (fileByType) {
                    item.setFolder(folderFor(curDoc.getType(), untypedFolder));
                }
                Dao.addItem(item);

            }
            return true;
        }
    }

    /** Documents without a type share the translated catch-all folder. */
    static String folderFor(String documentType, String untypedFolder) {
        String type = org.apache.commons.lang3.StringUtils.trimToEmpty(documentType);
        return type.isEmpty() ? untypedFolder : type;
    }

    /** Newest observation date first, undated last; shared with the ChartSpace Documents block. */
    public static void sortByDate(List<EDoc> list) {
        list.sort(Comparator.comparing((EDoc doc) -> observationDate(doc.getObservationDate()),
                Comparator.nullsLast(Comparator.reverseOrder())));
    }

    /**
     * Strictly parses a document's observation date ({@code yyyy-MM-dd}); shared with the ChartSpace
     * Documents block.
     *
     * @return the date, or {@code null} for a blank or malformed value
     */
    public static Date observationDate(String value) {
        if (value == null || value.isBlank()) return null;
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd");
        format.setLenient(false);
        ParsePosition position = new ParsePosition(0);
        Date date = format.parse(value, position);
        return position.getIndex() == value.length() ? date : null;
    }


    public String getCmd() {
        return cmd;
    }

    @GetOrPostMapping("/encounter/displayDocuments")
    @RequiresSignIn("checks _eChart for the patient; a box that needs a right the user lacks stays empty")
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/encounter/LeftNavBarError.jsp", onFailure = true)
    public String displayDocuments(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws IOException, ServletException {
        return execute(request, response, messages);
    }
}
