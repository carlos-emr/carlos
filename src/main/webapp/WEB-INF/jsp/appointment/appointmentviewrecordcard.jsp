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
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName2$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed2 = true;
%>
<security:oscarSec roleName="<%=roleName2$%>" objectName="_appointment" rights="r" reverse="<%=true%>">
    <%authed2 = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_appointment");%>
</security:oscarSec>
<%
    if (!authed2) {
        return;
    }
%>

<%@ page import="java.sql.*, java.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="java.text.SimpleDateFormat" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Appointment" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.ClinicDAO" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Clinic" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO" %>
<%@ page import="io.github.carlos_emr.carlos.appointment.AppointmentCardContact" %>
<%@ page import="io.github.carlos_emr.carlos.utility.ClinicLogoUtility" %>

<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>

<%@ include file="/WEB-INF/jsp/common/webAppContextAndSuperMgr.jsp" %>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <style type="text/css" media="print">
            .DoNotPrint {
                display: none;
            }
        </style>
    </head>
    <body background="<%= request.getContextPath() %>/images/gray_bg.jpg"
          bgproperties="fixed" onload="window.print()">
    <center>
        <div class="DoNotPrint">
            <table border="0" cellspacing="0" cellpadding="0" width="90%">
                <tr bgcolor="#486ebd">
                    <th align="CENTER"><font face="Helvetica" color="#FFFFFF">
                        Appointment Card</font></th>
                </tr>
            </table>
            <%
                UserPropertyDAO userPropertyDao = SpringUtils.getBean(UserPropertyDAO.class);

                SimpleDateFormat dateFormatter2 = new SimpleDateFormat("EEE, d MMM yyyy");
                SimpleDateFormat timeFormatter2 = new SimpleDateFormat("h:mm aaa");

                Appointment appt = (Appointment) request.getAttribute("appointment");

                ProviderDao providerDao = SpringUtils.getBean(ProviderDao.class);

                //get clinic info for address
                ClinicDAO clinicDao = SpringUtils.getBean(ClinicDAO.class);
                Clinic clinic = clinicDao.getClinic();
                pageContext.setAttribute("showClinicLogo", ClinicLogoUtility.resolveAppointmentCardLogo() != null);

            %>
            <p>

        </div>

        <table border="1" bgcolor="white">
            <tr>
                <td style="padding: 10px 10px 10px 10px">
                    <table>
                        <tr>
                            <c:if test="${pageScope.showClinicLogo}">
                                <td style="padding-right: 10px">
                                    <img src="${pageContext.request.contextPath}/imageRenderingServlet?source=clinic_logo" width="200" alt=""/>
                                </td>
                            </c:if>
                            <td colspan="${pageScope.showClinicLogo ? 1 : 2}">
                                <%
                                    Provider provider = providerDao.getProvider(appt.getProviderNo());

                                    String salutation = "";

                                    if (provider != null && "doctor".equalsIgnoreCase(provider.getProviderType())) {
                                        salutation = "Dr.";
                                    }

                                    String firstLine = provider == null ? "" : salutation + " " + provider.getFirstName() + " " + provider.getLastName();
                                    String phone = clinic.getClinicPhone();
                                    String fax = clinic.getClinicFax();


                                    // What Preferences saved for the provider, else the older keys, else the
                                    // defaults above (issue #5134).
                                    AppointmentCardContact card = AppointmentCardContact.resolve(
                                            userPropertyDao, appt.getProviderNo(), firstLine, phone, fax);
                                    firstLine = card.name();
                                    phone = card.phone();
                                    fax = card.fax();

                                %>
                                <b style="font-size:14pt"><carlos:encode value='<%= firstLine %>' context="html"/>
                                </b><br/>
                                <carlos:encode value='<%= provider == null ? "" : provider.getSpecialty() %>' context="html"/><br/>
                                <br/>
                                <carlos:encode value='<%= clinic.getClinicAddress() %>' context="html"/><br/>
                                <carlos:encode value='<%= clinic.getClinicCity() %>' context="html"/>
                                , <carlos:encode value='<%= clinic.getClinicProvince() %>' context="html"/>  <carlos:encode value='<%= clinic.getClinicPostal() %>' context="html"/>
                                <br/>
                                <carlos:encode value='<%= phone %>' context="html"/><br/>
                                Fax <carlos:encode value='<%= fax %>' context="html"/> <br/>
                            </td>
                        </tr>

                        <tr> <!-- patient name -->
                            <td colspan="2">
                                <b>Name</b>: <span
                                    style="text-decoration: underline;"><carlos:encode value='<%= appt.getName() %>' context="html"/></span>
                            </td>
                        </tr>

                        <tr> <!-- appt date and time-->
                            <td colspan="2">
                                <b>Appointment Date</b>: <span
                                    style="text-decoration: underline;"><%=dateFormatter2.format(appt.getAppointmentDate()) %> at <%=timeFormatter2.format(appt.getStartTime()) %><span>
                            </td>
                        </tr>

                    </table>
                </td>
            </tr>
        </table>

        <div class="DoNotPrint">
            <input type="button" value="<fmt:message key="global.btnClose"/>" onClick="window.close();">
            &nbsp;
            <input type="button" value="<fmt:message key="global.btnPrint"/>" onClick="window.print();">
        </div>
        </form>
    </center>
    </body>
</html>
