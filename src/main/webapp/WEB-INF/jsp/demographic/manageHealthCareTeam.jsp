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
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ page import="java.util.List, org.apache.commons.lang3.StringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.service.ContactDirectoryService" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.DemographicContact" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.DemographicDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.ContactSpecialty" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<security:oscarSec roleName="${ sessionScope.userrole }" objectName="_demographic" rights="r" reverse="${ false }">

    <%
        List<DemographicContact> demographicContacts = null;
        List<Provider> providerList = null;
        ProviderDao providerDao = null;
        DemographicDao demographicDao = null;
        Demographic demographic = null;
        ContactSpecialtyDao contactSpecialtyDao = null;
        List<ContactSpecialty> specialty = null;
        String demographicNoString = request.getParameter("demographicNo");

        if (!StringUtils.isBlank(demographicNoString)) {
            providerDao = SpringUtils.getBean(ProviderDao.class);
            providerList = providerDao.getActiveProviders();
            demographicDao = SpringUtils.getBean(DemographicDao.class);
            demographic = demographicDao.getClientByDemographicNo(Integer.parseInt(demographicNoString));
            // Family and other personal contacts are kept in Manage Contacts, not in the team.
            demographicContacts = SpringUtils.getBean(ContactDirectoryService.class).getDemographicContacts(demographic, DemographicContact.CATEGORY_PROFESSIONAL);
            contactSpecialtyDao = SpringUtils.getBean(ContactSpecialtyDao.class);
            specialty = contactSpecialtyDao.findAll();
        }

        pageContext.setAttribute("professionalSpecialistType", DemographicContact.TYPE_PROFESSIONALSPECIALIST);
        pageContext.setAttribute("providerType", DemographicContact.TYPE_PROVIDER);
        pageContext.setAttribute("professionalContactType", DemographicContact.TYPE_CONTACT);
        pageContext.setAttribute("demographicNoString", demographicNoString);
        pageContext.setAttribute("demographic", demographic);
        pageContext.setAttribute("demographicContacts", demographicContacts);
        pageContext.setAttribute("specialty", specialty);
        pageContext.setAttribute("providerList", providerList);

    %>

    <%-- DETACHED VIEW ENABLED  --%>
    <c:if test="${ param.view eq 'detached' }">


