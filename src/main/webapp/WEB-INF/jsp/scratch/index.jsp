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
<c:url var="scratchUrl" value="/Scratch"/>
<c:url var="showVersionUrl" value="/ScratchShowVersion"/>
<c:url var="listVersionsUrl" value="/ScratchListVersions"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">

<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="ScratchPad.title"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/scratch/index.js" defer="defer"/>
    <style>
        :root * {
            font-family: Arial, "Helvetica Neue", Helvetica, sans-serif !important;
        }

        html {
            overscroll-behavior: none;
        }

        :root * :not(h2):not(h4) {
            font-size: 12px;
            line-height: 1 !important;
            -webkit-font-smoothing: antialiased;
            -moz-osx-font-smoothing: grayscale;
        }

        .heading {
            display: flex;
            justify-content: flex-start;
            align-items: first baseline;
            width: 100%;
        }

        .heading .page-title {
            width: 100%;
        }

        .heading .user-name {
            width: 100%;
            justify-content: center;
        }

        table {
            border-collapse: collapse;
            width: 100%;
            display: flex;
            justify-content: center;
            align-content: flex-start;
            align-items: stretch;
            flex-direction: column;
        }

        table tr {
            display: flex;
            flex-direction: row;
        }

        table tr td {
            padding: 10px;
            vertical-align: top;
        }

        table tr td.MainTableRightColumn {
            width: 100%;
            display: flex;
            flex-direction: column;
            flex: 1;
        }

        .MainTableRightColumn > textarea {
            flex: 1;
        }

        textarea {
            width: 100%;
            box-sizing: border-box;
            min-height: 346px;
            background-color: #ffffff;
            box-shadow: 0 2px 4px 0 rgba(38, 40, 42, 0.3);
            border-radius: 4px;
            border: lightgray thin solid;
            padding: 10px;
        }
    </style>
</head>

<body>
<div class="container">
    <div class="heading">
        <div class="page-title">
            <h2 style="font-size: 30px;margin-top: 20px;margin-bottom: 10px;font-weight:bold;line-height: 1.1">
                <svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" fill="currentColor" class="bi bi-card-list" viewBox="0 0 16 16" aria-hidden="true">
                    <path d="M14.5 3a.5.5 0 0 1 .5.5v9a.5.5 0 0 1-.5.5h-13a.5.5 0 0 1-.5-.5v-9a.5.5 0 0 1 .5-.5zm-13-1A1.5 1.5 0 0 0 0 3.5v9A1.5 1.5 0 0 0 1.5 14h13a1.5 1.5 0 0 0 1.5-1.5v-9A1.5 1.5 0 0 0 14.5 2z"></path>
                    <path d="M5 8a.5.5 0 0 1 .5-.5h7a.5.5 0 0 1 0 1h-7A.5.5 0 0 1 5 8m0-2.5a.5.5 0 0 1 .5-.5h7a.5.5 0 0 1 0 1h-7a.5.5 0 0 1-.5-.5m0 5a.5.5 0 0 1 .5-.5h7a.5.5 0 0 1 0 1h-7a.5.5 0 0 1-.5-.5m-1-5a.5.5 0 1 1-1 0 .5.5 0 0 1 1 0M4 8a.5.5 0 1 1-1 0 .5.5 0 0 1 1 0m0 2.5a.5.5 0 1 1-1 0 .5.5 0 0 1 1 0"></path>
                </svg>
                <fmt:message key="ScratchPad.title"/>
            </h2>
        </div>
        <div class="user-name">
            <h4><carlos:encode value="${page.userFirstName}"/> <carlos:encode value="${page.userLastName}"/></h4>
        </div>
    </div>

    <table class="MainTable table-sm table-borderless" id="scrollNumber1" role="presentation">
        <tr>
            <td class="MainTableLeftColumn" id="tablelle">
                <button type="button" style="margin-bottom: 8px;" class="btn btn-primary" data-on-click="scratch.save" id="savebutton">Save</button>

                <label for="scratchVersions">Select Version to Display</label>
                <select id="scratchVersions" class="form-select" data-on-change="scratch.showVersion">
                    <option value="showVersion">Select Version to Display</option>
                    <c:forEach items="${page.versions}" var="version">
                        <option value="${carlos:forHtmlAttribute(version.id)}"><carlos:encode value="${version.label}"/></option>
                    </c:forEach>
                </select>
                <button type="button" id="loadMoreVersions" class="btn btn-outline-secondary btn-sm" style="margin-top: 6px;" data-on-click="scratch.loadMoreVersions"<c:if test="${not page.hasMoreVersions}"> hidden</c:if>>Load older versions</button>

                <div id="lastSavedTimestamp" style="color: #666; margin-top: 8px; min-height: 20px;"></div>
                <div id="byteCounter" style="color: #666; margin-top: 4px;"></div>
            </td>

            <td class="MainTableRightColumn" id="mainRight">
                <div id="saveError" role="alert" hidden>
                    <p id="saveErrorText"></p>
                    <button type="button" id="retryScratch" data-on-click="scratch.save">Retry save</button>
                    <button type="button" id="openCurrentScratch" data-on-click="scratch.openCurrent" hidden>Open current scratchpad</button>
                </div>
                <%-- data-max-request-bytes is SecRequestBodyNoFilesLimit in
                     debian/assets/modsecurity/main.conf: the largest encoded form post the
                     packaged firewall accepts. scripts/scratchpad-save.test.js keeps the two equal. --%>
                <form id="scratch" action="${carlos:forHtmlAttribute(scratchUrl)}" method="post"
                      data-start="scratch.editor"
                      data-save-url="${carlos:forHtmlAttribute(scratchUrl)}"
                      data-show-version-url="${carlos:forHtmlAttribute(showVersionUrl)}"
                      data-list-versions-url="${carlos:forHtmlAttribute(listVersionsUrl)}"
                      data-max-request-bytes="16777216"
                      data-max-bytes="${carlos:forHtmlAttribute(page.maxTextUtf8Bytes)}"
                      data-versions-offset="${carlos:forHtmlAttribute(page.versionsCount)}"
                      data-history-day="${carlos:forHtmlAttribute(page.historyDay)}"
                      data-versions-page-size="${carlos:forHtmlAttribute(page.versionsPageSize)}">
                    <input type="hidden" name="id" id="curr_id" value="${carlos:forHtmlAttribute(page.currentId)}"/>
                    <input type="hidden" name="windowId" id="windowId" value="${carlos:forHtmlAttribute(page.windowId)}"/>
                    <input type="hidden" name="dirty" value="false" id="dirty"/>
                    <label for="thetext"><fmt:message key="ScratchPad.title"/></label>
                    <textarea name="scratchpad" id="thetext" rows="50" cols="50"
                              data-on-input="scratch.dirty" data-on-paste="scratch.dirty"><carlos:encode value="${page.text}"/></textarea>
                </form>
            </td>
        </tr>
    </table>
</div>
</body>
</html>
