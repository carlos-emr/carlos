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
        <title>Palliative Care</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/palliativeCareStyles.css"/>
        <carlos:stylesheet href="/form/print.css" media="print"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosClinicalPartB.js" defer="defer"/>
    </head>
    <body bgproperties="fixed" topmargin="0" leftmargin="0" rightmargin="0">
    <fmt:message key="global.msgWannaSave" var="msgWannaSave"/>
    <fmt:message key="global.msgSaveExit" var="msgSaveExit"/>
    <fmt:message key="global.msgNotSave" var="msgNotSave"/>
    <fmt:message key="global.msgInvalidDatePrefix" var="msgInvalidDatePrefix"/>
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
          data-start="clinicalPartB"
          data-focus-on-load="true"
          data-validate-on-print="true"
          data-date-fields="date1,date2,date3,date4"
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
        <input type="hidden" name="form_class" value="PalliativeCare"/>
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
                <td class="title" colspan="2">Palliative Care<br>
                    Patient Care Flowsheet
                </td>
            </tr>
            <tr>
                <td colspan="2">&nbsp;</td>
            </tr>
            <tr>
                <td width="50%" align="center">Patient Name: <input
                        type="hidden" name="pName"
                        value="${carlos:forHtmlAttribute(page.values['pName'])}"/> ${carlos:forHtmlContent(page.values['pName'])}
                </td>
                <td width="50%" align="center">Diagnosis: <input type="text"
                                                                 name="diagnosis" size="40"
                                                                 value="${carlos:forHtmlAttribute(page.values['diagnosis'])}"/><br>
                    <br>
                </td>
            </tr>
            <tr>
                <td class="format" colspan="2">
                    <table border="1" cellspacing="0" width="100%">
                        <tr class="date">
                            <td width="12%"><b>DATE</b></td>
                            <td width="22%" align="right">(yyyy/mm/dd) <input type="text"
                                                                              name="date1"
                                                                              value="${carlos:forHtmlAttribute(page.values['date1'])}"/>
                            </td>
                            <td width="22%" align="right">(yyyy/mm/dd) <input type="text"
                                                                              name="date2"
                                                                              value="${carlos:forHtmlAttribute(page.values['date2'])}"/>
                            </td>
                            <td width="22%" align="right">(yyyy/mm/dd) <input type="text"
                                                                              name="date3"
                                                                              value="${carlos:forHtmlAttribute(page.values['date3'])}"/>
                            </td>
                            <td width="22%" align="right">(yyyy/mm/dd) <input type="text"
                                                                              name="date4"
                                                                              value="${carlos:forHtmlAttribute(page.values['date4'])}"/>
                            </td>
                        </tr>
                        <tr class="pain">
                            <td><b><a
                                    href="#" data-on-click="clinicalPartB.popup" data-popup-url="${carlos:forHtmlAttribute(page.resourceUrl)}pain">PAIN</a></b></td>
                            <td><textarea name="pain1">${carlos:forHtmlContent(page.values['pain1'])}</textarea></td>
                            <td><textarea name="pain2">${carlos:forHtmlContent(page.values['pain2'])}</textarea></td>
                            <td><textarea name="pain3">${carlos:forHtmlContent(page.values['pain3'])}</textarea></td>
                            <td><textarea name="pain4">${carlos:forHtmlContent(page.values['pain4'])}</textarea></td>
                        </tr>
                        <tr class="giBowels">
                            <td><b><a href="#" data-on-click="clinicalPartB.popup" data-popup-url="${carlos:forHtmlAttribute(page.resourceUrl)}gi">GI:</a></b><br>
                                Bowels<br>
                                -diarrhea -constipation
                            </td>
                            <td><textarea name="giBowels1">${carlos:forHtmlContent(page.values['giBowels1'])}</textarea></td>
                            <td><textarea name="giBowels2">${carlos:forHtmlContent(page.values['giBowels2'])}</textarea></td>
                            <td><textarea name="giBowels3">${carlos:forHtmlContent(page.values['giBowels3'])}</textarea></td>
                            <td><textarea name="giBowels4">${carlos:forHtmlContent(page.values['giBowels4'])}</textarea></td>
                        </tr>
                        <tr class="giNausea">
                            <td>Nausea & Vomiting</td>
                            <td><textarea name="giNausea1">${carlos:forHtmlContent(page.values['giNausea1'])}</textarea></td>
                            <td><textarea name="giNausea2">${carlos:forHtmlContent(page.values['giNausea2'])}</textarea></td>
                            <td><textarea name="giNausea3">${carlos:forHtmlContent(page.values['giNausea3'])}</textarea></td>
                            <td><textarea name="giNausea4">${carlos:forHtmlContent(page.values['giNausea4'])}</textarea></td>
                        </tr>
                        <tr class="giDysphagia">
                            <td>Dysphagia</td>
                            <td><textarea name="giDysphagia1">${carlos:forHtmlContent(page.values['giDysphagia1'])}</textarea></td>
                            <td><textarea name="giDysphagia2">${carlos:forHtmlContent(page.values['giDysphagia2'])}</textarea></td>
                            <td><textarea name="giDysphagia3">${carlos:forHtmlContent(page.values['giDysphagia3'])}</textarea></td>
                            <td><textarea name="giDysphagia4">${carlos:forHtmlContent(page.values['giDysphagia4'])}</textarea></td>
                        </tr>
                        <tr class="giHiccups">
                            <td>Hiccups</td>
                            <td><textarea name="giHiccups1">${carlos:forHtmlContent(page.values['giHiccups1'])}</textarea></td>
                            <td><textarea name="giHiccups2">${carlos:forHtmlContent(page.values['giHiccups2'])}</textarea></td>
                            <td><textarea name="giHiccups3">${carlos:forHtmlContent(page.values['giHiccups3'])}</textarea></td>
                            <td><textarea name="giHiccups4">${carlos:forHtmlContent(page.values['giHiccups4'])}</textarea></td>
                        </tr>
                        <tr class="giMouth">
                            <td>Mouth problems</td>
                            <td><textarea name="giMouth1">${carlos:forHtmlContent(page.values['giMouth1'])}</textarea></td>
                            <td><textarea name="giMouth2">${carlos:forHtmlContent(page.values['giMouth2'])}</textarea></td>
                            <td><textarea name="giMouth3">${carlos:forHtmlContent(page.values['giMouth3'])}</textarea></td>
                            <td><textarea name="giMouth4">${carlos:forHtmlContent(page.values['giMouth4'])}</textarea></td>
                        </tr>
                        <tr class="gu">
                            <td><b><a href="#" data-on-click="clinicalPartB.popup" data-popup-url="${carlos:forHtmlAttribute(page.resourceUrl)}gu">GU:</a></b><br>
                                Retention<br>
                                Incontinence
                            </td>
                            <td><textarea name="gu1">${carlos:forHtmlContent(page.values['gu1'])}</textarea></td>
                            <td><textarea name="gu2">${carlos:forHtmlContent(page.values['gu2'])}</textarea></td>
                            <td><textarea name="gu3">${carlos:forHtmlContent(page.values['gu3'])}</textarea></td>
                            <td><textarea name="gu4">${carlos:forHtmlContent(page.values['gu4'])}</textarea></td>
                        </tr>
                        <tr class="skinUlcers">
                            <td><b><a
                                    href="#" data-on-click="clinicalPartB.popup" data-popup-url="${carlos:forHtmlAttribute(page.resourceUrl)}skin">SKIN:</a></b><br>
                                Ulcers
                            </td>
                            <td><textarea name="skinUlcers1">${carlos:forHtmlContent(page.values['skinUlcers1'])}</textarea></td>
                            <td><textarea name="skinUlcers2">${carlos:forHtmlContent(page.values['skinUlcers2'])}</textarea></td>
                            <td><textarea name="skinUlcers3">${carlos:forHtmlContent(page.values['skinUlcers3'])}</textarea></td>
                            <td><textarea name="skinUlcers4">${carlos:forHtmlContent(page.values['skinUlcers4'])}</textarea></td>
                        </tr>
                        <tr class="skinPruritis">
                            <td>Pruritis</td>
                            <td><textarea name="skinPruritis1">${carlos:forHtmlContent(page.values['skinPruritis1'])}</textarea>
                            </td>
                            <td><textarea name="skinPruritis2">${carlos:forHtmlContent(page.values['skinPruritis2'])}</textarea>
                            </td>
                            <td><textarea name="skinPruritis3">${carlos:forHtmlContent(page.values['skinPruritis3'])}</textarea>
                            </td>
                            <td><textarea name="skinPruritis4">${carlos:forHtmlContent(page.values['skinPruritis4'])}</textarea>
                            </td>
                        </tr>
                        <tr class="psychAgitation">
                            <td><b><a
                                    href="#" data-on-click="clinicalPartB.popup" data-popup-url="${carlos:forHtmlAttribute(page.resourceUrl)}psych">PSYCH:</a></b><br>
                                Agitation<br>
                                Myoclonus
                            </td>
                            <td><textarea
                                    name="psychAgitation1">${carlos:forHtmlContent(page.values['psychAgitation1'])}</textarea></td>
                            <td><textarea
                                    name="psychAgitation2">${carlos:forHtmlContent(page.values['psychAgitation2'])}</textarea></td>
                            <td><textarea
                                    name="psychAgitation3">${carlos:forHtmlContent(page.values['psychAgitation3'])}</textarea></td>
                            <td><textarea
                                    name="psychAgitation4">${carlos:forHtmlContent(page.values['psychAgitation4'])}</textarea></td>
                        </tr>
                        <tr class="psychAnorexia">
                            <td>Anorexia</td>
                            <td><textarea name="psychAnorexia1">${carlos:forHtmlContent(page.values['psychAnorexia1'])}</textarea>
                            </td>
                            <td><textarea name="psychAnorexia2">${carlos:forHtmlContent(page.values['psychAnorexia2'])}</textarea>
                            </td>
                            <td><textarea name="psychAnorexia3">${carlos:forHtmlContent(page.values['psychAnorexia3'])}</textarea>
                            </td>
                            <td><textarea name="psychAnorexia4">${carlos:forHtmlContent(page.values['psychAnorexia4'])}</textarea>
                            </td>
                        </tr>
                        <tr class="psychAnxiety">
                            <td>Anxiety</td>
                            <td><textarea name="psychAnxiety1">${carlos:forHtmlContent(page.values['psychAnxiety1'])}</textarea>
                            </td>
                            <td><textarea name="psychAnxiety2">${carlos:forHtmlContent(page.values['psychAnxiety2'])}</textarea>
                            </td>
                            <td><textarea name="psychAnxiety3">${carlos:forHtmlContent(page.values['psychAnxiety3'])}</textarea>
                            </td>
                            <td><textarea name="psychAnxiety4">${carlos:forHtmlContent(page.values['psychAnxiety4'])}</textarea>
                            </td>
                        </tr>
                        <tr class="psychDepression">
                            <td>Depression</td>
                            <td><textarea
                                    name="psychDepression1">${carlos:forHtmlContent(page.values['psychDepression1'])}</textarea>
                            </td>
                            <td><textarea
                                    name="psychDepression2">${carlos:forHtmlContent(page.values['psychDepression2'])}</textarea>
                            </td>
                            <td><textarea
                                    name="psychDepression3">${carlos:forHtmlContent(page.values['psychDepression3'])}</textarea>
                            </td>
                            <td><textarea
                                    name="psychDepression4">${carlos:forHtmlContent(page.values['psychDepression4'])}</textarea>
                            </td>
                        </tr>
                        <tr class="psychFatigue">
                            <td>Fatigue</td>
                            <td><textarea name="psychFatigue1">${carlos:forHtmlContent(page.values['psychFatigue1'])}</textarea>
                            </td>
                            <td><textarea name="psychFatigue2">${carlos:forHtmlContent(page.values['psychFatigue2'])}</textarea>
                            </td>
                            <td><textarea name="psychFatigue3">${carlos:forHtmlContent(page.values['psychFatigue3'])}</textarea>
                            </td>
                            <td><textarea name="psychFatigue4">${carlos:forHtmlContent(page.values['psychFatigue4'])}</textarea>
                            </td>
                        </tr>
                        <tr class="psychSomnolence">
                            <td>Somnolence</td>
                            <td><textarea
                                    name="psychSomnolence1">${carlos:forHtmlContent(page.values['psychSomnolence1'])}</textarea>
                            </td>
                            <td><textarea
                                    name="psychSomnolence2">${carlos:forHtmlContent(page.values['psychSomnolence2'])}</textarea>
                            </td>
                            <td><textarea
                                    name="psychSomnolence3">${carlos:forHtmlContent(page.values['psychSomnolence3'])}</textarea>
                            </td>
                            <td><textarea
                                    name="psychSomnolence4">${carlos:forHtmlContent(page.values['psychSomnolence4'])}</textarea>
                            </td>
                        </tr>
                        <tr class="respCough">
                            <td><b><a
                                    href="#" data-on-click="clinicalPartB.popup" data-popup-url="${carlos:forHtmlAttribute(page.resourceUrl)}resp">RESP:</a></b><br>
                                Cough
                            </td>
                            <td><textarea name="respCough1">${carlos:forHtmlContent(page.values['respCough1'])}</textarea></td>
                            <td><textarea name="respCough2">${carlos:forHtmlContent(page.values['respCough2'])}</textarea></td>
                            <td><textarea name="respCough3">${carlos:forHtmlContent(page.values['respCough3'])}</textarea></td>
                            <td><textarea name="respCough4">${carlos:forHtmlContent(page.values['respCough4'])}</textarea></td>
                        </tr>
                        <tr class="respDyspnea">
                            <td>Dyspnea</td>
                            <td><textarea name="respDyspnea1">${carlos:forHtmlContent(page.values['respDyspnea1'])}</textarea></td>
                            <td><textarea name="respDyspnea2">${carlos:forHtmlContent(page.values['respDyspnea2'])}</textarea></td>
                            <td><textarea name="respDyspnea3">${carlos:forHtmlContent(page.values['respDyspnea3'])}</textarea></td>
                            <td><textarea name="respDyspnea4">${carlos:forHtmlContent(page.values['respDyspnea4'])}</textarea></td>
                        </tr>
                        <tr class="respFever">
                            <td>Fever</td>
                            <td><textarea name="respFever1">${carlos:forHtmlContent(page.values['respFever1'])}</textarea></td>
                            <td><textarea name="respFever2">${carlos:forHtmlContent(page.values['respFever2'])}</textarea></td>
                            <td><textarea name="respFever3">${carlos:forHtmlContent(page.values['respFever3'])}</textarea></td>
                            <td><textarea name="respFever4">${carlos:forHtmlContent(page.values['respFever4'])}</textarea></td>
                        </tr>
                        <tr class="respCaregiver">
                            <td>Caregiver coping</td>
                            <td><textarea name="respCaregiver1">${carlos:forHtmlContent(page.values['respCaregiver1'])}</textarea>
                            </td>
                            <td><textarea name="respCaregiver2">${carlos:forHtmlContent(page.values['respCaregiver2'])}</textarea>
                            </td>
                            <td><textarea name="respCaregiver3">${carlos:forHtmlContent(page.values['respCaregiver3'])}</textarea>
                            </td>
                            <td><textarea name="respCaregiver4">${carlos:forHtmlContent(page.values['respCaregiver4'])}</textarea>
                            </td>
                        </tr>
                        <tr class="other">
                            <td><b><a
                                    href="#" data-on-click="clinicalPartB.popup" data-popup-url="${carlos:forHtmlAttribute(page.resourceUrl)}other">Other
                                Issues / FU Plan</a></b></td>
                            <td><textarea name="other1">${carlos:forHtmlContent(page.values['other1'])}</textarea></td>
                            <td><textarea name="other2">${carlos:forHtmlContent(page.values['other2'])}</textarea></td>
                            <td><textarea name="other3">${carlos:forHtmlContent(page.values['other3'])}</textarea></td>
                            <td><textarea name="other4">${carlos:forHtmlContent(page.values['other4'])}</textarea></td>
                        </tr>
                        <tr class="signature">
                            <td>Signature</td>
                            <td><input type="text" name="signature1"
                                       value="${carlos:forHtmlAttribute(page.values['signature1'])}"/></td>
                            <td><input type="text" name="signature2"
                                       value="${carlos:forHtmlAttribute(page.values['signature2'])}"/></td>
                            <td><input type="text" name="signature3"
                                       value="${carlos:forHtmlAttribute(page.values['signature3'])}"/></td>
                            <td><input type="text" name="signature4"
                                       value="${carlos:forHtmlAttribute(page.values['signature4'])}"/></td>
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
