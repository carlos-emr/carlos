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
        <carlos:stylesheet href="/form/labReq07Style.css" media="screen"/>
        <carlos:stylesheet href="/form/print.css" media="print"/>
        <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosLabReqForm.js" defer="defer"/>
    </head>

    <body style="page: doublepage; page-break-after: right">
    <c:if test="${page.showPhoWarning}">
        <div class="alert alert-warning hidePrint" role="alert">
            Use <a href="https://www.publichealthontario.ca/en/Laboratory-Services/Test-Requisitions" target="_blank" rel="noopener noreferrer">Public Health Ontario forms</a>
            for HIV (HIV Serology and PCR Test Requisition) and syphilis (General Test Requisition).
        </div>
    </c:if>
    <c:if test="${not empty page.warnings}">
        <c:choose>
            <c:when test="${page.coverageConflict}">
                <div role="alert" class="alert alert-danger" data-lab-coverage-conflict="true">
                    <strong>Saving and printing are blocked until payment coverage is resolved.</strong>
                    <p>Uncheck one payment option per test before saving or printing, even when editing unrelated fields.</p>
                    <ul>
                        <c:forEach var="warning" items="${page.warnings}">
                            <li><carlos:encode value="${warning}" context="html"/></li>
                        </c:forEach>
                    </ul>
                </div>
            </c:when>
            <c:otherwise>
                <div role="alert" class="alert alert-warning">
                    <strong>Review the requested tests before signing.</strong>
                    <ul>
                        <c:forEach var="warning" items="${page.warnings}">
                            <li><carlos:encode value="${warning}" context="html"/></li>
                        </c:forEach>
                    </ul>
                </div>
            </c:otherwise>
        </c:choose>
    </c:if>
    <c:if test="${page.birthDateMissing}">
        <div role="alert" class="alert alert-warning"><strong><fmt:message key="encounter.form.labreq.birthDateMissing"/></strong></div>
    </c:if>
    <fmt:message key="global.msgWannaSave" var="msgWannaSave"/>
    <fmt:message key="global.msgSaveExit" var="msgSaveExit"/>
    <fmt:message key="global.msgInvalidDatePrefix" var="msgInvalidDate"/>
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post" data-start="labreq"
          data-form-edition="LabReq10"
          data-msg-wanna-save="${carlos:forHtmlAttribute(msgWannaSave)}"
          data-msg-save-exit="${carlos:forHtmlAttribute(msgSaveExit)}"
          data-msg-invalid-date="${carlos:forHtmlAttribute(msgInvalidDate)}"
          data-letterhead="${carlos:forJsonAttribute(page.letterhead)}">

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
        <input type="hidden" name="form_class" value="LabReq10"/>
        <input type="hidden" name="form_link" value="<carlos:encode value="${page.link}" context="htmlAttribute"/>"/>
        <input type="hidden" name="provNo"
               value="<carlos:encode value="${page.provNo}" context="htmlAttribute"/>"/>
        <input type="hidden" name="submit" value="exit"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
        <table class="Head hidePrint">
            <tr>
                <td nowrap="true">
                    <c:if test="${!page.readOnly}">
                    <input type="submit" value="<fmt:message key="global.save"/>" data-on-click="labreq.save"/>
                    <input type="submit" value="<fmt:message key="global.saveExit"/>" data-on-click="labreq.save-exit"/>
                    </c:if>
                    <input type="submit" value="<fmt:message key="global.btnExit"/>" data-on-click="labreq.exit"/>
                    <input type="submit" value="Print Pdf" data-on-click="labreq.print-pdf"/>

                    <select name="letterhead" id="letterhead" data-on-change="labreq.letterhead">
                        <option value="-1"><carlos:encode value="${page.defaultClinic.name}" context="html"/></option>
                        <c:forEach var="opt" items="${page.letterheadOptions}">
                            <option value="${carlos:forHtmlAttribute(opt.value)}" ${opt.selected ? 'selected="selected"' : ''}><carlos:encode value="${opt.label}" context="html"/></option>
                        </c:forEach>
                    </select>

                </td>
            </tr>
        </table>

        <!-- class="TableWithBorder" -->
        <table class="outerTable" width="100%">
            <tr>
                <td width="30%" class="outerTable">


                    <table width="100%" class="topTable">
                        <tr>
                            <td class="title" colspan="3" nowrap="nowrap">LABORATORY REQUISITION</td>
                        </tr>
                        <tr>
                            <td colspan="3" nowrap="nowrap">Requisitioning
                                Physician/Practitioner:<br>
                                <input type="hidden" style="width: 100%" name="provName"
                                       value="<carlos:encode value="${page.values.provName}" context="htmlAttribute"/>"/> <input
                                        type="hidden" style="width: 100%" name="reqProvName"
                                        value="<carlos:encode value="${page.values.reqProvName}" context="htmlAttribute"/>"/> <carlos:encode value="${page.values.reqProvName}" context="html"/>&nbsp;<br>
                                    <%-- Dr. Hunter wants the form to say "Physician" instead of "Family Physician".  This is a quick and dirty hack to make it work.  This
                     should really be rewritten more elegantly at some later point in time. --%>

                                <c:if test="${page.showFamilyPhysician}"><carlos:encode value="${page.familyPhysicianLabel}" context="html"/><br><carlos:encode value="${page.values.provName}" context="html"/>&nbsp;<br></c:if>

                                <input type="hidden" style="width: 100%" name="clinicName"
                                       value="<carlos:encode value="${page.values.clinicName}" context="htmlAttribute"/>"/><span
                                        id="clinicName"><carlos:encode value="${page.values.clinicName}" context="html"/></span><br>
                                <input type="hidden" style="width: 100%" name="clinicAddress"
                                       value="<carlos:encode value="${page.values.clinicAddress}" context="htmlAttribute"/>"/> <span
                                        id="clinicAddress"><carlos:encode value="${page.values.clinicAddress}" context="html"/></span><br>
                                <input type="hidden" style="width: 100%" name="clinicCity"
                                       value="<carlos:encode value="${page.values.clinicCity}" context="htmlAttribute"/>"/><span
                                        id="clinicCity"> <carlos:encode value="${page.values.clinicCity}" context="html"/>,<carlos:encode value="${page.values.clinicProvince}" context="html"/></span><br>
                                <input type="hidden" style="width: 100%" name="clinicPC"
                                       value="<carlos:encode value="${page.values.clinicPC}" context="htmlAttribute"/>"/><span
                                        id="clinicPC"> <carlos:encode value="${page.values.clinicPC}" context="html"/></span><br>
                            </td>
                        </tr>
                        <tr>
                            <td class="borderGrayTopBottom" style="border-bottom: 0px;"><font
                                    class="subHeading">Physician/Practitioner Number</font><br>
                                <input type="hidden" name="practitionerNo"
                                       value="<carlos:encode value="${page.values.practitionerNo}" context="htmlAttribute"/>"/>
                                <center><carlos:encode value="${page.values.practitionerNo}" context="html"/>&nbsp;</center>
                            </td>
                        </tr>
                        <tr>
                            <td class="borderBlackTopBottom"><b><font
                                    class="subHeading">Check one:</font></b></br>
                                <font style="font-size: 10px;">
                                    <div style="margin-left: 10px;"><input type="checkbox"
                                                                           name="ohip" ${page.checked('ohip')} /><b>OHIP/Insured</b>&nbsp;
                                        &nbsp; <input type="checkbox" name="thirdParty"
                                                ${page.checked('thirdParty')} /><b>Third
                                            Party/Uninsured</b><br>
                                        <input type="checkbox" name="wcb" ${page.checked('wcb')} /><b>WCB</b><br>
                                    </div>
                                </font></td>
                        </tr>
                        <tr>
                            <td class="borderGrayTopBottom" style="border-top: 0px;"><font
                                    class="subHeading">Additional Clinical Information <i
                                    style="font-size: -1;">(e.g. diagnosis)</i></font><br>
                                <textarea name="aci" style="width: 100%; height: 59px;"
                                          tabindex="1">
