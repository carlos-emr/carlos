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
        <title><fmt:message key="form.formBCAR2020pg4.title"/></title>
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
        -->
    </head>

<body bgproperties="fixed">
    <div id="maincontent">
        <div id="content_bar" class="innertube">
            <form action="${pageContext.request.contextPath}/form/BCAR2020Save" method="post" data-start="bcar2020" data-settings="${carlos:forJsonAttribute(page.settings)}">
                <input type="hidden" id="demographicNo" name="demographicNo" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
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
                            <a href="#" data-on-click="bcar2020.page-change" data-page-no="6" class="small10"><fmt:message key="form.formBCAR2020pg3.link.attachments"/></a>
                            |
                            <b>
                                <a href="#" data-on-click="bcar2020.page-change" data-page-no="4" class="small10"><fmt:message key="form.formBCAR2020pg3.link.referencePage1"/></a>
                            </b>
                            |
                            <a href="#" data-on-click="bcar2020.page-change" data-page-no="5" class="small10"><fmt:message key="form.formBCAR2020pg3.link.referencePage2"/></a>
                        </td>
                    </tr>
                </table>

                <!-- Page Heading -->
                <table width="100%" border="0" cellspacing="0" cellpadding="1">
                    <tr>
                        <th align="left"><fmt:message key="form.formBCAR2020pg4.heading.record"/> <font size="-2"><fmt:message key="form.formBCAR2020pg3.heading.subtitle"/></font></th>
                    </tr>
                </table>

                <table width="100%" border="0" cellspacing="1" cellpadding="1" class="small9">
                    <tr>
                        <td>
                            <fmt:message key="form.original.pictureMissing"/>
                        </td>
                    </tr>
                    <tr>
                        <table width="100%" border="1" cellspacing="0" cellpadding="0" class="reference-table">
                            <tr>
                                <td>
                                    <div class="reference-header-1">
                                        <fmt:message key="form.formBCAR2020pg4.heading.discussionTopics"/>
                                    </div>
                                </td>
                            </tr>

                            <!-- 1st-3rd Trimester -->
                            <tr>
                                <td>
                                    <div class="reference-header-2">
                                        <fmt:message key="form.formBCAR2020pg4.heading.trimester"/>
                                    </div>
                                </td>
                            </tr>
                            <tr>
                                <td>
                                    <table width="100%" border="0" cellspacing="0" cellpadding="3"
                                           class="reference-table">
                                        <tr>
                                            <td width="25%">
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_1st3rdTrimesterNutrition" ${page.checked('c_1st3rdTrimesterNutrition')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.nutritionFolicAcid"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_1st3rdTrimesterWeightGain" ${page.checked('c_1st3rdTrimesterWeightGain')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.healthyWeightGain"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_1st3rdTrimesterPhysicalActivity" ${page.checked('c_1st3rdTrimesterPhysicalActivity')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.physicalActivity"/>
                                                </div>
                                            </td>
                                            <td width="25%">
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_1st3rdTrimesterOccupation" ${page.checked('c_1st3rdTrimesterOccupation')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.occupationalConcerns"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_1st3rdTrimesterPersonalSafety" ${page.checked('c_1st3rdTrimesterPersonalSafety')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.personalSafety"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_1st3rdTrimesterSupportSystem" ${page.checked('c_1st3rdTrimesterSupportSystem')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.supportSystem"/>
                                                </div>
                                            </td>
                                            <td width="25%">
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_1st3rdTrimesterMentalHealth" ${page.checked('c_1st3rdTrimesterMentalHealth')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.mentalHealth"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_1st3rdTrimesterSubstanceUse" ${page.checked('c_1st3rdTrimesterSubstanceUse')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.substanceUse"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_1st3rdTrimesterSexualActivity" ${page.checked('c_1st3rdTrimesterSexualActivity')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.sexualActivity"/>
                                                </div>
                                            </td>
                                            <td width="25%">
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_1st3rdTrimesterImmunization" ${page.checked('c_1st3rdTrimesterImmunization')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.immunization"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_1st3rdTrimesterVBAC" ${page.checked('c_1st3rdTrimesterVBAC')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.vbacCounseling"/>
                                                </div>
                                            </td>
                                        </tr>
                                    </table>
                                </td>
                            </tr>

                            <!-- 1st Trimester -->
                            <tr>
                                <td>
                                    <div class="reference-header-2">
                                        <fmt:message key="form.formBCAR2020pg4.heading.firstTrimester"/>
                                    </div>
                                </td>
                            </tr>
                            <tr>
                                <td>
                                    <table width="100%" border="0" cellspacing="0" cellpadding="3"
                                           class="reference-table">
                                        <tr>
                                            <td width="25%">
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_1stTrimesterNausea" ${page.checked('c_1stTrimesterNausea')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.nauseaVomiting"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_1stTrimesterSafety" ${page.checked('c_1stTrimesterSafety')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.safety"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_1stTrimesterOralHealth" ${page.checked('c_1stTrimesterOralHealth')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.oralHealth"/>
                                                </div>
                                            </td>
                                            <td width="25%">
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_1stTrimesterExposures" ${page.checked('c_1stTrimesterExposures')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.exposures"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_1stTrimesterTravel" ${page.checked('c_1stTrimesterTravel')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.travel"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_1stTrimesterGeneticScreening" ${page.checked('c_1stTrimesterGeneticScreening')} />
                                                    Prenatal genetic screening
                                                </div>
                                            </td>
                                            <td width="25%">
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_1stTrimesterEarlyLoss" ${page.checked('c_1stTrimesterEarlyLoss')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.earlyPregnancyLoss"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_1stTrimesterRoutine" ${page.checked('c_1stTrimesterRoutine')} />
                                                    Routine prenatal care, emergency contact/ on-call providers
                                                </div>
                                            </td>
                                            <td width="25%">
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_1stTrimesterBreastfeeding" ${page.checked('c_1stTrimesterBreastfeeding')} />
                                                    Breastfeeding: attitudes/beliefs
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_1stTrimesterQualityEducation" ${page.checked('c_1stTrimesterQualityEducation')} />
                                                    Quality educational resources
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_1stTrimesterPublicServices" ${page.checked('c_1stTrimesterPublicServices')} />
                                                    Public health services / programs
                                                </div>
                                            </td>
                                        </tr>
                                    </table>
                                </td>
                            </tr>

                            <!-- 2nd Trimester -->
                            <tr>
                                <td>
                                    <div class="reference-header-2">
                                        2nd Trimester
                                    </div>
                                </td>
                            </tr>
                            <tr>
                                <td>
                                    <table width="100%" border="0" cellspacing="0" cellpadding="3"
                                           class="reference-table">
                                        <tr>
                                            <td width="25%">
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_2ndTrimesterBleeding" ${page.checked('c_2ndTrimesterBleeding')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.bleeding"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_2ndTrimesterPretermLabour" ${page.checked('c_2ndTrimesterPretermLabour')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.pretermLabourSignsSymptoms"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_2ndTrimesterPROM" ${page.checked('c_2ndTrimesterPROM')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.prom"/>
                                                </div>
                                            </td>
                                            <td width="25%">
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_2ndTrimesterLifestyle" ${page.checked('c_2ndTrimesterLifestyle')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.lifestyleAndSocialRiskAssessment"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_2ndTrimesterGestationalDiab" ${page.checked('c_2ndTrimesterGestationalDiab')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.gestationalDiabetesScreening"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_2ndTrimesterPrenatalClasses" ${page.checked('c_2ndTrimesterPrenatalClasses')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.prenatalClasses"/>
                                                </div>
                                            </td>
                                            <td width="25%">
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_2ndTrimesterBirthOptions" ${page.checked('c_2ndTrimesterBirthOptions')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.birthOptionsAndPracticesThatPromoteHealthyBirth"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_2ndTrimesterBirthPlan" ${page.checked('c_2ndTrimesterBirthPlan')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.birthPlanTravelOtherCommunity"/>
                                                </div>
                                            </td>
                                            <td width="25%">
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_2ndTrimesterBreastfeeding" ${page.checked('c_2ndTrimesterBreastfeeding')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.breastfeedingAndImportanceOfImmediateUninterruptedSkinToSkinCare"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_2ndTrimesterPostpartumContra" ${page.checked('c_2ndTrimesterPostpartumContra')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.postpartumContraception"/>
                                                </div>
                                            </td>
                                        </tr>
                                    </table>
                                </td>
                            </tr>

                            <!-- 3rd Trimester -->
                            <tr>
                                <td>
                                    <div class="reference-header-2">
                                        3rd Trimester
                                    </div>
                                </td>
                            </tr>
                            <tr>
                                <td>
                                    <table width="100%" border="0" cellspacing="0" cellpadding="3"
                                           class="reference-table">
                                        <tr>
                                            <td width="25%">
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_3rdTrimesterFetalMovement" ${page.checked('c_3rdTrimesterFetalMovement')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.fetalMovement"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_3rdTrimesterEmergencyContact" ${page.checked('c_3rdTrimesterEmergencyContact')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.emergencyContactOnCallProviders"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_3rdTrimesterECV" ${page.checked('c_3rdTrimesterECV')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.ecvBreechDeliveryElectiveCesareanDeliveryIfApplicable"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_3rdTrimesterIndicationsInduction" ${page.checked('c_3rdTrimesterIndicationsInduction')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.indicationsForInductionOfLabour"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_3rdTrimesterSignsLabour" ${page.checked('c_3rdTrimesterSignsLabour')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.signsSymptomsOfLabourAndAdmissionTiming"/>
                                                </div>
                                            </td>
                                            <td width="25%">
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_3rdTrimesterBirthPlan" ${page.checked('c_3rdTrimesterBirthPlan')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.birthPlanLabourSupportPainManagement"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_3rdTrimesterPotentialInterventions" ${page.checked('c_3rdTrimesterPotentialInterventions')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.potentialInterventionsBloodProducts"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_3rdTrimesterGenitalHerpes" ${page.checked('c_3rdTrimesterGenitalHerpes')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.genitalHerpesSuppression"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_3rdTrimesterGBSScreening" ${page.checked('c_3rdTrimesterGBSScreening')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.gbsScreeningProphylaxis"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_3rdTrimesterCordBloodBanking" ${page.checked('c_3rdTrimesterCordBloodBanking')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.cordBloodBanking"/>
                                                </div>
                                            </td>
                                            <td width="25%">
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_3rdTrimesterErythromycin" ${page.checked('c_3rdTrimesterErythromycin')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.erythromycinOphthalmiaProphylaxisTreatment"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_3rdTrimesterVitaminK" ${page.checked('c_3rdTrimesterVitaminK')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.vitaminKProphylaxis"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_3rdTrimesterNewbornCare" ${page.checked('c_3rdTrimesterNewbornCare')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.newbornCareScreeningCircumcisionFollowup"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_3rdTrimesterBreastfeeding" ${page.checked('c_3rdTrimesterBreastfeeding')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.breastfeedingAdjustmentSkillsSupport"/>
                                                </div>
                                            </td>
                                            <td width="25%">
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_3rdTrimesterPostpartumCare" ${page.checked('c_3rdTrimesterPostpartumCare')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.postpartumCare"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_3rdTrimesterPostpartumContraception" ${page.checked('c_3rdTrimesterPostpartumContraception')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.postpartumContraception"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_3rdTrimesterDischargePlanning" ${page.checked('c_3rdTrimesterDischargePlanning')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.dischargePlanningCarSeatSafety"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_3rdTrimesterInfantSleep" ${page.checked('c_3rdTrimesterInfantSleep')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.infantSafeSleep"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_3rdTrimesterWorkPlan" ${page.checked('c_3rdTrimesterWorkPlan')} />
                                                    <fmt:message key="form.formBCAR2020pg4.label.workPlanMaternityLeave"/>
                                                </div>
                                                <div class="reference-pad">
                                                    <input type="checkbox"
                                                           name="c_3rdTrimesterEPDSScreening" ${page.checked('c_3rdTrimesterEPDSScreening')} />
                                                    EPDS screening
                                                </div>
                                            </td>
                                        </tr>
                                    </table>
                                </td>
                            </tr>
                        </table>
                    </tr>
                </table>

            </form>
        </div>
    </div>

    <div id="print-dialog" title="<fmt:message key='form.formBCAR2020pg3.title.print'/>">
        <p class="validateTips"></p>
        <p><fmt:message key="form.formBCAR2020pg3.msg.saveBeforePrint"/></p>
        <div>
            <input type="checkbox" data-on-click="bcar2020.print-select-all" id="print_all"
                   class="text ui-widget-content ui-corner-all"/>
            <label for="print_all" class="small10"><fmt:message key="form.formBCAR2020pg3.label.selectAll"/></label>
        </div>
        <form>
            <fieldset>
                <input type="checkbox" name="print_pr1" id="print_pr1" class="text ui-widget-content ui-corner-all"/>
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
                <input type="checkbox" name="print_pr4" id="print_pr4" checked="checked"
                       class="text ui-widget-content ui-corner-all"/>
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
