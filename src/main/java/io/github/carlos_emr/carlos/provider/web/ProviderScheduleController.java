/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.provider.web;

import java.io.IOException;
import java.time.LocalDate;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.appointment.service.AppointmentStatusTransitionException;
import io.github.carlos_emr.carlos.appointment.service.AppointmentStatusTransitionService;
import io.github.carlos_emr.carlos.appointment.service.AppointmentStatusTransitionService.TransitionResult;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleViewRoute;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspacePreferenceResolver;
import io.github.carlos_emr.carlos.sec.SessionEndedDuringRequest;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.RequestNegotiation;
import io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * The legacy schedule: the sheets of a day and of a month, and the status of an appointment on the sheet of the day.
 *
 * <p>{@code /provider/providercontrol} is the page after sign-in. Bookmarks, REST answers and many pages name it with a
 * {@code displaymode} and a date.</p>
 */
@Controller
public class ProviderScheduleController {

    /** Request attribute: {@code true} when the account holds no active role at all. */
    static final String NO_ROLE_ATTRIBUTE = "noRoleAssigned";

    private static final Logger LOGGER = MiscUtils.getLogger();

    private final SecurityInfoManager rights;
    private final ScheduleWorkspacePreferenceResolver workspacePreferences;
    private final AppointmentStatusTransitionService statuses;
    private final ScheduleDayViewModelAssembler dayAssembler;
    private final ScheduleMonthViewModelAssembler monthAssembler;

    public ProviderScheduleController(SecurityInfoManager rights, ScheduleWorkspacePreferenceResolver workspacePreferences,
                                      AppointmentStatusTransitionService statuses,
                                      ScheduleDayViewModelAssembler dayAssembler,
                                      ScheduleMonthViewModelAssembler monthAssembler) {
        this.rights = rights;
        this.workspacePreferences = workspacePreferences;
        this.statuses = statuses;
        this.dayAssembler = dayAssembler;
        this.monthAssembler = monthAssembler;
    }

    /**
     * Shows a sheet, or leads to the schedule that this user opens: the Schedule Workspace, the page of an ER clerk, or
     * today for an address that names nothing.
     *
     * <p>Login lands here without the user asking for anything. A user without the right to the schedule therefore gets
     * a page that says whether the account has no role at all or a role without access to the schedule, and what to ask
     * an administrator for (issue #2689). It is still a refusal: the status is 403.</p>
     */
    @GetOrPostMapping(value = "/provider/providercontrol",
            params = {"displaymode!=addstatus", "displaymode!=updatepreference"})
    @RequiresSignIn("has a page of its own for a user without the right to the schedule")
    public String show(@RequestParam(name = "displaymode", defaultValue = "") String sheet, LoggedInInfo user,
                       HttpServletRequest request, HttpServletResponse response, Model model) {
        if (!rights.hasPrivilege(user, "_appointment", "r", null)) {
            return refuse(user, request, response, model);
        }
        HttpSession session = request.getSession();
        if (opensInWorkspace(sheet, user, request, session) && !staysOnLegacySchedule(request, session)) {
            return "redirect:" + ScheduleViewRoute.workspaceUrl("", request, landingViewAll());
        }
        if (session.getAttribute("userrole") == null || user.getLoggedInProviderNo() == null) {
            return signOut(request);
        }
        if (ScheduleViewRoute.erClerk(rights, user)) {
            return "redirect:/provider/ViewErClerk";
        }
        if (ScheduleViewRoute.isLanding(request)) {
            return "redirect:" + today();
        }
        return switch (sheet) {
            case "day" -> {
                model.addAttribute("page", dayAssembler.assemble(request, user, LocaleUtils.resolveBundleLocale(request)));
                yield "provider/appointmentprovideradminday";
            }
            case "month" -> {
                model.addAttribute("page", monthAssembler.assemble(request, user, LocaleUtils.resolveBundleLocale(request)));
                yield "provider/appointmentprovideradminmonth";
            }
            default -> throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        };
    }

