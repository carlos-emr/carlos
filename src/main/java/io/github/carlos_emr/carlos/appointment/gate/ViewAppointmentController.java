/**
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
package io.github.carlos_emr.carlos.appointment.gate;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;

/**
 * Read-scope view gate for appointment JSPs that render lists, cards, search
 * forms, and print views. Requires {@code _appointment r}. Accepts GET, HEAD,
 * and POST because some legacy appointment views still submit form data before
 * rendering a JSP response.
 *
 * @since 2026-04-14
 */
@PageController
@RequiresPrivilege("_appointment")
public final class ViewAppointmentController extends PageSupport {

    @GetOrPostMapping("/appointment/appointmentsearch")
    @Outcome(view = "/WEB-INF/jsp/appointment/appointmentsearch.jsp")
    public String appointmentsearch() throws Exception {
        return execute();
    }

    @GetOrPostMapping("/appointment/appointmentviewrecordcard")
    @Outcome(view = "/WEB-INF/jsp/appointment/appointmentviewrecordcard.jsp")
    public String appointmentviewrecordcard() throws Exception {
        return execute();
    }

    @GetOrPostMapping("/appointment/printappointment")
    @Outcome(view = "/WEB-INF/jsp/appointment/printappointment.jsp")
    public String printappointment() throws Exception {
        return execute();
    }

    /**
     * Checks {@code _appointment r} then permits GET, HEAD, or POST.
     *
     * @return {@link #SUCCESS} when authorized and the method is allowed;
     *         {@link #NONE} after sending 405 for unsupported methods
     * @throws SecurityException when the session is missing or the caller
     *         lacks {@code _appointment r}
     * @throws Exception propagated from Struts I/O
     */
    public String execute() throws Exception {
        return SUCCESS;
    }
}
