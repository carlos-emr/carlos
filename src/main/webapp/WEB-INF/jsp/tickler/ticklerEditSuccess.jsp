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

 Now maintained by the CARLOS EMR Project (2026+).
 https://github.com/carlos-emr/carlos
 CARLOS has no affiliation with OSCAR or McMaster University.
--%>
<%--
 ticklerEditSuccess.jsp - Minimal sentinel response for tickler edit success.

 Purpose:
   Rendered inside a hidden iframe by ticklerEdit.jsp after a successful EditTickler
   action. Provides a DOM sentinel element (#tickler-edit-ok) that the iframe load
   handler uses to confirm the save was successful, instead of relying on URL inspection.

   All refresh/close logic is handled by js/tickler/ticklerEdit.js;
   this page intentionally contains no JavaScript.

 @since CARLOS EMR 2026
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title></title>
</head>
<body>
<span id="tickler-edit-ok" hidden></span>
</body>
</html>
