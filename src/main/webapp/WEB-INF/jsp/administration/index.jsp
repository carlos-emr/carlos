<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Page role: Renders the main CARLOS EMR Administration dashboard and shell.
  Model: page (AdministrationIndexViewModel), prepared by AdministrationIndexViewModelAssembler.
  Scripts: /js/administration/index.js, /js/administration/leftNav.js.
  @since 2026-03-21
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}" scope="request"/>
<carlos:scriptPolicy/>
<!doctype html>
<html lang="${pageContext.response.locale.language}">

<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${ctx}/images/favicon.ico"/>
    <title><fmt:message key="admin.admin.page.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css"/>
    <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <c:if test="${page.showScheduleNav}">
        <carlos:stylesheet href="/css/topnav.css"/>
    </c:if>

    <style>
        body {
            background-color: #fff;
        }

        sup {
            color: #000;
            font-weight: bold;
        }

        #main-wrapper {
            margin-top: 70px;
        }

        div.navbar div.dropdown:hover ul.dropdown-menu {
            display: block;
            margin: 0px;
        }

        .navbar .dropdown-menu {
            margin-top: 0px;
        }

        .navbar .nav > li > a {
            padding: 10px 10px;
        }

        #caret-loggedIn {
            vertical-align: top;
            opacity: 0.3;
            margin-top: 18px;
        }

        .selected-heading {
            background-color: #e6e6e6;
        }

        #side a {
            color: #333;
            text-decoration: none;
            outline: 0;
        }

        #side a:hover {
            color: #0088cc;
        }

        #adminNav {
            -webkit-box-shadow: 0 1px 4px rgba(0, 0, 0, 0.065);
            -moz-box-shadow: 0 1px 4px rgba(0, 0, 0, 0.065);
            box-shadow: 0 1px 4px rgba(0, 0, 0, 0.065);
        }

        #adminNav ul {
            padding: 0px;
            margin: 0px;
            list-style-type: none;
        }

        label.valid {
            width: 24px;
            height: 24px;
            background: url(${pageContext.request.contextPath}/images/icons/valid.png) center center no-repeat;
            display: inline-block;
            text-indent: -9999px;
        }

        label.error {
            font-weight: bold;
            color: red;
            padding: 2px 8px;
            margin-top: 2px;
            font-size: 13px;
            display: inline;
        }

        .table tbody tr:hover td, .table tbody tr:hover th {
            background-color: #FFFFAA;
        }

        .quick-links {
            display: inline-flex;
            flex-direction: column;
            align-items: center;
            justify-content: center;
            width: 160px;
            min-height: 100px;
            margin: 10px;
            text-align: center;
            vertical-align: top;
            overflow: visible;
            word-wrap: break-word;
            overflow-wrap: break-word;
        }

        .quick-links a {
            text-decoration: none;
            color: #333;
            word-wrap: break-word;
            overflow-wrap: break-word;
            width: 100%;
        }

        .quick-links a:hover {
            color: #0088cc;
        }

        .used-heading {
            padding-bottom: 0px;
            margin-bottom: 0px;
        }

        /*remove font awesomes 'link' response to icons*/
        i[class*='icon-'] {
            color: #333;
        }

        i[class*='icon-']:before {
            display: inline-block;
            text-decoration: none;
            cursor: pointer;
        }

        i[class*='icon-']:hover {
            color: #0088cc;
        }

        .fa-solid.fa-trash:hover {
            color: #bd362f !important;
        }

        .dynamic-content, .dynamic-iframe-content {
            position: relative;
            overflow: hidden;
        }

        /* Allow tooltips to overflow the container (applied via JS for browser compatibility) */
        .dynamic-content.has-tooltip {
            overflow: visible;
        }

        .dynamic-iframe-content {
            padding-top: 80%;
        }

        iframe#myFrame {
            position: absolute;
            top: 0;
            left: 0;
            bottom: 0;
            right: 0;
            width: 100%;
            height: 100%;
        }

        /* The framed reports (PHCP, billing reconciliation) are paginated by the
           shell, whose page margin applies to them; their own @page rule does not. */
        @page {
            margin: 12mm;
        }

        @media print {
            /*this is so the link locatons don't display*/
            a:link:after, a:visited:after {
                content: "";
            }

            /* Print the panel, not the shell around it (#3342). */
            #firstTable, .noprint {
                display: none !important;
            }

            #main-wrapper {
                margin-top: 0 !important;
            }

            #dynamic-content {
                flex: 0 0 100%;
                width: 100%;
                max-width: 100%;
                margin: 0;
                padding: 0;
                overflow: visible;
            }
        }
    </style>

    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <%-- Tokenises forms inserted into #dynamic-content by jQuery .load() (#4130). --%>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery.validate-1.21.0.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/administration/index.js" defer="defer"/>
    <carlos:script src="/js/administration/leftNav.js" defer="defer"/>
