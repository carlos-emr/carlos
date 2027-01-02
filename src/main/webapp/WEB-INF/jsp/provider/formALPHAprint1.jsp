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
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<c:set var="bNew" value="${param.bNewForm ne '0'}"/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <title>ALPHA print</title>
    <style>
        body {
            background-color: #ffffff;
            font-family: Arial, Helvetica, sans-serif;
        }
        table.alpha-print {
            border-collapse: separate;
            border-spacing: 1px;
            border: 1px solid #000000;
            width: 100%;
        }
        table.alpha-print > tbody > tr > td,
        table.alpha-print > tbody > tr > th,
        table.alpha-print > thead > tr > th {
            border: 1px solid #000000;
            padding: 4px;
            vertical-align: top;
        }
        table.alpha-header,
        table.alpha-followup,
        table.alpha-footer {
            border: 0;
            width: 100%;
        }
        .alpha-header-title {
            text-align: center;
            font-weight: bold;
        }
        .alpha-header-actions {
            text-align: right;
        }
        .alpha-col-head {
            width: 50%;
            text-align: center;
            background-color: #eeeeee;
            font-size: small;
            font-weight: bold;
        }
        .alpha-section {
            background-color: #f9f9f9;
            font-size: small;
        }
        .alpha-half {
            width: 50%;
            font-size: small;
        }
        .alpha-followup {
            font-size: x-small;
        }
        .alpha-footer {
            font-size: x-small;
        }
    </style>
</head>
<body>

<table class="alpha-print">
    <thead>
    <tr>
        <th scope="col" colspan="2">
            <table class="alpha-header" role="presentation">
                <tr>
                    <td class="alpha-header-title">ANTENATAL PSYCHOSOCIAL HEALTH ASSESSMENT (ALPHA)</td>
                    <td class="alpha-header-actions"><a href="${pageContext.request.contextPath}/provider/ViewFormALPHAprint"> prev page </a>
                        | <button type="button" class="link-button" data-on-click="print-page">PRINT</button></td>
                </tr>
            </table>
        </th>
    </tr>
    <tr>
        <th scope="col" class="alpha-col-head">ANTENATAL FACTORS</th>
        <th scope="col" class="alpha-col-head">COMMENTS/PLAN</th>
    </tr>
    </thead>
    <tbody>
    <tr>
        <td colspan="2" class="alpha-section">SUBSTANCE USE&nbsp;</td>
    </tr>
    <tr>
        <td class="alpha-half">
            <strong>Alcohol/drug abuse (<em>WA, </em>CA)</strong><br>
&#8226;How many drinks of alcohol do you have per week?<br>
&#8226;Are there times when you drink more than that?<br>
&#8226;Do you or your partner use recreational drugs?<br>
&#8226;Do you or your partner have a problem with alcohol or drugs?<br>
&#8226;Consider CAGE (<strong>C</strong>ut down, <strong>A</strong>nnoyed, <strong>G</strong>uilty, <strong>E</strong>ye opener)</td>
        <td class="alpha-half">&nbsp;</td>
    </tr>
    <tr>
        <td colspan="2" class="alpha-section">FAMILY VIOLENCE&nbsp;</td>
    </tr>
    <tr>
        <td class="alpha-half">
            <strong>Woman or partner experienced or witnessed abuse (physical,&nbsp;emotional, sexual) (<em>CA, </em>WA)</strong><br>
&#8226;What was your parents' relationship like?<br>
&#8226;Did your father ever scare or hurt your mother?<br>
&#8226;Did your parents ever scare or hurt you?<br>
&#8226;Were you ever sexually abused as a child?</td>
        <td class="alpha-half">&nbsp;</td>
    </tr>
    <tr>
        <td class="alpha-half">
            <strong>Current or past woman abuse (<em>WA</em>, CA, PD)</strong><br>
