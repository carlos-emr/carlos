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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.providertemplate.btnEdit" var="editBtnLabel"/>
<fmt:message key="admin.providertemplate.btnSave" var="saveBtnLabel"/>
<fmt:message key="admin.providertemplate.btnDelete" var="deleteBtnLabel"/>
<fmt:message key="admin.providertemplate.btnExit" var="exitBtnLabel"/>
<c:set var="ctx" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8">
        <link rel="icon" href="${ctx}/images/favicon.ico"/>
        <title><fmt:message key="admin.providertemplate.title"/></title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/admin/providertemplate.js" defer="defer"/>
    </head>
    <body data-start="admin.providertemplate">

    <div class="container-fluid">
        <div class="row">
            <div class="col-md-12">

                <h3><fmt:message key="admin.providertemplate.msgTitle"/></h3>

                <c:if test="${not empty result}">
                    <p id="template-result" role="status"><fmt:message key="${result}"/></p>
                </c:if>

                <div class="card card-body bg-body-tertiary">
                    <form name="edittemplate" method="post" action="${ctx}/admin/ProviderTemplateEdit" class="d-flex flex-wrap align-items-center gap-2">
                        Select Template<br>
                        <select name="name">
                            <c:forEach items="${allTemplates}" var="encounterTemplate">
                                <option value="${carlos:forHtmlAttribute(encounterTemplate.encounterTemplateName)}"><carlos:encode value="${encounterTemplate.encounterTemplateName}"/></option>
                            </c:forEach>
                        </select>
                        <input type="submit" value="${carlos:forHtmlAttribute(editBtnLabel)}" class="btn btn-secondary">
                    </form>
                </div>

                <div class="card card-body bg-body-tertiary">
                    <%-- The Enter key in a field would press Save, and an existing template would be replaced by the empty form. --%>
                    <form name="template" method="post" action="${ctx}/admin/ProviderTemplateSave"
                          data-on-keydown="admin.providertemplate.blockEnter">
                        <fmt:message key="admin.providertemplate.formTemplateName"/>:<br>
                        <input type="text" name="name" value="${carlos:forHtmlAttribute(editTemplate.encounterTemplateName)}"
                               class="form-control" maxlength="50"> <!-- match the definition in the schema -->

                        <br><br>

                        <fmt:message key="admin.providertemplate.formTemplateText"/>:<br>
                        <textarea name="value" rows="20" class="form-control"><carlos:encode value="${editTemplate.encounterTemplateValue}" context="html"/></textarea>

                        <br>
                        <input type="submit" value="${carlos:forHtmlAttribute(saveBtnLabel)}" class="btn btn-primary">
                        <input type="submit" value="${carlos:forHtmlAttribute(deleteBtnLabel)}"
                               formaction="${ctx}/admin/ProviderTemplateDelete" class="btn btn-danger float-start me-1">

                        <input type="button" name="Button" id="exit-btn"
                               value="${carlos:forHtmlAttribute(exitBtnLabel)}" class="btn btn-secondary"
                               data-on-click="close-window">

                    </form>
                </div>

            </div><!-- col-md-12 -->
        </div><!-- row fluid -->
    </div><!-- container -->

    </body>
</html>