</head>

<body>
    <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
    <c:if test="${page.showScheduleNav}">
        <jsp:include page="/WEB-INF/jsp/provider/mainMenu.jsp"/>
    </c:if>
<div class="container-fluid" data-start="administration.shell" data-settings="${carlos:forJsonAttribute(page.shellSettings)}">
    <div class="row">

        <%@ include file="leftNav.jspf" %>

        <div class="col-md-9 dynamic-content" id="dynamic-content">

            <!-- ****DYNAMIC CONTENT**** -->
            <c:if test="${page.showDashboard}">
                <div class="row">
                    <c:if test="${page.canUnlockAccount}">
                        <div class="card card-body bg-body-tertiary quick-links">
                            <a href="#" class="xlink" rel="${ctx}/admin/UnLock"><i
                                    class="fa-solid fa-user fa-4x"></i>
                                <h5><fmt:message key="admin.admin.unlockAcct"/></h5></a>
                        </div>
                    </c:if>

                    <c:if test="${page.canSeeUserManagement}">
                        <div class="card card-body bg-body-tertiary quick-links">
                            <a href="#" class="xlink" rel="${ctx}/admin/ViewProviderAddARecordHtm"><i
                                    class="fa-solid fa-user fa-4x"></i>
                                <h5><fmt:message key="admin.admin.btnAddProvider"/></h5></a>
                        </div>

                        <div class="card card-body bg-body-tertiary quick-links">
                            <a href="#" class="xlink" rel="${ctx}/admin/ViewSecurityAddARecord"><i
                                    class="fa-solid fa-user fa-4x"></i>
                                <h5><fmt:message key="admin.admin.btnAddLogin"/></h5></a>
                        </div>
                    </c:if>

                    <c:if test="${page.canWriteEformLibrary}">
                        <div class="card card-body bg-body-tertiary quick-links">
                            <a href="${ctx}/eform/efmformmanager${param.scheduleNav eq '1' ? '?scheduleNav=1' : ''}" class="contentLink defaultForms"><i
                                    class="fa-solid fa-file fa-4x"></i>
                                <h5><fmt:message key="eform.showmyform.msgManageEFrm"/></h5></a>
                        </div>
                    </c:if>

                    <c:if test="${page.canSeeScheduleManagement}">
                        <div class="card card-body bg-body-tertiary quick-links">
                            <a href="#" class="xlink" rel="${ctx}/schedule/TemplateSetting"
                               title="<fmt:message key='admin.admin.scheduleSettingTitle'/>"><i
                                    class="fa-solid fa-calendar fa-4x"></i>
                                <h5><fmt:message key="admin.admin.scheduleSetting"/></h5></a>
                        </div>

                        <div class="card card-body bg-body-tertiary quick-links">
                            <a href="#" class="xlink" rel="${ctx}/admin/ViewAdminDisplayMyGroup"><i
                                    class="fa-solid fa-calendar fa-4x"></i>
                                <h5><fmt:message key="admin.admin.btnSearchGroupNoRecords"/></h5></a>
                        </div>
                    </c:if>

                    <c:if test="${page.canSeeEncounter}">
                        <div class="card card-body bg-body-tertiary quick-links">
                            <a href="#" class="xlink" rel="${ctx}/admin/ProviderTemplate"><i
                                    class="fa-solid fa-suitcase-medical fa-4x"></i>
                                <h5><fmt:message key="admin.admin.btnInsertTemplate"/></h5></a>
                        </div>
                    </c:if>

                    <c:if test="${page.canAssignRoleRights}">
                        <div class="card card-body bg-body-tertiary quick-links">
                            <a href="#" class="xlink" rel="${ctx}/admin/ProviderPrivilege"><i
                                    class="fa-solid fa-wrench fa-4x"></i>
                                <h5><fmt:message key="admin.admin.assignRightsObject"/></h5></a>
                        </div>
                    </c:if>
                </div>
            </c:if>
            <!-- ****DYNAMIC CONTENT END**** -->

        </div>

    </div>
</div>
</body>
</html>
