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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <title><fmt:message key="provider.formALPHAprint.title"/></title>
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
        table.alpha-print > tbody > tr > th {
            border: 1px solid #000000;
            padding: 4px;
            vertical-align: top;
        }
        table.alpha-header {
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
        .alpha-intro {
            width: 92%;
            text-align: justify;
            font-size: smaller;
        }
        .alpha-addressograph {
            width: 8%;
            font-size: small;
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
        .alpha-outcomes {
            text-align: center;
            font-size: small;
        }
    </style>
</head>
<body>

<table class="alpha-print" role="presentation">
    <tr>
        <td colspan="2">
            <table class="alpha-header" role="presentation">
                <tr>
                    <td class="alpha-header-title"><fmt:message key="provider.formALPHAprint.assessmentTitle"/></td>
                    <td class="alpha-header-actions"><a href="${pageContext.request.contextPath}/provider/ViewFormALPHAprint1"><fmt:message key="provider.formALPHAprint.nextPage"/></a> | <button type="button" class="link-button" data-on-click="print-page"><fmt:message key="provider.formALPHAprint.print"/></button></td>
                </tr>
            </table>
        </td>
    </tr>
    <tr>
        <td class="alpha-intro"><fmt:message key="provider.formALPHAprint.introduction"/><br>
            <fmt:message key="provider.formALPHAprint.concernGuidance"/><br>
            <em><fmt:message key="provider.formALPHAprint.sensitivityWarning"/></em></td>
        <td class="alpha-addressograph"><fmt:message key="provider.formALPHAprint.addressograph"/></td>
    </tr>
</table>

<table class="alpha-print">
    <thead>
    <tr>
        <th scope="col" class="alpha-col-head"><fmt:message key="provider.formALPHAprint.antenatalFactors"/></th>
        <th scope="col" class="alpha-col-head"><fmt:message key="provider.formALPHAprint.commentsPlan"/></th>
    </tr>
    </thead>
    <tbody>
    <tr>
        <td colspan="2" class="alpha-section"><fmt:message key="provider.formALPHAprint.familyFactors"/></td>
    </tr>
    <tr>
        <td class="alpha-half"><strong><fmt:message key="provider.formALPHAprint.socialSupport"/></strong> (<strong><em>CA, WA,</em></strong> PD)<br>
            <fmt:message key="provider.formALPHAprint.socialSupport.q1"/><br>
            <fmt:message key="provider.formALPHAprint.socialSupport.q2"/></td>
        <td class="alpha-half"><c:choose><c:when test="${not empty param.xml_ff_socialsupport}"><carlos:encode value="${param.xml_ff_socialsupport}"/></c:when><c:otherwise>&nbsp;</c:otherwise></c:choose></td>
    </tr>
    <tr>
        <td class="alpha-half"><strong><fmt:message key="provider.formALPHAprint.stressfulLifeEvents"/></strong> (<strong><em>CA, WA, PD,</em></strong> PI)<br>
            <fmt:message key="provider.formALPHAprint.stressfulLifeEvents.q1"/><br>
            <fmt:message key="provider.formALPHAprint.stressfulLifeEvents.q2"/></td>
        <td class="alpha-half"><c:choose><c:when test="${not empty param.xml_ff_recentstressfullifeevents}"><carlos:encode value="${param.xml_ff_recentstressfullifeevents}"/></c:when><c:otherwise>&nbsp;</c:otherwise></c:choose></td>
    </tr>
    <tr>
        <td class="alpha-half"><strong><fmt:message key="provider.formALPHAprint.coupleRelationship"/></strong> (<strong><em>CD, PD,</em></strong> WA, CA)<br>
            <fmt:message key="provider.formALPHAprint.coupleRelationship.q1"/><br>
            <fmt:message key="provider.formALPHAprint.coupleRelationship.q2"/></td>
        <td class="alpha-half"><c:choose><c:when test="${not empty param.xml_ff_couplerelationship}"><carlos:encode value="${param.xml_ff_couplerelationship}"/></c:when><c:otherwise>&nbsp;</c:otherwise></c:choose></td>
    </tr>
    <tr>
        <td colspan="2" class="alpha-section"><fmt:message key="provider.formALPHAprint.maternalFactors"/></td>
    </tr>
    <tr>
        <td class="alpha-half"><strong><fmt:message key="provider.formALPHAprint.prenatalCareLateOnset"/></strong> (<strong><em>WA</em></strong>)<br>
            <fmt:message key="provider.formALPHAprint.prenatalCareLateOnset.q1"/></td>
        <td class="alpha-half"><c:choose><c:when test="${not empty param.xml_mf_prenatalcare}"><carlos:encode value="${param.xml_mf_prenatalcare}"/></c:when><c:otherwise>&nbsp;</c:otherwise></c:choose></td>
    </tr>
    <tr>
        <td class="alpha-half"><strong><fmt:message key="provider.formALPHAprint.prenatalEducation"/></strong> (<strong><em>CA</em></strong>)<br>
            <fmt:message key="provider.formALPHAprint.prenatalEducation.q1"/></td>
        <td class="alpha-half"><c:choose><c:when test="${not empty param.xml_mf_prenataleducation}"><carlos:encode value="${param.xml_mf_prenataleducation}"/></c:when><c:otherwise>&nbsp;</c:otherwise></c:choose></td>
    </tr>
    <tr>
        <td class="alpha-half"><strong><fmt:message key="provider.formALPHAprint.feelingsTowardPregnancy20Weeks"/></strong> (<strong><em>CA, WA</em></strong>)<br>
            <fmt:message key="provider.formALPHAprint.feelingsTowardPregnancy20Weeks.q1"/><br>
            <fmt:message key="provider.formALPHAprint.feelingsTowardPregnancy20Weeks.q2"/></td>
        <td class="alpha-half"><c:choose><c:when test="${not empty param.xml_mf_feelingstopregnancy20}"><carlos:encode value="${param.xml_mf_feelingstopregnancy20}"/></c:when><c:otherwise>&nbsp;</c:otherwise></c:choose></td>
    </tr>
    <tr>
        <td class="alpha-half"><strong><fmt:message key="provider.formALPHAprint.relationshipWithParentsChildhood"/></strong> (<strong><em>CA</em></strong>)<br>
            <fmt:message key="provider.formALPHAprint.relationshipWithParentsChildhood.q1"/><br>
            <fmt:message key="provider.formALPHAprint.relationshipWithParentsChildhood.q2"/></td>
        <td class="alpha-half"><c:choose><c:when test="${not empty param.xml_mf_relationshipwithparents}"><carlos:encode value="${param.xml_mf_relationshipwithparents}"/></c:when><c:otherwise>&nbsp;</c:otherwise></c:choose></td>
    </tr>
    <tr>
        <td class="alpha-half"><strong><fmt:message key="provider.formALPHAprint.selfEsteem"/></strong> (<strong><em>CA,</em></strong> WA)<br>
            <fmt:message key="provider.formALPHAprint.selfEsteem.q1"/></td>
        <td class="alpha-half"><c:choose><c:when test="${not empty param.xml_mf_selfesteem}"><carlos:encode value="${param.xml_mf_selfesteem}"/></c:when><c:otherwise>&nbsp;</c:otherwise></c:choose></td>
    </tr>
    <tr>
        <td class="alpha-half"><strong><fmt:message key="provider.formALPHAprint.historyPsychiatricEmotionalProblems"/></strong> (<strong><em>CA, WA,</em></strong> PD)<br>
            <fmt:message key="provider.formALPHAprint.historyPsychiatricEmotionalProblems.q1"/><br>
            <fmt:message key="provider.formALPHAprint.historyPsychiatricEmotionalProblems.q2"/></td>
        <td class="alpha-half"><c:choose><c:when test="${not empty param.xml_mf_historypsychiatricemaotional}"><carlos:encode value="${param.xml_mf_historypsychiatricemaotional}"/></c:when><c:otherwise>&nbsp;</c:otherwise></c:choose></td>
    </tr>
    <tr>
        <td class="alpha-half"><strong><fmt:message key="provider.formALPHAprint.depressionThisPregnancy"/></strong> (<strong><em>PD</em></strong>)<br>
            <fmt:message key="provider.formALPHAprint.depressionThisPregnancy.q1"/></td>
        <td class="alpha-half"><c:choose><c:when test="${not empty param.xml_mf_depression}"><carlos:encode value="${param.xml_mf_depression}"/></c:when><c:otherwise>&nbsp;</c:otherwise></c:choose></td>
    </tr>
    <tr>
        <td colspan="2" class="alpha-outcomes"><strong><fmt:message key="provider.formALPHAprint.associatedPostpartumOutcomes"/></strong><br>
            <fmt:message key="provider.formALPHAprint.associatedPostpartumOutcomes.detail"/> <strong><em><fmt:message key="provider.formALPHAprint.associatedPostpartumOutcomes.boldItalic"/></em></strong> <fmt:message key="provider.formALPHAprint.associatedPostpartumOutcomes.goodEvidence"/> <strong>CA</strong>&nbsp;&#150;&nbsp;<fmt:message key="provider.formALPHAprint.associatedPostpartumOutcomes.childAbuse"/> <strong>CD</strong>&nbsp;&#150;&nbsp;<fmt:message key="provider.formALPHAprint.associatedPostpartumOutcomes.coupleDysfunction"/> <strong>PI</strong>&nbsp;&#150;&nbsp;<fmt:message key="provider.formALPHAprint.associatedPostpartumOutcomes.physicalIllness"/> <strong>PD</strong>&nbsp;&#150;&nbsp;<fmt:message key="provider.formALPHAprint.associatedPostpartumOutcomes.postpartumDepression"/> <strong>WA</strong>&nbsp;&#150;&nbsp;<fmt:message key="provider.formALPHAprint.associatedPostpartumOutcomes.womanAbuse"/></td>
    </tr>
    </tbody>
</table>

</body>
</html>
