/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.appt.web;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.AppointmentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.AppointmentType;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.LabelValueBean;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Backs the Appointment Types list and editor reached from
 * <em>Administration &gt; Appointment Types</em>. Requires {@code _admin.schedule} or {@code _admin} write rights.
 *
 * <p>A single {@code oper} request parameter selects the operation, and the same value drives
 * both the HTTP method guard and the dispatch below it, so a duplicated or case-shifted
 * {@code oper} cannot reach a mutation through the guard:
 * <ul>
 *   <li>absent — renders the list with an empty Add form ({@code success})</li>
 *   <li>{@code edit} — loads one record into the form; read-only, so GET is permitted</li>
 *   <li>{@code save} — creates or updates, then {@code redirect}; POST-only</li>
 *   <li>{@code del} — deletes, then {@code redirect}; POST-only</li>
 *   <li>anything else — rejected rather than silently ignored</li>
 * </ul>
 *
 * <p>{@code save} and {@code del} answer 405 with {@code Allow: POST} before any DAO call, and
 * both validate before mutating: invalid input returns {@code failure}, which re-renders the
 * form with the submitted values intact instead of surfacing a bare {@code CARLOS Error: 0}.
 * A successful mutation redirects and carries its notice on a single-shot session flash, so a
 * refresh cannot repeat it; only the two read renders consume that flash.
 * Field limits mirror the {@code appointmentType} columns, and under multisite a non-blank
 * location must name an active site — except the value already stored on the record being
 * edited, which is accepted so a renamed or deactivated site still round-trips.
 *
 * <p>The DAO and multisite lookups are exposed as {@code protected} seams so unit tests can
 * substitute them without a Spring context; they are not an extension point for callers.
 *
 * @since 2024-11-20
 */
@PageController
public class AppointmentTypeController extends PageSupport {
    private static final String EDIT = "edit";
    private static final String SAVE = "save";
    private static final String DELETE = "del";
    private static final int NAME_MAX_LENGTH = 50;
    private static final int TEXT_MAX_LENGTH = 80;
    private static final int LOCATION_MAX_LENGTH = 255;
    private static final int RESOURCES_MAX_LENGTH = 10;
    /**
     * An appointment is stored as one {@code appointment_date} plus {@code start_time} and
     * {@code end_time}, so it cannot run past the end of its day. A type longer than one day
     * could never be booked, which makes 24h the ceiling rather than an arbitrary limit.
     */
    private static final int DURATION_MAX_MINUTES = 1440;
    private static final String DURATION_ERROR = "appointment.type.duration.error";
    private static final String FLASH_MESSAGE_KEY =
            AppointmentTypeController.class.getName() + ".flashMessage";

    private final transient SecurityInfoManager securityInfoManager;
    private final AppointmentTypeDao appointmentTypeDao;
    private final SiteDao siteDao;

    public AppointmentTypeController(SecurityInfoManager securityInfoManager, AppointmentTypeDao appointmentTypeDao,
            SiteDao siteDao) {
        this.securityInfoManager = securityInfoManager;
        this.appointmentTypeDao = appointmentTypeDao;
        this.siteDao = siteDao;
    }

    private List<Site> activeSites;

    @RequestMapping(path = "/appointment/appointmentTypeAction", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/appointment/appointmentTypeList.jsp")
    @Outcome(name = "failure", view = "/WEB-INF/jsp/appointment/appointmentTypeList.jsp")
    @Outcome(name = "redirect", redirect = "/appointment/appointmentTypeAction")
    public String execute(HttpServletRequest request, HttpServletResponse response, Model model, PageMessages messages)
            throws IOException, ServletException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin.schedule", "w", null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)) {
            throw new SecurityException("missing required sec object (_admin.schedule or _admin)");
        }

