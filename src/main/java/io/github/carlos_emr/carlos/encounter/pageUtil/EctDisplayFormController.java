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

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.form.engine.availability.FormAccess;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.history.ChartForms;
import io.github.carlos_emr.carlos.form.engine.history.ChartOpening;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.history.HistoryEntry;
import io.github.carlos_emr.carlos.form.engine.operation.HistoryMarkResolver.Mark;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.Timestamp;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;

@PageController
public class EctDisplayFormController extends EctDisplayController {

    private static final Logger logger = MiscUtils.getLogger();
    private static final ObjectMapper FORM_ACTION_JSON = new ObjectMapper();

    private static final String CMD = "forms";
    private static final String MENU_ID = "1";
    private final FormHistory formHistory;
    private final StartedFormMarkResolver marks;

    public EctDisplayFormController(SecurityInfoManager securityInfoManager, OscarAppointmentDao oscarAppointmentDao,
            FormHistory formHistory, StartedFormMarkResolver marks) {
        super(securityInfoManager, oscarAppointmentDao);
        this.formHistory = formHistory;
        this.marks = marks;
    }

    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, PageMessages messages,
            NavBarDisplayDAO Dao) {
        LoggedInInfo loggedInInfo = getLoggedInInfo(request);

        String appointmentNo = bean.appointmentNo;
        if (!FormAccess.mayOpenSome(securityInfoManager, loggedInInfo, null)) {
            return true; // The link of form won't show up on new CME screen.
        } else {
            try {
                // First, because somebody with the right of billing alone gets no box when no form asks for it.
                ChartForms forms = ChartOpening.SIDEBAR.read(request.getParameter("formOpening"),
                        () -> formHistory.chart(loggedInInfo, Integer.parseInt(bean.demographicNo)));
                String winName = "Forms" + bean.demographicNo;

                // set text for lefthand module title
                Dao.setLeftHeading(messages.text("encounter.Index.msgForms"));
                // set link for lefthand module title
                Dao.setLeftPopup(600, 700, winName, request.getContextPath() + "/encounter/ViewFormlist?demographic_no=" + bean.demographicNo);

                // we're going to display a pop up menu of forms so we set the menu title and id num of menu
                Dao.setRightHeadingID(MENU_ID);
                Dao.setMenuHeader(messages.text("encounter.LeftNavBar.AddFrm"));
                // Refresh the Forms module after a new form opened from this menu closes.
                Dao.setTrackHeadingPopups(true);
                String BGCOLOUR = request.getParameter("hC");
                String appointment = appointmentNo != null ? "&appointmentNo=" + appointmentNo : "";
                for (HistoryEntry form : forms.started()) {
                    String edited = edited(form);
                    // The item opens the newest record, also one that is saved after this list was drawn.
                    String url = popup(NavBarDisplayDAO.popupWindowHash(form.label() + bean.demographicNo + edited) + "started",
                            request.getContextPath() + form.latestUrl() + appointment);
                    Dao.addAutoCompleteItem(StringUtils.maxLenString(form.label(), MAX_LEN_KEY, CROP_LEN_KEY, ELLIPSES) + "(" + edited + ")",
                            url, BGCOLOUR);

                    NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
                    item.setDate(form.edited() == null ? null : Timestamp.valueOf(form.edited()));
                    String title = StringUtils.maxLenString(form.label(), MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES);
                    Mark mark = marks.mark(loggedInInfo, form);
                    if (mark == Mark.WAITING) title = "*" + title + "*";
                    String unknown = mark == Mark.UNKNOWN ? messages.text("form.engine.history.reportUnknown") : null;
                    item.setTitle(warning(form.problem()) + question(unknown) + SafeEncode.forHtmlContent(unknown == null ? title : title + ": " + unknown));
                    item.setLinkTitle(form.label() + " " + edited + (form.problem() == null ? "" : ". " + form.problem().clinical())
                            + (unknown == null ? "" : ". " + unknown));
                    item.setURL(url + "return false;");
                    Dao.addItem(item);
                }

                // What could not be read is said here, because the list above would otherwise look complete.
                for (HandlerProblem problem : forms.problems()) {
                    NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
                    String title = problem.label() == null ? problem.clinical() : problem.label();
                    item.setTitle(warning(problem) + SafeEncode.forHtmlContent(StringUtils.maxLenString(title, MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES)));
                    item.setLinkTitle(problem.label() == null ? title : title + ". " + problem.clinical());
                    item.setURL(popup(winName, request.getContextPath() + "/encounter/ViewFormlist?demographic_no=" + bean.demographicNo) + "return false;");
                    Dao.addItem(item);
                }

                for (ChartForms.Offer offer : forms.offered().stream().sorted(Comparator.comparing(ChartForms.Offer::label, EctFormData.CHART_ORDER)).toList()) {
                    String window = NavBarDisplayDAO.popupWindowHash(offer.label() + bean.demographicNo) + "new";
                    String address = (offer.url().startsWith("/") ? request.getContextPath() : "") + offer.url()
                            + "&provNo=" + bean.providerNo + "&parentAjaxId=" + CMD + appointment;
                    Dao.addPopUpMenu(700, 960, window, address);
                    Dao.addPopUpText(offer.label());
                    // JSON arguments let the legacy dispatcher invoke the same guard without eval.
                    // LeftNavBarDisplay encodes the complete expression for its JavaScript block.
                    Dao.addAutoCompleteItem(StringUtils.maxLenString(offer.label(), MAX_LEN_KEY, CROP_LEN_KEY, ELLIPSES) + " (new)",
                            "openEncounterForm.apply(null," + FORM_ACTION_JSON.writeValueAsString(new String[] {address, window, offer.label()}) + ");",
                            BGCOLOUR);
                }
                Dao.setRightURL("return !showMenu('" + MENU_ID + "', event);");

                // sort module items, i.e. forms, from most recently edited to more distant
                Dao.sortItems(NavBarDisplayDAO.DATESORT_ASC);
            } catch (SecurityException noAccess) {
                return true; // This user may not see the forms of this patient.
            } catch (Exception e) {
                logger.error("The forms of the chart could not be listed", e);
                return false;
            }

            return true;
        }
    }

    /** Edit time as the window names of this list have it, see {@link FormExistsController}. */
    static String edited(HistoryEntry form) {
        return form.edited() == null ? "" : form.edited().format(DateTimeFormatter.ofPattern(EctFormData.DATETIME_FORMAT));
    }

    /** The history service URL-encodes its addresses, so they have no quotes. The search box reads this text without a JavaScript parser. */
    private static String popup(String window, String url) {
        return "popupPage(700,960,'" + window + "', '" + url + "');";
    }

    /** Item titles are markup, see LeftNavBarDisplay.jsp. */
    private static String warning(HandlerProblem problem) {
        if (problem == null) return "";
        String sentence = SafeEncode.forHtmlAttribute(problem.clinical());
        return "<i class=\"fa-solid fa-triangle-exclamation\" role=\"img\" aria-label=\"" + sentence + "\" title=\"" + sentence + "\"></i> ";
    }

    /** Beside the sentence, which can be cut off in the narrow column. */
    private static String question(String sentence) {
        return sentence == null ? "" : "<i class=\"fa-solid fa-circle-question\" aria-hidden=\"true\"></i> ";
    }

    @Override
    public String getCmd() {
        return CMD;
    }

    @GetOrPostMapping("/encounter/displayForms")
    @RequiresSignIn("checks _eChart for the patient; a box that needs a right the user lacks stays empty")
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/encounter/LeftNavBarError.jsp", onFailure = true)
    public String displayForms(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws IOException, ServletException {
        return execute(request, response, messages);
    }
}
