<%--

    Copyright (c) 2012- Centre de Medecine Integree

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
    Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
    as part of the OSCAR McMaster EMR System


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>

<%@page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>

<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="carlos" prefix="carlos" %>

<%--
    Document description templates: the clinic-wide list (setDefault=true, from Administration) or
    the signed-in provider's own list (from Preferences).
    Attributes: ofClinic, mayChange (without it Add, Update and Delete stay hidden), owner (the word
    "null" for the clinic), usesClinicList, documentTypes.
    @since 2012
--%>

<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta http-equiv="Content-Type" content="text/html; charset=UTF-8">
    <title><fmt:message key="provider.setDocumentDescriptionTemplate.title"/></title>
    <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/admin/displayDocumentDescriptionTemplate.js" defer="defer"/>
</head>
<body>
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
<fmt:message key="provider.setDocumentDescriptionTemplate.DescriptionCannotBeEmpty" var="emptyDescriptionMessage"/>
<p id="templateStatus" role="alert"></p>
<%-- Holds the fields for the script, which sends each change itself. The form is never submitted. --%>
<form name="docDescriptionForm"
      data-start="admin.docDescriptionTemplate"
      data-templates-editable="${carlos:forHtmlAttribute(mayChange)}"
      data-empty-message="${carlos:forHtmlAttribute(emptyDescriptionMessage)}"
      data-add-url="${pageContext.request.contextPath}/DocumentDescriptionTemplateAdd"
      data-update-url="${pageContext.request.contextPath}/DocumentDescriptionTemplateUpdate"
      data-delete-url="${pageContext.request.contextPath}/DocumentDescriptionTemplateDelete"
      data-by-doc-type-url="${pageContext.request.contextPath}/DocumentDescriptionTemplateByDocType"
      data-by-id-url="${pageContext.request.contextPath}/DocumentDescriptionTemplateById"
      data-save-preference-url="${pageContext.request.contextPath}/DocumentDescriptionTemplateSavePreference">
    <div id="usefault" style="${ofClinic ? 'visibility:hidden' : ''}">
        <input type="checkbox" name="useclinicdefault" ${usesClinicList ? 'checked' : ''}
               id="useclinicdefault" data-on-click="admin.docDescriptionTemplate.toggleDefault"><fmt:message key="provider.setDocumentDescriptionTemplate.useClinicDefault"/>
    </div>
    <c:if test="${ofClinic}">
        <fmt:message key="provider.setDocumentDescriptionTemplate.setClinicDefault"/>
    </c:if>
    <p>

    <table id="docTypeTable">
        <tr>
            <td><fmt:message key="provider.setDocumentDescriptionTemplate.Type"/>:</td>
            <td>
                <select name="docType" id="docType" data-on-change="admin.docDescriptionTemplate.docType">
                    <option value=""><fmt:message key="dms.incomingDocs.selectType"/></option>
                    <c:forEach var="type" items="${documentTypes}">
                        <option value="<carlos:encode value="${type}" context="htmlAttribute"/>"><carlos:encode value="${type}"/></option>
                    </c:forEach>
                </select>
            </td>
        </tr>
        <tr>
            <td>
                <fmt:message key="provider.setDocumentDescriptionTemplate.Description"/>:
            </td>
            <td>
                <div id="docDescriptionList"></div>
            </td>
        </tr>
    </table>
    <p>
    <p>

    <table style="visibility:hidden" id="tblDesc">
        <tr>
            <th align="left"><label for="docDescriptionShortcut"><fmt:message key="provider.setDocumentDescriptionTemplate.DescriptionShortcut"/></label></th>
            <th align="left"><label for="docDescription"><fmt:message key="provider.setDocumentDescriptionTemplate.Description"/></label></th>
        </tr>
        <tr>
            <td><input type="hidden" name="providerNo" value="<carlos:encode value="${owner}" context="htmlAttribute"/>"><input
                    type="hidden" name="descriptionId"><input id="docDescriptionShortcut" name="docDescriptionShortcut" maxlength="20" size="20"
                                                              value=""${mayChange ? '' : ' readonly'}></td>
            <td><input id="docDescription" name="docDescription" maxlength="255" size="60" value=""${mayChange ? '' : ' readonly'}></td>
        </tr>
        <tr>
            <td colspan="2"><input type="button"
                                   value="<fmt:message key="provider.setDocumentDescriptionTemplate.Add"/>"
                                   id="addDescription" data-on-click="admin.docDescriptionTemplate.add">
                <input type="button" value="<fmt:message key="provider.setDocumentDescriptionTemplate.Update"/>"
                       id="updateDescription" data-on-click="admin.docDescriptionTemplate.update">
                <input type="button" value="<fmt:message key="provider.setDocumentDescriptionTemplate.Delete"/>"
                       id="deleteDescription" data-on-click="admin.docDescriptionTemplate.delete">
            </td>
        </tr>
    </table>
</form>
</body>
</html>
