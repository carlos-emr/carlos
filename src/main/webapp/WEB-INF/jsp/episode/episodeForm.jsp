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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%--
    Episode create/edit form for an authorized patient's care history.
    Model attribute: page (EpisodeFormViewModel).
    EpisodeController enforces _demographic and _eChart access before rendering.
    @since 2026-09-17
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Episode Form</title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css"/>
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
    <carlos:stylesheet href="/css/episode/episodeForm.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
    <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/episode/episodeForm.js" defer="defer"/>
</head>
<body class="BodyStyle">
<table class="MainTable"
       data-start="episode.form"
       data-code-search-url="${pageContext.request.contextPath}/CodeSearch"
       data-saved-coding-system="${carlos:forHtmlAttribute(page.codingSystem)}">
    <tr class="MainTableTopRow">
        <td class="MainTableTopRowLeftColumn"><h4>Admin</h4></td>
        <td class="MainTableTopRowRightColumn">
            <table class="TopStatusBar w-100">
                <tr>
                    <td><h4>Episode Editor</h4></td>
                </tr>
            </table>
        </td>
    </tr>
    <tr>
        <td class="MainTableLeftColumn">
            &nbsp;
        </td>
        <td class="MainTableRightColumn">
            <form action="${pageContext.request.contextPath}/EpisodeSave" method="post"
                  data-on-submit="episode-form.validate">
                <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
                <input type="hidden" name="id" value="${carlos:forHtmlAttribute(page.episodeId)}"/>

                <table>
                    <tr>
                        <td>Coding System:</td>
                        <td>
                            <select id="search_coding_system" name="search_coding_system">
                                <c:forEach items="${page.codingSystems}" var="system">
                                    <option value="${carlos:forHtmlAttribute(system)}" ${system eq page.codingSystem ? 'selected="selected"' : ''}>
                                        <carlos:encode value="${system}"/>
                                    </option>
                                </c:forEach>
                            </select>
                        </td>
                    </tr>
                    <tr>
                        <td>Description:</td>
                        <td>
                            <input id="description" name="description" type="text"
                                   value="${carlos:forHtmlAttribute(page.description)}"
                                   data-on-keypress="episode-form.clear-code"/>
                        </td>
                    </tr>
                    <tr>
                        <td>Start Date:</td>
                        <td><input id="startDate" name="startDate" type="text" value="${carlos:forHtmlAttribute(page.startDate)}"/></td>
                    </tr>
                    <tr>
                        <td>End Date:</td>
                        <td><input id="endDate" name="endDate" type="text" value="${carlos:forHtmlAttribute(page.endDate)}"/></td>
                    </tr>
                    <tr>
                        <td>Code:</td>
                        <td>
                            <input type="hidden" name="codingSystem" value="${carlos:forHtmlAttribute(page.codingSystem)}"/>
                            <input id="code" name="code" type="text" readonly="readonly" value="${carlos:forHtmlAttribute(page.code)}"/>
                        </td>
                    </tr>
                    <tr>
                        <td>Status:</td>
                        <td>
                            <select id="status" name="status">
                                <option value="Current" ${page.status eq 'Current' ? 'selected="selected"' : ''}>Current</option>
                                <option value="Complete" ${page.status eq 'Complete' ? 'selected="selected"' : ''}>Completed</option>
                                <option value="Deleted" ${page.status eq 'Deleted' ? 'selected="selected"' : ''}>Deleted</option>
                            </select>
                        </td>
                    </tr>
                </table>
                <input type="submit" name="submit" value="Submit" class="btn btn-primary"/>
            </form>
        </td>
    </tr>
    <tr>
        <td class="MainTableBottomRowLeftColumn">&nbsp;</td>
        <td class="MainTableBottomRowRightColumn">&nbsp;</td>
    </tr>
</table>
</body>
</html>
