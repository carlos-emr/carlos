<%--


    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%--
    dxResearchSelectAssociations.jsp - Manage diagnosis code associations

    Purpose:
    Administration page for managing associations between issue list codes and
    disease registry codes. Supports CSV import (replace or append), export,
    automatch (auto-generate registry entries from associations), and clearing
    all associations.

    The associations table is populated dynamically via fetch from
    dxResearchListAssociations.

    Opened from dxResearchCustomization.jsp "Edit Associations" button.

    @since 2006-01-01 (original OSCAR implementation)
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<fmt:message key="oscarResearch.oscarDxResearch.dxCustomization.issueList" var="i18nIssueList"/>
<fmt:message key="global.disease" var="i18nDiseaseRegistry"/>
<fmt:message key="oscarResearch.oscarDxResearch.dxCustomization.codeType" var="i18nCodeType"/>
<fmt:message key="oscarResearch.oscarDxResearch.dxResearch.msgCode" var="i18nCode"/>
<fmt:message key="oscarResearch.oscarDxResearch.dxResearchCodeSearch.msgDescription" var="i18nDescription"/>
<fmt:message key="oscarResearch.oscarDxResearch.dxCustomization.confirmClearAssociations" var="i18nConfirmClear"/>
<fmt:message key="oscarResearch.oscarDxResearch.dxCustomization.confirmAutomatch" var="i18nConfirmAutomatch"/>
<fmt:message key="oscarResearch.oscarDxResearch.dxCustomization.automatchResultPrefix" var="i18nAutomatchResult"/>
<fmt:message key="global.error" var="i18nError"/>
<fmt:message key="global.btnSubmit" var="btnSubmitLabel"/>
<fmt:message key="oscarResearch.oscarDxResearch.dxCustomization.btnAutomatch" var="btnAutomatchLabel"/>
<fmt:message key="oscarResearch.oscarDxResearch.dxCustomization.btnClearAssociations" var="btnClearLabel"/>
<fmt:message key="global.btnExport" var="btnExportLabel"/>
<fmt:message key="global.btnClose" var="btnCloseLabel"/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <title><fmt:message key="oscarResearch.oscarDxResearch.dxCustomization.selectAssociations"/></title>
        <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/dxresearch/dxResearchSelectAssociations.js" defer="defer"/>
    </head>

    <body>
    <div class="container pt-2"
         data-start="dx-associations"
         data-list-url="${pageContext.request.contextPath}/oscarResearch/oscarDxResearch/dxResearchListAssociations"
         data-clear-url="${pageContext.request.contextPath}/oscarResearch/oscarDxResearch/dxResearchClearAssociations"
         data-export-url="${pageContext.request.contextPath}/oscarResearch/oscarDxResearch/dxResearchExportAssociations"
         data-rebuild-url="${pageContext.request.contextPath}/oscarResearch/oscarDxResearch/dxResearchRebuildAssociations"
         data-i18n-issue-list="${carlos:forHtmlAttribute(i18nIssueList)}"
         data-i18n-disease-registry="${carlos:forHtmlAttribute(i18nDiseaseRegistry)}"
         data-i18n-code-type="${carlos:forHtmlAttribute(i18nCodeType)}"
         data-i18n-code="${carlos:forHtmlAttribute(i18nCode)}"
         data-i18n-description="${carlos:forHtmlAttribute(i18nDescription)}"
         data-i18n-confirm-clear="${carlos:forHtmlAttribute(i18nConfirmClear)}"
         data-i18n-confirm-automatch="${carlos:forHtmlAttribute(i18nConfirmAutomatch)}"
         data-i18n-automatch-result="${carlos:forHtmlAttribute(i18nAutomatchResult)}"
         data-i18n-load-error="${carlos:forHtmlAttribute(i18nError)}"
         data-i18n-action-error="${carlos:forHtmlAttribute(i18nError)}">
        <carlos:messages value="${actionErrors}" cssClass="alert alert-danger"/>

        <%-- Page header matching search.jsp / report.jsp pattern --%>
        <div class="page-header-bar">
            <h4 class="page-header-title">
                <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" fill="currentColor" class="page-header-icon" viewBox="0 0 16 16">
                    <path d="M1 11.5a.5.5 0 0 0 .7.5L8 8.9l6.3 3.1a.5.5 0 0 0 .7-.5V4.5a.5.5 0 0 0-.7-.5L8 7.1 1.7 4a.5.5 0 0 0-.7.5z"/>
                </svg>
                &nbsp;<fmt:message key="oscarResearch.oscarDxResearch.dxCustomization.selectAssociations"/>
            </h4>
        </div>

        <output role="status" class="d-block mt-2"></output>

        <%-- Associations table — populated dynamically via fetch --%>
        <table id="associations" class="table table-sm table-bordered table-striped" style="margin-top:10px;">
        </table>

        <%-- CSV upload form for importing associations --%>
        <div class="card" style="margin-top:15px;">
            <div class="card-body">
                <h5 class="card-title"><fmt:message key="oscarResearch.oscarDxResearch.dxCustomization.uploadCsvTitle"/></h5>
                <form action="${pageContext.request.contextPath}/oscarResearch/oscarDxResearch/dxResearchUploadAssociations"
                      method="post" enctype="multipart/form-data">
                    <div class="mb-2">
                        <input type="file" class="form-control form-control-sm" name="file" id="file" accept=".csv"/>
                    </div>
                    <div class="mb-2">
                        <c:if test="${bulkWriteAllowed}">
                            <div class="form-check form-check-inline">
                                <input class="form-check-input" type="radio" name="replace" value="true" id="replaceRadio"/>
                                <label class="form-check-label" for="replaceRadio"><fmt:message key="oscarResearch.oscarDxResearch.dxCustomization.replace"/></label>
                            </div>
                        </c:if>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="replace" value="false" id="appendRadio" checked/>
                            <label class="form-check-label" for="appendRadio"><fmt:message key="oscarResearch.oscarDxResearch.dxCustomization.append"/></label>
                        </div>
                    </div>
                    <input type="submit" class="btn btn-primary btn-sm" name="submit"
                           value="${carlos:forHtmlAttribute(btnSubmitLabel)}"/>
                </form>
            </div>
        </div>

        <%-- Action buttons --%>
        <div class="mt-3 d-flex flex-wrap gap-2">
            <c:if test="${bulkWriteAllowed}">
                <input id="automatch" type="button" class="btn btn-primary"
                       value="${carlos:forHtmlAttribute(btnAutomatchLabel)}"
                       data-on-click="dx-associations.automatch"/>
            </c:if>
            <c:if test="${clearAllowed}">
                <input id="clear_list" type="button" class="btn btn-danger"
                       value="${carlos:forHtmlAttribute(btnClearLabel)}"
                       data-on-click="dx-associations.clear"/>
            </c:if>
            <input id="export" type="button" class="btn btn-secondary"
                   value="${carlos:forHtmlAttribute(btnExportLabel)}"
                   data-on-click="dx-associations.export"/>
            <input id="close" type="button" class="btn btn-secondary"
                   value="${carlos:forHtmlAttribute(btnCloseLabel)}"
                   data-on-click="close-window"/>
        </div>

    </div>
    </body>
</html>
