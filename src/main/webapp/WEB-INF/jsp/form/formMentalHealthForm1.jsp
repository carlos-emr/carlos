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
        <title><fmt:message key="form.mentalHealthForm1.title"/></title>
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
        <input type="hidden" name="form_class" value="MentalHealthForm1"/>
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
                    Health
                </p></th>
                <th width="243" scope="col">Form1<br/>
                    Mental Health Act
                </th>
                <th width="322" scope="col">Application by Physician for<br/>
                    Psychiatric Assessment
                </th>
            </tr>
        </table>
        <hr/>
        <p>&nbsp;</p>
        <table width="100%" border="0">
            <tr>
                <td width="315" scope="col">Name of physician</td>
                <td width="403" scope="col">
                    <label>
                        <input name="physicianName" type="text" id="physicianName" size="60" maxlength="60"
                               value="<carlos:encode value="${page.values.physicianName}" context="htmlAttribute"/>"/>
                    </label>
                </td>
            </tr>
            <tr>
                <td height="26">
                    <div align="left">Physician address</div>
                </td>
                <td>
                    <label>
                        <input name="physicianAddress" type="text" id="physicianAddress" size="60" maxlength="260"
                               value="<carlos:encode value="${page.values.physicianAddress}" context="htmlAttribute"/>"/>
                    </label>
                </td>
            </tr>
            <tr>
                <td>
                    <div align="left">Telephone number</div>
                </td>
                <td>
                    <label>
                        <input name="telephoneNumber" type="text" id="telephoneNumber" size="60" maxlength="20"
                               value="<carlos:encode value="${page.values.telephoneNumber}" context="htmlAttribute"/>"/>
                    </label>
                </td>
            </tr>
            <tr>
                <td>
                    <div align="left">Fax number</div>
                </td>
                <td>
                    <label>
                        <input name="faxNumber" type="text" id="faxNumber" size="60" maxlength="20"
                               value="<carlos:encode value="${page.values.faxNumber}" context="htmlAttribute"/>"/>
                    </label>
                </td>
            </tr>
            <tr>
                <td>On (date)</td>
                <td>
                    <label>
                        <input name="onDate" type="text" id="onDate" size="60" maxlength="10"
                               value="<carlos:encode value="${page.values.onDate}" context="htmlAttribute"/>"/>
                    </label>
                </td>
            </tr>
            <tr>
                <td>I personally examined (print full name of person)</td>
                <td>
                    <label>
                        <input name="clientName" type="hidden" id="clientName" size="60" maxlength="60" readonly="readonly"
                               value="<carlos:encode value="${page.values.clientName}" context="htmlAttribute"/>"/><carlos:encode value="${page.values.clientName}"/>
                    </label>
                </td>
            </tr>
            <tr>
                <td>whose address is (home address)</td>
                <td>
                    <label>
                        <input name="clientAddress" type="hidden" id="clientAddress" size="60" maxlength="250" readonly="readonly"
                               value="<carlos:encode value="${page.values.clientAddress}" context="htmlAttribute"/>"/><carlos:encode value="${page.values.clientAddress}"/>
                    </label>
                </td>
            </tr>
        </table>
        <p>&nbsp;</p>
        <div>
            <p>You may only sign this <strong>Form 1</strong> if you have personally examined the person within the past
                seven days. In deciding if a Form 1 is appropriate, you must complete <strong>either </strong>Box A
                (serious harm test) <strong>or </strong>Box B (persons who are incapable of consenting to treatment and
                meet the specified criteria test) below.</p>
            <p>&nbsp;</p>
        </div>
        <table width="100%" border="1">
            <tr>
                <th scope="col"><p>Box A - Section 15(1) of the Mental Health Act <br/>
                    Serious Harm Test</p></th>
            </tr>
            <tr>
                <td><strong>The Past / Present Test</strong> (check one or more)</td>
            </tr>
            <tr>
                <td>I have reasonalbe cause to believe that the person:</td>
            </tr>
            <tr>
                <td>
                    <label>
                        <input type="checkbox" name="threatened" id="threatened" ${page.checked('threatened')}/>
                    </label>
                    has threatened or is threatening to cause bodily harm to himself or herself
                </td>
            </tr>
            <tr>
                <td>
                    <label>
                        <input type="checkbox" name="attempted" id="attempted" ${page.checked('attempted')}/>
                    </label>
                    has attempted or is attempting to cause bodily harm to himself or herself
                </td>
            </tr>
            <tr>
                <td>
                    <label>
                        <input type="checkbox" name="behaved" id="behaved" ${page.checked('behaved')}/>
                    </label>
                    has behaved or is behaving violently towards another person
                </td>
            </tr>
            <tr>
                <td>
                    <label>
                        <input type="checkbox" name="caused" id="caused" ${page.checked('caused')}/>
                    </label>
                    has caused or is causing another person to fear bodily harm from him or her; or
                </td>
            </tr>
            <tr>
                <td>
                    <label>
                        <input type="checkbox" name="shown" id="shown" ${page.checked('shown')}/>
                    </label>
                    has shown or is showing a lack of competence to care for himself or herself
                </td>
            </tr>
            <tr>
                <td>I base this belief on the following information (you may, as appropriate in the circumstances, rely
                    on any combination of your own observations and information communicated to you by others.)
                </td>
            </tr>
            <tr>
                <td><p>My own observations:</p>
                    <label>
                        <textarea name="observation" id="observation" cols="118" rows="5"><carlos:encode value="${page.values.observation}"/></textarea>
                    </label>
                    <p>&nbsp;</p></td>
            </tr>
            <tr>
                <td><p>Facts communicated to me by others:</p>
                    <textarea name="facts" id="facts" cols="118" rows="5"><carlos:encode value="${page.values.facts}"/></textarea>
                    <p>&nbsp;</p></td>
            </tr>
            <tr>
                <td><strong>The future Test</strong> (check one or more)</td>
            </tr>
            <tr>
                <td>I am of the opinion that the person is apparently suffering from mental disorder of a nature or
                    quality that likely will result in:
                </td>
            </tr>
            <tr>
                <td>
                    <label>
                        <input type="checkbox" name="harmHimself" id="harmHimself" ${page.checked('harmHimself')}/>
                    </label>
                    serious bodily harm to himself or herself,
                </td>
            </tr>
            <tr>
                <td>
                    <label>
                        <input type="checkbox" name="harmOthers" id="harmOthers" ${page.checked('harmOthers')}/>
                    </label>
                    serious bodily harm to another person,
                </td>
            </tr>
            <tr>
                <td>
                    <label>
                        <input type="checkbox" name="impairment" id="impairment" ${page.checked('impairment')}/>
                    </label>
                    serious physical impairment of himself or herself
                </td>
            </tr>
            <tr>
                <td><p>I base this opnion on the following information (you may, as appropriate in the circumstances,
                    rely on any combination of your own observations and information communicated to you by others.)</p>
                </td>
            </tr>
            <tr>
                <td><p>My own observastions:</p>
                    <label>
                        <textarea name="observation2" id="observation2" cols="118" rows="5"><carlos:encode value="${page.values.observation2}"/></textarea>
                    </label>
                    <p>&nbsp;</p></td>
            </tr>
            <tr>
                <td><p>Facts communicated by others:</p>
                    <label>
                        <textarea name="facts2" id="facts2" cols="118" rows="5"><carlos:encode value="${page.values.facts2}"/></textarea>
                    </label>
                    <p>&nbsp;</p></td>
            </tr>
        </table>
        <p>&nbsp;</p>
        <table width="100%" border="1">
            <tr>
                <th scope="col"><p>Box B - Section 15(1.1) of the Mental Health Act<br/>
                    Patients who are Incapable of Consenting to Treatment and Meet the Specified Criteria</p>
                    <p>Note: The patient must meet the criteria set out in each of the following conditions.</p></th>
            </tr>
            <tr>
                <td>I have reasonable cause to believe that the person:</td>
            </tr>
            <tr>
                <td>1. Has previously received treatment for mental disorder of an ongoing or recurring nature that,
                    when not treated, is of a nature or quality that likely will result in one or more of the following:
                    (please indicate one or more)
                </td>
            </tr>
            <tr>
                <td>
                    <label>
                        <input name="harmHimselfB" type="checkbox" id="harmHimselfB" ${page.checked('harmHimselfB')}/>
                    </label>
                    serious bodily harm to himself or herself,
                </td>
            </tr>
            <tr>
                <td>
                    <label>
                        <input type="checkbox" name="harmOthersB" id="harmOthersB" ${page.checked('harmOthersB')}/>
                    </label>
                    serious bodily harm to another person,
                </td>
            </tr>
            <tr>
                <td>
                    <label>
                        <input type="checkbox" name="deteriorationB" id="deteriorationB" ${page.checked('deteriorationB')}/>
                    </label>
                    substantial mental or physical deterioration of himself or herself, or
                </td>
            </tr>
            <tr>
                <td>
                    <label>
                        <input type="checkbox" name="impairmentB" id="impairmentB" ${page.checked('impairmentB')}/>
                    </label>
                    serious physical impairment of himself or herself;
                </td>
            </tr>
            <tr>
                <td>AND</td>
            </tr>
            <tr>
                <td>2. Has shown clinical improvement as a result of the treatment.</td>
            </tr>
            <tr>
                <td>AND</td>
            </tr>
            <tr>
                <td>I am of the opinion that the person,</td>
            </tr>
            <tr>
                <td>3. Is incapable, within the meaning of the <em>Health Care Consent Act, 1996</em>, of consenting to
                    his or her treatment in a psychiatric facility and the consent of his or her substitute
                    decision-maker has been obtained;
                </td>
            </tr>
            <tr>
                <td>AND</td>
            </tr>
            <tr>
                <td>4. Is apparently suffering from the same mental disorder as the one for which he or she previously
                    received treatment or from a mental disorder that is similar to the previous one;
                </td>
            </tr>
            <tr>
                <td>AND</td>
            </tr>
            <tr>
                <td>5. Given the person's history of mental disorder and current mental or physical condition, is likely
                    to: (choose one or more of the following)
                </td>
            </tr>
            <tr>
                <td>
                    <label>
                        <input type="checkbox" name="harmHimselfB2" id="harmHimselfB2" ${page.checked('harmHimselfB2')}/>
                    </label>
                    cause serious bodily harm to himself or herself, or
                </td>
            </tr>
            <tr>
                <td>
                    <label>
                        <input type="checkbox" name="harmOthersB2" id="harmOthersB2" ${page.checked('harmOthersB2')}/>
                    </label>
                    cause serious bodily harm to another person, or
                </td>
            </tr>
            <tr>
                <td>
                    <label>
                        <input type="checkbox" name="deteriorationB2" id="deteriorationB2" ${page.checked('deteriorationB2')}/>
                    </label>
                    suffer substantial mental or physical deterioration, or
                </td>
            </tr>
            <tr>
                <td>
                    <label>
                        <input type="checkbox" name="impairmentB2" id="impairmentB2" ${page.checked('impairmentB2')}/>
                    </label>
                    suffer serious physical impairment
                </td>
            </tr>
            <tr>
                <td height="44">I base this opinion on the following information (you may, as appropriate in the
                    circumstances, rely on any combination of your own observations and information communicated to you
                    by others.)
                </td>
            </tr>
            <tr>
                <td><p>My own observations:</p>
                    <label>
                        <textarea name="observationB" id="observationB" cols="118" rows="5"><carlos:encode value="${page.values.observationB}"/></textarea>
                    </label>
                    <p>&nbsp;</p></td>
            </tr>
            <tr>
                <td><p>Facts communicated by others:</p>
                    <label>
                        <textarea name="factsB" id="factsB" cols="118" rows="5"><carlos:encode value="${page.values.factsB}"/></textarea>
                    </label>
                    <p>&nbsp;</p></td>
            </tr>
        </table>
        <p>&nbsp;</p>
        <table width="100%" height="490" border="0">
            <tr>
                <td colspan="2" scope="col">I have made careful inquiry into all the facts necessary for me to form my
                    opinion as to the nature and quality of the person's mental disorder. I hereby make application for
                    a psychiatric assessment of the person named.
                </td>
            </tr>
            <tr>
                <td width="40%">Today's date<label>
                    <input name="todayDate" type="text" id="todayDate" size="20" maxlength="10"
                           value="<carlos:encode value="${page.values.todayDate}" context="htmlAttribute"/>"/>
                </label>
                </td>
                <td width="60%"><p>Today's time
                    <input name="todayTime" type="text" id="todayTime" size="20" maxlength="8"
                           value="<carlos:encode value="${page.values.todayTime}" context="htmlAttribute"/>"/>
                </p></td>
            </tr>
            <tr>
                <td colspan="2">Examining physician's signature (signature of physician)<label>
                    <input name="signature" type="text" id="signature" size="60" maxlength="60"
                           value="<carlos:encode value="${page.values.signature}" context="htmlAttribute"/>"/>
                </label>
                </td>
            </tr>
            <tr>
                <td colspan="2">This form authorizes, for a period of 7 days including the date of signature, the
                    apprehension of the person named and his or her detention in a psychiatirc facility for a maximum of
                    72 hours.
                </td>
            </tr>
            <tr>
                <td colspan="2"><strong>For Use at the Psychiatric Facility</strong></td>
            </tr>
            <tr>
                <td height="53" colspan="2">Once the period of detention at the psychiatric facility begins, the
                    attending physician should note the date and time this occurs and must promptly give the person a
                    Form 42.
                </td>
            </tr>
            <tr>
                <td height="42">Date and time detention commences
                    <input name="datetimeOfDetention" type="text" id="datetimeOfDetention" size="20" maxlength="20"
                           value="<carlos:encode value="${page.values.datetimeOfDetention}" context="htmlAttribute"/>"/>
                </td>
                <td height="42">Signature of physician
                    <input name="signature1" type="text" id="signature1" size="60" maxlength="60"
                           value="<carlos:encode value="${page.values.signature1}" context="htmlAttribute"/>"/>
                </td>
            </tr>
            <tr>
                <td height="42">Date and time Form42 Delivered &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;<label>
                    <input name="datetimeOfDelivered" type="text" id="datetimeOfDelivered" size="20" maxlength="20"
                           value="<carlos:encode value="${page.values.datetimeOfDelivered}" context="htmlAttribute"/>"/>
                </label>
                </td>
                <td>Signature of physician<label>
                    <input name="signature2" type="text" id="signature2" size="60" maxlength="60"
                           value="<carlos:encode value="${page.values.signature2}" context="htmlAttribute"/>"/>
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
