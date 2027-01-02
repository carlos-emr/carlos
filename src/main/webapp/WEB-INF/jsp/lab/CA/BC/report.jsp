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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${ctx}/images/favicon.ico"/>
    <title>CARLOS PathNET - View Lab Report</title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/share/css/oscar.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/lab/pathNetReport.js" defer="defer"/>
</head>
<body>
<div data-start="lab.pathNetReport">
<form action="${ctx}/lab/CA/BC/SignPathnetReport" method="post">
    <table class="DarkBG" style="width:100%;" role="presentation">
        <tr>
            <td style="height:40px; width:25px;"></td>
            <td class="align-left" style="width:50%; color:#4D4D4D;">
                <strong><span style="font-size:large;">CARLOS</span><span style="font-size:medium;">PathNET - View Lab Report</span></strong>
            </td>
            <td class="Text align-right no-wrap">
                <c:if test="${page.signed}">
                    <strong>Signed Off By: </strong><carlos:encode value="${page.signerName}"/>
                    on <carlos:encode value="${page.signedOn}"/>
                </c:if>
                <input type="hidden" name="pid" value="${carlos:forHtmlAttribute(page.pid)}"/>
                <label><input type="checkbox" data-on-click="lab.pathNetReport.sign"${page.signed ? ' checked disabled' : ''}/>Sign</label>
            </td>
        </tr>
    </table>
</form>

<table style="width:100%;" role="presentation">
    <tr>
        <td colspan="4" class="align-right">
            <input type="button" name="print" value="Print" data-on-click="print-page"/>
        </td>
    </tr>
    <c:if test="${not empty page.patient}">
        <tr>
            <td class="Text" style="width:100px;">Patient:</td>
            <td class="Text"><carlos:encode value="${page.patient.name}"/></td>
            <td class="Text align-right">DOB:</td>
            <td class="Text" style="width:100px;"><carlos:encode value="${page.patient.dateOfBirth}"/></td>
        </tr>
        <tr>
            <td class="Text">PHN:</td>
            <td class="Text"><carlos:encode value="${page.patient.phn}"/></td>
            <td class="Text align-right">Age:</td>
            <td class="Text"><carlos:encode value="${page.patient.age}"/></td>
        </tr>
        <tr>
            <td class="Text"></td>
            <td class="Text"></td>
            <td class="Text align-right">Sex:</td>
            <td class="Text"><carlos:encode value="${page.patient.sex}"/></td>
        </tr>
        <tr>
            <td class="Text">Address:</td>
            <td class="Text" colspan="3"><carlos:encode value="${page.patient.address}"/></td>
        </tr>
        <tr>
            <td class="Text">Phone:</td>
            <td class="Text"><carlos:encode value="${page.patient.phone}"/></td>
            <td class="Text"></td>
            <td class="Text"></td>
        </tr>
    </c:if>
    <c:forEach items="${page.orders}" var="order">
        <tr>
            <td colspan="4">&nbsp;</td>
        </tr>
        <tr>
            <td class="Text">Lab:</td>
            <td class="Text" colspan="3"><carlos:encode value="${order.labLabel}"/></td>
        </tr>
        <tr>
            <td class="Text">Ordered By:</td>
            <td class="Text">
                <c:forEach items="${order.orderingProviders}" var="line" varStatus="status">
                    <c:if test="${status.index gt 0}">,<br/></c:if><carlos:encode value="${line}"/>
                </c:forEach>
            </td>
            <td class="Text">Requested On:</td>
            <td class="Text"><carlos:encode value="${order.requestedOn}"/></td>
        </tr>
        <tr>
            <td class="Text">Copies To:</td>
            <td class="Text">
                <c:forEach items="${order.copiesTo}" var="line" varStatus="status">
                    <c:if test="${status.index gt 0}">,<br/></c:if><carlos:encode value="${line}"/>
                </c:forEach>
            </td>
            <td class="Text">Observed On:</td>
            <td class="Text"><carlos:encode value="${order.observedOn}"/></td>
        </tr>
    </c:forEach>
