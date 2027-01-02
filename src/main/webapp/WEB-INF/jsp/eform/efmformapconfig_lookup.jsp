<%--
  Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

  This software is published under the GPL GNU General Public License.
  This program is free software; you can redistribute it and/or
  modify it under the terms of the GNU General Public License
  as published by the Free Software Foundation; version 3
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

  SPDX-License-Identifier: GPL-3.0-or-later
--%><%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %><%@ taglib uri="jakarta.tags.core" prefix="c" %><%@ taglib uri="carlos" prefix="carlos" %><input type="hidden" name="oscarAPCacheLookupType" value="${carlos:forHtmlAttribute(requestScope.lookupViewModel.lookupType)}"/>
<c:forEach var="entry" items="${requestScope.lookupViewModel.entries}"><input type="hidden" name="${carlos:forHtmlAttribute(entry.key)}" value="${carlos:forHtmlAttribute(entry.value)}"/>
</c:forEach><c:if test="${requestScope.lookupViewModel.isHasFailures()}"><input type="hidden" name="oscarAPCacheLookupFailures" value="${carlos:forHtmlAttribute(requestScope.lookupViewModel.unresolvedKeysCsv)}"/>
</c:if>
