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
    DrugPrice.jsp — Drug Price Lookup AJAX Endpoint

    Purpose:
    Returns an HTML snippet containing the estimated prescription cost for a given DIN
    and quantity. Intended to be called via AJAX from the prescription writing interface.

    Parameters (request):
    - din      : Drug Identification Number used to look up the unit price
    - qty      : Optional positive decimal dispense quantity

    Response:
    Renders a Canadian-dollar total for a known dispense quantity or a per-unit estimate.
    An unpriced DIN produces an empty fragment.

    @since 2026-03-22
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:if test="${page.available}">
    <carlos:stylesheet href="/css/rx/drugPrice.css"/>
    <span class="rx-drug-price">
        <c:choose>
            <c:when test="${page.perUnit}">
                <fmt:message key="WriteScript.msgDrugPricePerUnit" var="pricePerUnit">
                    <fmt:param value="${page.amount}"/>
                </fmt:message>
                <carlos:encode value="${pricePerUnit}" context="html"/>
            </c:when>
            <c:otherwise>
                <carlos:encode value="${page.combined}" context="html"/>
            </c:otherwise>
        </c:choose>
    </span>
</c:if>
