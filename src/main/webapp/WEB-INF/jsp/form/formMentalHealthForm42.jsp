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
        <title><fmt:message key="form.mentalHealthForm42.title"/></title>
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
        <input type="hidden" name="form_class" value="MentalHealthForm42"/>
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
            <tr align="left">
                <th width="131" height="59" scope="col"><p>&nbsp;Ministry<br/>
                    &nbsp;Of<br/>
                    &nbsp;Health
                </p></th>
                <th width="243" scope="col">Form42<br/>
                    Mental Health Act
                </th>
                <th width="322" scope="col">Notice to Person under Subsection 38.1 of<br/>
                    the Act of Application for Psychiatric<br/>
                    Assessment under Section 15 or an Order<br/>
                    under Section 32 of the Act
                </th>
            </tr>
        </table>
        <hr/>
        <p>&nbsp;</p>
        <table width="100%" border="0">
            <tr>
                <td height="40"><b>Part I</b>&nbsp;<i>(complete only if appropriate)</i></td>
            </tr>
            <tr>
                <td height="40">To:
                    <label>
                        <input name="name" type="text" id="name" size="60" maxlength="60"
                               value="<carlos:encode value="${page.values.name}" context="htmlAttribute"/>"/>
                    </label>(name of person)
                </td>
            </tr>
            <tr>
                <td height="40">Of&nbsp;
                    <label>
                        <input name="homeAddress" type="text" id="homeAddress" size="150" maxlength="250"
                               value="<carlos:encode value="${page.values.homeAddress}" context="htmlAttribute"/>"/>
                    </label>(home address)
                </td>
            </tr>
            <tr>
                <td height="40">This is to inform you that
                    <label>
                        <input name="physician" type="text" id="physician" size="60" maxlength="60"
                               value="<carlos:encode value="${page.values.physician}" context="htmlAttribute"/>"/>
                    </label>(name of physician)
                </td>
            </tr>
            <tr>
                <td height="40">examined you on
                    <label>
                        <input name="dateOfExamination" type="text" id="dateOfExamination" size="10" maxlength="10"
                               value="<carlos:encode value="${page.values.dateOfExamination}" context="htmlAttribute"/>"/>
                    </label>(date of examination)(day/month/year) and has made an application for you to have a
                    psychiatric assessment.
                </td>
            </tr>
            <tr>
                <td height="40"><strong>Part A and/or Part B must be completed</strong></td>
            </tr>
            <tr>
                <td height="40"><strong>Part A </strong></td>
            </tr>
            <tr>
                <td height="40">That physician has certified that he/she has reasonable cause to believe that you have:</td>
            </tr>
            <tr>
                <td height="40">
                    <label>
                        <input type="checkbox" name="chkThreatenedA" id="chkThreatenedA" ${page.checked('chkThreatenedA')}/>
                    </label>
                    threatened or attempted or are threatening or attempting to cause bodily harm to yourself;
                </td>
            </tr>
            <tr>
                <td height="40">
                    <label>
                        <input type="checkbox" name="chkBehavedA" id="chkBehavedA" ${page.checked('chkBehavedA')}/>
                    </label>
                    behaved or are behaving violently towards another person or have caused or are causing another
                    person to fear bodily harm from you; or
                </td>
            </tr>
            <tr>
                <td height="40">
                    <label>
                        <input type="checkbox" name="chkCompetenceA" id="chkCompetenceA" ${page.checked('chkCompetenceA')}/>
                    </label>
                    shown or are showing a lack of competence to care for yourself.
                </td>
            </tr>
            <tr>
                <td height="40">
                    and that you are suffering from a mental disorder of a nature or quality that likely will result in:
                </td>
            </tr>
            <tr>
                <td height="40">
                    <label>
                        <input type="checkbox" name="chkHarmYourselfA" id="chkHarmYourselfA" ${page.checked('chkHarmYourselfA')}/>
                    </label>
                    serious bodily harm to yourself;
                </td>
            </tr>
            <tr>
                <td height="40">
                    <label>
                        <input type="checkbox" name="chkHarmAnotherA" id="chkHarmAnotherA" ${page.checked('chkHarmAnotherA')}/>
                    </label>
                    serious bodily harm to another person; or
                </td>
            </tr>
            <tr>
                <td height="40">
                    <label>
                        <input type="checkbox" name="chkImpairmentA" id="chkImpairmentA" ${page.checked('chkImpairmentA')}/>
                    </label>
                    serious physical impairment of you.
                </td>
            </tr>
            <tr>
                <td height="40"><strong>Part B </strong></td>
            </tr>
            <tr>
                <td height="40">
                    That physician has certified that he/she has reasonable cause to believe that you:
                </td>
            </tr>
            <tr>
                <td height="40">
                    a) have perviously received treatment for mental disorder of an ongoing or recurring nature that,
                    when not treated, is of a nature or quality that likely will result in
                </td>
            </tr>
            <tr>
                <td height="40">
                    <label>
                        <input type="checkbox" name="chkHarmYourselfB" id="chkHarmYourselfB" ${page.checked('chkHarmYourselfB')}/>
                    </label>
                    serious bodily harm to yourself,
                </td>
            </tr>
            <tr>
                <td height="40">
                    <label>
                        <input type="checkbox" name="chkHarmAnotherB" id="chkHarmAnotherB" ${page.checked('chkHarmAnotherB')}/>
                    </label>
                    serious bodily harm to another person,
                </td>
            </tr>
            <tr>
                <td height="40">
                    <label>
                        <input type="checkbox" name="chkDeteriorationB" id="chkDeteriorationB" ${page.checked('chkDeteriorationB')}/>
                    </label>
                    substantial mental or physical deterioration of you, or
                </td>
            </tr>
            <tr>
                <td height="40">
                    <label>
                        <input type="checkbox" name="chkImpairmentB" id="chkImpairmentB" ${page.checked('chkImpairmentB')}/>
                    </label>
                    serious physical impairment of you;
                </td>
            </tr>
            <tr>
                <td height="40">b) have shown clinical improvement as a result of the treatment;</td>
            </tr>
            <tr>
                <td height="40">
                    c) are suffering from the same mental disorder as the one for which you previously received
                    treatment or from a mental disorder that is similar to the previous one;
                </td>
            </tr>
            <tr>
                <td height="40">
                    d) given your history of mental disorder and current mental or physical condition, your are likely
                    to
                </td>
            </tr>
            <tr>
                <td height="40">
                    <label>
                        <input type="checkbox" name="chkHarmYourselfB2" id="chkHarmYourselfB2" ${page.checked('chkHarmYourselfB2')}/>
                    </label>
                    cause serious bodily harm to yourself,
                </td>
            </tr>
            <tr>
                <td height="40">
                    <label>
                        <input type="checkbox" name="chkHarmAnotherB2" id="chkHarmAnotherB2" ${page.checked('chkHarmAnotherB2')}/>
                    </label>
                    cause serious bodily harm to another person,
                </td>
            </tr>
            <tr>
                <td height="40">
                    <label>
                        <input type="checkbox" name="chkDeteriorationB2" id="chkDeteriorationB2" ${page.checked('chkDeteriorationB2')}/>
                    </label>
                    suffer substantial mental or physical deterioration, or
                </td>
            </tr>
            <tr>
                <td height="40">
                    <label>
                        <input type="checkbox" name="chkImpairmentB2" id="chkImpairmentB2" ${page.checked('chkImpairmentB2')}/>
                    </label>
                    suffer serious physical impairment;
                </td>
            </tr>
            <tr>
                <td height="40">
                    e) have been found incapable, within the meaning of the Health Care Consent Act, 1996 of consenting
                    to your treatment in a psychiatric facility and the consent of your substitute decision-maker has
                    been obtained; and
                </td>
            </tr>
            <tr>
                <td height="40">f) you are not suitable for admission or continuation as an informal or voluntary patient.</td>
            </tr>
            <tr>
                <td height="40">The application is sufficient authority to hold you in custody in this hospital for up to 72 hours.</td>
            </tr>
            <tr>
                <td height="40">You have the right to retain and instruct a lawyer without dely.</td>
            </tr>
            <tr>
                <td height="40">
                    <label>
                        <input name="dateOfSign" type="text" id="dateOfSign" size="10" maxlength="10"
                               value="<carlos:encode value="${page.values.dateOfSign}" context="htmlAttribute"/>"/>
                    </label>(date)&nbsp;&nbsp;&nbsp;&nbsp;
                    <label>
                        <input name="signPhysician" type="text" id="signPhysician" size="60" maxlength="60"
                               value="<carlos:encode value="${page.values.signPhysician}" context="htmlAttribute"/>"/>
                    </label>(signature of attending physician)
                </td>
            </tr>
            <tr>
                <td height="40"><strong>Part II <i>(complete only if appropriate)</i></strong></td>
            </tr>
            <tr>
                <td height="40">To:
                    <label>
                        <input name="name2" type="text" id="name2" size="60" maxlength="60"
                               value="<carlos:encode value="${page.values.name2}" context="htmlAttribute"/>"/>
                    </label>(name of person)
                </td>
            </tr>
            <tr>
                <td height="40">Of&nbsp;&nbsp;
                    <label>
                        <input name="homeAddress2" type="text" id="homeAddress2" size="150" maxlength="250"
                               value="<carlos:encode value="${page.values.homeAddress2}" context="htmlAttribute"/>"/>
                    </label>(home address)
                </td>
            </tr>
            <tr>
                <td height="40">This is to inform you that
                    <label>
                        <input name="nameOfMinisterHealth" type="text" id="nameOfMinisterHealth" size="150"
                               maxlength="250"
                               value="<carlos:encode value="${page.values.nameOfMinisterHealth}" context="htmlAttribute"/>"/>
                    </label>(name of Minister of Health and Long-Term Care)
                </td>
            </tr>
            <tr>
                <td height="40">
                    Minister of Health and Long-Term Care for the Province of Ontario, has reasonable cause to believe
                    that you are suffering from mental disorder of a nature or quality that likely will result in:
                </td>
            </tr>
            <tr>
                <td height="40">
                    <label>
                        <input type="checkbox" name="chkHarmYourself2" id="chkHarmYourself2" ${page.checked('chkHarmYourself2')}/>
                    </label>
                    serious bodily harm to yourself; or
                </td>
            </tr>
            <tr>
                <td height="40">
                    <label>
                        <input type="checkbox" name="chkHarmAnother2" id="chkHarmAnother2" ${page.checked('chkHarmAnother2')}/>
                    </label>
                    serious bodily harm to another person.
                </td>
            </tr>
            <tr>
                <td height="40">unless you are placed in the custody of a psychiatric facility and has by Order dated</td>
            </tr>
            <tr>
                <td height="40">
                    <label>
                        <input name="dateOfOrder" type="text" id="dateOfOrder" size="10" maxlength="10"
                               value="<carlos:encode value="${page.values.dateOfOrder}" context="htmlAttribute"/>"/>
                    </label>(date of order)(day/month/year), authorized your custody in a psychiatric facility for up to
                    72 hours.
                </td>
            </tr>
            <tr>
                <td height="40">You have the right to retain and instruct a lawyer without delay.</td>
            </tr>
            <tr>
                <td height="40">
                    <label>
                        <input name="dateOfSign2" type="text" id="dateOfSign2" size="10" maxlength="10"
                               value="<carlos:encode value="${page.values.dateOfSign2}" context="htmlAttribute"/>"/>
                    </label>(date)&nbsp;&nbsp;&nbsp;&nbsp;
                    <label>
                        <input name="signPhysician2" type="text" id="signPhysician2" size="60" maxlength="60"
                               value="<carlos:encode value="${page.values.signPhysician2}" context="htmlAttribute"/>"/>
                    </label>(signature of attending physician)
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
