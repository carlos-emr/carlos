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
    Administration > Upload Agreement.
    Model: page (UploadEntryTextViewModel), actionErrors.
    Script: /js/admin/uploadEntryText.js.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.admin.uploadEntryTxt"/></title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
    <carlos:stylesheet href="/share/calendar/calendar.css"/>
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
    <carlos:script src="/library/dompurify/purify.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
    <carlos:script src="/share/calendar/lang/calendar-en.js" defer="defer"/>
    <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/admin/uploadEntryText.js" defer="defer"/>
    <style>
        .upload-warning-icon {
            vertical-align: middle;
            font-family: Arial, sans-serif;
            font-size: 20px;
            font-weight: bold;
            color: #ababab;
            cursor: pointer;
        }
        .upload-error-text {
            color: red;
        }
        .aua-preview-wrap {
            float: right;
            text-align: center;
        }
        .aua-preview-box {
            margin-left: auto;
            margin-right: auto;
            text-align: left;
            width: 70%;
            padding: 5px;
            border: 2px groove black;
        }
    </style>
</head>
<body>
<%-- Why the upload itself was refused: an empty file, more than 50 MB, too many
     files or fields, a body that cannot be read. Nothing was done with it then,
     so nothing else on this page says so, and without this block the user would
     see the form again as after a reload. --%>
<c:if test="${not empty actionErrors}">
    <div class="alert alert-danger" role="alert">
        <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
    </div>
</c:if>

<table class="MainTable" role="presentation" data-start="admin.uploadEntryText">
    <tr class="MainTableTopRow">
        <td class="MainTableTopRowLeftColumn" style="width:175px">&nbsp;</td>
        <td class="MainTableTopRowRightColumn">
            <table class="TopStatusBar" role="presentation">
                <tr>
                    <td><fmt:message key="admin.admin.uploadEntryTxt"/></td>
                    <td>&nbsp;</td>
                    <td class="align-right"><a
                            href="${pageContext.request.contextPath}/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> | <a
                            href="${pageContext.request.contextPath}/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a></td>
                </tr>
            </table>
        </td>
    </tr>
    <tr>
        <td class="MainTableLeftColumn valign-top">&nbsp;</td>
        <td class="MainTableRightColumn">
            <form action="${pageContext.request.contextPath}/admin/uploadEntryText" method="post" enctype="multipart/form-data">

                <span id="valid-duration-prompt">How long is agreement valid?</span><br>

                <select name="validDurationNumber" aria-labelledby="valid-duration-prompt">
                    <c:forEach var="n" items="${page.durations}">
                        <option value="${carlos:forHtmlAttribute(n)}" ${page.duration eq n ? 'selected' : ''}><carlos:encode value="${n}"/></option>
                    </c:forEach>
                </select>

                <select name="validDurationPeriod" aria-label="Duration unit">
                    <option value="year" ${page.period eq 'year' ? 'selected' : ''}>Year</option>
                    <option value="month" ${page.period eq 'month' ? 'selected' : ''}>Month</option>
                    <option value="weeks" ${page.period eq 'weeks' ? 'selected' : ''}>Weeks</option>
                    <option value="days" ${page.period eq 'days' ? 'selected' : ''}>Days</option>
                </select>

                <br>OR<br>
                <input type="checkbox" name="validForever" value="forever" aria-labelledby="valid-forever-prompt" ${page.validForever ? 'checked' : ''}>
                <span id="valid-forever-prompt">Forever with an agreement past</span>
                <input name="foreverFrom" type="text" id="foreverFrom" aria-labelledby="valid-forever-prompt"
                       value="${carlos:forHtmlAttribute(page.fromDate)}"/>
                <button type="button" class="plain-button" id="foreverFrom_cal" aria-label="Open calendar">
                    <img src="${pageContext.request.contextPath}/images/cal.gif" alt="">
                </button>

                <br>
                <br>
                <span id="agreement-file-prompt">Agreement file (txt file)</span>
                <input type="file" name="importFile" aria-labelledby="agreement-file-prompt">
                <span title="<fmt:message key='global.uploadWarningBody'/>" class="upload-warning-icon"><img
                        src="${pageContext.request.contextPath}/images/icon_alertsml.gif" alt=""/></span>

                <br>
                <input type="submit" value="<fmt:message key='admin.admin.uploadEntryTxt'/>">
            </form>
        </td>
    </tr>
    <c:if test="${page.error ne null}">
        <tr>
            <td class="MainTableLeftColumn valign-top">&nbsp;</td>
            <td class="MainTableRightColumn">
                <c:if test="${page.error eq true}">
                    <span class="upload-error-text"><fmt:message key="admin.admin.ErrorUploadEntryTxt"/></span>
                </c:if>
            </td>
        </tr>
    </c:if>
    <tr>
        <td class="MainTableBottomRowLeftColumn">&nbsp;</td>
        <td class="MainTableBottomRowRightColumn valign-top">
            <hr>
            <%-- The sanitized form the login page shows, passed through carlosPage.clean() in the browser. --%>
            <c:choose>
                <c:when test="${page.agreementHtml ne null}">
                    <div class="aua-preview-wrap" id="auaText">
                        <div class="aua-preview-box" data-agreement-html="${carlos:forHtmlAttribute(page.agreementHtml)}"></div>
                    </div>
                </c:when>
                <c:otherwise>
                    No text
                </c:otherwise>
            </c:choose>
        </td>
    </tr>
</table>
</body>
</html>