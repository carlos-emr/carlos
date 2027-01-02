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
        <meta charset="UTF-8"/>
        <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
        <title>Peri Menopausal</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/periMenopausalStyle.css"/>
        <carlos:stylesheet href="/form/print.css" media="print"/>
        <style media="print">
            BODY {
                font-size: 85%;
            }

            TABLE {
                font-size: 85%;
            }
        </style>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosClinicalPartB.js" defer="defer"/>
    </head>
    <body>
    <fmt:message key="global.msgWannaSave" var="msgWannaSave"/>
    <fmt:message key="global.msgSaveExit" var="msgSaveExit"/>
    <fmt:message key="global.msgNotSave" var="msgNotSave"/>
    <fmt:message key="global.msgInvalidDatePrefix" var="msgInvalidDatePrefix"/>
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
          data-start="clinicalPartB"
          data-date-fields="date1,date2,date3,date4,date5,date6,date7,date8,pneumovaxDate"
          data-msg-wanna-save="${carlos:forHtmlAttribute(msgWannaSave)}"
          data-msg-save-exit="${carlos:forHtmlAttribute(msgSaveExit)}"
          data-msg-not-save="${carlos:forHtmlAttribute(msgNotSave)}"
          data-msg-invalid-date-prefix="${carlos:forHtmlAttribute(msgInvalidDatePrefix)}">
        <input type="hidden" name="demographic_no"
               value="${carlos:forHtmlAttribute(page.values.getOrDefault('demographic_no', '0'))}"/>
        <input type="hidden" name="ID"
               value="${carlos:forHtmlAttribute(page.values.getOrDefault('ID', '0'))}"/>
        <input type="hidden" name="provider_no"
               value="${carlos:forHtmlAttribute(page.provNo)}"/>
        <input type="hidden" name="formCreated"
               value="${carlos:forHtmlAttribute(page.values['formCreated'])}"/>
        <input type="hidden" name="form_class" value="PeriMenopausal"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="provNo"
               value="${carlos:forHtmlAttribute(page.provNo)}"/>
        <input type="hidden" name="submit" value="exit"/>

        <table class="Head" class="hidePrint">
            <tr>
                <td align="left"><input type="submit" value="<fmt:message key='global.save'/>"
                                        data-on-click="clinicalPartB.save"/> <input type="submit"
                                                                                       value="<fmt:message key='global.saveExit'/>"
                                                                                       data-on-click="clinicalPartB.saveExit"/>
                    <input
                            type="submit" value="<fmt:message key="global.btnExit"/>" data-on-click="clinicalPartB.exit"/>
                    <input type="button" value="<fmt:message key='global.btnPrint'/>"
                           data-on-click="clinicalPartB.print"/></td>
            </tr>
        </table>

        <table width="100%">
            <tr>
                <td class="title" colspan="2" align="center">PBSG CHART AID -
                    WOMEN'S HEALTH
                </td>
            </tr>
            <tr>
                <td class="title" colspan="2" align="center">PERI - POST -
                    MENOPAUSAL YEARS
                </td>
            </tr>
            <tr>
                <td colspan="2">
                    <table class="TableWithBorder" width="100%">
                        <tr>
                            <td width="50%">Name: <input type="hidden" name="pName"
                                                         value="${carlos:forHtmlAttribute(page.values['pName'])}"/> ${carlos:forHtmlContent(page.values['pName'])}
                            </td>
                            <td width="25%">Age at Menopause: <input type="text"
                                                                     name="ageMenopause" size="3"
                                                                     value="${carlos:forHtmlAttribute(page.values['ageMenopause'])}"/>
                            </td>
                            <td>Present Age: <input type="hidden" name="age"
                                                    value="${carlos:forHtmlAttribute(page.values['age'])}"/> ${carlos:forHtmlContent(page.values['age'])}
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr class="TableWithBorder">
                <td colspan="2">Please complete side one and bring form to your
                    next appointment
                </td>
            </tr>
            <tr>
                <td width="50%">
                    <table class="history" cellspacing="0" width="100%" border="1">
                        <tr>
                            <td><a>OSTEOPOROSIS RISK FACTORS</a></td>
                            <td width="10%"><a>YES</a></td>
                            <td width="10%"><a>NO</a></td>
                        </tr>
                        <tr>
                            <td>Early Menopause (under 45)</td>
                            <td><input type="checkbox" name="orf_emYes"
                                    ${page.checked('orf_emYes')} /></td>
                            <td><input type="checkbox" name="orf_emNo"
                                    ${page.checked('orf_emNo')} /></td>
                        </tr>
                        <tr>
                            <td>Family History of Osteoporosis</td>
                            <td><input type="checkbox" name="orf_fhoYes"
                                    ${page.checked('orf_fhoYes')} /></td>
                            <td><input type="checkbox" name="orf_fhoNo"
                                    ${page.checked('orf_fhoNo')} /></td>
                        </tr>
                        <tr>
                            <td>Family History of Osteoporotic Fractures</td>
                            <td><input type="checkbox" name="orf_fhofYes"
                                    ${page.checked('orf_fhofYes')} /></td>
                            <td><input type="checkbox" name="orf_fhofNo"
                                    ${page.checked('orf_fhofNo')} /></td>
                        </tr>
                        <tr>
                            <td>Loss of Height</td>
                            <td><input type="checkbox" name="orf_lhYes"
                                    ${page.checked('orf_lhYes')} /></td>
                            <td><input type="checkbox" name="orf_lhNo"
                                    ${page.checked('orf_lhNo')} /></td>
                        </tr>
                        <tr>
                            <td>Personal History of Fractures</td>
                            <td><input type="checkbox" name="orf_phfYes"
                                    ${page.checked('orf_phfYes')} /></td>
                            <td><input type="checkbox" name="orf_phfNo"
                                    ${page.checked('orf_phfNo')} /></td>
                        </tr>
                        <tr>
                            <td>White or Asian Race</td>
                            <td><input type="checkbox" name="orf_warYes"
                                    ${page.checked('orf_warYes')} /></td>
                            <td><input type="checkbox" name="orf_warNo"
                                    ${page.checked('orf_warNo')} /></td>
                        </tr>
                        <tr>
                            <td>Thin and Small Boned</td>
                            <td><input type="checkbox" name="orf_tsbYes"
                                    ${page.checked('orf_tsbYes')} /></td>
                            <td><input type="checkbox" name="orf_tsbNo"
                                    ${page.checked('orf_tsbNo')} /></td>
                        </tr>
                        <tr>
                            <td>History of Irregular Periods or Infrequent Periods or
                                Eating Disorders
                            </td>
                            <td><input type="checkbox" name="orf_hipYes"
                                    ${page.checked('orf_hipYes')} /></td>
                            <td><input type="checkbox" name="orf_hipNo"
                                    ${page.checked('orf_hipNo')} /></td>
                        </tr>
                        <tr>
                            <td>Infrequent Exercise (less than 30 min/day)</td>
                            <td><input type="checkbox" name="orf_ieYes"
                                    ${page.checked('orf_ieYes')} /></td>
                            <td><input type="checkbox" name="orf_ieNo"
                                    ${page.checked('orf_ieNo')} /></td>
                        </tr>
                        <tr>
                            <td>Lifelong Low Calcium Intake (less than 400 mg/day) = (2
                                8oz glasses of milk per day)
                            </td>
                            <td><input type="checkbox" name="orf_llciYes"
                                    ${page.checked('orf_llciYes')} /></td>
                            <td><input type="checkbox" name="orf_llciNo"
                                    ${page.checked('orf_llciNo')} /></td>
                        </tr>
                        <tr>
                            <td>Cigarette Smoking</td>
                            <td><input type="checkbox" name="orf_csYes"
                                    ${page.checked('orf_csYes')} /></td>
                            <td><input type="checkbox" name="orf_csNo"
                                    ${page.checked('orf_csNo')} /></td>
                        </tr>
                        <tr>
                            <td>Caffeine (more than 3 cups of coffee/day)</td>
                            <td><input type="checkbox" name="orf_cYes"
                                    ${page.checked('orf_cYes')} /></td>
                            <td><input type="checkbox" name="orf_cNo"
                                    ${page.checked('orf_cNo')} /></td>
                        </tr>
                        <tr>
                            <td>Alcohol (consistently more than 2 drinks/day)</td>
                            <td><input type="checkbox" name="orf_aYes"
                                    ${page.checked('orf_aYes')} /></td>
                            <td><input type="checkbox" name="orf_aNo"
                                    ${page.checked('orf_aNo')} /></td>
                        </tr>
                        <tr>
                            <td>Current or Previous Thyroid Disorder</td>
                            <td><input type="checkbox" name="orf_cptdYes"
                                    ${page.checked('orf_cptdYes')} /></td>
                            <td><input type="checkbox" name="orf_cptdNo"
                                    ${page.checked('orf_cptdNo')} /></td>
                        </tr>
                        <tr>
                            <td>Drugs: Corticosteroids</td>
                            <td><input type="checkbox" name="orf_dcYes"
                                    ${page.checked('orf_dcYes')} /></td>
                            <td><input type="checkbox" name="orf_dcNo"
                                    ${page.checked('orf_dcNo')} /></td>
                        </tr>
                        <tr>
                            <td>&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp; Anti-seizure
                                Drugs
                            </td>
                            <td><input type="checkbox" name="orf_adYes"
                                    ${page.checked('orf_adYes')} /></td>
                            <td><input type="checkbox" name="orf_adNo"
                                    ${page.checked('orf_adNo')} /></td>
                        </tr>
                        <tr>
                            <td>&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp; Thyroid
                                Medications
                            </td>
                            <td><input type="checkbox" name="orf_tmYes"
                                    ${page.checked('orf_tmYes')} /></td>
                            <td><input type="checkbox" name="orf_tmNo"
                                    ${page.checked('orf_tmNo')} /></td>
                        </tr>
                        <tr>
                            <td colspan="3"><textarea name="orf_comments"
                                                      style="height: 72px;">${carlos:forHtmlContent(page.values['orf_comments'])}</textarea>
                            </td>
                        </tr>
                        <tr>
                            <td><a>CURRENT SYMPTOMS</a></td>
                            <td><a>YES</a></td>
                            <td><a>NO</a></td>
                        </tr>
                        <tr>
                            <td>Mood Changes</td>
                            <td><input type="checkbox" name="cs_mcYes"
                                    ${page.checked('cs_mcYes')} /></td>
                            <td><input type="checkbox" name="cs_mcNo"
                                    ${page.checked('cs_mcNo')} /></td>
                        </tr>
                        <tr>
                            <td>Memory Problems</td>
                            <td><input type="checkbox" name="cs_mpYes"
                                    ${page.checked('cs_mpYes')} /></td>
                            <td><input type="checkbox" name="cs_mpNo"
                                    ${page.checked('cs_mpNo')} /></td>
                        </tr>
                        <tr>
                            <td>Hot Flashes</td>
                            <td><input type="checkbox" name="cs_hfYes"
                                    ${page.checked('cs_hfYes')} /></td>
                            <td><input type="checkbox" name="cs_hfNo"
                                    ${page.checked('cs_hfNo')} /></td>
                        </tr>
                        <tr>
                            <td>Vaginal Dryness</td>
                            <td><input type="checkbox" name="cs_vdYes"
                                    ${page.checked('cs_vdYes')} /></td>
                            <td><input type="checkbox" name="cs_vdNo"
                                    ${page.checked('cs_vdNo')} /></td>
                        </tr>
                        <tr>
                            <td>Discomfort with Sexual Intercourse</td>
                            <td><input type="checkbox" name="cs_dsiYes"
                                    ${page.checked('cs_dsiYes')} /></td>
                            <td><input type="checkbox" name="cs_dsiNo"
                                    ${page.checked('cs_dsiNo')} /></td>
                        </tr>
                        <tr>
                            <td>Loss of Interest in Sexual Activity</td>
                            <td><input type="checkbox" name="cs_lisaYes"
                                    ${page.checked('cs_lisaYes')} /></td>
                            <td><input type="checkbox" name="cs_lisaNo"
                                    ${page.checked('cs_lisaNo')} /></td>
                        </tr>
                        <tr>
                            <td>Loss of Bladder Control</td>
                            <td><input type="checkbox" name="cs_lbcYes"
                                    ${page.checked('cs_lbcYes')} /></td>
                            <td><input type="checkbox" name="cs_lbcNo"
                                    ${page.checked('cs_lbcNo')} /></td>
                        </tr>
                        <tr>
                            <td>History of Bladder Infections</td>
                            <td><input type="checkbox" name="cs_hbiYes"
                                    ${page.checked('cs_hbiYes')} /></td>
                            <td><input type="checkbox" name="cs_hbiNo"
                                    ${page.checked('cs_hbiNo')} /></td>
                        </tr>
                        <tr>
                            <td colspan="3"><textarea name="cs_comments"
                                                      style="height: 73px;">${carlos:forHtmlContent(page.values['cs_comments'])}</textarea>
                            </td>
                        </tr>
                    </table>
                </td>
                <td width="50%">
                    <table class="history" width="100%" cellspacing="0" border="1">
                        <tr>
                            <td><a>CARDIOVASCULAR RISK FACTORS</a></td>
                            <td width="10%"><a>YES</a></td>
                            <td width="10%"><a>NO</a></td>
                        </tr>
                        <tr>
                            <td>Family History of Heart Disease</td>
                            <td><input type="checkbox" name="crf_fhhdYes"
                                    ${page.checked('crf_fhhdYes')} /></td>
                            <td><input type="checkbox" name="crf_fhhdNo"
                                    ${page.checked('crf_fhhdNo')} /></td>
                        </tr>
                        <tr>
                            <td>History of Angina</td>
                            <td><input type="checkbox" name="crf_haYes"
                                    ${page.checked('crf_haYes')} /></td>
                            <td><input type="checkbox" name="crf_haNo"
                                    ${page.checked('crf_haNo')} /></td>
                        </tr>
                        <tr>
                            <td>History of Congestive Heart Failure</td>
                            <td><input type="checkbox" name="crf_hchfYes"
                                    ${page.checked('crf_hchfYes')} /></td>
                            <td><input type="checkbox" name="crf_hchfNo"
                                    ${page.checked('crf_hchfNo')} /></td>
                        </tr>
                        <tr>
                            <td>History of Heart Attack</td>
                            <td><input type="checkbox" name="crf_hhaYes"
                                    ${page.checked('crf_hhaYes')} /></td>
                            <td><input type="checkbox" name="crf_hhaNo"
                                    ${page.checked('crf_hhaNo')} /></td>
                        </tr>
                        <tr>
                            <td>History of Diabetes</td>
                            <td><input type="checkbox" name="crf_hdYes"
                                    ${page.checked('crf_hdYes')} /></td>
                            <td><input type="checkbox" name="crf_hdNo"
                                    ${page.checked('crf_hdNo')} /></td>
                        </tr>
                        <tr>
                            <td>Cigarette Smoking</td>
                            <td><input type="checkbox" name="crf_csYes"
                                    ${page.checked('crf_csYes')} /></td>
                            <td><input type="checkbox" name="crf_csNo"
                                    ${page.checked('crf_csNo')} /></td>
                        </tr>
                        <tr>
                            <td>High Blood Pressure</td>
                            <td><input type="checkbox" name="crf_hbpYes"
                                    ${page.checked('crf_hbpYes')} /></td>
                            <td><input type="checkbox" name="crf_hbpNo"
                                    ${page.checked('crf_hbpNo')} /></td>
                        </tr>
                        <tr>
                            <td>Low HDL Cholesterol (if known)</td>
                            <td><input type="checkbox" name="crf_lhcYes"
                                    ${page.checked('crf_lhcYes')} /></td>
                            <td><input type="checkbox" name="crf_lhcNo"
                                    ${page.checked('crf_lhcNo')} /></td>
                        </tr>
                        <tr>
                            <td>High Triglycerides (if known)</td>
                            <td><input type="checkbox" name="crf_htYes"
                                    ${page.checked('crf_htYes')} /></td>
                            <td><input type="checkbox" name="crf_htNo"
                                    ${page.checked('crf_htNo')} /></td>
                        </tr>
                        <tr>
                            <td>High LDL Cholesterol (if known)</td>
                            <td><input type="checkbox" name="crf_hlcYes"
                                    ${page.checked('crf_hlcYes')} /></td>
                            <td><input type="checkbox" name="crf_hlcNo"
                                    ${page.checked('crf_hlcNo')} /></td>
                        </tr>
                        <tr>
                            <td>Overweight</td>
                            <td><input type="checkbox" name="crf_oYes"
                                    ${page.checked('crf_oYes')} /></td>
                            <td><input type="checkbox" name="crf_oNo"
                                    ${page.checked('crf_oNo')} /></td>
                        </tr>
                        <tr>
                            <td>Sedentary Lifestyle</td>
                            <td><input type="checkbox" name="crf_slYes"
                                    ${page.checked('crf_slYes')} /></td>
                            <td><input type="checkbox" name="crf_slNo"
                                    ${page.checked('crf_slNo')} /></td>
                        </tr>
                        <tr>
                            <td colspan="3"><textarea
                                    name="crf_comments">${carlos:forHtmlContent(page.values['crf_comments'])}</textarea>
                            </td>
                        </tr>
                        <tr>
                            <td><a>RELEVANT HISTORY</a></td>
                            <td><a>YES</a></td>
                            <td><a>NO</a></td>
                        </tr>
                        <tr>
                            <td>Family History of Breast Cancer</td>
                            <td><input type="checkbox" name="rh_fhbcYes"
                                    ${page.checked('rh_fhbcYes')} /></td>
                            <td><input type="checkbox" name="rh_fhbcNo"
                                    ${page.checked('rh_fhbcNo')} /></td>
                        </tr>
                        <tr>
                            <td>Personal History of Breast Cancer</td>
                            <td><input type="checkbox" name="rh_phbcYes"
                                    ${page.checked('rh_phbcYes')} /></td>
                            <td><input type="checkbox" name="rh_phbcNo"
                                    ${page.checked('rh_phbcNo')} /></td>
                        </tr>
                        <tr>
                            <td>Personal History of Other Cancer</td>
                            <td><input type="checkbox" name="rh_phocYes"
                                    ${page.checked('rh_phocYes')} /></td>
                            <td><input type="checkbox" name="rh_phocNo"
                                    ${page.checked('rh_phocNo')} /></td>
                        </tr>
                        <tr>
                            <td>Hysterectomy &nbsp;&nbsp;&nbsp;Age: <input type="text"
                                                                           name="ageHysterectomy" size="2"
                                                                           value="${carlos:forHtmlAttribute(page.values['ageHysterectomy'])}"/>
                            </td>
                            <td><input type="checkbox" name="rh_hYes"
                                    ${page.checked('rh_hYes')} /></td>
                            <td><input type="checkbox" name="rh_hNo"
                                    ${page.checked('rh_hNo')} /></td>
                        </tr>
                        <tr>
                            <td>&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp; With Removal of
                                Ovaries
                            </td>
                            <td><input type="checkbox" name="rh_hwroYes"
                                    ${page.checked('rh_hwroYes')} /></td>
                            <td><input type="checkbox" name="rh_hwroNo"
                                    ${page.checked('rh_hwroNo')} /></td>
                        </tr>
                        <tr>
                            <td>History of Pain or Cysts in Breasts</td>
                            <td><input type="checkbox" name="rh_hpcbYes"
                                    ${page.checked('rh_hpcbYes')} /></td>
                            <td><input type="checkbox" name="rh_hpcbNo"
                                    ${page.checked('rh_hpcbNo')} /></td>
                        </tr>
                        <tr>
                            <td>Family History of Alzheimers Disease</td>
                            <td><input type="checkbox" name="rh_fhadYes"
                                    ${page.checked('rh_fhadYes')} /></td>
                            <td><input type="checkbox" name="rh_fhadNo"
                                    ${page.checked('rh_fhadNo')} /></td>
                        </tr>
                        <tr>
                            <td>Family History of Colon Cancer</td>
                            <td><input type="checkbox" name="rh_fhccYes"
                                    ${page.checked('rh_fhccYes')} /></td>
                            <td><input type="checkbox" name="rh_fhccNo"
                                    ${page.checked('rh_fhccNo')} /></td>
                        </tr>
                        <tr>
                            <td>Other <input type="text" name="rh_other"
                                             value="${carlos:forHtmlAttribute(page.values['rh_other'])}"/></td>
                            <td><input type="checkbox" name="rh_oYes"
                                    ${page.checked('rh_oYes')} /></td>
                            <td><input type="checkbox" name="rh_oNo"
                                    ${page.checked('rh_oNo')} /></td>
                        </tr>
                        <tr>
                            <td colspan="3"><textarea
                                    name="rh_comments">${carlos:forHtmlContent(page.values['rh_comments'])}</textarea>
                            </td>
                        </tr>
                        <tr>
                            <td><a>CURRENT MEDICATIONS</a></td>
                            <td colspan="2"><a>DOSAGE</a></td>
                        </tr>
                        <tr>
                            <td>Calcium Supplement</td>
                            <td colspan="2"><input type="text" style="width: 100%;"
                                                   name="cm_cs" value="${carlos:forHtmlAttribute(page.values['cm_cs'])}"/></td>
                        </tr>
                        <tr>
                            <td>Vitamin D Supplement</td>
                            <td colspan="2"><input type="text" style="width: 100%;"
                                                   name="cm_vds" value="${carlos:forHtmlAttribute(page.values['cm_vds'])}"/></td>
                        </tr>
                        <tr>
                            <td><input type="text" name="cm_other1" size="50"
                                       value="${carlos:forHtmlAttribute(page.values['cm_other1'])}"/></td>
                            <td colspan="2"><input type="text" style="width: 100%;"
                                                   name="cm_o1" value="${carlos:forHtmlAttribute(page.values['cm_o1'])}"/></td>
                        </tr>
                        <tr>
                            <td><input type="text" name="cm_other2" size="50"
                                       value="${carlos:forHtmlAttribute(page.values['cm_other2'])}"/></td>
                            <td colspan="2"><input type="text" style="width: 100%;"
                                                   name="cm_o2" value="${carlos:forHtmlAttribute(page.values['cm_o2'])}"/></td>
                        </tr>
                        <tr>
                            <td colspan="3"><textarea
                                    name="cm_comments">${carlos:forHtmlContent(page.values['cm_comments'])}</textarea>
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td colspan="2">
                    <table class="history" width="100%" cellspacing="0" border="1">
                        <tr>
                            <td width="40%">&nbsp;</td>
                            <td width="5%"><a>YES</a></td>
                            <td width="5%"><a>NO</a></td>
                            <td width="15%">&nbsp;</td>
                            <td width="5%"><a>YES</a></td>
                            <td width="5%"><a>NO</a></td>
                            <td width="15%">&nbsp;</td>
                            <td width="5%"><a>YES</a></td>
                            <td width="5%"><a>NO</a></td>
                        </tr>
                        <tr>
                            <td>Are you presently taking Hormone Replacement Therapy?</td>
                            <td><input type="checkbox" name="phrtYes"
                                    ${page.checked('phrtYes')} /></td>
                            <td><input type="checkbox" name="phrtNo"
                                    ${page.checked('phrtNo')} /></td>
                            <td>Estrogen</td>
                            <td><input type="checkbox" name="estrogenYes"
                                    ${page.checked('estrogenYes')} /></td>
                            <td><input type="checkbox" name="estrogenNo"
                                    ${page.checked('estrogenNo')} /></td>
                            <td>Progesterone</td>
                            <td><input type="checkbox" name="progesteroneYes"
                                    ${page.checked('progesteroneYes')} /></td>
                            <td><input type="checkbox" name="progesteroneNo"
                                    ${page.checked('progesteroneNo')} /></td>
                        </tr>
                        <tr>
                            <td>Have you ever taken Hormone Replacement Therapy?</td>
                            <td><input type="checkbox" name="hrtYes"
                                    ${page.checked('hrtYes')} /></td>
                            <td><input type="checkbox" name="hrtNo"
                                    ${page.checked('hrtNo')} /></td>
                            <td colspan="6">If yes, when? <input type="text"
                                                                 style="width: 75%;" name="whenHrt"
                                                                 value="${carlos:forHtmlAttribute(page.values['whenHrt'])}"/></td>
                        </tr>
                        <tr>
                            <td colspan="9">Reason Discontinued<br>
                                <textarea name="reasonDiscontinued"
                                          style="width: 100%; height: 75px;">${carlos:forHtmlContent(page.values['reasonDiscontinued'])}</textarea>
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>

            <tr>
                <td class="title" colspan="2" align="center">HEALTH MAINTENANCE
                    FLOW SHEET
                </td>
            </tr>
            <tr>
                <td colspan="2">
                    <table class="flowchart" width="100%" cellspacing="0" border="1"
                           cellspacing="0">
                        <tr>
                            <td width="14%">Date</td>
                            <td width="9%"><input type="text" name="date1"
                                                  value="${carlos:forHtmlAttribute(page.values['date1'])}"/></td>
                            <td width="9%"><input type="text" name="date2"
                                                  value="${carlos:forHtmlAttribute(page.values['date2'])}"/></td>
                            <td width="9%"><input type="text" name="date3"
                                                  value="${carlos:forHtmlAttribute(page.values['date3'])}"/></td>
                            <td width="9%"><input type="text" name="date4"
                                                  value="${carlos:forHtmlAttribute(page.values['date4'])}"/></td>
                            <td width="14%">&nbsp;</td>
                            <td width="9%"><input type="text" name="date5"
                                                  value="${carlos:forHtmlAttribute(page.values['date5'])}"/></td>
                            <td width="9%"><input type="text" name="date6"
                                                  value="${carlos:forHtmlAttribute(page.values['date6'])}"/></td>
                            <td width="9%"><input type="text" name="date7"
                                                  value="${carlos:forHtmlAttribute(page.values['date7'])}"/></td>
                            <td width="9%"><input type="text" name="date8"
                                                  value="${carlos:forHtmlAttribute(page.values['date8'])}"/></td>
                        </tr>
                        <tr>
                            <td>ETOH USE - # drinks/day</td>
                            <td><textarea name="etohUse1" aria-label="ETOH use drinks per day visit 1">${carlos:forHtmlContent(page.values['etohUse1'])}</textarea></td>
                            <td><textarea name="etohUse2" aria-label="ETOH use drinks per day visit 2">${carlos:forHtmlContent(page.values['etohUse2'])}</textarea></td>
                            <td><textarea name="etohUse3" aria-label="ETOH use drinks per day visit 3">${carlos:forHtmlContent(page.values['etohUse3'])}</textarea></td>
                            <td><textarea name="etohUse4" aria-label="ETOH use drinks per day visit 4">${carlos:forHtmlContent(page.values['etohUse4'])}</textarea></td>
                            <td>Smoking Cessation - # pack/yrs</td>
                            <td><textarea
                                    name="smokingCessation1">${carlos:forHtmlContent(page.values['smokingCessation1'])}</textarea>
                            </td>
                            <td><textarea
                                    name="smokingCessation2">${carlos:forHtmlContent(page.values['smokingCessation2'])}</textarea>
                            </td>
                            <td><textarea
                                    name="smokingCessation3">${carlos:forHtmlContent(page.values['smokingCessation3'])}</textarea>
                            </td>
                            <td><textarea
                                    name="smokingCessation4">${carlos:forHtmlContent(page.values['smokingCessation4'])}</textarea>
                            </td>
                        </tr>
                        <tr>
                            <td>Exercise - Type/Frequency</td>
                            <td><textarea name="exercise1" aria-label="Exercise type and frequency visit 1">${carlos:forHtmlContent(page.values['exercise1'])}</textarea></td>
                            <td><textarea name="exercise2" aria-label="Exercise type and frequency visit 2">${carlos:forHtmlContent(page.values['exercise2'])}</textarea></td>
                            <td><textarea name="exercise3" aria-label="Exercise type and frequency visit 3">${carlos:forHtmlContent(page.values['exercise3'])}</textarea></td>
                            <td><textarea name="exercise4" aria-label="Exercise type and frequency visit 4">${carlos:forHtmlContent(page.values['exercise4'])}</textarea></td>
                            <td>Vision 65+</td>
                            <td><textarea name="vision1" aria-label="Vision 65+ visit 1">${carlos:forHtmlContent(page.values['vision1'])}</textarea></td>
                            <td><textarea name="vision2" aria-label="Vision 65+ visit 2">${carlos:forHtmlContent(page.values['vision2'])}</textarea></td>
                            <td><textarea name="vision3" aria-label="Vision 65+ visit 3">${carlos:forHtmlContent(page.values['vision3'])}</textarea></td>
                            <td><textarea name="vision4" aria-label="Vision 65+ visit 4">${carlos:forHtmlContent(page.values['vision4'])}</textarea></td>
                        </tr>
                        <tr>
                            <td>Low Fat / High Fibre Diet</td>
                            <td><textarea name="lowFat1" aria-label="Low fat high fibre diet visit 1">${carlos:forHtmlContent(page.values['lowFat1'])}</textarea></td>
                            <td><textarea name="lowFat2" aria-label="Low fat high fibre diet visit 2">${carlos:forHtmlContent(page.values['lowFat2'])}</textarea></td>
                            <td><textarea name="lowFat3" aria-label="Low fat high fibre diet visit 3">${carlos:forHtmlContent(page.values['lowFat3'])}</textarea></td>
                            <td><textarea name="lowFat4" aria-label="Low fat high fibre diet visit 4">${carlos:forHtmlContent(page.values['lowFat4'])}</textarea></td>
                            <td>TD Last</td>
                            <td><textarea name="tdLast1" aria-label="TD last visit 1">${carlos:forHtmlContent(page.values['tdLast1'])}</textarea></td>
                            <td><textarea name="tdLast2" aria-label="TD last visit 2">${carlos:forHtmlContent(page.values['tdLast2'])}</textarea></td>
                            <td><textarea name="tdLast3" aria-label="TD last visit 3">${carlos:forHtmlContent(page.values['tdLast3'])}</textarea></td>
                            <td><textarea name="tdLast4" aria-label="TD last visit 4">${carlos:forHtmlContent(page.values['tdLast4'])}</textarea></td>
                        </tr>
                        <tr>
                            <td>Calcium 1000 - 1500 mg/day</td>
                            <td><textarea name="calcium1" aria-label="Calcium 1000-1500 mg/day visit 1">${carlos:forHtmlContent(page.values['calcium1'])}</textarea></td>
                            <td><textarea name="calcium2" aria-label="Calcium 1000-1500 mg/day visit 2">${carlos:forHtmlContent(page.values['calcium2'])}</textarea></td>
                            <td><textarea name="calcium3" aria-label="Calcium 1000-1500 mg/day visit 3">${carlos:forHtmlContent(page.values['calcium3'])}</textarea></td>
                            <td><textarea name="calcium4" aria-label="Calcium 1000-1500 mg/day visit 4">${carlos:forHtmlContent(page.values['calcium4'])}</textarea></td>
                            <td>Flu 65+</td>
                            <td><textarea name="flu1" aria-label="Flu 65+ visit 1">${carlos:forHtmlContent(page.values['flu1'])}</textarea></td>
                            <td><textarea name="flu2" aria-label="Flu 65+ visit 2">${carlos:forHtmlContent(page.values['flu2'])}</textarea></td>
                            <td><textarea name="flu3" aria-label="Flu 65+ visit 3">${carlos:forHtmlContent(page.values['flu3'])}</textarea></td>
                            <td><textarea name="flu4" aria-label="Flu 65+ visit 4">${carlos:forHtmlContent(page.values['flu4'])}</textarea></td>
                        </tr>
                        <tr>
                            <td>Vitamin D - 400 mg/day</td>
                            <td><textarea name="vitaminD1" aria-label="Vitamin D 400 mg/day visit 1">${carlos:forHtmlContent(page.values['vitaminD1'])}</textarea></td>
                            <td><textarea name="vitaminD2" aria-label="Vitamin D 400 mg/day visit 2">${carlos:forHtmlContent(page.values['vitaminD2'])}</textarea></td>
                            <td><textarea name="vitaminD3" aria-label="Vitamin D 400 mg/day visit 3">${carlos:forHtmlContent(page.values['vitaminD3'])}</textarea></td>
                            <td><textarea name="vitaminD4" aria-label="Vitamin D 400 mg/day visit 4">${carlos:forHtmlContent(page.values['vitaminD4'])}</textarea></td>
                            <td nowrap="true">Pneumovax - 65+<br>
                                Date: <input type="text" style="width: 100%;" name="pneumovaxDate"
                                             value="${carlos:forHtmlAttribute(page.values['pneumovaxDate'])}"/></td>
                            <td><textarea name="pneumovax1" aria-label="Pneumovax 65+ visit 1">${carlos:forHtmlContent(page.values['pneumovax1'])}</textarea></td>
                            <td><textarea name="pneumovax2" aria-label="Pneumovax 65+ visit 2">${carlos:forHtmlContent(page.values['pneumovax2'])}</textarea></td>
                            <td><textarea name="pneumovax3" aria-label="Pneumovax 65+ visit 3">${carlos:forHtmlContent(page.values['pneumovax3'])}</textarea></td>
                            <td><textarea name="pneumovax4" aria-label="Pneumovax 65+ visit 4">${carlos:forHtmlContent(page.values['pneumovax4'])}</textarea></td>
                        </tr>
                        <tr>
                            <td>Pap Smear</td>
                            <td><textarea name="papSmear1" aria-label="Pap smear visit 1">${carlos:forHtmlContent(page.values['papSmear1'])}</textarea></td>
                            <td><textarea name="papSmear2" aria-label="Pap smear visit 2">${carlos:forHtmlContent(page.values['papSmear2'])}</textarea></td>
                            <td><textarea name="papSmear3" aria-label="Pap smear visit 3">${carlos:forHtmlContent(page.values['papSmear3'])}</textarea></td>
                            <td><textarea name="papSmear4" aria-label="Pap smear visit 4">${carlos:forHtmlContent(page.values['papSmear4'])}</textarea></td>
                            <td>Height</td>
                            <td><textarea name="height1" aria-label="Height visit 1">${carlos:forHtmlContent(page.values['height1'])}</textarea></td>
                            <td><textarea name="height2" aria-label="Height visit 2">${carlos:forHtmlContent(page.values['height2'])}</textarea></td>
                            <td><textarea name="height3" aria-label="Height visit 3">${carlos:forHtmlContent(page.values['height3'])}</textarea></td>
                            <td><textarea name="height4" aria-label="Height visit 4">${carlos:forHtmlContent(page.values['height4'])}</textarea></td>
                        </tr>
                        <tr>
                            <td>Blood Pressure</td>
                            <td><textarea name="bloodPressure1" aria-label="Blood pressure visit 1">${carlos:forHtmlContent(page.values['bloodPressure1'])}</textarea>
                            </td>
                            <td><textarea name="bloodPressure2" aria-label="Blood pressure visit 2">${carlos:forHtmlContent(page.values['bloodPressure2'])}</textarea>
                            </td>
                            <td><textarea name="bloodPressure3" aria-label="Blood pressure visit 3">${carlos:forHtmlContent(page.values['bloodPressure3'])}</textarea>
                            </td>
                            <td><textarea name="bloodPressure4" aria-label="Blood pressure visit 4">${carlos:forHtmlContent(page.values['bloodPressure4'])}</textarea>
                            </td>
                            <td>Weight</td>
                            <td><textarea name="weight1" aria-label="Weight visit 1">${carlos:forHtmlContent(page.values['weight1'])}</textarea></td>
                            <td><textarea name="weight2" aria-label="Weight visit 2">${carlos:forHtmlContent(page.values['weight2'])}</textarea></td>
                            <td><textarea name="weight3" aria-label="Weight visit 3">${carlos:forHtmlContent(page.values['weight3'])}</textarea></td>
                            <td><textarea name="weight4" aria-label="Weight visit 4">${carlos:forHtmlContent(page.values['weight4'])}</textarea></td>
                        </tr>
                        <tr>
                            <td>Clinical Breast Exam</td>
                            <td><textarea name="cbe1" aria-label="Clinical breast exam visit 1">${carlos:forHtmlContent(page.values['cbe1'])}</textarea></td>
                            <td><textarea name="cbe2" aria-label="Clinical breast exam visit 2">${carlos:forHtmlContent(page.values['cbe2'])}</textarea></td>
                            <td><textarea name="cbe3" aria-label="Clinical breast exam visit 3">${carlos:forHtmlContent(page.values['cbe3'])}</textarea></td>
                            <td><textarea name="cbe4" aria-label="Clinical breast exam visit 4">${carlos:forHtmlContent(page.values['cbe4'])}</textarea></td>
                            <td>Bone Mineral Density (see guidelines)</td>
                            <td><textarea name="bmd1" aria-label="Bone mineral density visit 1">${carlos:forHtmlContent(page.values['bmd1'])}</textarea></td>
                            <td><textarea name="bmd2" aria-label="Bone mineral density visit 2">${carlos:forHtmlContent(page.values['bmd2'])}</textarea></td>
                            <td><textarea name="bmd3" aria-label="Bone mineral density visit 3">${carlos:forHtmlContent(page.values['bmd3'])}</textarea></td>
                            <td><textarea name="bmd4" aria-label="Bone mineral density visit 4">${carlos:forHtmlContent(page.values['bmd4'])}</textarea></td>
                        </tr>
                        <tr>
                            <td>Mammography (50 - 69)</td>
                            <td><textarea name="mammography1" aria-label="Mammography 50-69 visit 1">${carlos:forHtmlContent(page.values['mammography1'])}</textarea></td>
                            <td><textarea name="mammography2" aria-label="Mammography 50-69 visit 2">${carlos:forHtmlContent(page.values['mammography2'])}</textarea></td>
                            <td><textarea name="mammography3" aria-label="Mammography 50-69 visit 3">${carlos:forHtmlContent(page.values['mammography3'])}</textarea></td>
                            <td><textarea name="mammography4" aria-label="Mammography 50-69 visit 4">${carlos:forHtmlContent(page.values['mammography4'])}</textarea></td>
                            <td><input type="text" name="other1" style="width: 100%;"
                                       value="${carlos:forHtmlAttribute(page.values['other1'])}"/></td>
                            <td><textarea name="other11" aria-label="Other screening 1 visit 1">${carlos:forHtmlContent(page.values['other11'])}</textarea></td>
                            <td><textarea name="other12" aria-label="Other screening 1 visit 2">${carlos:forHtmlContent(page.values['other12'])}</textarea></td>
                            <td><textarea name="other13" aria-label="Other screening 1 visit 3">${carlos:forHtmlContent(page.values['other13'])}</textarea></td>
                            <td><textarea name="other14" aria-label="Other screening 1 visit 4">${carlos:forHtmlContent(page.values['other14'])}</textarea></td>
                        </tr>
                        <tr>
                            <td><input type="text" name="other2" style="width: 100%;"
                                       value="${carlos:forHtmlAttribute(page.values['other2'])}"/></td>
                            <td><textarea name="other21" aria-label="Other screening 2 visit 1">${carlos:forHtmlContent(page.values['other21'])}</textarea></td>
                            <td><textarea name="other22" aria-label="Other screening 2 visit 2">${carlos:forHtmlContent(page.values['other22'])}</textarea></td>
                            <td><textarea name="other23" aria-label="Other screening 2 visit 3">${carlos:forHtmlContent(page.values['other23'])}</textarea></td>
                            <td><textarea name="other24" aria-label="Other screening 2 visit 4">${carlos:forHtmlContent(page.values['other24'])}</textarea></td>
                            <td><input type="text" name="other3" style="width: 100%;"
                                       value="${carlos:forHtmlAttribute(page.values['other3'])}"/></td>
                            <td><textarea name="other31" aria-label="Other screening 3 visit 1">${carlos:forHtmlContent(page.values['other31'])}</textarea></td>
                            <td><textarea name="other32" aria-label="Other screening 3 visit 2">${carlos:forHtmlContent(page.values['other32'])}</textarea></td>
                            <td><textarea name="other33" aria-label="Other screening 3 visit 3">${carlos:forHtmlContent(page.values['other33'])}</textarea></td>
                            <td><textarea name="other34" aria-label="Other screening 3 visit 4">${carlos:forHtmlContent(page.values['other34'])}</textarea></td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td align="center" colspan="2"><br>
                    <br>
                    <a class="title">Post Menopausal Health Maintenance - Selected
                        Guidelines</a><br>
                    (If not otherwise noted, all information from the Canadian Task Force
                    on the Periodic Health Exam)
                </td>
            </tr>
            <tr>
                <td style="border-right: 0;" width="40%">
                    <table width="100%" cellspacing="0" border="1" cellpadding="5">
                        <tr>
                            <td align="center"><b><i>SCREENING for BREAST CANCER</i></b></td>
                        </tr>
                        <tr>
                            <td>Age 50 - 69 mammography and clinical exam yearly</td>
                        </tr>
                        <tr>
                            <td>Age 40 - 49 screening not recommended</td>
                        </tr>
                        <tr>
                            <td>BSE value unclear (c)</td>
                        </tr>
                    </table>
                </td>
                <td style="border-left: 0;">
                    <table width="100%" cellspacing="0" border="1" cellpadding="5">
                        <tr>
                            <td align="center"><b><i>SCREENING for CERVICAL CANCER</i></b></td>
                        </tr>
                        <tr>
                            <td>
                                <li>Women of all ages who are, or have been, sexually active
                                    should be screened
                                </li>
                                <li>after 3 normal paps at 1 year intervals, screening can be
                                    every 2 years
                                </li>
                                <li>if there have been 4 normal paps in the previous 10 years,
                                    screening may be discontinued after age 70
                                </li>
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td colspan="2">
                    <table width="100%" cellspacing="0" border="1">
                        <tr>
                            <td colspan="2">
                                <table width="100%">
                                    <tr>
                                        <td><b><i>OSTEOPOROSIS</i></b></td>
                                        <td>Definition:</td>
                                        <td>Osteopenic &gt; 1.0 - 2.5 Sds}<br>
                                            Osteopenic &gt; 2.5 Sds}
                                        </td>
                                        <td>Below the mean for young adults (Tscore) on bone mineral
                                            density (BMD)
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <li>Accurate measurements of height after age 35</li>
                                <li>BMD (bone mass density) NOT recommended as a mass
                                    screening tool
                                </li>
                                <br>
                                <b>CLINICAL INDICATIONS FOR BMD</b>: (CMAL 1996: 155(8):P1113)<br>
                                <br>
                                <li>if required for decision-making on HRT</li>
                                <li>fractures or evidence of osteopenia</li>
                                <li>long-term oral steroid use</li>
                                <li>hyperparathyroidism</li>
                                <li>strong family history</li>
                                <li>to monitor ongoing osteoporosis therapy</li>
                                <li>multiple risk factors</li>
                            </td>
                            <td><b>COUNSEL ON:</b><br>
                                <br>
                                1. Calcium: 1000 - 1500 mg/day<br>
                                <br>
                                2. Vitamin D:<br>
                                <span style="padding-left: 30px;">&gt;50yrs: 200 IU/day</span><br>
                                <span style="padding-left: 30px;">&gt;65yrs or Osteoporosis:
					400 - 800 IU/day</span><br>
                                <br>
                                3. Fall avoidance techniques<br>
                                <br>
                                4. Physical activity/weight bearing exercises
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td colspan="2">
                    <table width="100%" cellspacing="0" border="1">
                        <tr>
                            <td colspan="2"><b><i>HORMONE REPLACEMENT THERAPY
                                (CMAL 1996; 155(8):1130)</i></b></td>
                        </tr>
                        <tr>
                            <td><b>INDICATIONS</b><br>
                                <br>
                                1. Relief of symptoms<br>
                                2. Prevention of osteoporosis - (bone loss 3 - 5 times greater
                                after menopause if not on HRT)<br>
                                3. Cardiovascular protection - (may reduce risk of MI and stroke by
                                up to 50%)
                            </td>
                            <td><b>CONTRAINDICATIONS</b><br>
                                <br>
                                1. Undiagnosed vaginal bleeding<br>
                                2. Known or suspected breast or uterus cancer<br>
                                3. Acute liver disease, chronic impairment of liver
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td colspan="2">
                    <table width="100%" cellspacing="0" border="1">
                        <tr>
                            <td colspan="2"><b><i>CHOLESTEROL SCREENING</i></b></td>
                        </tr>
                        <tr>
                            <td>
                                <li>insufficient evidence to include or exclude in women</li>
                                <li>screen based on clinical judgement and other risk factors</li>
                            </td>
                            <td>
                                <li>average of 3 or more readings required to accurately
                                    reflect "true level"
                                <li>
                                <li>HRT can decrease LDL and increase HDL</li>
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>

        <table class="Head" class="hidePrint">
            <tr>
                <td align="left"><input type="submit" value="<fmt:message key='global.save'/>"
                                        data-on-click="clinicalPartB.save"/> <input type="submit"
                                                                                       value="<fmt:message key='global.saveExit'/>"
                                                                                       data-on-click="clinicalPartB.saveExit"/>
                    <input
                            type="submit" value="<fmt:message key="global.btnExit"/>" data-on-click="clinicalPartB.exit"/>
                    <input type="button" value="<fmt:message key='global.btnPrint'/>"
                           data-on-click="clinicalPartB.print"/></td>
            </tr>
        </table>

    </form>
    </body>
</html>
