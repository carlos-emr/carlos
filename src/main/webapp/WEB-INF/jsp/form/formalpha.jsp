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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="encounter.formAlpha.msgWannaSave" var="msgWannaSave"/>
<fmt:message key="encounter.formAlpha.msgWannaSaveClose" var="msgSaveExit"/>
<fmt:message key="global.msgNotSave" var="msgNotSave"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="encounter.formAlpha.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/print.css" media="print"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosClinicalPartA.js" defer="defer"/>
    </head>
    <body topmargin="0" leftmargin="0" rightmargin="0">
        <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
              data-start="clinical-part-a"
              data-reset-target="_self"
              data-msg-wanna-save="${carlos:forHtmlAttribute(msgWannaSave)}"
              data-msg-save-exit="${carlos:forHtmlAttribute(msgSaveExit)}"
              data-msg-not-save="${carlos:forHtmlAttribute(msgNotSave)}">

            <input type="hidden" name="demographic_no"
                   value="<carlos:encode value="${page.valueOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
            <input type="hidden" name="ID"
                   value="<carlos:encode value="${page.valueOrDefault('ID', '0')}" context="htmlAttribute"/>"/>
            <input type="hidden" name="provider_no"
                   value="<carlos:encode value="${page.providerNo}" context="htmlAttribute"/>"/>
            <input type="hidden" name="formCreated"
                   value="<carlos:encode value="${page.valueOrDefault('formCreated', '')}" context="htmlAttribute"/>"/>
            <input type="hidden" name="form_class" value="Alpha"/>
            <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
            <input type="hidden" name="pName"
                   value="<carlos:encode value="${page.valueOrDefault('pName', '')}" context="htmlAttribute"/>"/>
            <input type="hidden" name="provNo"
                   value="<carlos:encode value="${page.providerNo}" context="htmlAttribute"/>"/>
            <input type="hidden" name="submit" value="exit"/>

            <table class="Head hidePrint" role="presentation">
                <tr>
                    <td align="left">
                        <input type="submit" value="<fmt:message key='encounter.formAlpha.btnSave'/>"
                               data-on-click="clinical.save"/>
                        <input type="submit" value="<fmt:message key='encounter.formAlpha.btnSaveExit'/>"
                               data-on-click="clinical.save-exit"/>
                        <input type="submit" value="<fmt:message key='encounter.formAlpha.btnExit'/>"
                               data-on-click="clinical.exit"/>
                        <input type="button" value="<fmt:message key='encounter.formAlpha.btnPrint'/>"
                               data-on-click="clinical.print"/>
                    </td>
                </tr>
            </table>

            <table border="0" cellspacing="0" cellpadding="0" width="100%">
                <tr bgcolor="#486ebd">
                    <th align='CENTER'><font size="-1"
                                             face="Arial, Helvetica, sans-serif" color="#FFFFFF"><fmt:message key="encounter.formAlpha.msgAlpha"/></font></th>
                </tr>
            </table>
            <table width="100%" border="0" bgcolor="ivory">
                <tr bgcolor="#99FF99">
                    <td><b><fmt:message key="encounter.formAlpha.msgFamilyFactors"/></b></td>
                    <td align="right"></td>
                </tr>
                <tr>
                    <td width="50%"><b><fmt:message key="encounter.formAlpha.formSocialSupport"/></b>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgFamilyFeel"/></font></li>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgFormWhoHelp"/></font></li>
                    </td>
                    <td><textarea name="socialSupport" style="width: 100%" cols="40"
                                  rows="3"><carlos:encode value="${page.valueOrDefault('socialSupport', '')}"/></textarea></td>
                </tr>
                <tr>
                    <td><b><fmt:message key="encounter.formAlpha.formRecentStressfulEvents"/></b>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgLifeChanges"/></font></li>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgPlanningChanges"/></font></li>
                    </td>
                    <td><textarea name="lifeEvents" style="width: 100%" cols="40"
                                  rows="3"><carlos:encode value="${page.valueOrDefault('lifeEvents', '')}"/></textarea></td>
                </tr>
                <tr>
                    <td><b><fmt:message key="encounter.formAlpha.formCoupleRelationship"/></b>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgRelationship"/></font></li>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgRelationshipAfterBirth"/></font><br>
                        </li>
                    </td>
                    <td><textarea name="coupleRelationship" style="width: 100%"
                                  cols="40" rows="3"><carlos:encode value="${page.valueOrDefault('coupleRelationship', '')}"/></textarea>
                    </td>
                </tr>
                <tr bgcolor="#99FF99">
                    <td colspan="2"><b><fmt:message key="encounter.formAlpha.msgMaternalFactors"/></b></td>
                </tr>
                <tr>
                    <td valign="top"><b><fmt:message key="encounter.formAlpha.formPrenatal"/></b>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgPrenatalVisit"/></font></li>
                    </td>
                    <td><textarea name="prenatalCare" style="width: 100%" cols="40"
                                  rows="2"><carlos:encode value="${page.valueOrDefault('prenatalCare', '')}"/></textarea></td>
                </tr>
                <tr>
                    <td valign="top"><b><fmt:message key="encounter.formAlpha.formPrenatalEducation"/></b>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgPrenatalPlans"/> </font></li>
                    </td>
                    <td><textarea name="prenatalEducation" style="width: 100%"
                                  cols="40" rows="2"><carlos:encode value="${page.valueOrDefault('prenatalEducation', '')}"/></textarea>
                    </td>
                </tr>
                <tr>
                    <td valign="top"><b><fmt:message key="encounter.formAlpha.formFeelingsTowardpregnancy"/> </b>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgFellPregnant"/></font></li>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgFellAboutpregnant"/></font></li>
                    </td>
                    <td><textarea name="feelingsRePregnancy" style="width: 100%"
                                  cols="40" rows="2"><carlos:encode value="${page.valueOrDefault('feelingsRePregnancy', '')}"/></textarea>
                    </td>
                </tr>
                <tr>
                    <td valign="top"><b><fmt:message key="encounter.formAlpha.formRelationshipWithParents"/></b>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgRelationshipWithParents"/></font></li>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgLovedByParents"/></font></li>
                    </td>
                    <td><textarea name="relationshipParents" style="width: 100%"
                                  cols="40" rows="2"><carlos:encode value="${page.valueOrDefault('relationshipParents', '')}"/></textarea>
                    </td>
                </tr>
                <tr>
                    <td valign="top"><b><fmt:message key="encounter.formAlpha.formSelfEsteem"/></b>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgSelfEsteemConcerns"/></font></li>
                    </td>
                    <td><textarea name="selfEsteem" style="width: 100%" cols="40"
                                  rows="2"><carlos:encode value="${page.valueOrDefault('selfEsteem', '')}"/></textarea></td>
                </tr>
                <tr>
                    <td valign="top"><b><fmt:message key="encounter.formAlpha.formEmotionalProblems"/></b>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgEmotioanlProblems"/></font></li>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgPsychiatrist"/></font></li>
                    </td>
                    <td><textarea name="psychHistory" style="width: 100%" cols="40"
                                  rows="2"><carlos:encode value="${page.valueOrDefault('psychHistory', '')}"/></textarea></td>
                </tr>
                <tr>
                    <td valign="top"><b><fmt:message key="encounter.formAlpha.formDepression"/></b>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgMood"/> </font></li>
                    </td>
                    <td><textarea name="depression" style="width: 100%" cols="40"
                                  rows="2"><carlos:encode value="${page.valueOrDefault('depression', '')}"/></textarea></td>
                </tr>
                <tr bgcolor="#99FF99">
                    <td valign="top" colspan="2"><b><fmt:message key="encounter.formAlpha.msgSubstanceUse"/></b></td>
                </tr>
                <tr>
                    <td valign="top"><b><fmt:message key="encounter.formAlpha.formAlcohol"/></b>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgDrinksPerWeek"/></font></li>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgTimesDrinkMore"/></font></li>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgDrugsUse"/></font></li>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgPartnerAlcoholAndDrugs"/></font></li>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgCAGE"/></font></li>
                    </td>
                    <td><textarea name="alcoholDrugAbuse" style="width: 100%"
                                  cols="40" rows="5"><carlos:encode value="${page.valueOrDefault('alcoholDrugAbuse', '')}"/></textarea>
                    </td>
                </tr>
                <tr bgcolor="#99FF99">
                    <td valign="top" colspan="2"><b><fmt:message key="encounter.formAlpha.msgFamilyViolence"/></b></td>
                </tr>
                <tr>
                    <td valign="top"><b><fmt:message key="encounter.formAlpha.msgAbuse"/></b>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgParentsRelationship"/></font></li>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgFatherViolence"/></font></li>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgParentsViolence"/></font></li>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgAbusedAsAChild"/></font></li>
                    </td>
                    <td><textarea name="abuse" style="width: 100%" cols="40"
                                  rows="5"><carlos:encode value="${page.valueOrDefault('abuse', '')}"/></textarea></td>
                </tr>
                <tr>
                    <td valign="top"><b><fmt:message key="encounter.formAlpha.formWomanAbuse"/></b><br>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgSolveArguments"/> </font></li>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgFeelFrightened"/> </font></li>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgBeenHit"/></font></li>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgHumiliated"/> </font></li>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgForcedSex"/> </font></li>
                    </td>
                    <td><textarea name="womanAbuse" style="width: 100%" cols="40"
                                  rows="5"><carlos:encode value="${page.valueOrDefault('womanAbuse', '')}"/></textarea></td>
                </tr>
                <tr style="page-break-before: always;">
                    <td valign="top"><b><fmt:message key="encounter.formAlpha.formPreviousChildAbuse"/></b>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgDistantChild"/> </font></li>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgChildProtectionAgency"/> </font></li>
                    </td>
                    <td><textarea name="childAbuse" style="width: 100%" cols="40"
                                  rows="2"><carlos:encode value="${page.valueOrDefault('childAbuse', '')}"/></textarea></td>
                </tr>
                <tr>
                    <td valign="top"><b><fmt:message key="encounter.formAlpha.formChildDiscipline"/> </b>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgDiscilinedMother"/></font></li>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgHowWillDiscipline"/></font></li>
                        <li><font size="-1"><fmt:message key="encounter.formAlpha.msgMisbehave"/></font></li>
                    </td>
                    <td><textarea name="childDiscipline" style="width: 100%"
                                  cols="40" rows="3"><carlos:encode value="${page.valueOrDefault('childDiscipline', '')}"/></textarea>
                    </td>
                </tr>
            </table>
            <table width="100%" border="0" bgcolor="ivory">
                <tr bgcolor="#99ff99">
                    <td align="center" colspan="6"><b><fmt:message key="encounter.formAlpha.msgFollowUp"/></b></td>
                </tr>
                <tr>
                    <td><input type="checkbox" name="provCounselling"
                            ${page.checked('provCounselling')}></td>
                    <td><fmt:message key="encounter.formAlpha.formCounselling"/></td>
                    <td><input type="checkbox" name="homecare"
                            ${page.checked('homecare')}></td>
                    <td><fmt:message key="encounter.formAlpha.formHomecare"/></td>
                    <td><input type="checkbox" name="assaultedWomen"
                            ${page.checked('assaultedWomen')}></td>
                    <td><fmt:message key="encounter.formAlpha.formAssaultedWomen"/></td>
                </tr>
                <tr>
                    <td><input type="checkbox" name="addAppts"
                            ${page.checked('addAppts')}></td>
                    <td><fmt:message key="encounter.formAlpha.form"/></td>
                    <td><input type="checkbox" name="parentingClasses"
                            ${page.checked('parentingClasses')}></td>
                    <td><fmt:message key="encounter.formAlpha.formParentingClasses"/></td>
                    <td><input type="checkbox" name="legalAdvice"
                            ${page.checked('legalAdvice')}></td>
                    <td><fmt:message key="encounter.formAlpha.formLegalAdvise"/></td>
                </tr>
                <tr>
                    <td><input type="checkbox" name="postpartumAppts"
                            ${page.checked('postpartumAppts')}></td>
                    <td><fmt:message key="encounter.formAlpha.formPospartumAppointments"/></td>
                    <td><input type="checkbox" name="addictPrograms"
                            ${page.checked('addictPrograms')}></td>
                    <td><fmt:message key="encounter.formAlpha.formAddictionTreatment"/></td>
                    <td><input type="checkbox" name="cas"
                            ${page.checked('cas')}></td>
                    <td><fmt:message key="encounter.formAlpha.formChildrenAid"/></td>
                </tr>
                <tr>
                    <td><input type="checkbox" name="babyVisits"
                            ${page.checked('babyVisits')}></td>
                    <td><fmt:message key="encounter.formAlpha.formBabyVisits"/>
                    </td>
                    <td><input type="checkbox" name="quitSmoking"
                            ${page.checked('quitSmoking')}></td>
                    <td><fmt:message key="encounter.formAlpha.formSmokingCessation"/></td>
                    <td><input type="checkbox" name="other1"
                            ${page.checked('other1')}></td>
                    <td><label for="other1Name"><fmt:message key="encounter.formAlpha.formOther"/>:</label><input
                            type="text" id="other1Name" name="other1Name" maxlength="30"
                            value="<carlos:encode value="${page.valueOrDefault('other1Name', '')}" context="htmlAttribute"/>"></td>
                </tr>
                <tr>
                    <td><input type="checkbox" name="publicHealth"
                            ${page.checked('publicHealth')}></td>
                    <td><fmt:message key="encounter.formAlpha.formPublicHealth"/></td>
                    <td><input type="checkbox" name="socialWorker"
                            ${page.checked('socialWorker')}></td>
                    <td><fmt:message key="encounter.formAlpha.formSocialWorker"/></td>
                    <td><input type="checkbox" name="other2"
                            ${page.checked('other2')}></td>
                    <td><label for="other2Name"><fmt:message key="encounter.formAlpha.formOther"/>:</label><input
                            type="text" id="other2Name" name="other2Name" maxlength="30"
                            value="<carlos:encode value="${page.valueOrDefault('other2Name', '')}" context="htmlAttribute"/>"></td>
                </tr>
                <tr>
                    <td><input type="checkbox" name="prenatalEdu"
                            ${page.checked('prenatalEdu')}></td>
                    <td><fmt:message key="encounter.formAlpha.formPrenatalEducationServices"/></td>
                    <td><input type="checkbox" name="psych"
                            ${page.checked('psych')}></td>
                    <td><fmt:message key="encounter.formAlpha.formPsychologist"/></td>
                    <td><input type="checkbox" name="other3"
                            ${page.checked('other3')}></td>
                    <td><label for="other3Name"><fmt:message key="encounter.formAlpha.formOther"/>:</label><input
                            type="text" id="other3Name" name="other3Name" maxlength="30"
                            value="<carlos:encode value="${page.valueOrDefault('other3Name', '')}" context="htmlAttribute"/>"></td>
                </tr>
                <tr>
                    <td><input type="checkbox" name="nutritionist"
                            ${page.checked('nutritionist')}></td>
                    <td><fmt:message key="encounter.formAlpha.formNutrucionist"/></td>
                    <td><input type="checkbox" name="therapist"
                            ${page.checked('therapist')}></td>
                    <td><fmt:message key="encounter.formAlpha.formFamilyTherapist"/></td>
                    <td><input type="checkbox" name="other4"
                            ${page.checked('other4')}></td>
                    <td><label for="other4Name"><fmt:message key="encounter.formAlpha.formOther"/>:</label><input
                            type="text" id="other4Name" name="other4Name" maxlength="30"
                            value="<carlos:encode value="${page.valueOrDefault('other4Name', '')}" context="htmlAttribute"/>"></td>
                </tr>
                <tr>
                    <td><input type="checkbox" name="resources"
                            ${page.checked('resources')}></td>
                    <td><fmt:message key="encounter.formAlpha.formMothersGroup"/></td>
                    <td>&nbsp;</td>
                    <td>&nbsp;</td>
                    <td>&nbsp;</td>
                    <td>&nbsp;</td>
                </tr>
            </table>
            <table width="100%" border="0" bgcolor="ivory">
                <tr>
                    <td><b><fmt:message key="encounter.formAlpha.formComments"/></b>:<br>
                        <textarea name="comments" style="width: 100%"
                                  cols="80"><carlos:encode value="${page.valueOrDefault('comments', '')}"/></textarea>
                    </td>
                </tr>
            </table>

            <table class="Head hidePrint" role="presentation">
                <tr>
                    <td align="left">
                        <input type="submit" value="<fmt:message key='encounter.formAlpha.btnSave'/>"
                               data-on-click="clinical.save"/>
                        <input type="submit" value="<fmt:message key='encounter.formAlpha.btnSaveExit'/>"
                               data-on-click="clinical.save-exit"/>
                        <input type="submit" value="<fmt:message key='encounter.formAlpha.btnExit'/>"
                               data-on-click="clinical.exit"/>
                        <input type="button" value="<fmt:message key='encounter.formAlpha.btnPrint'/>"
                               data-on-click="clinical.print"/>
                    </td>
                </tr>
            </table>
        </form>
    </body>
</html>
