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
        <title><fmt:message key="form.mmse.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/mmseStyle.css"/>
        <carlos:stylesheet href="/form/print.css" media="print"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosClinicalPartB.js" defer="defer"/>
    </head>
    <body bgproperties="fixed" topmargin="0" leftmargin="0" rightmargin="0">
    <fmt:message key="global.msgWannaSave" var="msgWannaSave"/>
    <fmt:message key="global.msgSaveExit" var="msgSaveExit"/>
    <fmt:message key="global.msgNotSave" var="msgNotSave"/>
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
          data-start="clinicalPartB"
          data-msg-wanna-save="${carlos:forHtmlAttribute(msgWannaSave)}"
          data-msg-save-exit="${carlos:forHtmlAttribute(msgSaveExit)}"
          data-msg-not-save="${carlos:forHtmlAttribute(msgNotSave)}">

        <input type="hidden" name="demographic_no"
               value="${carlos:forHtmlAttribute(page.values.getOrDefault('demographic_no', '0'))}"/>
        <input type="hidden" name="ID"
               value="${carlos:forHtmlAttribute(page.values.getOrDefault('ID', '0'))}"/>
        <input type="hidden" name="provider_no"
               value="${carlos:forHtmlAttribute(page.provNo)}"/>
        <input type="hidden" name="formCreated"
               value="${carlos:forHtmlAttribute(page.values['formCreated'])}"/>
        <input type="hidden" name="form_class" value="MMSE"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="provNo"
               value="${carlos:forHtmlAttribute(page.provNo)}"/>
        <input type="hidden" name="submit" value="exit"/>

        <table class="Head" class="hidePrint">
            <tr>
                <td nowrap="true"><input type="submit" value="<fmt:message key='global.save'/>"
                                         data-on-click="clinicalPartB.save"/> <input type="submit"
                                                                                        value="<fmt:message key='global.saveExit'/>"
                                                                                        data-on-click="clinicalPartB.saveExit"/>
                    <input
                            type="submit" value="<fmt:message key="global.btnExit"/>" data-on-click="clinicalPartB.exit"/>
                    <input type="button" value="<fmt:message key='global.btnPrint'/>"
                           data-on-click="clinicalPartB.print"/></td>
            </tr>
        </table>

        <!-- class="TableWithBorder" -->
        <table width="100%">
            <tr>
                <td class="title" colspan="2" align="center"><fmt:message key="form.mmse.heading"/>
                </td>
            </tr>
            <tr>
                <td colspan="2" align="center">
                    <table width="80%">
                        <tr>
                            <td><fmt:message key="form.mmse.label.name"/>: <input type="hidden" name="pName"
                                             value="${carlos:forHtmlAttribute(page.values['pName'])}"/> ${carlos:forHtmlContent(page.values['pName'])}
                            </td>
                            <td><fmt:message key="form.mmse.label.age"/>: <input type="hidden" name="age"
                                            value="${carlos:forHtmlAttribute(page.values['age'])}"/> ${carlos:forHtmlContent(page.values['age'])}
                            </td>
                            <td><fmt:message key="form.mmse.label.sex"/>: <input type="hidden" name="sex"
                                            value="${carlos:forHtmlAttribute(page.values['sex'])}"/> ${carlos:forHtmlContent(page.values['sex'])}
                            </td>
                            <td><fmt:message key="form.mmse.label.date"/>: <input type="hidden" size="10" name="formDate"
                                             value="${carlos:forHtmlAttribute(page.values['formDate'])}"/> ${carlos:forHtmlContent(page.values['formDate'])}
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td align="center"><b><fmt:message key="form.mmse.label.diagnosis"/></b></td>
                <td align="center"><b><fmt:message key="form.mmse.label.medications"/></b></td>
            </tr>
            <tr>
                <td align="center"><textarea name="diagnosis"
                                             style="height: 75px; width: 95%">${carlos:forHtmlContent(page.values['diagnosis'])}</textarea>
                </td>
                <td align="center"><textarea name="meds"
                                             style="height: 75px; width: 95%">${carlos:forHtmlContent(page.values['meds'])}</textarea>
                </td>
            </tr>
            <tr>
                <td width="100%" colspan="2">
                    <table border="2" cellpadding="5">
                        <tr>
                            <td width="50%">
                                <table border="0">
                                    <tr>
                                        <td class="score"><fmt:message key="form.mmse.score"/></td>
                                        <td class="max"><fmt:message key="form.mmse.max"/></td>
                                        <td class="title" width="100%"><fmt:message key="form.mmse.orientation"/></td>
                                    </tr>
                                    <tr>
                                        <td class="score"><input type="text" size="1" name="o_date"
                                                                 value="${carlos:forHtmlAttribute(page.values['o_date'])}"/></td>
                                        <td class="score">5</td>
                                        <td><fmt:message key="form.mmse.label.name"/>: year, season, month, date, day<br>
                                            <i>("What is the year...?")</i></td>
                                    </tr>
                                    <tr>
                                        <td class="score"><input type="text" size="1" name="o_place"
                                                                 value="${carlos:forHtmlAttribute(page.values['o_place'])}"/></td>
                                        <td class="score">5</td>
                                        <td><fmt:message key="form.mmse.label.name"/>: country, province, city, hospital, floor<br>
                                            <i>("Where are we? What country...?")</i></td>
                                    </tr>
                                    <tr>
                                        <td class="score">&nbsp;</td>
                                        <td class="score">&nbsp;</td>
                                        <td class="title"><fmt:message key="form.mmse.registration"/></td>
                                    </tr>
                                    <tr>
                                        <td class="score"><input type="text" size="1"
                                                                 name="r_objects"
                                                                 value="${carlos:forHtmlAttribute(page.values['r_objects'])}"/></td>
                                        <td class="score">3</td>
                                        <td><fmt:message key="form.mmse.nameThreeObjects"/><br>
                                            <fmt:message key="form.mmse.registrationInstructions"/><br>
                                            Score 1 pt. for each right answer at first try.<br>
                                            (Repeat up to 6 times until all are learned)
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="score">&nbsp;</td>
                                        <td class="score">&nbsp;</td>
                                        <td class="title"><fmt:message key="form.mmse.attentionCalculation"/></td>
                                    </tr>
                                    <tr>
                                        <td class="score"><input type="text" size="1"
                                                                 name="a_serial"
                                                                 value="${carlos:forHtmlAttribute(page.values['a_serial'])}"/></td>
                            </td>
                            <td class="score">5</td>
                            <td><fmt:message key="form.mmse.serial7s"/><br>
                                Score 1 pt. for each right answer. Stop at 5.<br>
                                OR<br>
                                Spell "WORLD" backwards.<br>
                                Score 1 pt. for each right answer, until first error.
                            </td>
                        </tr>
                        <tr>
                            <td class="score">&nbsp;</td>
                            <td class="score">&nbsp;</td>
                            <td class="title">RECALL:</td>
                        </tr>
                        <tr>
                            <td class="score"><input type="text" size="1" name="re_name"
                                                     value="${carlos:forHtmlAttribute(page.values['re_name'])}"/></td>
                            <td class="score">3</td>
                            <td><fmt:message key="form.mmse.recallThreeObjects"/><br>
                                Score 1 pt. for each right answer.
                            </td>
                        </tr>
                        <tr>
                            <td class="score">&nbsp;</td>
                            <td class="score">&nbsp;</td>
                            <td class="title"><fmt:message key="form.mmse.languageTests"/></td>
                        </tr>
                        <tr>
                            <td class="score"><input type="text" size="1" name="l_name"
                                                     value="${carlos:forHtmlAttribute(page.values['l_name'])}"/></td>
                            <td class="score">2</td>
                            <td><fmt:message key="form.mmse.label.name"/>: PENCIL, WATCH</td>
                        </tr>
                        <tr>
                            <td class="score"><input type="text" size="1"
                                                     name="l_repeat" value="${carlos:forHtmlAttribute(page.values['l_repeat'])}"/>
                            </td>
                            <td class="score">1</td>
                            <td>Repeat: <i>"NO IFS AND OR BUTS"</i></td>
                        </tr>
                        <tr>
                            <td class="score"><input type="text" size="1"
                                                     name="l_follow" value="${carlos:forHtmlAttribute(page.values['l_follow'])}"/>
                            </td>
                            <td class="score">3</td>
                            <td><fmt:message key="form.mmse.threeStageCommand"/><br>
                                <i>"Take the paper in your right hand;<br>
                                    fold it in half; and put it on the floor.</i></td>
                        </tr>
                        <tr>
                            <td class="score"><input type="text" size="1" name="l_read"
                                                     value="${carlos:forHtmlAttribute(page.values['l_read'])}"/></td>
                            <td class="score">1</td>
                            <td><fmt:message key="form.mmse.closeYourEyes"/></td>
                        </tr>
                        <tr>
                            <td class="score"><input type="text" size="1" name="l_write"
                                                     value="${carlos:forHtmlAttribute(page.values['l_write'])}"/></td>
                            <td class="score">1</td>
                            <td><fmt:message key="form.mmse.writeSentence"/></td>
                        </tr>
                        <tr>
                            <td class="score"><input type="text" size="1" name="l_copy"
                                                     value="${carlos:forHtmlAttribute(page.values['l_copy'])}"/></td>
                            <td class="score">1</td>
                            <td><fmt:message key="form.mmse.copyDesign"/></td>
                        </tr>
                        <tr>
                            <td class="score"><input type="text" size="1" name="total"
                                                     value="${carlos:forHtmlAttribute(page.values['total'])}"/></td>
                            <td class="score"><b>30</b></td>
                            <td><b>TOTAL</b></td>
                        </tr>
                        <tr>
                            <td class="score">&nbsp;</td>
                            <td class="score">&nbsp;</td>
                            <td class="title"><fmt:message key="form.mmse.levelOfConsciousness"/><br>
                                <table width="100%">
                                    <tr>
                                        <td width="25%">Alert</td>
                                        <td width="25%">Drowsy</td>
                                        <td width="25%">Stupor</td>
                                        <td width="25%">Coma</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="lc_alert"
                                                ${page.checked('lc_alert')} /></td>
                                        <td><input type="checkbox" name="lc_drowsy"
                                                ${page.checked('lc_drowsy')} /></td>
                                        <td><input type="checkbox" name="lc_stupor"
                                                ${page.checked('lc_stupor')} /></td>
                                        <td><input type="checkbox" name="lc_coma"
                                                ${page.checked('lc_coma')} /></td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td class="score" colspan="2"><u><i><fmt:message key="form.mmse.interpretation"/></i></u>
                            </td>
                            <td>
                                <table>
                                    <tr>
                                        <td><input type="checkbox" name="i_dementia"
                                                ${page.checked('i_dementia')} /></td>
                                        <td width="25%">0 - 14</td>
                                        <td>Dementia</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="i_depression"
                                                ${page.checked('i_depression')} /></td>
                                        <td>15 - 23</td>
                                        <td><fmt:message key="form.mmse.depressionCognitiveLoss"/></td>
                                    </tr>
                                    <td><input type="checkbox" name="i_normal"
                                            ${page.checked('i_normal')} /></td>
                                    <td>24 - 30</td>
                                    <td>Normal</td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
        </td>
        <td valign="top">
            <table class="description">
                <tr>
                    <td align="center"><b>INSTRUCTIONS<br>
                        FOR ADMINISTRATION OF<br>
                        THE MINI - MENTAL STATE</b></td>
                </tr>
                <tr>
                    <td><a>Orientation:</a><br>
                        1. Ask for the date, then ask specifically for omitted parts
                        (season, etc)<br>
                        2. Ask in turn, <i>"Can you tell me the name of this hospital
                            etc?"</i></td>
                </tr>
                <tr>
                    <td><a><fmt:message key="form.mmse.registration"/></a><br>
                        Ask the patient if you may test his/her memory. The first
                        repetition determines the score. Repeat up to 6 times until all
                        are learned. If after 6 trials they aren't learned, recall cannot
                        be tested.
                    </td>
                </tr>
                <tr>
                    <td><a><fmt:message key="form.mmse.attentionCalculation"/></a><br>
                        Begin with 100 and count backwards by 7. Stop after 5
                        subtractions. Or spell "WORLD" backwards. Score is the number of
                        letters in correct order.
                    </td>
                </tr>
                <tr>
                    <td><a>Recall:</a><br>
                        Ask for the previous three words committed to memory.
                    </td>
                </tr>
                <tr>
                    <td><a>Language:</a><br>
                        <i>Naming:</i> Show a watch and pencil - name them.<br>
                        <i>Repetition:</i> Repeat the sentence after you - one trial.
                    </td>
                </tr>
                <tr>
                    <td><a>3-Stage command</a><br>
                        1 point for each part right.
                    </td>
                </tr>
                <tr>
                    <td><a>Reading:</a><br>
                        Letters must be large enough. Read it and then do it. 1 point
                        only if he/she closes eyes.
                    </td>
                </tr>
                <tr>
                    <td><a>Writing:</a><br>
                        Spontaneous. It must have a subject and a verb and be sensible.
                        Correct grammar and punctuation are not necessary.
                    </td>
                </tr>
                <tr>
                    <td><a>Copying:</a><br>
                        Intersecting pentagons with 1" sides are copied. All ten angles
                        must be present and 2 must intersect to score 1 point. Ignore any
                        tremor or notation.
                    </td>
                </tr>
                <tr>
                    <td><br>
                        <br>
                        (J. Psychiat. Res., 1975; 12:189-198)
                    </td>
                </tr>
                <tr>
                    <td align="center"><fmt:message key="form.original.pictureMissing"/></td>
                </tr>
            </table>
        </td>
        </tr>
        </table>
        </td>
        </tr>
        </table>

        <table class="Head" class="hidePrint">
            <tr>
                <td nowrap="true"><input type="submit" value="<fmt:message key='global.save'/>"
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
