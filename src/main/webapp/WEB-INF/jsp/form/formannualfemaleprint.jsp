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
        <title><fmt:message key='encounter.formFemaleAnnualPrint.title'/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/annualStyle.css"/>
        <carlos:stylesheet href="/form/print.css" media="print"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosAnnualForm.js" defer="defer"/>
    </head>

    <body class="printAnnual" style="margin: 0">

    <input type="hidden" name="demographic_no"
           value="<carlos:encode value="${page.values.getOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
    <input type="hidden" name="ID"
           value="<carlos:encode value="${page.values.getOrDefault('ID', '0')}" context="htmlAttribute"/>"/>
    <input type="hidden" name="provider_no"
           value="<carlos:encode value="${page.provNo}" context="htmlAttribute"/>"/>
    <input type="hidden" name="formCreated"
           value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
    <input type="hidden" name="formEdited"
           value="<carlos:encode value="${page.values.formEdited}" context="htmlAttribute"/>"/>
    <input type="hidden" name="provNo"
           value="<carlos:encode value="${page.provNo}" context="htmlAttribute"/>"/>

    <table class="Header">
        <tr>
            <td align="left"><input type="button" value="<fmt:message key='global.btnPrint'/>"
                                    data-on-click="annual.print-direct"/> <input type="button"
                                                                                    value="Close"
                                                                                    data-on-click="annual.close"/>
            </td>
        </tr>
    </table>

    <table cellspacing="3" cellpadding="0" width="100%">
        <tr>
            <td><big><i><b><fmt:message key='encounter.formFemaleAnnualPrint.msgAnnualFemaleHealthReview'/></b></i></big>
            </td>
            <td><b><fmt:message key='encounter.formFemaleAnnualPrint.msgName'/>:</b> <carlos:encode value="${page.values.pName}" context="html"/>
            </td>
            <td><b><fmt:message key='encounter.formFemaleAnnualPrint.msgAge'/>:</b> <carlos:encode value="${page.values.age}" context="html"/>
            </td>
            <td><b><fmt:message key='encounter.formFemaleAnnualPrint.msgDate'/></b><small>(yyyy/mm/dd)</small>:
                <carlos:encode value="${page.values.formDate}" context="html"/>
            </td>
        </tr>
    </table>
    <table width="100%">
        <tr>
            <td rowspan="4" width="55%">
                <table class="DashedBorder" width="100%">
                    <tr>
                        <td><b><fmt:message key='encounter.formFemaleAnnualPrint.msgCurrentConcerns'/>:</b></td>
                    </tr>
                    <tr>
                        <td valign="top" width="30%"
                            style="height: 480px;"><carlos:encode value="${page.values.currentConcerns}" context="html"/>
                        </td>
                    </tr>
                    <tr>
                        <td align="center"><fmt:message key='encounter.formFemaleAnnualPrint.msgSeeChart'/><br>
                            ${carlos:forHtmlContent(page.checkMark('currentConcernsNo'))} &nbsp;<fmt:message key='encounter.formFemaleAnnualPrint.msgNo'/>&nbsp;&nbsp;&nbsp;
                            ${carlos:forHtmlContent(page.checkMark('currentConcernsYes'))}
                            &nbsp;<fmt:message key='encounter.formFemaleAnnualPrint.msgyes'/></td>
                    </tr>
                </table>
            </td>
            <td>
                <table>
                    <tr>
                        <td colspan="3"><b><fmt:message key='encounter.formFemaleAnnualPrint.msgSystemReview'/>:</b></td>
                        <td>&nbsp;</td>
                    </tr>
                    <tr>
                        <td><b><fmt:message key='encounter.formFemaleAnnualPrint.msgN'/></b></td>
                        <td colspan="2"><b><fmt:message key='encounter.formFemaleAnnualPrint.msgAbN'/></b></td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('headN'))}
                        </td>
                        <td>${carlos:forHtmlContent(page.checkMark('headAbN'))}
                        </td>
                        <td align="left" nowrap="true"><fmt:message key='encounter.formFemaleAnnualPrint.msgHeadNeck'/>:
                        </td>
                        <td style="text-align: left;"><carlos:encode value="${page.values.head}" context="html"/>
                        </td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('respN'))}
                        </td>
                        <td>${carlos:forHtmlContent(page.checkMark('respAbN'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgResp'/>:
                        </td>
                        <td style="text-align: left;"><carlos:encode value="${page.values.resp}" context="html"/>
                        </td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('cardioN'))}
                        </td>
                        <td>${carlos:forHtmlContent(page.checkMark('cardioAbN'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgCardio'/>:
                        </td>
                        <td style="text-align: left;"><carlos:encode value="${page.values.cardio}" context="html"/>
                        </td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('giN'))}
                        </td>
                        <td>${carlos:forHtmlContent(page.checkMark('giAbN'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgGI'/>:
                        </td>
                        <td style="text-align: left;"><carlos:encode value="${page.values.gi}" context="html"/>
                        </td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('guN'))}
                        </td>
                        <td>${carlos:forHtmlContent(page.checkMark('guAbN'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgGU'/>:
                        </td>
                        <td style="text-align: left;"><carlos:encode value="${page.values.gu}" context="html"/>
                        </td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('skinN'))}
                        </td>
                        <td>${carlos:forHtmlContent(page.checkMark('skinAbN'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgSkin'/>:
                        </td>
                        <td style="text-align: left;"><carlos:encode value="${page.values.skin}" context="html"/>
                        </td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('mskN'))}
                        </td>
                        <td>${carlos:forHtmlContent(page.checkMark('mskAbN'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.MSK'/>:
                        </td>
                        <td style="text-align: left;"><carlos:encode value="${page.values.msk}" context="html"/>
                        </td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('endocrinN'))}
                        </td>
                        <td>${carlos:forHtmlContent(page.checkMark('endocrinAbN'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgEndocrin'/>:
                        </td>
                        <td style="text-align: left;"><carlos:encode value="${page.values.endocrin}" context="html"/>
                        </td>
                    </tr>
                    <tr>
                        <td style="vertical-align: top;">${carlos:forHtmlContent(page.checkMark('otherN'))}
                        </td>
                        <td style="vertical-align: top;">${carlos:forHtmlContent(page.checkMark('otherAbN'))}
                        </td>
                        <td valign="top"><fmt:message key='encounter.formFemaleAnnualPrint.msgOther'/>:
                        </td>
                        <td style="text-align: left;"><carlos:encode value="${page.values.other}" context="html"/>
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
                        <td style="white-space: nowrap;"><fmt:message key='encounter.formFemaleAnnualPrint.msgGTPAL'/>&nbsp; ${carlos:forHtmlContent(page.checkMark('noGtpalRevisions'))}
                            <fmt:message key='encounter.formFemaleAnnualPrint.msgNo'/> ${carlos:forHtmlContent(page.checkMark('yesGtpalRevisions'))}
                            <fmt:message key='encounter.formFemaleAnnualPrint.msgyes'/><br>
                            ${carlos:forHtmlContent(page.checkMark('frontSheet'))} <fmt:message key='encounter.formFemaleAnnualPrint.msgFrontSheet'/></td>
                    </tr>
                    <tr>
                        <td>&nbsp;</td>
                        <td>&nbsp;</td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgLMP'/><small>(yyyy/mm/dd)</small>:
                            <carlos:encode value="${page.values.lmp}" context="html"/><br>
                            <fmt:message key='encounter.formFemaleAnnualPrint.msgMenopause'/>: <carlos:encode value="${page.values.menopause}" context="html"/>
                            /<fmt:message key='encounter.formFemaleAnnualPrint.msgMenopauseUnit'/></td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('papSmearsN'))}
                        </td>
                        <td>${carlos:forHtmlContent(page.checkMark('papSmearsAbN'))}
                        </td>
                        <td nowrap="true"><fmt:message key='encounter.formFemaleAnnualPrint.msgPreviousPaoSmears'/>:
                            <carlos:encode value="${page.values.papSmears}" context="html"/>
                        </td>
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
                        <td colspan="4"><fmt:message key='encounter.formFemaleAnnualPrint.msgReview'/>:
                        </td>
                    </tr>
                    <tr>
                        <td>&nbsp;</td>
                        <td>${carlos:forHtmlContent(page.checkMark('drugs'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgDrugs'/></td>
                        <td>&nbsp;</td>
                        <td style="text-align: right;">${carlos:forHtmlContent(page.checkMark('medSheet'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgMedSheet'/></td>
                    </tr>
                    <tr>
                        <td>&nbsp;</td>
                        <td>${carlos:forHtmlContent(page.checkMark('allergies'))}
                        </td>
                        <td colspan="2" nowrap="true"><fmt:message key='encounter.formFemaleAnnualPrint.msgAllergies'/></td>
                        <td style="text-align: right;">${carlos:forHtmlContent(page.checkMark('frontSheet1'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgFrontSheet'/></td>
                    </tr>
                    <tr>
                        <td>&nbsp;</td>
                        <td>${carlos:forHtmlContent(page.checkMark('familyHistory'))}
                        </td>
                        <td colspan="2"><fmt:message key='encounter.formFemaleAnnualPrint.msgFamilyHist'/></td>
                        <td style="text-align: right;">${carlos:forHtmlContent(page.checkMark('frontSheet2'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgFrontSheet'/></td>
                    </tr>
                </table>
            </td>
        </tr>
    </table>
    <table width="100%">
        <tr>
            <td class="DashedBorder" width="50%">
                <table>
                    <tr>
                        <td colspan="3" nowrap="true"><b><fmt:message key='encounter.formFemaleAnnualPrint.msgLifestyle'/>:</b></td>
                        <td><b><i><small>("Any concerns with ...?")</small></i></b></td>
                    </tr>
                    <tr>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgNo'/></td>
                        <td colspan="2"><fmt:message key='encounter.formFemaleAnnualPrint.msgyes'/></td>
                        <td>&nbsp;</td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('smokingNo'))}
                        </td>
                        <td>${carlos:forHtmlContent(page.checkMark('smokingYes'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgSmoking'/>:
                        </td>
                        <td style="text-align: right;"><carlos:encode value="${page.values.smoking}" context="html"/>
                        </td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('alcoholNo'))}
                        </td>
                        <td>${carlos:forHtmlContent(page.checkMark('alcoholYes'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgAlcohol'/>:
                        </td>
                        <td style="text-align: right;"><carlos:encode value="${page.values.alcohol}" context="html"/>
                        </td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('otcNo'))}
                        </td>
                        <td>${carlos:forHtmlContent(page.checkMark('otcYes'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgIllicitDrugs'/>:
                        </td>
                        <td style="text-align: right;"><carlos:encode value="${page.values.otc}" context="html"/>
                        </td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('exerciseNo'))}
                        </td>
                        <td>${carlos:forHtmlContent(page.checkMark('exerciseYes'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgExercise'/></td>
                        <td style="text-align: right;"><carlos:encode value="${page.values.exercise}" context="html"/>
                        </td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('nutritionNo'))}
                        </td>
                        <td>${carlos:forHtmlContent(page.checkMark('nutritionYes'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgNutrition'/>:
                        </td>
                        <td style="text-align: right;"><carlos:encode value="${page.values.nutrition}" context="html"/>
                        </td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('dentalNo'))}
                        </td>
                        <td>${carlos:forHtmlContent(page.checkMark('dentalYes'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgDentalHygiene'/>:
                        </td>
                        <td style="text-align: right;"><carlos:encode value="${page.values.dental}" context="html"/>
                        </td>
                    </tr>
                    <tr>
                        <td style="vertical-align: top;">${carlos:forHtmlContent(page.checkMark('relationshipNo'))}
                        </td>
                        <td style="vertical-align: top;">${carlos:forHtmlContent(page.checkMark('relationshipYes'))}
                        </td>
                        <td valign="top"><fmt:message key='encounter.formFemaleAnnualPrint.msgRelationshipIssues'/>:
                        </td>
                        <td style="text-align: right;"><carlos:encode value="${page.values.relationship}" context="html"/>
                        </td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('sexualityNo'))}
                        </td>
                        <td>${carlos:forHtmlContent(page.checkMark('sexualityYes'))}
                        </td>
                        <td nowrap="true"><fmt:message key='encounter.formFemaleAnnualPrint.msgSexualityRisks'/>:
                        </td>
                        <td style="text-align: right;"><carlos:encode value="${page.values.sexuality}" context="html"/>
                        </td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('occupationalNo'))}
                        </td>
                        <td>${carlos:forHtmlContent(page.checkMark('occupationalYes'))}
                        </td>
                        <td nowrap="true"><fmt:message key='encounter.formFemaleAnnualPrint.msgOccupationalRisks'/>:
                        </td>
                        <td style="text-align: right;"><carlos:encode value="${page.values.occupational}" context="html"/>
                        </td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('drivingNo'))}
                        </td>
                        <td>${carlos:forHtmlContent(page.checkMark('drivingYes'))}
                        </td>
                        <td nowrap="true"><fmt:message key='encounter.formFemaleAnnualPrint.msgDrivingSafety'/>:
                        </td>
                        <td style="text-align: right;"><carlos:encode value="${page.values.driving}" context="html"/>
                        </td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('travelNo'))}
                        </td>
                        <td>${carlos:forHtmlContent(page.checkMark('travelYes'))}
                        </td>
                        <td nowrap="true"><fmt:message key='encounter.formFemaleAnnualPrint.msgForeignTravel'/>:
                        </td>
                        <td style="text-align: right;"><carlos:encode value="${page.values.travel}" context="html"/>
                        </td>
                    </tr>
                    <tr>
                        <td style="vertical-align: top;">${carlos:forHtmlContent(page.checkMark('otherNo'))}
                        </td>
                        <td style="vertical-align: top;">${carlos:forHtmlContent(page.checkMark('otherYes'))}
                        </td>
                        <td nowrap="true" valign="top"><fmt:message key='encounter.formFemaleAnnualPrint.msgOther'/>:
                        </td>
                        <td rowspan="3" style="text-align: right;"><carlos:encode value="${page.values.otherLifestyle}" context="html"/>
                        </td>
                    </tr>
                </table>
            </td>
            <td width="100%" valign="top" class="DashedBorder">
                <table width="100%">
                    <tr>
                        <td width="50%" colspan="2"><b><fmt:message key='encounter.formFemaleAnnualPrint.msgScreeningReview'/>:</b></td>
                    </tr>
                    <tr>
                        <td>&nbsp;</td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('mammogram'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgMammogram'/></td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('breast'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgBreastSelfTest'/></td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('pap'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgPapSmear'/></td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('femaleImmunization'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgImmunization'/></td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('precontraceptive'))}
                        </td>
                        <td nowrap="true"><fmt:message key='encounter.formFemaleAnnualPrint.msgprecontraceptive'/></td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('femaleCardiac'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgCardiacRisk'/></td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('osteoporosis'))}
                        </td>
                        <td><fmt:message key='encounter.formFemaleAnnualPrint.msgOsteoporosis'/></td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('femaleOther1c'))}
                        </td>
                        <td><carlos:encode value="${page.values.femaleOther1}" context="html"/>
                        </td>
                    </tr>
                    <tr>
                        <td>${carlos:forHtmlContent(page.checkMark('femaleOther2c'))}
                        </td>
                        <td><carlos:encode value="${page.values.femaleOther2}" context="html"/>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
    </table>
    <table width="100%" class="tableWithBorder">
        <tr>
            <td colspan="9"><b><fmt:message key='encounter.formFemaleAnnualPrint.msgPhysicalExam'/>:</b></td>
        </tr>
        <tr>
            <td><b><fmt:message key='encounter.formFemaleAnnualPrint.msgVitals'/>: </b></td>
            <td><fmt:message key='encounter.formFemaleAnnualPrint.msgBP'/>: <carlos:encode value="${page.values.bprTop}" context="html"/>/
                <carlos:encode value="${page.values.bprBottom}" context="html"/> <fmt:message key='encounter.formFemaleAnnualPrint.msgR'/></td>
            <td align="right"><fmt:message key='encounter.formFemaleAnnualPrint.msgPulse'/>:
            </td>
            <td><carlos:encode value="${page.values.pulse}" context="html"/> <fmt:message key='encounter.formFemaleAnnualPrint.msgPulseUnit'/></td>
            <td align="right"><fmt:message key='encounter.formFemaleAnnualPrint.msgHeight'/>:
            </td>
            <td><carlos:encode value="${page.values.height}" context="html"/> <fmt:message key='encounter.formFemaleAnnualPrint.msgHeightUnit'/></td>
            <td style="text-align: right;"><fmt:message key='encounter.formFemaleAnnualPrint.msgWeight'/>: <carlos:encode value="${page.values.weight}" context="html"/>
                <fmt:message key='encounter.formFemaleAnnualPrint.msgWeightUnit'/></td>
        <tr>
            <td>&nbsp;</td>
            <td><fmt:message key='encounter.formFemaleAnnualPrint.msgBP'/>: <carlos:encode value="${page.values.bplTop}" context="html"/>/
                <carlos:encode value="${page.values.bplBottom}" context="html"/> <fmt:message key='encounter.formFemaleAnnualPrint.msgL'/></td>
            <td align="right"><fmt:message key='encounter.formFemaleAnnualPrint.msgRhythm'/>:
            </td>
            <td><carlos:encode value="${page.values.rhythm}" context="html"/>
            </td>
            <td align="right"><fmt:message key='encounter.formFemaleAnnualPrint.msgUrineDipstick'/>:
            </td>
            <td><carlos:encode value="${page.values.urine}" context="html"/>
            </td>
        </tr>
    </table>
    <table style="page-break-before: always;" width="100%">
        <tr>
            <td rowspan="3">
                <table width="100%" class="DashedBorder">
                    <tr>
                        <td><b> <fmt:message key='encounter.formFemaleAnnualPrint.msgPhysicalSigns'/>: </b></td>
                    </tr>
                    <tr>
                        <td class="physicalSigns"><carlos:encode value="${page.values.physicalSigns}" context="html"/>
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
                        <td><b><fmt:message key='encounter.formFemaleAnnualPrint.msgAssessment'/></b></td>
                    </tr>
                    <tr>
                        <td style="text-align: center;" class="assessmentPlan"><carlos:encode value="${page.values.assessment}" context="html"/>
                        </td>
                    </tr>
                </table>
            </td>
            <td>
                <table width="100%">
                    <tr>
                        <td align="center"><b><fmt:message key='encounter.formFemaleAnnualPrint.msgPlan'/></b></td>
                    </tr>
                    <tr>
                        <td style="text-align: center;" class="assessmentPlan"><carlos:encode value="${page.values.plan}" context="html"/>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td colspan="2" style="text-align: right;"><fmt:message key='encounter.formFemaleAnnualPrint.msgSignature'/>: <carlos:encode value="${page.values.signature}" context="html"/>
            </td>
        </tr>
    </table>


    <table class="Header">
        <tr>
            <td align="left"><input type="button" value="<fmt:message key='global.btnPrint'/>"
                                    data-on-click="annual.print-direct"/> <input type="button"
                                                                                    value="Close"
                                                                                    data-on-click="annual.close"/>
            </td>
        </tr>
    </table>


    </body>
</html>
