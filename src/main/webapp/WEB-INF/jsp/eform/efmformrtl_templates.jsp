<%--

    Copyright (c) 2024-2026. CARLOS EMR Project. All Rights Reserved.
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

    Maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
    efmformrtl_templates - RTL Template Dropdown Options

    AJAX endpoint that returns <option> HTML elements for the Rich Text Letter
    template dropdown selector. Access is enforced by EFormListController (_eform r)
    and options are assembled by EFormListViewModelAssembler.

    @since 2026-03-22
--%>
<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<option value="">&mdash; template &mdash;</option>
<option value="blank.rtl">blank</option>
<c:forEach items="${page.templates}" var="template">
<option value="${carlos:forHtmlAttribute(template.fileName)}"><carlos:encode value="${template.displayName}"/></option>
</c:forEach>
