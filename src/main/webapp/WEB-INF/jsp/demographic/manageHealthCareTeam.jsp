<%--

    Copyright (c) 2015-2019. The Pharmacists Clinic, Faculty of Pharmaceutical Sciences, University of British Columbia. All Rights Reserved.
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
    The Pharmacists Clinic
    Faculty of Pharmaceutical Sciences
    University of British Columbia
    Vancouver, British Columbia, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
    Displays the patient's health-care team inline or as a detached editor. Supports listing,
    adding, editing, and removing contacts, plus internal and external provider searches.
    Parameters: demographicNo identifies the patient; view=detached includes the standalone
    page shell. Both modes use the oscarResources bundle and require demographic read access.
    @since 2026-10-02 (shared localization setup for both rendering modes)
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>

    <%-- DETACHED VIEW ENABLED  --%>
    <c:if test="${param.view eq 'detached'}">
        <!DOCTYPE html>
        <html lang="${pageContext.response.locale.language}">
        <head>
        <%@ include file="record-policy.jspf" %>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="demographic.manageHealthCareTeam.title"/></title>
        <carlos:stylesheet href="/css/healthCareTeam.css"/>
        <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js"/>
        <carlos:script src="/library/jquery/jquery-compat.js"/>
    </c:if>
    <%-- END DETACHED VIEW ENABLED  --%>

    <fmt:message key="demographic.manageHealthCareTeam.searchPlaceholder" var="teamSearchPlaceholder"/>
    <carlos:script src="/js/demographic/team-editor.js"
                   data-placeholder="${teamSearchPlaceholder}"
                   data-patient="${teamEditor.demographicNo}"
                   data-context-path="${pageContext.request.contextPath}"/>

    <%-- DETACHED VIEW ENABLED  --%>
    <c:if test="${param.view eq 'detached'}">
        </head>
        <body id="${carlos:forHtmlAttribute(param.view)}View">
        <table class="MainTable">

        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn" width="20%"><fmt:message key="demographic.manageHealthCareTeam.title"/></td>
            <td class="MainTableTopRowRightColumn">
                <table class="TopStatusBar">
                    <tr>
                        <td>&nbsp;</td>
                        <td>
                            ${carlos:forHtml(teamEditor.patientLastName)},&nbsp;
                            ${carlos:forHtml(teamEditor.patientFirstName)}&nbsp;
                            ${carlos:forHtml(teamEditor.patientAge)}&nbsp;years
                        </td>
                        <td style="text-align: right">
                            <%@ include file="/WEB-INF/jsp/includes/about-license-links.jspf" %></td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr><td colspan="2">
    </c:if>

    <%-- END DETACHED VIEW ENABLED  --%>
    <table>
        <tr>
            <td>
                <div id="teamRequestError" role="alert" hidden>
                    <fmt:message key="demographic.demographiceditdemographic.msgAjaxError"/>
                </div>
                <table id="listHealthCareTeam" class="${carlos:forHtmlAttribute(param.view)}View">
                        <%-- MANAGE PATIENTS HEALTH CARE TEAM  --%>
                        <%-- LIST CURRENT HEALTH CARE TEAM --%>

                    <tr id="tableTitle" class="category_table_heading">
                        <th colspan="6" class="alignLeft"><h3><i class="fa-solid fa-users" aria-hidden="true"></i> <fmt:message key="demographic.manageHealthCareTeam.heading"/></h3></th>
                    </tr>

                    <c:if test="${not empty teamEditor.members}">
                        <tr id="healthCareTeamSubHeading">
                            <td></td>
                            <td><fmt:message key="demographic.manageHealthCareTeam.colName"/></td>
                            <td><fmt:message key="demographic.manageHealthCareTeam.colPhone"/></td>
                            <td><fmt:message key="demographic.manageHealthCareTeam.colFax"/></td>
                            <td></td>
                            <td></td>
                        </tr>
                    </c:if>
                    <c:forEach items="${teamEditor.members}" var="member">
                        <tr data-team-contact="${carlos:forHtmlAttribute(member.contactId)}"
                            data-team-type="${carlos:forHtmlAttribute(member.type)}"
                            data-team-link="${carlos:forHtmlAttribute(member.id)}">
                            <td class="alignRight">
                                ${carlos:forHtml(member.role)}
                            </td>
                            <td class="alignLeft">
                                ${carlos:forHtml(member.contactName)}
                            </td>

                            <c:if test="${member.internalPhone}">
                                <td>&#40;internal&#41;</td>
                                <td>&nbsp;</td>
                            </c:if>

                            <c:if test="${not member.internalPhone}">
                                <td>${carlos:forHtml(member.workPhone)}</td>
                                <td>${carlos:forHtml(member.fax)}</td>
                            </c:if>

                            <td class="alignRight">
                                <input type="button"
                                       id="remove${carlos:forHtmlAttribute(member.type)}_${carlos:forHtmlAttribute(member.id)}"
                                       class="actionlink" value="remove"/>
                            </td>
                            <td class="alignLeft">
                                <c:if test="${member.editable}">
                                    <input type="button"
                                           id="edit${carlos:forHtmlAttribute(member.type)}_${carlos:forHtmlAttribute(member.id)}"
                                           class="actionlink" value="edit"/>
                                </c:if>
                            </td>
                        </tr>
                    </c:forEach>
                </table>
            </td>
        </tr>
        <tr>
            <td style="background-color:whitesmoke;border-top:lightgrey thin solid;">
                <table id="addEditHealthCareTeam" class="${carlos:forHtmlAttribute(param.view)}View">
                        <%-- ADD NEW MEMBER TO HEALTH CARE TEAM --%>

                        <tr>
                            <td class="alignLeft"><strong><label for="searchInternalExternal"><fmt:message key="demographic.manageHealthCareTeam.addProvider"/></label></strong></td>
                            <td class="alignLeft">
                                <select name="searchInternalExternal" id="searchInternalExternal">
                                    <option value="${carlos:forHtmlAttribute(teamEditor.providerType)}"><fmt:message key="demographic.manageHealthCareTeam.internal"/></option>
                                    <option value="${carlos:forHtmlAttribute(teamEditor.professionalContactType)}"><fmt:message key="demographic.manageHealthCareTeam.external"/></option>
                                </select>
                            </td>

                        <!-- If Internal list, then display the Internal Demographic options
                         External, then display the external search options -->

                        <td class="internal">
                            <label class="visually-hidden" for="internalProviderList"><fmt:message key="demographic.demographicexport.selectProvider"/></label>
                            <select name="internalProviderList" id="internalProviderList">
                                <c:forEach items="${teamEditor.providers}" var="providerDetail">
                                    <option value="${carlos:forHtmlAttribute(providerDetail.providerNo)}">
                                        ${carlos:forHtml(providerDetail.formattedName)}
                                        &#40;${carlos:forHtml(providerDetail.specialty)}&#41;
                                    </option>
                                </c:forEach>
                            </select>
                        </td>

                        <td class="internal">
                            <input type="button" name="addHealthCareTeamButton"
                                   id="addHealthCareTeamButton" value="<fmt:message key='global.btnAdd'/>"/>
                        </td>

                        <td class="external">
                            <label class="visually-hidden" for="selectHealthCareTeamRoleType"><fmt:message key="demographic.contactSearch.specialty"/></label>
                            <select id="selectHealthCareTeamRoleType" name="selectHealthCareTeamRoleType">
                                <c:forEach items="${teamEditor.specialties}" var="specialtyType"><option value="${carlos:forHtmlAttribute(specialtyType.id)}" ${specialtyType.selected ? 'selected' : ''}>${carlos:forHtml(specialtyType.specialty)}</option></c:forEach>
                            </select>
                        </td>

                        <td class="external">
                            <label class="visually-hidden" for="searchHealthCareTeamInput"><fmt:message key="demographic.manageHealthCareTeam.searchPlaceholder"/></label>
                            <input type="text" id="searchHealthCareTeamInput"
                                   name="searchHealthCareTeamInput"
                                   value=""/>
                        </td>

                        <td class="external">
                            <input type="button" name="searchHealthCareTeamButton" id="searchHealthCareTeamButton"
                                   value="<fmt:message key='oscarMDS.search.btnSearch'/>"/>
                        </td>

                    </tr>

                        <%-- END MANAGE PATIENTS HEALTH CARE TEAM  --%>
                </table>
            </td>
        </tr>
    </table>

    <%-- DETACHED VIEW ENABLED  --%>
    <c:if test="${param.view eq 'detached'}">
        </td></tr>
        </table>
        </body>
        </html>
    </c:if>
    <%-- END DETACHED VIEW ENABLED  --%>
