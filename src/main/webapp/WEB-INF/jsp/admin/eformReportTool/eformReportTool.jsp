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
<%-- This JSP is the first page you see when you enter 'report by template' --%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.eformReportTool.remove" var="eformReportRemoveLabel"/>
<fmt:message key="admin.eformReportTool.populate" var="eformReportPopulateLabel"/>
<fmt:message key="admin.eformReportTool.markLatest" var="eformReportMarkLatestLabel"/>
<fmt:message key="admin.eformReportTool.save" var="eformReportSaveLabel"/>
<fmt:message key="admin.eformReportTool.cancel" var="eformReportCancelLabel"/>
<fmt:message key="admin.eformReportTool.confirmDelete" var="eformReportConfirmDelete"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:script src="/js/global.js" defer="defer"/>
        <title><fmt:message key="admin.eformReportTool.title"/></title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css" type="text/css"/>
        <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css" type="text/css"/>
        <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
        <carlos:stylesheet href="/css/carlosPage.css"/>

        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
        <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery.validate-1.21.0.min.js" defer="defer"/>
        <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/admin/eformReportTool.js" defer="defer"/>

        <style>
            .red {
                color: red
            }
        </style>
    </head>

    <body class="BodyStyle">
    <div data-start="admin.eformReportTool"
         data-context-path="${pageContext.request.contextPath}"
         data-remove-label="${carlos:forHtmlAttribute(eformReportRemoveLabel)}"
         data-populate-label="${carlos:forHtmlAttribute(eformReportPopulateLabel)}"
         data-mark-latest-label="${carlos:forHtmlAttribute(eformReportMarkLatestLabel)}"
         data-save-label="${carlos:forHtmlAttribute(eformReportSaveLabel)}"
         data-cancel-label="${carlos:forHtmlAttribute(eformReportCancelLabel)}"
         data-confirm-delete="${carlos:forHtmlAttribute(eformReportConfirmDelete)}">
    <h4><fmt:message key="admin.eformReportTool.title"/></h4>

    <!--  display list of existing tables made, with ability to delete any one of them -->
    <table id="listTable" class="table table-striped table-hover table-sm" style="width: 100%;">
        <thead>
        <tr>
            <th>&nbsp;</th>
            <th><fmt:message key="admin.eformReportTool.name"/></th>
            <th><fmt:message key="admin.eformReportTool.tableName"/></th>
            <th><fmt:message key="admin.eformReportTool.eformName"/></th>
            <th><fmt:message key="admin.eformReportTool.created"/></th>
            <th><fmt:message key="admin.eformReportTool.expires"/></th>
            <th><fmt:message key="admin.eformReportTool.lastPopulated"/></th>
            <th><fmt:message key="admin.eformReportTool.latestMarked"/></th>
            <th><fmt:message key="admin.eformReportTool.records"/></th>
        </tr>
        </thead>
        <tbody></tbody>
    </table>

    <!-- button to add new  -->
    <button id="btnAdd" class="btn btn-secondary"><fmt:message key="admin.eformReportTool.addNew"/></button>

    <!-- add new should show form with name, eform name, and expiry date -->
    <div id="new-report" title="<fmt:message key="admin.eformReportTool.createTitle"/>">
        <p class="validateTips"></p>

        <form id="reportForm">
            <div>
                <div class="d-flex gap-2">
                    <div class="mb-3 col-md-8" id="group1">
                        <label class="form-label" for="eformReportToolEformId"><fmt:message key="admin.eformReportTool.chooseEForm"/></label>
                        <div>
                            <select id="eformReportToolEformId"
                                    name="eformReportTool.eformId">
                                <option></option>
                            </select>
                        </div>
                    </div>
                </div>
                <div class="d-flex gap-2">
                    <div class="mb-3 col-md-8" id="group2">
                        <label class="form-label" for="eformReportToolName"><fmt:message key="admin.eformReportTool.name"/></label>
                        <div>
                            <input type="text" name="eformReportTool.name"
                                   id="eformReportToolName"/>
                        </div>
                    </div>
                </div>
                <div class="d-flex gap-2">
                    <div class="mb-3 col-md-8" id="group3">
                        <label class="form-label" for="eformExpiryDate"><fmt:message key="admin.eformReportTool.expiryDate"/></label>
                        <div>
                            <input type="text" name="eformReportTool.expiryDate"
                                   id="eformExpiryDate" value=""/>
                        </div>
                    </div>
                </div>
            </div>
        </form>
    </div>
    </div>
    </body>
</html>
