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
<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <title><fmt:message key="provider.providersavedemographicaccessory.title"/></title>
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/global.js"></script>
</head>
<body>
<center>
    <table border="0" cellspacing="0" cellpadding="0" width="90%">
        <tr bgcolor="#486ebd">
            <th align="CENTER"><font face="Helvetica" color="#FFFFFF">
                <fmt:message key="provider.providersavedemographicaccessory.title"/></font></th>
        </tr>
    </table>
    <h1><fmt:message key="provider.providersavedemographicaccessory.success"/></h1>
    <script>
        if (self.opener && !self.opener.closed && self.opener.document.encounter) {
            const encounter = self.opener.document.encounter;
            encounter.xml_Problem_List.value = "${carlos:forJavaScriptBlock(demographicAccessoryForm.xml_Problem_List[0])}";
            encounter.xml_Medication.value = "${carlos:forJavaScriptBlock(demographicAccessoryForm.xml_Medication[0])}";
            encounter.xml_Alert.value = "${carlos:forJavaScriptBlock(demographicAccessoryForm.xml_Alert[0])}";
            encounter.xml_Family_Social_History.value = "${carlos:forJavaScriptBlock(demographicAccessoryForm.xml_Family_Social_History[0])}";
        }
        self.close();
    </script>
    <hr width="90%"/>
    <button type="button" onclick="self.close()">
        <fmt:message key="provider.providersavedemographicaccessory.closeWindow"/>
    </button>
</center>
</body>
</html>
