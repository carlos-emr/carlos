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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${ctx}/images/favicon.ico"/>
    <title>Lab Upload Utility</title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/lab/pathNetUpload.js" defer="defer"/>
</head>
<body class="BodyStyle links-stay-blue">
<table class="MainTable" id="scrollNumber1" role="presentation">
    <tr class="MainTableTopRow">
        <td class="MainTableTopRowLeftColumn" style="width:175px;">
            <fmt:message key="demographic.demographiceditdemographic.msgPatientDetailRecord"/>
        </td>
        <td class="MainTableTopRowRightColumn">
            <table class="TopStatusBar" role="presentation">
                <tr>
                    <td>Upload</td>
                    <td>&nbsp;</td>
                    <td class="align-right">
                        <a href="${ctx}/encounter/ViewHelp" data-on-click="open-window" data-window="help"
                           data-window-size="400x300"><fmt:message key="global.help"/></a> |
                        <a href="${ctx}/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> |
                        <a href="${ctx}/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a>
                    </td>
                </tr>
            </table>
        </td>
    </tr>
    <tr>
        <td class="MainTableLeftColumn valign-top">&nbsp;</td>
        <td class="MainTableRightColumn valign-top">
            <form action="${ctx}/lab/labUpload" method="POST" enctype="multipart/form-data"
                  data-on-submit="lab.pathNetUpload"
                  data-missing-file="You must select a file to upload">
                <input type="file" name="importFile" value="" aria-label="Lab file"/>
                <input type="submit" name="Submit" value="Import"/>
                <output id="waitingMessage" hidden>Uploading lab file...</output>
            </form>
            <c:if test="${not empty actionErrors}">
                <carlos:messages value="${actionErrors}" cssClass="error"/>
            </c:if>
            <c:choose>
                <c:when test="${page.outcome eq 'success'}">
                    <div>Lab File Successfully Uploaded</div>
                </c:when>
                <c:when test="${page.outcome eq 'exception'}">
                    <div>There has been a problem Uploading this lab file</div>
                </c:when>
                <c:when test="${page.outcome eq 'uploadedPreviously'}">
                    <div>This file has already been processed</div>
                </c:when>
            </c:choose>
        </td>
    </tr>
    <tr>
        <td class="MainTableBottomRowLeftColumn">&nbsp;</td>
        <td class="MainTableBottomRowRightColumn valign-top">&nbsp;</td>
    </tr>
</table>
</body>
</html>
