<%--


    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="form.mentalHealthForm14.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/labReq07Style.css" media="screen"/>
        <carlos:stylesheet href="/form/print.css" media="print"/>
        <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosMentalHealthActForm.js" defer="defer"/>
    </head>

    <body style="page: doublepage; page-break-after: right">
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
          data-start="mental-health-act-form"
          data-settings="${carlos:forJsonAttribute(page.settings)}">

        <input type="hidden" name="demographic_no"
               value="<carlos:encode value="${page.values.getOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="patientLastName"
               value="<carlos:encode value="${page.patientLastName}" context="htmlAttribute"/>"/>
        <input type="hidden" name="patientFirstName"
               value="<carlos:encode value="${page.patientFirstName}" context="htmlAttribute"/>"/>
        <input type="hidden" name="patientBirthYear"
               value="<carlos:encode value="${page.patientBirthYear}" context="htmlAttribute"/>"/>
        <input type="hidden" name="patientBirthMth"
               value="<carlos:encode value="${page.patientBirthMonth}" context="htmlAttribute"/>"/>
        <input type="hidden" name="patientBirthDay"
               value="<carlos:encode value="${page.patientBirthDay}" context="htmlAttribute"/>"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
        <input type="hidden" name="provider_no"
               value="<carlos:encode value="${page.providerNoParam}" context="htmlAttribute"/>"/>
        <input type="hidden" name="formCreated"
               value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
        <input type="hidden" name="form_class" value="MentalHealthForm14"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="provNo"
               value="<carlos:encode value="${page.providerNoParam}" context="htmlAttribute"/>"/>
        <input type="hidden" name="submit" value="exit"/>

        <table class="Head hidePrint">
            <tr>
                <td nowrap="nowrap">
                    <c:if test="${not page.readOnly}">
                        <input type="submit" value="<fmt:message key='global.save'/>" data-on-click="mentalHealthAct.save"/>
                        <input type="submit" value="<fmt:message key='global.saveExit'/>" data-on-click="mentalHealthAct.saveExit"/>
                    </c:if>
                    <input type="submit" value="<fmt:message key='global.btnExit'/>" data-on-click="mentalHealthAct.exit"/>
                    <input type="submit" value="Print Pdf" data-on-click="mentalHealthAct.printPdf"/>
                </td>
            </tr>
        </table>

        <table width="100%" height="63" border="0">
            <tr>
                <th width="131" height="59" scope="col"><p>Ministry<br/>
                    Of<br/>
                    Health </p></th>
                <th width="243" scope="col">Form14<br/>
                    Mental Health Act
                </th>
                <th width="322" scope="col">Application by Physician
                    for<br/>
                    Psychiatric Assessment
                </th>
            </tr>
        </table>
        <hr/>
        <p>&nbsp;</p>
        <table width="100%" border="0">
            <tr>
                <td height="47"><p>I, (print full name of person)
                    <label>
                        <input type="text" name="name" id="name"
                               value="<carlos:encode value="${page.values.name}" context="htmlAttribute"/>"/>
                    </label>
                </p></td>
            </tr>
            <tr>
                <td height="69">of (address) <label>
                    <input name="address" type="text" id="address" size="100" maxlength="100"
                           value="<carlos:encode value="${page.values.address}" context="htmlAttribute"/>"/>
                </label>
                </td>
            </tr>
            <tr>
                <td>hereby consent to the disclosure or transmittal to or the examination by (print name) <label>
                    <input name="physicianName" type="text" id="physicianName" size="60" maxlength="60"
                           value="<carlos:encode value="${page.values.physicianName}" context="htmlAttribute"/>"/>
                </label>
                </td>
            </tr>
            <tr>
                <td>of the clinical record compiled in (name of psychiatric facility) <label>
                    <input name="nameOfFacility" type="text" id="nameOfFacility" size="60" maxlength="100"
                           value="<carlos:encode value="${page.values.nameOfFacility}" context="htmlAttribute"/>"/>
                </label>
                </td>
            </tr>
            <tr>
                <td>in respect of (name of patient) <label>
                    <input name="clientName" type="hidden" id="clientName" size="60" maxlength="60"
                           value="<carlos:encode value="${page.values.clientName}" context="htmlAttribute"/>"/><carlos:encode value="${page.values.clientName}"/>
                </label>

                    (date of birth, where available) <label>
                        <input name="clientDOB" type="hidden" id="clientDOB" size="20" maxlength="10"
                               value="<carlos:encode value="${page.values.clientDOB}" context="htmlAttribute"/>"/><carlos:encode value="${page.values.clientDOB}"/>
                    </label>
                </td>
            </tr>
            <tr>
                <td>(witness) <label>
                    <input name="witness" type="text" id="witness" size="60" maxlength="60"
                           value="<carlos:encode value="${page.values.witness}" context="htmlAttribute"/>"/>
                </label>
                </td>
            </tr>
            <tr>
                <td>(signature) <label>
                    <input name="signature" type="text" id="signature" size="60" maxlength="60"
                           value="<carlos:encode value="${page.values.signature}" context="htmlAttribute"/>"/>
                </label>
                </td>
            </tr>
            <tr>
                <td>(if other than the patient, state relationship to the patient) <label>
                    <input name="relationship" type="text" id="relationship" size="60" maxlength="20"
                           value="<carlos:encode value="${page.values.relationship}" context="htmlAttribute"/>"/>
                </label>
                </td>
            </tr>
            <tr>
                <td>Date (day / month / year) <label>
                    <input name="signatureDate" type="text" id="signatureDate" size="60" maxlength="20"
                           value="<carlos:encode value="${page.values.signatureDate}" context="htmlAttribute"/>"/>
                </label>
                </td>
            </tr>
        </table>

        <table class="Head hidePrint">
            <tr>
                <td nowrap="nowrap">
                    <c:if test="${not page.readOnly}">
                        <input type="submit" value="<fmt:message key='global.save'/>" data-on-click="mentalHealthAct.save"/>
                        <input type="submit" value="<fmt:message key='global.saveExit'/>" data-on-click="mentalHealthAct.saveExit"/>
                    </c:if>
                    <input type="submit" value="<fmt:message key='global.btnExit'/>" data-on-click="mentalHealthAct.exit"/>
                    <input type="submit" value="Print Pdf" data-on-click="mentalHealthAct.printPdf"/>
                </td>
            </tr>
        </table>
    </form>
    </body>
</html>
