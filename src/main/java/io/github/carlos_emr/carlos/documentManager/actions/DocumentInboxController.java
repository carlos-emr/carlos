/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Derived from DmsInboxManage2Action.java.
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import java.sql.SQLException;
import java.time.format.DateTimeParseException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.documentManager.inbox.DocumentInboxLoader;
import io.github.carlos_emr.carlos.documentManager.inbox.DocumentInboxSearchForm;
import io.github.carlos_emr.carlos.documentManager.inbox.InboxPageViewModel;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Classic clinical document and laboratory inbox: sidebar index and paged report content.
 *
 * @since 2026-12-31
 */
@Controller
public class DocumentInboxController {
    private static final Logger logger = MiscUtils.getLogger();

    private final DocumentInboxLoader loader;

    public DocumentInboxController(DocumentInboxLoader loader) {
        this.loader = loader;
    }

    /** Builds scoped inbox counts and patient summaries for the inbox shell. */
    @GetOrPostMapping(value = "/documentManager/InboxManageIndex", params = "!method")
    @RequiresPrivilege("_edoc")
    public String showIndex(@ModelAttribute DocumentInboxSearchForm form, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response, Model model) {
        String providerNo = user != null && user.getLoggedInProviderNo() != null ? user.getLoggedInProviderNo() : "";
        try {
            DocumentInboxLoader.IndexResult result = loader.loadIndex(request, user, providerNo, form);
            model.addAttribute("inboxIndexViewModel", result.viewModel());
            model.addAttribute("olisSearchEnabled", result.olisSearchEnabled());
            model.addAttribute("ontarioBillingRegion",
                    "ON".equalsIgnoreCase(CarlosProperties.getInstance().getProperty("billregion", "")));
            return "oscarMDS/Index";
        } catch (DateTimeParseException e) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return "error/errorpage";
        } catch (SQLException | DataAccessException | IllegalStateException e) {
            logger.error("Failed to populate inbox category counts: {}", LogSafe.exceptionTrace(e));
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return "error/errorpage";
        }
    }

    /** Loads paged inbox report rows using strict calendar bounds. */
    @GetMapping(value = "/documentManager/InboxManageContent", params = "!method")
    @RequiresPrivilege("_edoc")
    public String showContent(
            @RequestParam(required = false) String searchProviderNo,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String demographicNo,
            @RequestParam(required = false) String fname,
            @RequestParam(required = false) String lname,
            @RequestParam(required = false) String hnum,
            @RequestParam(required = false) String page,
            @RequestParam(required = false) String pageSize,
            @RequestParam(required = false) String view,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            LoggedInInfo user,
            HttpServletRequest request,
            HttpServletResponse response,
            Model model) {
        String providerNo = user != null && user.getLoggedInProviderNo() != null ? user.getLoggedInProviderNo() : "";
        try {
            InboxPageViewModel pageViewModel = loader.loadContent(
                    request, user, providerNo, searchProviderNo, status, demographicNo,
                    fname, lname, hnum, page, pageSize, view, startDate, endDate);
            model.addAttribute("inboxPageViewModel", pageViewModel);
            return "oscarMDS/Page";
        } catch (DateTimeParseException e) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return "error/errorpage";
        }
    }
}
