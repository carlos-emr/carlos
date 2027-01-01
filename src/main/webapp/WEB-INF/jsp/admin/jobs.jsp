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
    Purpose:
        Administration > Jobs Management: list, create, edit, enable / disable, cancel and
        schedule OscarJob rows through the /ws/rs/jobs REST service.

    Features:
        Job rows are built with DOM APIs (the stored name is text, never markup). The schedule
        dialog restores a stored six-field cron exactly or, when it cannot, explains why and
        disables Save so the stored schedule is never rewritten.

    Parameters:
        None (all data is loaded from /ws/rs/jobs; _admin r to view).

    @since CARLOS heritage page; documented 2026-10 for issue #4131
--%>
<!DOCTYPE html>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.jobs.scheduleNotEditable" var="msgScheduleNotEditable"/>
<fmt:message key="admin.jobs.saveError" var="jobsSaveErrorLabel"/>
<fmt:message key="admin.jobs.saveUnconfirmed" var="jobsSaveUnconfirmedLabel"/>
<fmt:message key="admin.jobs.loadError" var="jobsLoadErrorLabel"/>
<fmt:message key="admin.jobs.savedValuesUnavailable" var="jobsSavedValuesUnavailableLabel"/>
<fmt:message key="admin.jobs.scheduleActivationFailed" var="jobsScheduleActivationFailedLabel"/>
<fmt:message key="admin.jobs.scheduleJob" var="jobsScheduleJobLabel"/>
<fmt:message key="admin.jobs.saveJob" var="jobsSaveJobLabel"/>
<fmt:message key="admin.jobs.save" var="jobsSaveLabel"/>
<fmt:message key="admin.jobs.cancel" var="jobsCancelLabel"/>
<fmt:message key="admin.jobs.enabledStatus" var="jobsEnabledStatusLabel"/>
<fmt:message key="admin.jobs.disabledStatus" var="jobsDisabledStatusLabel"/>
<fmt:message key="admin.jobs.disable" var="jobsDisableLabel"/>
<fmt:message key="admin.jobs.enable" var="jobsEnableLabel"/>
<fmt:message key="admin.jobs.notAvailable" var="jobsNotAvailableLabel"/>
<fmt:message key="admin.jobs.errorRetrievingJobs" var="jobsErrorRetrievingLabel"/>
<fmt:message key="admin.jobs.msgProvideName" var="jobsMsgProvideNameLabel"/>
<fmt:message key="admin.jobs.msgProvideType" var="jobsMsgProvideTypeLabel"/>
<fmt:message key="admin.jobs.msgProvideProvider" var="jobsMsgProvideProviderLabel"/>
<carlos:scriptPolicy/>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.jobs.title"/></title>

        <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>

        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
        <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/admin/jobs.js" defer="defer"/>

        <style>
            .red {
                color: red
            }

        </style>
    </head>

    <body class="BodyStyle">
    <div id="jobsPage"
         data-start="admin.jobs"
         data-context-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"
         data-current-provider-no="${carlos:forHtmlAttribute(currentProviderNo)}"
         data-save-error="${carlos:forHtmlAttribute(jobsSaveErrorLabel)}"
         data-save-unconfirmed="${carlos:forHtmlAttribute(jobsSaveUnconfirmedLabel)}"
         data-load-error="${carlos:forHtmlAttribute(jobsLoadErrorLabel)}"
         data-saved-values-unavailable="${carlos:forHtmlAttribute(jobsSavedValuesUnavailableLabel)}"
         data-schedule-activation-failed="${carlos:forHtmlAttribute(jobsScheduleActivationFailedLabel)}"
         data-schedule-not-editable="${carlos:forHtmlAttribute(msgScheduleNotEditable)}"
         data-schedule-job="${carlos:forHtmlAttribute(jobsScheduleJobLabel)}"
         data-save-job="${carlos:forHtmlAttribute(jobsSaveJobLabel)}"
         data-save="${carlos:forHtmlAttribute(jobsSaveLabel)}"
         data-cancel="${carlos:forHtmlAttribute(jobsCancelLabel)}"
         data-enabled-status="${carlos:forHtmlAttribute(jobsEnabledStatusLabel)}"
         data-disabled-status="${carlos:forHtmlAttribute(jobsDisabledStatusLabel)}"
         data-disable="${carlos:forHtmlAttribute(jobsDisableLabel)}"
         data-enable="${carlos:forHtmlAttribute(jobsEnableLabel)}"
         data-not-available="${carlos:forHtmlAttribute(jobsNotAvailableLabel)}"
         data-error-retrieving-jobs="${carlos:forHtmlAttribute(jobsErrorRetrievingLabel)}"
         data-msg-provide-name="${carlos:forHtmlAttribute(jobsMsgProvideNameLabel)}"
         data-msg-provide-type="${carlos:forHtmlAttribute(jobsMsgProvideTypeLabel)}"
         data-msg-provide-provider="${carlos:forHtmlAttribute(jobsMsgProvideProviderLabel)}">
    <h4><fmt:message key="admin.jobs.manageJobs"/></h4>
    <table id="jobTable" class="table table-bordered table-striped table-hover table-sm">
        <thead>
        <tr>
            <th></th>
            <th><fmt:message key="admin.jobs.name"/></th>
            <th><fmt:message key="admin.jobs.executionStatus"/></th>
            <th><fmt:message key="admin.jobs.jobStatus"/></th>
            <th><fmt:message key="admin.jobs.lastRun"/></th>
            <th><fmt:message key="admin.jobs.nextPlannedRun"/></th>
        </tr>
        </thead>
        <tbody>
        </tbody>
    </table>
    <input type="button" class="btn btn-primary" value="<fmt:message key="admin.jobs.addNew"/>" data-on-click="admin.addJob"/>
    </div>


    <div id="new-job" title="<fmt:message key="admin.jobs.editorTitle"/>"
         data-enabled="${carlos:forHtmlAttribute(jobsEnabledStatusLabel)}"
         data-disabled="${carlos:forHtmlAttribute(jobsDisabledStatusLabel)}">
        <p class="validateTips"></p>
        <p class="save-error text-danger" role="alert" aria-live="polite"></p>
        <button type="button" class="btn btn-secondary check-saved-job" hidden><fmt:message key="admin.jobs.checkSavedJob"/></button>
        <output class="saved-job-values d-block text-wrap"></output>

        <form id="jobForm">
            <input type="hidden" name="job.id" id="jobId" value="0"/>
            <fieldset>
                <div class="mb-3">
                    <label class="form-label" for="jobName"><fmt:message key="admin.jobs.name"/>:*</label>
                    <div>
                        <input type="text" name="job.name" id="jobName" value=""/>
                    </div>
                </div>
                <div class="mb-3">
                    <label class="form-label" for="jobType"><fmt:message key="admin.jobs.type"/>:*</label>
                    <div>
                        <select name="job.oscarJobTypeId" id="jobType">
                            <option value="">&nbsp;</option>
                        </select>
                    </div>
                </div>
                <div class="mb-3">
                    <label class="form-label" for="jobDescription"><fmt:message key="admin.jobs.description"/>:</label>
                    <div>
                        <textarea rows="5" name="job.description" id="jobDescription"></textarea>
                    </div>
                </div>
                <div class="mb-3">
                    <label class="form-label" for="jobEnabled"><fmt:message key="admin.jobs.enabled"/> <input type="checkbox" name="job.enabled"
                                                                                  id="jobEnabled"/></label>
                    <div>

                    </div>
                </div>

                <div class="mb-3">
                    <label class="form-label" for="jobProvider"><fmt:message key="admin.jobs.runAsProvider"/>:</label>
                    <div>
                        <select name="job.provider" id="jobProvider">
                            <option value="">&nbsp;</option>

                        </select>
                    </div>
                </div>

            </fieldset>
        </form>
    </div>


    <div id="scheduleDialog" title="<fmt:message key="admin.jobs.scheduleJob"/>"
         data-not-available="${carlos:forHtmlAttribute(jobsNotAvailableLabel)}">
        <p class="validateTips"></p>
        <p class="save-error text-danger" role="alert" aria-live="polite"></p>
        <button type="button" class="btn btn-secondary check-saved-job" hidden><fmt:message key="admin.jobs.checkSavedJob"/></button>
        <output class="saved-job-values d-block text-wrap"></output>

        <form id="crontab-form">
            <input type="hidden" name="scheduleJobId" id="scheduleJobId" value="0"/>

            <table>
                <tr>
                    <td>
                        <h4><fmt:message key="admin.jobs.minute"/></h4>

                        <fmt:message key="admin.jobs.everyMinute"/>
                        <input type="radio" name="minute_chooser" id="minute_chooser_every" value="0"
                               checked="checked"/><br/>
                        <fmt:message key="admin.jobs.choose"/>
                        <input type="radio" name="minute_chooser" id="minute_chooser_choose" value="1"/><br/>

                        <select name="minute" id="minute" multiple="multiple" disabled="disabled" style="width:120px">
                            <%-- Cron minutes are 0-59 inclusive. --%>
                            <c:forEach var="x" begin="0" end="59">
                            <option value="<carlos:encode value='${x}' context='htmlAttribute'/>"><carlos:encode value="${x}"/>
                            </option>
                            </c:forEach>
                        </select>
                    </td>
                    <td>
                        <h4><fmt:message key="admin.jobs.hour"/></h4>
                        <fmt:message key="admin.jobs.everyHour"/>
                        <input type="radio" name="hour_chooser" id="hour_chooser_every" value="0"
                               checked="checked"/><br/>

                        <fmt:message key="admin.jobs.choose"/>
                        <input type="radio" name="hour_chooser" id="hour_chooser_choose" value="1"/><br/>

                        <select name="hour" id="hour" multiple="multiple" disabled="disabled" style="width:120px">
                            <option value="0"><fmt:message key="admin.jobs.midnight"/></option>
                            <option value="1"><fmt:message key="admin.jobs.hour1am"/></option>
                            <option value="2"><fmt:message key="admin.jobs.hour2am"/></option>
                            <option value="3"><fmt:message key="admin.jobs.hour3am"/></option>
                            <option value="4"><fmt:message key="admin.jobs.hour4am"/></option>
                            <option value="5"><fmt:message key="admin.jobs.hour5am"/></option>
                            <option value="6"><fmt:message key="admin.jobs.hour6am"/></option>
                            <option value="7"><fmt:message key="admin.jobs.hour7am"/></option>
                            <option value="8"><fmt:message key="admin.jobs.hour8am"/></option>
                            <option value="9"><fmt:message key="admin.jobs.hour9am"/></option>
                            <option value="10"><fmt:message key="admin.jobs.hour10am"/></option>
                            <option value="11"><fmt:message key="admin.jobs.hour11am"/></option>
                            <option value="12"><fmt:message key="admin.jobs.noon"/></option>
                            <option value="13"><fmt:message key="admin.jobs.hour1pm"/></option>
                            <option value="14"><fmt:message key="admin.jobs.hour2pm"/></option>
                            <option value="15"><fmt:message key="admin.jobs.hour3pm"/></option>
                            <option value="16"><fmt:message key="admin.jobs.hour4pm"/></option>
                            <option value="17"><fmt:message key="admin.jobs.hour5pm"/></option>
                            <option value="18"><fmt:message key="admin.jobs.hour6pm"/></option>
                            <option value="19"><fmt:message key="admin.jobs.hour7pm"/></option>
                            <option value="20"><fmt:message key="admin.jobs.hour8pm"/></option>
                            <option value="21"><fmt:message key="admin.jobs.hour9pm"/></option>
                            <option value="22"><fmt:message key="admin.jobs.hour10pm"/></option>
                            <option value="23"><fmt:message key="admin.jobs.hour11pm"/></option>
                        </select>
                    </td>

                    <td>
                        <h4><fmt:message key="admin.jobs.day"/></h4>
                        <fmt:message key="admin.jobs.everyDay"/>
                        <input type="radio" name="day_chooser" id="day_chooser_every" value="0" checked="checked"/><br/>

                        <fmt:message key="admin.jobs.choose"/>
                        <input type="radio" name="day_chooser" id="day_chooser_choose" value="1"/><br/>

                        <select name="day" id="day" multiple="multiple" disabled="disabled" style="width:120px">
                            <%-- Cron days of the month are 1-31 inclusive. --%>
                            <c:forEach var="x" begin="1" end="31">
                            <option value="<carlos:encode value='${x}' context='htmlAttribute'/>"><carlos:encode value="${x}"/>
                            </option>
                            </c:forEach>
                        </select>
                    </td>
                    <td>
                        <h4><fmt:message key="admin.jobs.month"/></h4>
                        <fmt:message key="admin.jobs.everyMonth"/>
                        <input type="radio" name="month_chooser" id="month_chooser_every" value="0"
                               checked="checked"/><br/>

                        <fmt:message key="admin.jobs.choose"/>
                        <input type="radio" name="month_chooser" id="month_chooser_choose" value="1"/><br/>

                        <select name="month" id="month" multiple="multiple" disabled="disabled" style="width:120px">
                            <option value="1"><fmt:message key="admin.jobs.january"/></option>
                            <option value="2"><fmt:message key="admin.jobs.february"/></option>
                            <option value="3"><fmt:message key="admin.jobs.march"/></option>
                            <option value="4"><fmt:message key="admin.jobs.april"/></option>
                            <option value="5"><fmt:message key="admin.jobs.may"/></option>
                            <option value="6"><fmt:message key="admin.jobs.june"/></option>
                            <option value="7"><fmt:message key="admin.jobs.july"/></option>
                            <option value="8"><fmt:message key="admin.jobs.august"/></option>
                            <option value="9"><fmt:message key="admin.jobs.september"/></option>
                            <option value="10"><fmt:message key="admin.jobs.october"/></option>
                            <option value="11"><fmt:message key="admin.jobs.november"/></option>
                            <option value="12"><fmt:message key="admin.jobs.december"/></option>
                        </select>
                    </td>
                    <td>
                        <h4><fmt:message key="admin.jobs.weekday"/></h4>
                        <fmt:message key="admin.jobs.everyWeekday"/>
                        <input type="radio" name="weekday_chooser" id="weekday_chooser_every" value="0"
                               checked="checked"/><br/>

                        <fmt:message key="admin.jobs.choose"/>
                        <input type="radio" name="weekday_chooser" id="weekday_chooser_choose" value="1"/><br/>

                        <select name="weekday" id="weekday" multiple="multiple" disabled="disabled" style="width:120px">
                            <option value="0"><fmt:message key="admin.jobs.sunday"/></option>
                            <option value="1"><fmt:message key="admin.jobs.monday"/></option>
                            <option value="2"><fmt:message key="admin.jobs.tuesday"/></option>
                            <option value="3"><fmt:message key="admin.jobs.wednesday"/></option>
                            <option value="4"><fmt:message key="admin.jobs.thursday"/></option>
                            <option value="5"><fmt:message key="admin.jobs.friday"/></option>
                            <option value="6"><fmt:message key="admin.jobs.saturday"/></option>
                        </select>
                    </td>
                </tr>
            </table>
            <!--
            <br />
            Result Crontab Line:<br />
            <input type="text" name="cron" id="cron" size="100">
            -->
        </form>
    </div>


    </body>
</html>
