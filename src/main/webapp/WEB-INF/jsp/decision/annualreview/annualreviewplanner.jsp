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
    The annual review of a patient: the risks on the left, and beside them the checklist that follows from the risks,
    the age and the sex. The plan that was saved last for this form is ticked.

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
    <title>ANNUAL HEALTH REVIEW PLANNER</title>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/decision/plannerActions.js" defer="defer"/>
    <carlos:script src="/decision/annualreview/annualreviewplanner.js" defer="defer"/>
</head>
<body style="margin: 0 1px;">
<form name="planner" method="post" action="${pageContext.request.contextPath}/decision/annualreview/annualreviewplannerSave">
    <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
    <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
    <div id="checked_fields" data-checked-fields="${carlos:forJsonAttribute(page.checkedFieldNames)}" hidden></div>
    <table role="presentation" style="background-color: silver; width: 100%;">
        <tr>
            <td style="text-align: left;">
                <input type="submit" value=" Save "/>
                <input type="submit" value="Save and Exit" formaction="${pageContext.request.contextPath}/decision/annualreview/annualreviewplannerSaveAndExit"/>
                <input type="button" value="  Exit  " data-on-click="decision.confirm-exit" data-confirm-text="Are you sure you wish to exit without saving your changes?"/>
                <input type="button" value="Print" data-on-click="decision.open-popup" data-popup-url="${pageContext.request.contextPath}/decision/annualreview/annualreviewplannerprint?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}" data-window="editxml" data-window-size="800x700"/>
            </td>
            <td style="text-align: right;">
                <a href="${pageContext.request.contextPath}/decision/annualreview/riskedit" data-on-click="open-window" data-window="editxml" data-window-size="930x600">Edit Risk</a> |
                <a href="${pageContext.request.contextPath}/decision/annualreview/checklistedit" data-on-click="open-window" data-window="editxml" data-window-size="930x600">Edit CheckList</a>
            </td>
        </tr>
    </table>
    <table role="presentation" style="background-color: silver; width: 100%;">
        <tr>
            <td style="width: 20%; vertical-align: top;">
                <c:choose>
                    <c:when test="${not empty page.risksError}">
                        <carlos:encode value="${page.risksError}"/>
                    </c:when>
                    <c:otherwise>
                        <table role="presentation" style="width: 100%; border: 0; border-collapse: collapse; background-color: ivory;">
                            <c:forEach items="${page.riskRows}" var="row">
                                <c:choose>
                                    <c:when test="${row.kind eq 'SECTION_TITLE'}">
                                        <tr>
                                            <td colspan="2" style="background-color: #009966; color: #FFFFFF; text-align: center; font-size: x-small; padding: 2px;">
                                                <carlos:encode value="${row.label}"/>
                                            </td>
                                        </tr>
                                    </c:when>
                                    <c:when test="${row.kind eq 'SUBSECTION_TITLE'}">
                                        <tr>
                                            <td colspan="2" style="background-color: #CCFFCC; text-align: center; font-size: x-small; padding: 2px;">
                                                <carlos:encode value="${row.label}"/>
                                            </td>
                                        </tr>
                                    </c:when>
                                    <c:when test="${row.kind eq 'HEADING'}">
                                        <tr>
                                            <td colspan="2" style="text-align: center; font-size: xx-small; font-weight: bold; padding: 2px;">
                                                <carlos:encode value="${row.label}"/>
                                            </td>
                                        </tr>
                                    </c:when>
                                    <c:when test="${row.kind eq 'RISK'}">
                                        <tr>
                                            <td style="font-size: xx-small;">
                                                <c:choose>
                                                    <c:when test="${not empty row.href}">
                                                        <a href="${carlos:forHtmlAttribute(row.href)}" data-on-click="open-window" data-window="editxml" data-window-size="500x400"><carlos:encode value="${row.label}"/></a>
                                                    </c:when>
                                                    <c:otherwise>
                                                        <carlos:encode value="${row.label}"/>
                                                    </c:otherwise>
                                                </c:choose>
                                            </td>
                                            <td>
                                                <input type="checkbox" name="${carlos:forHtmlAttribute(row.fieldName)}" value="checked" id="${carlos:forHtmlAttribute(row.fieldName)}"/>
                                            </td>
                                        </tr>
                                    </c:when>
                                    <c:when test="${row.kind eq 'ENTRY'}">
                                        <tr>
                                            <td style="font-size: xx-small;">
                                                <c:choose>
                                                    <c:when test="${not empty row.href}">
                                                        <a href="${carlos:forHtmlAttribute(row.href)}" data-on-click="open-window" data-window="editxml" data-window-size="500x400"><carlos:encode value="${row.label}"/></a>
                                                    </c:when>
                                                    <c:otherwise>
                                                        <carlos:encode value="${row.label}"/>
                                                    </c:otherwise>
                                                </c:choose>
                                            </td>
                                            <td>
                                                <input type="text" size="6" name="${carlos:forHtmlAttribute(row.fieldName)}" id="${carlos:forHtmlAttribute(row.fieldName)}" value="${carlos:forHtmlAttribute(row.value)}"/>
                                            </td>
                                        </tr>
                                    </c:when>
                                </c:choose>
                            </c:forEach>
                        </table>
                    </c:otherwise>
                </c:choose>
            </td>
            <td style="vertical-align: top;">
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
            </td>
        </tr>
    </table>
    <table role="presentation" style="background-color: silver; width: 100%;">
        <tr>
            <td style="text-align: left;">
                <input type="submit" value=" Save "/>
                <input type="submit" value="Save and Exit" formaction="${pageContext.request.contextPath}/decision/annualreview/annualreviewplannerSaveAndExit"/>
                <input type="button" value="  Exit  " data-on-click="decision.confirm-exit" data-confirm-text="Are you sure you wish to exit without saving your changes?"/>
                <input type="button" value="Print" data-on-click="decision.open-popup" data-popup-url="${pageContext.request.contextPath}/decision/annualreview/annualreviewplannerprint?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}" data-window="editxml" data-window-size="800x700"/>
            </td>
            <td style="text-align: right;">
                <a href="${pageContext.request.contextPath}/decision/annualreview/riskedit" data-on-click="open-window" data-window="editxml" data-window-size="930x600">Edit Risks</a> |
                <a href="${pageContext.request.contextPath}/decision/annualreview/checklistedit" data-on-click="open-window" data-window="editxml" data-window-size="930x600">Edit CheckList</a>
            </td>
        </tr>
    </table>
</form>
</body>
</html>
