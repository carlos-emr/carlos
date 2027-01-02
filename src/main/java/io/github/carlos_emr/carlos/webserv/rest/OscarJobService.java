/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.webserv.rest;

import org.springframework.scheduling.support.CronExpression;
import io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.commn.exception.AccessDeniedException;
import io.github.carlos_emr.carlos.commn.jobs.OscarJobExecutingManager;
import io.github.carlos_emr.carlos.commn.jobs.OscarJobUtils;
import io.github.carlos_emr.carlos.commn.model.OscarJob;
import io.github.carlos_emr.carlos.commn.model.OscarJobType;
import io.github.carlos_emr.carlos.managers.OscarJobManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.rest.to.OscarJobResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.OscarJobTypeResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.OscarJobTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.OscarJobTypeTo1;
import io.github.carlos_emr.carlos.webserv.rest.util.RestNotFoundException;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.scheduling.support.SimpleTriggerContext;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Component("oscarJobService")
@RequestMapping(value = "/jobs", consumes = MediaType.APPLICATION_JSON_VALUE)
public class OscarJobService extends AbstractServiceImpl {

    Logger logger = MiscUtils.getLogger();

    @Autowired
    OscarJobManager oscarJobManager;

    @Autowired
    SecurityInfoManager securityInfoManager;

