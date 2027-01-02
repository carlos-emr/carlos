<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Page role: Renders `reportConfiguration.jsp` for the reporting workflow.
  Access checks, missing-template fallback (DEF-260), and reportConfig view model
  are populated by ReportTemplateLibraryController and ReportTemplateRunController.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.javascript.calendar" var="calendarLang"/>
<c:set var="ctx" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${ctx}/images/favicon.ico"/>
        <title>Report by Template</title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css" title="win2k-cold-1"/>
        <carlos:stylesheet href="/oscarReport/reportByTemplate/reportByTemplateLayout.css"/>
        <carlos:stylesheet href="/css/report/reportByTemplate.css"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <c:choose>
            <c:when test="${calendarLang == 'calendar-fr.js'}">
                <carlos:script src="/share/calendar/lang/calendar-fr.js" defer="defer"/>
            </c:when>
            <c:when test="${calendarLang == 'calendar-es.js'}">
                <carlos:script src="/share/calendar/lang/calendar-es.js" defer="defer"/>
            </c:when>
            <c:when test="${calendarLang == 'calendar-pl.js'}">
                <carlos:script src="/share/calendar/lang/calendar-pl.js" defer="defer"/>
            </c:when>
            <c:when test="${calendarLang == 'calendar-pt.js'}">
                <carlos:script src="/share/calendar/lang/calendar-pt.js" defer="defer"/>
            </c:when>
            <c:otherwise>
                <carlos:script src="/share/calendar/lang/calendar-en.js" defer="defer"/>
            </c:otherwise>
        </c:choose>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
        <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/report/reportTemplateConfig.js" defer="defer"/>
    </head>

    <body class="rbt-page">

    <%@ include file="rbtTopNav.jspf" %>

    <h3>
        ${carlos:forHtml(reportConfig.title)}<br>
        <small>${carlos:forHtml(reportConfig.description)}</small>
    </h3>

    <c:if test="${ not empty errormsg }">
        <div class="alert alert-danger">
            <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
            <%-- A limit refusal names its limit in the user's language (#5849) and, while an administrator can still
                 raise that limit, the carlos.properties setting to change; other errors keep their English text. --%>
            <c:choose>
                <c:when test="${not empty errormsgKey}"><fmt:message key="${errormsgKey}" var="errormsgText"><fmt:param value="${errormsgArg}"/></fmt:message><carlos:encode value="${errormsgText}" context="html"/><c:if test="${not empty errormsgSetting}"><fmt:message key="report.limit.administratorCanRaise" var="errormsgSettingText"><fmt:param value="${errormsgSetting}"/></fmt:message> <carlos:encode value="${errormsgSettingText}" context="html"/></c:if></c:when>
                <c:otherwise>${carlos:forHtml(errormsg)}</c:otherwise>
            </c:choose>
        </div>
    </c:if>

    <div class="card card-body bg-body-tertiary configDiv" id="manageGroups">
        <form class="form" action="${ctx}/oscarReport/reportByTemplate/GenerateReportAction"
              method="post" data-on-submit="rbt.config.validate">
            <input type="hidden" name="templateId" value="${carlos:forHtmlAttribute(reportConfig.templateId)}">
            <input type="hidden" name="type" value="${carlos:forHtmlAttribute(reportConfig.templateType)}">

            <c:forEach var="curparam" items="${reportConfig.parameters}">
                <div class="mb-3">
                    <label class="form-label" for="${carlos:forHtmlAttribute(curparam.paramId)}"><strong>Step <carlos:encode value="${curparam.stepNumber}" context="html"/>
                        : </strong> <carlos:encode value="${curparam.paramDescription}" context="html"/>
                    </label>

                    <c:choose>
                        <c:when test="${curparam.paramType eq 'list'}">
                            <div>
                                <select name="${carlos:forHtmlAttribute(curparam.paramId)}" id="${carlos:forHtmlAttribute(curparam.paramId)}">
                                    <c:forEach var="curchoice" items="${curparam.choices}">
                                        <option value="${carlos:forHtmlAttribute(curchoice.choiceId)}"><carlos:encode value="${curchoice.choiceText}" context="html"/></option>
                                    </c:forEach>
                                </select>
                            </div>
                        </c:when>
                        <c:when test="${curparam.paramType eq 'text'}">
                            <div>
                                <input type="text" name="${carlos:forHtmlAttribute(curparam.paramId)}" id="${carlos:forHtmlAttribute(curparam.paramId)}"/>
                            </div>
                        </c:when>
                        <c:when test="${curparam.paramType eq 'date'}">
                            <div>
                                <div class="input-group" id="${carlos:forHtmlAttribute(curparam.paramId)}"
                                     data-start="rbt.config.calendar"
                                     data-input-id="${carlos:forHtmlAttribute(curparam.dateFieldId)}"
                                     data-button-id="${carlos:forHtmlAttribute(curparam.calendarButtonId)}">
                                    <input type="text" class="datefield" id="${carlos:forHtmlAttribute(curparam.dateFieldId)}" name="${carlos:forHtmlAttribute(curparam.paramId)}"/>
                                    <span class="input-group-text">
                                        <a id="${carlos:forHtmlAttribute(curparam.calendarButtonId)}">
                                            <img title="Calendar" src="${ctx}/images/cal.gif" alt="Calendar">
                                        </a>
                                    </span>
                                </div>
                            </div>
                        </c:when>
                        <c:when test="${curparam.paramType eq 'check'}">
                            <input type="hidden" name="${carlos:forHtmlAttribute(curparam.paramId)}:check" value=""/>
                            <div>
                                <input type="checkbox" name="mastercheck" id="mastercheck${carlos:forHtmlAttribute(curparam.index)}"
                                       data-on-click="rbt.config.check-all"
                                       data-check-class="${carlos:forHtmlAttribute(curparam.checkGroupClass)}"/>
                                <c:forEach var="curchoice" items="${curparam.choices}">
                                    <div class="form-check">
                                        <input type="checkbox" class="form-check-input ${carlos:forHtmlAttribute(curparam.checkGroupClass)}"
                                               name="${carlos:forHtmlAttribute(curparam.paramId)}"
                                               id="${carlos:forHtmlAttribute(curchoice.inputId)}"
                                               value="${carlos:forHtmlAttribute(curchoice.choiceId)}"/>
                                        <label class="form-check-label" for="${carlos:forHtmlAttribute(curchoice.inputId)}"><carlos:encode value="${curchoice.choiceText}" context="html"/></label>
                                    </div>
                                </c:forEach>
                            </div>
                        </c:when>
                        <c:when test="${curparam.paramType eq 'textlist'}">
                            <div>
                                <input type="text" placeholder="Comma Separated" name="${carlos:forHtmlAttribute(curparam.paramId)}:list"
                                       id="${carlos:forHtmlAttribute(curparam.paramId)}"/>
                            </div>
                        </c:when>
                    </c:choose>
                </div>
            </c:forEach>

            <div class="mb-3">
                <label class="form-label"><strong>Step <carlos:encode value="${reportConfig.runStepNumber}" context="html"/>:</strong></label>
                <div>
                    <input type="submit" class="btn btn-primary" name="submitButton" value="Run Query"/>
                </div>
            </div>
        </form>
    </div>

    <div id="optionsDiv" class="form-actions">
        <a href="${ctx}/oscarReport/reportByTemplate/ViewViewTemplate?templateid=${carlos:forUriComponent(reportConfig.templateId)}" class="link">View Template XML</a>
        <%-- Template changes require _admin or _admin.reporting write. --%>
        <c:if test="${rbtCanAuthor}">
            <a href="${ctx}/oscarReport/reportByTemplate/ViewAddEditTemplate?templateid=${carlos:forUriComponent(reportConfig.templateId)}&amp;opentext=1" class="link">Edit Template</a>
            <a href="#" class="link"
               data-on-click="rbt.config.delete"
               data-template-id="${carlos:forHtmlAttribute(reportConfig.templateId)}"
               data-delete-url="${ctx}/oscarReport/reportByTemplate/deleteTemplate">Delete Template</a>
        </c:if>
    </div>

    </body>
</html>
