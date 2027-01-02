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
    The planner of care during a pregnancy: the risks on the left, and beside them the checklist with a date for each
    week, counted from the expected day of birth in the antenatal record. The plan that was saved last is ticked.

    page  AntenatalPlannerViewModel assembled by AntenatalPlannerController
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Antenatal Planner</title>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/decision/plannerActions.js" defer="defer"/>
    <carlos:script src="/js/decision/antenatalplanner.js" defer="defer"/>
</head>
<body style="margin: 0 1px;">
<form name="planner" method="post" action="${pageContext.request.contextPath}/decision/antenatal/antenatalplannerSave">
    <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
    <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
    <div id="checked_fields" data-checked-fields="${carlos:forHtmlAttribute(page.checkedFieldsJson)}" hidden></div>
    <table role="presentation" style="background-color: silver; width: 100%;">
        <tr>
            <td style="text-align: left;">
                <input type="submit" value=" Save "/>
                <input type="submit" value="Save and Exit" formaction="${pageContext.request.contextPath}/decision/antenatal/antenatalplannerSaveAndExit"/>
                <input type="button" value="  Exit  " data-on-click="decision.confirm-exit" data-confirm-text="Are you sure you wish to exit without saving your changes?"/>
                <input type="button" value="Print" data-on-click="decision.open-popup" data-popup-url="${pageContext.request.contextPath}/decision/antenatal/antenatalplannerprint?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}" data-window="editxml" data-window-size="800x700"/>
            </td>
            <td style="text-align: right;">
                <a href="${pageContext.request.contextPath}/decision/antenatal/obarriskedit_99_12" data-on-click="open-window" data-window="editxml" data-window-size="930x600">Edit OB Risks</a> |
                <a href="${pageContext.request.contextPath}/decision/antenatal/obarchecklistedit_99_12" data-on-click="open-window" data-window="editxml" data-window-size="930x600">Edit CheckList</a>
            </td>
        </tr>
    </table>
    <table role="presentation" style="background-color: silver; width: 100%;">
        <tr>
            <td style="width: 10%; vertical-align: top;">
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
                                            <td colspan="2" style="background-color: #009966; color: #FFFFFF; text-align: center; font-size: x-small;">
                                                <carlos:encode value="${row.label}"/>
                                            </td>
                                        </tr>
                                    </c:when>
                                    <c:when test="${row.kind eq 'SUBSECTION_TITLE'}">
                                        <tr>
                                            <td colspan="2" style="background-color: #CCFFCC; text-align: center; font-size: x-small;">
                                                <carlos:encode value="${row.label}"/>
                                            </td>
                                        </tr>
                                    </c:when>
                                    <c:when test="${row.kind eq 'HEADING'}">
                                        <tr>
                                            <td colspan="2" style="text-align: center; font-size: xx-small; font-weight: bold;">
                                                <carlos:encode value="${row.label}"/>
                                            </td>
                                        </tr>
                                    </c:when>
                                    <c:when test="${row.kind eq 'RISK'}">
                                        <tr style="background-color: ivory;">
                                            <td style="width: 10%; font-size: xx-small;">
                                                <input type="checkbox" name="${carlos:forHtmlAttribute(row.fieldName)}" value="checked" id="${carlos:forHtmlAttribute(row.fieldName)}"/>
                                            </td>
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
                                        </tr>
                                    </c:when>
                                    <c:when test="${row.kind eq 'ENTRY'}">
                                        <tr style="background-color: ivory;">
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
                                                <input type="text" size="6" name="${carlos:forHtmlAttribute(row.fieldName)}" id="${carlos:forHtmlAttribute(row.fieldName)}"/>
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
                    <c:when test="${not page.hasEdb}">
                        ************No EDB, no check list!**************
                    </c:when>
                    <c:when test="${not empty page.checklistError}">
                        <carlos:encode value="${page.checklistError}"/>
                    </c:when>
                    <c:otherwise>
                        <table style="width: 100%; border: 0; border-collapse: collapse; background-color: #009966;">
                            <tr>
                                <th scope="col" style="width: 5%; background-color: ivory; color: black; text-align: center;">Done</th>
                                <th scope="col" style="width: 5%; background-color: ivory; color: black; text-align: center;">N/A</th>
                                <th scope="col" style="color: white; text-align: center;">Antenatal Checklist</th>
                            </tr>
                        </table>
                        <table role="presentation" style="width: 100%; border: 0; border-collapse: collapse; background-color: ivory;">
                            <c:forEach items="${page.checklistWeeks}" var="week">
                                <c:if test="${not empty week.heading}">
                                    <tr style="background-color: #CCFFCC;">
                                        <td style="width: 5%;"></td>
                                        <td style="width: 5%;"></td>
                                        <td><carlos:encode value="${week.heading}"/></td>
                                    </tr>
                                </c:if>
                                <c:forEach items="${week.items}" var="item">
                                    <tr>
                                        <c:choose>
                                            <c:when test="${item.hasCheckboxes}">
                                                <td style="width: 5%; text-align: center;">
                                                    <input type="checkbox" name="${carlos:forHtmlAttribute(item.doneFieldName)}" value="checked" id="${carlos:forHtmlAttribute(item.doneFieldName)}"/>
                                                </td>
                                                <td style="width: 5%; text-align: center;">
                                                    <input type="checkbox" name="${carlos:forHtmlAttribute(item.naFieldName)}" value="checked" id="${carlos:forHtmlAttribute(item.naFieldName)}"/>
                                                </td>
                                            </c:when>
                                            <c:otherwise>
                                                <td style="width: 5%;"></td>
                                                <td style="width: 5%;"></td>
                                            </c:otherwise>
                                        </c:choose>
                                        <td>
                                            <c:if test="${item.riskHighlighted}"><b></c:if><c:forEach items="${item.segments}" var="seg"><c:choose><c:when test="${not empty seg.href}"><a href="${carlos:forHtmlAttribute(seg.href)}" data-on-click="open-window" data-window="editxml" data-window-size="500x400"><c:if test="${not empty seg.style}"><span style="${carlos:forHtmlAttribute(seg.style)}"></c:if><c:if test="${seg.bold}"><b></c:if><c:if test="${seg.italic}"><i></c:if><carlos:encode value="${seg.text}"/><c:if test="${seg.italic}"></i></c:if><c:if test="${seg.bold}"></b></c:if><c:if test="${not empty seg.style}"></span></c:if></a></c:when><c:otherwise><c:if test="${not empty seg.style}"><span style="${carlos:forHtmlAttribute(seg.style)}"></c:if><c:if test="${seg.bold}"><b></c:if><c:if test="${seg.italic}"><i></c:if><carlos:encode value="${seg.text}"/><c:if test="${seg.italic}"></i></c:if><c:if test="${seg.bold}"></b></c:if><c:if test="${not empty seg.style}"></span></c:if></c:otherwise></c:choose></c:forEach><c:if test="${item.riskHighlighted}"></b></c:if>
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
                <input type="submit" value="Save and Exit" formaction="${pageContext.request.contextPath}/decision/antenatal/antenatalplannerSaveAndExit"/>
                <input type="button" value="  Exit  " data-on-click="decision.confirm-exit" data-confirm-text="Are you sure you wish to exit without saving your changes?"/>
                <input type="button" value="Print" data-on-click="decision.open-popup" data-popup-url="${pageContext.request.contextPath}/decision/antenatal/antenatalplannerprint?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}" data-window="editxml" data-window-size="800x700"/>
            </td>
            <td style="text-align: right;">
                <a href="${pageContext.request.contextPath}/decision/antenatal/obarriskedit_99_12" data-on-click="open-window" data-window="editxml" data-window-size="930x600">Edit OB Risks</a> |
                <a href="${pageContext.request.contextPath}/decision/antenatal/obarchecklistedit_99_12" data-on-click="open-window" data-window="editxml" data-window-size="930x600">Edit CheckList</a>
            </td>
        </tr>
    </table>
</form>
</body>
</html>