<%@ taglib uri="carlos" prefix="carlos" %>

        <!DOCTYPE html>
        <html>
        <head>
        <%@ include file="record-policy.jspf" %>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>

        <link rel="stylesheet" type="text/css" href="${ pageContext.request.contextPath }/css/healthCareTeam.css"/>
        <link rel="stylesheet" type="text/css"
              href="${ pageContext.request.contextPath }/share/css/OscarStandardLayout.css"/>
        <script type="text/javascript" src="${ pageContext.request.contextPath }/library/jquery/jquery-3.7.1.min.js" integrity="sha384-rrYZg18h8Kng0xHt9B6RkvjX4SYWmG8jlKHtH2q2PvoEk9S6Y4afq1Y5t9ouXU6b"></script>
        <script src="${ pageContext.request.contextPath }/library/jquery/jquery-compat.js" integrity="sha384-T5B0FD+lgL6+EuQ53jQNKDxaEkTNdUT4GVDPHadijt/iOoeK5SOn5MLVS/kQ/UtJ"></script>

    </c:if>
    <%-- END DETACHED VIEW ENABLED  --%>

    <fmt:message key="demographic.manageHealthCareTeam.searchPlaceholder" var="teamSearchPlaceholder"/>
    <script src="${pageContext.request.contextPath}/js/demographic/team-editor.js" integrity="sha384-uyWbHd6eeeAHxB+d89GJ1uVATyIv9jBpOk4LPhNhC+EYLXpoPxwylyqo5ZLSRdwl"
                data-placeholder="${carlos:forHtmlAttribute(teamSearchPlaceholder)}"
                data-patient="${carlos:forHtmlAttribute(demographicNoString)}"
                data-context-path="${pageContext.request.contextPath}"></script>

    <%-- DETACHED VIEW ENABLED  --%>
    <c:if test="${ param.view eq 'detached' }">
        </head>
        <body id="${carlos:forHtmlAttribute(param.view)}View" >
        <table class="MainTable" >

        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn" width="20%"><fmt:message key="demographic.manageHealthCareTeam.title"/></td>
            <td class="MainTableTopRowRightColumn">
                <table class="TopStatusBar">
                    <tr>
                        <td>&nbsp;</td>
                        <td>
                            ${carlos:forHtml(demographic.lastName)},&nbsp;
                            ${carlos:forHtml(demographic.firstName)}&nbsp;
                            ${carlos:forHtml(demographic.age)}&nbsp;years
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

                    <c:set value="${ demographicContacts }" var="demographicContactList" scope="page"/>

                    <tr id="tableTitle" class="category_table_heading">
                        <th colspan="6" class="alignLeft"><h3><i class="fa-solid fa-users" aria-hidden="true"></i> <fmt:message key="demographic.manageHealthCareTeam.heading"/></h3></th>
                    </tr>

                    <c:if test="${ not empty demographicContactList }">
                        <tr id="healthCareTeamSubHeading">
                            <td></td>
                            <td><fmt:message key="demographic.manageHealthCareTeam.colName"/></td>
                            <td><fmt:message key="demographic.manageHealthCareTeam.colPhone"/></td>
                            <td><fmt:message key="demographic.manageHealthCareTeam.colFax"/></td>
                            <td></td>
                            <td></td>
                        </tr>
                    </c:if>
                    <c:forEach items="${ demographicContactList }" var="demographicContact">
                        <c:set value="internal" var="internal" scope="page"/>
                        <c:set value="${ demographicContact.details.workPhoneForDisplay() }" var="workPhone" scope="page"/>

                        <tr data-team-contact="${carlos:forHtmlAttribute(demographicContact.contactId)}"
                            data-team-type="${carlos:forHtmlAttribute(demographicContact.type)}"
                            data-team-link="${carlos:forHtmlAttribute(demographicContact.id)}">
                            <td class="alignRight">
                                ${carlos:forHtml(demographicContact.role)}
                            </td>
                            <td class="alignLeft">
                                ${carlos:forHtml(demographicContact.contactName)}
                            </td>

                            <c:if test="${ workPhone eq internal }">
                                <td>&#40;${carlos:forHtml(internal)}&#41;</td>
                                <td>&nbsp;</td>
                            </c:if>

                            <c:if test="${ workPhone ne internal }">
                                <td>${carlos:forHtml(workPhone)}</td>
                                <td>${carlos:forHtml(demographicContact.details.fax)}</td>
                            </c:if>

                            <td class="alignRight">
                                <input type="button"
                                       id="remove${carlos:forHtmlAttribute(demographicContact.type)}_${carlos:forHtml(demographicContact.id)}"
                                       class="actionlink" value="remove"/>
                            </td>
                            <td class="alignLeft">
                                <c:if test="${ demographicContact.type gt 0 }">
                                    <input type="button"
                                           id="edit${carlos:forHtmlAttribute(demographicContact.type)}_${carlos:forHtml(demographicContact.id)}"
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
                                    <option value="${ providerType }"><fmt:message key="demographic.manageHealthCareTeam.internal"/></option>
                                    <option value="${ professionalContactType }"><fmt:message key="demographic.manageHealthCareTeam.external"/></option>
                                </select>
                            </td>

                        <!-- If Internal list, then display the Internal Demographic options
                         External, then display the external search options -->

                        <td class="internal">
                            <label class="visually-hidden" for="internalProviderList"><fmt:message key="demographic.demographicexport.selectProvider"/></label>
                            <select name="internalProviderList" id="internalProviderList">
                                <c:forEach items="${ providerList }" var="providerDetail">
                                    <option value="${ providerDetail.providerNo }">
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
                                <c:forEach items="${specialty}" var="specialtyType"><option value="${specialtyType.id}" ${specialtyType.specialty eq 'UNKNOWN' ? 'selected' : ''}>${carlos:forHtml(specialtyType.specialty)}</option></c:forEach>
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
    <c:if test="${ param.view eq 'detached' }">
        </td></tr>
        </table>
        </body>
        </html>
    </c:if>
    <%-- END DETACHED VIEW ENABLED  --%>


</security:oscarSec>
