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
    The checklist of the annual review for the printer, with what was ticked in the plan that was saved last.

    page  AnnualReviewViewModel assembled by AnnualReviewController
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Planner</title>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/decision/annualreview/annualreviewplanner.js" defer="defer"/>
    <style type="text/css">
        @media print {
            /* Force background colors and borders to print */
            * {
                -webkit-print-color-adjust: exact !important;
                print-color-adjust: exact !important;
                color-adjust: exact !important;
            }

            /* Hide print button when printing */
            input[type="button"] {
                display: none;
            }

            /* Ensure tables print correctly */
            table {
                page-break-inside: avoid;
            }

            /* Preserve all colors */
            body, td, th {
                color: black;
            }
        }

        @media screen {
            /* Ensure colors show on screen too */
            * {
                -webkit-print-color-adjust: exact;
                print-color-adjust: exact;
            }
        }
    </style>
</head>
<body style="margin: 0 1px;">
<div id="checked_fields" data-checked-fields="${carlos:forJsonAttribute(page.checkedFieldNames)}" hidden></div>
<table role="presentation" style="background-color: silver; width: 100%; border-collapse: collapse;">
    <tr>
        <td style="color: blue;"><carlos:encode value="${page.patientName}"/> <carlos:encode value="${page.patientSex}"/> <carlos:encode value="${page.patientAge}"/></td>
        <td style="text-align: right;">
            <input type="button" value="Print" data-on-click="print-page"/>
            <input type="button" value="  Exit  " data-on-click="close-window"/>
        </td>
    </tr>
</table>
<c:choose>
    <c:when test="${not empty page.checklistError}">
        <carlos:encode value="${page.checklistError}"/>
    </c:when>
    <c:otherwise>
        <table style="width: 100%; border: 0; border-collapse: collapse; background-color: #009966;">
            <tr>
                <th scope="col" style="width: 5%; color: yellow; text-align: left;">Done</th>
                <th scope="col" style="width: 5%; color: yellow; text-align: left;">N/A</th>
                <th scope="col" style="width: 90%; color: #FFFFFF; text-align: center; font-size: small;">Long Term Care Checklist Based on Presented Risk Factors</th>
            </tr>
        </table>
        <table role="presentation" style="width: 100%; border: 0; border-collapse: collapse; background-color: ivory;">
            <c:forEach items="${page.checklistSections}" var="section">
                <tr style="background-color: #CCFFCC;">
                    <td colspan="3" style="text-align: center;"><carlos:encode value="${section.heading}"/></td>
                </tr>
                <c:forEach items="${section.items}" var="item">
                    <tr>
                        <td style="width: 5%;">
                            <c:if test="${not empty item.doneFieldName}">
                                <input type="checkbox" name="${carlos:forHtmlAttribute(item.doneFieldName)}" value="checked" id="${carlos:forHtmlAttribute(item.doneFieldName)}"/>
                            </c:if>
                        </td>
                        <td style="width: 5%;">
                            <c:if test="${not empty item.naFieldName}">
                                <input type="checkbox" name="${carlos:forHtmlAttribute(item.naFieldName)}" value="checked" id="${carlos:forHtmlAttribute(item.naFieldName)}"/>
                            </c:if>
                        </td>
                        <td style="width: 90%;">
                            <c:forEach items="${item.segments}" var="seg"><c:choose><c:when test="${not empty seg.href}"><a href="${carlos:forHtmlAttribute(seg.href)}" data-on-click="open-window" data-window="editxml" data-window-size="500x400"><c:if test="${not empty seg.style}"><span style="${carlos:forHtmlAttribute(seg.style)}"></c:if><c:if test="${seg.bold}"><b></c:if><c:if test="${seg.italic}"><i></c:if><carlos:encode value="${seg.text}"/><c:if test="${seg.italic}"></i></c:if><c:if test="${seg.bold}"></b></c:if><c:if test="${not empty seg.style}"></span></c:if></a></c:when><c:otherwise><c:if test="${not empty seg.style}"><span style="${carlos:forHtmlAttribute(seg.style)}"></c:if><c:if test="${seg.bold}"><b></c:if><c:if test="${seg.italic}"><i></c:if><carlos:encode value="${seg.text}"/><c:if test="${seg.italic}"></i></c:if><c:if test="${seg.bold}"></b></c:if><c:if test="${not empty seg.style}"></span></c:if></c:otherwise></c:choose></c:forEach>
                        </td>
                    </tr>
                </c:forEach>
            </c:forEach>
        </table>
    </c:otherwise>
</c:choose>
</body>
</html>
