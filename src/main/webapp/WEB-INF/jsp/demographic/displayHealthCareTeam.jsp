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
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ page import="java.util.List, org.apache.commons.lang3.StringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.service.ContactDirectoryService" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>


<%@ page import="io.github.carlos_emr.carlos.commn.model.DemographicContact" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.DemographicDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.ContactSpecialty" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<security:oscarSec roleName="${ sessionScope.userrole }" objectName="_demographic" rights="r" reverse="${ false }">

    <%-- The master record pulls this page in with <jsp:include>, which has its own page scope, so the
         message bundle must be set here for the embedded view as well as the detached one (issue #4684);
         set only inside the detached branch, the embedded heading printed ???key???. --%>
    <fmt:setBundle basename="oscarResources"/>

    <%
        List<DemographicContact> demographicContacts = null;
        DemographicDao demographicDao = null;
        Demographic demographic = null;
        ContactSpecialtyDao specialtyDao = null;
        List<ContactSpecialty> specialty = null;
        String demographicNoString = request.getParameter("demographicNo");

        if (!StringUtils.isBlank(demographicNoString)) {
            demographicDao = SpringUtils.getBean(DemographicDao.class);
            demographic = demographicDao.getClientByDemographicNo(Integer.parseInt(demographicNoString));
            // Family and other personal contacts are kept in Manage Contacts, not in the team.
            demographicContacts = SpringUtils.getBean(ContactDirectoryService.class).getDemographicContacts(demographic, DemographicContact.CATEGORY_PROFESSIONAL);
            specialtyDao = SpringUtils.getBean(ContactSpecialtyDao.class);
            specialty = specialtyDao.findAll();
        }

        pageContext.setAttribute("demographic", demographic);
        pageContext.setAttribute("demographicContacts", demographicContacts);
        pageContext.setAttribute("specialty", specialty);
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
        <script src="${ pageContext.request.contextPath }/library/jquery/jquery-compat.js" integrity="sha384-UF6B4k1UGlk8lsiB98KivljFOtNXVgFk6TeGm+gid9FgfLrOANorfovo4HENmXoX"></script>

    </c:if>
    <%-- END DETACHED VIEW ENABLED  --%>

    <c:if test="${ param.view ne 'detached' }">
        <script src="${pageContext.request.contextPath}/js/demographic/team-display.js" integrity="sha384-FCA8v6Y7LDZuQl4+KaJUcJih/q+Qa3fLLSp6x67lwLYL4n3v8pBIWprLjnosLnZO"></script>
    </c:if>

    <%-- DETACHED VIEW ENABLED  --%>
    <c:if test="${ param.view eq 'detached' }">

        <script src="${pageContext.request.contextPath}/js/demographic/team-details.js" integrity="sha384-VFV9/w05aOmWjv1xnO+/N2DKCkf3sPK16WWAQPfDRXYHXw6ssh7RWb2Pemd31Ake"></script>

        </head>

        <body id="${carlos:forHtmlAttribute(param.view)}View" >
        <table class="MainTable" >
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn" width="20%">&nbsp;<fmt:message key="demographic.manageHealthCareTeam.heading"/></td>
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


    <%-- HEALTH CARE TEAM MODULE --%>
    <div class="demographicSection" id="healthCareTeam">

            <%-- DETACHED VIEW ENABLED  --%>

        <h3 id="tableTitle"><i class="fa-solid fa-users" aria-hidden="true"></i> <fmt:message key="demographic.manageHealthCareTeam.heading"/></h3>

            <%-- END DETACHED VIEW ENABLED  --%>

        <ul>
            <c:forEach items="${ demographicContacts }" var="dContact" varStatus="row">

                <c:set value="internal" var="internal" scope="page"/>
                <c:set value="${ dContact.details.workPhoneForDisplay() }" var="workPhone" scope="page"/>
                <c:set value="even" var="rowclass" scope="page"/>
                <c:if test="${ row.index mod 2 ne 0 }">
                    <c:set value="odd" var="rowclass" scope="page"/>
                </c:if>

                <li id="${ dContact.id }" class="hovereffect ${ rowclass }">

				<span class="label"> 
					${carlos:forHtml(dContact.role)}
				</span>

                    <c:if test="${ workPhone eq internal }">
					<span class="label">
						&#40;${carlos:forHtml(internal)}&#41;
					</span>
                    </c:if>

                    <span class="info">
					:&nbsp;${carlos:forHtml(dContact.contactName)}
				</span>
                </li>

                <table class="healthCareTeamMemberDetailTable" id="healthCareTeamMemberDetail_${ dContact.id }"
                       style="display:none;">
                    <tr>
                        <th class="alignLeft contactName" colspan="2">${carlos:forHtml(dContact.contactName)}</th>
                    </tr>
                    <tr>
                        <td class="alignRight alignTop smallText role">Role:</td>
                        <td class="alignLeft alignTop smallText role">${carlos:forHtml(dContact.role)}</td>
                    </tr>
                    <tr>
                        <td class="alignRight alignTop smallText">Address:</td>
                        <td class="alignLeft alignTop smallText">${carlos:forHtml(dContact.details.address)}</td>
                    </tr>
                    <tr>
                        <td class="alignRight alignTop smallText">City:</td>
                        <td class="alignLeft alignTop smallText">${carlos:forHtml(dContact.details.city)}</td>
                    </tr>
                    <tr>
                        <td class="alignRight alignTop smallText">Province:</td>
                        <td class="alignLeft alignTop smallText">${carlos:forHtml(dContact.details.province)}</td>
                    </tr>
                    <tr>
                        <td class="alignRight alignTop smallText">Phone:</td>
                        <td class="alignLeft alignTop smallText">${carlos:forHtml(not empty workPhone ? workPhone : unknown)}</td>
                    </tr>
                    <tr>
                        <td class="alignRight alignTop smallText">Fax:</td>
                        <td class="alignLeft alignTop smallText">${carlos:forHtml(not empty dContact.details.fax ? dContact.details.fax : unknown)}</td>
                    </tr>
                    <tr>
                        <%-- The cpso field holds any college, MSP or billing number, not only a CPSO
                             number (issue #6202); share the contact form's province-neutral label. --%>
                        <td class="alignRight alignTop smallText"><fmt:message key="demographic.contactForm.cpso"/>:</td>
                        <td class="alignLeft alignTop smallText"><c:catch var="exception">${carlos:forHtml(dContact.details.cpso)}</c:catch></td>
                    </tr>
                </table>

            </c:forEach>
        </ul>
    </div>
    <%-- END HEALTH CARE TEAM MODULE --%>

    <%-- DETACHED VIEW ENABLED  --%>
    <c:if test="${ param.view eq 'detached' }">
        </td></tr>
        </table>
        </body>
        </html>
    </c:if>
    <%-- END DETACHED VIEW ENABLED  --%>

</security:oscarSec>
