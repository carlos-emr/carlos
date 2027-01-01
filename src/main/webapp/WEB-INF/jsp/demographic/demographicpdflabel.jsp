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

    Modifications by CARLOS Contributors, 2026.
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<!DOCTYPE html>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<html lang="${pageContext.request.locale.language}">
<head>
    <carlos:scriptPolicy/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="demographic.demographiceditdemographic.title"/></title>
    <carlos:stylesheet href="/encounter/encounterStyles.css"/>
    <carlos:stylesheet href="/css/demographic/demographicpdflabel.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/demographic/demographicpdflabel.js" defer="defer"/>
</head>
<body class="pdf-label-body">
<c:choose>
    <c:when test="${not page.found}">
        <p><fmt:message key="demographic.demographiclabelprintsetting.msgFailed"/></p>
    </c:when>
    <c:otherwise>
        <form>
            <table role="presentation" class="MainTableLeftColumn pdf-label-table">
                <tr>
                    <td class="RowTop pdf-label-header" colspan="3">
                        <b>Record</b> (<carlos:encode value="${page.demographicNo}"/>) <carlos:encode value="${page.lastName}"/>,
                        <carlos:encode value="${page.firstName}"/> <carlos:encode value="${page.sex}"/>
                        <carlos:encode value="${page.ageBanner}"/>
                    </td>
                </tr>
                <tr>
                    <td class="pdf-label-cell" title="${carlos:forHtmlAttribute(page.demographicNo)}">
                        <b><fmt:message key="demographic.demographiceditdemographic.formLastName"/>: </b><carlos:encode value="${page.lastName}"/>
                    </td>
                    <td class="pdf-label-cell"><b><fmt:message key="demographic.demographiceditdemographic.formFirstName"/>: </b></td>
                    <td class="pdf-label-cell"><carlos:encode value="${page.firstName}"/></td>
                </tr>
                <tr>
                    <td class="pdf-label-cell"><b><fmt:message key="demographic.demographiceditdemographic.formAddr"/>: </b><carlos:encode value="${page.address}"/></td>
                    <td class="pdf-label-cell"><b><fmt:message key="demographic.demographiceditdemographic.formCity"/>: </b></td>
                    <td class="pdf-label-cell"><carlos:encode value="${page.city}"/></td>
                </tr>
                <tr>
                    <td class="pdf-label-cell"><b><fmt:message key="demographic.demographiceditdemographic.formProcvince"/>: </b><carlos:encode value="${page.province}"/></td>
                    <td class="pdf-label-cell"><b><fmt:message key="demographic.demographiceditdemographic.formPostal"/>: </b></td>
                    <td class="pdf-label-cell"><carlos:encode value="${page.postal}"/></td>
                </tr>
                <tr>
                    <td class="pdf-label-cell"><b><fmt:message key="demographic.demographiceditdemographic.formPhoneH"/>: </b><carlos:encode value="${page.phone}"/></td>
                    <td class="pdf-label-cell"><b><fmt:message key="demographic.demographiceditdemographic.formPhoneW"/>:</b></td>
                    <td class="pdf-label-cell"><carlos:encode value="${page.phone2}"/></td>
                </tr>
                <tr>
                    <td class="pdf-label-cell" colspan="3"><b><fmt:message key="demographic.demographiceditdemographic.formEmail"/>: </b><carlos:encode value="${page.email}"/></td>
                </tr>
                <tr>
                    <td class="pdf-label-cell">
                        <b><fmt:message key="demographic.demographiceditdemographic.formDOB"/></b><fmt:message key="demographic.demographiceditdemographic.formDOBDetais"/><b>: </b>
                        <carlos:encode value="${page.yearOfBirth}"/>/ <carlos:encode value="${page.monthOfBirth}"/>/ <carlos:encode value="${page.dateOfBirth}"/>
                        <b>Age: </b> <carlos:encode value="${page.ageText}"/>
                    </td>
                    <td class="pdf-label-nowrap"><b><fmt:message key="demographic.demographiceditdemographic.formSex"/>:</b></td>
                    <td class="pdf-label-cell"><carlos:encode value="${page.sex}"/></td>
                </tr>
                <tr>
                    <td class="pdf-label-cell">
                        <b><fmt:message key="demographic.demographiceditdemographic.formHin"/>: </b><carlos:encode value="${page.hin}"/>
                        <b><fmt:message key="demographic.demographiceditdemographic.formVer"/></b> <carlos:encode value="${page.ver}"/>
                    </td>
                    <td class="pdf-label-cell"><b><fmt:message key="demographic.demographiceditdemographic.formEFFDate"/>:</b></td>
                    <td class="pdf-label-cell"><carlos:encode value="${page.effDateFormatted}"/></td>
                </tr>
                <tr>
                    <td class="pdf-label-cell"><b><fmt:message key="demographic.demographiceditdemographic.formHCType"/>:</b> <carlos:encode value="${page.hcType}"/></td>
                    <td></td>
                    <td></td>
                </tr>
                <tr>
                    <td class="pdf-label-nowrap"><b><fmt:message key="demographic.demographiceditdemographic.formDoctor"/>: </b><carlos:encode value="${page.doctorName}"/></td>
                    <td class="pdf-label-nowrap"><b><fmt:message key="demographic.demographiceditdemographic.formNurse"/>: </b></td>
                    <td class="pdf-label-cell"><carlos:encode value="${page.nurseName}"/></td>
                </tr>
                <tr>
                    <td class="pdf-label-nowrap"><b><fmt:message key="demographic.demographiceditdemographic.formMidwife"/>: </b><carlos:encode value="${page.midwifeName}"/></td>
                    <td class="pdf-label-cell"><b><fmt:message key="demographic.demographiceditdemographic.formResident"/>:</b></td>
                    <td class="pdf-label-cell"><carlos:encode value="${page.residentName}"/></td>
                </tr>
                <tr>
                    <td class="pdf-label-nowrap">
                        <b><fmt:message key="demographic.demographiceditdemographic.formRefDoc"/>: </b>
                        <c:choose>
                            <c:when test="${page.useRefDocSelectList}">
                                <select name="r_doctor" class="pdf-label-ref-select"
                                        aria-label="<fmt:message key="demographic.demographiceditdemographic.formRefDoc"/>"
                                        data-on-change="pdf-label.ref-doc">
                                    <option value=""></option>
                                    <c:forEach items="${page.refDocOptions}" var="option">
                                        <option value="${carlos:forHtmlAttribute(option.value)}"
                                                data-referral-no="${carlos:forHtmlAttribute(option.referralNo)}"
                                                ${option.selected ? 'selected' : ''}>
                                            <carlos:encode value="${option.label}"/>
                                        </option>
                                    </c:forEach>
                                </select>
                            </c:when>
                            <c:otherwise>
                                <carlos:encode value="${page.refDoc}"/>
                            </c:otherwise>
                        </c:choose>
                    </td>
                    <td class="pdf-label-nowrap"><b><fmt:message key="demographic.demographiceditdemographic.formRefDocNo"/>: </b></td>
                    <td class="pdf-label-cell"><carlos:encode value="${page.refDocNo}"/></td>
                </tr>
                <tr>
                    <td class="pdf-label-nowrap"><b><fmt:message key="demographic.demographiceditdemographic.formRosterStatus"/>: </b><carlos:encode value="${page.rosterStatus}"/></td>
                    <td class="pdf-label-nowrap"><b><fmt:message key="demographic.demographiceditdemographic.DateJoined"/>: </b></td>
                    <td class="pdf-label-cell"><carlos:encode value="${page.enrolmentDate}"/></td>
                </tr>
                <tr>
                    <td class="pdf-label-cell"><b><fmt:message key="demographic.demographiceditdemographic.formPatientStatus"/>:</b> <carlos:encode value="${page.patientStatus}"/></td>
                    <td class="pdf-label-cell"><b><fmt:message key="demographic.demographiceditdemographic.formChartNo"/>:</b></td>
                    <td class="pdf-label-cell"><carlos:encode value="${page.chartNo}"/></td>
                </tr>
                <c:if test="${page.waitingListFound}">
                    <tr>
                        <td class="pdf-label-nowrap"><b><fmt:message key="demographic.demographiceditdemographic.msgWaitList"/>: </b><carlos:encode value="${page.waitingListName}"/></td>
                        <td class="pdf-label-nowrap"><b><fmt:message key="demographic.demographiceditdemographic.msgWaitListNote"/>: </b></td>
                        <td class="pdf-label-cell"><carlos:encode value="${page.waitingListNote}"/></td>
                    </tr>
                </c:if>
                <tr>
                    <td class="pdf-label-nowrap"><b><fmt:message key="demographic.demographiceditdemographic.formDateJoined1"/>: </b><carlos:encode value="${page.dateJoinedFormatted}"/></td>
                    <td class="pdf-label-cell"><b><fmt:message key="demographic.demographiceditdemographic.formEndDate"/>: </b></td>
                    <td class="pdf-label-cell"><carlos:encode value="${page.endDateFormatted}"/></td>
                </tr>
                <tr>
                    <td colspan="3">
                        <table role="presentation" class="pdf-label-notes-table">
                            <tr>
                                <td class="pdf-label-alert-label"><b><fmt:message key="demographic.demographiceditdemographic.formAlert"/>: </b></td>
                                <td><carlos:encode value="${page.alert}"/></td>
                            </tr>
                            <tr>
                                <td class="pdf-label-cell"><b><fmt:message key="demographic.demographiceditdemographic.formNotes"/>: </b></td>
                                <td><carlos:encode value="${page.notes}"/></td>
                            </tr>
                        </table>
                    </td>
                </tr>
            </table>
        </form>
    </c:otherwise>
</c:choose>
</body>
</html>