</table>

<table class="cell-spacing-0 cell-padding-0" style="width:100%;">
    <tbody>
    <c:forEach items="${page.results}" var="item">
        <c:if test="${item.showSectionHeader}">
            <tr><td colspan="7">&nbsp;</td></tr>
            <tr><td class="Section" colspan="7"><carlos:encode value="${item.sectionName}"/></td></tr>
        </c:if>
        <c:if test="${item.showServiceHeader}">
            <tr><td colspan="7">&nbsp;</td></tr>
            <tr>
                <td class="Text" colspan="3"><strong>Service Id:</strong><carlos:encode value="${item.serviceId}"/></td>
                <td class="Text no-wrap"><strong>Last Modified:</strong><carlos:encode value="${item.lastModified}"/></td>
                <td class="Text no-wrap" colspan="3"><strong>Result Status:</strong><carlos:encode value="${item.resultStatus}"/></td>
            </tr>
            <tr>
                <td class="Text valign-top">Note:</td>
                <td class="Text" colspan="6"><carlos:encode value="${item.headerNote}"/>&nbsp;</td>
            </tr>
        </c:if>
        <c:if test="${item.hasObxRow}">
            <c:if test="${item.showColumnHeader}">
                <tr>
                    <td>&nbsp;</td>
                    <th scope="col" style="width:15%;" class="Header">Test</th>
                    <th scope="col" style="width:5%;" class="Header">Flags</th>
                    <th scope="col" style="width:55%;" class="Header">Results</th>
                    <th scope="col" style="width:8%;" class="Header">Range</th>
                    <th scope="col" style="width:8%;" class="Header">Units</th>
                    <th scope="col" class="Header">Note</th>
                </tr>
            </c:if>
            <tr>
                <td>&nbsp;</td>
                <td class="Text no-wrap ${item.odd ? 'LightBG' : 'WhiteBG'}"><carlos:encode value="${item.testName}"/></td>
                <td class="Text no-wrap ${item.odd ? 'LightBG' : 'WhiteBG'}">
                    <strong><c:choose><c:when test="${empty item.abnormalFlag}">&nbsp;</c:when><c:otherwise><carlos:encode value="${item.abnormalFlag}"/></c:otherwise></c:choose></strong>
                </td>
                <td class="Text ${item.odd ? 'LightBG' : 'WhiteBG'}">
                    <c:choose>
                        <c:when test="${item.abnormal}"><strong><carlos:encode value="${item.observationResult}"/></strong></c:when>
                        <c:otherwise><carlos:encode value="${item.observationResult}"/></c:otherwise>
                    </c:choose>
                </td>
                <td class="Text no-wrap ${item.odd ? 'LightBG' : 'WhiteBG'}"><carlos:encode value="${item.referenceRange}"/></td>
                <td class="Text no-wrap ${item.odd ? 'LightBG' : 'WhiteBG'}"><carlos:encode value="${item.units}"/></td>
                <td class="Text no-wrap ${item.odd ? 'LightBG' : 'WhiteBG'}"
                    title="${carlos:forHtmlAttribute(item.fullNote)}"><carlos:encode value="${item.previewNote}"/></td>
            </tr>
        </c:if>
    </c:forEach>
    </tbody>
</table>

<c:forEach items="${page.notes}" var="noteText" varStatus="status">
    <form action="${ctx}/lab/CA/BC/SavePathnetReportNotes" method="post">
        <input type="hidden" name="pid" value="${carlos:forHtmlAttribute(page.pid)}"/>
        <br/>
        <label for="notes_${status.index}"><strong>Notes:</strong></label>
        <textarea id="notes_${status.index}" name="notes" rows="7" style="width:100%;"><carlos:encode value="${noteText}"/></textarea>
        <div class="LightBG align-right"><input type="submit" value="Save"/></div>
    </form>
</c:forEach>
</div>
</body>
</html>
