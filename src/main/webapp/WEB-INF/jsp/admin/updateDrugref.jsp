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
<%--
    Administration > Update Drugref status and trigger view.
    Model: page (DrugRefUpdateViewModel).
    Script: /js/admin/updateDrugref.js.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8">
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <title><fmt:message key="admin.admin.UpdateDrugref"/></title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/admin/updateDrugref.js" defer="defer"/>
        <style>
            #updateButton {
                padding-top: 19px;
            }
            #statusDisplay label {
                font-weight: bold;
                display: inline-block !important;
            }
        </style>
    </head>
    <body class="mainbody">
    <h3><fmt:message key="admin.admin.UpdateDrugref"/></h3>
    <div class="card card-body bg-body-tertiary"
         data-start="admin.updateDrugref"
         data-can-trigger-update="${page.canTriggerUpdate ? 'true' : 'false'}"
         data-version-address="${pageContext.request.contextPath}/rx/drugrefVersion?fresh=true"
         data-status-address="${pageContext.request.contextPath}/rx/drugrefUpdateStatus"
         data-start-address="${pageContext.request.contextPath}/rx/startDrugrefUpdate">
        <div id="dbInfo"></div>
        <div id="statusDisplay" style="display:none;">
            <div>
                <label for="drugDatabase"><fmt:message key="admin.admin.DrugRef.database"/>&colon; </label>
                <span id="drugDatabase"></span>
            </div>
            <div>
                <label for="drugDatabaseVersion"><fmt:message key="admin.admin.DrugRef.databaseVersion"/>&colon; </label>
                <span id="drugDatabaseVersion"></span>
            </div>
            <div>
                <label for="dbDateTime"><fmt:message key="admin.admin.DrugRef.updateDate"/>&colon; </label>
                <span id="dbDateTime"></span>
            </div>
        </div>
        <div id="updateButton" style="display:none;">
            <button id="updatedb" type="button" class="btn btn-primary"
                    data-on-click="admin.updateDrugref.start"><fmt:message key="admin.admin.UpdateDrugref"/></button>
        </div>
        <div id="updateResult" role="status" style="display:none;"></div>
    </div>
    </body>
</html>
