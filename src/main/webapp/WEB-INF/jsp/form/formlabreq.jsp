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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8">
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>Laboratory Requisition</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/labReqStyle.css" media="screen"/>
        <carlos:stylesheet href="/form/print.css" media="print"/>
        <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosLabReqForm.js" defer="defer"/>
    </head>

    <body style="page: doublepage; page-break-after: right">
    <c:if test="${not empty page.warnings}">
        <div role="alert" class="alert alert-warning">
            <strong>Review the requested tests before signing.</strong>
            <ul>
                <c:forEach var="warning" items="${page.warnings}">
                    <li><carlos:encode value="${warning}" context="html"/></li>
                </c:forEach>
            </ul>
        </div>
    </c:if>
    <c:if test="${page.birthDateMissing}">
        <div role="alert" class="alert alert-warning"><strong><fmt:message key="encounter.form.labreq.birthDateMissing"/></strong></div>
    </c:if>
    <fmt:message key="global.msgWannaSave" var="msgWannaSave"/>
    <fmt:message key="global.msgSaveExit" var="msgSaveExit"/>
    <fmt:message key="global.msgInvalidDatePrefix" var="msgInvalidDate"/>
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post" data-start="labreq"
          data-form-edition="LabReq"
          data-msg-wanna-save="${carlos:forHtmlAttribute(msgWannaSave)}"
          data-msg-save-exit="${carlos:forHtmlAttribute(msgSaveExit)}"
          data-msg-invalid-date="${carlos:forHtmlAttribute(msgInvalidDate)}">

        <input type="hidden" name="demographic_no"
               value="<carlos:encode value="${page.values.getOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="patientLastName"
               value="<carlos:encode value="${page.patientLastName}" context="htmlAttribute"/>"/>
        <input type="hidden" name="patientFirstName"
               value="<carlos:encode value="${page.patientFirstName}" context="htmlAttribute"/>"/>
        <input type="hidden" name="patientBirthYear"
               value="<carlos:encode value="${page.patientBirthYear}" context="htmlAttribute"/>"/>
        <input type="hidden" name="patientBirthMth"
               value="<carlos:encode value="${page.patientBirthMth}" context="htmlAttribute"/>"/>
        <input type="hidden" name="patientBirthDay"
               value="<carlos:encode value="${page.patientBirthDay}" context="htmlAttribute"/>"/>
        <input type="hidden" name="ID"
               value="<carlos:encode value="${page.values.getOrDefault('ID', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="provider_no"
               value="<carlos:encode value="${page.provNo}" context="htmlAttribute"/>"/>
        <input type="hidden" name="formCreated"
               value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
        <input type="hidden" name="form_class" value="LabReq"/>
        <input type="hidden" name="form_link" value="<carlos:encode value="${page.link}" context="htmlAttribute"/>"/>
        <input type="hidden" name="provNo"
               value="<carlos:encode value="${page.provNo}" context="htmlAttribute"/>"/>
        <input type="hidden" name="submit" value="exit"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>

        <table class="Head hidePrint">
            <tr>
                <td nowrap="true">
                    <c:if test="${!page.readOnly}"> <input type="submit" value="<fmt:message key='global.save'/>"
                                                  data-on-click="labreq.save"/> <input type="submit"
                                                                                                 value="<fmt:message key='global.saveExit'/>"
                                                                                                 data-on-click="labreq.save-exit"/> </c:if>
                    <input type="submit" value="<fmt:message key='global.btnExit'/>"
                           data-on-click="labreq.exit"/> <input type="submit"
                                                                          value="Print Pdf"
                                                                          data-on-click="labreq.print-pdf"/>
                </td>
            </tr>
        </table>

        <!-- class="TableWithBorder" -->
        <table class="outerTable" width="100%">
            <tr>
                <td>
                    <table width="100%">
                        <tr>
                            <td class="title" colspan="3" nowrap="true">LABORATORY
                                REQUISITION
                            </td>
                        </tr>
                        <tr>
                            <td colspan="3" nowrap="true">Requisitioning
                                Physician/Practitioner:<br>
                                <input type="hidden" style="width: 100%" name="provName"
                                       value="<carlos:encode value="${page.values.provName}" context="htmlAttribute"/>"/> <input
                                        type="hidden" style="width: 100%" name="reqProvName"
                                        value="<carlos:encode value="${page.values.reqProvName}" context="htmlAttribute"/>"/> <carlos:encode value="${page.values.reqProvName}" context="html"/>&nbsp;<br>
                                    <%-- Dr. Hunter wants the form to say "Physician" instead of "Family Physician".  This is a quick and dirty hack to make it work.  This
                     should really be rewritten more elegantly at some later point in time. --%>
                                <br><carlos:encode value="${page.familyPhysicianLabel}" context="html"/>
                                <br>
                                <carlos:encode value="${page.values.provName}" context="html"/>&nbsp;<br>
                                <input type="hidden" style="width: 100%" name="clinicName"
                                       value="<carlos:encode value="${page.values.clinicName}" context="htmlAttribute"/>"/> <carlos:encode value="${page.values.clinicName}" context="html"/>&nbsp;<br>
                                <input type="hidden" style="width: 100%" name="clinicAddress"
                                       value="<carlos:encode value="${page.values.clinicAddress}" context="htmlAttribute"/>"/> <carlos:encode value="${page.values.clinicAddress}" context="html"/>&nbsp;<br>
                                <input type="hidden" style="width: 100%" name="clinicCity"
                                       value="<carlos:encode value="${page.values.clinicCity}" context="htmlAttribute"/>"/> <carlos:encode value="${page.values.clinicCity}" context="html"/>
                                ,<carlos:encode value="${page.values.clinicProvince}" context="html"/><br>
                                <input type="hidden" style="width: 100%" name="clinicPC"
                                       value="<carlos:encode value="${page.values.clinicPC}" context="htmlAttribute"/>"/> <carlos:encode value="${page.values.clinicPC}" context="html"/>&nbsp;<br>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <table width="100%" border="1"
                                       style="border-right: 0; border-bottom: 0;" cellspacing="0">
                                    <tr>
                                        <td colspan="3">Physician/Practitioner Number<br>
                                            <input type="hidden" name="practitionerNo"
                                                   value="<carlos:encode value="${page.values.practitionerNo}" context="htmlAttribute"/>"/> <carlos:encode value="${page.values.practitionerNo}" context="html"/>&nbsp;
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <table>
                                                <tr>
                                                    <td nowrap="true" valign="top">Check one:</td>
                                                    <td><input type="checkbox" name="ohip"
                                                            ${page.checked('ohip')} /><br>
                                                        <input type="checkbox" name="thirdParty"
                                                                ${page.checked('thirdParty')} /><br>
                                                        <input type="checkbox" name="wcb"
                                                                ${page.checked('wcb')} /><br>
                                                    </td>
                                                    <td nowrap="true">OHIP/Insured<br>
                                                        Third Party/Uninsured<br>
                                                        WCB
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="3">Additional Clinical Information<br>
                                            <textarea name="aci"
                                                      style="width: 100%; height: 59px;">
<carlos:encode value="${page.additionalInfo}" context="html"/></textarea>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>
                </td>
                <td width="100%">
                    <table width="100%" cellspacing="0" border="1"
                           style="border-bottom: 0;">
                        <tr>
                            <td class="lab" valign="top">Laboratory Number <br>
                                <br>
                                <br>
                                <br>
                                <br>
                            </td>
                            <td class="lab" colspan="2" rowspan="2" valign="top" width="65%">
                                Laboratory Name and Address
                            </td>
                        </tr>
                        <tr>
                            <td class="lab" valign="top">Total Fee <br>
                                <br>
                                <br>
                                <br>
                            </td>
                        </tr>
                        <tr>
                            <td class="lab" valign="top">Laboratory Accounting Number<br>
                                <br>
                            </td>
                            <td class="lab" valign="top">Service Date (yyyy/mm/dd)</td>
                            <td class="lab" valign="top">Ref. Lab.</td>
                        </tr>
                        <tr>
                            <td colspan="3">
                                <table width="100%">
                                    <tr>
                                        <td width="33%"><input type="hidden" style="width: 90%"
                                                               name="patientName"
                                                               value="<carlos:encode value="${page.values.patientName}" context="htmlAttribute"/>"/> <carlos:encode value="${page.values.patientName}" context="html"/>&nbsp;
                                        </td>
                                        <td>Health Number:</td>
                                        <td><input type="hidden" name="healthNumber" size="10"
                                                   value="<carlos:encode value="${page.values.healthNumber}" context="htmlAttribute"/>"/> <carlos:encode value="${page.values.healthNumber}" context="html"/>&nbsp;
                                        </td>
                                        <td>Province:</td>
                                        <td><input type="hidden" name="province" size="12"
                                                   value="<carlos:encode value="${page.values.province}" context="htmlAttribute"/>"/> <carlos:encode value="${page.values.province}" context="html"/>&nbsp;
                                        </td>
                                    </tr>
                                    <tr>
                                        <td><input type="hidden" style="width: 90%"
                                                   name="patientAddress"
                                                   value="<carlos:encode value="${page.values.patientAddress}" context="htmlAttribute"/>"/> <carlos:encode value="${page.values.patientAddress}" context="html"/>
                                        </td>
                                        <td>Version:</td>
                                        <td><input type="hidden" name="version" size="10"
                                                   value="<carlos:encode value="${page.values.version}" context="htmlAttribute"/>"/> <carlos:encode value="${page.values.version}" context="html"/>
                                        </td>
                                        <td>Other Registration Number:</td>
                                        <td><input type="text" name="orn" size="12"
                                                   value="<carlos:encode value="${page.values.orn}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <td><input type="hidden" style="width: 90%"
                                               name="patientCity"
                                               value="<carlos:encode value="${page.values.patientCity}" context="htmlAttribute"/>"/> <carlos:encode value="${page.values.patientCity}" context="html"/>
                                    </td>
                                    <td>Date of Birth:</td>
                                    <td><input type="hidden" name="birthDate" size="10"
                                               value="<carlos:encode value="${page.values.birthDate}" context="htmlAttribute"/>"/> <carlos:encode value="${page.values.birthDate}" context="html"/>
                                    </td>
                                    <td>Phone Number:</td>
                                    <td><input type="hidden" name="phoneNumber" size="12"
                                               value="<carlos:encode value="${page.values.phoneNumber}" context="htmlAttribute"/>"/> <carlos:encode value="${page.values.phoneNumber}" context="html"/>
                                    </td>
                        </tr>
                        <td><input type="hidden" style="width: 90%" name="patientPC"
                                   value="<carlos:encode value="${page.values.patientPC}" context="htmlAttribute"/>"/> <carlos:encode value="${page.values.patientPC}" context="html"/>
                        </td>
                        <td>Payment Program:</td>
                        <td><input type="text" name="paymentProgram" size="10"
                                   value="<carlos:encode value="${page.values.paymentProgram}" context="htmlAttribute"/>"/></td>
                        <td>Sex:</td>
                        <td><input type="hidden" name="sex" size="12"
                                   value="<carlos:encode value="${page.values.sex}" context="htmlAttribute"/>"/> <carlos:encode value="${page.values.sex}" context="html"/>
                        </td>
            </tr>
        </table>
        </td>
        </tr>
        </table>
        </td>
        </tr>
        <tr>
            <td colspan="2">
                <table class="test" width="100%" border="1" cellspacing="0">
                    <tr>
                        <td width="33%">
                            <table border="1"
                                   style="border-top: 0; border-left: 0; border-right: 0; border-bottom: 0;"
                                   cellspacing="0">
                                <tr class="testType">
                                    <td style="border-right: 0;">&nbsp;</td>
                                    <td style="border-left: 0; width: 100%;"><a>Biochemistry</a>
                                    </td>
                                    <td class="code" nowrap="true">LAB CODE</td>
                                    <td class="code" nowrap="true">FEE CODE</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="b_glucose"
                                            ${page.checked('b_glucose')} /></td>
                                    <td>Glucose</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="b_creatine"
                                            ${page.checked('b_creatine')} /></td>
                                    <td>Creatinine</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="b_uricAcid"
                                            ${page.checked('b_uricAcid')} /></td>
                                    <td>Uric Acid</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="b_sodium"
                                            ${page.checked('b_sodium')} /></td>
                                    <td>Sodium</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="b_potassium"
                                            ${page.checked('b_potassium')} /></td>
                                    <td>Potassium</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="b_chloride"
                                            ${page.checked('b_chloride')} /></td>
                                    <td>Chloride</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="b_ast"
                                            ${page.checked('b_ast')} /></td>
                                    <td>AST (SGOT)</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="b_alkPhosphate"
                                            ${page.checked('b_alkPhosphate')} /></td>
                                    <td>Alk. Phosphate</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="b_bilirubin"
                                            ${page.checked('b_bilirubin')} /></td>
                                    <td>Bilirubin</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="b_cholesterol"
                                            ${page.checked('b_cholesterol')} /></td>
                                    <td>Cholesterol</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="b_triglyceride"
                                            ${page.checked('b_triglyceride')} /></td>
                                    <td>Triglyceride</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="b_urinalysis"
                                            ${page.checked('b_urinalysis')} /></td>
                                    <td nowrap="true">Urinalysis (chemical)</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td colspan="4">
                                        <table width="100%">
                                            <tr>
                                                <td colspan="4">Viral Hepatitis (check <u>one</u> only)</td>
                                            </tr>
                                            <tr>
                                                <td><input type="checkbox" name="v_acuteHepatitis"
                                                        ${page.checked('v_acuteHepatitis')} /></td>
                                                <td colspan="3">Acute hepatitis</td>
                                            </tr>
                                            <tr>
                                                <td><input type="checkbox" name="v_chronicHepatitis"
                                                        ${page.checked('v_chronicHepatitis')} /></td>
                                                <td colspan="3">Chronic hepatitis</td>
                                            </tr>
                                            <tr>
                                                <td><input type="checkbox" name="v_immune"
                                                        ${page.checked('v_immune')} /></td>
                                                <td colspan="3">Immune status / prev. exposure</td>
                                            <tr>
                                                <td colspan="2">Specify:</td>
                                                <td>Hepatitis A</td>
                                                <td><input type="text" name="v_hepA"
                                                           value="<carlos:encode value="${page.values.v_hepA}" context="htmlAttribute"/>"
                                                           style="width: 100%;"/></td>
                                            </tr>
                                            <tr>
                                                <td colspan="2">&nbsp;</td>
                                                <td>Hepatitis B</td>
                                                <td><input type="text" name="v_hepB"
                                                           value="<carlos:encode value="${page.values.v_hepB}" context="htmlAttribute"/>"
                                                           style="width: 100%;"/></td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>
                                <tr>
                                    <td colspan="4">
                                        <table>
                                            <tr>
                                                <td colspan="2">"I certify the tests ordered are not for
                                                    registered in or out patients of a hospital".<br>
                                                    <br>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td>Signature</td>
                                                <td>Date</td>
                                            </tr>
                                            <tr>
                                                <td>_________________</td>
                                                <td><input type="text" name="formDate" size="10"
                                                           value="<carlos:encode value="${page.values.formDate}" context="htmlAttribute"/>"/></td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>
                            </table>
                        </td>
                        <td width="33%">
                            <table border="1"
                                   style="border-top: 0; border-left: 0; border-right: 0; border-bottom: 0;"
                                   cellspacing="0">
                                <tr class="testType">
                                    <td style="border-right: 0;">&nbsp;</td>
                                    <td style="border-left: 0; width: 100%;"><a>Hematology</a></td>
                                    <td class="code" nowrap="true">LAB CODE</td>
                                    <td class="code" nowrap="true">FEE CODE</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="h_bloodFilmExam"
                                            ${page.checked('h_bloodFilmExam')} /></td>
                                    <td nowrap="true">Blood Film Exam</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="h_hemoglobin"
                                            ${page.checked('h_hemoglobin')} /></td>
                                    <td nowrap="true">Hemoglobin</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="h_wcbCount"
                                            ${page.checked('h_wcbCount')} /></td>
                                    <td nowrap="true">W.C.B. count</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="h_hematocrit"
                                            ${page.checked('h_hematocrit')} /></td>
                                    <td nowrap="true">Hematocrit</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="h_prothrombTime"
                                            ${page.checked('h_prothrombTime')} /></td>
                                    <td nowrap="true">Prothromb. time</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="h_otherC"
                                            ${page.checked('h_otherC')} /></td>
                                    <td style="padding-bottom: 1px"><input type="text"
                                                                           name="h_other"
                                                                           value="<carlos:encode value="${page.values.h_other}" context="htmlAttribute"/>"/>
                                    </td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr class="testType">
                                    <td style="border-right: 0;">&nbsp;</td>
                                    <td colspan="3" style="border-left: 0; width: 100%;"><a>Immunology</a>
                                    </td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="i_pregnancyTest"
                                            ${page.checked('i_pregnancyTest')} /></td>
                                    <td nowrap="true">Pregnancy Test</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="i_heterophile"
                                            ${page.checked('i_heterophile')} /></td>
                                    <td>Heterophile antibodies screen</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="i_rubella"
                                            ${page.checked('i_rubella')} /></td>
                                    <td nowrap="true">Rubella</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="i_prenatal"
                                            ${page.checked('i_prenatal')} /></td>
                                    <td>Prenatal: <small>ABO, RhD, anitbody screen
                                        (titre and ident. if positive</small></td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="i_repeatPrenatal"
                                            ${page.checked('i_repeatPrenatal')} /></td>
                                    <td>Repeat Prenatal antibodies</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="i_prenatalHepatitisB"
                                            ${page.checked('i_prenatalHepatitisB')} /></td>
                                    <td nowrap="true">Prenatal Hepatitis B</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="i_vdrl"
                                            ${page.checked('i_vdrl')} /></td>
                                    <td nowrap="true">VDRL</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="i_otherC"
                                            ${page.checked('i_otherC')} /></td>
                                    <td style="padding-bottom: 1px"><input type="text"
                                                                           name="i_other"
                                                                           value="<carlos:encode value="${page.values.i_other}" context="htmlAttribute"/>"/>
                                    </td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr class="testType">
                                    <td style="border-right: 0;">&nbsp;</td>
                                    <td colspan="3" style="border-left: 0; width: 100%;"><a>Microbiology</a>
                                        Sensitivities if warranted
                                    </td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="m_cervicalVaginal"
                                            ${page.checked('m_cervicalVaginal')} /></td>
                                    <td nowrap="true">Cervical, vaginal</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="m_sputum"
                                            ${page.checked('m_sputum')} /></td>
                                    <td nowrap="true">Sputum</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="m_throat"
                                            ${page.checked('m_throat')} /></td>
                                    <td nowrap="true">Throat</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="m_urine"
                                            ${page.checked('m_urine')} /></td>
                                    <td nowrap="true">Urine</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="m_stoolCulture"
                                            ${page.checked('m_stoolCulture')} /></td>
                                    <td nowrap="true">Stool culture</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td valign="top"><input type="checkbox" name="m_otherSwabs"
                                            ${page.checked('m_otherSwabs')} /></td>
                                    <td nowrap="true" style="padding-bottom: 2px"><input
                                            type="text" style="width: 100%;" name="m_other"
                                            value="<carlos:encode value="${page.values.m_other}" context="htmlAttribute"/>"/></td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                            </table>
                        </td>
                        <td width="33%">
                            <table border="1"
                                   style="border-top: 0; border-left: 0; border-right: 0; border-bottom: 0;"
                                   cellspacing="0">
                                <tr class="testType">
                                    <td><a>Other test, one per line</a> (please use terminology
                                        of the Schedule of Benefits)
                                    </td>
                                    <td class="code">LAB CODE</td>
                                    <td class="code">FEE CODE</td>
                                    <td class="code">NO OF SERV</td>
                                </tr>
                                <tr>
                                    <td rowspan="9"><textarea name="otherTest"
                                                              style="width: 100%; height: 159px; overflow: auto;">
<carlos:encode value="${page.values.otherTest}" context="html"/></textarea>
                                    </td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr class="testType">
                                    <td colspan="4"><a>Laboratory use only</a></td>
                                </tr>
                                <tr>
                                    <td>Documentation Fee</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>Gyn. Specimen (Pap Smear)</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td style="padding-bottom: 1px;">&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                    <td>&nbsp;</td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        </table>

        <table class="Head hidePrint">
            <tr>
                <td nowrap="true">
                    <c:if test="${!page.readOnly}"> <input type="submit" value="<fmt:message key='global.save'/>"
                                                  data-on-click="labreq.save"/> <input type="submit"
                                                                                                 value="<fmt:message key='global.saveExit'/>"
                                                                                                 data-on-click="labreq.save-exit"/> </c:if>
                    <input type="submit" value="<fmt:message key='global.btnExit'/>"
                           data-on-click="labreq.exit"/> <input type="submit"
                                                                          value="Print Pdf"
                                                                          data-on-click="labreq.print-pdf"/>
                </td>
            </tr>
        </table>

    </form>
    </body>
</html>
