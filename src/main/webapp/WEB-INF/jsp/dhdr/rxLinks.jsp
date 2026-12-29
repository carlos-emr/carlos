<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GNU Affero General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU Affero General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program; if not, see <https://www.gnu.org/licenses/>.

    SPDX-License-Identifier: AGPL-3.0-or-later

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos


    Ontario DHDR: the links fragment on the prescribing screen (issue #3983)

    Purpose:
    What ViewDhdrRxLinksController forwards to for GET dhdr/rxLinks. rx/SearchDrug3.jsp holds an
    empty Ontario-only placeholder beside "Timeline Drug Profile"; dhdr-rx-links.js fetches this
    fragment and copies its links into the placeholder. See
    docs/plans/dhdr-integration-3983-plan.md, section 11.2 (DHDR12.01, DHDR12.02).

    Model (request attribute "model", a DhdrRxLinksViewModel):
    - showHistory, historyLabel, historyTitle, historyPath: the DHDR link, shown whenever DHDR
      is switched on; the script opens it in a window, as the drug profile opens.
    - coverageLinks: the ODB Formulary and Exceptional Access Program links, each already
      checked to be an https address; they open in a new window without a referrer.
    An empty model renders an empty span, and the placeholder stays hidden.

    Security:
    - The controller has already checked _rx read for the patient the request names.
    - Every value goes through the CARLOS null-safe encoders. The script copies only anchors
      marked data-dhdr-link, and only their address, text and title, so no markup or handler
      in this fragment ever reaches the prescribing screen.

    @since 2026-12-08
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<c:set var="dhdrContextPath" value="${pageContext.request.contextPath}"/>
<span class="dhdr-rx-links">
<c:if test="${model.showHistory}">
    <a data-dhdr-link="history"
       href="${carlos:forHtmlAttribute(dhdrContextPath)}${carlos:forHtmlAttribute(model.historyPath)}"
       title="${carlos:forHtmlAttribute(model.historyTitle)}"><carlos:encode value="${model.historyLabel}"/></a>
</c:if>
<c:forEach var="link" items="${model.coverageLinks}">
    <a data-dhdr-link="coverage" data-dhdr-kind="${carlos:forHtmlAttribute(link.kind)}"
       href="${carlos:forHtmlAttribute(link.url)}" target="_blank" rel="noopener noreferrer"
       title="${carlos:forHtmlAttribute(link.title)}"><carlos:encode value="${link.label}"/></a>
</c:forEach>
</span>