<carlos:encode value="${page.additionalInfo}" context="html"/></textarea></td>
                        </tr>
                        <tr>
                            <td style="height: 15px; vertical-align: top;"><font
                                    class="subHeading"><input type="checkbox"
                                                              name="copy2clinician" ${page.checked('copy2clinician')} />Copy
                                to: Clinician/Practitioner</font><br/>
                                <table width="100%">
                                    <tr>
                                        <td style="color:grey;">Last Name</td>
                                        <td style="color:grey;">First Name</td>
                                    </tr>
                                    <tr>
                                        <td><input type="text" name="copyLname"
                                                   value="<carlos:encode value="${page.values.copyLname}" context="htmlAttribute"/>"></td>
                                        <td><input type="text" name="copyFname"
                                                   value="<carlos:encode value="${page.values.copyFname}" context="htmlAttribute"/>"></td>
                                    </tr>
                                    <tr>
                                        <td style="color:grey;">Address</td>
                                        <td style="color:grey;">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="2"><textarea name="copyAddress"
                                                                  style="width:100%;">
<carlos:encode value="${page.values.copyAddress}" context="html"/></textarea>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>
                </td>


                <td width="70%" class="outerTable">


                    <table width="100%" class="topTable">
                        <tr>
                            <td class="labArea" style="vertical-align: top; height: 154px;"
                                colspan="3"><b><i><font class="subHeading">Laboratory
                                Use Only:</font></i></b></br>
                            </td>
                        </tr>
                        <tr>
                            <td class="borderGray"
                                style="border-left: 0; height: 33px; vertical-align: top; border-bottom: 1px solid black;">
                                <font class="subHeading">Clinician/Practitioner's Contact
                                    Number for Urgent Results</font> <input type="text"
                                                                            style="margin-left: 10px; font-size: 10px; width: 200px;"
                                                                            tabindex="2" name="clinicianContactUrgent"
                                                                            value="<carlos:encode value="${page.values.clinicianContactUrgent}" context="htmlAttribute"/>"/>
                            </td>
                            <td class="labArea borderGray"
                                style="border-right: 0; border-left: 0; border-bottom: 1px solid black; vertical-align: top; width: 200px;">
                                <font
                                        class="subHeading">Service Date (yyyy/mm/dd)</font></td>
                        </tr>
                        <tr>
                            <td colspan="2">
                                <table width="100%">
                                    <tr>
                                        <td class="borderGrayBottomRight"><font class="subHeading">Patient's
                                            Name:</font><br/>
                                            <input type="hidden" style="width: 90%" name="patientName"
                                                   value="<carlos:encode value="${page.values.patientName}" context="htmlAttribute"/>"/> <carlos:encode value="${page.values.patientName}" context="html"/>&nbsp;
                                        </td>
                                        <td class="borderGrayBottomRight" style="width: 200px;"><font
                                                class="subHeading">Health Number:</font><br/>
                                            <input type="hidden" name="healthNumber" size="10"
                                                   value="<carlos:encode value="${page.values.healthNumber}" context="htmlAttribute"/>"/>
                                            <center><carlos:encode value="${page.values.healthNumber}" context="html"/>&nbsp;</center>
                                        </td>
                                        <td class="borderGrayBottomRight" style="width: 20px;"><font
                                                class="subHeading">Version:</font><br/>
                                            <input type="hidden" name="version" size="10"
                                                   value="<carlos:encode value="${page.values.version}" context="htmlAttribute"/>"/>
                                            <center><carlos:encode value="${page.values.version}" context="html"/>
                                            </center>
                                        </td>
                                        <td class="borderGrayBottomRight"
                                            style="border-right: 0px; width: 50px;"><font
                                                class="subHeading">HC Type:</font><br/>
                                            <input type="hidden" name="hcType" size="12"
                                                   value="<carlos:encode value="${page.values.hcType}" context="htmlAttribute"/>"/>
                                            <center><carlos:encode value="${page.values.hcType}" context="html"/>&nbsp;</center>
                                        </td>
                                    </tr>
                                </table>
                                <table width="100%">
                                    <tr>
                                        <td class="borderGrayBottomRight"><font class="subHeading">Patient's
                                            Address:</font><br/>
                                            <input type="hidden" style="width: 90%" name="patientAddress"
                                                   value="<carlos:encode value="${page.values.patientAddress}" context="htmlAttribute"/>"/> <carlos:encode value="${page.values.patientAddress}" context="html"/>
                                        </td>
                                        <td class="borderGrayBottomRight" style="width: 100px;"><font
                                                class="subHeading">City:</font><br/>
                                            <input type="hidden" style="width: 90%" name="patientCity"
                                                   value="<carlos:encode value="${page.values.patientCity}" context="htmlAttribute"/>"/>
                                            <center><carlos:encode value="${page.values.patientCity}" context="html"/>
                                            </center>
                                        </td>
                                        <td class="borderGrayBottomRight"
                                            style="width: 130px;"><font
                                                class="subHeading">Postal Code:</font><br/>
                                            <input type="hidden" style="width: 90%" name="patientPC"
                                                   value="<carlos:encode value="${page.values.patientPC}" context="htmlAttribute"/>"/> <carlos:encode value="${page.values.patientPC}" context="html"/>
                                        </td>
                                        
                                        <td class="borderGrayBottomRight"
                                            style="border-right: 0px; width: 130px;"><font
                                                class="subHeading"><fmt:message key='encounter.form.labreq.patientChartNo'/></font><br/>
                                            <input type="hidden" style="width: 90%" name="patientChartNo"
                                                   value="<carlos:encode value="${page.chartNoHiddenValue}" context="htmlAttribute"/>"/> <carlos:encode value="${page.values.patientChartNo}" context="html"/>
                                        </td>
                                    </tr>
                                </table>
                                <table width="100%">
                                    <tr>
                                        <td class="borderGrayBottomRight" style="width: 80px;"><font
                                                class="subHeading">Date of Birth:</font><br/>
                                            <input type="hidden" name="birthDate" size="10"
                                                   value="<carlos:encode value="${page.values.birthDate}" context="htmlAttribute"/>"/>
                                            <center><carlos:encode value="${page.values.birthDate}" context="html"/>
                                            </center>
                                        </td>
                                        <td class="borderGrayBottomRight" style="width: 120px"><font
                                                class="subHeading">Other Provincial Registration Number:</font><br/>
                                            <input type="text" name="oprn" tabindex="3"
                                                   value="<carlos:encode value="${page.values.oprn}" context="htmlAttribute"/>"
                                                   style="font-size: 10px; margin-left: 10px;"/></td>
                                        <td class="borderGrayBottomRight" style="width: 70px;"><font
                                                class="subHeading">Sex:</font><br/>
                                            <input type="hidden" name="sex" size="12"
                                                   value="<carlos:encode value="${page.values.sex}" context="htmlAttribute"/>"/>
                                            <input type="hidden" name="male" size="12"
                                                   value="<carlos:encode value="${page.values.male}" context="htmlAttribute"/>"/>
                                            <input type="hidden" name="female" size="12"
                                                   value="<carlos:encode value="${page.values.female}" context="htmlAttribute"/>"/>
                                            <center><carlos:encode value="${page.values.sex}" context="html"/>
                                            </center>
                                        </td>
                                        <td class="borderGrayBottomRight"
                                            style="width: 80px; border-right: 0px;"><font
                                                class="subHeading">Phone Number:</font><br/>
                                            <input type="hidden" name="phoneNumber" size="12"
                                                   value="<carlos:encode value="${page.values.phoneNumber}" context="htmlAttribute"/>"/>
                                            <center><carlos:encode value="${page.values.phoneNumber}" context="html"/>
                                            </center>
                                        </td>
                                    </tr>
                                </table>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td class="outerTable" colspan="2"><b><i>Note: Separate
                    requisitions are required for cytology, histology / pathology and
                    tests performed by Public Health Laboratory</i></b></td>
            </tr>
            <tr>
                <td colspan="2">
                    <table class="bottomTable" width="100%">
                        <tr>
                            <td width="40%" class="bottomTableTd" rowspan="2">


                                <table class="bottomInnerTable">
                                    <tr>
                                        <th class="checkboxTd">X</th>
                                        <th class="checkboxLabelTd" colspan="2">Biochemistry</th>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd"><input type="checkbox"
                                                                      name="b_glucose" ${page.checked('b_glucose')}>
                                        </td>
                                        <td class="checkboxLabelTd" colspan="2">Glucose &nbsp;
                                            &nbsp; &nbsp; <input type="checkbox" name="b_glucose_random"
                                                    ${page.checked('b_glucose_random')}> Random
                                            &nbsp; &nbsp; <input type="checkbox" name="b_glucose_fasting"
                                                    ${page.checked('b_glucose_fasting')}> Fasting
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd"><input type="checkbox" name="b_hba1c"
                                                ${page.checked('b_hba1c')}></td>
                                        <td class="checkboxLabelTd" colspan="2">HbA1C</td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd"><input type="checkbox" name="b_tsh"
                                                ${page.checked('b_tsh')}></td>
                                        <td class="checkboxLabelTd" colspan="2">TSH</td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd"><input type="checkbox"
                                                                      name="b_creatinine" ${page.checked('b_creatinine')}>
                                        </td>
                                        <td class="checkboxLabelTd" colspan="2">Creatinine (eGFR)</td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd"><input type="checkbox"
                                                                      name="b_uricAcid" ${page.checked('b_uricAcid')}>
                                        </td>
                                        <td class="checkboxLabelTd" colspan="2">Uric Acid</td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd"><input type="checkbox"
                                                                      name="b_sodium" ${page.checked('b_sodium')}>
                                        </td>
                                        <td class="checkboxLabelTd" colspan="2">Sodium</td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd"><input type="checkbox"
                                                                      name="b_potassium" ${page.checked('b_potassium')}>
                                        </td>
                                        <td class="checkboxLabelTd" colspan="2">Potassium</td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd"><input type="checkbox"
                                                                      name="b_chloride" ${page.checked('b_chloride')}>
                                        </td>
                                        <td class="checkboxLabelTd" colspan="2">Chloride</td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd"><input type="checkbox" name="b_ck"
                                                ${page.checked('b_ck')}></td>
                                        <td class="checkboxLabelTd" colspan="2">CK</td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd"><input type="checkbox" name="b_alt"
                                                ${page.checked('b_alt')}></td>
                                        <td class="checkboxLabelTd" colspan="2">ALT</td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd"><input type="checkbox"
                                                                      name="b_alkPhosphatase"
                                                ${page.checked('b_alkPhosphatase')}></td>
                                        <td class="checkboxLabelTd" colspan="2">Alk. Phosphatase</td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd"><input type="checkbox"
                                                                      name="b_bilirubin" ${page.checked('b_bilirubin')}>
                                        </td>
                                        <td class="checkboxLabelTd" colspan="2">Bilirubin</td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd"><input type="checkbox"
                                                                      name="b_albumin" ${page.checked('b_albumin')}>
                                        </td>
                                        <td class="checkboxLabelTd" colspan="2">Albumin</td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd"><input type="checkbox"
                                                                      name="b_lipidAssessment"
                                                ${page.checked('b_lipidAssessment')}></td>
                                        <td class="checkboxLabelTd" colspan="2">Lipid Assessment
                                            (includes Cholesterol, HDL-C, Triglycerides, calculated LDL-C &
                                            Chol/HDL-C ratio; individual lipid tests may be ordered in the
                                            "Other Tests" section of this form)
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd"><input type="checkbox"
                                                                      name="b_vitaminB12" ${page.checked('b_vitaminB12')}>
                                        </td>
                                        <td class="checkboxLabelTd" colspan="2">Vitamin B12</td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd"><input type="checkbox"
                                                                      name="b_ferritin" ${page.checked('b_ferritin')}>
                                        </td>
                                        <td class="checkboxLabelTd" colspan="2">Ferritin</td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd"><input type="checkbox"
                                                                      name="b_acRatioUrine"
                                                ${page.checked('b_acRatioUrine')}></td>
                                        <td class="checkboxLabelTd" colspan="2">Albumin/Creatinine
                                            Ratio, Urine
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd bottomEndSection"><input
                                                type="checkbox" name="b_urinalysis"
                                                ${page.checked('b_urinalysis')}></td>
                                        <td class="checkboxLabelTd bottomEndSection" colspan="2">Urinalysis
                                            (Chemical)
                                        </td>
                                    </tr>
                                    <!-----Neonatal heading -->
                                    <tr>
                                        <td class="checkboxTd subSectionHeading"><input
                                                type="checkbox" name="b_neonatalBilirubin"
                                                ${page.checked('b_neonatalBilirubin')}></td>
                                        <td class="checkboxLabelTd subSectionHeading" colspan="2">Neonatal
                                            Bilirubin:
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd" style="border-bottom: 0px;">&nbsp;</td>
                                        <td class="checkboxLabelTd" colspan="2">Child's Age: <input
                                                type="text"
                                                style="width: 28px; text-align: center; margin-left: 10px;"
                                                tabindex="4" name="b_childsAgeDays"
                                                value="<carlos:encode value="${page.values.b_childsAgeDays}" context="htmlAttribute"/>">
                                            days <input type="text"
                                                        style="width: 28px; text-align: center; margin-left: 10px;"
                                                        tabindex="5" name="b_childsAgeHours"
                                                        value="<carlos:encode value="${page.values.b_childsAgeHours}" context="htmlAttribute"/>">
                                            hours
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd" style="border-bottom: 0px;">&nbsp;</td>
                                        <td class="checkboxLabelTd" colspan="2">Clinician/Practitioner's
                                            tel. no. <input type="text"
                                                            style="width: 140px; margin-left: 10px;" tabindex="6"
                                                            name="b_cliniciansTelNo"
                                                            value="<carlos:encode value="${page.values.b_cliniciansTelNo}" context="htmlAttribute"/>">
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd bottomEndSection">&nbsp;</td>
                                        <td class="checkboxLabelTd bottomEndSection" colspan="2">Patient's
                                            24 hr telephone no. <input type="text"
                                                                       style="width: 140px; margin-left: 10px;"
                                                                       tabindex="7"
                                                                       name="b_patientsTelNo"
                                                                       value="<carlos:encode value="${page.values.b_patientsTelNo}" context="htmlAttribute"/>">
                                        </td>
                                    </tr>
                                    <!-----Theraputic Drug Monitoring -->
                                    <tr>
                                        <td class="checkboxTd subSectionHeading"><input
                                                type="checkbox" name="b_therapeuticDrugMonitoring"
                                                ${page.checked('b_therapeuticDrugMonitoring')}></td>
                                        <td class="checkboxLabelTd subSectionHeading" colspan="2">Therapeutic
                                            Drug Monitoring.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd" style="border-bottom: 0px;">&nbsp;</td>
                                        <td class="checkboxLabelTd" colspan="2">Name of Drug #1: <input
                                                type="text" style="width: 160px; margin-left: 10px;"
                                                tabindex="8" name="b_nameDrug1"
                                                value="<carlos:encode value="${page.values.b_nameDrug1}" context="htmlAttribute"/>"></td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd" style="border-bottom: 0px;">&nbsp;</td>
                                        <td class="checkboxLabelTd" colspan="2">Name of Drug #2: <input
                                                type="text" style="width: 160px; margin-left: 10px;"
                                                tabindex="9" name="b_nameDrug2"
                                                value="<carlos:encode value="${page.values.b_nameDrug2}" context="htmlAttribute"/>"></td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd" style="border-bottom: 0px;">&nbsp;</td>
                                        <td class="checkboxLabelTd">Time Collected #1: <input
                                                type="text"
                                                style="width: 50px; margin-left: 3px; text-align: center;"
                                                tabindex="10" name="b_timeCollected1"
                                                value="<carlos:encode value="${page.values.b_timeCollected1}" context="htmlAttribute"/>">hr
                                        </td>
                                        <td class="checkboxLabelTd2">#2:<input type="text"
                                                                               style="width: 50px; margin-left: 3px; text-align: center;"
                                                                               tabindex="11" name="b_timeCollected2"
                                                                               value="<carlos:encode value="${page.values.b_timeCollected2}" context="htmlAttribute"/>">hr
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd" style="border-bottom: 0px;">&nbsp;</td>
                                        <td class="checkboxLabelTd">Time of Last Dose #1:<input
                                                type="text"
                                                style="width: 50px; margin-left: 3px; text-align: center;"
                                                tabindex="12" name="b_timeLastDose1"
                                                value="<carlos:encode value="${page.values.b_timeLastDose1}" context="htmlAttribute"/>">hr
                                        </td>
                                        <td class="checkboxLabelTd2">#2:<input type="text"
                                                                               style="width: 50px; margin-left: 3px; text-align: center;"
                                                                               tabindex="13" name="b_timeLastDose2"
                                                                               value="<carlos:encode value="${page.values.b_timeLastDose2}" context="htmlAttribute"/>">hr
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxTd bottomEndSection">&nbsp;</td>
                                        <td class="checkboxLabelTd bottomEndSection">Time of Next
                                            Dose #1:<input type="text"
                                                           style="width: 50px; margin-left: 3px; text-align: center;"
                                                           tabindex="14" name="b_timeNextDose1"
                                                           value="<carlos:encode value="${page.values.b_timeNextDose1}" context="htmlAttribute"/>">hr
                                        </td>
                                        <td class="checkboxLabelTd2 bottomEndSection">#2:<input
                                                type="text"
                                                style="width: 50px; margin-left: 3px; text-align: center;"
                                                tabindex="15" name="b_timeNextDose2"
                                                value="<carlos:encode value="${page.values.b_timeNextDose2}" context="htmlAttribute"/>">hr
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxLabelTd" colspan="3"
                                            style="border-bottom: 0px;"><b><i>I hereby certify
                                            the tests ordered are not for registered in or out patients of a
                                            hospital.</i></b><br/>
                                            <br/>
                                            <br/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxLabelTd" colspan="2"
                                            style="border-bottom: 0px;">
                                            _________________________________
                                        </td>
                                        <td class="checkboxLabelTd" style="border-bottom: 0px;"><input
                                                type="text" style="width: 70px;" tabindex="16"
                                                name="b_dateSigned"
                                                value="<carlos:encode value="${page.defaultDateSigned}" context="htmlAttribute"/>">
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="checkboxLabelTd" colspan="2"
                                            style="border-bottom: 0px;">Clinician/Practitioner
                                            Signature
                                        </td>
                                        <td class="checkboxLabelTd" style="border-bottom: 0px;">
                                            Date
                                        </td>
                                    </tr>

                                </table>


                            </td>
                            <td width="50%" class="bottomTableTd">
                                <table>
                                    <tr>
                                        <td>

                                            <table class="bottomInnerTable">
                                                <tr>
                                                    <th class="checkboxTd">X</th>
                                                    <th class="checkboxLabelTd">Hematology</th>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd"><input type="checkbox" name="h_cbc"
                                                            ${page.checked('h_cbc')}></td>
                                                    <td class="checkboxLabelTd">CBC</td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd bottomEndSection"><input
                                                            type="checkbox" name="h_prothrombinTime"
                                                            ${page.checked('h_prothrombinTime')}></td>
                                                    <td class="checkboxLabelTd bottomEndSection">Prothrombin
                                                        Time (INR)"
                                                    </td>
                                                </tr>

                                                <tr>
                                                    <th class="checkboxTd">&nbsp;</th>
                                                    <th class="checkboxLabelTd">Immunology</th>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd"><input type="checkbox"
                                                                                  name="i_pregnancyTest"
                                                            ${page.checked('i_pregnancyTest')}></td>
                                                    <td class="checkboxLabelTd">Pregnancy Test (Urine)</td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd"><input type="checkbox"
                                                                                  name="i_mononucleosisScreen"
                                                            ${page.checked('i_mononucleosisScreen')}></td>
                                                    <td class="checkboxLabelTd">Mononucleosis Screen</td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd"><input type="checkbox"
                                                                                  name="i_rubella" ${page.checked('i_rubella')}>
                                                    </td>
                                                    <td class="checkboxLabelTd">Rubella</td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd"><input type="checkbox"
                                                                                  name="i_prenatal" ${page.checked('i_prenatal')}>
                                                    </td>
                                                    <td class="checkboxLabelTd">Prenatal: ABO, RhD, Antibody
                                                        Screen (titre and ident. if positive)
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd bottomEndSection"><input
                                                            type="checkbox" name="i_repeatPrenatalAntibodies"
                                                            ${page.checked('i_repeatPrenatalAntibodies')}>
                                                    </td>
                                                    <td class="checkboxLabelTd bottomEndSection">Repeat
                                                        Prenatal Antibodies
                                                    </td>
                                                </tr>

                                                <tr>
                                                    <th class="checkboxTd">&nbsp;</th>
                                                    <th class="checkboxLabelTd">Microbiology ID &
                                                        Sensitivities (if warranted)
                                                    </th>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd"><input type="checkbox"
                                                                                  name="m_cervical" ${page.checked('m_cervical')}>
                                                    </td>
                                                    <td class="checkboxLabelTd">Cervical</td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd"><input type="checkbox"
                                                                                  name="m_vaginal" ${page.checked('m_vaginal')}>
                                                    </td>
                                                    <td class="checkboxLabelTd">Vaginal</td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd"><input type="checkbox"
                                                                                  name="m_vaginalRectal"
                                                            ${page.checked('m_vaginalRectal')}></td>
                                                    <td class="checkboxLabelTd">Vaginal / Rectal - Group B
                                                        Strep
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd"><input type="checkbox"
                                                                                  name="m_chlamydia" ${page.checked('m_chlamydia')}>
                                                    </td>
                                                    <td class="checkboxLabelTd">Chlamydia <i>(specify
                                                        source):</i> <input type="text" name="m_chlamydiaSource"
                                                                            style="width: 110px;" tabindex="17"
                                                                            value="<carlos:encode value="${page.values.m_chlamydiaSource}" context="htmlAttribute"/>">
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd"><input type="checkbox" name="m_gc"
                                                            ${page.checked('m_gc')}></td>
                                                    <td class="checkboxLabelTd">GC <i>(specify source):</i> <input
                                                            type="text" name="m_gcSource" style="width: 110px;"
                                                            tabindex="18"
                                                            value="<carlos:encode value="${page.values.m_gcSource}" context="htmlAttribute"/>"></td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd"><input type="checkbox"
                                                                                  name="m_sputum" ${page.checked('m_sputum')}>
                                                    </td>
                                                    <td class="checkboxLabelTd">Sputum</td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd"><input type="checkbox"
                                                                                  name="m_throat" ${page.checked('m_throat')}>
                                                    </td>
                                                    <td class="checkboxLabelTd">Throat</td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd"><input type="checkbox"
                                                                                  name="m_wound" ${page.checked('m_wound')}>
                                                    </td>
                                                    <td class="checkboxLabelTd">Wound <i>(specify source):</i>
                                                        <input type="text" name="m_woundSource" style="width: 100px;"
                                                               tabindex="19"
                                                               value="<carlos:encode value="${page.values.m_woundSource}" context="htmlAttribute"/>"></td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd"><input type="checkbox"
                                                                                  name="m_urine" ${page.checked('m_urine')}>
                                                    </td>
                                                    <td class="checkboxLabelTd">Urine</td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd"><input type="checkbox"
                                                                                  name="m_stoolCulture"
                                                            ${page.checked('m_stoolCulture')}></td>
                                                    <td class="checkboxLabelTd">Stool Culture</td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd"><input type="checkbox"
                                                                                  name="m_stoolOvaParasites"
                                                            ${page.checked('m_stoolOvaParasites')}></td>
                                                    <td class="checkboxLabelTd">Stool Ova & Parasites</td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd"><input type="checkbox"
                                                                                  name="m_otherSwabsPus"
                                                            ${page.checked('m_otherSwabsPus')}></td>
                                                    <td class="checkboxLabelTd">Other Swabs / Pus <i>(specify
                                                        source):</i> <input type="text" name="m_otherSwabsSource"
                                                                            style="width: 100px; margin-left: 10px;"
                                                                            tabindex="20"
                                                                            value="<carlos:encode value="${page.values.m_otherSwabsSource}" context="htmlAttribute"/>">
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd"><input type="checkbox"
                                                                                  name="m_blank" ${page.checked('m_blank')}>
                                                    </td>
                                                    <td class="checkboxLabelTd"><input type="text"
                                                                                       name="m_blankText"
                                                                                       style="width: 93%;" tabindex="21"
                                                                                       value="<carlos:encode value="${page.values.m_blankText}" context="htmlAttribute"/>">
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd">
                                                        <%-- <input type="checkbox" name="m_fecalOccultBlood" ${page.checked('m_fecalOccultBlood')}> --%>&nbsp;
                                                    </td>
                                                    <td class="checkboxLabelTd"><!--Fecal Occult Blood-->&nbsp;</td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxLabelTd" colspan="2"
                                                        style="border-bottom: 0px;">Specimen Collection Time
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxLabelTd bottomEndSection" colspan="2"
                                                        style="text-align: center; border-bottom: 0px;"><input
                                                            type="text" style="width: 60; text-align: center;"
                                                            tabindex="22" name="m_specimenCollectionTime"
                                                            value="<carlos:encode value="${page.values.m_specimenCollectionTime}" context="htmlAttribute"/>">
                                                        hr.
                                                    </td>
                                                </tr>

                                            </table>


                                        </td>
                                        <td width="50%" class="bottomTableTd">


                                            <table class="bottomInnerTable">
                                                <tr>
                                                    <th class="checkboxTd">X</th>
                                                    <th class="checkboxLabelTd">Viral Hepatitis <i>(check
                                                        <b>one</b> only)</i></th>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd"><input type="checkbox"
                                                                                  name="v_acuteHepatitis"
                                                            ${page.checked('v_acuteHepatitis')}></td>
                                                    <td class="checkboxLabelTd">Acute Hepatitis</td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd"><input type="checkbox"
                                                                                  name="v_chronicHepatitis"
                                                            ${page.checked('v_chronicHepatitis')}></td>
                                                    <td class="checkboxLabelTd">Chronic Hepatitis</td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd"><input type="checkbox"
                                                                                  name="v_immuneStatus"
                                                            ${page.checked('v_immuneStatus')}></td>
                                                    <td class="checkboxLabelTd" style="border-bottom: 0px;">Immune
                                                        Status / Previous Exposure
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxId bottomEndSection">&nbsp;</td>
                                                    <td class="checkboxLabelTd bottomEndSection">
                                                        <table style="font-size: 11px; width: 80%;">
                                                            <tr>
                                                                <td><i>Specify:</i></td>
                                                                <td><input type="checkbox" name="v_immune_HepatitisA"
                                                                        ${page.checked('v_immune_HepatitisA')}>
                                                                </td>
                                                                <td>Hepatitis A</td>
                                                            </tr>
                                                            <tr>
                                                                <td>&nbsp;</td>
                                                                <td><input type="checkbox" name="v_immune_HepatitisB"
                                                                        ${page.checked('v_immune_HepatitisB')}>
                                                                </td>
                                                                <td>Hepatitis B</td>
                                                            </tr>
                                                            <tr>
                                                                <td>&nbsp;</td>
                                                                <td><input type="checkbox" name="v_immune_HepatitisC"
                                                                        ${page.checked('v_immune_HepatitisC')}>
                                                                </td>
                                                                <td>Hepatitis C</td>
                                                            </tr>
                                                            <tr>
                                                                <td colspan="3">or order individual hepatitis tests in
                                                                    the "Other Tests" section below
                                                                </td>
                                                            </tr>
                                                        </table>

                                                    </td>
                                                </tr>

                                                <tr>
                                                    <th colspan="2" class="checkboxLabelTd">Prostate Specific Antigen
                                                        (PSA)
                                                    </th>
                                                </tr>
                                                <tr>
                                                    <td colspan="2" class="checkboxLabelTd bottomEndSection">
                                                                         <span style="float:right; margin-right:5px;">
                                                                            <input type="checkbox" name="psa_free"
                                                                                    ${page.checked('psa_free')}>Free PSA
                                                                        </span>
                                                        <input type="checkbox" name="psa_total"
                                                                ${page.checked('psa_total')}>Total PSA
                                                        <p>Specify one below:<br>

                                                            <input type="checkbox" name="psa_uninsured"
                                                                    ${page.checked('psa_uninsured')}>Screening
                                                            purposes - Uninsured test<br>
                                                            <input type="checkbox" name="psa_insured"
                                                                    ${page.checked('psa_insured')}>Meets OHIP
                                                            elibility criteria - Insured test

                                                        </p>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <th colspan="2" class="checkboxLabelTd">Vitamin D (25-Hydroxy)</th>
                                                </tr>
                                                <tr>
                                                    <td colspan="2" class="checkboxLabelTd bottomEndSection">

                                                        <input type="checkbox" name="vitd_uninsured"
                                                                ${page.checked('vitd_uninsured')}>Uninsured -
                                                        Patient responsible for payment<br>
                                                        <input type="checkbox" name="vitd_insured"
                                                                ${page.checked('vitd_insured')}>Insured -
                                                        Meets OHIP eligibility criteria: osteopenia; osteoporosis;
                                                        rickets; renal disease; malabsorption syndromes; medications
                                                        affecting vitamin D metabolism

                                                        </p>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <th class="checkboxTd">&nbsp;</th>
                                                    <th class="checkboxLabelTd">Other Tests - <font
                                                            style="font-weight: normal;">one test per line</font></th>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxLabelTd" colspan="2"><input type="text"
                                                                                                   style="width: 80%"
                                                                                                   tabindex="23"
                                                                                                   name="o_otherTests1"
                                                                                                   value="<carlos:encode value="${page.values.o_otherTests1}" context="htmlAttribute"/>">
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxLabelTd" colspan="2"><input type="text"
                                                                                                   style="width: 80%"
                                                                                                   tabindex="24"
                                                                                                   name="o_otherTests2"
                                                                                                   value="<carlos:encode value="${page.values.o_otherTests2}" context="htmlAttribute"/>">
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxLabelTd" colspan="2"><input type="text"
                                                                                                   style="width: 80%"
                                                                                                   tabindex="25"
                                                                                                   name="o_otherTests3"
                                                                                                   value="<carlos:encode value="${page.values.o_otherTests3}" context="htmlAttribute"/>">
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxLabelTd" colspan="2"><input type="text"
                                                                                                   style="width: 80%"
                                                                                                   tabindex="26"
                                                                                                   name="o_otherTests4"
                                                                                                   value="<carlos:encode value="${page.values.o_otherTests4}" context="htmlAttribute"/>">
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxLabelTd" colspan="2"><input type="text"
                                                                                                   style="width: 80%"
                                                                                                   tabindex="27"
                                                                                                   name="o_otherTests5"
                                                                                                   value="<carlos:encode value="${page.values.o_otherTests5}" context="htmlAttribute"/>">
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxLabelTd" colspan="2"><input type="text"
                                                                                                   style="width: 80%"
                                                                                                   tabindex="28"
                                                                                                   name="o_otherTests6"
                                                                                                   value="<carlos:encode value="${page.values.o_otherTests6}" context="htmlAttribute"/>">
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxLabelTd" colspan="2"><input type="text"
                                                                                                   style="width: 80%"
                                                                                                   tabindex="29"
                                                                                                   name="o_otherTests7"
                                                                                                   value="<carlos:encode value="${page.values.o_otherTests7}" context="htmlAttribute"/>">
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxLabelTd" colspan="2"><input type="text"
                                                                                                   style="width: 80%"
                                                                                                   tabindex="30"
                                                                                                   name="o_otherTests8"
                                                                                                   value="<carlos:encode value="${page.values.o_otherTests8}" context="htmlAttribute"/>">
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxLabelTd" colspan="2"><input type="text"
                                                                                                   style="width: 80%"
                                                                                                   tabindex="31"
                                                                                                   name="o_otherTests9"
                                                                                                   value="<carlos:encode value="${page.values.o_otherTests9}" context="htmlAttribute"/>">
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxLabelTd" colspan="2">&nbsp;</td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxLabelTd" colspan="2">&nbsp;</td>
                                                </tr>
                                                <tr>
                                                    <td style="height: 0px;"></td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxLabelTd" colspan="2"
                                                        style="border-bottom: 0px;">Specimen Collection Date
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxLabelTd bottomEndSection" colspan="2"
                                                        style="text-align: center; border-bottom: 0px;"><input
                                                            type="text" name="o_specimenCollectionDate"
                                                            style="width: 70; text-align: center;" tabindex="39"
                                                            value="<carlos:encode value="${page.values.o_specimenCollectionDate}" context="htmlAttribute"/>">
                                                    </td>
                                                </tr>
                                                <!--<tr>-->
                                            </table>


                                        </td>
                                    </tr>


                                    <tr>
                                        <td colspan="2">
                                            <table class="bottomInnerTable">
                                                <tr>
                                                    <th class="checkboxLabelTd" colspan="2">Fecal Occult Blood
                                                        Test (FOBT) (check one only)
                                                    </th>
                                                </tr>
                                                <tr>
                                                    <td class="checkboxTd" style="vertical-align: top; width: 30%;">
                                                        <input
                                                                type="checkbox" name="fobt_nonCCC"
                                                                ${page.checked('fobt_nonCCC')}><span
                                                            class="checkboxLabelTd">&nbsp; FOBT (non CCC)</span></td>
                                                    <td class="checkboxTd"><input type="checkbox"
                                                                                  name="fobt_CCC" ${page.checked('fobt_CCC')}><span
                                                            class="checkboxLabelTd">&nbsp; ColonCancerCheck FOBT
									(CCC) no other test can be ordered on this form</span></td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="labArea"
                                            style="vertical-align: top; height: 150px; font-size: 11px; padding-left: 10px;"
                                            colspan="2"><b><i>Laboratory Use Only</i></b></td>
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
