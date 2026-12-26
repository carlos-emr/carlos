<%--
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
--%>
<%@ tag pageEncoding="UTF-8" body-content="empty" trimDirectiveWhitespaces="true" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ attribute name="formClass" type="java.lang.String" required="true" %>
<%@ attribute name="patient" type="java.lang.Integer" required="true" %>
<%@ attribute name="provider" type="java.lang.Integer" required="true" %>
<%@ attribute name="revision" type="java.lang.Integer" required="true" %>
<%@ attribute name="lengthConfig" type="java.lang.String" required="true" %>
<%@ attribute name="headConfig" type="java.lang.String" required="true" %>
<%-- The legacy chart configurations already contain repeated parameters. Encode the
     completed URL as an HTML attribute, keeping data separate from the click handler. --%>
<fmt:setBundle basename="oscarResources" var="labels"/>
<c:set var="base" value="${pageContext.request.contextPath}/form/formname?submit=graph&form_class=${formClass}"/>
<c:set var="identity" value="demographic_no=${patient}&formId=${revision}&provNo=${provider}"/>
<c:set var="lengthUrl" value="${base}&__title=Baby+Growth+Graph1&__cfgfile=${lengthConfig}&${identity}"/>
<c:set var="headUrl" value="${base}&__title=Baby+Head+Circumference&__cfgfile=${headConfig}&${identity}"/>
<c:if test="${revision le 0}"><span data-graph-placeholder aria-hidden="true">&#160;</span></c:if>
<span data-saved-graph ${revision le 0 ? 'hidden' : ''}>
    <a name="length" href="#" data-graph-name="growth1${patient}" data-graph-url="${carlos:forHtmlAttribute(lengthUrl)}"
       onclick="onGraph(this.dataset.graphUrl, this.dataset.graphName);return false;"><fmt:message
            key="encounter.formRourke1.btnGraphLenghtWeight" bundle="${labels}"/></a><br>
    <a name="headCirc" href="#" data-graph-name="growth2${patient}" data-graph-url="${carlos:forHtmlAttribute(headUrl)}"
       onclick="onGraph(this.dataset.graphUrl, this.dataset.graphName);return false;"><fmt:message
            key="encounter.formRourke1.btnGraphHead" bundle="${labels}"/></a>
</span>
