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
    Rx Indication (drug reason) popup

    Purpose:
    Files and archives the indications (ICD9 reasons) of one prescribed medication. Opened from the
    Reason link of a drug in the Rx profile through the carlosrx/RxReason address (DrugReasonController).
    Its forms are sent to addDrugReason and archiveDrugReason.

    @since 2026-08-04
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>Drug Reason</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/css/rx/selectReason.css"/>
        <carlos:stylesheet href="/carlosrx/styles.css"/>
        <carlos:stylesheet href="/carlosrx/forms.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/rx/selectReason.js" defer="defer"/>
    </head>
    <body>
    <table role="presentation" id="AutoNumber1" data-start="rx.selectReason"
           data-settings="${carlos:forJsonAttribute(page.settings)}">
        <jsp:include page="/carlosrx/TopLinksFragment"/>
        <tr>
            <td class="rx-reason-left">
                <fieldset>
                    <legend>Patient Dx Registry</legend>
                    <table role="presentation">
                        <c:forEach items="${page.dxList}" var="dx">
                            <tr>
                                <td>
                                    <button type="button" class="rx-link"
                                            data-on-click="rx.assignPatientDx"
                                            data-code="${carlos:forHtmlAttribute(dx.code)}"
                                            data-name="${carlos:forHtmlAttribute(dx.description)}"
                                            title="${carlos:forHtmlAttribute(dx.title)}">
                                        <carlos:encode value="${dx.code}" context="html"/>
                                        - <carlos:encode value="${dx.shortDescription}" context="html"/>
                                    </button>
                                </td>
                            </tr>
                        </c:forEach>
                    </table>
                </fieldset>
                <fieldset>
                    <legend>Dx Quick List</legend>
                </fieldset>
            </td>

            <td class="rx-reason-main">
                <c:if test="${not empty page.message}">
                    <span class="rx-reason-message"><carlos:encode value="${page.message}" context="html"/></span>
                </c:if>

                <form action="${pageContext.request.contextPath}/carlosrx/addDrugReason" method="post" id="rxReasonForm">
                    <fieldset>
                        <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(page.demoNo)}"/>
                        <input type="hidden" name="drugId" value="${carlos:forHtmlAttribute(page.drugId)}"/>
                        <legend>Assign Indication</legend>
                        <input type="hidden" name="code" id="codeTxt"/>
                        <jsp:include page="/WEB-INF/jsp/oscarResearch/oscarDxResearch/dxJSONCodeSearch.jsp">
                            <jsp:param value="true" name="enableCodeSystemSelect"/>
                        </jsp:include>
                        <span id="jsonDxSearchDescription" aria-live="polite"></span>

                        <table role="presentation">
                            <tr>
                                <td class="label"><label for="comments">Additional Comments</label></td>
                                <td><textarea name="comments" id="comments"></textarea></td>
                            </tr>
                            <tr>
                                <td colspan="2">
                                    <input type="checkbox" name="primaryReasonFlag" id="primaryReasonFlag" value="true"/>
                                    <label for="primaryReasonFlag">Primary Indication</label>
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2"><input type="submit" id="saveRxReason" value="Save"/></td>
                            </tr>
                        </table>
                    </fieldset>
                </form>

                <table role="presentation">
                    <tr>
                        <td class="rx-reason-table-cell">
                            <fieldset class="rx-reason-current">
                                <legend>Current Indications</legend>
                                <table>
                                    <tr>
                                        <th scope="col"><fmt:message key="SelectReason.table.codingSystem"/></th>
                                        <th scope="col"><fmt:message key="SelectReason.table.code"/></th>
                                        <th scope="col"><fmt:message key="SelectReason.table.description"/></th>
                                        <th scope="col"><fmt:message key="SelectReason.table.comments"/></th>
                                        <th scope="col"><fmt:message key="SelectReason.table.primaryReasonFlag"/></th>
                                        <th scope="col"><fmt:message key="SelectReason.table.provider"/></th>
                                        <th scope="col"><fmt:message key="SelectReason.table.dateCoded"/></th>
                                        <th scope="col">Archive</th>
                                    </tr>
                                    <c:forEach items="${page.reasons}" var="drugReason">
                                        <tr>
                                            <td><carlos:encode value="${drugReason.codingSystem}" context="html"/></td>
                                            <td><carlos:encode value="${drugReason.code}" context="html"/></td>
                                            <td><carlos:encode value="${drugReason.description}" context="html"/></td>
                                            <td><carlos:encode value="${drugReason.comments}" context="html"/></td>
                                            <td><c:if test="${drugReason.primaryReason}">True</c:if></td>
                                            <td><carlos:encode value="${drugReason.providerNo}" context="html"/></td>
                                            <td><carlos:encode value="${drugReason.dateCoded}" context="html"/></td>
                                            <td>
                                                <button type="button" class="rx-link"
                                                        data-on-click="rx.toggleArchiveMenu"
                                                        data-target-id="${carlos:forHtmlAttribute(drugReason.archiveRowId)}">archive</button>
                                            </td>
                                        </tr>
                                        <tr id="${carlos:forHtmlAttribute(drugReason.archiveRowId)}" class="rx-hidden">
                                            <td colspan="7">
                                                <div>
                                                    <form action="${pageContext.request.contextPath}/carlosrx/archiveDrugReason" method="post">
                                                        <fieldset>
                                                            <legend>Archive Coding
                                                                System: <carlos:encode value="${drugReason.codingSystem}" context="html"/>
                                                                Code: <carlos:encode value="${drugReason.code}" context="html"/>
                                                            </legend>
                                                            <input type="hidden" name="reasonId" value="${carlos:forHtmlAttribute(drugReason.id)}"/>
                                                            <label>Reason: <input type="text" name="archiveReason"/></label>
                                                            <input type="submit" value="Archive"/>
                                                        </fieldset>
                                                    </form>
                                                </div>
                                            </td>
                                        </tr>
                                    </c:forEach>
                                </table>
                            </fieldset>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="rx-reason-divider"></td>
            <td class="rx-reason-divider"></td>
        </tr>
        <tr>
            <td colspan="2" class="rx-reason-spacer">&nbsp;</td>
        </tr>
        <tr>
            <td class="rx-reason-footer" colspan="2"></td>
        </tr>
    </table>
    </body>
</html>
