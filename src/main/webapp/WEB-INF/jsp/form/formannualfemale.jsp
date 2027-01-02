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
        <meta charset="UTF-8">
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key='encounter.formFemaleAnnual.title'/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/annualStyle.css"/>
        <carlos:stylesheet href="/form/print.css" media="print"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosAnnualForm.js" defer="defer"/>
    </head>

    <body style="margin: 0">
    <fmt:message key="encounter.formFemaleAnnual.msgWannaSave" var="msgWannaSave"/>
    <fmt:message key="encounter.formFemaleAnnual.msgSaveExit" var="msgSaveExit"/>
    <fmt:message key="global.msgInvalidDatePrefix" var="msgInvalidDate"/>
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post" data-start="annual"
          data-msg-wanna-save="${carlos:forHtmlAttribute(msgWannaSave)}"
          data-msg-save-exit="${carlos:forHtmlAttribute(msgSaveExit)}"
          data-msg-invalid-date="${carlos:forHtmlAttribute(msgInvalidDate)}">


        <input type="hidden" name="demographic_no"
               value="<carlos:encode value="${page.values.getOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="ID"
               value="<carlos:encode value="${page.values.getOrDefault('ID', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="provider_no"
               value="<carlos:encode value="${page.provNo}" context="htmlAttribute"/>"/>
        <input type="hidden" name="formCreated"
               value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
        <input type="hidden" name="form_class" value="Annual"/>
        <input type="hidden" name="form_link" value="<carlos:encode value="${page.link}" context="htmlAttribute"/>"/>
        <input type="hidden" name="provNo"
               value="<carlos:encode value="${page.provNo}" context="htmlAttribute"/>"/>
        <input type="hidden" name="submit" value="exit"/>

        <table class="Head hidePrint">
            <tr>
                <td align="left"><input type="submit"
                                        value="<fmt:message key='encounter.formFemaleAnnual.btnSave'/>"
                                        data-on-click="annual.save"/> <input type="submit"
                                                                                       value="<fmt:message key='encounter.formFemaleAnnual.btnSaveExit'/>"
                                                                                       data-on-click="annual.save-exit"/>
                    <input type="submit"
                           value="<fmt:message key='encounter.formFemaleAnnual.btnExit'/>"
                           data-on-click="annual.exit"/> <input type="button"
                                                                          value="<fmt:message key='encounter.formFemaleAnnual.btnPrint'/>"
                                                                          data-on-click="annual.print"/>
                    <input type="button"
                           value="<fmt:message key='encounter.formFemaleAnnual.btnPrintPage'/>"
                           data-on-click="annual.print-page" data-url="${pageContext.request.contextPath}/form/formannualfemaleprint?demographic_no=${carlos:forUriComponent(page.demoNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.sessionProviderNo)}"/>
                </td>
                <td align='right'><a
                        href="#" data-on-click="annual.popup" data-url="${pageContext.request.contextPath}/decision/annualreview/annualreviewplanner?demographic_no=${carlos:forUriComponent(page.demoNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.sessionProviderNo)}"><fmt:message key='encounter.formFemaleAnnual.btnAnnualReview'/></a></td>
            </tr>
        </table>

        <table cellspacing="3" cellpadding="0" width="100%">
            <tr>
                <td><big><i><b><fmt:message key='encounter.formFemaleAnnual.msgAnnualFemaleReview'/></b></i></big></td>
                <td><b><fmt:message key='encounter.formFemaleAnnual.formName'/>:</b> <input
                        type="text" class="Input" name="pName" readonly="readonly" size="30"
                        value="<carlos:encode value="${page.values.pName}" context="htmlAttribute"/>"/></td>
                <td><b><fmt:message key='encounter.formFemaleAnnual.formAge'/>:</b> <input type="text"
                                                                                    class="Input" readonly="readonly" name="age" size="11" value="<carlos:encode value="${page.values.age}" context="htmlAttribute"/>"/></td>
                <td><b><fmt:message key='encounter.formFemaleAnnual.formDate'/></b><small>(yyyy/mm/dd)</small>:
                    <input type="text" class="Input" name="formDate" size="11"
                           value="<carlos:encode value="${page.values.formDate}" context="htmlAttribute"/>"/></td>
            </tr>
        </table>
        <table width="100%">
            <tr>
                <td rowspan="4">
                    <table class="DashedBorder" width="100%">
                        <tr>
                            <td><b><fmt:message key='encounter.formFemaleAnnual.msgCurrentConcerns'/>:</b></td>
                        </tr>
                        <tr>
                            <td><textarea style="height: 480px; width: 400px;"
                                          name="currentConcerns"><carlos:encode value="${page.values.currentConcerns}" context="html"/></textarea>
                            </td>
                        </tr>
                        <tr>
                            <td align="center"><fmt:message key='encounter.formFemaleAnnual.msgSeeChart'/>
                                &nbsp;&nbsp;&nbsp; <input type="checkbox" name="currentConcernsNo"
                                        ${page.checked('currentConcernsNo')} /> &nbsp;<fmt:message key='encounter.formFemaleAnnual.brtNo'/>&nbsp;&nbsp;&nbsp; <input
                                        type="checkbox" name="currentConcernsYes"
                                        ${page.checked('currentConcernsYes')} /> &nbsp;<fmt:message key='encounter.formFemaleAnnual.btnYes'/></td>
                        </tr>
                    </table>
                </td>
                <td>
                    <table width="100%">
                        <tr>
                            <td colspan="3"><b><fmt:message key='encounter.formFemaleAnnual.msgSystemReview'/>:</b></td>
                            <td>&nbsp;</td>
                        </tr>
                        <tr>
                            <td><b><fmt:message key='encounter.formFemaleAnnual.formN'/></b></td>
                            <td colspan="2"><b><fmt:message key='encounter.formFemaleAnnual.formAbN'/></b></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="headN"
                                    ${page.checked('headN')} /></td>
                            <td><input type="checkbox" name="headAbN"
                                    ${page.checked('headAbN')} /></td>
                            <td align="left" nowrap="true"><fmt:message key='encounter.formFemaleAnnual.formHeadNeck'/>:
                            </td>
                            <td align="right"><input type="text" name="head"
                                                     class="SystemsReview"
                                                     value="<carlos:encode value="${page.values.head}" context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="respN"
                                    ${page.checked('respN')} /></td>
                            <td><input type="checkbox" name="respAbN"
                                    ${page.checked('respAbN')} /></td>
                            <td><fmt:message key='encounter.formFemaleAnnual.fomrResp'/>:
                            </td>
                            <td align="right"><input type="text" name="resp"
                                                     class="SystemsReview"
                                                     value="<carlos:encode value="${page.values.resp}" context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="cardioN"
                                    ${page.checked('cardioN')} /></td>
                            <td><input type="checkbox" name="cardioAbN"
                                    ${page.checked('cardioAbN')} /></td>
                            <td><fmt:message key='encounter.formFemaleAnnual.formCardio'/>:
                            </td>
                            <td align="right"><input type="text" name="cardio"
                                                     class="SystemsReview"
                                                     value="<carlos:encode value="${page.values.cardio}" context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="giN"
                                    ${page.checked('giN')} /></td>
                            <td><input type="checkbox" name="giAbN"
                                    ${page.checked('giAbN')} /></td>
                            <td><fmt:message key='encounter.formFemaleAnnual.formGI'/>:</td>
                            <td align="right"><input type="text" name="gi"
                                                     class="SystemsReview" value="<carlos:encode value="${page.values.gi}" context="htmlAttribute"/>"/>
                            </td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="guN"
                                    ${page.checked('guN')} /></td>
                            <td><input type="checkbox" name="guAbN"
                                    ${page.checked('guAbN')} /></td>
                            <td><fmt:message key='encounter.formFemaleAnnual.formGU'/>:</td>
                            <td align="right"><input type="text" name="gu"
                                                     class="SystemsReview" value="<carlos:encode value="${page.values.gu}" context="htmlAttribute"/>"/>
                            </td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="skinN"
                                    ${page.checked('skinN')} /></td>
                            <td><input type="checkbox" name="skinAbN"
                                    ${page.checked('skinAbN')} /></td>
                            <td><fmt:message key='encounter.formFemaleAnnual.formSkin'/>:
                            </td>
                            <td colspan="3" align="right"><input type="text" name="skin"
                                                                 class="SystemsReview"
                                                                 value="<carlos:encode value="${page.values.skin}" context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="mskN"
                                    ${page.checked('mskN')} /></td>
                            <td><input type="checkbox" name="mskAbN"
                                    ${page.checked('mskAbN')} /></td>
                            <td><fmt:message key='encounter.formFemaleAnnual.formMSK'/>:
                            </td>
                            <td colspan="3" align="right"><input type="text" name="msk"
                                                                 class="SystemsReview"
                                                                 value="<carlos:encode value="${page.values.msk}" context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="endocrinN"
                                    ${page.checked('endocrinN')} /></td>
                            <td><input type="checkbox" name="endocrinAbN"
                                    ${page.checked('endocrinAbN')} /></td>
                            <td><fmt:message key='encounter.formFemaleAnnual.formEndocrin'/>:
                            </td>
                            <td colspan="3" align="right"><input type="text"
                                                                 name="endocrin" class="SystemsReview"
                                                                 value="<carlos:encode value="${page.values.endocrin}" context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="otherN"
                                    ${page.checked('otherN')} /></td>
                            <td valign="top"><input type="checkbox" name="otherAbN"
                                    ${page.checked('otherAbN')} /></td>
                            <td valign="top"><fmt:message key='encounter.formFemaleAnnual.formOther'/>:
                            </td>
                            <td colspan="3" align="right"><textarea name="other"
                                                                    class="SystemsReview"
                                                                    style="height: 50px;"><carlos:encode value="${page.values.other}" context="html"/></textarea>
                            </td>
                        </tr>

                    </table>
                </td>
            </tr>
            <tr>
                <td>
                    <table width="100%">
                        <tr>
                            <td>&nbsp;</td>
                            <td>&nbsp;</td>
                            <td nowrap="true"><fmt:message key='encounter.formFemaleAnnual.msgGTPALRevisions'/>&nbsp; <input
                                    type="checkbox" name="noGtpalRevisions"
                                    ${page.checked('noGtpalRevisions')} /> <fmt:message key='encounter.formFemaleAnnual.brtNo'/> <input
                                    type="checkbox" name="yesGtpalRevisions"
                                    ${page.checked('yesGtpalRevisions')} /> <fmt:message key='encounter.formFemaleAnnual.btnYes'/> <input
                                    type="checkbox" name="frontSheet"
                                    ${page.checked('frontSheet')} /> <fmt:message key='encounter.formFemaleAnnual.formFrontSheeyUpdated'/></td>
                        </tr>
                        <tr>
                            <td>&nbsp;</td>
                            <td>&nbsp;</td>
                            <td><fmt:message key='encounter.formFemaleAnnual.formLMP'/><small>(yyyy/mm/dd)</small>:
                                <input type="text" name="lmp"
                                       value="<carlos:encode value="${page.values.lmp}" context="htmlAttribute"/>" size="11"/>
                                &nbsp;&nbsp;&nbsp; <fmt:message key='encounter.formFemaleAnnual.formMenopause'/>: <input
                                        type="text" name="menopause" size="3" maxlength="3"
                                        value="<carlos:encode value="${page.values.menopause}" context="htmlAttribute"/>"/> /<fmt:message key='encounter.formFemaleAnnual.formMenopauseUnit'/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="papSmearsN"
                                    ${page.checked('papSmearsN')} /></td>
                            <td><input type="checkbox" name="papSmearsAbN"
                                    ${page.checked('papSmearsAbN')} /></td>
                            <td nowrap="true"><fmt:message key='encounter.formFemaleAnnual.formPreviousPap'/>: <input
                                    type="text" name="papSmears" style="width: 285px;"
                                    value="<carlos:encode value="${page.values.papSmears}" context="htmlAttribute"/>"/></td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td>
                    <table>
                        <tr>
                            <td>&nbsp;</td>
                            <td>&nbsp;</td>
                            <td colspan="4"><fmt:message key='encounter.formFemaleAnnual.forReview'/>:
                            </td>
                        </tr>
                        <tr>
                            <td>&nbsp;</td>
                            <td><input type="checkbox" name="drugs"
                                    ${page.checked('drugs')} /></td>
                            <td><fmt:message key='encounter.formFemaleAnnual.formDrugs'/></td>
                            <td style="width: 190px;">&nbsp;</td>
                            <td align="right"><input type="checkbox" name="medSheet"
                                    ${page.checked('medSheet')} /></td>
                            <td><fmt:message key='encounter.formFemaleAnnual.formMedSheet'/></td>
                        </tr>
                        <tr>
                            <td>&nbsp;</td>
                            <td><input type="checkbox" name="allergies"
                                    ${page.checked('allergies')} /></td>
                            <td colspan="2" nowrap="true"><fmt:message key='encounter.formFemaleAnnual.formAllergies'/></td>
                            <td align="right"><input type="checkbox" name="frontSheet1"
                                    ${page.checked('frontSheet1')} /></td>
                            <td><fmt:message key='encounter.formFemaleAnnual.formFrontSheet'/></td>
                        </tr>
                        <tr>
                            <td>&nbsp;</td>
                            <td><input type="checkbox" name="familyHistory"
                                    ${page.checked('familyHistory')} /></td>
                            <td colspan="2"><fmt:message key='encounter.formFemaleAnnual.formFamilyHist'/></td>
                            <td align="right"><input type="checkbox" name="frontSheet2"
                                    ${page.checked('frontSheet2')} /></td>
                            <td><fmt:message key='encounter.formFemaleAnnual.formFrontSheet'/></td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
        <table width="100%">
            <tr>
                <td class="DashedBorder">
                    <table>
                        <tr>
                            <td colspan="3" nowrap="true"><b><fmt:message key='encounter.formFemaleAnnual.msgLifestyleReview'/>:</b></td>
                            <td><b><i><small>("<fmt:message key='encounter.formFemaleAnnual.msgAnyConcerns'/>")</small></i></b></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='encounter.formFemaleAnnual.formNo'/></td>
                            <td colspan="2"><fmt:message key='encounter.formFemaleAnnual.formYes'/></td>
                            <td>&nbsp;</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="smokingNo"
                                    ${page.checked('smokingNo')} /></td>
                            <td><input type="checkbox" name="smokingYes"
                                    ${page.checked('smokingYes')} /></td>
                            <td><fmt:message key='encounter.formFemaleAnnual.formSmoking'/>:
                            </td>
                            <td align="right"><input type="text" name="smoking"
                                                     class="LifestyleReview"
                                                     value="<carlos:encode value="${page.values.smoking}" context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="alcoholNo"
                                    ${page.checked('alcoholNo')} /></td>
                            <td><input type="checkbox" name="alcoholYes"
                                    ${page.checked('alcoholYes')} /></td>
                            <td><fmt:message key='encounter.formFemaleAnnual.formAlcohol'/>:
                            </td>
                            <td align="right"><input type="text" name="alcohol"
                                                     class="LifestyleReview"
                                                     value="<carlos:encode value="${page.values.alcohol}" context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="otcNo"
                                    ${page.checked('otcNo')} /></td>
                            <td><input type="checkbox" name="otcYes"
                                    ${page.checked('otcYes')} /></td>
                            <td><fmt:message key='encounter.formFemaleAnnual.formIllicitDrugs'/>:
                            </td>
                            <td align="right"><input type="text" name="otc"
                                                     class="LifestyleReview"
                                                     value="<carlos:encode value="${page.values.otc}" context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="exerciseNo"
                                    ${page.checked('exerciseNo')} /></td>
                            <td><input type="checkbox" name="exerciseYes"
                                    ${page.checked('exerciseYes')} /></td>
                            <td><fmt:message key='encounter.formFemaleAnnual.formExercise'/></td>
                            <td align="right"><input type="text" name="exercise"
                                                     class="LifestyleReview"
                                                     value="<carlos:encode value="${page.values.exercise}" context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="nutritionNo"
                                    ${page.checked('nutritionNo')} /></td>
                            <td><input type="checkbox" name="nutritionYes"
                                    ${page.checked('nutritionYes')} /></td>
                            <td><fmt:message key='encounter.formFemaleAnnual.formNutrition'/>:
                            </td>
                            <td align="right"><input type="text" name="nutrition"
                                                     class="LifestyleReview"
                                                     value="<carlos:encode value="${page.values.nutrition}" context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="dentalNo"
                                    ${page.checked('dentalNo')} /></td>
                            <td><input type="checkbox" name="dentalYes"
                                    ${page.checked('dentalYes')} /></td>
                            <td><fmt:message key='encounter.formFemaleAnnual.formDentalHygiene'/>:
                            </td>
                            <td align="right"><input type="text" name="dental"
                                                     class="LifestyleReview"
                                                     value="<carlos:encode value="${page.values.dental}" context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="relationshipNo"
                                    ${page.checked('relationshipNo')} /></td>
                            <td valign="top"><input type="checkbox" name="relationshipYes"
                                    ${page.checked('relationshipYes')} /></td>
                            <td valign="top"><fmt:message key='encounter.formFemaleAnnual.formRelationship'/>:
                            </td>
                            <td align="right"><textarea name="relationship"
                                                        class="LifestyleReview"
                                                        rows="2"><carlos:encode value="${page.values.relationship}" context="html"/></textarea>
                            </td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="sexualityNo"
                                    ${page.checked('sexualityNo')} /></td>
                            <td><input type="checkbox" name="sexualityYes"
                                    ${page.checked('sexualityYes')} /></td>
                            <td nowrap="true"><fmt:message key='encounter.formFemaleAnnual.formSexualityRisks'/>:
                            </td>
                            <td align="right"><input type="text" name="sexuality"
                                                     class="LifestyleReview"
                                                     value="<carlos:encode value="${page.values.sexuality}" context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="occupationalNo"
                                    ${page.checked('occupationalNo')} /></td>
                            <td><input type="checkbox" name="occupationalYes"
                                    ${page.checked('occupationalYes')} /></td>
                            <td nowrap="true"><fmt:message key='encounter.formFemaleAnnual.formOccupationalRisks'/>:
                            </td>
                            <td align="right"><input type="text" name="occupational"
                                                     class="LifestyleReview"
                                                     value="<carlos:encode value="${page.values.occupational}" context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="drivingNo"
                                    ${page.checked('drivingNo')} /></td>
                            <td><input type="checkbox" name="drivingYes"
                                    ${page.checked('drivingYes')} /></td>
                            <td nowrap="true"><fmt:message key='encounter.formFemaleAnnual.formDrivingSafety'/>:
                            </td>
                            <td align="right"><input type="text" name="driving"
                                                     class="LifestyleReview"
                                                     value="<carlos:encode value="${page.values.driving}" context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="travelNo"
                                    ${page.checked('travelNo')} /></td>
                            <td><input type="checkbox" name="travelYes"
                                    ${page.checked('travelYes')} /></td>
                            <td nowrap="true"><fmt:message key='encounter.formFemaleAnnual.formForeignTravel'/>:
                            </td>
                            <td align="right"><input type="text" name="travel"
                                                     class="LifestyleReview"
                                                     value="<carlos:encode value="${page.values.travel}" context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="otherNo"
                                    ${page.checked('otherNo')} /></td>
                            <td valign="top"><input type="checkbox" name="otherYes"
                                    ${page.checked('otherYes')} /></td>
                            <td nowrap="true" valign="top"><fmt:message key='encounter.formFemaleAnnual.formOther'/>:
                            </td>
                            <td rowspan="3" align="right"><textarea name="otherLifestyle"
                                                                    class="LifestyleReview"
                                                                    rows="6"><carlos:encode value="${page.values.otherLifestyle}" context="html"/></textarea>
                            </td>
                        </tr>
                    </table>
                </td>
                <td width="100%" valign="top" class="DashedBorder">
                    <table width="100%">
                        <tr>
                            <td width="50%" colspan="2"><b><fmt:message key='encounter.formFemaleAnnual.msgScreeningReview'/>:</b></td>
                        </tr>
                        <tr>
                            <td>&nbsp;</td>
                        </tr>
                        <tr>
                            <td><a
                                    href="#" data-on-click="annual.popup" data-url="${pageContext.request.contextPath}/decision/annualreview/annualreviewplanner?demographic_no=${carlos:forUriComponent(page.demoNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.sessionProviderNo)}"><fmt:message key='encounter.formFemaleAnnual.btnRisk'/></a></td>
                        </tr>
                        
                    </table>
                </td>
            </tr>
        </table>
        <table width="100%" class="tableWithBorder">
            <tr>
                <td colspan="9"><b><fmt:message key='encounter.formFemaleAnnual.msgPhysicalExam'/>:</b></td>
            </tr>
            <tr>
                <td><b><fmt:message key='encounter.formFemaleAnnual.msgVitals'/>: </b></td>
                <td><fmt:message key='encounter.formFemaleAnnual.formBP'/>:
                    <input type="text" name="bprTop" size="5" maxlength="3"
                           value="<carlos:encode value="${page.values.bprTop}" context="htmlAttribute"/>"/>/ <input
                            aria-label="<fmt:message key='encounter.formFemaleAnnual.formBP'/> <fmt:message key='encounter.formFemaleAnnual.msgR'/>"
                            type="text" name="bprBottom" size="5" maxlength="3"
                            value="<carlos:encode value="${page.values.bprBottom}" context="htmlAttribute"/>"/> <fmt:message key='encounter.formFemaleAnnual.msgR'/></td>
                <td align="right"><fmt:message key='encounter.formFemaleAnnual.formPulse'/>:
                </td>
                <td><input type="text" name="pulse" size="10" maxlength="10"
                           value="<carlos:encode value="${page.values.pulse}" context="htmlAttribute"/>"/> /min
                </td>
                <td align="right"><fmt:message key='encounter.formFemaleAnnual.formHeight'/>:
                </td>
                <td><input type="text" name="height" size="10" maxlength="4"
                           value="<carlos:encode value="${page.values.height}" context="htmlAttribute"/>"/> <fmt:message key='encounter.formFemaleAnnual.HeightUnit'/></td>
                <td align="right"><fmt:message key='encounter.formFemaleAnnual.formWeight'/>: <input
                        type="text" name="weight" size="10" maxlength="4"
                        value="<carlos:encode value="${page.values.weight}" context="htmlAttribute"/>"/> <fmt:message key='encounter.formFemaleAnnual.formWeightUnit'/></td>
            <tr>
                <td>&nbsp;</td>
                <td><fmt:message key='encounter.formFemaleAnnual.formBP'/>:
                    <input type="text" name="bplTop" size="5" maxlength="3"
                           value="<carlos:encode value="${page.values.bplTop}" context="htmlAttribute"/>"/>/ <input
                            aria-label="<fmt:message key='encounter.formFemaleAnnual.formBP'/> <fmt:message key='encounter.formFemaleAnnual.msgL'/>"
                            type="text" name="bplBottom" size="5" maxlength="3"
                            value="<carlos:encode value="${page.values.bplBottom}" context="htmlAttribute"/>"/> <fmt:message key='encounter.formFemaleAnnual.msgL'/></td>
                <td align="right"><fmt:message key='encounter.formFemaleAnnual.formRhythm'/>:
                </td>
                <td><input type="text" name="rhythm" size="10" maxlength="10"
                           value="<carlos:encode value="${page.values.rhythm}" context="htmlAttribute"/>"/></td>
                <td align="right"><fmt:message key='encounter.formFemaleAnnual.formUrineDipstick'/>:
                </td>
                <td><input type="text" name="urine" size="20" maxlength="30"
                           value="<carlos:encode value="${page.values.urine}" context="htmlAttribute"/>"/></td>
            </tr>
        </table>
        <table style="page-break-before: always;" width="100%">
            <tr>
                <td rowspan="3">
                    <table width="100%" class="DashedBorder">
                        <tr>
                            <td><b> <fmt:message key='encounter.formFemaleAnnual.msgPhysicalExam'/>: </b></td>
                        </tr>
                        <tr>
                            <td><textarea name="physicalSigns"
                                          class="PhysicalSigns"><carlos:encode value="${page.values.physicalSigns}" context="html"/></textarea>
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
        <table width="100%" class="TableWithBorder">
            <tr>
                <td>
                    <table width="100%">
                        <tr>
                            <td><b><fmt:message key='encounter.formFemaleAnnual.formAssessment'/></b></td>
                        </tr>
                        <tr>
                            <td align="center"><textarea name="assessment"
                                                         class="AssessmentPlan"><carlos:encode value="${page.values.assessment}" context="html"/></textarea>
                            </td>
                        </tr>
                    </table>
                </td>
                <td>
                    <table width="100%">
                        <tr>
                            <td align="center"><b><fmt:message key='encounter.formFemaleAnnual.formPlan'/></b></td>
                        </tr>
                        <tr>
                            <td align="center"><textarea name="plan"
                                                         class="AssessmentPlan"><carlos:encode value="${page.values.plan}" context="html"/></textarea>
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td colspan="2" align="right"><fmt:message key='encounter.formFemaleAnnual.formSignature'/>: <input
                        type="text" name="signature" size="30"
                        value="<carlos:encode value="${page.values.signature}" context="htmlAttribute"/>"/></td>
            </tr>
        </table>
        </td>
        </tr>
        </table>

        <table class="Head hidePrint">
            <tr>
                <td align="left"><input type="submit"
                                        value="<fmt:message key='encounter.formFemaleAnnual.btnSave'/>"
                                        data-on-click="annual.save"/> <input type="submit"
                                                                                       value="<fmt:message key='encounter.formFemaleAnnual.btnSaveExit'/>"
                                                                                       data-on-click="annual.save-exit"/>
                    <input type="submit"
                           value="<fmt:message key='encounter.formFemaleAnnual.btnExit'/>"
                           data-on-click="annual.exit"/> <input type="button"
                                                                          value="<fmt:message key='encounter.formFemaleAnnual.btnPrint'/>"
                                                                          data-on-click="annual.print"/></td>
                <td align='right'><a
                        href="#" data-on-click="annual.popup" data-url="${pageContext.request.contextPath}/decision/annualreview/annualreviewplanner?demographic_no=${carlos:forUriComponent(page.demoNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.sessionProviderNo)}"><fmt:message key='encounter.formFemaleAnnual.btnAnnualReview'/></a></td>
            </tr>
        </table>

    </form>
    </body>
</html>
