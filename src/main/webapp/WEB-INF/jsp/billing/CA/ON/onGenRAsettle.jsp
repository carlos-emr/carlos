<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.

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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Purpose: Supports onGenRAsettle in the Ontario billing workflow.
  Keep request setup in the paired action and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%-- ViewOnGenRaSettleController enforces _billing w + POST and runs the settle
     mutation via OnRaSettlementService — the 3 inline DAO lookups
     (RaHeaderDao, BillingDao, RaDetailDao) the JSP body used to perform
     are now in the assembler. This page is rendered after the mutation;
     it just closes the popup and refreshes the parent. --%>
<%@ taglib uri="carlos" prefix="carlos" %>
<%-- Opened as a popup (the legacy admin menu), refresh the opener and close.
     Opened in the Administration panel's frame or a tab there is no opener,
     the unguarded self.opener.refresh() threw and left a blank page after a
     settle that had already succeeded (issue #4130); return to the RA list --
     the RA_FORWORD route the admin menus open, when it is a root-relative path
     -- which now shows the remittance's new status. --%>
<%
    String raListRoute = io.github.carlos_emr.CarlosProperties.getInstance()
            .getProperty("RA_FORWORD", "/billing/CA/ON/ViewGenRA");
    if (raListRoute == null || !raListRoute.startsWith("/") || raListRoute.startsWith("//")) {
        raListRoute = "/billing/CA/ON/ViewGenRA";
    }
%>
<script LANGUAGE="JavaScript">
    (function () {
        var raList = '${carlos:forJavaScript(pageContext.request.contextPath)}<%= io.github.carlos_emr.carlos.utility.SafeEncode.forJavaScript(raListRoute) %>';
        try {
            if (self.opener && !self.opener.closed && typeof self.opener.refresh === 'function') {
                self.opener.refresh();
                self.close();
                return;
            }
        } catch (e) {
            // A closed, cross-origin or failing opener: fall through to the RA list.
        }
        location.replace(raList);
    })();
</script>
