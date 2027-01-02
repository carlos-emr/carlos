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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="eform.showmyform.msgViewFrm" var="viewFormTitle"/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="eform.showmyform.title"/></title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
        <carlos:stylesheet href="/css/eform/eformList.css"/>
        <carlos:script src="/js/global.js"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js"/>
        <carlos:script src="/library/jquery/jquery-compat.js"/>
        <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js"/>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js"/>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js"/>
        <carlos:script src="/js/jquery.fileDownload.js"/>
        <carlos:script src="/share/javascript/Oscar.js"/>
        <carlos:script src="/js/carlosPage.js"/>
        <carlos:script src="/js/eform/eformList.js"/>
    </head>
    <body class="BodyStyle">
    <div data-start="eform.patientFormListSingle" data-settings="${carlos:forJsonAttribute(page.settings)}">
    <table class="MainTable" id="scrollNumber1" name="encounterTable">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowRightColumn">
                <table class="TopStatusBar">
                    <tr>
                        <td><fmt:message key="eform.showmyform.msgFormLybrary"/></td>
                        <td>&nbsp;</td>
                        <td class="eform-top-status-right"><a
                                href="${pageContext.request.contextPath}/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> | <a
                                href="${pageContext.request.contextPath}/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a></td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableRightColumn" valign="top">
                <div>
                    <table class="elements" width="100%">
                        <tr class="eform-table-header-deep">
                            <th><fmt:message key="eform.showmyform.btnFormName"/></th>
                            <th><a href="efmpatientformlistsingle?fdid=${carlos:forUriComponent(page.fdid)}&amp;demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;orderby=form_subject&amp;parentAjaxId=${carlos:forUriComponent(page.parentAjaxId)}"><fmt:message key="eform.showmyform.btnSubject"/></a></th>
                            <th><a href="efmpatientformlistsingle?fdid=${carlos:forUriComponent(page.fdid)}&amp;demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;parentAjaxId=${carlos:forUriComponent(page.parentAjaxId)}"><fmt:message key="eform.showmyform.formDate"/></a></th>
                            <th><fmt:message key="eform.showmyform.msgAction"/></th>
                        </tr>
                        <c:choose>
                            <c:when test="${empty page.forms}">
                                <tr>
                                    <td align="center" colspan="5"><fmt:message key="eform.showmyform.msgNoData"/></td>
                                </tr>
                            </c:when>
                            <c:otherwise>
                                <c:forEach items="${page.forms}" var="curform" varStatus="loop">
                                <tr class="${loop.index % 2 eq 1 ? 'eform-row-alt' : 'eform-row-plain'}">
                                    <td>
                                        <a href="efmshowform_data?fdid=${carlos:forUriComponent(curform.fdid)}&amp;appointment=${carlos:forUriComponent(page.appointment)}"
                                           data-on-click="eform.openForm" data-window="FormP${loop.index}"
                                           title="${carlos:forHtmlAttribute(viewFormTitle)}"><carlos:encode value="${curform.formName}"/></a>
                                    </td>
                                    <td><carlos:encode value="${curform.formSubject}"/></td>
                                    <td align="center"><carlos:encode value="${curform.formDate}"/></td>
                                    <td align="center">
                                        <form method="post" action="${pageContext.request.contextPath}/eform/removeEForm" class="eform-inline-form">
                                            <input type="hidden" name="fdid" value="${carlos:forHtmlAttribute(curform.fdid)}"/>
                                            <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
                                            <input type="hidden" name="callpage" value="single"/>
                                            <input type="hidden" name="parentAjaxId" value="${carlos:forHtmlAttribute(page.parentAjaxId)}"/>
                                            <input type="hidden" name="appointment" value="${carlos:forHtmlAttribute(page.appointment)}"/>
                                            <input type="hidden" name="orderby" value="${carlos:forHtmlAttribute(page.orderByRequest)}"/>
                                            <button type="button" class="btn btn-link p-0 border-0 align-baseline"
                                                    data-on-click="eform.confirmDeleteForm"><fmt:message key="eform.uploadimages.btnDelete"/></button>
                                        </form>
                                    </td>
                                </tr>
                                </c:forEach>
                            </c:otherwise>
                        </c:choose>
                    </table>
                    <button type="button" data-on-click="eform.saveSingleAsPdf">Save as PDF</button>
                </div>
            </td>
        </tr>
    </table>
    </div>
    </body>
</html>
