<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.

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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Purpose: Writes the service codes that were ticked in the search window into the page that opened it, and closes the window.
  Expected request model data includes: codeSelection.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="en">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="${pageContext.request.contextPath}/js/global.js"></script>
    <title>Billing Summary</title>
    <script LANGUAGE="JavaScript">
        <!--
        function CodeAttach(File0, File1, File2) {
            <c:choose>
                <c:when test="${not empty codeSelection.nameFSafe}">
            // The assembler allows only legacy identifier paths or the exact
            // indexed service-code field syntax used by the billing forms.
            self.opener.${codeSelection.nameFSafe} = File0;
                </c:when>
                <c:otherwise>
            self.opener.document.serviceform.xml_other1.value = File0;
            self.opener.document.serviceform.xml_other2.value = File1;
            self.opener.document.serviceform.xml_other3.value = File2;
                </c:otherwise>
            </c:choose>
            self.close();
        }

        -->
    </script>

</head>
<body>
<c:choose>
    <c:when test="${empty codeSelection.first}">
<p>No input selected</p>
<input type="button" name="back" value="back"
       onClick="javascript:history.go(-1);return false;">
    </c:when>
    <c:otherwise>
<script LANGUAGE="JavaScript">
    <!--
    CodeAttach('<carlos:encode value="${codeSelection.first}" context="javaScriptBlock"/>', '<carlos:encode value="${codeSelection.second}" context="javaScriptBlock"/>', '<carlos:encode value="${codeSelection.third}" context="javaScriptBlock"/>');
    -->

</script>
    </c:otherwise>
</c:choose>

</body>
</html>
