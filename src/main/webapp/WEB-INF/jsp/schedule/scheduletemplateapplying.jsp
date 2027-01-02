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
<%--
    Purpose: Allows scheduling staff to apply a schedule template to a provider's calendar by
             selecting days of the week, date ranges, and site locations.

    Features:
    - View and delete existing recurring schedules (rschedule) for a provider
    - Apply a schedule template to one or more days of the week
    - Supports alternate-week scheduling (A/B weeks)
    - Multi-site location selection per day
    - Displays a live template preview via scheduleDisplayTemplate.jsp

    Parameters:
    - provider_no  (String) — provider number from session/URL
    - provider_name (String) — display name of the provider
    - sdate        (String, optional) — schedule start date (yyyy-MM-dd)
    - alternate    (String, optional) — "checked" to enable alternate-week mode

    Delete sends the form to schedule/TemplatePeriodDelete, Next to schedule/CreateDate.
    The completed provider selection is published for the subsequent Apply request.

    @since 2001-02-01
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="schedule.scheduletemplateapplying.btnDelete" var="btnDelete"/>
<fmt:message key="schedule.scheduletemplateapplying.btnNext" var="btnNext"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(page.htmlLang)}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <title><fmt:message key="schedule.scheduletemplateapplying.title"/></title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/schedule/scheduletemplateapplying.js" defer="defer"/>
    </head>
    <body>
    <div class="container-fluid py-3">
    <form method="post" name="schedule" action="${pageContext.request.contextPath}/schedule/CreateDate"
          data-start="schedule.templateApplying"
          data-on-submit="schedule.applyTemplate"
          data-settings="${carlos:forJsonAttribute(page.settings)}">

        <h4><fmt:message key="schedule.scheduletemplateapplying.msgMainLabel"/></h4>
        <div class="alert alert-info">
            <fmt:message key="schedule.scheduletemplateapplying.msgStepOne"/>
            <br>
            <fmt:message key="schedule.scheduletemplateapplying.msgStepTwo"/>
            <br>
            <fmt:message key="schedule.scheduletemplateapplying.msgStepThree"/>
            <br>
            <fmt:message key="schedule.scheduletemplateapplying.msgStepFour"/>
        </div>
        <div class="card card-body bg-body-tertiary">
            <div class="row">
            <div class="col-md-10">
                        <table style="width:99%">
                            <tr>
                                <td class="bg-success-subtle"><b><carlos:encode value="${page.providerName}"/>
                                </b>
                                    <input type="hidden" name="provider_name"
                                           value="${carlos:forHtmlAttribute(page.providerName)}"></td>
                                <td class="bg-success-subtle text-end"><select
                                        name="select" data-on-change="schedule.selectRule">
                                    <c:forEach var="period" items="${page.periods}">
                                    <option value="${carlos:forHtmlAttribute(period.sdate)}"<c:if test="${period.selected}"> selected</c:if>>
                                        <carlos:encode value="${period.label}"/>
                                    </option>
                                    </c:forEach>
                                </select> <input type="button" name="command" class="btn btn-secondary"
                                                 value="${carlos:forHtmlAttribute(btnDelete)}"
                                                 data-on-click="schedule.deletePeriod">
                                </td>
                            </tr>
                            <tr>
                                <td style="color: red" colspan="2">&nbsp;</td>
                            </tr>
                            <tr>
                                <td class="bg-success-subtle" colspan="2"><fmt:message key="schedule.scheduletemplateapplying.msgDate"/> <fmt:message key="schedule.scheduletemplateapplying.msgFrom"/>:
                                    <input type="text" name="syear" maxlength="4" value="${carlos:forHtmlAttribute(page.syear)}"
                                           style="width: 40px;"> -
                                    <input type="text" name="smonth" maxlength="2" value="${carlos:forHtmlAttribute(page.smonth)}"
                                           style="width: 30px;"> -
                                    <input type="text" name="sday" maxlength="2" value="${carlos:forHtmlAttribute(page.sday)}"
                                           data-on-change="schedule.checkStartDate" style="width: 30px;"> <fmt:message key="schedule.scheduletemplateapplying.msgDateFormat"/> &nbsp;
                                    &nbsp; <fmt:message key="schedule.scheduletemplateapplying.msgTo"/>:
                                    <input type="text" name="eyear" maxlength="4" value="${carlos:forHtmlAttribute(page.eyear)}"
                                           style="width: 40px;">
                                    <input type="hidden" name="origeyear" value="${carlos:forHtmlAttribute(page.eyear)}"> -
                                    <input type="text" name="emonth" size="2" maxlength="2" value="${carlos:forHtmlAttribute(page.emonth)}"
                                           style="width: 30px;">
                                    <input type="hidden" name="origemonth" value="${carlos:forHtmlAttribute(page.emonth)}"> -
                                    <input type="text" name="eday" maxlength="2" value="${carlos:forHtmlAttribute(page.eday)}"
                                           data-on-change="schedule.checkEndDate" style="width: 30px;">
                                    <input type="hidden" name="origeday" value="${carlos:forHtmlAttribute(page.eday)}"></td>
                            </tr>
                            <tr>
                                <td colspan="2">&nbsp;</td>
                            </tr>
                            <tr>
                                <td colspan="2"><fmt:message key="schedule.scheduletemplateapplying.msgAvaiableEvery"/> (<fmt:message key="schedule.scheduletemplateapplying.msgDayOfWeek"/>):
                                    <input type="checkbox" name="alternate" value="checked"
                                           data-on-click="schedule.toggleAlternate"<c:if test="${page.alternate}"> checked</c:if>><fmt:message key="schedule.scheduletemplateapplying.msgAlternateWeekSetting"/></td>
                            </tr>
                            <tr>
                                <td style="text-align:center; white-space:nowrap" colspan="2">
                                    <table class="table table-sm talbe-bordered">
                                        <tr>
                                            <td style="width:70%">
                                                <table class="table table-bordered">
                                                    <c:forEach var="day" items="${page.weekA}">
                                                    <tr<c:if test="${not empty day.rowClass}"> class="${carlos:forHtmlAttribute(day.rowClass)}"</c:if>>
                                                        <td>
                                                            <input type="checkbox"
                                                                   name="${carlos:forHtmlAttribute(day.checkboxName)}"
                                                                   value="${carlos:forHtmlAttribute(day.dayValue)}"
                                                                   data-on-click="schedule.toggleDay"<c:if test="${day.checked}"> checked</c:if><c:if test="${day.excludedSiteSelected}"> disabled</c:if>>
                                                            <fmt:message key="${day.labelKey}"/>
                                                        </td>
                                                        <td><input type="text"
                                                                   name="${carlos:forHtmlAttribute(day.fromName)}"
                                                                   size="20"
                                                                   value="${carlos:forHtmlAttribute(day.templateValue)}"
                                                                   readonly>
                                                            <input type="button" class="btn btn-secondary"
                                                                   name="${carlos:forHtmlAttribute(day.buttonName)}"
                                                                   value="&lt;&lt;"
                                                                   data-on-click="schedule.copyTemplate"
                                                                   data-target="${carlos:forHtmlAttribute(day.fromName)}">
                                                            <c:if test="${page.moreAddr}">
                                                            <select name="${carlos:forHtmlAttribute(day.addrName)}"
                                                                    data-on-change="schedule.syncSiteColor"
                                                                    data-multisite-select="${page.multisites ? 'true' : 'false'}"<c:if test="${day.excludedSiteSelected}"> disabled style="text-decoration:line-through;<c:if test="${page.multisites and not empty day.selectedSiteColor}"> background-color:${carlos:forHtmlAttribute(day.selectedSiteColor)};</c:if>"</c:if><c:if test="${not day.excludedSiteSelected and page.multisites and not empty day.selectedSiteColor}"> style="background-color:${carlos:forHtmlAttribute(day.selectedSiteColor)};"</c:if>>
                                                                <c:forEach var="site" items="${day.siteOptions}">
                                                                <option value="${carlos:forHtmlAttribute(site.value)}"<c:if test="${site.selected}"> selected</c:if><c:if test="${page.multisites and not empty site.color}"> style="background-color:${carlos:forHtmlAttribute(site.color)}"</c:if>><carlos:encode value="${site.value}"/></option>
                                                                </c:forEach>
                                                            </select>
                                                            </c:if>
                                                        </td>
                                                    </tr>
                                                    </c:forEach>
                                                    <c:if test="${page.showWeekB}">
                                                    <c:forEach var="day" items="${page.weekB}">
                                                    <tr<c:if test="${not empty day.rowClass}"> class="${carlos:forHtmlAttribute(day.rowClass)}"</c:if>>
                                                        <td>
                                                            <input type="checkbox"
                                                                   name="${carlos:forHtmlAttribute(day.checkboxName)}"
                                                                   value="${carlos:forHtmlAttribute(day.dayValue)}"
                                                                   data-on-click="schedule.toggleDay"<c:if test="${day.checked}"> checked</c:if><c:if test="${day.excludedSiteSelected}"> disabled</c:if>>
                                                            <fmt:message key="${day.labelKey}"/>
                                                        </td>
                                                        <td><input type="text"
                                                                   name="${carlos:forHtmlAttribute(day.fromName)}"
                                                                   size="20"
                                                                   value="${carlos:forHtmlAttribute(day.templateValue)}">
                                                            <input type="button"
                                                                   name="${carlos:forHtmlAttribute(day.buttonName)}"
                                                                   value="&lt;&lt;"
                                                                   data-on-click="schedule.copyTemplate"
                                                                   data-target="${carlos:forHtmlAttribute(day.fromName)}">
                                                            <c:if test="${page.moreAddr}">
                                                            <select name="${carlos:forHtmlAttribute(day.addrName)}"
                                                                    data-on-change="schedule.syncSiteColor"
                                                                    data-multisite-select="${page.multisites ? 'true' : 'false'}"<c:if test="${day.excludedSiteSelected}"> disabled style="text-decoration:line-through;<c:if test="${page.multisites and not empty day.selectedSiteColor}"> background-color:${carlos:forHtmlAttribute(day.selectedSiteColor)};</c:if>"</c:if><c:if test="${not day.excludedSiteSelected and page.multisites and not empty day.selectedSiteColor}"> style="background-color:${carlos:forHtmlAttribute(day.selectedSiteColor)};"</c:if>>
                                                                <c:forEach var="site" items="${day.siteOptions}">
                                                                <option value="${carlos:forHtmlAttribute(site.value)}"<c:if test="${site.selected}"> selected</c:if><c:if test="${page.multisites and not empty site.color}"> style="background-color:${carlos:forHtmlAttribute(site.color)}"</c:if>><carlos:encode value="${site.value}"/></option>
                                                                </c:forEach>
                                                            </select>
                                                            </c:if>
                                                        </td>
                                                    </tr>
                                                    </c:forEach>
                                                    </c:if>
                                                </table>
                                            </td>
                                            <td><select style="width:100%;height:100%"
                                                        size="${carlos:forHtmlAttribute(page.templateListSize)}"
                                                        data-on-click="schedule.displayTemplate" name="mytemplate">
                                                <c:forEach var="template" items="${page.templates}">
                                                <option value="${carlos:forHtmlAttribute(template.name)}"><carlos:encode value="${template.label}"/>
                                                </option>
                                                </c:forEach>
                                            </select></td>
                                        </tr>
                                    </table>

                                    <input type="hidden" name="day_of_week" value="">
                                    <input type="hidden" name="avail_hour" value="">
                                    <input type="hidden" name="day_of_weekB" value="">
                                    <input type="hidden" name="avail_hourB" value="">

                                </td>
                            </tr>
                            <tr>
                                <td colspan="2">&nbsp;</td>
                            </tr>
                            <tr>
                                <td colspan="2">&nbsp;</td>
                            </tr>
                            <tr>
                                <td colspan="2">
                                    <div class="text-end">
                                        <input type="hidden" name="templateSelection" value="${carlos:forHtmlAttribute(page.templateSelection)}">
                                        <input type="hidden" name="provider_no" value="${carlos:forHtmlAttribute(page.providerNo)}">
                                        <input type="hidden" name="available" value="${carlos:forHtmlAttribute(page.availableValue)}">
                                        <input type="submit" class="btn btn-primary" value="${carlos:forHtmlAttribute(btnNext)}">
                                    </div>
                                </td>
                            </tr>
                        </table>
            </div><!-- col-md-10 -->
            <div class="col-md-2">
                <div id="template" aria-live="polite"></div>
            </div><!-- col-md-2 -->
            </div><!-- row -->
        </div><!-- card -->
    </form>
    </div><!-- container-fluid -->
    </body>
</html>
