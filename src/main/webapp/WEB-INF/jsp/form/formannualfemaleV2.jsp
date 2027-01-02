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
        <title><fmt:message key='encounter.formAnnual.title'/></title>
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
    <fmt:message key="encounter.formAnnual.msgInvalidDatePrefix" var="msgInvalidDate"/>
    <fmt:message key="encounter.Index.msgOscarConsultation" var="msgConsultTitle"/>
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
    <input type="hidden" name="form_class" value="AnnualV2"/>
    <input type="hidden" name="form_link" value="<carlos:encode value="${page.link}" context="htmlAttribute"/>"/>
    <input type="hidden" name="provNo"
           value="<carlos:encode value="${page.provNo}" context="htmlAttribute"/>"/>
    <input type="hidden" name="submit" value="exit"/>

    <table class="Head">
        <!--class="hidePrint"-->
        <tr>
            <td align="left"><input type="submit" value="<fmt:message key='encounter.formFemaleAnnual.btnSave'/>"
                                    data-on-click="annual.save"/> <input type="submit"
                                                                                   value="<fmt:message key='encounter.formFemaleAnnual.btnSaveExit'/>"
                                                                                   data-on-click="annual.save-exit"/>
                <input
                        type="submit" value="<fmt:message key="encounter.formFemaleAnnual.btnExit"/>" data-on-click="annual.exit"/>
                <input type="button" value="<fmt:message key='encounter.formFemaleAnnual.btnPrint'/>"
                       data-on-click="annual.print"/> <input type="button"
                                                                       value="Consult"
                                                                       data-on-click="annual.consult" data-url="${pageContext.request.contextPath}/encounter/oscarConsultationRequest/ViewConsultationFormRequest?de=${carlos:forUriComponent(page.demoNo)}" data-title="${carlos:forHtmlAttribute(msgConsultTitle)}"/>

            </td>
            <td align='right'><a
                    href="#" data-on-click="annual.popup" data-url="${pageContext.request.contextPath}/decision/annualreview/annualreviewplanner?demographic_no=${carlos:forUriComponent(page.demoNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.sessionProviderNo)}"><fmt:message key='encounter.formFemaleAnnual.btnAnnualReview'/></a></td>
        </tr>
    </table>

    <table>
        <tr>
            <td>
                <table cellspacing="3" cellpadding="0" width="100%">
                    <tr>
                        <td><big><i><b><fmt:message key='encounter.formFemaleAnnual.msgAnnualFemaleReview'/></b></i></big></td>
                        <td><b><fmt:message key='encounter.formFemaleAnnual.formName'/>:</b> <input type="text" class="Input" name="pName"
                                                readonly="readonly" size="30"
                                                value="<carlos:encode value="${page.values.pName}" context="htmlAttribute"/>"/></td>
                        <td><b><fmt:message key='encounter.formFemaleAnnual.formAge'/>:</b> <input type="text" class="Input"
                                               readonly="readonly" name="age" size="11"
                                               value="<carlos:encode value="${page.values.age}" context="htmlAttribute"/>"/></td>
                        <td><b><fmt:message key='encounter.formFemaleAnnual.formDate'/></b><small><fmt:message key='encounter.formAnnual.formDateFormat'/></small>: <input type="text"
                                                                           class="Input" name="formDate" size="11"
                                                                           value="<carlos:encode value="${page.values.formDate}" context="htmlAttribute"/>"/>
                        </td>
                    </tr>
                </table>
                <table width="100%" class="FixedTableWithBorder">
                    <tr>
                        <td align="center" valign=top>
                            <table width="100%">
                                <tr>
                                    <td class="HeadingsReqOhip"><fmt:message key='encounter.formAnnual.msgPMHXPSHX'/></td>
                                    <td class="HeadingNotOhip"><fmt:message key='encounter.formFemaleAnnual.updated'/><input type="checkbox"
                                                                             name="pmhxPshxUpdated"
                                            ${page.checked('pmhxPshxUpdated')} /></td>
                                </tr>
                                <tr>
                                    <td class="HeadingsReqOhip"><fmt:message key='encounter.formAnnual.msgFamHx'/></td>
                                    <td class="HeadingNotOhip"><fmt:message key='encounter.formFemaleAnnual.updated'/><input type="checkbox"
                                                                             name="famHxUpdated" ${page.checked('famHxUpdated')} />
                                    </td>
                                </tr>
                                <tr>
                                    <td class="HeadingsReqOhip"><fmt:message key='encounter.formAnnual.msgSocHx'/></td>
                                    <td class="HeadingNotOhip"><fmt:message key='encounter.formFemaleAnnual.updated'/><input type="checkbox"
                                                                             name="socHxUpdated" ${page.checked('socHxUpdated')} />
                                    </td>
                                </tr>
                                <tr>
                                    <td class="HeadingNotOhip"><fmt:message key='encounter.formFemaleAnnual.formAllergies'/></td>
                                    <td class="HeadingNotOhip"><fmt:message key='encounter.formFemaleAnnual.updated'/><input type="checkbox"
                                                                             name="allergiesUpdated"
                                            ${page.checked('allergiesUpdated')} /></td>
                                </tr>
                                <tr>
                                    <td class="HeadingNotOhip"><fmt:message key='encounter.formFemaleAnnual.formMedications'/></td>
                                    <td class="HeadingNotOhip"><fmt:message key='encounter.formFemaleAnnual.updated'/><input type="checkbox"
                                                                             name="medicationsUpdated"
                                            ${page.checked('medicationsUpdated')} /></td>
                                </tr>

                            </table>
                        </td>
                        <td align="center">
                            <table cellspacing=0>
                                <tr>
                                    <td class="HeadingsReqOhip"><fmt:message key='encounter.formFemaleAnnual.formWeight'/>*</td>
                                    <td><input type="text" name="weight"
                                               value="<carlos:encode value="${page.values.weight}" context="htmlAttribute"/>"/></td>
                                <tr>
                                <tr>
                                    <td class="HeadingsReqOhip"><fmt:message key='encounter.formFemaleAnnual.formHeight'/>*</td>
                                    <td><input type="text" name="height"
                                               value="<carlos:encode value="${page.values.height}" context="htmlAttribute"/>"/></td>
                                <tr>
                                <tr>
                                    <td class="HeadingNotOhip"><fmt:message key='encounter.formAnnual.msgWaist90cm'/></td>
                                    <td><input type="text" name="waist"
                                               value="<carlos:encode value="${page.values.waist}" context="htmlAttribute"/>"/></td>
                                <tr>
                                <tr>
                                    <td class="HeadingNotOhip"><fmt:message key='encounter.formFemaleAnnual.formLMP'/>:</td>
                                    <td><input type="text" name="lmp"
                                               value="<carlos:encode value="${page.values.lmp}" context="htmlAttribute"/>"/></td>
                                <tr>
                                <tr>
                                    <td class="HeadingsReqOhip"><fmt:message key='encounter.formFemaleAnnual.formBP'/>*</td>
                                    <td><input type="text" name="BP"
                                               value="<carlos:encode value="${page.values.BP}" context="htmlAttribute"/>"/></td>
                                <tr>
                            </table>
                        </td>
                    </tr>
                </table>
                <br>
                <table class="FixedTableWithBorder">
                    <tr>
                        <td valign="top">
                            <table>
                                <tr>
                                    <td colspan="3" nowrap="true" align=center
                                        class="HeadingsReqOhip"><fmt:message key='encounter.formFemaleAnnual.msgLifestyleReview'/>:
                                    </td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td class="Headings"><fmt:message key='encounter.formFemaleAnnual.formNo'/></td>
                                    <td class="Headings"><fmt:message key='encounter.formFemaleAnnual.btnYes'/></td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>

                                    <td class="listItemReqOhip"><fmt:message key='encounter.formFemaleAnnual.formSmoking'/>*</td>
                                    <td><input type="checkbox" name="smokingNo"
                                            ${page.checked('smokingNo')} /></td>
                                    <td><input type="checkbox" name="smokingYes"
                                            ${page.checked('smokingYes')} /></td>
                                    <td align="right"><input type="text" name="smoking"
                                                             class="LifestyleReview"
                                                             value="<carlos:encode value="${page.values.smoking}" context="htmlAttribute"/>"/></td>
                                </tr>
                                <tr>
                                    <td class="listItemReqOhip"><fmt:message key='encounter.formFemaleAnnual.formAlcohol'/>*</td>
                                    <td><input type="checkbox" name="etohNo"
                                            ${page.checked('etohNo')} /></td>
                                    <td><input type="checkbox" name="etohYes"
                                            ${page.checked('etohYes')} /></td>
                                    <td align="right"><input type="text" name="etoh"
                                                             class="LifestyleReview"
                                                             value="<carlos:encode value="${page.values.etoh}" context="htmlAttribute"/>"/></td>
                                </tr>
                                <tr>
                                    <td class="listItem"><fmt:message key='encounter.formAnnual.msgCaffeine'/></td>
                                    <td><input type="checkbox" name="caffineNo"
                                            ${page.checked('caffineNo')} /></td>
                                    <td><input type="checkbox" name="caffineYes"
                                            ${page.checked('caffineYes')} /></td>
                                    <td align="right"><input type="text" name="caffine"
                                                             class="LifestyleReview"
                                                             value="<carlos:encode value="${page.values.caffine}" context="htmlAttribute"/>"/></td>
                                </tr>

                                <tr>
                                    <td class="listItemReqOhip"><fmt:message key='encounter.formFemaleAnnual.formIllicitDrugs'/>*</td>
                                    <td><input type="checkbox" name="otcNo"
                                            ${page.checked('otcNo')} /></td>
                                    <td><input type="checkbox" name="otcYes"
                                            ${page.checked('otcYes')} /></td>
                                    <td align="right"><input type="text" name="otc"
                                                             class="LifestyleReview"
                                                             value="<carlos:encode value="${page.values.otc}" context="htmlAttribute"/>"/></td>
                                </tr>
                                <tr>
                                    <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.formExercise'/>:</td>
                                    <td><input type="checkbox" name="exerciseNo"
                                            ${page.checked('exerciseNo')} /></td>
                                    <td><input type="checkbox" name="exerciseYes"
                                            ${page.checked('exerciseYes')} /></td>
                                    <td align="right"><input type="text" name="exercise"
                                                             class="LifestyleReview"
                                                             value="<carlos:encode value="${page.values.exercise}" context="htmlAttribute"/>"/></td>
                                </tr>
                                <tr>
                                    <td class="listItemReqOhip"><fmt:message key='encounter.formFemaleAnnual.formNutrition'/>:</td>
                                    <td><input type="checkbox" name="nutritionNo"
                                            ${page.checked('nutritionNo')} /></td>
                                    <td><input type="checkbox" name="nutritionYes"
                                            ${page.checked('nutritionYes')} /></td>
                                    <td align="right"><input type="text" name="nutrition"
                                                             class="LifestyleReview"
                                                             value="<carlos:encode value="${page.values.nutrition}" context="htmlAttribute"/>"/></td>
                                </tr>
                                <tr>
                                    <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.formDentalHygiene'/>:</td>
                                    <td><input type="checkbox" name="dentalNo"
                                            ${page.checked('dentalNo')} /></td>
                                    <td><input type="checkbox" name="dentalYes"
                                            ${page.checked('dentalYes')} /></td>
                                    <td align="right"><input type="text" name="dental"
                                                             class="LifestyleReview"
                                                             value="<carlos:encode value="${page.values.dental}" context="htmlAttribute"/>"/></td>
                                </tr>
                                <tr>
                                    <td nowrap="true" class="listItem"><fmt:message key='encounter.formFemaleAnnual.formOccupationalRisks'/>:</td>
                                    <td><input type="checkbox" name="occupationalNo"
                                            ${page.checked('occupationalNo')} /></td>
                                    <td><input type="checkbox" name="occupationalYes"
                                            ${page.checked('occupationalYes')} /></td>
                                    <td align="right"><input type="text" name="occupational"
                                                             class="LifestyleReview"
                                                             value="<carlos:encode value="${page.values.occupational}" context="htmlAttribute"/>"/></td>
                                </tr>
                                <tr>
                                    <td nowrap="true" class="listItem"><fmt:message key='encounter.formFemaleAnnual.formForeignTravel'/>:
                                    </td>
                                    <td><input type="checkbox" name="travelNo"
                                            ${page.checked('travelNo')} /></td>
                                    <td><input type="checkbox" name="travelYes"
                                            ${page.checked('travelYes')} /></td>
                                    <td align="right"><input type="text" name="travel"
                                                             class="LifestyleReview"
                                                             value="<carlos:encode value="${page.values.travel}" context="htmlAttribute"/>"/></td>
                                </tr>
                                <tr>
                                    <td nowrap="true" class="listItem"><fmt:message key='encounter.formFemaleAnnual.formSexualHealthRelationships'/></td>
                                    <td><input type="checkbox" name="sexualityNo"
                                            ${page.checked('sexualityNo')} /></td>
                                    <td><input type="checkbox" name="sexualityYes"
                                            ${page.checked('sexualityYes')} /></td>
                                    <td align="right"><input type="text" name="sexuality"
                                                             class="LifestyleReview"
                                                             value="<carlos:encode value="${page.values.sexuality}" context="htmlAttribute"/>"/></td>
                                </tr>
                            </table>
                        </td>
                        <td>
                            <table width="100%">
                                <tr>
                                    <td colspan="4" align="center" class="HeadingsReqOhip"><fmt:message key='encounter.formFemaleAnnual.formFunctionalInquiry'/></td>

                                </tr>
                                <tr>
                                    <td>&nbsp;</td>
                                    <td class="Headings">N</td>
                                    <td class="Headings">AbN</td>
                                    <td>&nbsp;</td>
                                </tr>
                                <tr>
                                    <td align="left" nowrap="true"
                                        title="(sleep, energy, wt. loss, appetite, etc.)"
                                        class="listItemReqOhip"><fmt:message key='encounter.formAnnual.msgGeneral'/>
                                    </td>
                                    <td><input type="checkbox" name="generalN"
                                            ${page.checked('generalN')} /></td>
                                    <td><input type="checkbox" name="generalAbN"
                                            ${page.checked('generalAbN')} /></td>
                                    <td align="right"><input type="text" name="general"
                                                             class="SystemsReview"
                                                             value="<carlos:encode value="${page.values.general}" context="htmlAttribute"/>"/></td>
                                </tr>

                                <tr>
                                    <td align="left" nowrap="true" class="listItemReqOhip"><fmt:message key='encounter.formAnnual.msgHn'/></td>
                                    <td><input type="checkbox" name="headN"
                                            ${page.checked('headN')} /></td>
                                    <td><input type="checkbox" name="headAbN"
                                            ${page.checked('headAbN')} /></td>
                                    <td align="right"><input type="text" name="head"
                                                             class="SystemsReview"
                                                             value="<carlos:encode value="${page.values.head}" context="htmlAttribute"/>"/></td>
                                </tr>
                                <tr>
                                    <td class="listItemReqOhip"><fmt:message key='encounter.formAnnual.msgChest'/></td>
                                    <td><input type="checkbox" name="chestN"
                                            ${page.checked('chestN')} /></td>
                                    <td><input type="checkbox" name="chestAbN"
                                            ${page.checked('chestAbN')} /></td>
                                    <td align="right"><input type="text" name="chest"
                                                             class="SystemsReview"
                                                             value="<carlos:encode value="${page.values.chest}" context="htmlAttribute"/>"/></td>
                                </tr>
                                <tr>
                                    <td class="listItemReqOhip"><fmt:message key='encounter.formAnnual.msgCvs'/></td>
                                    <td><input type="checkbox" name="cvsN"
                                            ${page.checked('cvsN')} /></td>
                                    <td><input type="checkbox" name="cvsAbN"
                                            ${page.checked('cvsAbN')} /></td>
                                    <td align="right"><input type="text" name="cvs"
                                                             class="SystemsReview"
                                                             value="<carlos:encode value="${page.values.cvs}" context="htmlAttribute"/>"/></td>
                                </tr>
                                <tr>
                                    <td class="listItemReqOhip"><fmt:message key='encounter.formAnnual.msgGi'/></td>
                                    <td><input type="checkbox" name="giN"
                                            ${page.checked('giN')} /></td>
                                    <td><input type="checkbox" name="giAbN"
                                            ${page.checked('giAbN')} /></td>
                                    <td align="right"><input type="text" name="gi"
                                                             class="SystemsReview"
                                                             value="<carlos:encode value="${page.values.gi}" context="htmlAttribute"/>"/></td>
                                </tr>
                                <tr>
                                    <td class="listItemReqOhip"><fmt:message key='encounter.formAnnual.msgGu'/></td>
                                    <td><input type="checkbox" name="guN"
                                            ${page.checked('guN')} /></td>
                                    <td><input type="checkbox" name="guAbN"
                                            ${page.checked('guAbN')} /></td>
                                    <td align="right"><input type="text" name="gu"
                                                             class="SystemsReview"
                                                             value="<carlos:encode value="${page.values.gu}" context="htmlAttribute"/>"/></td>
                                </tr>
                                <tr>
                                    <td class="listItemReqOhip"><fmt:message key='encounter.formAnnual.msgCns'/></td>
                                    <td><input type="checkbox" name="cnsN"
                                            ${page.checked('cnsN')} /></td>
                                    <td><input type="checkbox" name="cnsAbN"
                                            ${page.checked('cnsAbN')} /></td>
                                    <td align="right"><input type="text" name="cns"
                                                             class="SystemsReview"
                                                             value="<carlos:encode value="${page.values.cns}" context="htmlAttribute"/>"/></td>
                                </tr>
                                <tr>
                                    <td class="listItemReqOhip"><fmt:message key='encounter.formAnnual.msgMsk'/></td>
                                    <td><input type="checkbox" name="mskN"
                                            ${page.checked('mskN')} /></td>
                                    <td><input type="checkbox" name="mskAbN"
                                            ${page.checked('mskAbN')} /></td>
                                    <td align="right"><input type="text" name="msk"
                                                             class="SystemsReview"
                                                             value="<carlos:encode value="${page.values.msk}" context="htmlAttribute"/>"/></td>
                                </tr>
                                <tr>
                                    <td class="listItemReqOhip"><fmt:message key='encounter.formAnnual.msgSkin'/></td>
                                    <td><input type="checkbox" name="skinN"
                                            ${page.checked('skinN')} /></td>
                                    <td><input type="checkbox" name="skinAbN"
                                            ${page.checked('skinAbN')} /></td>
                                    <td align="right"><input type="text" name="skin"
                                                             class="SystemsReview"
                                                             value="<carlos:encode value="${page.values.skin}" context="htmlAttribute"/>"/></td>
                                </tr>
                                <tr>
                                    <td class="listItemReqOhip"><fmt:message key='encounter.formAnnual.msgMood'/></td>
                                    <td><input type="checkbox" name="moodN"
                                            ${page.checked('moodN')} /></td>
                                    <td><input type="checkbox" name="moodAbN"
                                            ${page.checked('moodAbN')} /></td>
                                    <td align="right"><input type="text" name="mood"
                                                             class="SystemsReview"
                                                             value="<carlos:encode value="${page.values.mood}" context="htmlAttribute"/>"/></td>
                                </tr>
                                <tr>
                                    <td valign="top" class="listItem"><fmt:message key='encounter.formAnnual.msgOther'/></td>
                                    <td valign="top"><input type="checkbox" name="otherN"
                                            ${page.checked('otherN')} /></td>
                                    <td valign="top"><input type="checkbox" name="otherAbN"
                                            ${page.checked('otherAbN')} /></td>
                                    <td align="right"><textarea name="other"
                                                                class="SystemsReview"
                                                                style="height: 50px;"><carlos:encode value="${page.values.other}" context="html"/></textarea>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                </table>
                <br>
                <table class="FixedTableWithBorder">
                    <tr>
                        <td>
                            <table>
                                <tr>
                                    <td>
                                        <table>
                                            <tr>
                                                <td>
                                                    <table>
                                                        <tr>
                                                            <td class="HeadingsReqOhip"><fmt:message key='encounter.formAnnual.msgHn'/></td>
                                                            <td class="Headings">N</td>
                                                            <td class="Headings">AbN</td>
                                                            <td>&nbsp;</td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgEyes'/></td>
                                                            <td><input type="checkbox" name="eyesN"
                                                                    ${page.checked('eyesN')} /></td>
                                                            <td><input type="checkbox" name="eyesAbN"
                                                                    ${page.checked('eyesAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="eyes"
                                                                       value="<carlos:encode value="${page.values.eyes}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgEars'/></td>
                                                            <td><input type="checkbox" name="earsN"
                                                                    ${page.checked('earsN')} /></td>
                                                            <td><input type="checkbox" name="earsAbN"
                                                                    ${page.checked('earsAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="ears"
                                                                       value="<carlos:encode value="${page.values.ears}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgOropharynx'/></td>
                                                            <td><input type="checkbox" name="oropharynxN"
                                                                    ${page.checked('oropharynxN')} /></td>
                                                            <td><input type="checkbox" name="oropharynxAbN"
                                                                    ${page.checked('oropharynxAbN')} />
                                                            </td>
                                                            <td><input type="text" class="OnExam" name="oropharynx"
                                                                       value="<carlos:encode value="${page.values.oropharynx}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgThyroid'/></td>
                                                            <td><input type="checkbox" name="thyroidN"
                                                                    ${page.checked('thyroidN')} /></td>
                                                            <td><input type="checkbox" name="thyroidAbN"
                                                                    ${page.checked('thyroidAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="thyroid"
                                                                       value="<carlos:encode value="${page.values.thyroid}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgLNodes'/></td>
                                                            <td><input type="checkbox" name="lnodesN"
                                                                    ${page.checked('lnodesN')} /></td>
                                                            <td><input type="checkbox" name="lnodesAbN"
                                                                    ${page.checked('lnodesAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="lnodes"
                                                                       value="<carlos:encode value="${page.values.lnodes}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td colspan=4>&nbsp;</td>
                                                        </tr>
                                                        <tr>
                                                            <td class="HeadingsReqOhip">CHEST:*</td>
                                                            <td class="Headings">N</td>
                                                            <td class="Headings">AbN</td>
                                                            <td>&nbsp;</td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgClear'/></td>
                                                            <td><input type="checkbox" name="clearN"
                                                                    ${page.checked('clearN')} /></td>
                                                            <td><input type="checkbox" name="clearAbN"
                                                                    ${page.checked('clearAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="clear"
                                                                       value="<carlos:encode value="${page.values.clear}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem">A/E = bilat:</td>
                                                            <td><input type="checkbox" name="bilatN"
                                                                    ${page.checked('bilatN')} /></td>
                                                            <td><input type="checkbox" name="bilatAbN"
                                                                    ${page.checked('bilatAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="bilat"
                                                                       value="<carlos:encode value="${page.values.bilat}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgWheezes'/></td>
                                                            <td><input type="checkbox" name="wheezesN"
                                                                    ${page.checked('wheezesN')} /></td>
                                                            <td><input type="checkbox" name="wheezesAbN"
                                                                    ${page.checked('wheezesAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="wheezes"
                                                                       value="<carlos:encode value="${page.values.wheezes}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgCrackles'/></td>
                                                            <td><input type="checkbox" name="cracklesN"
                                                                    ${page.checked('cracklesN')} /></td>
                                                            <td><input type="checkbox" name="cracklesAbN"
                                                                    ${page.checked('cracklesAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="crackles"
                                                                       value="<carlos:encode value="${page.values.crackles}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgOther'/></td>
                                                            <td colspan=2>&nbsp;</td>
                                                            <td><input type="text" class="OnExam" name="chestOther"
                                                                       value="<carlos:encode value="${page.values.chestOther}" context="htmlAttribute"/>"/>
                                                            </td>

                                                        </tr>
                                                        <tr>
                                                            <td colspan=4>&nbsp;</td>
                                                        </tr>
                                                        <tr>
                                                            <td class="HeadingsReqOhip">CVS*</td>
                                                            <td class="Headings">N</td>
                                                            <td class="Headings">AbN</td>
                                                            <td>&nbsp;</td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItemReqOhip">S1,S2*:</td>
                                                            <td><input type="checkbox" name="s1s2N"
                                                                    ${page.checked('s1s2N')} /></td>
                                                            <td><input type="checkbox" name="s1s2AbN"
                                                                    ${page.checked('s1s2AbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="s1s2"
                                                                       value="<carlos:encode value="${page.values.s1s2}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgMurmur'/></td>
                                                            <td><input type="checkbox" name="murmurN"
                                                                    ${page.checked('murmurN')} /></td>
                                                            <td><input type="checkbox" name="murmurAbN"
                                                                    ${page.checked('murmurAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="murmur"
                                                                       value="<carlos:encode value="${page.values.murmur}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgPeriphPulse'/></td>
                                                            <td><input type="checkbox" name="periphPulseN"
                                                                    ${page.checked('periphPulseN')} /></td>
                                                            <td><input type="checkbox" name="periphPulseAbN"
                                                                    ${page.checked('periphPulseAbN')} />
                                                            </td>
                                                            <td><input type="text" class="OnExam" name="periphPulse"
                                                                       value="<carlos:encode value="${page.values.periphPulse}" context="htmlAttribute"/>"
                                                                />
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgEdema'/></td>
                                                            <td><input type="checkbox" name="edemaN"
                                                                    ${page.checked('edemaN')} /></td>
                                                            <td><input type="checkbox"
                                                                       name="edemaAbN"${page.checked('edemaAbN')}
                                                                />
                                                            </td>
                                                            <td><input type="text" class="OnExam" name="edema"
                                                                       value="<carlos:encode value="${page.values.edema}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgJvp'/></td>
                                                            <td><input type="checkbox" name="jvpN"
                                                                    ${page.checked('jvpN')} /></td>
                                                            <td><input type="checkbox"
                                                                       name="jvpAbN" ${page.checked('jvpAbN')}
                                                                />
                                                            </td>
                                                            <td><input type="text" class="OnExam" name="jvp"
                                                                       value="<carlos:encode value="${page.values.jvp}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItemReqOhip"><fmt:message key='encounter.formAnnual.msgHrRhythm'/></td>
                                                            <td><input type="checkbox" name="rhythmN"
                                                                    ${page.checked('rhythmN')} /></td>
                                                            <td><input type="checkbox" name="rhythmAbN"
                                                                    ${page.checked('rhythmAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="rhythm"
                                                                       value="<carlos:encode value="${page.values.rhythm}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItemReqOhip">BP:*</td>
                                                            <td><input type="checkbox" name="chestbpN"
                                                                    ${page.checked('chestbpN')} /></td>
                                                            <td><input type="checkbox" name="chestbpAbN"
                                                                    ${page.checked('chestbpAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="chestbp"
                                                                       value="<carlos:encode value="${page.values.chestbp}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgOther'/></td>
                                                            <td colspan=2>&nbsp;</td>
                                                            <td><input type="text" class="OnExam" name="cvsOther"
                                                                       value="<carlos:encode value="${page.values.cvsOther}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>


                                                    </table>
                                                </td>
                                            </tr>


                                        </table>
                                    </td>
                                </tr>
                            </table>
                        </td>
                        <td>
                            <table>
                                <tr>
                                    <td>
                                        <table>
                                            <tr>
                                                <td>
                                                    <table>
                                                        <tr>
                                                            <td class="HeadingsReqOhip"><fmt:message key='encounter.formAnnual.msgBreasts'/></td>
                                                            <td class="Headings">N</td>
                                                            <td class="Headings">AbN</td>
                                                            <td>&nbsp;</td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgLeft'/></td>
                                                            <td><input type="checkbox" name="breastLeftN"
                                                                    ${page.checked('breastLeftN')} /></td>
                                                            <td><input type="checkbox" name="breastLeftAbN"
                                                                    ${page.checked('breastLeftAbN')} />
                                                            </td>
                                                            <td><input type="text" class="OnExam" name="breastLeft"
                                                                       value="<carlos:encode value="${page.values.breastLeft}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgRight'/></td>
                                                            <td><input type="checkbox" name="breastRightN"
                                                                    ${page.checked('breastRightN')} /></td>
                                                            <td><input type="checkbox" name="breastRightAbN"
                                                                    ${page.checked('breastRightAbN')} />
                                                            </td>
                                                            <td><input type="text" class="OnExam" name="breastRight"
                                                                       value="<carlos:encode value="${page.values.breastRight}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td colspan=4>&nbsp;</td>
                                                        </tr>

                                                        <tr>
                                                            <td class="HeadingsReqOhip"><fmt:message key='encounter.formAnnual.msgAbd'/></td>
                                                            <td class="Headings">N</td>
                                                            <td class="Headings">AbN</td>
                                                            <td>&nbsp;</td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgSoft'/></td>
                                                            <td><input type="checkbox" name="softN"
                                                                    ${page.checked('softN')} /></td>
                                                            <td><input type="checkbox" name="softAbN"
                                                                    ${page.checked('softAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="soft"
                                                                       value="<carlos:encode value="${page.values.soft}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgTender'/></td>
                                                            <td><input type="checkbox" name="tenderN"
                                                                    ${page.checked('tenderN')} /></td>
                                                            <td><input type="checkbox" name="tenderAbN"
                                                                    ${page.checked('tenderAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="tender"
                                                                       value="<carlos:encode value="${page.values.tender}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgBs'/></td>
                                                            <td><input type="checkbox" name="bsN"
                                                                    ${page.checked('bsN')} /></td>
                                                            <td><input type="checkbox" name="bsAbN"
                                                                    ${page.checked('bsAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="bs"
                                                                       value="<carlos:encode value="${page.values.bs}" context="htmlAttribute"/>"/></td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgHepatomeg'/></td>
                                                            <td><input type="checkbox" name="hepatomegN"
                                                                    ${page.checked('hepatomegN')} /></td>
                                                            <td><input type="checkbox" name="hepatomegAbN"
                                                                    ${page.checked('hepatomegAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="hepatomeg"
                                                                       value="<carlos:encode value="${page.values.hepatomeg}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgSplenomeg'/></td>
                                                            <td><input type="checkbox" name="splenomegN"
                                                                    ${page.checked('splenomegN')} /></td>
                                                            <td><input type="checkbox" name="splenomegAbN"
                                                                    ${page.checked('splenomegAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="splenomeg"
                                                                       value="<carlos:encode value="${page.values.splenomeg}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgMasses'/></td>
                                                            <td><input type="checkbox" name="massesN"
                                                                    ${page.checked('massesN')} /></td>
                                                            <td><input type="checkbox" name="massesAbN"
                                                                    ${page.checked('massesAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="masses"
                                                                       value="<carlos:encode value="${page.values.masses}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem"><fmt:message key='encounter.formAnnual.msgRectal'/></td>
                                                            <td><input type="checkbox" name="rectalN"
                                                                    ${page.checked('rectalN')} /></td>
                                                            <td><input type="checkbox" name="rectalAbN"
                                                                    ${page.checked('rectalAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="rectal"
                                                                       value="<carlos:encode value="${page.values.rectal}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td colspan=4>&nbsp;</td>
                                                        </tr>

                                                        <tr>
                                                            <td class="HeadingsReqOhip"><fmt:message key='encounter.formAnnual.msgGenitalia'/></td>
                                                            <td class="Headings">N</td>
                                                            <td class="Headings">AbN</td>
                                                            <td>&nbsp;</td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem">Cx:</td>
                                                            <td><input type="checkbox" name="cxN"
                                                                    ${page.checked('cxN')} /></td>
                                                            <td><input type="checkbox" name="cxAbN"
                                                                    ${page.checked('cxAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="cx"
                                                                       value="<carlos:encode value="${page.values.cx}" context="htmlAttribute"/>"/></td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem">Bimanual:</td>
                                                            <td><input type="checkbox" name="bimanualN"
                                                                    ${page.checked('bimanualN')} /></td>
                                                            <td><input type="checkbox" name="bimanualAbN"
                                                                    ${page.checked('bimanualAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="bimanual"
                                                                       value="<carlos:encode value="${page.values.bimanual}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem">Adnexa:</td>
                                                            <td><input type="checkbox" name="adnexaN"
                                                                    ${page.checked('adnexaN')} /></td>
                                                            <td><input type="checkbox" name="adnexaAbN"
                                                                    ${page.checked('adnexaAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="adnexa"
                                                                       value="<carlos:encode value="${page.values.adnexa}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td class="listItem">Pap:</td>
                                                            <td><input type="checkbox" name="papN"
                                                                    ${page.checked('papN')} /></td>
                                                            <td><input type="checkbox" name="papAbN"
                                                                    ${page.checked('papAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="pap"
                                                                       value="<carlos:encode value="${page.values.pap}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td colspan=4>&nbsp;</td>
                                                        </tr>

                                                        <tr>
                                                            <td class="HeadingsReqOhip"><fmt:message key='encounter.formAnnual.msgMsk'/></td>
                                                            <td><input type="checkbox" name="exammskN"
                                                                    ${page.checked('exammskN')} /></td>
                                                            <td><input type="checkbox" name="exammskAbN"
                                                                    ${page.checked('exammskAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="exammsk"
                                                                       value="<carlos:encode value="${page.values.exammsk}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td colspan=4>&nbsp;</td>
                                                        </tr>

                                                        <tr>
                                                            <td class="HeadingsReqOhip"><fmt:message key='encounter.formAnnual.msgSkin'/></td>
                                                            <td><input type="checkbox" name="examskinN"
                                                                    ${page.checked('examskinN')} /></td>
                                                            <td><input type="checkbox" name="examskinAbN"
                                                                    ${page.checked('examskinAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="examskin"
                                                                       value="<carlos:encode value="${page.values.examskin}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td colspan=4>&nbsp;</td>
                                                        </tr>

                                                        <tr>
                                                            <td class="HeadingsReqOhip"><fmt:message key='encounter.formAnnual.msgCns'/></td>
                                                            <td><input type="checkbox" name="examcnsN"
                                                                    ${page.checked('examcnsN')} /></td>
                                                            <td><input type="checkbox" name="examcnsAbN"
                                                                    ${page.checked('examcnsAbN')} /></td>
                                                            <td><input type="text" class="OnExam" name="examcns"
                                                                       value="<carlos:encode value="${page.values.examcns}" context="htmlAttribute"/>"/>
                                                            </td>
                                                        </tr>
                                                    </table>
                                                </td>
                                            </tr>

                                        </table>
                                    </td>
                                </tr>
                            </table>

                        </td>
                    </tr>
                </table>
                <br>
                <table class="FixedTableWithBorder">
                    <tr>
                        <td>
                            <table width="100%">
                                <tr>
                                    <td><b><fmt:message key='encounter.formAnnual.msgImpressionPlan'/></b></td>
                                </tr>
                                <tr>
                                    <td align="center"><textarea name="impressionPlan"
                                                                 class="ImpressionPlan"><carlos:encode value="${page.values.impressionPlan}" context="html"/></textarea>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                </table>
                <br>


                <table class="FixedTableWithBorder">
                    <tr>
                        <td class="bottomBorder">
                            <table border=0 width="100%" cellspacing="0" cellpadding="0">
                                <tr>
                                    <td colspan=3>
                                        <table cellspacing="0" cellpadding="0" width="100%" border=0>
                                            <tr>
                                                <td class="HeadingsReqOhip" width="200"><fmt:message key='encounter.formFemaleAnnual.sectionSexualHealth'/></td>
                                                <td class="HeadingsReqOhip">G</td>
                                                <td class="HeadingsReqOhip">T</td>
                                                <td class="HeadingsReqOhip">P</td>
                                                <td class="HeadingsReqOhip">A</td>
                                                <td class="HeadingsReqOhip">L</td>
                                                <td class="HeadingsReqOhip">PAP</td>
                                            </tr>
                                        </table>
                                    </td>

                                </tr>
                                <tr>
                                    <td colspan=3 class="listItem"><fmt:message key='encounter.formAnnual.msgPreviousHxStis'/></td>
                                </tr>
                                <tr>
                                    <td colspan=3 class="listItem"><fmt:message key='encounter.formAnnual.msgContraception'/></td>
                                </tr>
                                <tr>
                                    <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.preconceptiveCounselling'/></td>
                                    <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.folateHx'/></td>
                                    <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.rubella'/></td>
                                </tr>
                                <tr>
                                    <td class="listItem">&nbsp;</td>
                                    <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.varicellaToxo'/></td>
                                    <td class="listItem">&nbsp;</td>
                                </tr>
                                <tr>
                                    <td colspan=3 class="listItem"><fmt:message key='encounter.formAnnual.msgSexualDysfunction'/></td>
                                </tr>
                                <tr>
                                    <td colspan=3 class="listItem"><fmt:message key='encounter.formAnnual.msgSafeSex'/></td>
                                </tr>
                            </table>
                        </td>
                        <td class="bottomBorder"><textarea class="ToDos" rows=6
                                                           name="toDoSexualHealth"><carlos:encode value="${page.values.toDoSexualHealth}" context="html"/></textarea>
                        </td>
                    </tr>
                    <tr>
                        <td class="bottomBorder" valign="top">
                            <table cellspacing=0 cellpadding=0 width="100%">
                                <tr>
                                    <td class="HeadingsReqOhip"><fmt:message key='encounter.formAnnual.msgObesity'/></td>
                                    <td class="listItem">BMI(>27)</td>
                                    <td align=right class="listItem"><fmt:message key='encounter.formAnnual.msgLevelB'/></td>
                                </tr>
                            </table>
                        </td>
                        <td class="bottomBorder"><textarea class="ToDos" rows=2
                                                           name="toDoObesity"><carlos:encode value="${page.values.toDoObesity}" context="html"/></textarea>
                        </td>
                    </tr>
                    <tr>
                        <td class="bottomBorder">
                            <table width="100%" cellspacing=0 cellpadding=0>
                                <tr>
                                    <td valign=top class="HeadingsReqOhip"><fmt:message key='encounter.formFemaleAnnual.cholesterol'/></td>
                                    <td>
                                        <table>
                                            <tr>
                                                <td colspan=2 class="listItem"><fmt:message key='encounter.formFemaleAnnual.cholesterolRiskIntro'/></td>
                                            </tr>
                                            <tr>
                                                <td colspan=2 class="HeadingsReqOhip"><fmt:message key='encounter.formFemaleAnnual.riskFactors'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.cad'/></td>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.dm'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.pvd'/></td>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.stigOfIncLipids'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.cvd'/></td>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.famHxCad'/></td>
                                            </tr>
                                            <tr>
                                                <td colspan=2 class="listItem"><fmt:message key='encounter.formFemaleAnnual.carotidDisease'/></td>
                                            </tr>
                                            <tr>
                                                <td colspan=2 class="listItem"><fmt:message key='encounter.formFemaleAnnual.famHxHypertension'/></td>
                                            </tr>
                                        </table>
                                    </td>
                                    <td align=right valign=top class="listItem">Level C</td>
                                </tr>


                            </table>
                        </td>
                        <td class="bottomBorder"><textarea class="ToDos" rows=8
                                                           name="toDoCholesterol"><carlos:encode value="${page.values.toDoCholesterol}" context="html"/></textarea>
                        </td>
                    </tr>
                    <tr>
                        <td class="bottomBorder">
                            <table width="100%" cellspacing=0 cellpadding=0>
                                <tr>
                                    <td class="HeadingsReqOhip"><fmt:message key='encounter.formFemaleAnnual.osteoporosis'/></td>
                                    <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.osteoporosisCriteria'/></td>
                                    <td align="right" class="listItem">Level A</td>
                                </tr>
                            </table>
                            <table>
                                <tr>
                                    <td valign=top class="listItem">
                                        <table>
                                            <tr>
                                                <td class="HeadingsReqOhip"><fmt:message key='encounter.formFemaleAnnual.majorRfs'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.compressionFx'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.fragilityFxOver40'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.famHxHipFx'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.glucocorticoidsOver3Months'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.malabsorption'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.primaryHyperthyroidism'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.osteopeniaOnXray'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.menopauseUnder45'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.increasedFallsRisk'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.hypogonadism'/></td>
                                            </tr>
                                        </table>
                                    </td>
                                    <td valign=top>
                                        <table>
                                            <tr>
                                                <td class="HeadingsReqOhip"><fmt:message key='encounter.formFemaleAnnual.minorRfs'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.ra'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.clinicalHyperthyroidism'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.anticonvulsants'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.wtUnder57kg'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.smoking'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.etoh'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.excessiveCaffeine'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.decreasedDietaryCalcium'/></td>
                                            </tr>
                                        </table>

                                    </td>
                                </tr>
                            </table>
                            <table>
                                <tr>
                                    <td colspan=2 class="listItem"><fmt:message key='encounter.formFemaleAnnual.screeningFrequencies'/></td>
                                </tr>
                                <td class="listItem">&nbsp;&nbsp;&nbsp;&nbsp;</td>
                                <td class="listItem">Annually if at risk for rapid bone loss
                                    (steroids, immobility)<br>
                                    q2 to 3 years for TC that increases bone mineral density slowly
                                    (calcitonin)<br>
                                    Ca<sup>2+</sup> / Vit D req: Age > 50 yes Ca<sup>2+</sup> 1500mg /
                                    Vit D 800 IU OD
                                </td>
                            </table>
                        </td>
                        <td class="bottomBorder"><textarea class="ToDos" rows=19
                                                           name="toDoOsteoporosis"><carlos:encode value="${page.values.toDoOsteoporosis}" context="html"/></textarea>
                        </td>
                    </tr>
                    <tr>
                        <td class="bottomBorder">
                            <table width=100%>
                                <tr>
                                    <td rowspan=3 valign=top class="HeadingsReqOhip"><fmt:message key='encounter.formFemaleAnnual.paps'/></td>
                                    <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.papAnnualAfterSexuallyActive'/></td>
					<td align=right class="listItem"><fmt:message key='encounter.formAnnual.msgLevelB'/></td>
                                </tr>
                                <tr>
                                    <td colspan=2 class="listItem"><fmt:message key='encounter.formFemaleAnnual.papIfNX3'/></td>
                                </tr>
                                <tr>
                                    <td colspan=2 class="listItem"><fmt:message key='encounter.formFemaleAnnual.papIf4N10Years'/></td>
                                </tr>
                            </table>
                        </td>
                        <td class="bottomBorder"><textarea class="ToDos" rows=3
                                                           name="toDoPAPs"><carlos:encode value="${page.values.toDoPAPs}" context="html"/></textarea>
                        </td>
                    </tr>
                    <tr>
                        <td class="bottomBorder" valign=top width="100%">
                            <table width="100%" valign="top">
                                <tr>
                                    <td class="HeadingsReqOhip"><fmt:message key='encounter.formFemaleAnnual.mammogram'/></td>
                                    <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.mammogramAge50to69'/></td>
                                    <td align=right class="listItem">Level A</td>
                                </tr>
                            </table>
                        </td>
                        <td class="bottomBorder"><textarea class="ToDos" rows=3
                                                           name="toDoMammogram"><carlos:encode value="${page.values.toDoMammogram}" context="html"/></textarea>
                        </td>

                    </tr>
                    <tr>
                        <td class="bottomBorder">
                            <table>
                                <tr>
                                    <td class="HeadingsReqOhip"><fmt:message key='encounter.formFemaleAnnual.colorectalCa'/></td>
                                </tr>
                                <tr>
                                    <td valign=top>
                                        <table>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.colorectalAnnualFob'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.colorectalHighRiskSigColonoscopy'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.colorectalGeneticScreening'/></td>
                                            </tr>
                                        </table>
                                    </td>
                                    <td>
                                        <table>
                                            <tr>
                                                <td class="HeadingsReqOhip"><fmt:message key='encounter.formFemaleAnnual.colorectalRfs'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.fps'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.polyps'/></td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.famHxColonCa'/>
                                                <td>
                                            </tr>
                                            <tr>
                                                <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.endometrialBreastOvarianCa'/></td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>
                            </table>
                        </td>
                        <td class="bottomBorder"><textarea class="ToDos" rows=7
                                                           name="toDoColorectal"><carlos:encode value="${page.values.toDoColorectal}" context="html"/></textarea>
                        </td>

                    </tr>
                    <tr>
                        <td class="bottomBorder">
                            <table width="100%">
                                <tr>
                                    <td rowspan=4 class="HeadingsReqOhip" valign="top"><fmt:message key='encounter.formFemaleAnnual.elderly'/>
                                    </td>
                                    <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.falls'/></td>
                                    <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.homeSafety'/></td>
                                </tr>
                                <tr>
                                    <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.vision'/></td>
                                    <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.driving'/></td>
                                </tr>
                                <tr>
                                    <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.hearing'/></td>
                                    <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.afib'/></td>
                                </tr>
                                <tr>
                                    <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.cognition'/></td>
                                    <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.abuse'/></td>
                                </tr>
                            </table>
                        </td>
                        <td class="bottomBorder"><textarea class="ToDos" rows=5
                                                           name="toDoElderly"><carlos:encode value="${page.values.toDoElderly}" context="html"/></textarea>
                        </td>
                    </tr>
                    <tr>
                        <td class="bottomBorder">
                            <table>
                                <tr>
                                    <td width=200 class="HeadingsReqOhip"><fmt:message key='encounter.formFemaleAnnual.immunization'/></td>
                                    <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.td'/><input type="checkbox"
                                                                  name="immunizationtd"
                                            ${page.checked('immunizationtd')} /></td>
                                    <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.pneumovax'/><input type="checkbox"
                                                                         name="immunizationPneumovax"
                                            ${page.checked('immunizationPneumovax')} /></td>
                                    <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.flu'/><input type="checkbox"
                                                                   name="immunizationFlu"
                                            ${page.checked('immunizationFlu')} /></td>
                                    <td class="listItem"><fmt:message key='encounter.formFemaleAnnual.menjugate'/><input type="checkbox"
                                                                         name="immunizationMenjugate"
                                            ${page.checked('immunizationMenjugate')} /></td>
                                </tr>
                            </table>
                        </td>
                        <td class="bottomBorder"><textarea class="ToDos" rows=3
                                                           name="toDoImmunization"><carlos:encode value="${page.values.toDoImmunization}" context="html"/></textarea>
                        </td>
                    </tr>

                </table>

                <br>
                <table class="FixedTableWithBorder">
                    <tr>
                        <td colspan="2" align="right"><fmt:message key='encounter.formFemaleAnnual.signature'/> <input type="text"
                                                                        name="signature" size="30"
                                                                        value="<carlos:encode value="${page.values.signature}" context="htmlAttribute"/>"/>
                        </td>
                    </tr>
                </table>

                <table class="Head hidePrint">
                    <tr>
                        <td align="left"><input type="submit" value="<fmt:message key='encounter.formFemaleAnnual.btnSave'/>"
                                                data-on-click="annual.save"/> <input type="submit"
                                                                                               value="<fmt:message key='encounter.formFemaleAnnual.btnSaveExit'/>"
                                                                                               data-on-click="annual.save-exit"/>
                            <input type="submit" value="<fmt:message key='encounter.formFemaleAnnual.btnExit'/>"
                                   data-on-click="annual.exit"/> <input type="button"
                                                                                  value="<fmt:message key='encounter.formFemaleAnnual.btnPrint'/>"
                                                                                  data-on-click="annual.print"/>
                        </td>
                        <td align='right'><a
                                href="#" data-on-click="annual.popup" data-url="${pageContext.request.contextPath}/decision/annualreview/annualreviewplanner?demographic_no=${carlos:forUriComponent(page.demoNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.sessionProviderNo)}"><fmt:message key='encounter.formFemaleAnnual.btnAnnualReview'/></a></td>
                    </tr>
                </table>

                </form>

    </body>
</html>
