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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">



    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="form.BCAR2020Attachments.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">

        <carlos:stylesheet media="all" href="/share/calendar/calendar.css" title="win2k-cold-1"/>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
        <carlos:stylesheet href="/css/formBCAR2020.css"/>

        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <fmt:message key="global.javascript.calendar" var="calendarTexts"/>
        <carlos:script src="/share/calendar/lang/${calendarTexts}" defer="defer"/>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/js/jquery.are-you-sure.js" defer="defer"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
        <carlos:script src="/js/formBCAR2020Record.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosBcar2020Page.js" defer="defer"/>

        <!-- Field Naming Scheme throughout BCAR2020
                c_XXXX Is a checkbox field
                d_XXXX Is a textbox field containing a date
                t_XXXX Is a textbox field containing text
                s_XXXX Is a drop down field (select field)
                mt_XXXX Is a text blob (multiline text field that can store lots of text/data)
        -->
    </head>

<body bgproperties="fixed" topmargin="0" leftmargin="1" rightmargin="1">
    <div id="maincontent">
        <div id="content_bar" class="innertube">
            <form action="${pageContext.request.contextPath}/form/BCAR2020Save" method="post" data-start="bcar2020" data-settings="${carlos:forJsonAttribute(page.settings)}">
                <input type="hidden" id="demographicNo" name="demographicNo" data-single-line="${carlos:forHtmlAttribute(page.clinicalSingleLine)}" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
                <input type="hidden" id="formId" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
                <input type="hidden" name="provider_no" value="${carlos:forHtmlAttribute(page.providerNo)}"/>
                <input type="hidden" id="user" name="provNo" value="${carlos:forHtmlAttribute(page.provNo)}"/>

                <input type="hidden" name="forwardTo" value="${carlos:forHtmlAttribute(page.pageNo)}"/>
                <input type="hidden" name="pageNo" value="${carlos:forHtmlAttribute(page.pageNo)}"/>
                <input type="hidden" name="formCreated" value="${carlos:forHtmlAttribute(page.values['formCreated'])}"/>

                <input type="hidden" id="printPg1" name="printPg1" value=""/>
                <input type="hidden" id="printPg2" name="printPg2" value=""/>
                <input type="hidden" id="printPg3" name="printPg3" value=""/>
                <input type="hidden" id="printPg4" name="printPg4" value=""/>
                <input type="hidden" id="printPg5" name="printPg5" value=""/>
                <input type="hidden" id="printPg6" name="printPg6" value=""/>

                <!-- Option Header -->
                <table class="sectionHeader hidePrint">
                    <tr>
                        <td align="left" rowspan="2" width="58%" style="padding:10px !important;">
                            <input type="submit" class="btn btn-primary" data-bcar-button="save" data-on-click="bcar2020.save" value="<fmt:message key='global.save'/>"/>
                            <input type="submit" class="btn btn-secondary" data-bcar-button="save-exit" data-on-click="bcar2020.save-exit" value="<fmt:message key='global.saveExit'/>"/>

                            <input type="submit" class="btn btn-danger" data-bcar-button="exit" data-on-click="bcar2020.exit" value="<fmt:message key='global.btnExit'/>"/>
                            <input type="submit" class="btn btn-secondary" data-on-click="bcar2020.print" value="<fmt:message key='global.btnPrint'/>"/>
                            <span style="display:none"><input id="printBtn" type="submit" value="PrintIt"/></span>

                        </td>
                        <td align="right" rowspan="2" width="5%" valign="top">
                            <b>
                                <fmt:message key="form.formBCAR2020pg3.label.edit"/>
                            </b>
                        </td>
                        <td align="right" width="37%">
                            <a href="#" data-on-click="bcar2020.page-change" data-page-no="1"><fmt:message key="form.formBCAR2020pg3.link.part1"/></a>
                            |
                            <a href="#" data-on-click="bcar2020.page-change" data-page-no="2"><fmt:message key="form.formBCAR2020pg3.link.part2page1"/></a>
                            |
                            <a href="#" data-on-click="bcar2020.page-change" data-page-no="3"><fmt:message key="form.formBCAR2020pg3.link.part2page2"/></a>
                        </td>
                    </tr>
                    <tr>
                        <td align="right">
                            <b>
                                <a href="#" data-on-click="bcar2020.page-change" data-page-no="6" class="small10"><fmt:message key="form.formBCAR2020pg3.link.attachments"/></a>
                            </b>
                            |
                            <a href="#" data-on-click="bcar2020.page-change" data-page-no="4" class="small10">Reference
                                Page 1</a>
                            |
                            <a href="#" data-on-click="bcar2020.page-change" data-page-no="5" class="small10">Reference
                                Page 2</a>
                        </td>
                    </tr>
                </table>

                <!-- Page Heading -->
                <table width="100%" border="0" cellspacing="0" cellpadding="1">
                    <tr>
                        <th align="left"><fmt:message key="form.BCAR2020Attachments.title"/> <font size="-2"><fmt:message key="form.formBCAR2020pg3.heading.subtitle"/></font></th>
                    </tr>
                </table>

                <table width="100%" border="0" cellspacing="1" cellpadding="1" class="small9">
                    <tr>
                        <td width="60%" valign="top">
                            <p>
                                <fmt:message key="form.BCAR2020Attachments.heading.additionalInformation"/>
                            </p>
                            <p>
                                <fmt:message key="form.BCAR2020Attachments.msg.pullFromEChart"/>
                            </p>
                            <p>
                                <fmt:message key="form.BCAR2020Attachments.msg.privacyStatementRequired"/>
                            </p>
                        </td>

                        <td width="40%" valign="top">
                            <!-- Addressograph/Label -->
                            <table width="100%" border="0" cellspacing="0" cellpadding="1">
                                <tr>
                                    <td valign="top" width="50%">
                                        <fmt:message key="form.BCAR2020Attachments.label.surname"/><br/>
                                        <input type="text" name="t_patientSurname" style="width: 100%" size="30"
                                               maxlength="100"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientSurname'])}"
                                               title="This field is readonly, please update the master demographic"
                                               readonly/>
                                    </td>
                                    <td valign="top" width="50%" colspan="2">
                                        <fmt:message key="form.BCAR2020Attachments.label.givenName"/><br/>
                                        <input type="text" name="t_patientGivenName" style="width: 100%" size="30"
                                               maxlength="100"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientGivenName'])}"
                                               title="This field is readonly, please update the master demographic"
                                               readonly/>
                                    </td>
                                </tr>
                                <tr>
                                    <td colspan="3">
                                        <fmt:message key="form.BCAR2020Attachments.label.address"/><br/>
                                        <input type="text" name="t_patientAddress" style="width: 100%" size="60"
                                               maxlength="100"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientAddress'])}"/>
                                    </td>
                                </tr>
                                <tr>
                                    <td width="50%">
                                        <fmt:message key="form.BCAR2020Attachments.label.city"/><br/>
                                        <input type="text" name="t_patientCity" style="width: 100%" size="60"
                                               maxlength="50"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientCity'])}"/>
                                    </td>
                                    <td width="25%">
                                        <fmt:message key="form.BCAR2020Attachments.label.province"/><br/>
                                        <input type="text" name="t_patientProvince" style="width: 100%" size="60"
                                               maxlength="80"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientProvince'])}"/>
                                    </td>
                                    <td width="25%">
                                        <fmt:message key="form.BCAR2020Attachments.label.postalCode"/><br/>
                                        <input type="text" name="t_patientPostal" style="width: 100%" size="60"
                                               maxlength="10"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientPostal'])}"/>
                                    </td>
                                </tr>
                                <tr>
                                    <td colspan="3">
                                        <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                            <tr>
                                                <td width="33%">
                                                    <fmt:message key="form.BCAR2020Attachments.label.homePhoneNumber"/>
                                                </td>
                                                <td width="33%">
                                                    <fmt:message key="form.BCAR2020Attachments.label.workPhoneNumber"/>
                                                </td>
                                                <td width="34%">
                                                    <fmt:message key="form.BCAR2020Attachments.label.cellPhoneNumber"/>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td>
                                                    <input type="text" name="t_patientPhone" style="width: 100%"
                                                           size="60" maxlength="15"
                                                           value="${carlos:forHtmlAttribute(page.values['t_patientPhone'])}"/>
                                                </td>
                                                <td>
                                                    <input type="text" name="t_patientPhoneWork" style="width: 100%"
                                                           size="60" maxlength="15"
                                                           value="${carlos:forHtmlAttribute(page.values['t_patientPhoneWork'])}"/>
                                                </td>
                                                <td>
                                                    <input type="text" name="t_patientPhoneCell" style="width: 100%"
                                                           size="60" maxlength="15"
                                                           value="${carlos:forHtmlAttribute(page.values['t_patientPhoneCell'])}"/>
                                                </td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>
                                <tr>
                                    <td colspan="3">
                                        <fmt:message key="form.BCAR2020Attachments.label.personalHealthNumber"/><br/>
                                        <input type="text" name="t_patientHIN" style="width: 100%" size="60"
                                               maxlength="10"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientHIN'])}"
                                               title="This field is readonly, please update the master demographic"
                                               readonly/>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr>
                        <td colspan="2">
                            <table width="100%" border="1" cellspacing="0" cellpadding="4">
                                <tr>
                                    <td valign="top">
                                        <!-- Medications -->
                                        <input type="checkbox"
                                               name="c_attMedications" ${page.checked('c_attMedications')} />

                                        <span class="title"><fmt:message key="form.BCAR2020Attachments.label.medications"/></span>
                                        <p><fmt:message key="form.BCAR2020Attachments.msg.medications"/></p>
                                        <input id="fetchMedications|mt_attMedications" type="button"
                                               class="btn btn-sm clinicalData" value="<fmt:message key='form.BCAR2020Attachments.button.medications'/>"/>&nbsp;
                                        <input id="fetchLongTermMedications|mt_attMedications" type="button"
                                               class="btn btn-sm clinicalData" value="<fmt:message key='form.BCAR2020Attachments.button.longTermMedications'/>"/>&nbsp;
                                        <input id="fetchOtherMeds" type="button" class="btn btn-sm"
                                               value="<fmt:message key='encounter.oscarConsultationRequest.ConsultationFormRequest.btnImportOtherMeds'/>"
                                               data-on-click="bcar2020.import-enct" data-section="OtherMeds" data-target="mt_attMedications"/>
                                        <br/>
                                        <textarea name="mt_attMedications" id="mt_attMedications"
                                                  style="width: 100%; height:180px;" size="30"
                                                  title="<fmt:message key='form.BCAR2020Attachments.label.medications'/>">${carlos:forHtmlContent(page.values['mt_attMedications'])}</textarea>
                                    </td>
                                </tr>
                            </table>
                            <table width="100%" border="1" cellspacing="0" cellpadding="4">
                                <tr>
                                    <td valign="top">
                                        <!-- Allergies -->
                                        <input type="checkbox"
                                               name="c_attAllergies" ${page.checked('c_attAllergies')} />

                                        <span class="title"><fmt:message key="form.BCAR2020Attachments.label.allergies"/></span>
                                        <p><fmt:message key="form.BCAR2020Attachments.msg.allergies"/></p>
                                        <input id="fetchAllergies|mt_attAllergies" type="button"
                                               class="btn btn-sm clinicalData" value="<fmt:message key='form.BCAR2020Attachments.button.allergies'/>"/>
                                        <br/>
                                        <textarea name="mt_attAllergies" id="mt_attAllergies"
                                                  style="width: 100%; height:180px;" size="30"
                                                  title="<fmt:message key='form.BCAR2020Attachments.label.allergies'/>">${carlos:forHtmlContent(page.values['mt_attAllergies'])}</textarea>
                                    </td>
                                </tr>
                            </table>
                            <table width="100%" border="1" cellspacing="0" cellpadding="4">
                                <tr>
                                    <td valign="top">
                                        <!-- Additional Information -->
                                        <input type="checkbox"
                                               name="c_attAdditionalInfo" ${page.checked('c_attAdditionalInfo')} />

                                        <span class="title"><fmt:message key="form.BCAR2020Attachments.heading.additionalInformation"/></span>
                                        <p><fmt:message key="form.BCAR2020Attachments.msg.pullFromEChart"/></p>
                                        <input id="fetchAddInfoSocHistory" type="button" class="btn btn-sm"
                                               value="<fmt:message key='encounter.oscarConsultationRequest.ConsultationFormRequest.btnImportSocHistory'/>"
                                               data-on-click="bcar2020.import-enct" data-section="SocialHistory" data-target="mt_attAdditionalInfo"/>&nbsp;
                                        <input id="fetchAddInfoFamHistory" type="button" class="btn btn-sm"
                                               value="<fmt:message key='encounter.oscarConsultationRequest.ConsultationFormRequest.btnImportFamHistory'/>"
                                               data-on-click="bcar2020.import-enct" data-section="FamilyHistory" data-target="mt_attAdditionalInfo"/>&nbsp;
                                        <input id="fetchAddInfoMedHistory" type="button" class="btn btn-sm"
                                               value="<fmt:message key='encounter.oscarConsultationRequest.ConsultationFormRequest.btnImportMedHistory'/>"
                                               data-on-click="bcar2020.import-enct" data-section="MedicalHistory" data-target="mt_attAdditionalInfo"/>&nbsp;
                                        <input id="fetchAddInfoConcerns" type="button" class="btn btn-sm"
                                               value="<fmt:message key='encounter.oscarConsultationRequest.ConsultationFormRequest.btnImportConcerns'/>"
                                               data-on-click="bcar2020.import-enct" data-section="ongoingConcerns" data-target="mt_attAdditionalInfo"/>&nbsp;
                                        <input id="fetchAddInfoReminders" type="button" class="btn btn-sm"
                                               value="<fmt:message key='encounter.oscarConsultationRequest.ConsultationFormRequest.btnImportReminders'/>"
                                               data-on-click="bcar2020.import-enct" data-section="Reminders" data-target="mt_attAdditionalInfo"/>&nbsp;
                                        <input id="fetchRiskFactors|mt_attAdditionalInfo" type="button"
                                               class="btn btn-sm clinicalData" value="<fmt:message key='form.BCAR2020Attachments.button.riskFactors'/>"/>&nbsp;
                                        <br/>
                                        <textarea name="mt_attAdditionalInfo" id="mt_attAdditionalInfo"
                                                  style="width: 100%; height:180px;" size="30"
                                                  title="<fmt:message key='form.BCAR2020Attachments.heading.additionalInformation'/>">${carlos:forHtmlContent(page.values['mt_attAdditionalInfo'])}</textarea>
                                    </td>
                                </tr>
                            </table>
                            <!-- Documents -->
                            <!-- TODO - This is where document attachments could be done in the future -->
                            <!-- EForms -->
                            <!-- TODO - This is where eForm attachments could be done in the future -->
                            <table width="100%" border="1" cellspacing="0" cellpadding="4">
                                <tr>
                                    <td valign="top">
                                        <!-- Privacy Statement -->
                                        <span class="title"><fmt:message key="form.BCAR2020Attachments.label.privacyStatement"/></span><span
                                            class="sub-text"><fmt:message key="form.BCAR2020Attachments.label.mandatory"/></span>
                                        <p><fmt:message key="form.BCAR2020Attachments.msg.privacyStatementRequired"/></p>
                                        <textarea style="width: 100%; height:110px;" size="30" readonly>Perinatal Services BC collects, uses and discloses personal information only as authorized under section 26(c), 33, and 35 of the BC Freedom of Information and Protection of Privacy Act, other legislation and PHSA's Privacy and Confidentiality Policy.  Information is collected for the purposes of supporting health care providers, leaders, researchers, and policymakers in their work to improve maternal, fetal, and neonatal health.  This includes work carried out for purposes of research, surveillance, program delivery, and evaluation.  We take all reasonable steps to make sure personal information is treated confidentially, is used only for the intended purpose and securely stored.  For questions regarding collection, use or disclosure of personal information, please contact the Provincial Director, Informatics and Privacy at (604) 877-2121 extension 223761 or business address:  Perinatal Services BC, Suite 350 - West Tower, 555 West 12th Avenue, Vancouver, BC   V5Z 3X7.</textarea>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                </table>
            </form>
        </div>
    </div>
    <div id="print-dialog" title="<fmt:message key='form.formBCAR2020pg3.title.print'/>">
        <p class="validateTips"></p>
        <p><fmt:message key="form.BCAR2020Attachments.msg.rememberSaveBeforePrint"/></p>

        <div>
            <input type="checkbox" data-on-click="bcar2020.print-select-all" id="print_all"
                   class="text ui-widget-content ui-corner-all"/>
            <label for="print_all" class="small10"><fmt:message key="form.formBCAR2020pg3.label.selectAll"/></label>
        </div>
        <form>
            <fieldset>
                <input type="checkbox" name="print_pr1" id="print_pr1" checked="checked"
                       class="text ui-widget-content ui-corner-all"/>
                <label for="print_pr1"><fmt:message key="form.formBCAR2020pg3.link.part1"/></label>
                <br/>
                <input type="checkbox" name="print_pr2" id="print_pr2" class="text ui-widget-content ui-corner-all"/>
                <label for="print_pr2"><fmt:message key="form.formBCAR2020pg3.link.part2page1"/></label>
                <br/>
                <input type="checkbox" name="print_pr3" id="print_pr3" class="text ui-widget-content ui-corner-all"/>
                <label for="print_pr3"><fmt:message key="form.formBCAR2020pg3.link.part2page2"/></label>
                <br/>
                <input type="checkbox" name="print_att" id="print_att" class="text ui-widget-content ui-corner-all"/>
                <label for="print_att"><fmt:message key="form.formBCAR2020pg3.label.attachmentsAdditionalInfo"/></label>
                <br/>
                <input type="checkbox" name="print_pr4" id="print_pr4" class="text ui-widget-content ui-corner-all"/>
                <label for="print_pr4"><fmt:message key="form.formBCAR2020pg3.link.referencePage1"/></label>
                <br/>
                <input type="checkbox" name="print_pr5" id="print_pr5" class="text ui-widget-content ui-corner-all"/>
                <label for="print_pr5"><fmt:message key="form.formBCAR2020pg3.link.referencePage2"/></label>
                <br/>
            </fieldset>
        </form>
    </div>
    </body>


</html>
