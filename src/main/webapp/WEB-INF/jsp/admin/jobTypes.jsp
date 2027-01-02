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
  Page role: Renders `jobTypes.jsp` for the administration area.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<!DOCTYPE html>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.jobTypes.save" var="jobTypesSaveLabel"/>
<fmt:message key="admin.jobTypes.cancel" var="jobTypesCancelLabel"/>
<fmt:message key="admin.jobTypes.saveError" var="jobTypesSaveErrorLabel"/>
<fmt:message key="admin.jobTypes.saveUnconfirmed" var="jobTypesSaveUnconfirmedLabel"/>
<fmt:message key="admin.jobTypes.loadError" var="jobTypesLoadErrorLabel"/>
<carlos:scriptPolicy/>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <title>Manage REST Clients (OAuth)</title>

        <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>

        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery.validate-1.21.0.min.js" defer="defer"/>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
        <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/admin/jobTypes.js" defer="defer"/>
    </head>

    <body class="BodyStyle">
    <div id="jobTypesPage"
         data-start="admin.jobTypes"
         data-context-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"
         data-save-label="${carlos:forHtmlAttribute(jobTypesSaveLabel)}"
         data-cancel-label="${carlos:forHtmlAttribute(jobTypesCancelLabel)}"
         data-save-error-label="${carlos:forHtmlAttribute(jobTypesSaveErrorLabel)}"
         data-save-unconfirmed-label="${carlos:forHtmlAttribute(jobTypesSaveUnconfirmedLabel)}"
         data-load-error-label="${carlos:forHtmlAttribute(jobTypesLoadErrorLabel)}">
    <h4><fmt:message key="admin.jobTypes.heading"/></h4>
    <table id="jobTypeTable" class="table table-bordered table-striped table-hover table-sm">
        <thead>
        <tr>
            <th><fmt:message key="admin.jobTypes.table.name"/></th>
            <th><fmt:message key="admin.jobTypes.table.description"/></th>
            <th><fmt:message key="admin.jobTypes.table.className"/></th>
            <th><fmt:message key="admin.jobTypes.table.validClass"/></th>
            <th><fmt:message key="admin.jobTypes.table.enabled"/></th>
            <th><fmt:message key="admin.jobTypes.table.updated"/></th>
        </tr>
        </thead>
        <tbody>
        </tbody>
    </table>
    <input type="button" class="btn btn-primary" value="<fmt:message key='admin.jobTypes.addNew'/>" data-on-click="admin.addJobType"/>
    </div>


    <div id="new-jobtype" title="<fmt:message key='admin.jobTypes.editorTitle'/>">
        <p class="validateTips"></p>

        <form id="jobTypeForm">
            <input type="hidden" name="jobType.id" id="jobTypeId" value="0"/>
            <fieldset>
                <div class="mb-3">
                    <label class="form-label" for="jobTypeName"><fmt:message key="admin.jobTypes.name"/>:*</label>
                    <input class="form-control" type="text" name="jobType.name" id="jobTypeName" value=""/>
                </div>
                <div class="mb-3">
                    <label class="form-label" for="jobTypeDescription"><fmt:message key="admin.jobTypes.description"/>:</label>
                    <textarea class="form-control" rows="5" name="jobType.description"
                              id="jobTypeDescription"></textarea>
                </div>
                <div class="mb-3">
                    <label class="form-label" for="jobTypeClassName"><fmt:message key="admin.jobTypes.className"/>:</label>
                    <input class="form-control" type="text" name="jobType.className" id="jobTypeClassName"
                           value=""/>
                </div>
                <div class="mb-3">
                    <label class="form-label" for="jobTypeEnabled"><fmt:message key="admin.jobTypes.enabled"/>: <input type="checkbox"
                                                                                      name="jobType.enabled"
                                                                                      id="jobTypeEnabled"/></label>
                    <div>

                    </div>
                </div>

            </fieldset>
        </form>
    </div>


    </body>
</html>
