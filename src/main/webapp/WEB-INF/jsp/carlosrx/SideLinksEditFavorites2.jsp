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
    Included by the prescribing workspace to show editable provider favourites and patient reactions.
    Uses the current Rx request and resolves prescription and allergy read permissions separately.

    @since 2026-12-26
--%>
<%@page import="io.github.carlos_emr.carlos.commn.dao.DxresearchDAO" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver" %><%@ page import="io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Dxresearch" %>
<%@page import="io.github.carlos_emr.carlos.prescript.data.RxPatientData" %>
<%@page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.managers.RxFavoriteGroupService" %>
<%@page import="io.github.carlos_emr.carlos.managers.CodingSystemManager" %>

<%@page import="io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager" %>
<%@page import="io.github.carlos_emr.carlos.casemgmt.model.Issue" %>
<%@page import="io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote" %>
<%@page import="java.util.List" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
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
    boolean rxSidebarMayReadRx = bean2 != null;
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
    boolean rxSidebarMayStage = rxSidebarMayReadRx && RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "w") != null;
%>
<aside class="PropSheetMenu rx-sidebar">
    <% if (rxSidebarAllergyBean != null) { %>
    <security:oscarSec roleName="<%=roleName$%>" objectName="_allergy" rights="r" reverse="<%=false%>">
        <section class="rx-allergies">
            <h2 class="PropSheetLevel1CurrentItem">
                <fmt:message key="oscarRx.sideLinks.msgAllergies"/><% if (rxSidebarComplete) { %> (<%=allergies.length%>)<% } %>
                <a id="cmdAllergies" href="<%= request.getContextPath() %>/carlosrx/allergies?demographicNo=<%=bean2.getDemographicNo()%>"><fmt:message key="carlosrx.open"/></a>
            </h2>
            <%@ include file="activeAllergies.jspf" %>
        </section>
    </security:oscarSec>
    <% } %>
    <div class="rx-chart-sidebar">
    <% if (RxRequestedPatientAccess.resolveAuthorised(request, "_rxresearch", "r") != null) { %>
    <security:oscarSec roleName="<%=roleName$%>" objectName="_rxresearch" rights="r" reverse="<%=false%>">

        <section class="rx-diseases">
        <h2 class="PropSheetLevel1CurrentItem"><fmt:message key="oscarRx.sideLinks.msgDiseases"/></h2>
        <%
            DxresearchDAO dxreasearchDao = SpringUtils.getBean(DxresearchDAO.class);
            CodingSystemManager codingSystemManager = SpringUtils.getBean(CodingSystemManager.class);

            boolean hasDx = false;
            for (Dxresearch dx : dxreasearchDao.getByDemographicNo(bean2.getDemographicNo())) {
                String codeDescr = null;

                try {
                    if (!"CKDSCREEN".equals(dx.getDxresearchCode())) {
                        codeDescr = codingSystemManager.getCodeDescription(dx.getCodingSystem(), dx.getDxresearchCode());
                    }
                } catch (Exception e) {
                    out.println("Please report error to support: " + io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlContent(e.getMessage()));
                }

                if (codeDescr != null) {
                    hasDx = true;
        %>
        <p class="PropSheetMenuItemLevel1"><carlos:encode value='<%= codeDescr %>' context="html"/>
        </p>
        <%
                }
            }
        %>

        <% if (!hasDx) { %><p><fmt:message key="carlosrx.none"/></p><% } %>
        </section>
    </security:oscarSec>
    <% } %>

    <% if (rxSidebarMayReadRx) { %>
    <security:oscarSec roleName="<%=roleName$%>" objectName="_rx" rights="r" reverse="<%=false%>">

        <section class="rx-history">
        <h2 class="PropSheetLevel1CurrentItem"><fmt:message key="oscarRx.sideLinks.msgMedHistory"/></h2>
        <%
            CaseManagementManager cmgmtMgr1 = SpringUtils.getBean(CaseManagementManager.class);
            List<Issue> issues1 = cmgmtMgr1.getIssueInfoByCode(bean2.getProviderNo(), "MedHistory");
            boolean hasHistory = false;
            if (!issues1.isEmpty()) {
            String[] issueIds1 = new String[]{String.valueOf(issues1.get(0).getId())};
            List<CaseManagementNote> notes1 = cmgmtMgr1.getNotes(bean2.getDemographicNo() + "", issueIds1);
            for (CaseManagementNote note : notes1) {
                if (!note.isLocked() && !note.isArchived()) {
                    hasHistory = true;

        %>
        <p class="PropSheetMenuItemLevel1"><carlos:encode value='<%= note.getNote() %>' context="html"/>
        </p>
        <%
                }
            }
        %>


        <% } %>
        <% if (!hasHistory) { %><p><fmt:message key="carlosrx.none"/></p><% } %>
        </section>
    </security:oscarSec>
    <% } %>

    <% if (rxSidebarMayStage) { %>
    <section class="rx-favorites">
    <h2 class="PropSheetLevel1CurrentItem"><fmt:message key="oscarRx.sideLinks.msgFavorites"/>
        <a href="${pageContext.request.contextPath}/carlosrx/ViewEditFavorites2?demographicNo=<%=bean2.getDemographicNo()%>"><fmt:message key="oscarRx.sideLinks.EditFavorites"/></a>
    </h2>
    <%
        RxFavoriteGroupService.View favoriteView = SpringUtils.getBean(io.github.carlos_emr.carlos.managers.RxFavoriteGroupService.class)
                .view(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo());
        // Group headers are navigation only: choosing one favourite stages exactly that template.
        for (RxFavoriteGroupService.Group favoriteGroup : favoriteView.groups()) {
    %>
    <details open class="rx-favorite-group"><summary><carlos:encode value='<%= favoriteGroup.name() %>'/></summary>
    <% for (RxFavoriteGroupService.Favorite favorite : favoriteView.favorites()) { if (favorite.groupIds().contains(favoriteGroup.id())) { %>
    <p class="PropSheetMenuItemLevel1"><button type="button" class="rx-favorite-template" onclick="useFav2('<%= favorite.id() %>');"
            title="<carlos:encode value='<%= favorite.name() %>' context="htmlAttribute"/>"><carlos:encode value='<%= favorite.name() %>'/></button></p>
    <% } } %>
    </details>
    <% } %>
    <% if (!favoriteView.groups().isEmpty()) { %>
    <details open class="rx-favorite-group"><summary><fmt:message key="oscarRx.groups.ungrouped"/></summary>
    <% } %>
    <% for (RxFavoriteGroupService.Favorite favorite : favoriteView.favorites()) { if (favorite.groupIds().isEmpty()) { %>
    <p class="PropSheetMenuItemLevel1"><button type="button" class="rx-favorite-template" onclick="useFav2('<%= favorite.id() %>');"
            title="<carlos:encode value='<%= favorite.name() %>' context="htmlAttribute"/>"><carlos:encode value='<%= favorite.name() %>'/></button></p>
    <% } } %>
    <% if (!favoriteView.groups().isEmpty()) { %></details><% } %>

    <p class="rx-favorite-management">
        <a href="${pageContext.request.contextPath}/carlosrx/favoriteGroups?demographicNo=<%=bean2.getDemographicNo()%>"><fmt:message key="oscarRx.groups.title"/></a>
        <a href="${pageContext.request.contextPath}/carlosrx/copyFavorite?demographicNo=<%=bean2.getDemographicNo()%>"><fmt:message key="oscarRx.sideLinks.CopyFavorites"/></a>
    </p>
    </section>
    <% } %>
    </div>
</aside>

<script type="text/javascript">
    // Pulled from function in SearchDrug.jsp - function needs to be defined here
    // for ShowAllergies2.jsp for favorite staging in allergies page
    function useFav2(favoriteId) {
        const target = "<%= request.getContextPath() %>/carlosrx/prescribe?demographicNo=<%= bean2.getDemographicNo() %>&usefav=true&favid=" + encodeURIComponent(favoriteId);
        location.href = window.RxPatientContext ? RxPatientContext.withPatient(target) : target;
    }
</script>
