/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.io.IOException;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.appointment.service.AppointmentStatusTransitionException;
import io.github.carlos_emr.carlos.appointment.service.AppointmentStatusTransitionService;
import io.github.carlos_emr.carlos.appointment.service.AppointmentStatusTransitionService.TransitionResult;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.providers.gate.ProviderAddStatusValidator;
import io.github.carlos_emr.carlos.utility.DatabaseWriteConflict;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Advances an appointment's status from the Schedule Workspace ({@code POST
 * /schedule/workspace/status}, #7452): the click on a cell's status icon, as on the legacy day sheet.
 *
 * <p>The page sends what it drew: the appointment and its version, its provider column, the status it
 * showed and the next status it offered. {@link AppointmentStatusTransitionService} locks the row and
 * refuses the change unless all of those still hold, so a stale page never overwrites a newer status,
 * nor changes a visit that has been moved to another time since; it
 * archives the old row, checks the caller's write access to the patient, and publishes the change
 * after the commit.</p>
 *
 * <p>The change is held to what the workspace draws for the caller, as a move is
 * ({@link ScheduleMoveValidator}): the submitted column and the locked appointment's authoritative
 * provider must be ones the caller may open ({@link ScheduleResourceResolver#mayView}), and the
 * locked appointment's program and site ones the view draws ({@link ScheduleSiteScope#shows}). An
 * appointment outside that view is refused before its patient access, version or status is checked,
 * even when its number, provider and status are known and the caller may write its patient.</p>
 *
 * <p>POST only (405 otherwise), {@code _appointment w}. Answers 200 with the stored status, 400 for
 * malformed fields, 403 without access to the patient or outside the caller's schedule, 404 for a
 * missing appointment, 409 when the status or provider changed since the page drew it, and 422 when
 * the offered status is no longer the configured next one.</p>
 *
 * @since 2026-12-21
 */
@Component(ScheduleWorkspaceStatus2Action.SPRING_BEAN_NAME)
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ScheduleWorkspaceStatus2Action extends ActionSupport {

    public static final String SPRING_BEAN_NAME = "scheduleWorkspaceStatus2Action";

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final Pattern APPOINTMENT_NO = Pattern.compile("[1-9]\\d{0,9}");
    private static final Pattern PROVIDER_NO = Pattern.compile("[A-Za-z0-9._-]{1,32}");

    private final transient SecurityInfoManager securityInfoManager;
    private final transient AppointmentStatusTransitionService transitions;
    private final transient ScheduleWorkspaceSettingsLoader settingsLoader;
    private final transient ScheduleResourceResolver resourceResolver;
    private final transient ScheduleViewContextLoader viewContextLoader;

    /**
     * Creates the action; Struts asks Spring for a new one per request.
     *
     * @param securityInfoManager checks the caller's {@code _appointment} write privilege, and for an ER clerk
     * @param transitions         locks the appointment, checks the page's view of it and stores the
     *                            next status
     * @param settingsLoader      the caller's schedule settings
     * @param resourceResolver    the providers and sites the caller's workspace draws
     * @param viewContextLoader   the session's site and schedule view, read as one snapshot
     */
    @Autowired
    public ScheduleWorkspaceStatus2Action(SecurityInfoManager securityInfoManager,
                                         AppointmentStatusTransitionService transitions,
                                         ScheduleWorkspaceSettingsLoader settingsLoader,
                                         ScheduleResourceResolver resourceResolver,
                                         ScheduleViewContextLoader viewContextLoader) {
        this.securityInfoManager = securityInfoManager;
        this.transitions = transitions;
        this.settingsLoader = settingsLoader;
        this.resourceResolver = resourceResolver;
        this.viewContextLoader = viewContextLoader;
    }

    /**
     * Validates the posted change and stores it, writing the JSON answer or error status itself.
     *
     * @return {@link #NONE}: the response has been written
     * @throws SecurityException without a session or the {@code _appointment} write privilege, and for an ER clerk
     * @throws IOException       if writing the response fails
     */
    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        // A write: refuse every other method before any other work, GET and HEAD included.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null) {
            throw new SecurityException("missing session");
        }
        ScheduleViewRoute.refuseErClerk(securityInfoManager, loggedInInfo);
        if (!securityInfoManager.hasPrivilegeOrThrow(loggedInInfo, "_appointment", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_appointment)");
        }

        String appointmentNo = request.getParameter("appointmentNo");
        String providerNo = request.getParameter("providerNo");
        String version = request.getParameter("editVersion");
        String currentStatus = ProviderAddStatusValidator.buildValidatedAppointmentStatus("",
                request.getParameter("currentStatus"));
        String nextStatus = ProviderAddStatusValidator.buildValidatedAppointmentStatus("",
                request.getParameter("nextStatus"));
        // Ten digits fit the pattern but not always an int: past Integer.MAX_VALUE is malformed
        // (400), never a NumberFormatException from the parse below.
        if (appointmentNo == null || !APPOINTMENT_NO.matcher(appointmentNo).matches()
                || Long.parseLong(appointmentNo) > Integer.MAX_VALUE
                || providerNo == null || !PROVIDER_NO.matcher(providerNo).matches()
                || version == null || !ScheduleMoveValidator.VERSION.matcher(version).matches()
                || currentStatus == null || nextStatus == null) {
            ScheduleJson.error(response, HttpServletResponse.SC_BAD_REQUEST, "badRequest");
            return NONE;
        }

        // The scope a move is held to: the column must be one the caller may open, and the locked
        // row's program, site and authoritative provider ones the view draws (asked under the lock,
        // so a row belonging to or moved into a restricted column is refused before version or status
        // checks).
        ScheduleRangeComposer.ViewContext view = viewContextLoader.load(request, loggedInInfo.getLoggedInProviderNo());
        ScheduleWorkspaceSettings settings = settingsLoader.load(loggedInInfo.getLoggedInProviderNo())
                .withMyGroupNo(view.group());
        ScheduleSiteScope sites = resourceResolver.siteScope(loggedInInfo, view.rememberedSite(), settings.multisites());
        if (!resourceResolver.mayView(loggedInInfo, settings, sites, view.mobile(), providerNo)) {
            ScheduleJson.error(response, HttpServletResponse.SC_FORBIDDEN, "forbidden");
            return NONE;
        }

        TransitionResult result;
        try {
            result = store(() -> transitions.transition(Integer.parseInt(appointmentNo), providerNo, currentStatus,
                    nextStatus, loggedInInfo.getLoggedInProviderNo(), loggedInInfo, version,
                    appointment -> inScope(loggedInInfo, settings, sites, view.mobile(), providerNo, appointment)));
        } catch (SecurityException | io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException denied) {
            ScheduleJson.error(response, HttpServletResponse.SC_FORBIDDEN, "forbidden");
            return NONE;
        } catch (AppointmentStatusTransitionException refused) {
            switch (refused.getReason()) {
                case APPOINTMENT_NOT_FOUND -> ScheduleJson.error(response, HttpServletResponse.SC_NOT_FOUND, "notFound");
                case STALE_VERSION, STALE_STATUS, PROVIDER_MISMATCH -> ScheduleJson.error(response, HttpServletResponse.SC_CONFLICT, "stale");
                default -> ScheduleJson.error(response, 422, "invalidTransition");
            }
            return NONE;
        }
        ScheduleJson.write(response, HttpServletResponse.SC_OK, new StatusDto(result.providerNo(),
                result.appointmentStatus()));
        return NONE;
    }

    /**
     * Stores the change, once more when the database ended the first transaction to resolve a conflict
     * with another one, as for a move ({@link ScheduleWorkspaceMove2Action}): a colleague's save of the
     * same appointment between this transaction's first read and its lock. That transaction stored
     * nothing, and the second one checks the stored status again, so an appointment that has another
     * status by now is refused as stale, not overwritten.
     */
    private static TransitionResult store(Supplier<TransitionResult> transition) {
        try {
            return transition.get();
        } catch (RuntimeException failure) {
            if (!DatabaseWriteConflict.isConflict(failure)) {
                throw failure;
            }
            LOGGER.info("Schedule status change ended by a database conflict; storing it again");
            return transition.get();
        }
    }

    private boolean inScope(LoggedInInfo loggedInInfo, ScheduleWorkspaceSettings settings, ScheduleSiteScope sites,
                            boolean mobile, String submittedProviderNo, Appointment appointment) {
        if (!ScheduleRangeComposer.drawsProgram(appointment) || !sites.shows(appointment.getLocation())) {
            return false;
        }
        String actualProviderNo = appointment.getProviderNo();
        return actualProviderNo != null && (submittedProviderNo.equals(actualProviderNo)
                || resourceResolver.mayView(loggedInInfo, settings, sites, mobile, actualProviderNo));
    }

    /**
     * The stored status.
     *
     * @param providerNo the appointment's provider
     * @param status     its status now
     */
    record StatusDto(String providerNo, String status) {
    }
}
