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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.msgWannaSave" var="msgWannaSave"/>
<fmt:message key="global.msgSaveExit" var="msgSaveExit"/>
<fmt:message key="global.msgNotSave" var="msgNotSave"/>
<fmt:message key="global.msgInvalidDatePrefix" var="msgInvalidDatePrefix"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key='form.immunAllergy.title'/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/arStyle.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosClinicalPartA.js" defer="defer"/>
    </head>
    <body bgproperties="fixed" topmargin="0" leftmargin="1" rightmargin="1">
        <!--
        @oscar.formDB Table="formImmunAllergy"
        @oscar.formDB Field="ID" Type="int(10)" Null="NOT NULL" Key="PRI" Default="" Extra="auto_increment"
        @oscar.formDB Field="demographic_no" Type="int(10)" Null="NOT NULL" Default="'0'"
        @oscar.formDB Field="provider_no" Type="int(10)" Null="" Default="NULL"
        @oscar.formDB Field="formCreated" Type="date" Null="" Default="NULL"
        @oscar.formDB Field="formEdited" Type="timestamp"
        -->
        <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
              data-start="clinical-part-a"
              data-focus-window="true"
              data-reset-target="_self"
              data-date-fields="dateAdmin,expiDate"
              data-msg-wanna-save="${carlos:forHtmlAttribute(msgWannaSave)}"
              data-msg-save-exit="${carlos:forHtmlAttribute(msgSaveExit)}"
              data-msg-not-save="${carlos:forHtmlAttribute(msgNotSave)}"
              data-msg-invalid-date-prefix="${carlos:forHtmlAttribute(msgInvalidDatePrefix)}">
            <input type="hidden" name="demographic_no"
                   value="${carlos:forHtmlAttribute(page.valueOrDefault('demographic_no', '0'))}"/>
            <input type="hidden" name="formCreated"
                   value="${carlos:forHtmlAttribute(page.valueOrDefault('formCreated', ''))}"/>
            <input type="hidden" name="form_class" value="ImmunAllergy"/>
            <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
            <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
            <input type="hidden" name="submit" value="exit"/>

            <table class="Head hidePrint">
                <tr>
                    <td align="left">
                        <c:if test="${not page.viewOnly}">
                            <input type="submit" value="<fmt:message key='global.save'/>"
                                   data-on-click="clinical.save"/>
                            <input type="submit" value="<fmt:message key='global.saveExit'/>"
                                   data-on-click="clinical.save-exit"/>
                        </c:if>
                        <input type="submit" value="<fmt:message key='global.btnExit'/>"
                               data-on-click="clinical.exit"/>
                        <input type="button" value="<fmt:message key='global.btnPrint'/>"
                               data-on-click="clinical.print"/>
                    </td>
                </tr>
            </table>

            <table width="100%" border="0" cellspacing="3" cellpadding="0">
                <tr>
                    <th><c:if test="${page.viewOnly}"><font color="yellow"></c:if><fmt:message key='form.immunAllergy.viewPage'/><c:if test="${page.viewOnly}"></font></c:if>
                        <fmt:message key='form.immunAllergy.heading'/> <carlos:encode value="${page.valueOrDefault('c_surname', '')}" context="html"/>,
                        <carlos:encode value="${page.valueOrDefault('c_givenName', '')}" context="html"/> )
                        <input type="hidden" name="c_surname" size="30"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('c_surname', ''))}" maxlength="30"
                               @oscar.formDB/>
                        <input type="hidden" name="c_givenName" size="30"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('c_givenName', ''))}" maxlength="30"
                               @oscar.formDB/>
                    </th>
                </tr>
            </table>

            <center>
                <table width="80%" border="1" cellspacing="0" cellpadding="0">
                    <tr>
                        <td align="right" width="50%"><fmt:message key='form.immunAllergy.dateOfAdministration'/></td>
                        <td><input type="text" name="dateAdmin" size="10" maxlength="10"
                                   value="${carlos:forHtmlAttribute(page.valueOrDefault('dateAdmin', ''))}" @oscar.formDB
                                   dbType="date"/></td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key='form.immunAllergy.tradeName'/></td>
                        <td><input type="text" name="tradeName" size="30" maxlength="50"
                                   value="${carlos:forHtmlAttribute(page.valueOrDefault('tradeName', ''))}" @oscar.formDB/>
                        </td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key='form.immunAllergy.manufacturer'/></td>
                        <td><input type="text" name="manufacturer" size="30"
                                   maxlength="50" value="${carlos:forHtmlAttribute(page.valueOrDefault('manufacturer', ''))}"
                                   @oscar.formDB/></td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key='form.immunAllergy.lotNumber'/></td>
                        <td><input type="text" name="lot" size="30" maxlength="50"
                                   value="${carlos:forHtmlAttribute(page.valueOrDefault('lot', ''))}" @oscar.formDB/></td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key='form.immunAllergy.expiryDate'/></td>
                        <td><input type="text" name="expiDate" size="10" maxlength="10"
                                   value="${carlos:forHtmlAttribute(page.valueOrDefault('expiDate', ''))}" @oscar.formDB
                                   dbType="date"/></td>
                    </tr>
                </table>

                <table width="80%" border="1" cellspacing="0" cellpadding="2">
                    <tr>
                        <td align="right" valign="top" width="50%"><fmt:message key='form.immunAllergy.doseAdministration'/></td>
                        <td><input type="checkbox" name="doseAdminSC"
                                ${page.checked('doseAdminSC')} @oscar.formDB
                                   dbType="tinyint(1)"/> SC<br>
                            <input type="checkbox" name="doseAdminIM"
                                    ${page.checked('doseAdminIM')} @oscar.formDB
                                   dbType="tinyint(1)"/> IM<br>
                            <input type="checkbox" name="doseAdminml"
                                    ${page.checked('doseAdminml')} @oscar.formDB
                                   dbType="tinyint(1)"/> ml <input type="text" name="doseAdminTxtml"
                                                                   size="10" maxlength="10"
                                                                   value="${carlos:forHtmlAttribute(page.valueOrDefault('doseAdminTxtml', ''))}"
                                                                   @oscar.formDB/>
                        </td>
                    </tr>
                    <tr>
                        <td align="right" valign="top"><fmt:message key='form.immunAllergy.location'/></td>
                        <td><input type="checkbox" name="locLtDel"
                                ${page.checked('locLtDel')} @oscar.formDB
                                   dbType="tinyint(1)"/> <fmt:message key='form.immunAllergy.leftDeltoid'/><br>
                            <input type="checkbox" name="locRtDel"
                                    ${page.checked('locRtDel')} @oscar.formDB
                                   dbType="tinyint(1)"/> <fmt:message key='form.immunAllergy.rightDeltoid'/><br>
                            <input type="checkbox" name="locLtDelOUQ"
                                    ${page.checked('locLtDelOUQ')} @oscar.formDB
                                   dbType="tinyint(1)"/> <fmt:message key='form.immunAllergy.leftGluteal'/><br>
                            <input type="checkbox" name="locRtDelOUQ"
                                    ${page.checked('locRtDelOUQ')} @oscar.formDB
                                   dbType="tinyint(1)"/> <fmt:message key='form.immunAllergy.rightGluteal'/><br>
                            <input type="checkbox" name="locOther"
                                    ${page.checked('locOther')} @oscar.formDB
                                   dbType="tinyint(1)"/> <fmt:message key='form.immunAllergy.otherLocation'/>
                        </td>
                    </tr>
                    <tr>
                        <td align="right" valign="top"><fmt:message key='form.immunAllergy.instructions'/></td>
                        <td><input type="checkbox" name="InstrStay20"
                                ${page.checked('InstrStay20')} @oscar.formDB
                                   dbType="tinyint(1)"/> <fmt:message key='form.immunAllergy.waitingArea'/><br>
                            <input type="checkbox" name="InstrExpectLoc"
                                    ${page.checked('InstrExpectLoc')} @oscar.formDB
                                   dbType="tinyint(1)"/> <fmt:message key='form.immunAllergy.localTenderness'/><br>
                            <input type="checkbox" name="InstrFU"
                                    ${page.checked('InstrFU')} @oscar.formDB
                                   dbType="tinyint(1)"/> <fmt:message key='form.immunAllergy.followUp'/>
                        </td>
                    </tr>
                    <tr>
                        <td align="right" valign="top"><fmt:message key='form.immunAllergy.atDischarge'/></td>
                        <td><input type="checkbox" name="disChNoComp"
                                ${page.checked('disChNoComp')} @oscar.formDB
                                   dbType="tinyint(1)"/> <fmt:message key='form.immunAllergy.noComplications'/>
                        </td>
                    </tr>
                </table>

                <fmt:message key='form.immunAllergy.dateFormatNote'/>
            </center>
        </form>
    </body>
</html>
