<%--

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


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
    Diagnosis code description editor rendered by ReportPageController#editCodeDescription,
    which enforces _admin write access and populates the EditCodeDescViewModel.
    @since 2027-01-01
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>Dx Register Report</title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    </head>
    <body>
    <form action="${pageContext.request.contextPath}/report/DxresearchReportEditDescription" method="post">
        <input type="hidden" name="editingCodeType" value="${carlos:forHtmlAttribute(page.codeType)}"/>
        <input type="hidden" name="editingCodeCode" value="${carlos:forHtmlAttribute(page.code)}"/>
        <table class="table">
            <tr>
                <th>Code type</th>
                <th>Code</th>
                <th>Description</th>
                <th>Action</th>
            </tr>
            <tr>
                <td><carlos:encode value="${page.codeType}"/></td>
                <td><carlos:encode value="${page.code}"/></td>
                <td><input name="editingCodeDesc" value="${carlos:forHtmlAttribute(page.description)}" class="col-md-4 fs-6"></td>
                <td><input type="submit" name="submit" class="btn btn-primary fs-6" value="Modify"></td>
            </tr>
        </table>
    </form>
    </body>
</html>
