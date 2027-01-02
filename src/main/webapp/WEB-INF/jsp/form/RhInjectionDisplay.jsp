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
<carlos:script src="/js/carlosPage.js" defer="defer"/>
<carlos:script src="/js/form/carlosRhForm.js" defer="defer"/>
<c:if test="${page.unreadable}">
<div class="prevention-unreadable" role="alert"
     style="color:#842029; background:#f8d7da; border:1px solid #f5c2c7; padding:6px 10px; margin:4px;"><fmt:message key="prevention.unreadable.injections"/></div>
</c:if>
<c:forEach items="${page.injections}" var="injection">
<fieldset>
    <legend><fmt:message key="form.rhInjectionDisplay.legendTitle"/> <carlos:encode value="${injection.displayIndex}"/> &nbsp;
        &nbsp; &nbsp; <fmt:message key="form.rhInjectionDisplay.date"/> <carlos:encode value="${injection.preventionDate}"/> &nbsp; &nbsp;
        &nbsp;
        <fmt:message key="form.rhInjectionDisplay.weeks"/> <carlos:encode value="${injection.weeks}"/>
    </legend>
    <c:choose>
        <c:when test="${injection.statusCode eq '0'}">
            <fmt:message key="form.rhInjectionDisplay.given"/>
            <fmt:message key="form.rhInjectionDisplay.by"/> <carlos:encode value="${injection.providerName}"/>
        </c:when>
        <c:when test="${injection.statusCode eq '1'}">
            <fmt:message key="form.rhInjectionDisplay.refused"/>
        </c:when>
        <c:when test="${injection.statusCode eq '2'}">
            <fmt:message key="oscarprevention.addpreventiondata.ineligible"/>
        </c:when>
        <c:when test="${injection.statusCode eq '3'}">
            <fmt:message key="oscarprevention.addpreventiondata.completedexternally"/>
        </c:when>
        <c:otherwise>
            <fmt:message key="prevention.statusUnknown"/>
        </c:otherwise>
    </c:choose>
    <c:if test="${injection.statusCode eq '0' or injection.statusCode eq '3'}">
        <fmt:message key="form.rhInjectionDisplay.location"/> <carlos:encode value="${injection.location}"/>
        <fmt:message key="form.rhInjectionDisplay.lotNumber"/> <carlos:encode value="${injection.lot}"/>
        <fmt:message key="form.rhInjectionDisplay.productNumber"/> <carlos:encode value="${injection.product}"/>
        <fmt:message key="form.rhInjectionDisplay.dosage"/> <carlos:encode value="${injection.dosage}"/>
    </c:if>
    <button type="button" class="rh-injection-delete" data-on-click="rh.delete-injection" data-prevention-id="${carlos:forHtmlAttribute(injection.preventionId)}"><fmt:message key="form.rhInjectionDisplay.delete"/></button><br/>
    <fmt:message key="form.rhInjectionDisplay.reason"/> <carlos:encode value="${injection.reason}"/>
</fieldset>
</c:forEach>