&#8226;How do you and your partner solve arguments?<br>
&#8226;Do you ever feel frightened by what your partner says or does?<br>
&#8226;Have you ever been hit/pushed/slapped by a partner?<br>
&#8226;Has your partner ever humiliated you or psychologically abused you in other ways?<br>
&#8226;Have you ever been forced to have sex against your will?</td>
        <td class="alpha-half">&nbsp;</td>
    </tr>
    <tr>
        <td class="alpha-half">
            <strong>Previous child abuse by woman or partner (<em>CA</em>)</strong><br>
&#8226;Do you/your partner have children not living with you? If so, why?<br>
&#8226;Have you ever had involvement with a child protection agency (i.e., Children's Aid Society)?</td>
        <td class="alpha-half">&nbsp;</td>
    </tr>
    <tr>
        <td class="alpha-half">
            <strong>Child discipline (<em>CA</em>)</strong><br>
&#8226;How were you disciplined as a child?<br>
&#8226;How do you think you will discipline your child?<br>
&#8226;How do you deal with your kids at home when they misbehave?</td>
        <td class="alpha-half">&nbsp;</td>
    </tr>
    <tr>
        <td colspan="2" class="alpha-section"><strong>FOLLOW-UP PLAN:</strong></td>
    </tr>
    <tr>
        <td colspan="2">
            <table class="alpha-followup" role="presentation">
                <tr>
                    <td><input type="checkbox" name="xml_fu_scbp" value="checked" aria-label="Supportive counselling by provider" <c:if test="${not bNew}">datafld="xml_fu_scbp"</c:if>></td>
                    <td>Supportive counselling by provider</td>
                    <td><input type="checkbox" name="xml_fu_homecare" value="checked" aria-label="Homecare" <c:if test="${not bNew}">datafld="xml_fu_homecare"</c:if>></td>
                    <td>Homecare</td>
                    <td><input type="checkbox" name="xml_fu_awhsc" value="checked" aria-label="Assaulted women's helpline / shelter / counseling" <c:if test="${not bNew}">datafld="xml_fu_awhsc"</c:if>></td>
                    <td>Assaulted women's helpline / shelter / counseling</td>
                </tr>
                <tr>
                    <td><input type="checkbox" name="xml_fu_apra" value="checked" aria-label="Additional prenatal appointments" <c:if test="${not bNew}">datafld="xml_fu_apra"</c:if>></td>
                    <td>Additional prenatal appointments</td>
                    <td><input type="checkbox" name="xml_fu_pcpsg" value="checked" aria-label="Parenting classes / parents' support group" <c:if test="${not bNew}">datafld="xml_fu_pcpsg"</c:if>></td>
                    <td>Parenting classes / parents' support group</td>
                    <td><input type="checkbox" name="xml_fu_la" value="checked" aria-label="Legal advice" <c:if test="${not bNew}">datafld="xml_fu_la"</c:if>></td>
                    <td>Legal advice</td>
                </tr>
                <tr>
                    <td><input type="checkbox" name="xml_fu_apoa" value="checked" aria-label="Additional postpartum appointments" <c:if test="${not bNew}">datafld="xml_fu_apoa"</c:if>></td>
                    <td>Additional postpartum appointments</td>
                    <td><input type="checkbox" name="xml_fu_atp" value="checked" aria-label="Addiction treatment programs" <c:if test="${not bNew}">datafld="xml_fu_atp"</c:if>></td>
                    <td>Addiction treatment programs</td>
                    <td><input type="checkbox" name="xml_fu_cas" value="checked" aria-label="Children's Aid Society" <c:if test="${not bNew}">datafld="xml_fu_cas"</c:if>></td>
                    <td>Children's Aid Society</td>
                </tr>
                <tr>
                    <td><input type="checkbox" name="xml_fu_awbv" value="checked" aria-label="Additional card card-body bg-body-tertiary baby visits" <c:if test="${not bNew}">datafld="xml_fu_awbv"</c:if>></td>
                    <td>Additional card card-body bg-body-tertiary baby visits</td>
                    <td><input type="checkbox" name="xml_fu_scr" value="checked" aria-label="Smoking cessation resources" <c:if test="${not bNew}">datafld="xml_fu_scr"</c:if>></td>
                    <td>Smoking cessation resources</td>
                    <td><input type="checkbox" name="xml_fu_other1" value="checked" aria-label="Other 1" <c:if test="${not bNew}">datafld="xml_fu_other1"</c:if>></td>
                    <td>Other: <input type="text" name="xml_fu_other11" aria-label="Other 1 details" <c:if test="${not bNew}">datafld="xml_fu_other1"</c:if>></td>
                </tr>
                <tr>
                    <td><input type="checkbox" name="xml_fu_phr" value="checked" aria-label="Public Health referral" <c:if test="${not bNew}">datafld="xml_fu_phr"</c:if>></td>
                    <td>Public Health referral</td>
                    <td><input type="checkbox" name="xml_fu_sw" value="checked" aria-label="Social Worker" <c:if test="${not bNew}">datafld="xml_fu_sw"</c:if>></td>
                    <td>Social Worker</td>
                    <td><input type="checkbox" name="xml_fu_other2" value="checked" aria-label="Other 2" <c:if test="${not bNew}">datafld="xml_fu_other2"</c:if>></td>
                    <td>Other: <input type="text" name="xml_fu_other21" aria-label="Other 2 details" <c:if test="${not bNew}">datafld="xml_fu_other21"</c:if>></td>
                </tr>
                <tr>
                    <td><input type="checkbox" name="xml_fu_pes" value="checked" aria-label="Prenatal education services" <c:if test="${not bNew}">datafld="xml_fu_pes"</c:if>></td>
                    <td>Prenatal education services</td>
                    <td><input type="checkbox" name="xml_fu_pp" value="checked" aria-label="Psychologist / Psychiatrist" <c:if test="${not bNew}">datafld="xml_fu_pp"</c:if>></td>
                    <td>Psychologist / Psychiatrist</td>
                    <td><input type="checkbox" name="xml_fu_other3" value="checked" aria-label="Other 3" <c:if test="${not bNew}">datafld="xml_fu_other3"</c:if>></td>
                    <td>Other: <input type="text" name="xml_fu_other31" aria-label="Other 3 details" <c:if test="${not bNew}">datafld="xml_fu_other31"</c:if>></td>
                </tr>
                <tr>
                    <td><input type="checkbox" name="xml_fu_nutritionist" value="checked" aria-label="Nutritionist" <c:if test="${not bNew}">datafld="xml_fu_nutritionist"</c:if>></td>
                    <td>Nutritionist</td>
                    <td><input type="checkbox" name="xml_fu_pmft" value="checked" aria-label="Psychotherapist / marital / family therapist" <c:if test="${not bNew}">datafld="xml_fu_pmft"</c:if>></td>
                    <td>Psychotherapist / marital / family therapist</td>
                    <td><input type="checkbox" name="xml_fu_other4" value="checked" aria-label="Other 4" <c:if test="${not bNew}">datafld="xml_fu_other4"</c:if>></td>
                    <td>Other: <input type="text" name="xml_fu_other41" aria-label="Other 4 details" <c:if test="${not bNew}">datafld="xml_fu_other41"</c:if>></td>
                </tr>
                <tr>
                    <td><input type="checkbox" name="xml_fu_crmg" value="checked" aria-label="Community resources / mothers' group" <c:if test="${not bNew}">datafld="xml_fu_crmg"</c:if>></td>
                    <td>Community resources / mothers' group</td>
                    <td>&nbsp;</td>
                    <td>&nbsp;</td>
                    <td>&nbsp;</td>
                    <td>&nbsp;</td>
                </tr>
            </table>
        </td>
    </tr>
    <tr>
        <td colspan="2">
            <p><strong>COMMENTS:</strong></p>
            <p>&nbsp;</p>
            <br>
        </td>
    </tr>
    <tr>
        <td>Date Completed&nbsp;:&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</td>
        <td>Signature :</td>
    </tr>
    </tbody>
</table>
<table class="alpha-footer" role="presentation">
    <tr>
        <td>
            <p>Copyright &copy; ALPHA Project 1993 Version: May 1998<br>
                *The ALPHA Guide is available through the Department of Family and Community Medicine, University of Toronto.</p>
        </td>
    </tr>
</table>
</body>
</html>
