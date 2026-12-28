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

package io.github.carlos_emr.carlos.encounter.data;

import java.util.List;

import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.util.LabelValueBean;
import org.apache.commons.lang3.math.NumberUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.web.context.support.WebApplicationContextUtils;
/**
 *
 * @author rjonasz
 */
public class EctProgram {
    private static final String PROGRAM_CHOICE = "case_program_id";
    private final HttpSession se;
    /** Creates a new instance of EctProgram */
    public EctProgram(HttpSession se) {
        this.se = se;
    }

    /**
     * Validate before persisting the form. Apply the captured, validated selection only after all writes succeed.
     *
     * @param providerNo authenticated provider number
     * @param submitted all case_program_id values, or null if omitted
     * @return a session update, or a no-op if the field was omitted
     * @throws SecurityException if the field is present and the provider or selection is missing or invalid
     */
    public Runnable preparePreference(String providerNo, String[] submitted) {
        if (submitted == null) return () -> { };
        if (submitted.length != 1) throw new SecurityException("Unavailable program");
        String validated = submitted[0];
        requireAvailableProgram(providerNo, validated);
        return () -> se.setAttribute(PROGRAM_CHOICE, validated);
    }

    /**
     * Recheck the session preference against current program membership.
     *
     * @param providerNo authenticated provider number
     * @return the active selection, otherwise the active default, lowest active ID, or "0" in clinic mode
     *         or when the provider has no programs
     * @throws SecurityException if the provider number is missing or blank
     */
    public String prescriptionProgram(String providerNo) {
        if (providerNo == null || providerNo.isBlank()) throw new SecurityException("Missing provider");
        Object choice = se.getAttribute(PROGRAM_CHOICE);
        if (choice instanceof String id && available(providerNo, id)) return id;
        return getProgram(providerNo);
    }

    /**
     * Check an explicit chart selection against current membership without changing the session preference.
     *
     * @param providerNo authenticated provider number
     * @param id program selected when the chart was opened
     * @throws SecurityException if the provider cannot currently use this program
     */
    public void requireAvailableProgram(String providerNo, String id) {
        if (providerNo == null || providerNo.isBlank() || !available(providerNo, id)) {
            throw new SecurityException("Unavailable program");
        }
    }

    private boolean available(String providerNo, String id) {
        if (id == null || !id.matches("0|[1-9][0-9]{0,9}")) return false;
        if (!CarlosProperties.getInstance().isProgramsEnabled()) return "0".equals(id);
        var active = getEctProgramManager().getProgramBeans(providerNo, null);
        return "0".equals(id) ? active.isEmpty() : active.stream().anyMatch(program -> id.equals(program.getValue()));
    }

    public String getProgram(String providerNo) {
        // In clinic mode there may be no session or program manager.
        return CarlosProperties.getInstance().isProgramsEnabled() ? providerProgram(getEctProgramManager(), providerNo) : "0";
    }

    /**
     * Clinic mode always files under program 0. With Programs enabled, use the provider's default program when it
     * is one of their programs, otherwise their lowest program ID, or {@code "0"} when they have none.
     * Needs no session, so callers without one (such as the REST eForm instance API) file notes the
     * same way the encounter does.
     *
     * @param manager the program manager
     * @param providerNo the provider
     * @return the program number, as a string
     */
    public static String programFor(EctProgramManager manager, String providerNo) {
        return CarlosProperties.getInstance().isProgramsEnabled() ? providerProgram(manager, providerNo) : "0";
    }

    private static String providerProgram(EctProgramManager manager, String providerNo) {
        List<LabelValueBean> programBeans = manager.getProgramBeans(providerNo, null);

        // If no programs available, return 0
        if (programBeans.isEmpty()) {
            return "0";
        }

        // Get provider's default program ID
        int defaultProgramId = manager.getDefaultProgramId(providerNo);

        // Membership order is unspecified. Keep chart and prescription fallback consistent.
        int lowest = 0;
        for (LabelValueBean bean : programBeans) {
            int id = NumberUtils.toInt(bean.getValue(), 0);
            if (id <= 0) continue;
            if (id == defaultProgramId) return String.valueOf(id);
            if (lowest == 0 || id < lowest) lowest = id;
        }
        return String.valueOf(lowest);
    }

    public ApplicationContext getAppContext() {
        return WebApplicationContextUtils.getWebApplicationContext(
        		se.getServletContext());
    }

    public EctProgramManager getEctProgramManager() {
		EctProgramManager manager = (EctProgramManager) getAppContext()
				.getBean("ectProgramManager");
		return manager;
    }
}