        String sOper = request.getParameter("oper");
        if (isMutation(sOper) && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        // Only the two read renders may consume the flash, and this must be an allow-list rather
        // than "not a mutation": an unrecognised oper is not a mutation either, and would swallow
        // a pending notice on its way to being rejected, losing it for the list render that
        // follows. A mutation must not consume one either — a stale page posting a save, or a
        // delete sent by XHR that never follows the redirect, would surface the previous
        // operation's notice on this one's result.
        if (sOper == null || EDIT.equals(sOper)) {
            restoreFlashMessage(request, messages);
        }

        int typeNo = -1;
        if (EDIT.equals(sOper) || SAVE.equals(sOper) || DELETE.equals(sOper)) {
            typeNo = resolveTypeNumber(request, messages);
        }
        if ((EDIT.equals(sOper) || DELETE.equals(sOper)) && typeNo <= 0 && messages.errors().isEmpty()) {
            messages.addError("appointment.type.number.error");
        }
        if (!messages.errors().isEmpty()) {
            return failure(request, model);
        }

        if (sOper != null) {
            AppointmentTypeDao appDao = appointmentTypeDao;

            if (EDIT.equals(sOper)) {
                AppointmentType dbBean = appDao.find(typeNo);
                if (dbBean != null) {
                    this.setId(dbBean.getId());
                    this.setName(dbBean.getName());
                    this.setDuration(Integer.toString(dbBean.getDuration()));
                    this.setLocation(normalize(dbBean.getLocation()));
                    this.setNotes(dbBean.getNotes());
                    this.setReason(dbBean.getReason());
                    this.setResources(dbBean.getResources());
                } else {
                    messages.addError("appointment.type.notfound.error");
                    return failure(request, model);
                }
            } else if (SAVE.equals(sOper)) {
                AppointmentType existing = typeNo > 0 ? appDao.find(typeNo) : null;
                if (typeNo > 0 && existing == null) {
                    messages.addError("appointment.type.notfound.error");
                    return failure(request, model);
                }

                // The record is loaded before validation so the multisite location check can
                // grandfather the value already stored on it: sites get renamed and deactivated,
                // and an edit to an unrelated field must not be blocked by a location the user
                // never touched.
                Integer parsedDuration = validateSave(messages, existing == null ? null : existing.getLocation());
                if (parsedDuration != null) {
                    // Canonical form for any re-render: padding this accepted ("  0030 ") comes
                    // back as "30", so the field shows what would be saved and the input's
                    // pattern needs to admit only canonical values. Must happen before the error
                    // check below, since a failure on another field is what re-renders the form.
                    duration = Integer.toString(parsedDuration);
                }
                // A null duration always arrives with an action error today, but populateBean takes
                // an int and would unbox it. Pair the two conditions rather than leaning on that
                // coupling, so adding an error-free early return to validateSave cannot turn this
                // into a null dereference.
                if (!messages.errors().isEmpty() || parsedDuration == null) {
                    return failure(request, model);
                }

                if (existing == null) {
                    AppointmentType bean = new AppointmentType();
                    populateBean(bean, parsedDuration);
                    appDao.persist(bean);
                } else {
                    populateBean(existing, parsedDuration);
                    appDao.merge(existing);
                }
                // Redirect rather than render: a refresh on the save response would otherwise
                // re-post and create a duplicate type. The notice is carried across on the flash.
                setFlashMessage(request, "appointment.type.saved.message");
                return "redirect";
            } else if (DELETE.equals(sOper)) {
                // Scoped to the DAO call alone: a wider try would let a failure inside failure()
                // itself be caught, logged as a delete fault, and then re-thrown uncaught by the
                // handler's own second failure() call.
                boolean removed;
                try {
                    removed = appDao.remove(typeNo);
                } catch (Exception e) {
                    MiscUtils.getLogger().error("Could not delete appointment type {}", typeNo, e);
                    messages.addError("appointment.type.delete.error");
                    return failure(request, model);
                }

                // remove(id) returns false for an already-deleted record instead of throwing, so a
                // stale list page or a double submit would otherwise report success for a delete
                // that never happened.
                if (!removed) {
                    messages.addError("appointment.type.notfound.error");
                    return failure(request, model);
                }
                setFlashMessage(request, "appointment.type.deleted.message");
                return "redirect";
            } else {
                messages.addError("appointment.type.oper.error");
                return failure(request, model);
            }
        }

        populateLocations(request);
        showForm(model);

        return SUCCESS;
    }

    private void setFlashMessage(HttpServletRequest request, String messageKey) {
        request.getSession().setAttribute(FLASH_MESSAGE_KEY, messageKey);
    }

    private void restoreFlashMessage(HttpServletRequest request, PageMessages messages) {
        Object pending = request.getSession().getAttribute(FLASH_MESSAGE_KEY);
        if (pending instanceof String messageKey) {
            request.getSession().removeAttribute(FLASH_MESSAGE_KEY);
            messages.addNote(messageKey);
        }
    }

    private String failure(HttpServletRequest request, Model model) {
        populateLocations(request);
        showForm(model);
        return "failure";
    }

    /** What the form shows: the record that was loaded, or the values as they were sent. */
    private void showForm(Model model) {
        model.addAttribute("id", id);
        model.addAttribute("name", name);
        model.addAttribute("duration", duration);
        model.addAttribute("location", location);
        model.addAttribute("notes", notes);
        model.addAttribute("reason", reason);
        model.addAttribute("resources", resources);
    }

    private void populateLocations(HttpServletRequest request) {
        if (isMultisitesEnabled()) {
            List<LabelValueBean> locations = new ArrayList<LabelValueBean>();
            for (Site site : getActiveSites()) {
                // Normalised here and on the record below, so the view can match a stored location
                // against these options with a plain comparison and validateMultisiteLocation
                // agrees with what the page showed. Legacy padding on either side would otherwise
                // make an active site look retired and render a duplicate-looking option.
                locations.add(new LabelValueBean(normalize(site.getName()), Integer.toString(site.getSiteId())));
            }
            request.setAttribute("locationsList", locations);
        }
    }

