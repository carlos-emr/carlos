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
        <title><fmt:message key="form.selfAssessment.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosClinicalPartB.js" defer="defer"/>
    </head>
    <body bgproperties="fixed" topmargin="0" leftmargin="0" rightmargin="0" bgcolor="#eeeeee">
    <fmt:message key="global.msgWannaSave" var="msgWannaSave"/>
    <fmt:message key="global.msgSaveExit" var="msgSaveExit"/>
    <fmt:message key="global.msgNotSave" var="msgNotSave"/>
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
          data-start="clinicalPartB"
          data-resize="768x768"
          data-msg-wanna-save="${carlos:forHtmlAttribute(msgWannaSave)}"
          data-msg-save-exit="${carlos:forHtmlAttribute(msgSaveExit)}"
          data-msg-not-save="${carlos:forHtmlAttribute(msgNotSave)}">
        <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.values.getOrDefault('demographic_no', '0'))}"/>
        <input type="hidden" name="formCreated" value="${carlos:forHtmlAttribute(page.values['formCreated'])}"/>
        <input type="hidden" name="form_class" value="SelfAssessment"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
        <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.values.getOrDefault('demographic_no', '0'))}"/>
        <input type="hidden" name="doc_name" value="${carlos:forHtmlAttribute(page.values['doc_name'])}"/>
        <input type="hidden" name="submit" value="exit"/>

        <table cellpadding="0" cellspacing="0" border="1" align="center" width="803" bordercolor="#000001">
            <COL WIDTH=433>
            <TR>
                <TD COLSPAN=2 WIDTH=785 VALIGN=TOP BGCOLOR="#000000">
                    <OL>
                        <LI><P><font color="#ffffff" STYLE="font-size: 14pt" FACE="Arial, serif"><B><fmt:message key="form.selfAssessment.id"/></B></FONT></P>
                        </LI>
                    </OL>
                </TD>
            </TR>
            <TR VALIGN=TOP>
                <TD WIDTH=335>
                    <p><fmt:message key="form.selfAssessment.name"/> <input type="text" name="name" value="${carlos:forHtmlAttribute(page.values['name'])}" readonly></FONT>
                    </P>
                    <p><fmt:message key="form.selfAssessment.sex"/> <input type="text" name="sex" value="${carlos:forHtmlAttribute(page.values['sex'])}" readonly></FONT>
                    </P>
                    <p><fmt:message key="form.selfAssessment.dob"/> <input type="text" name="p_birthdate" value="${carlos:forHtmlAttribute(page.values['p_birthdate'])}"
                                   readonly></FONT></P>
                </TD>
                <TD WIDTH=433>
                    <p><fmt:message key="form.selfAssessment.faculty"/> <input type="text" name="faculty" value="${carlos:forHtmlAttribute(page.values['faculty'])}"></FONT>
                    </P>
                    <p><fmt:message key="form.selfAssessment.academicYear"/> <input type="text" name="AcademicYear"
                                             value="${carlos:forHtmlAttribute(page.values['AcademicYear'])}"></FONT></P>
                    <p><fmt:message key="form.selfAssessment.ptft"/> <input type="text" name="PTFT"
                                                      value="${carlos:forHtmlAttribute(page.values['PTFT'])}"></FONT></P>
                    <p><fmt:message key="form.selfAssessment.job"/> <input type="text" name="Job" size="25" maxlength="200"
                                                 value="${carlos:forHtmlAttribute(page.values['Job'])}"></FONT></P>
                    <p><fmt:message key="form.selfAssessment.hoursPerWeek"/> <input type="text" name="Hours" size="25" maxlength="200"
                                                          value="${carlos:forHtmlAttribute(page.values['Hours'])}"></FONT></P>
                </TD>
            </TR>
            <TR>
                <TD COLSPAN=2 WIDTH=785 VALIGN=TOP BGCOLOR="#000000"></td>
                </TD>
            </TR>
            <TR>
                <TD COLSPAN=2 WIDTH=785 VALIGN=TOP>
                    <fmt:message key="form.selfAssessment.livingSituation"/><br>
                    <fmt:message key="form.selfAssessment.residence"/> <input type="text" name="Residence" value="${carlos:forHtmlAttribute(page.values['Residence'])}">
                    <br>
                    <fmt:message key="form.selfAssessment.offCampus"/> <input type="text" name="Campus" value="${carlos:forHtmlAttribute(page.values['Campus'])}"> <br>
                    <fmt:message key="form.selfAssessment.atHome"/> <input type="text" name="Home" value="${carlos:forHtmlAttribute(page.values['Home'])}"> <br>
                    <fmt:message key="form.selfAssessment.roommates"/> <input type="text" name="Roommates" size="5" maxlength="50"
                                                value="${carlos:forHtmlAttribute(page.values['Roommates'])}"><br>
                    <fmt:message key="form.selfAssessment.other"/> <input type="text" name="LivingSituationOther" size="100" maxlength="250"
                                  value="${carlos:forHtmlAttribute(page.values['LivingSituationOther'])}">
                </TD>
            </TR>
            <TR>
                <TD COLSPAN=2 WIDTH=785 VALIGN=TOP BGCOLOR="#000000">
                    <OL START=3>
                        <LI><P><font color="#ffffff" STYLE="font-size: 14pt" FACE="Arial, serif"><fmt:message key="form.selfAssessment.reasonsCounselling"/></FONT></P></LI>
                        <LI><P><font color="#ffffff" STYLE="font-size: 14pt" FACE="Arial, serif"><fmt:message key="form.selfAssessment.comfortLevel"/></FONT></P></LI>
                    </OL>
                </TD>
            </TR>
            <TR>
                <TD COLSPAN=2 WIDTH=785 VALIGN=TOP>
                    <fmt:message key="form.selfAssessment.depressionSelfEsteem"/> <input type="text" name="Depression"
                                                   value="${carlos:forHtmlAttribute(page.values['Depression'])}"> <br>
                    <fmt:message key="form.selfAssessment.helplessnessHopelessness"/> <input type="text" name="helplessness"
                                                                  value="${carlos:forHtmlAttribute(page.values['helplessness'])}">
                    <br>
                    <fmt:message key="form.selfAssessment.adhd"/> <input type="text" name="ADHD" value="${carlos:forHtmlAttribute(page.values['ADHD'])}"> <br>
                    <fmt:message key="form.selfAssessment.obsessionsCompulsions"/> <input type="text" name="Obsessions"
                                                   value="${carlos:forHtmlAttribute(page.values['Obsessions'])}"> <br>
                    <fmt:message key="form.selfAssessment.bipolarMoodDisorder"/> <input type="text" name="Bipolar"
                                                                           value="${carlos:forHtmlAttribute(page.values['Bipolar'])}">
                    <br>
                    <fmt:message key="form.selfAssessment.anxiety"/> <input type="text" name="Anxiety" value="${carlos:forHtmlAttribute(page.values['Anxiety'])}"> <br>
                    <fmt:message key="form.selfAssessment.selfEsteem"/> <input type="text" name="Esteem" value="${carlos:forHtmlAttribute(page.values['Esteem'])}"> <br>
                    <fmt:message key="form.selfAssessment.relationshipDifficulties"/> <input type="text" name="Relationship"
                                                      value="${carlos:forHtmlAttribute(page.values['Relationship'])}"> <br>

                    <fmt:message key="form.selfAssessment.eatingProblems"/> <input type="text" name="Eating" value="${carlos:forHtmlAttribute(page.values['Eating'])}">
                    <br>
                    <fmt:message key="form.selfAssessment.sexualIssues"/> <input type="text" name="Sexual" value="${carlos:forHtmlAttribute(page.values['Sexual'])}"> <br>
                    <fmt:message key="form.selfAssessment.suicidalThoughts"/> <input type="text" name="Suicidal"
                                              value="${carlos:forHtmlAttribute(page.values['Suicidal'])}"> <br>
                    <fmt:message key="form.selfAssessment.psychosis"/> <input type="text" name="Psychosis"
                                                                      value="${carlos:forHtmlAttribute(page.values['Psychosis'])}">
                    <br>
                    <fmt:message key="form.selfAssessment.mania"/> <input type="text" name="Mania" value="${carlos:forHtmlAttribute(page.values['Mania'])}"> <br>
                    <fmt:message key="form.selfAssessment.grief"/> <input type="text" name="Grief" value="${carlos:forHtmlAttribute(page.values['Grief'])}"> <br>
                    <fmt:message key="form.selfAssessment.substanceAbuse"/> <input type="text" name="Substance"
                                            value="${carlos:forHtmlAttribute(page.values['Substance'])}"> <br>
                    <fmt:message key="form.selfAssessment.trauma"/><br>
                    <UL>
                        <LI><fmt:message key="form.selfAssessment.emotional"/> <input type="text" name="TraumaEmotional"
                                              value="${carlos:forHtmlAttribute(page.values['TraumaEmotional'])}"></LI>
                        <LI><fmt:message key="form.selfAssessment.physical"/> <input type="text" name="TraumaPhysical"
                                             value="${carlos:forHtmlAttribute(page.values['TraumaPhysical'])}"></LI>
                        <LI><fmt:message key="form.selfAssessment.sexual"/> <input type="text" name="TraumaSexual"
                                           value="${carlos:forHtmlAttribute(page.values['TraumaSexual'])}"></LI>

                    </UL>
                    <fmt:message key="form.selfAssessment.academicDifficulties"/> <input type="text" name="Academic"
                                                  value="${carlos:forHtmlAttribute(page.values['Academic'])}"> <br>
                    <fmt:message key="form.selfAssessment.otherPleaseExplain"/> <br>
                    <input type="text" name="ReasonsOther" size="100" maxlength="200"
                           value="${carlos:forHtmlAttribute(page.values['ReasonsOther'])}">
                </TD>
            </TR>
            <TR>
                <TD COLSPAN=2 WIDTH=785 VALIGN=TOP BGCOLOR="#000000">
                    <OL START=4>
                        <LI><P><FONT COLOR="#ffffff"><B><fmt:message key="form.selfAssessment.pastMedicalHistory"/></B></FONT></P></LI>
                    </OL>
                </TD>
            </TR>
            <TR>
                <TD COLSPAN=2 WIDTH=785 VALIGN=TOP>
                    <fmt:message key="form.selfAssessment.hospitalizations"/> <br>
                    <fmt:message key="form.selfAssessment.whenDateWhy"/> <br>
                    <textarea name="Hospitalizations" id="Hospitalizations" rows="0"
                              cols="111">${carlos:forHtmlContent(page.values['Hospitalizations'])}</textarea><br>

                    <fmt:message key="form.selfAssessment.surgery"/> <br>
                    <textarea name="Surgery" id="Surgery" rows="0"
                              cols="111">${carlos:forHtmlContent(page.values['Surgery'])}</textarea><br>

                    <fmt:message key="form.selfAssessment.medicalIllnesses"/> <br><textarea name="Medicalillnesses" id="Medicalillnesses" rows="0"
                                                     cols="111">${carlos:forHtmlContent(page.values['Medicalillnesses'])}</textarea><br>

                    <fmt:message key="form.selfAssessment.currentlyTakingMedication"/> <input type="text" name="CurrentMedications"
                                                                value="${carlos:forHtmlAttribute(page.values['CurrentMedications'])}">
                    <br>
                    <fmt:message key="form.selfAssessment.pleaseList"/><br><textarea name="CurrentMedicationsList" id="CurrentMedicationsList" rows="0"
                                              cols="111">${carlos:forHtmlContent(page.values['CurrentMedicationsList'])}</textarea><br>

                    <fmt:message key="form.selfAssessment.previousPsychiatricMedication"/> <input type="text" name="psychiatricMedications"
                                                                             value="${carlos:forHtmlAttribute(page.values['psychiatricMedications'])}">
                    <br>
                    <fmt:message key="form.selfAssessment.pleaseList"/><br><textarea name="psychiatricMedicationsList" id="psychiatricMedicationsList" rows="0"
                                              cols="111">${carlos:forHtmlContent(page.values['psychiatricMedicationsList'])}</textarea><br>

                    <fmt:message key="form.selfAssessment.additionalInformation"/><br><textarea name="HospitalizationsOther"
                                                                      id="HospitalizationsOther" rows="0"
                                                                      cols="111">${carlos:forHtmlContent(page.values['HospitalizationsOther'])}</textarea><br>
                </TD>
            </TR>
            <TR>
                <TD COLSPAN=2 WIDTH=785 VALIGN=TOP BGCOLOR="#000000">
                    <OL START=5>
                        <LI><P><FONT COLOR="#ffffff"><B><fmt:message key="form.selfAssessment.pastPsychiatricHistory"/></B></FONT></P></LI>
                    </OL>
                </TD>
            </TR>
            <TR>
                <TD COLSPAN=2 WIDTH=785 VALIGN=TOP>
                    <fmt:message key="form.selfAssessment.substanceAbuse"/> <input type="text" name="PastSubstance"
                                            value="${carlos:forHtmlAttribute(page.values['PastSubstance'])}"> <br>
                    <fmt:message key="form.selfAssessment.alcohol"/> <input type="text" name="PastAlcohol" value="${carlos:forHtmlAttribute(page.values['PastAlcohol'])}">
                    <br>
                    <fmt:message key="form.selfAssessment.prescribedDrugs"/> <input type="text" name="PastPrescribedDrugs"
                                             value="${carlos:forHtmlAttribute(page.values['PastPrescribedDrugs'])}"> <br>
                    <fmt:message key="form.selfAssessment.overTheCounterMedications"/> <input type="text" name="PastCounterMedications"
                                                         value="${carlos:forHtmlAttribute(page.values['PastCounterMedications'])}">
                    <br>
                    <fmt:message key="form.selfAssessment.streetDrugs"/> <input type="text" name="PastStreetDrugs"
                                         value="${carlos:forHtmlAttribute(page.values['PastStreetDrugs'])}"> <br>
                    <fmt:message key="form.selfAssessment.tobacco"/> <input type="text" name="PastTobacco" value="${carlos:forHtmlAttribute(page.values['PastTobacco'])}">
                    <br>
                    <fmt:message key="form.selfAssessment.trauma"/>
                    <UL>
                        <LI><fmt:message key="form.selfAssessment.emotional"/> <input type="text" name="PastPSYCHIATRICTraumaEmotional"
                                              value="${carlos:forHtmlAttribute(page.values['PastPSYCHIATRICTraumaEmotional'])}">
                        </LI>
                        <LI><fmt:message key="form.selfAssessment.physical"/> <input type="text" name="PastPSYCHIATRICTraumaPhysical"
                                             value="${carlos:forHtmlAttribute(page.values['PastPSYCHIATRICTraumaPhysical'])}"></LI>
                        <LI><fmt:message key="form.selfAssessment.sexual"/> <input type="text" name="PastPSYCHIATRICTraumaSexual"
                                           value="${carlos:forHtmlAttribute(page.values['PastPSYCHIATRICTraumaSexual'])}"></LI>
                    </UL>
                    <fmt:message key="form.selfAssessment.legalProblems"/> <input type="text" name="PastLegal"
                                           value="${carlos:forHtmlAttribute(page.values['PastLegal'])}"> <br>
                    <fmt:message key="form.selfAssessment.gamblingAddiction"/> <input type="text" name="PastGambling"
                                               value="${carlos:forHtmlAttribute(page.values['PastGambling'])}"> <br>
                    <fmt:message key="form.selfAssessment.allergiesReactionsToPsychiatricMedications"/> <input type="text" name="PastReactionsMedication"
                                                                           value="${carlos:forHtmlAttribute(page.values['PastReactionsMedication'])}">
                    <br>

                    <fmt:message key="form.selfAssessment.medicationName"/> <br><textarea name="PastReactionsMedicationList" id="PastReactionsMedicationList"
                                                   rows="0"
                                                   cols="111">${carlos:forHtmlContent(page.values['PastReactionsMedicationList'])}</textarea><br>

                    <fmt:message key="form.selfAssessment.suicideAttempts"/> <input type="text" name="PastSuicideAttempts"
                                             value="${carlos:forHtmlAttribute(page.values['PastSuicideAttempts'])}"> <br>
                    <fmt:message key="form.selfAssessment.howMany"/><br><textarea name="PastSuicideMany" id="PastSuicideMany" rows="0"
                                           cols="111">${carlos:forHtmlContent(page.values['PastSuicideMany'])}</textarea><br>
                    <fmt:message key="form.selfAssessment.when"/><br><textarea name="PastSuicideWhen" id="PastSuicideWhen" rows="0"
                                       cols="111">${carlos:forHtmlContent(page.values['PastSuicideWhen'])}</textarea><br>

                    <fmt:message key="form.selfAssessment.selfHarmCutting"/> <input type="text" name="PastCutting"
                                              value="${carlos:forHtmlAttribute(page.values['PastCutting'])}"> <br>
                    <fmt:message key="form.selfAssessment.ptsd"/> <input type="text" name="ptsd"
                                                            value="${carlos:forHtmlAttribute(page.values['ptsd'])}"> <br>

                    <fmt:message key="form.selfAssessment.additionalInformation"/> <br><textarea name="PastPASTPSYCHIATRICOther"
                                                                       id="PastPASTPSYCHIATRICOther" rows="0"
                                                                       cols="111">${carlos:forHtmlContent(page.values['PastPASTPSYCHIATRICOther'])}</textarea><br>
                </TD>
            </TR>
            <TR>
                <TD COLSPAN=2 WIDTH=785 VALIGN=TOP BGCOLOR="#000000">
                    <OL START=6>
                        <LI><P><FONT FACE="Arial, serif" COLOR="#ffffff" SIZE=2 STYLE="font-size: 9pt"><FONT><B>Immediate
                            Family Members</B></FONT></P></LI>
                    </OL>
                </TD>
            </TR>
            <TR>
                <TD COLSPAN=2 WIDTH=785 VALIGN=TOP>
                    <fmt:message key="form.selfAssessment.ages"/>
                    <fmt:message key="form.selfAssessment.mother"/> <input type="text" name="AgesMother" size="5" maxlength="50"
                                   value="${carlos:forHtmlAttribute(page.values['AgesMother'])}"><br>
                    <fmt:message key="form.selfAssessment.father"/> <input type="text" name="AgesFather" size="5" maxlength="50"
                                   value="${carlos:forHtmlAttribute(page.values['AgesFather'])}"><br>
                    <fmt:message key="form.selfAssessment.siblings"/> <input type="text" name="AgesSiblings" size="30" maxlength="100"
                                     value="${carlos:forHtmlAttribute(page.values['AgesSiblings'])}"><br>
                    <fmt:message key="form.selfAssessment.others"/> <input type="text" name="AgesOthers" size="100" maxlength="100"
                                   value="${carlos:forHtmlAttribute(page.values['AgesOthers'])}"><br>
                    <fmt:message key="form.selfAssessment.adopted"/> <input type="text" name="Adopted" value="${carlos:forHtmlAttribute(page.values['Adopted'])}">
                    <br>
                </TD>
            </TR>
            <TR>
                <TD width="778" colspan="2" valign="TOP" bgcolor="#000000">
                    <OL START=7>
                        <LI>
                            <P><FONT COLOR="#ffffff"><B><fmt:message key="form.selfAssessment.familyPsychiatricHistory"/></B></FONT></P>
                        </LI>
                    </OL>
                </TD>
            </TR>
            <TR>
                <TD WIDTH=778 colspan="2" VALIGN=TOP>
                    <fmt:message key="form.selfAssessment.depression"/> <input type="text" name="FamilyDepression"
                                       value="${carlos:forHtmlAttribute(page.values['FamilyDepression'])}"> <br>
                    <fmt:message key="form.selfAssessment.anxiety"/> <input type="text" name="FamilyAnxiety"
                                    value="${carlos:forHtmlAttribute(page.values['FamilyAnxiety'])}"> <br>
                    <fmt:message key="form.selfAssessment.substanceAbuse"/> <input type="text" name="FamilySubstance"
                                            value="${carlos:forHtmlAttribute(page.values['FamilySubstance'])}"> <br>
                    <fmt:message key="form.selfAssessment.alcohol"/> <input type="text" name="FamilyAlcohol"
                                    value="${carlos:forHtmlAttribute(page.values['FamilyAlcohol'])}"> <br>
                    <fmt:message key="form.selfAssessment.drugsSpecify"/>
                    <br><textarea name="FamilyDrugs" id="FamilyDrugs" rows="0"
                                  cols="111">${carlos:forHtmlContent(page.values['FamilyDrugs'])}</textarea><br>
                    <fmt:message key="form.selfAssessment.trauma"/>
                    <UL>
                        <LI><fmt:message key="form.selfAssessment.emotional"/> <input type="text" name="FamilyEmotional"
                                              value="${carlos:forHtmlAttribute(page.values['FamilyEmotional'])}"></LI>
                        <LI><fmt:message key="form.selfAssessment.physical"/> <input type="text" name="FamilyPhysical"
                                             value="${carlos:forHtmlAttribute(page.values['FamilyPhysical'])}"></LI>
                        <LI><fmt:message key="form.selfAssessment.sexual"/> <input type="text" name="FamilySexual"
                                           value="${carlos:forHtmlAttribute(page.values['FamilySexual'])}"></LI>
                    </UL>
                    <fmt:message key="form.selfAssessment.suicide"/> <input type="text" name="FamilySuicide"
                                    value="${carlos:forHtmlAttribute(page.values['FamilySuicide'])}"> <br>
                    <fmt:message key="form.selfAssessment.eatingDisorder"/> <input type="text" name="FamilyEating"
                                            value="${carlos:forHtmlAttribute(page.values['FamilyEating'])}"> <br>
                    <fmt:message key="form.selfAssessment.bipolarDisorder"/> <input type="text" name="FamilyBipolar"
                                             value="${carlos:forHtmlAttribute(page.values['FamilyBipolar'])}"> <br>
                    Psychosis: <input type="text" name="FamilyPsychosis"
                                      value="${carlos:forHtmlAttribute(page.values['FamilyPsychosis'])}"> <br>
                    <fmt:message key="form.selfAssessment.schizophrenia"/> <input type="text" name="FamilySchizophrenia"
                                          value="${carlos:forHtmlAttribute(page.values['FamilySchizophrenia'])}"> <br>
                    <fmt:message key="form.selfAssessment.adhd"/> <input type="text" name="FamilyADHD" value="${carlos:forHtmlAttribute(page.values['FamilyADHD'])}"> <br>

                    <fmt:message key="form.selfAssessment.additionalInformation"/> <br><textarea name="FamilyPsychiatricOther"
                                                                       id="FamilyPsychiatricOther" rows="0"
                                                                       cols="111">${carlos:forHtmlContent(page.values['FamilyPsychiatricOther'])}</textarea><br>
                </TD>
            </TR>
            <TR>
                <TD WIDTH=778 colspan="2" VALIGN=TOP BGCOLOR="#000000">
                </TD>
            </TR>
            <TR>
                <TD WIDTH=778 colspan="2" VALIGN=TOP>
                    <fmt:message key="form.selfAssessment.smokerAtPresent"/> <input type="text" name="Smoker"
                                                        value="${carlos:forHtmlAttribute(page.values['Smoker'])}"> <br>
                    <fmt:message key="form.selfAssessment.howMuchSmoke"/> <input type="text" name="SmokeQty" size="100" maxlength="100"
                                                  value="${carlos:forHtmlAttribute(page.values['SmokeQty'])}"> <br>
                    <fmt:message key="form.selfAssessment.streetDrugsAnyKind"/> <input type="text" name="StreetDrugs"
                                                                value="${carlos:forHtmlAttribute(page.values['StreetDrugs'])}"> <br>
                    <fmt:message key="form.selfAssessment.drinkAlcohol"/> <input type="text" name="DrinkAlcohol"
                                                 value="${carlos:forHtmlAttribute(page.values['DrinkAlcohol'])}"> <br>
                    <fmt:message key="form.selfAssessment.drinksPerOccasion"/> <input type="text" name="DrinkAlcoholMany"
                                                                                size="100" maxlength="100"
                                                                                value="${carlos:forHtmlAttribute(page.values['DrinkAlcoholMany'])}"><br>
                    <fmt:message key="form.selfAssessment.drinksPerWeek"/> <input type="text" name="DrinkAlcoholWeekly"
                                                                            size="100" maxlength="150"
                                                                            value="${carlos:forHtmlAttribute(page.values['DrinkAlcoholWeekly'])}"><br>
                    <fmt:message key="form.selfAssessment.exerciseWeekly"/> <input type="text" name="Exercise"
                                                   value="${carlos:forHtmlAttribute(page.values['Exercise'])}"> <br>
                    <fmt:message key="form.selfAssessment.eatThreeMeals"/> <input type="text" name="Meals"
                                                     value="${carlos:forHtmlAttribute(page.values['Meals'])}"> <br>
                    <fmt:message key="form.selfAssessment.inRelationship"/> <input type="text" name="InRelationship"
                                                      value="${carlos:forHtmlAttribute(page.values['InRelationship'])}"> <br>
                    <fmt:message key="form.selfAssessment.academicPerformanceOkay"/> <input type="text" name="AcademicPerformance"
                                                              value="${carlos:forHtmlAttribute(page.values['AcademicPerformance'])}">
                    <br>
                    <fmt:message key="form.selfAssessment.sexualOrientation"/><input type="text" name="SexualOrientation"
                                              value="${carlos:forHtmlAttribute(page.values['SexualOrientation'])}"> <br>
                    <br>
                    <fmt:message key="form.selfAssessment.religiousAffiliation"/> <input type="text" name="ReligiousAffiliation" size="100" maxlength="150"
                                                  value="${carlos:forHtmlAttribute(page.values['ReligiousAffiliation'])}"> <br>
                    <fmt:message key="form.selfAssessment.additionalInformation"/> <br><textarea name="GeneralOther" id="GeneralOther" rows="0"
                                                                       cols="111">${carlos:forHtmlContent(page.values['GeneralOther'])}</textarea><br>

                </TD>
            </TR>

            <TR>
                <TD WIDTH=778 colspan="2" VALIGN=TOP>
                    <br>
                    <br>
                </TD>
            </TR>

        </TABLE>


        <div align="center" id="buttons">
            <input id="savebut" type="submit" value="<fmt:message key="global.save"/>" data-on-click="clinicalPartB.save"/>
            <input id="saveexitbut" type="submit" value="<fmt:message key="global.saveExit"/>" data-on-click="clinicalPartB.saveExit"/>
            <input id="exitbut" type="submit" value="<fmt:message key="global.btnExit"/>" data-on-click="clinicalPartB.exit"/>

        </div>


    </form>
    </body>
</html>
