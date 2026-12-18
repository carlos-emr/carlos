<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos

    SPDX-License-Identifier: GPL-2.0-or-later
--%><%@ page trimDirectiveWhitespaces="true" contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %><%@ taglib uri="jakarta.tags.core" prefix="c" %><%@ taglib uri="carlos" prefix="carlos" %><input type="hidden" name="oscarAPCacheLookupType" value="<carlos:encode value="${apCacheLookupModel.lookupType}" context="htmlAttribute"/>"/><c:forEach var="entry" items="${apCacheLookupModel.entries}"><input type="hidden" name="<carlos:encode value="${entry.key}" context="htmlAttribute"/>" value="<carlos:encode value="${entry.value}" context="htmlAttribute"/>"/></c:forEach><c:if test="${apCacheLookupModel.hasUnresolvedKeys}"><input type="hidden" name="oscarAPCacheLookupFailures" value="<carlos:encode value="${apCacheLookupModel.unresolvedKeysCsv}" context="htmlAttribute"/>"/></c:if>