    private boolean isMutation(String operation) {
        return SAVE.equals(operation) || DELETE.equals(operation);
    }

    private int resolveTypeNumber(HttpServletRequest request, PageMessages messages) {
        String rawNumber = request.getParameter("id");
        if (rawNumber == null || rawNumber.isBlank()) {
            rawNumber = request.getParameter("no");
        }
        if (rawNumber == null || rawNumber.isBlank()) {
            return -1;
        }

        try {
            int parsed = Integer.parseInt(rawNumber);
            if (parsed <= 0) {
                throw new NumberFormatException();
            }
            return parsed;
        } catch (NumberFormatException e) {
            messages.addError("appointment.type.number.error");
            return -1;
        }
    }

    /**
     * Validates the submitted form without altering it; the caller normalises what it returns.
     *
     * @param storedLocation location currently persisted on the record being updated, or
     *                       {@code null} when creating; accepted as-is by the multisite check
     *                       so a retired site name still round-trips through an edit
     * @return the parsed duration, or {@code null} if any duration rule was violated — callers
     *         must consult {@link #hasActionErrors()} rather than this value alone, since a
     *         failure on another field still yields a parsed duration
     */
    private Integer validateSave(PageMessages messages, String storedLocation) {
        if (name == null || name.trim().isEmpty() || name.trim().length() > NAME_MAX_LENGTH) {
            messages.addError("appointment.type.name.error");
        }
        validateLength(messages, normalize(reason), TEXT_MAX_LENGTH, "appointment.type.reason.length.error");
        validateLength(messages, normalize(notes), TEXT_MAX_LENGTH, "appointment.type.notes.length.error");
        validateLength(messages, normalize(location), LOCATION_MAX_LENGTH, "appointment.type.location.length.error");
        validateLength(messages, normalize(resources), RESOURCES_MAX_LENGTH, "appointment.type.resources.length.error");
        validateMultisiteLocation(messages, storedLocation);

        String normalizedDuration = normalize(duration);
        if (normalizedDuration == null || normalizedDuration.isEmpty()
                || !normalizedDuration.matches("\\d+")) {
            messages.addError(DURATION_ERROR);
            return null;
        }
        try {
            int parsed = Integer.parseInt(normalizedDuration);
            if (parsed <= 0 || parsed > DURATION_MAX_MINUTES) {
                messages.addError(DURATION_ERROR);
                return null;
            }
            return parsed;
        } catch (NumberFormatException e) {
            messages.addError(DURATION_ERROR);
            return null;
        }
    }

    private void validateLength(PageMessages messages, String value, int maximum, String messageKey) {
        if (value != null && value.length() > maximum) {
            messages.addError(messageKey);
        }
    }

    private void validateMultisiteLocation(PageMessages messages, String storedLocation) {
        if (!isMultisitesEnabled()) {
            return;
        }

        // Location stays optional under multisite: the list page submits an empty value for the
        // "Select Location" placeholder, and requiring a site would make the form unsubmittable
        // for clinics that do not tag appointment types by site.
        String normalizedLocation = normalize(location);
        if (normalizedLocation == null || normalizedLocation.isEmpty()) {
            return;
        }

        List<Site> sites = getActiveSites();
        if (sites.isEmpty()) {
            return;
        }

        if (normalizedLocation.equals(normalize(storedLocation))) {
            return;
        }

        for (Site site : sites) {
            String siteName = normalize(site.getName());
            if (siteName != null && siteName.equals(normalizedLocation)) {
                return;
            }
        }
        messages.addError("appointment.type.location.error");
    }

    private List<Site> getActiveSites() {
        if (activeSites == null) {
            activeSites = siteDao.getAllActiveSites();
        }
        return activeSites;
    }

    private void populateBean(AppointmentType bean, int parsedDuration) {
        bean.setName(normalize(name));
        bean.setDuration(parsedDuration);
        bean.setLocation(normalize(location));
        bean.setNotes(normalize(notes));
        bean.setReason(normalize(reason));
        bean.setResources(normalize(resources));
    }

    private String normalize(String value) {
        return value == null ? null : value.trim();
    }

    protected boolean isMultisitesEnabled() {
        return IsPropertiesOn.isMultisitesEnable();
    }

    @FormField
    private Integer id;
    @FormField
    private String name;
    @FormField
    private String notes;
    @FormField
    private String reason;
    @FormField
    private String location;
    @FormField
    private String resources;
    @FormField
    private String duration;

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public String getResources() {
        return resources;
    }

    public void setResources(String resources) {
        this.resources = resources;
    }

    public String getDuration() {
        return duration;
    }

    public void setDuration(String duration) {
        this.duration = duration;
    }

}