    /**
     * Enforces the Administration security object on every job-scheduler endpoint.
     *
     * <p>These endpoints are reachable directly under {@code /ws/rs/jobs/**} and are only
     * meant to be driven from the {@code _admin}-gated Administration job pages
     * ({@code admin/ViewJobs}, {@code admin/ViewJobTypes}). The view-layer
     * {@code <security:oscarSec objectName="_admin">} guard does not protect the REST
     * endpoint itself, so any authenticated provider could otherwise create, edit, enable,
     * disable, or schedule jobs — including supplying an arbitrary {@code OscarJobType}
     * className that the scheduler instantiates and runs. This check restores the intended
     * {@code _admin} trust boundary at the service layer (read for queries, write for
     * mutations), mirroring the REST authorization pattern used in {@code RxWebService} (#3010).
     *
     * @param action {@code "r"} for read endpoints, {@code "w"} for mutating endpoints
     * @throws AccessDeniedException if the logged-in provider lacks {@code _admin} at {@code action}
     */
    private void requireAdminPrivilege(String action) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_admin", action, null)) {
            throw new AccessDeniedException("_admin", action);
        }
    }


    @GetMapping(value = "/types/current", produces = MediaType.APPLICATION_JSON_VALUE)
    // FindSecBugs BEAN_PROPERTY_INJECTION: Spring BeanUtils.copyProperties copies fixed JavaBean
    // descriptors between known CARLOS types; no user-controlled property name reaches the sink.
    @SuppressFBWarnings(value = "BEAN_PROPERTY_INJECTION",
            justification = "Spring BeanUtils.copyProperties copies fixed JavaBean descriptors between " +
                    "known CARLOS types; no user-controlled property name reaches the sink")
    public OscarJobTypeResponse getCurrentlyAvailableJobTypes() {
        requireAdminPrivilege("r");
        List<OscarJobType> results = oscarJobManager.getCurrentlyAvaliableJobTypes();

        OscarJobTypeResponse response = new OscarJobTypeResponse();
        for (OscarJobType result : results) {
            OscarJobTypeTo1 to = new OscarJobTypeTo1();
            BeanUtils.copyProperties(result, to);
            response.getTypes().add(to);
        }
        return response;
    }

    @GetMapping(value = "/types/all", produces = MediaType.APPLICATION_JSON_VALUE)
    // FindSecBugs BEAN_PROPERTY_INJECTION: Spring BeanUtils.copyProperties copies fixed JavaBean
    // descriptors between known CARLOS types; no user-controlled property name reaches the sink.
    @SuppressFBWarnings(value = "BEAN_PROPERTY_INJECTION",
            justification = "Spring BeanUtils.copyProperties copies fixed JavaBean descriptors between " +
                    "known CARLOS types; no user-controlled property name reaches the sink")
    public OscarJobTypeResponse getAllJobTypes() {
        requireAdminPrivilege("r");
        List<OscarJobType> results = oscarJobManager.getAllJobTypes();

        OscarJobTypeResponse response = new OscarJobTypeResponse();
        for (OscarJobType result : results) {
            OscarJobTypeTo1 to = new OscarJobTypeTo1();
            BeanUtils.copyProperties(result, to);
            to.setCurrentlyValid(OscarJobUtils.isJobTypeCurrentlyValid(result));
            response.getTypes().add(to);
        }
        return response;
    }


    @GetMapping(value = "/all", produces = MediaType.APPLICATION_JSON_VALUE)
    public OscarJobResponse getAllJobs() {
        requireAdminPrivilege("r");
        List<OscarJob> results = oscarJobManager.getAllJobs(getLoggedInInfo());

        OscarJobResponse response = new OscarJobResponse();
        for (OscarJob result : results) {
            OscarJobTo1 to = jobSummary(result);

            if (result.isEnabled() && result.getOscarJobType() != null && result.getCronExpression() != null) {
                try {
                    CronTrigger trigger = new CronTrigger(result.getCronExpression());
                    to.setNextPlannedExecutionDate(trigger.nextExecutionTime(new SimpleTriggerContext()));
                } catch (IllegalArgumentException _) {
                    logger.warn("Invalid schedule for job {}", result.getId());
                }
            }
            response.getJobs().add(to);
        }
        return response;
    }

    @GetMapping(value = "/job/{jobId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public OscarJobResponse getJob(@PathVariable("jobId") Integer jobId) {
        requireAdminPrivilege("r");
        return jobResponse(requireStoredJob(jobId));
    }

    private OscarJobResponse jobResponse(OscarJob result) {
        OscarJobResponse response = new OscarJobResponse();
        response.getJobs().add(jobSummary(result));
        return response;
    }

    // FindSecBugs BEAN_PROPERTY_INJECTION: Spring BeanUtils.copyProperties copies fixed JavaBean
    // descriptors between known CARLOS types; no user-controlled property name reaches the sink.
    @SuppressFBWarnings(value = "BEAN_PROPERTY_INJECTION",
            justification = "Spring BeanUtils.copyProperties copies fixed JavaBean descriptors between " +
                    "known CARLOS types; no user-controlled property name reaches the sink")
    private OscarJobTo1 jobSummary(OscarJob result) {
        OscarJobTo1 to = new OscarJobTo1();
        BeanUtils.copyProperties(result, to, new String[]{"oscarJobType"});
        to.setOscarJobType(new OscarJobTypeTo1());
        OscarJobType type = result.getOscarJobType();
        if (type != null) {
            BeanUtils.copyProperties(type, to.getOscarJobType());
        }
        return to;
    }


    @PostMapping(value = "/saveJob",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public OscarJobResponse saveJob(@RequestBody(required = false) MultiValueMap<String, String> params) {
        requireAdminPrivilege("w");
        OscarJob job = new OscarJob();
        job.setId(Integer.parseInt(params.getFirst("job.id")));
        job.setDescription(params.getFirst("job.description"));
        job.setEnabled("on".equals(params.getFirst("job.enabled")) ? true : false);
        job.setName(params.getFirst("job.name"));
        job.setOscarJobTypeId(Integer.parseInt(params.getFirst("job.oscarJobTypeId")));
        job.setProviderNo(params.getFirst("job.provider"));
        job.setUpdated(new Date());

        if (job.getId() > 0) {
            synchronized (OscarJobExecutingManager.schedulingLock(job.getId())) {
                OscarJob savedJob = requireStoredJob(job.getId());
                savedJob.setName(job.getName());
                savedJob.setDescription(job.getDescription());
                savedJob.setEnabled(job.isEnabled());
                savedJob.setOscarJobTypeId(job.getOscarJobTypeId());
                savedJob.setOscarJobType(null);
                savedJob.setProviderNo(job.getProviderNo());
                oscarJobManager.updateJob(getLoggedInInfo(), savedJob);
                return applyStoredSchedule(savedJob.getId());
            }
        }

        job.setId(null);
        oscarJobManager.saveJob(getLoggedInInfo(), job);
        synchronized (OscarJobExecutingManager.schedulingLock(job.getId())) {
            return applyStoredSchedule(job.getId());
        }
    }

    private OscarJob requireStoredJob(Integer jobId) {
        OscarJob job = oscarJobManager.getJob(getLoggedInInfo(), jobId);
        if (job == null) {
            throw new RestNotFoundException();
        }
        return job;
    }

    /** Reads and applies the stored schedule while the caller holds the job's scheduling lock. */
    private OscarJobResponse applyStoredSchedule(Integer jobId) {
        // The form does not carry the cron or the persisted job type association.
        OscarJob persisted = requireStoredJob(jobId);
        OscarJobResponse.ScheduleActivation activation = null;
        try {
            if (!persisted.isEnabled()) {
                OscarJobUtils.cancelJob(persisted.getId(), false);
                activation = OscarJobResponse.ScheduleActivation.DISABLED;
            } else if (persisted.getOscarJobType() == null) {
                OscarJobUtils.cancelJob(persisted.getId(), false);
                activation = OscarJobResponse.ScheduleActivation.FAILED;
            } else if (persisted.getCronExpression() != null && !persisted.getCronExpression().isBlank()) {
                activation = OscarJobUtils.scheduleJob(persisted)
                        ? OscarJobResponse.ScheduleActivation.ACTIVE : OscarJobResponse.ScheduleActivation.FAILED;
            }
        } catch (Exception e) {
            logger.warn("Could not apply saved job {} to the scheduler ({})", persisted.getId(), e.getClass().getSimpleName());
            activation = OscarJobResponse.ScheduleActivation.FAILED;
        }
        requireAdminPrivilege("r");
        OscarJobResponse response = jobResponse(persisted);
        response.setScheduleActivation(activation);
        return response;
    }

    @PostMapping(value = "/cancelJob",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public OscarJobResponse cancelJob(@RequestParam(value = "jobId", required = false) Integer jobId) {
        requireAdminPrivilege("w");

        OscarJobUtils.cancelJob(jobId, true);
        return getJob(jobId);
    }

    public String getIdsAsStringList(List<String> list) {
        StringBuilder sb = new StringBuilder();

        for (int x = 0; x < list.size(); x++) {
            if (x > 0) sb.append(',');
            sb.append(list.get(x));
        }

        return (sb.toString());
    }


    @PostMapping(value = "/saveCrontabExpression",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public OscarJobResponse saveCrontabExpression(
            @RequestBody(required = false) MultiValueMap<String, String> params) {
        requireAdminPrivilege("w");

        Integer jobId = null;
        try {
            jobId = Integer.parseInt(params.getFirst("scheduleJobId"));
        } catch (NumberFormatException e) {
            //TODO: log error
            return null;
        }

        String minuteChooser = params.getFirst("minute_chooser");
        List<String> minutes = params.get("minute");

        String hourChooser = params.getFirst("hour_chooser");
        List<String> hours = params.get("hour");

        String dayChooser = params.getFirst("day_chooser");
        List<String> days = params.get("day");

        String monthChooser = params.getFirst("month_chooser");
        List<String> months = params.get("month");

        String weekdayChooser = params.getFirst("weekday_chooser");
        List<String> weekdays = params.get("weekday");

        String cronExpression = "* * * * * *";
        String[] parts = cronExpression.split(" ");

        parts[0] = "0";
        parts[1] = generateCronTabItem(minuteChooser, minutes);
        parts[2] = generateCronTabItem(hourChooser, hours);
        parts[3] = generateCronTabItem(dayChooser, days);
        parts[4] = generateCronTabItem(monthChooser, months);
        parts[5] = generateCronTabItem(weekdayChooser, weekdays);

        for (int x = 0; x < parts.length; x++) {
            if (parts[x] == null) {
                logger.warn("invalid cron item..aborting");
                return null;
            }
        }

        synchronized (OscarJobExecutingManager.schedulingLock(jobId)) {
            return updateStoredCron(jobId, parts);
        }
    }

    private OscarJobResponse updateStoredCron(Integer jobId, String[] parts) {
        OscarJob job = requireStoredJob(jobId);
        String expression = String.join(" ", parts);
        try {
            if (CronExpression.parse(expression).next(LocalDateTime.now(ZoneId.systemDefault())) == null) {
                throw new RestBadRequestException();
            }
        } catch (IllegalArgumentException _) {
            throw new RestBadRequestException();
        }
        job.setCronExpression(expression);
        oscarJobManager.updateJob(getLoggedInInfo(), job);
        return applyStoredSchedule(jobId);
    }

    /**
     * One cron field from the dialog's chooser radio and multi-select. Only an explicit
     * {@code "0"} (every) or {@code "1"} (chosen values) is accepted; a missing or unknown
     * chooser returns {@code null} so the caller rejects the request rather than widening
     * that field to {@code "*"} and overwriting the stored schedule.
     */
    private String generateCronTabItem(String chooser, List<String> values) {
        if ("0".equals(chooser)) {
            return "*";
        }
        if ("1".equals(chooser)) {
            // "Choose" with nothing selected posts no values at all (the multi-select is
            // omitted from the form), so params.get(...) is null rather than empty.
            if (values == null || values.isEmpty()) {
                return null;
            }
            return getIdsAsStringList(values);
        }
        return null;
    }

    @GetMapping(value = "/jobType/{jobTypeId}", produces = MediaType.APPLICATION_JSON_VALUE)
    // FindSecBugs BEAN_PROPERTY_INJECTION: Spring BeanUtils.copyProperties copies fixed JavaBean
    // descriptors between known CARLOS types; no user-controlled property name reaches the sink.
    @SuppressFBWarnings(value = "BEAN_PROPERTY_INJECTION",
            justification = "Spring BeanUtils.copyProperties copies fixed JavaBean descriptors between " +
                    "known CARLOS types; no user-controlled property name reaches the sink")
    public OscarJobTypeResponse getJobType(@PathVariable("jobTypeId") Integer jobTypeId) {
        requireAdminPrivilege("r");
        OscarJobType result = oscarJobManager.getJobType(getLoggedInInfo(), jobTypeId);

        OscarJobTypeResponse response = new OscarJobTypeResponse();

        OscarJobTypeTo1 to = new OscarJobTypeTo1();
        BeanUtils.copyProperties(result, to);
        response.getTypes().add(to);

        return response;
    }

    @PostMapping(value = "/saveJobType",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public OscarJobTypeResponse saveJobType(@RequestBody(required = false) MultiValueMap<String, String> params) {
        requireAdminPrivilege("w");
        OscarJobType job = new OscarJobType();
        job.setId(Integer.parseInt(params.getFirst("jobType.id")));
        job.setName(params.getFirst("jobType.name"));
        job.setDescription(params.getFirst("jobType.description"));
        job.setClassName(params.getFirst("jobType.className"));
        job.setEnabled("on".equals(params.getFirst("jobType.enabled")) ? true : false);
        job.setUpdated(new Date());

        OscarJobType result = null;

        if (job.getId() > 0) {
            //edit
            OscarJobType savedJob = oscarJobManager.getJobType(getLoggedInInfo(), job.getId());
            savedJob.setName(job.getName());
            savedJob.setDescription(job.getDescription());
            savedJob.setClassName(job.getClassName());
            savedJob.setEnabled(job.isEnabled());

            oscarJobManager.updateJobType(getLoggedInInfo(), savedJob);
            result = savedJob;
        } else {
            job.setId(null);
            oscarJobManager.saveJobType(getLoggedInInfo(), job);
            result = job;
        }

        return getJobType(result.getId());
    }

    @PostMapping(value = "/enableJob",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public OscarJobResponse enableJob(@RequestParam(value = "jobId", required = false) Integer jobId) {
        requireAdminPrivilege("w");
        synchronized (OscarJobExecutingManager.schedulingLock(jobId)) {
            return enableStoredJob(jobId);
        }
    }

    private OscarJobResponse enableStoredJob(Integer jobId) {
        OscarJob job = oscarJobManager.getJob(getLoggedInInfo(), jobId);
        if (job != null) {
            job.setEnabled(true);
        }
        oscarJobManager.updateJob(getLoggedInInfo(), job);
        try {
            OscarJobUtils.scheduleJob(job);
        } catch (Exception e) {
            logger.warn("error scheduling job " + e);
        }
        return getJob(jobId);
    }

    @PostMapping(value = "/disableJob",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public OscarJobResponse disableJob(@RequestParam(value = "jobId", required = false) Integer jobId) {
        requireAdminPrivilege("w");
        synchronized (OscarJobExecutingManager.schedulingLock(jobId)) {
            return disableStoredJob(jobId);
        }
    }

    private OscarJobResponse disableStoredJob(Integer jobId) {
        OscarJob job = oscarJobManager.getJob(getLoggedInInfo(), jobId);
        if (job != null) {
            job.setEnabled(false);
        }
        oscarJobManager.updateJob(getLoggedInInfo(), job);

        OscarJobUtils.cancelJob(job.getId(), false);


        return getJob(jobId);
    }
}
