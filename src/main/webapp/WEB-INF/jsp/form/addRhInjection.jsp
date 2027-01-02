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
<fmt:message key="global.javascript.calendar" var="calendarTexts"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="form.addRhInjection.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/share/calendar/calendar.css"/>
        <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <carlos:script src="/share/calendar/lang/${calendarTexts}" defer="defer"/>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/form/formScripts.js" defer="defer"/>
        <carlos:script src="/js/form/carlosAddRhInjection.js" defer="defer"/>
    </head>
    <body>
    <div>
    <form action="${pageContext.request.contextPath}/prevention/AddPrevention" method="post" id="injectForm"
          data-start="rh.addInjection"
          data-on-submit="rh.submit-injection"
          data-other-reason="${carlos:forHtmlAttribute(page.otherReasonText)}">
        <input type="hidden" name="prevention" value="RH"/>
        <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
        <input type="hidden" name="workflowId" value="${carlos:forHtmlAttribute(page.workflowId)}"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
        <input type="hidden" name="reason" value=""/>

        <fieldset>
            <legend><fmt:message key="form.addRhInjection.legend"/></legend>
            <div style="float: left;">
                <input name="given" type="radio" value="given" checked="checked"/><fmt:message key="form.addRhInjection.completed"/><br/>
                <input name="given" type="radio" value="refused"/><fmt:message key="form.addRhInjection.refused"/><br/>
            </div>
            <div style="float: left; margin-left: 30px;">
                <label for="prevDate" class="fields"><fmt:message key="form.addRhInjection.date"/></label>
                <input type="text" name="prevDate" id="prevDate" value="${carlos:forHtmlAttribute(page.prevDate)}" size="9"/>
                <a id="date"><img title="<fmt:message key='form.addRhInjection.calendar'/>" src="${pageContext.request.contextPath}/images/cal.gif" alt="<fmt:message key='form.addRhInjection.calendar'/>" border="0"/></a>
                <br/>
                <label for="providerDrop" class="fields"><fmt:message key="form.addRhInjection.provider"/></label>
                <input type="text" name="providerName" id="providerName" value="${carlos:forHtmlAttribute(page.providerName)}"/>
                <select id="providerDrop" name="provider" data-on-change="rh.provider-changed">
                    <c:forEach items="${page.providers}" var="prov">
                        <option value="${carlos:forHtmlAttribute(prov.providerNo)}"${prov.providerNo eq page.selectedProviderNo ? ' selected="selected"' : ''}><carlos:encode value="${prov.lastName}"/> <carlos:encode value="${prov.firstName}"/></option>
                    </c:forEach>
                    <option value="-1"${page.selectedProviderNo eq '-1' ? ' selected="selected"' : ''}><fmt:message key="form.addRhInjection.reason.other"/></option>
                </select>
            </div>
        </fieldset>
        <fieldset>
            <legend><fmt:message key="form.addRhInjection.result"/></legend>
            <label for="location"><fmt:message key="form.addRhInjection.hospitalClinic"/></label>
            <input type="text" id="location" name="location"/><br/>
            <label for="route"><fmt:message key="form.addRhInjection.route"/></label>
            <input type="text" id="route" name="route"/><br/>
            <label for="lot"><fmt:message key="form.addRhInjection.lotNo"/></label>
            <input type="text" id="lot" name="lot"/><br/>
            <label for="product"><fmt:message key="form.addRhInjection.product"/></label>
            <input type="text" id="product" name="product"/><br/>
            <label for="manufacture"><fmt:message key="form.addRhInjection.manufacture"/></label>
            <input type="text" id="manufacture" name="manufacture"/><br/>
            <label for="dosage"><fmt:message key="form.addRhInjection.dosage"/></label>
            <input type="text" id="dosage" name="dosage" size="9"/><small><fmt:message key="form.addRhInjection.unitsMcg"/></small>
        </fieldset>

        <fieldset>
            <legend><fmt:message key="form.addRhInjection.reasonLegend"/></legend>
            <ul>
                <li><input type="radio" name="reason_check" value="<fmt:message key='form.addRhInjection.reason.antepartum'/>" checked="checked"/><fmt:message key="form.addRhInjection.reason.antepartum"/></li>
                <li><input type="radio" name="reason_check" value="<fmt:message key='form.addRhInjection.amniocentesis'/>"/><fmt:message key="form.addRhInjection.amniocentesis"/></li>
                <li><input type="radio" name="reason_check" value="<fmt:message key='form.addRhInjection.reason.ectopicPregnancy'/>"/><fmt:message key="form.addRhInjection.reason.ectopicPregnancy"/></li>
                <li><input type="radio" name="reason_check" value="<fmt:message key='form.addRhInjection.antenatalBleeding'/>"/><fmt:message key="form.addRhInjection.antenatalBleeding"/></li>
                <li><input type="radio" name="reason_check" value="<fmt:message key='form.addRhInjection.reason.spontaneousAbortion'/>"/><fmt:message key="form.addRhInjection.reason.spontaneousAbortion"/></li>
                <li><input type="radio" name="reason_check" value="<fmt:message key='form.addRhInjection.reason.therapeuticAbortion'/>"/><fmt:message key="form.addRhInjection.reason.therapeuticAbortion"/></li>
                <li><input type="radio" name="reason_check" value="<fmt:message key='form.addRhInjection.reason.plateletTransfusion'/>"/><fmt:message key="form.addRhInjection.reason.plateletTransfusion"/></li>
                <li><input type="radio" name="reason_check" value="<fmt:message key='form.addRhInjection.postpartum'/>"/><fmt:message key="form.addRhInjection.postpartum"/></li>
                <li><input type="radio" name="reason_check" value="<fmt:message key='form.addRhInjection.reason.other'/>"/><fmt:message key="form.addRhInjection.reason.other"/>
                    <input type="text" name="reasonOtherText" id="reasonOtherText"/></li>
            </ul>
        </fieldset>
        &nbsp;<input type="submit" value="<fmt:message key='form.addRhInjection.saveInjection'/>"/>
    </form>
    </div>
    </body>
</html>
