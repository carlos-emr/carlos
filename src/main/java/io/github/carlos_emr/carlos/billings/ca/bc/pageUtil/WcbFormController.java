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


package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

/**
 * These Actions Handle of all the interactions with WCB Billing
 * <p>
 * Save   -- this will always save a new form and not update an new one.
 * ================
 * Called from the WCB form.  Could be an update or a save.
 * Possible Forwarding mappings
 * - Billing form ( will need to pass
 * - Just Save
 * - Save and Close.
 * - Print ( this is just an hl7 print right now)
 *
 * @author jaygallagher
 */
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.form.LegacyFormRefusal;
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.form.StaleFormRevisionException;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class WcbFormController extends PageSupport {
    /** A saved form's id, as the form posts it back in {@code wcbFormId}; a new form posts 0. */
    private static final Pattern SAVED_FORM_ID = Pattern.compile("[1-9]\\d{0,8}");

    private final SecurityInfoManager securityInfoManager;

    private final OriginalFormTable originalFormTable;
    private final BillingmasterDAO billingmasterDAO;

    public WcbFormController(SecurityInfoManager securityInfoManager, OriginalFormTable originalFormTable,
            @Qualifier("billingmasterDAO") BillingmasterDAO billingmasterDAO) {
        this.securityInfoManager = securityInfoManager;
        this.originalFormTable = originalFormTable;
        this.billingmasterDAO = billingmasterDAO;
    }

    @RequestMapping(path = "/billing/CA/BC/formwcb", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "newbill", forward = "/billing?newWCBClaim=1")
    @Outcome(name = "saveAndClose", view = "/WEB-INF/jsp/billing/CA/BC/wcbClose.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute WcbFormForm form)
            throws Exception {
        return save(request, response, form);
    }

    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String save(HttpServletRequest request, HttpServletResponse response, WcbFormForm form) throws Exception {
        // A save writes a wcb row, so only the form's own POST may do it (issue #4864 item 8).
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (request.getSession().getAttribute("user") == null) {
            return "Logout";
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        MiscUtils.getLogger().debug("In WcbFormController Jackson");

        // A saved form opens for viewing only (#4947). Every save inserts a new row, so a post that names a
        // saved form would store a second copy of it.
        String postedFormId = request.getParameter("wcbFormId");
        if (postedFormId != null && SAVED_FORM_ID.matcher(postedFormId).matches()) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.setContentType("text/plain;charset=UTF-8");
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.getWriter().write("This WCB form is already saved.");
            return NONE;
        }

        final WCB wcb;
        try {
            // Keep the established uninstalled form path, including its DAO's legacy defaults. A report of the form engine
            // must not get a second one beside it, which would then be sent to billing.
            originalFormTable.requireWritable("wcb");
            wcb = getWCB(form);
            wcb.setProvider_no((String) request.getSession().getAttribute("user"));
            if (wcb.getFormCreated() == null) wcb.setFormCreated(new Date());
            if (wcb.getFormEdited() == null) wcb.setFormEdited(new Date());
            wcb.setStatus("W");
            billingmasterDAO.save(wcb);
        } catch (SecurityException denied) {
            throw denied;
        } catch (StaleFormRevisionException _) {
            RefusalNotice.send(request, response, HttpServletResponse.SC_CONFLICT, "error.nativeForm.staleEditor", "The report was not saved");
            return NONE;
        } catch (Exception failed) {
            LegacyFormRefusal.reject(request, response, failed);
            return NONE;
        }

        if (request.getParameter("saveAndClose") != null) {
            MiscUtils.getLogger().debug("QUITINN");
            request.setAttribute("WCBFormId", wcb.getId());
            return "saveAndClose";
        }

        if (request.getParameter("saveandbill") != null) {
            BillingBCSetupController.handOver(request, wcb);
            return "newbill";
        }

        MiscUtils.getLogger().debug("OVER AND OUT.");
        // Plain Save shows the form just saved, for viewing (#4947). The bare route named no form, so the
        // page failed after every successful save.
        response.sendRedirect(request.getContextPath() + "/billing/CA/BC/viewformwcb?demographic_no="
                + wcb.getDemographic_no() + "&formId=" + wcb.getId());
        return NONE;
    }

    private List injuryLocations;

    public List getInjuryLocations() {
        return injuryLocations;
    }

    public void setInjuryLocations(List injuryLocations) {
        this.injuryLocations = injuryLocations;
    }

    public WCB getWCB(WcbFormForm form) {
        WCB wcb = new WCB();


        wcb.setDemographic_no(Integer.parseInt(form.getDemographic_no()));

        wcb.setProvider_no(form.getProviderNo());

        //wcb.set formCreated);
        //wcb.set formEdited);
        wcb.setW_reporttype(form.getW_reportype());
        wcb.setW_fname(form.getW_fname());
        wcb.setW_lname(form.getW_lname());
        wcb.setW_mname(form.getW_mname());
        wcb.setW_gender(form.getW_gender());
        wcb.setW_dob(UtilDateUtilities.StringToDate(ddate(form.getW_dob())));
        wcb.setW_doi(UtilDateUtilities.StringToDate(ddate(form.getW_doi())));
        wcb.setW_address(form.getW_address());
        wcb.setW_city(form.getW_city());
        wcb.setW_postal(form.getW_postal());
        wcb.setW_area(form.getW_area());
        wcb.setW_phone(form.getW_phone());
        wcb.setW_phn(form.getW_phn());
        wcb.setW_empname(form.getW_empname());
        wcb.setW_emparea(form.getW_emparea());
        wcb.setW_empphone(form.getW_empphone());
        wcb.setW_wcbno(form.getW_wcbno());
        wcb.setW_opaddress(form.getW_opaddress());
        wcb.setW_opcity(form.getW_opcity());
        wcb.setW_rphysician(form.getW_rphysician());  // <!___what happens here
        wcb.setW_duration(Integer.parseInt(form.getW_duration())); // <!___what happens here
        wcb.setW_ftreatment(form.getW_ftreatment());
        wcb.setW_problem(form.getW_problem());
        wcb.setW_servicedate(UtilDateUtilities.StringToDate(ddate(form.getW_servicedate())));
        wcb.setW_diagnosis(form.getW_diagnosis());
        wcb.setW_icd9(form.getW_icd9());
        wcb.setW_bp(form.getW_bp());
        wcb.setW_side(form.getW_side());
        wcb.setW_noi(form.getW_noi());
        wcb.setW_work(form.getW_work()); //="Y"
        wcb.setW_workdate(UtilDateUtilities.StringToDate(ddate(form.getW_workdate())));
        wcb.setW_clinicinfo(form.getW_clinicinfo());
        wcb.setW_capability(form.getW_capability()); //="Y"
        wcb.setW_capreason(form.getW_capreason());
        wcb.setW_estimate(form.getW_estimate()); //="0"
        wcb.setW_rehab(form.getW_rehab()); //="N"
        wcb.setW_rehabtype(form.getW_rehabtype());

        MiscUtils.getLogger().debug("ESTMATE DATE =" + form.getW_estimatedate() + "--" + UtilDateUtilities.StringToDate(ddate(form.getW_estimatedate())));
        wcb.setW_estimatedate(UtilDateUtilities.StringToDate(ddate(form.getW_estimatedate())));
        wcb.setW_tofollow(form.getW_tofollow()); //="N"
        wcb.setW_payeeno(form.getW_payeeno());
        wcb.setW_pracno(form.getW_pracno());
        ////wcb.setW_pracname( w_pracname);
        wcb.setW_wcbadvisor(form.getW_wcbadvisor()); //="N"
        wcb.setW_feeitem(form.getW_feeitem()); //--
        wcb.setW_extrafeeitem(form.getW_extrafeeitem()); //--
        wcb.setW_servicelocation(form.getW_servicelocation()); //--
        // The Form Needed box posts 1 when ticked and nothing when clear; it was never saved (#4864).
        wcb.setFormNeeded("1".equals(form.getFormNeeded()) ? 1 : 0);


        return wcb;
    }

    String ddate(String s) {
        if (s == null) {
            return "0001-01-01";
        }
        return s;
    }
}
