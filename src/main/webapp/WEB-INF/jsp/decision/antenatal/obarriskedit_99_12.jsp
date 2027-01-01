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
    Editor of the clinic's list of antenatal risks. The list is drawn on every antenatal planner, so it
    belongs to the clinic and not to one patient. SaveAntenatalRiskConfig stores it.

    Request attributes:
      xml             the list in use, or the text that was refused
      refusal         why the text was not stored
      readOnlyReason  why this server cannot store a list; there is no Save button then
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>ANTENATAL CHECK LIST</title>
    <carlos:stylesheet href="/decision/antenatal/antenatalrecord.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/decision/plannerActions.js" defer="defer"/>
</head>
<body style="background-color: #c4e9f6; margin: 0 1px;">
<form name="checklistedit" data-start="decision.focus-window" action="${pageContext.request.contextPath}/decision/antenatal/SaveAntenatalRiskConfig" method="POST">
    <table role="presentation" style="border: 0; border-collapse: collapse; width: 100%;">
        <tr style="background-color: #486ebd;">
            <td style="text-align: center; font-family: Arial, Helvetica, sans-serif; color: #FFFFFF; font-weight: bold;">
                <label for="antenatalRiskXml">Antenatal Add-On Risk List</label>
            </td>
            <td style="width: 25%; white-space: nowrap; text-align: right;">
                <a href="${pageContext.request.contextPath}/decision/antenatal/ar1risk_99_12.htm" data-on-click="open-window" data-window="editxml" data-window-size="900x450" style="color: #FFFF66;">View Risk Number</a>
                <c:if test="${empty readOnlyReason}">
                    <input type="submit" value=" Save "/>
                </c:if>
                <input type="button" name="Button" value=" ${empty refusal ? 'Cancel' : 'Exit'} " data-on-click="decision.confirm-exit" data-confirm-text="Are you sure to exit WITHOUT saving the form?"/>&nbsp;
            </td>
        </tr>
        <c:choose>
            <c:when test="${not empty refusal or not empty readOnlyReason}">
                <tr>
                    <td colspan="2" style="padding: 0.5em;">
                        <div role="alert" style="color: #a00; font-weight: bold;">
                            <carlos:encode value="${not empty refusal ? refusal : readOnlyReason}"/>
                        </div>
                    </td>
                </tr>
            </c:when>
            <c:when test="${param.saved eq 'true'}">
                <tr>
                    <td colspan="2" style="padding: 0.5em;">
                        <output style="color: #063; font-weight: bold;">
                            The antenatal risk list was saved.
                        </output>
                    </td>
                </tr>
            </c:when>
        </c:choose>
        <tr>
            <td colspan="2" style="text-align: center; font-family: 'Times New Roman', Times, serif;">
                <textarea id="antenatalRiskXml" name="checklist" cols="100" rows="38" style="width: 100%; box-sizing: border-box;" ${empty readOnlyReason ? '' : 'readonly'}><carlos:encode value="${xml}"/></textarea>
            </td>
        </tr>
        <tr>
            <td colspan="2"><b>*</b> Enter a complete risk-list XML document. In text content, write the symbols &amp;, &lt;, and &gt; as &amp;amp;, &amp;lt;, and &amp;gt;.</td>
        </tr>
    </table>
    <c:if test="${empty readOnlyReason}">
        <input type="submit" value=" Save "/>
    </c:if>
    <input type="button" name="Button" value=" Exit " data-on-click="decision.confirm-exit" data-confirm-text="Are you sure to exit WITHOUT saving the form?"/>
</form>
</body>
</html>
