/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.io.IOException;

import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.DatabaseWriteConflict;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Stores a drag or resize from the Schedule Workspace ({@code POST /schedule/workspace/move}, #7452):
 * a new date, start, end and provider column for one appointment.
 *
 * <p>{@link ScheduleMoveValidator} checks the request first. {@link ScheduleMovePersister} then takes
 * the provider lock every booking path takes, checks the overlap again, and stores the change through
 * {@link io.github.carlos_emr.carlos.managers.ScheduleManager#updateAppointment}, the locked,
 * versioned, archived and audited edit the Edit Appointment form uses: a version that no longer
 * matches is refused (409), the old row is archived, and the caller's write access to the patient is
 * checked under the lock.</p>
 *
 * <p>POST only (405 otherwise), {@code _appointment w}. Answers 200 with the new version, or the
 * validator's refusal; 428 with the confirmation list when an overlap appeared since the page asked;
 * 403 without access to the patient or the target column; 404 for a missing appointment; 409 for a
 * stale version.</p>
 *
 * @since 2026-12-21
 */
@Component(ScheduleWorkspaceMove2Action.SPRING_BEAN_NAME)
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ScheduleWorkspaceMove2Action extends ActionSupport {

    public static final String SPRING_BEAN_NAME = "scheduleWorkspaceMove2Action";

    private static final Logger LOGGER = MiscUtils.getLogger();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient ScheduleMoveValidator moveValidator;
    private final transient ScheduleMovePersister movePersister;
    private final transient ScheduleViewContextLoader viewContextLoader;

    /**
     * @param securityInfoManager the {@code _appointment} write check
     * @param moveValidator       the request and template checks
     * @param movePersister       the locked overlap check and versioned edit
     * @param viewContextLoader   the session's site and schedule view, read as one snapshot
     */
    @Autowired
    public ScheduleWorkspaceMove2Action(SecurityInfoManager securityInfoManager, ScheduleMoveValidator moveValidator,
                                       ScheduleMovePersister movePersister, ScheduleViewContextLoader viewContextLoader) {
        this.securityInfoManager = securityInfoManager;
        this.moveValidator = moveValidator;
        this.movePersister = movePersister;
        this.viewContextLoader = viewContextLoader;
    }

    /**
     * Checks and stores one move, writing the JSON answer itself.
     *
     * @return {@link #NONE}: the response is complete
     * @throws IOException when the response cannot be written
     * @throws SecurityException without a session or {@code _appointment} write, and for an ER clerk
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

        ScheduleMoveValidator.Result result = moveValidator.validate(request, loggedInInfo,
                viewContextLoader.load(request, loggedInInfo.getLoggedInProviderNo()));
        if (!result.accepted()) {
            ScheduleJson.write(response, result.status(), new ScheduleJson.ErrorDto(result.error(), result.confirm()));
            return NONE;
        }
        ScheduleMovePersister.Outcome outcome;
        try {
            outcome = store(loggedInInfo, result.move());
        } catch (SecurityException | io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException denied) {
            ScheduleJson.error(response, HttpServletResponse.SC_FORBIDDEN, "forbidden");
            return NONE;
        } catch (AppointmentUpdateException refused) {
            switch (refused.getReason()) {
                case NOT_FOUND -> ScheduleJson.error(response, HttpServletResponse.SC_NOT_FOUND, "notFound");
                case STALE_VERSION -> ScheduleJson.error(response, HttpServletResponse.SC_CONFLICT, "stale");
                default -> ScheduleJson.error(response, HttpServletResponse.SC_BAD_REQUEST, "badRequest");
            }
            return NONE;
        }
        if (outcome.forbidden()) {
            ScheduleJson.error(response, HttpServletResponse.SC_FORBIDDEN, "forbidden");
            return NONE;
        }
        if (outcome.rule() != null) {
            ScheduleJson.error(response, 422, outcome.rule());
            return NONE;
        }
        if (outcome.moved() == null) {
            ScheduleJson.write(response, ScheduleMoveValidator.PRECONDITION_REQUIRED,
                    new ScheduleJson.ErrorDto("confirm", outcome.confirm()));
            return NONE;
        }
        Appointment moved = outcome.moved();
        ScheduleJson.write(response, HttpServletResponse.SC_OK, new MovedDto(moved.getId(), moved.getEditVersion()));
        return NONE;
    }

    /**
     * Stores the move, once more when the database ended the first transaction to resolve a conflict
     * with another one (a deadlock, a lock wait that timed out, a row committed since its snapshot).
     * That transaction stored nothing, and the second one checks everything again under its own locks:
     * the appointment's version, the slots' rules and the overlap. A second conflict in a row is left
     * to the caller.
     */
    private ScheduleMovePersister.Outcome store(LoggedInInfo loggedInInfo, ScheduleMoveValidator.Move move) {
        try {
            return movePersister.store(loggedInInfo, move);
        } catch (RuntimeException failure) {
            if (!DatabaseWriteConflict.isConflict(failure)) {
                throw failure;
            }
            LOGGER.info("Schedule move ended by a database conflict; storing it again");
            return movePersister.store(loggedInInfo, move);
        }
    }

    /**
     * The stored move.
     *
     * @param appointmentNo the appointment
     * @param editVersion   its version now, for the next change
     */
    record MovedDto(Integer appointmentNo, String editVersion) {
    }
}
