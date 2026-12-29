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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.Misc;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class WcbFormController extends PageSupport {
    /** A saved form's id, as the form posts it back in {@code wcbFormId}; a new form posts 0. */
    private static final Pattern SAVED_FORM_ID = Pattern.compile("[1-9]\\d{0,8}");

    private final SecurityInfoManager securityInfoManager;

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();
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
    public String execute() throws Exception {        return save();
    }

    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String save() throws Exception {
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
            wcb = getWCB();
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

    @FormField
    private String demographic_no;

    @FormField
    private String providerNo;

    @FormField
    private String formCreated;
    @FormField
    private String formEdited;
    @FormField
    private String w_reportype = "F";
    @FormField
    private String w_fname;
    @FormField
    private String w_lname;
    @FormField
    private String w_mname;
    @FormField
    private String w_gender;
    @FormField
    private String w_dob;
    @FormField
    private String w_doi;
    @FormField
    private String w_address;
    @FormField
    private String w_city;
    @FormField
    private String w_postal;
    @FormField
    private String w_area;
    @FormField
    private String w_phone;
    @FormField
    private String w_phn;
    @FormField
    private String w_empname;
    @FormField
    private String w_emparea;
    @FormField
    private String w_empphone;
    @FormField
    private String w_wcbno;
    @FormField
    private String w_opaddress;
    @FormField
    private String w_opcity;
    @FormField
    private String w_rphysician = "Y";
    @FormField
    private String w_duration = "1";
    @FormField
    private String w_ftreatment;
    @FormField
    private String w_problem;
    @FormField
    private String w_servicedate;
    @FormField
    private String w_diagnosis;
    @FormField
    private String w_icd9;
    @FormField
    private String w_bp;
    @FormField
    private String w_side;
    @FormField
    private String w_noi;
    @FormField
    private String w_work = "Y";
    @FormField
    private String w_workdate;
    @FormField
    private String w_clinicinfo;
    @FormField
    private String w_capability = "Y";
    @FormField
    private String w_capreason;
    @FormField
    private String w_estimate = "0";
    @FormField
    private String w_rehab = "N";
    @FormField
    private String w_rehabtype;
    @FormField
    private String w_estimatedate;
    @FormField
    private String w_tofollow = "N";
    @FormField
    private String w_payeeno;
    @FormField
    private String w_pracno;
    @FormField
    private String w_pracname;
    @FormField
    private String w_wcbadvisor = "N";
    @FormField
    private String w_feeitem; //--
    @FormField
    private String w_extrafeeitem; //--
    @FormField
    private String w_servicelocation; //--
    @FormField
    private String formNeeded;
    private List injuryLocations;

    /**
     * @todo Database code should be moved out of the model and into an appropriate persistence class
     */
    @FormField
    private String demographic;
    @FormField
    private String w_demographic;
    @FormField
    private String w_providerno;
    @FormField
    private boolean notBilled;
    @FormField
    private String wcbFormId;
    @FormField
    private boolean doValidate;

    public String getDemographic_no() {
        return demographic_no;
    }

    public void setDemographic_no(String demographic_no) {
        this.demographic_no = demographic_no;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public String getFormCreated() {
        return formCreated;
    }

    public void setFormCreated(String formCreated) {
        this.formCreated = formCreated;
    }

    public String getFormEdited() {
        return formEdited;
    }

    public void setFormEdited(String formEdited) {
        this.formEdited = formEdited;
    }

    public String getW_reportype() {
        return w_reportype;
    }

    public void setW_reportype(String w_reportype) {
        this.w_reportype = w_reportype;
    }

    /**
     * The WCB form posts its report type as {@code w_reporttype}, the column's name; with only the
     * misspelt setter above, every saved form kept the default, a first report (issue #4864).
     */
    public void setW_reporttype(@FormField String w_reporttype) {
        this.w_reportype = w_reporttype;
    }

    public String getW_fname() {
        return w_fname;
    }

    public void setW_fname(String w_fname) {
        this.w_fname = w_fname;
    }

    public String getW_lname() {
        return w_lname;
    }

    public void setW_lname(String w_lname) {
        this.w_lname = w_lname;
    }

    public String getW_mname() {
        return w_mname;
    }

    public void setW_mname(String w_mname) {
        this.w_mname = w_mname;
    }

    public String getW_gender() {
        return w_gender;
    }

    public void setW_gender(String w_gender) {
        this.w_gender = w_gender;
    }

    public String getW_dob() {
        return w_dob;
    }

    public void setW_dob(String w_dob) {
        this.w_dob = w_dob;
    }

    public String getW_doi() {
        return w_doi;
    }

    public void setW_doi(String w_doi) {
        this.w_doi = w_doi;
    }

    public String getW_address() {
        return w_address;
    }

    public void setW_address(String w_address) {
        this.w_address = w_address;
    }

    public String getW_city() {
        return w_city;
    }

    public void setW_city(String w_city) {
        this.w_city = w_city;
    }

    public String getW_postal() {
        return w_postal;
    }

    public void setW_postal(String w_postal) {
        this.w_postal = w_postal;
    }

    public String getW_area() {
        return w_area;
    }

    public void setW_area(String w_area) {
        this.w_area = w_area;
    }

    public String getW_phone() {
        return w_phone;
    }

    public void setW_phone(String w_phone) {
        this.w_phone = w_phone;
    }

    public String getW_phn() {
        return w_phn;
    }

    public void setW_phn(String w_phn) {
        this.w_phn = w_phn;
    }

    public String getW_empname() {
        return w_empname;
    }

    public void setW_empname(String w_empname) {
        this.w_empname = w_empname;
    }

    public String getW_emparea() {
        return w_emparea;
    }

    public void setW_emparea(String w_emparea) {
        this.w_emparea = w_emparea;
    }

    public String getW_empphone() {
        return w_empphone;
    }

    public void setW_empphone(String w_empphone) {
        this.w_empphone = w_empphone;
    }

    public String getW_wcbno() {
        return w_wcbno;
    }

    public void setW_wcbno(String w_wcbno) {
        this.w_wcbno = w_wcbno;
    }

    public String getW_opaddress() {
        return w_opaddress;
    }

    public void setW_opaddress(String w_opaddress) {
        this.w_opaddress = w_opaddress;
    }

    public String getW_opcity() {
        return w_opcity;
    }

    public void setW_opcity(String w_opcity) {
        this.w_opcity = w_opcity;
    }

    public String getW_rphysician() {
        return w_rphysician;
    }

    public void setW_rphysician(String w_rphysician) {
        this.w_rphysician = w_rphysician;
    }

    public String getW_duration() {
        return w_duration;
    }

    public void setW_duration(String w_duration) {
        this.w_duration = w_duration;
    }

    public String getW_ftreatment() {
        return w_ftreatment;
    }

    public void setW_ftreatment(String w_ftreatment) {
        this.w_ftreatment = Misc.stripLineBreaks(w_ftreatment);
    }

    public String getW_problem() {
        return w_problem;
    }

    public void setW_problem(String w_problem) {
        this.w_problem = Misc.stripLineBreaks(w_problem);
    }

    public String getW_servicedate() {
        return w_servicedate;
    }

    public void setW_servicedate(String w_servicedate) {
        this.w_servicedate = w_servicedate;
    }

    public String getW_diagnosis() {
        return w_diagnosis;
    }

    public void setW_diagnosis(String w_diagnosis) {
        this.w_diagnosis = Misc.stripLineBreaks(w_diagnosis);
    }

    public String getW_icd9() {
        return w_icd9;
    }

    public void setW_icd9(String w_icd9) {
        this.w_icd9 = w_icd9;
    }

    public String getW_bp() {
        return w_bp;
    }

    public void setW_bp(String w_bp) {
        this.w_bp = w_bp;
    }

    public String getW_side() {
        return w_side;
    }

    public void setW_side(String w_side) {
        this.w_side = w_side;
    }

    public String getW_noi() {
        return w_noi;
    }

    public void setW_noi(String w_noi) {
        this.w_noi = w_noi;
    }

    public String getW_work() {
        return w_work;
    }

    public void setW_work(String w_work) {
        this.w_work = w_work;
    }

    public String getW_workdate() {
        return w_workdate;
    }

    public void setW_workdate(String w_workdate) {
        this.w_workdate = w_workdate;
    }

    public String getW_clinicinfo() {
        return w_clinicinfo;
    }

    public void setW_clinicinfo(String w_clinicinfo) {
        this.w_clinicinfo = Misc.stripLineBreaks(w_clinicinfo);
    }

    public String getW_capability() {
        return w_capability;
    }

    public void setW_capability(String w_capability) {
        this.w_capability = w_capability;
    }

    public String getW_capreason() {
        return w_capreason;
    }

    public void setW_capreason(String w_capreason) {
        this.w_capreason = Misc.stripLineBreaks(w_capreason);
    }

    public String getW_estimate() {
        return w_estimate;
    }

    public void setW_estimate(String w_estimate) {
        this.w_estimate = w_estimate;
    }

    public String getW_rehab() {
        return w_rehab;
    }

    public void setW_rehab(String w_rehab) {
        this.w_rehab = w_rehab;
    }

    public String getW_rehabtype() {
        return w_rehabtype;
    }

    public void setW_rehabtype(String w_rehabtype) {
        this.w_rehabtype = w_rehabtype;
    }

    public String getW_estimatedate() {
        return w_estimatedate;
    }

    public void setW_estimatedate(String w_estimatedate) {
        this.w_estimatedate = w_estimatedate;
    }

    public String getW_tofollow() {
        return w_tofollow;
    }

    public void setW_tofollow(String w_tofollow) {
        this.w_tofollow = w_tofollow;
    }

    public String getW_payeeno() {
        return w_payeeno;
    }

    public void setW_payeeno(String w_payeeno) {
        this.w_payeeno = w_payeeno;
    }

    public String getW_pracno() {
        return w_pracno;
    }

    public void setW_pracno(String w_pracno) {
        this.w_pracno = w_pracno;
    }

    public String getW_pracname() {
        return w_pracname;
    }

    public void setW_pracname(String w_pracname) {
        this.w_pracname = w_pracname;
    }

    public String getW_wcbadvisor() {
        return w_wcbadvisor;
    }

    public void setW_wcbadvisor(String w_wcbadvisor) {
        this.w_wcbadvisor = w_wcbadvisor;
    }

    public String getW_feeitem() {
        return w_feeitem;
    }

    public void setW_feeitem(String w_feeitem) {
        this.w_feeitem = w_feeitem;
    }

    public String getW_extrafeeitem() {
        return w_extrafeeitem;
    }

    public void setW_extrafeeitem(String w_extrafeeitem) {
        this.w_extrafeeitem = w_extrafeeitem;
    }

    public String getW_servicelocation() {
        return w_servicelocation;
    }

    public void setW_servicelocation(String w_servicelocation) {
        this.w_servicelocation = w_servicelocation;
    }

    public String getFormNeeded() {
        return formNeeded;
    }

    public void setFormNeeded(String formNeeded) {
        this.formNeeded = formNeeded;
    }

    public List getInjuryLocations() {
        return injuryLocations;
    }

    public void setInjuryLocations(List injuryLocations) {
        this.injuryLocations = injuryLocations;
    }

    public String getDemographic() {
        return demographic;
    }

    public void setDemographic(String demographic) {
        this.demographic = demographic;
    }

    public String getW_demographic() {
        return w_demographic;
    }

    public void setW_demographic(String w_demographic) {
        this.w_demographic = w_demographic;
    }

    public String getW_providerno() {
        return w_providerno;
    }

    public void setW_providerno(String w_providerno) {
        this.w_providerno = w_providerno;
    }

    public boolean isNotBilled() {
        return notBilled;
    }

    public void setNotBilled(boolean notBilled) {
        this.notBilled = notBilled;
    }

    public String getWcbFormId() {
        return wcbFormId;
    }

    public void setWcbFormId(String wcbFormId) {
        this.wcbFormId = wcbFormId;
    }

    public boolean isDoValidate() {
        return doValidate;
    }

    public void setDoValidate(boolean doValidate) {
        this.doValidate = doValidate;
    }
    public WCB getWCB() {
        WCB wcb = new WCB();


        wcb.setDemographic_no(Integer.parseInt(demographic_no));

        wcb.setProvider_no(providerNo);

        //wcb.set formCreated);
        //wcb.set formEdited);
        wcb.setW_reporttype(w_reportype);
        wcb.setW_fname(w_fname);
        wcb.setW_lname(w_lname);
        wcb.setW_mname(w_mname);
        wcb.setW_gender(w_gender);
        wcb.setW_dob(UtilDateUtilities.StringToDate(ddate(w_dob)));
        wcb.setW_doi(UtilDateUtilities.StringToDate(ddate(w_doi)));
        wcb.setW_address(w_address);
        wcb.setW_city(w_city);
        wcb.setW_postal(w_postal);
        wcb.setW_area(w_area);
        wcb.setW_phone(w_phone);
        wcb.setW_phn(w_phn);
        wcb.setW_empname(w_empname);
        wcb.setW_emparea(w_emparea);
        wcb.setW_empphone(w_empphone);
        wcb.setW_wcbno(w_wcbno);
        wcb.setW_opaddress(w_opaddress);
        wcb.setW_opcity(w_opcity);
        wcb.setW_rphysician(w_rphysician);  // <!___what happens here
        wcb.setW_duration(Integer.parseInt(w_duration)); // <!___what happens here
        wcb.setW_ftreatment(w_ftreatment);
        wcb.setW_problem(w_problem);
        wcb.setW_servicedate(UtilDateUtilities.StringToDate(ddate(w_servicedate)));
        wcb.setW_diagnosis(w_diagnosis);
        wcb.setW_icd9(w_icd9);
        wcb.setW_bp(w_bp);
        wcb.setW_side(w_side);
        wcb.setW_noi(w_noi);
        wcb.setW_work(w_work); //="Y"
        wcb.setW_workdate(UtilDateUtilities.StringToDate(ddate(w_workdate)));
        wcb.setW_clinicinfo(w_clinicinfo);
        wcb.setW_capability(w_capability); //="Y"
        wcb.setW_capreason(w_capreason);
        wcb.setW_estimate(w_estimate); //="0"
        wcb.setW_rehab(w_rehab); //="N"
        wcb.setW_rehabtype(w_rehabtype);

        MiscUtils.getLogger().debug("ESTMATE DATE =" + w_estimatedate + "--" + UtilDateUtilities.StringToDate(ddate(w_estimatedate)));
        wcb.setW_estimatedate(UtilDateUtilities.StringToDate(ddate(w_estimatedate)));
        wcb.setW_tofollow(w_tofollow); //="N"
        wcb.setW_payeeno(w_payeeno);
        wcb.setW_pracno(w_pracno);
        ////wcb.setW_pracname( w_pracname);
        wcb.setW_wcbadvisor(w_wcbadvisor); //="N"
        wcb.setW_feeitem(w_feeitem); //--
        wcb.setW_extrafeeitem(w_extrafeeitem); //--
        wcb.setW_servicelocation(w_servicelocation); //--
        // The Form Needed box posts 1 when ticked and nothing when clear; it was never saved (#4864).
        wcb.setFormNeeded("1".equals(formNeeded) ? 1 : 0);


        return wcb;
    }

    String ddate(String s) {
        if (s == null) {
            return "0001-01-01";
        }
        return s;
    }
}
