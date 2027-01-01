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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:encode value="${page.result}" context="html"/>-<c:choose><c:when test="${page.hasMsgLines}"><c:forEach items="${page.msgLines}" var="line"><c:choose><c:when test="${line.eligibilityFailure}"><span style="color:red; font-weight:bold;"><carlos:encode value="${line.text}" context="html"/></span></c:when><c:otherwise><carlos:encode value="${line.text}" context="html"/></c:otherwise></c:choose><br></c:forEach></c:when><c:otherwise><carlos:encode value="${page.msgs}" context="html"/></c:otherwise></c:choose><carlos:encode value="${page.error}" context="html"/>
