<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>

<%@page import="io.github.carlos_emr.carlos.utility.AppointmentQuickLinks" %>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page import="io.github.carlos_emr.carlos.web.admin.ProviderPreferencesUIBean" %>
<%@page import="io.github.carlos_emr.carlos.utility.MiscUtils" %>
<%@page import="io.github.carlos_emr.carlos.utility.LogSafe" %>
<%@page import="io.github.carlos_emr.carlos.utility.RefusalNotice" %>
<%
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    String providerNo = loggedInInfo.getLoggedInProviderNo();
    String action = request.getParameter("action");

    if ("add".equals(action)) {
        String name = request.getParameter("name");
        String url = request.getParameter("url");
        AppointmentQuickLinks.Validation validation = AppointmentQuickLinks.validate(url);
        if (validation == AppointmentQuickLinks.Validation.HTTPS_REQUIRED) {
            RefusalNotice.send(request, response, 400, "provider.providerpreference.js.quickLinkHttpsRequired",
                    "External quick links with a health number or version code require HTTPS");
            return;
        }
        if (validation != AppointmentQuickLinks.Validation.VALID) {
            response.sendError(400);
            return;
        }
        if (!ProviderPreferencesUIBean.quickLinkFits(name, url)) {
            RefusalNotice.send(request, response, 400, "provider.providerpreference.js.quickLinkTooLong",
                    "Quick link name or address too long");
            return;
        }
        ProviderPreferencesUIBean.addQuickLink(providerNo, name, url);
    } else if ("remove".equals(action)) {
        String name = request.getParameter("name");
        ProviderPreferencesUIBean.removeQuickLink(providerNo, name);
    } else {
        MiscUtils.getLogger().error("Missing action case. action={}", LogSafe.sanitize(action)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
        response.sendError(400);
        return;
    }

    response.sendRedirect(request.getContextPath() + "/provider/ViewProviderPreference");
%>
