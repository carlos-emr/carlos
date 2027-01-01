<%--
    SPDX-License-Identifier: GPL-3.0-or-later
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
<%--
    Includes provider favourites and patient warnings without favourite-edit links. The caller must
    supply the Rx patient context. Prescription and allergy sections each require their own read access.

    @since 2026-12-26
--%>
<%@page import="io.github.carlos_emr.carlos.prescript.data.RxPatientData" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver" %><%@ page import="io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData" %>
<%@page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Allergy" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
%>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%
    // This fragment is shared by prescription and allergy pages. Authorize each clinical
    // section separately: lacking allergy access must not terminate an authorized Rx page.
    RxSessionBean bean2 = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r");
    RxSessionBean rxSidebarAllergyBean = RxRequestedPatientAccess.resolveAuthorised(request, "_allergy", "r");
    if (bean2 == null) bean2 = rxSidebarAllergyBean;
    if (bean2 == null) {
        // No Rx open for the request's patient (or a malformed demographicNo): nothing to render,
        // and never another patient's (#3908).
        response.sendError(jakarta.servlet.http.HttpServletResponse.SC_NOT_FOUND);
        return;
    }

    io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyWrite.Sidebar rxSidebarReview = rxSidebarAllergyBean == null ? null
            : io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyWrite.forSidebar(
                    LoggedInInfo.getLoggedInInfoFromSession(request), rxSidebarAllergyBean.getDemographicNo(),
                    RxPatientData.getPatient(LoggedInInfo.getLoggedInInfoFromSession(request),
                            rxSidebarAllergyBean.getDemographicNo()).getActiveAllergies());
    boolean rxSidebarComplete = rxSidebarReview != null && rxSidebarReview.complete();
    Allergy[] allergies = rxSidebarReview == null ? new Allergy[0] : rxSidebarReview.entries();
    pageContext.setAttribute("rxSidebarAllergies", io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyWrite.sidebarView(allergies, rxSidebarComplete));
    String alle = "";
    if (allergies.length > 0) {
        alle = "Red";
    }

%>


<td style="width: 10%; height: 100%">
    <div class="PropSheetMenu">

        <% if (rxSidebarAllergyBean != null) { %>
        <security:oscarSec roleName="<%=roleName$%>" objectName="_allergy" rights="r" reverse="<%=false%>">

            <p class="PropSheetLevel1CurrentItem<%=alle%>"><fmt:message key="oscarRx.sideLinks.msgAllergies"/><% if (rxSidebarComplete) { %> (<%=allergies.length%>)<% } %></p>
            <%@ include file="activeAllergies.jspf" %>
    </security:oscarSec>
        <% } %>

        <% if (RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "w") != null) { %>
        <p class="PropSheetLevel1CurrentItem"><fmt:message key="oscarRx.sideLinks.msgFavorites"/></p>
                <%
        RxPrescriptionData.Favorite[] favorites = new RxPrescriptionData().getFavorites(bean2.getProviderNo());
        for (int j=0; j<favorites.length; j++){ %>

        <p class="PropSheetMenuItemLevel1"><button type="button" class="rx-link"
                                              onclick="goSD3('<%= favorites[j].getFavoriteId() %>');"
                                              title="<carlos:encode value='<%= favorites[j].getFavoriteName() %>' context="htmlAttribute"/>"><carlos:encode value='<%= favorites[j].getFavoriteName() %>' context="html"/></button></p>
        <%}%>
        <% } %>
    </div>
</td>
<script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/Oscar.js"></script>
<script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
<script type="text/javascript">

    function goSD3(favoriteId) {
        const target = "<%= request.getContextPath() %>/carlosrx/prescribe?demographicNo=<%= bean2.getDemographicNo() %>&usefav=true&favid=" + encodeURIComponent(favoriteId);
        location.href = window.RxPatientContext ? RxPatientContext.withPatient(target) : target;
    }

</script>
