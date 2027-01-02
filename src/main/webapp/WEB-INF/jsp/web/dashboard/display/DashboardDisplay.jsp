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

<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="utf-8">
    <meta http-equiv="X-UA-Compatible" content="IE=edge">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>
        ${carlos:forHtml(dashboard.name)}
    </title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/web/css/Dashboard.css"/>
    <carlos:script src="/library/dompurify/purify.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/library/chartjs/chart.umd.min.js" defer="defer"/>
    <carlos:script src="/web/dashboard/display/dashboard-provider-context.js" defer="defer"/>
    <carlos:script src="/web/dashboard/display/dashboardDisplayController.js" defer="defer"/>
</head>

<body data-context-path="${pageContext.request.contextPath}">
<%-- Required: clinicians without _dashboardChgUser have no provider-switcher <form>,
     so CSRFGuard would otherwise inject zero CSRF-TOKEN inputs and every drilldown,
     pie-chart click and refresh POST would fail with HTTP 403 (#6909, W3B-D17-01). --%>
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
<input type="hidden" id="dashboardProviderNo" value="${carlos:forHtmlAttribute(requestScope.dashboardProviderNo)}">

<div class="container">
    <div class="row" id="dashboardPanel">
        <div class="col-md-12">

            <!-- Dashboard Heading -->
            <div class="row dashboardHeading">
                <h2>
                    ${carlos:forHtml(dashboard.name)}
                </h2>
                <hr/>
            </div>
            <center>
                <c:if test="${fn:length(providers) eq 0}">
                    <b>${carlos:forHtml(preferredProvider.fullName)}</b>
                </c:if>
                <c:if test="${fn:length(providers) gt 0}">
                    <div class="dropdown">
                        <form action="${pageContext.request.contextPath}/web/dashboard/display/DashboardDisplay?dashboardId=${carlos:forUriComponent(dashboard.id)}"
                              method="post">
                            <select id="providerNo" name="providerNo">
                                <option value="${carlos:forHtmlAttribute(preferredProvider.providerNo)}">${carlos:forHtml(preferredProvider.fullName)}</option>
                                <c:forEach items="${ providers }" var="provider">
                                    <option value="${carlos:forHtmlAttribute(provider.providerNo)}">
                                        ${carlos:forHtml(provider.formattedName)}
                                    </option>
                                </c:forEach>
                            </select>
                            <input type="submit" value="Change Dashboard Provider">
                        </form>
                    </div>
                </c:if>
                <br>
            </center>
            <div class="row dashboardSubHeading">
                <div class="col-md-6">
                    Last loaded:
                    ${carlos:forHtml(dashboard.lastChecked)}
                    <button type="button" title="refresh" class="btn btn-link p-0 reloadDashboardBtn"
                            id="getDashboard_${carlos:forHtmlAttribute(dashboard.id)}">
                        <span class="fa-solid fa-arrows-rotate"></span>
                    </button>
                </div>
                <div class="col-md-6">
                    <a href="${pageContext.request.contextPath}/web/dashboard/admin/DashboardManager?dashboardId=${carlos:forUriComponent(dashboard.id)}"
                       title="Dashboard Manager" class="float-end">
                        <span class="fa-solid fa-gear"></span>
                    </a>
                </div>
            </div>
            <!-- end Dashboard Heading -->

            <div class="row dashboardBody">

                <!-- dashboardPanels - by category.  -->
                <c:forEach items="${ dashboard.panelBeans }" var="panelBean">

                    <div class="card border-primary categoryPanel">

                        <div class="card-header">
                            <strong>${carlos:forHtml(panelBean.category)}</strong>
                        </div>

                        <div class="card-body">

                            <c:forEach items="${ panelBean.indicatorPanelBeans }" var="indicatorPanel">

                                <!-- Begin display of Indicator Panel -->
                                <div class="card indicatorPanel">

                                    <!-- Indicator panel heading - by sub category -->
                                    <div class="card-header">
                                        ${carlos:forHtml(indicatorPanel.category)}
                                    </div>

                                    <div class="card-body row g-2 mx-0">
                                        <c:forEach items="${ indicatorPanel.indicatorIdList }" var="indicatorId">
                                            <div class="col-12 col-sm-6 col-lg-3 indicatorWrapper" id="indicatorId_${carlos:forHtmlAttribute(indicatorId)}">
                                                <div>
                                                    <span class="fa-solid fa-arrows-rotate fa-spin"></span>
                                                    Loading...
                                                </div>
                                            </div>
                                        </c:forEach>
                                        <!-- end indicator loop -->
                                    </div>
                                    <!-- end indicatorPanel body -->
                                </div>
                                <!-- end indicatorPanel -->

                            </c:forEach>
                            <!-- end indicatorPanel loop -->
                        </div>
                    </div>
                    <!-- end dashboardPanels -->
                </c:forEach>
                <!-- end Dashboard Panel loop -->

            </div>
            <!-- End dashboard body -->

        </div>
    </div>
</div>
<!-- end container -->

</body>
</html>