    /**
     * Gives an appointment the next status, for a click on the sheet of the day. The script of the sheet gets the
     * address of the refreshed sheet as text, so that the browser's Back button does not repeat the change; a form is
     * sent there.
     */
    @PostMapping("/provider/AddStatus")
    @RequiresPrivilege(value = "_appointment", level = SecurityInfoManager.WRITE)
    public String changeStatus(@RequestParam("appointment_no") int appointment,
                               @RequestParam("provider_no") String provider, @ModelAttribute AppointmentStatusForm form,
                               LoggedInInfo user, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        if (!form.isReadable()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        TransitionResult stored;
        try {
            stored = statuses.transition(appointment, provider, form.currentstatus(), form.nextStatus(),
                    user.getLoggedInProviderNo(), user);
        } catch (RestForbiddenException denied) {
            throw new SecurityException("missing required sec object (_appointment)", denied);
        } catch (AppointmentStatusTransitionException refused) {
            throw new ResponseStatusException(switch (refused.getReason()) {
                case APPOINTMENT_NOT_FOUND -> HttpStatus.NOT_FOUND;
                case STALE_STATUS, STALE_VERSION -> HttpStatus.CONFLICT;
                default -> HttpStatus.BAD_REQUEST;
            }, null, refused);
        }
        String sheet = form.refreshedSheet(stored.providerNo()).toString();
        if (!RequestNegotiation.isAjax(request)) {
            return "redirect:" + sheet;
        }
        response.setContentType("text/plain;charset=UTF-8");
        response.getWriter().write(request.getContextPath() + sheet);
        return null;
    }

    /** The sheet of today, as the clinic opens it. */
    private static LocalAddress today() {
        LocalDate today = LocalDate.now();
        return LocalAddress.of(ScheduleViewRoute.LEGACY_PATH)
                .with("year", today.getYear()).with("month", today.getMonthValue()).with("day", today.getDayOfMonth())
                .with("view", "0").with("displaymode", "day").with("dboperation", "searchappointmentday")
                .with("viewall", landingViewAll());
    }

    /** Whether the clinic shows all providers at first ({@code 1}) or only those with a schedule ({@code 0}). */
    private static String landingViewAll() {
        return CarlosProperties.getInstance().getProperty("default_schedule_viewall", "").startsWith("false") ? "0" : "1";
    }

    /**
     * Whether this request opens in the Schedule Workspace for a user who chose it (Preferences &gt; Schedule, #7452).
     *
     * <p>Only a {@code GET} or {@code HEAD} that lands on the schedule or asks for a day or a month moves there. The
     * mobile view, the ER clerk and a user without the right to the day ({@code _day}) or month ({@code _month}) stay.
     * So does a month of one provider or group: the workspace draws the month of the user's own view or of every
     * provider, and would show another one than was asked for.</p>
     */
    private boolean opensInWorkspace(String sheet, LoggedInInfo user, HttpServletRequest request, HttpSession session) {
        String method = request.getMethod();
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            return false;
        }
        boolean month = "month".equals(sheet);
        if (!"day".equals(sheet) && !month && !ScheduleViewRoute.isLanding(request)) {
            return false;
        }
        if (month && picksProviderOrGroup(request) && !ScheduleViewRoute.legacyRequested(request)) {
            // Asked for with scheduleView=legacy, it is still the legacy schedule being chosen: the
            // checks go on, so that the choice is remembered.
            return false;
        }
        if (session.getAttribute("mobileOptimized") != null || user.getLoggedInProviderNo() == null) {
            return false;
        }
        return ScheduleViewRoute.mayOpenWorkspace(rights, user, month ? "_month" : "_day")
                && workspacePreferences.resolve(user.getLoggedInProviderNo()).openWorkspace();
    }

    /** Without a {@code providerview} the sheet of a month shows the group of {@code mygroup_no}, as its site selector sends it. */
    private static boolean picksProviderOrGroup(HttpServletRequest request) {
        String provider = request.getParameter("providerview");
        String group = request.getParameter("mygroup_no");
        return provider == null || provider.isEmpty() ? group != null && !group.isEmpty() : !"all".equals(provider);
    }

    /**
     * Whether a user of the workspace stays on the legacy pages for now.
     *
     * <p>{@code scheduleView=legacy}, the workspace's "Open legacy schedule" link, is remembered for the session: the
     * legacy pages' own links do not carry it, and the next one would otherwise lead back to the workspace. It lasts
     * until the workspace is opened again: from the legacy month page's top menu, with the browser's Back button, or by
     * asking for the schedule at its bare address, as signing in does. Every link of a legacy page names a date.</p>
     */
    private static boolean staysOnLegacySchedule(HttpServletRequest request, HttpSession session) {
        if (ScheduleViewRoute.legacyRequested(request)) {
            if ("GET".equals(request.getMethod())) {
                session.setAttribute(ScheduleViewRoute.LEGACY_CHOICE, Boolean.TRUE);
            }
            return true;
        }
        return session.getAttribute(ScheduleViewRoute.LEGACY_CHOICE) != null && !ScheduleViewRoute.isLanding(request);
    }

    private String refuse(LoggedInInfo user, HttpServletRequest request, HttpServletResponse response, Model model) {
        boolean noRole = rights.getRoles(user).isEmpty();
        // Same facts the generic refusal logs (action, path, provider, object), without the query
        // string; the role state tells an administrator which fix the user needs.
        LOGGER.warn("Authorization refused in action provider/providercontrol ({} {}) provider={}: "
                        + "missing required sec object (_appointment); {}",
                LogSafe.sanitize(request.getMethod()), LogSafe.sanitizeUri(request.getRequestURI()),
                LogSafe.sanitize(user.getLoggedInProviderNo()),
                noRole ? "no active role assigned" : "active roles lack schedule access");
        model.addAttribute(NO_ROLE_ATTRIBUTE, noRole);
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        return "provider/noScheduleAccess";
    }

    /** Answers a request whose session holds no user any more. */
    private static String signOut(HttpServletRequest request) {
        if (SessionEndedDuringRequest.sessionEnded(request)) {
            // A logout (another tab, a teardown) ended the session after LoginFilter let this request in:
            // an ordinary sign-out, not a fault. Straight to the sign-in page, not /logoutPage: its logout
            // POST would act on whatever session the browser holds by then and end a sign-in made since.
            LOGGER.info("Session ended before the schedule rendered; sending the user to log in again");
            return "redirect:/index";
        }
        LOGGER.error("The session has no role or no provider number; logging the user out");
        return "redirect:/logoutPage";
    }
}
