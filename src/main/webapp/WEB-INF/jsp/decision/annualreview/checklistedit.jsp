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
<%--
    Editor of the clinic's annual review checklist XML. SaveAnnualReviewChecklist stores it.

    page  AnnualReviewEditorViewModel prepared by AnnualReviewController
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>CHECK LIST</title>
    <carlos:stylesheet href="/decision/antenatal/antenatalrecord.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/decision/plannerActions.js" defer="defer"/>
</head>
<body style="background-color: #c4e9f6; margin: 0 1px;">
<form name="checklistedit" data-start="decision.focus-window" action="${pageContext.request.contextPath}/decision/annualreview/SaveAnnualReviewChecklist" method="POST">
    <c:choose>
        <c:when test="${page.unavailable}">
            <p role="alert"><carlos:encode value="${page.error}"/></p>
        </c:when>
        <c:otherwise>
            <c:if test="${not empty page.error}">
                <p role="alert"><carlos:encode value="${page.error}"/></p>
            </c:if>
            <input type="hidden" name="revision" value="${carlos:forHtmlAttribute(page.revision)}"/>
            <table role="presentation" style="border: 0; border-collapse: collapse; width: 100%;">
                <tr style="background-color: #486ebd;">
                    <td style="text-align: center; color: white; font-family: Arial, Helvetica, sans-serif; font-weight: bold;">
                        <label for="annualReviewXml">Annual Review Checklist</label>
                    </td>
                    <td style="width: 25%; white-space: nowrap; text-align: right;">
                        <input type="submit" name="submit" value=" Save "/>
                        <input type="button" name="Button" value=" Cancel " data-on-click="decision.confirm-exit" data-confirm-text="Are you sure to exit WITHOUT saving the form?"/>&nbsp;
                    </td>
                </tr>
                <tr>
                    <td colspan="2">
                        <textarea id="annualReviewXml" name="checklist" cols="100" rows="32" style="width: 100%; box-sizing: border-box;"><carlos:encode value="${page.xml}"/></textarea>
                    </td>
                </tr>
                <tr>
                    <td colspan="2">Use XML entities for special characters in text (&amp;amp;, &amp;lt; and &amp;gt;).</td>
                </tr>
            </table>
            <input type="submit" name="submit" value=" Save "/>
            <input type="button" name="Button" value=" Exit " data-on-click="decision.confirm-exit" data-confirm-text="Are you sure to exit WITHOUT saving the form?"/>
        </c:otherwise>
    </c:choose>
</form>
</body>
</html>
