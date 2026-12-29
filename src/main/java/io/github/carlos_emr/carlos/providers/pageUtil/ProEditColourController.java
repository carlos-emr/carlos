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


package io.github.carlos_emr.carlos.providers.pageUtil;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.providers.data.ProviderColourUpdater;


import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import java.util.regex.Pattern;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 2 action for updating a healthcare provider's display colour preference.
 * <p>
 * This action allows providers to customize their calendar/schedule display colour
 * for better visual identification in multi-provider schedules and appointment views.
 * The colour preference is stored in the provider's profile and used throughout
 * the application for consistent visual representation.
 * <p>
 * The colour property is automatically populated by Struts 2 property injection
 * from the form submission.
 * <p>
 * A GET or HEAD without a {@code colour} renders the picker; only a POST saves. CSRFGuard does not
 * check GET, so a GET or HEAD that carries {@code colour} is refused with 405 before anything is
 * written, and a bare GET no longer clears the stored colour (#7110). The colour is checked on the
 * server, because the stored value is printed back into the picker.
 *
 * @since 2001-11-01
 */
@PageController
public class ProEditColourController extends PageSupport {
    /** A CSS hex colour as the picker writes it ({@code #RRGGBB}), its short form, or empty to clear. */
    static final Pattern COLOUR = Pattern.compile("(?:#[0-9A-Fa-f]{3}|#[0-9A-Fa-f]{6})?");
    private final SecurityInfoManager securityInfoManager;

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    public ProEditColourController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }


    /**
     * Updates the logged-in provider's display colour preference.
     * <p>
     * This method:
     * <ul>
     * <li>Retrieves the logged-in provider number from the session</li>
     * <li>Validates that a provider is logged in (returns "eject" if not)</li>
     * <li>Updates the provider's colour preference using ProviderColourUpdater</li>
     * <li>Sets status attribute to "complete" on success</li>
     * <li>Returns success or error result based on update outcome</li>
     * </ul>
     * <p>
     * The colour property is populated automatically by Struts 2 from the
     * form submission before this method is called.
     *
     * Expected request parameters (via Struts 2 property injection):
     * <ul>
     * <li>colour - String hexadecimal colour code (e.g., "#FF5733")</li>
     * </ul>
     *
     * @return String "success" if colour updated successfully, "error" if update failed,
     *         or "eject" if no provider is logged in
     * @throws Exception if colour update encounters an error
     */
    // IMPROPER_UNICODE: case-insensitive comparison of the literal HTTP method name, not user-identity folding.
    @RequestMapping(path = "/setProviderColour", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/provider/providerColourPicker.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/provider/providerColourErr.jsp")
    @Outcome(name = "eject", view = "/WEB-INF/jsp/login/index.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "case-insensitive comparison of the literal HTTP method name, not user-identity folding")
    public String execute()
            throws Exception {
        // Refuse a save sent by GET or HEAD before any lookup or write; a bare GET or HEAD is the picker view.
        String method = request.getMethod();
        boolean isPost = "POST".equalsIgnoreCase(method);
        if (!isPost) {
            boolean readView = "GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method);
            if (!readView || request.getParameter("colour") != null) {
                response.setHeader("Allow", readView ? "POST" : "GET, HEAD, POST");
                response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                return NONE;
            }
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            return "eject";
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_pref", "w", null)) {
            throw new SecurityException("missing required sec object (_pref)");
        }

        String forward;
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        if (providerNo == null)
            return "eject";
        if (!isPost) {
            return SUCCESS;
        }

        ProviderColourUpdater colourUpdater = new ProviderColourUpdater(providerNo);
        if (colour != null && COLOUR.matcher(colour).matches() && colourUpdater.setColour(colour)) {
            request.setAttribute("status", new String("complete"));
            forward = SUCCESS;
        } else {
            forward = ERROR;
        }
        return forward;
    }

    /**
     * The display colour code for the provider's calendar/schedule.
     * <p>
     * This property is automatically populated by Struts 2 from the
     * "colour" form parameter. Typically a hexadecimal colour code.
     */
    @FormField
    private String colour;

    /**
     * Gets the provider's display colour code.
     *
     * @return String colour code (e.g., "#FF5733")
     */
    public String getColour() {
        return colour;
    }

    /**
     * Sets the provider's display colour code.
     * <p>
     * Called automatically by Struts 2 when the colour parameter
     * is submitted in the form.
     *
     * @param colour String colour code to set
     */
    public void setColour(String colour) {
        this.colour = colour;
    }
}
