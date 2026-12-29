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


/*
 * RxManagePharmacyController.java
 *
 * Created on September 29, 2004, 3:20 PM
 */

package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;


import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.prescript.data.RxPharmacyData;
import io.github.carlos_emr.carlos.util.StringUtils;

/**
 * @author Jay Gallagher & Jackson Bi
 */
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public final class RxManagePharmacyController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    private final ObjectMapper objectMapper = new ObjectMapper();


    @RequestMapping(path = {"/carlosrx/managePharmacy2", "/carlosrx/managePharmacy"},
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "phoneError", view = "/WEB-INF/jsp/common/phoneFormError.jsp")
    @Outcome(view = "/WEB-INF/jsp/carlosrx/SelectPharmacy2.jsp")
    public String managePharmacy2(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    @RequestMapping(path = {"/rx/managePharmacy2", "/rx/managePharmacy"},
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "phoneError", view = "/WEB-INF/jsp/common/phoneFormError.jsp")
    @Outcome(view = "/WEB-INF/jsp/rx/SelectPharmacy2.jsp")
    public String rxManagePharmacy2(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    public String execute(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // Linking, unlinking and preferring a patient's pharmacy, and adding, editing or deleting a
        // pharmacy record, are writes: POST-only, refused before anything else. CSRFGuard does not
        // check GET, and unlink/setPreferred authorise any patient the caller may access (#3908).
        // Every caller ($.post in SelectPharmacy2 / ManagePharmacy2) POSTs; the read methods
        // (search, getPharmacyInfo, ...) stay verb-open.
        if (isWriteRequest(request) && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String method = request.getParameter("method");
        // Only named lookups are read-only; the management view and legacy forms require write.
        String privilege = !isWriteRequest(request) && method != null && READ_METHODS.contains(method) ? "r" : "w";
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_rx", privilege, null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }

        switch (method == null ? "" : method) {
            case "delete":
                return delete(request, response);
            case "unlink":
                unlink(request, response);
                return NONE;
            case "getPharmacyFromDemographic":
                return getPharmacyFromDemographic(request, response);
            case "setPreferred":
                setPreferred(request, response);
                return NONE;
            case "add":
                return add(request, response);
            case "save":
                return save(request, response);
            case "search":
                return search(request, response);
            case "searchCity":
                return searchCity(request, response);
            case "getPharmacyInfo":
                return getPharmacyInfo(request, response);
            case "getTotalDemographicsPreferedToPharmacy":
                return getTotalDemographicsPreferedToPharmacy(request, response);
            default:
                break;
        }

        String actionType = this.getPharmacyAction();
        if (StringUtils.isNullOrEmpty(actionType)) {
            return SUCCESS;
        }
        return switch (actionType) {
            case "Add" -> writePharmacy(request, response, false, false);
            case "Edit" -> writePharmacy(request, response, true, false);
            case "Delete" -> { new RxPharmacyData().deletePharmacy(this.getID()); yield SUCCESS; }
            default -> SUCCESS;
        };
    }

    /** Whether this request names a pharmacy write (a mutating {@code method} or legacy {@code pharmacyAction}). */
    private boolean isWriteRequest(HttpServletRequest request) {
        String method = request.getParameter("method");
        return (method != null && WRITE_METHODS.contains(method))
                || !StringUtils.isNullOrEmpty(request.getParameter("pharmacyAction"))
                || !StringUtils.isNullOrEmpty(this.getPharmacyAction());
    }

    private static final java.util.Set<String> READ_METHODS = java.util.Set.of("getPharmacyFromDemographic",
            "search", "searchCity", "getPharmacyInfo", "getTotalDemographicsPreferedToPharmacy");

    private static final java.util.Set<String> WRITE_METHODS = java.util.Set.of("delete", "unlink", "setPreferred", "add", "save");

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    public String delete(HttpServletRequest request, HttpServletResponse response) throws IOException {


        String retVal = "{\"success\":true}";
        try {
            String pharmacyId = request.getParameter("pharmacyId");

            RxPharmacyData pharmacy = new RxPharmacyData();
            pharmacy.deletePharmacy(pharmacyId);

            LoggedInInfo loggedInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

            LogAction.addLog(loggedInfo.getLoggedInProviderNo(), LogConst.DELETE, LogConst.CON_PHARMACY, pharmacyId);
        } catch (Exception e) {
            MiscUtils.getLogger().error("CANNOT DELETE PHARMACY ", e);
            reportIncompleteUpdate(response);
            return NONE;
        }

        response.setContentType("application/json");
        ObjectNode jsonObject = (ObjectNode) objectMapper.readTree(retVal);
        response.getWriter().write(jsonObject.toString());

        return NONE;
    }

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    /**
     * Unlinks a pharmacy from the patient the request names. Authorises that patient ({@code _rx} write and
     * record access) without requiring the patient's Rx bean, so an open selector keeps working after the
     * bean was evicted.
     *
     * The JSON result is written directly; {@link #execute} answers {@code NONE}.
     */
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    public void unlink(HttpServletRequest request, HttpServletResponse response) {

        ObjectNode jsonObject = objectMapper.createObjectNode();
        try {
            String pharmId = request.getParameter("pharmacyId");
            String demographicNo = authorisedRequestedPatient(request, "w");
            if (demographicNo == null) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return;
            }

            RxPharmacyData pharmacy = new RxPharmacyData();

            pharmacy.unlinkPharmacy(pharmId, demographicNo);

            LoggedInInfo loggedInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            LogAction.addLog(loggedInfo.getLoggedInProviderNo(), LogConst.UNLINK, LogConst.CON_PHARMACY, pharmId);

            jsonObject.put("id", pharmId);
        } catch (Exception e) {
            MiscUtils.getLogger().error("CANNOT UNLINK PHARMACY", e);
            reportIncompleteUpdate(response);
            return;
        }

        try {
            response.setContentType("application/json");
            response.getWriter().write(jsonObject.toString());
        } catch (IOException e) {
            MiscUtils.getLogger().error("Cannot write unlink response", e);
        }
    }

    public String getPharmacyFromDemographic(HttpServletRequest request, HttpServletResponse response)
            throws IOException {

        // The patient's pharmacy links, for the patient the request names, provided the caller may
        // read that patient's prescriptions. A missing,
        // malformed, out-of-range or conflicting demographicNo used to reach Integer.parseInt and
        // answer 500 on overflow; it is refused here instead (#3908).
        String demographicNo = authorisedRequestedPatient(request, "r");
        if (demographicNo == null) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }

        RxPharmacyData pharmacyData = new RxPharmacyData();
        List<PharmacyInfo> pharmacyList;
        pharmacyList = pharmacyData.getPharmacyFromDemographic(demographicNo);

        response.setContentType("application/json");
        objectMapper.writeValue(response.getWriter(), pharmacyList);

        return NONE;
    }

    /**
     * The patient a pharmacy link lookup or change may touch: the {@code demographicNo} the request names
     * explicitly (never the session's fallback Rx patient; malformed or conflicting values are
     * refused), provided the caller holds the requested {@code _rx} privilege for that patient and may open that
     * patient's record. The request value alone was trusted before, so any chart's pharmacy
     * links could be changed (ported from draft PR #3304). Authorising the patient, rather than
     * requiring that patient's Rx bean to still be in the session, keeps an open pharmacy selector
     * working after the bean was evicted by the per-session cap.
     *
     * @return the demographic number as a string, or {@code null} when the request names no valid
     *         patient or the caller lacks the requested access to that patient's pharmacies
     */
    private String authorisedRequestedPatient(HttpServletRequest request, String privilege) {
        int demographicNo = RxSessionBeanResolver.requestedDemographicNo(request);
        if (demographicNo <= 0) {
            return null;
        }
        // The shared patient-level Rx authorization check (#3908).
        if (!RxRequestedPatientAccess.mayAccessPatient(securityInfoManager,
                LoggedInInfo.getLoggedInInfoFromSession(request), demographicNo, "_rx", privilege)) {
            return null;
        }
        return String.valueOf(demographicNo);
    }

    public void setPreferred(HttpServletRequest request, HttpServletResponse response) {
        RxPharmacyData pharmacy = new RxPharmacyData();
        try {
            String demographicNo = authorisedRequestedPatient(request, "w");
            if (demographicNo == null) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            PharmacyInfo pharmacyInfo = pharmacy.addPharmacyToDemographic(request.getParameter("pharmId"), demographicNo, request.getParameter("preferredOrder"));
            response.setContentType("application/json");
            objectMapper.writeValue(response.getWriter(), pharmacyInfo);
        } catch (Exception e) {
            MiscUtils.getLogger().error("ERROR SETTING PREFERRED ORDER", e);
            reportIncompleteUpdate(response);
        }
    }

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    public String add(HttpServletRequest request, HttpServletResponse response) {
        return writePharmacy(request, response, false, true);
    }

    public String save(HttpServletRequest request, HttpServletResponse response) {
        return writePharmacy(request, response, true, true);
    }

    private String writePharmacy(HttpServletRequest request, HttpServletResponse response,
            boolean editing, boolean ajax) {
        String id = ajax ? request.getParameter("pharmacyId") : getID();
        Integer pharmacyId = editing && id != null ? RxPharmacyData.parsePharmacyId(id.trim()) : null;
        if (editing && pharmacyId == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        RxPharmacyData data = new RxPharmacyData();
        try {
            PharmacyInfo row = editing ? data.getPharmacy(pharmacyId.intValue()) : new PharmacyInfo();
            if (row == null) {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
            var phones = new PhoneColumnForm(request, "pharmacyInfo", "ManagePharmacy.txtfld.label.notes");
            String label = "ManagePharmacy.txtfld.label.";
            phones.add("phone1", ajax ? "pharmacyPhone1" : "phone1", label + "phone1", row.getPhone1(),
                    row::setPhone1, () -> row.phone1AsNumber().stored());
            phones.add("phone2", ajax ? "pharmacyPhone2" : "phone2", label + "phone2", row.getPhone2(),
                    row::setPhone2, () -> row.phone2AsNumber().stored());
            phones.add("fax", ajax ? "pharmacyFax" : "fax", label + "fax", row.getFax(),
                    row::setFax, () -> row.faxAsNumber().stored());
            var checked = phones.check();
            if (checked.refused()) {
                String error = phones.refuse(checked, response);
                if (!ajax) {
                    io.github.carlos_emr.carlos.phone.PhoneFormErrors.retry(request, CarlosRxFilter.route(request, "/rx/managePharmacy", "/carlosrx/managePharmacy"),
                            java.util.Map.of("phone1", label + "phone1", "phone2", label + "phone2", "fax", label + "fax"),
                            java.util.List.of("name", "address", "city", "province", "postalCode", "email",
                                    "serviceLocationIdentifier", "notes"),
                            editing ? java.util.Map.of("pharmacyAction", "Edit", "ID", pharmacyId.toString())
                                    : java.util.Map.of("pharmacyAction", "Add"));
                    return error;
                }
                response.setContentType("application/json");
                objectMapper.writeValue(response.getWriter(), java.util.Map.of(
                        "success", false, "errors", request.getAttribute("phoneMessagesByInput")));
                return NONE;
            }
            phones.save(checked, () -> {
                row.setName(ajax ? request.getParameter("pharmacyName") : getName());
                row.setAddress(ajax ? request.getParameter("pharmacyAddress") : getAddress());
                row.setCity(ajax ? request.getParameter("pharmacyCity") : getCity());
                row.setProvince(ajax ? request.getParameter("pharmacyProvince") : getProvince());
                row.setPostalCode(ajax ? request.getParameter("pharmacyPostalCode") : getPostalCode());
                row.setEmail(ajax ? request.getParameter("pharmacyEmail") : getEmail());
                row.setServiceLocationIdentifier(ajax ? request.getParameter("pharmacyServiceLocationId") : getServiceLocationIdentifier());
                row.setNotes(ajax ? request.getParameter("pharmacyNotes") : getNotes());
                data.savePharmacy(row);
            }, row::getId);
            if (!ajax) return SUCCESS;
            response.setContentType("application/json");
            objectMapper.writeValue(response.getWriter(), editing ? row : java.util.Map.of("success", true));
        } catch (RuntimeException failure) {
            MiscUtils.getLogger().error("Cannot save pharmacy ({})", failure.getClass().getSimpleName());
            reportIncompleteUpdate(response);
        } catch (IOException failure) {
            MiscUtils.getLogger().error("Cannot write pharmacy response ({})", failure.getClass().getSimpleName());
        }
        return NONE;
    }

    /** A multi-step pharmacy change may have committed before its later lookup or audit failed. */
    private void reportIncompleteUpdate(HttpServletResponse response) {
        response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        response.setContentType("application/json");
        try {
            response.getWriter().write("{\"success\":false,\"error\":\"INCOMPLETE_PHARMACY_UPDATE\"}");
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    public String search(HttpServletRequest request, HttpServletResponse response) {

        String searchStr = request.getParameter("term");

        RxPharmacyData pharmacy = new RxPharmacyData();

        List<PharmacyInfo> pharmacyList = pharmacy.searchPharmacy(searchStr);

        response.setContentType("application/json");

        try {
            objectMapper.writeValue(response.getWriter(), pharmacyList);
        } catch (IOException e) {
            MiscUtils.getLogger().error("ERROR WRITING RESPONSE ", e);
        }

        return NONE;

    }

    public String searchCity(HttpServletRequest request, HttpServletResponse response) {

        String searchStr = request.getParameter("term");

        RxPharmacyData pharmacy = new RxPharmacyData();

        response.setContentType("application/json");

        List<String> cityList = pharmacy.searchPharmacyCity(searchStr);

        try {
            objectMapper.writeValue(response.getWriter(), cityList);
        } catch (IOException e) {
            MiscUtils.getLogger().error("ERROR WRITING RESPONSE ", e);
        }

        return NONE;
    }

    public String getPharmacyInfo(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String pharmacyId = request.getParameter("pharmacyId");
        MiscUtils.getLogger().debug("pharmacyId=" + pharmacyId);
        if (pharmacyId == null) return NONE;
        RxPharmacyData pharmacyData = new RxPharmacyData();
        PharmacyInfo pharmacy = pharmacyData.getPharmacy(pharmacyId);
        HashMap<String, String> hm = new HashMap<String, String>();
        if (pharmacy != null) {
            hm.put("address", pharmacy.getAddress());
            hm.put("city", pharmacy.getCity());
            hm.put("email", pharmacy.getEmail());
            hm.put("fax", pharmacy.getFax());
            hm.put("name", pharmacy.getName());
            hm.put("phone1", pharmacy.getPhone1());
            hm.put("phone2", pharmacy.getPhone2());
            hm.put("postalCode", pharmacy.getPostalCode());
            hm.put("province", pharmacy.getProvince());
            hm.put("serviceLocationIdentifier", pharmacy.getServiceLocationIdentifier());
            hm.put("notes", pharmacy.getNotes());
            ObjectNode jsonObject = objectMapper.valueToTree(hm);

            response.setContentType("application/json");

            response.getOutputStream().write(jsonObject.toString().getBytes());
        }
        return NONE;
    }

    public String getTotalDemographicsPreferedToPharmacy(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        String pharmacyId = StringUtils.isNullOrEmpty(request.getParameter("pharmacyId")) ? "0" : request.getParameter("pharmacyId");
        RxPharmacyData pharmacyData = new RxPharmacyData();
        Long totalDemographics = pharmacyData.getTotalDemographicsPreferedToPharmacyByPharmacyId(pharmacyId);
        ObjectNode jsonObject = objectMapper.createObjectNode();
        jsonObject.put("totalDemographics", totalDemographics);
        response.getOutputStream().write(jsonObject.toString().getBytes());
        return NONE;
    }

    /**
     * Creates a new instance of RxManagePharmacyController
     */
    public RxManagePharmacyController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @FormField
    String pharmacyAction = null;
    @FormField
    String ID = null;
    @FormField
    String name = null;
    @FormField
    String address = null;
    @FormField
    String city = null;
    @FormField
    String province = null;
    @FormField
    String postalCode = null;
    @FormField
    String phone1 = null;
    @FormField
    String phone2 = null;
    @FormField
    String fax = null;
    @FormField
    String email = null;
    @FormField
    String serviceLocationIdentifier = null;
    @FormField
    String notes = null;


    /**
     * Getter for property pharmacyAction.
     *
     * @return Value of property pharmacyAction.
     */
    public String getPharmacyAction() {
        return pharmacyAction;
    }

    /**
     * Setter for property pharmacyAction.
     *
     * @param pharmacyAction New value of property pharmacyAction.
     */
    public void setPharmacyAction(String pharmacyAction) {
        this.pharmacyAction = pharmacyAction;
    }

    /**
     * Getter for property ID.
     *
     * @return Value of property ID.
     */
    public String getID() {
        return ID;
    }

    /**
     * Setter for property ID.
     *
     * @param ID New value of property ID.
     */
    public void setID(String ID) {
        this.ID = ID;
    }

    /**
     * Getter for property name.
     *
     * @return Value of property name.
     */
    public String getName() {
        return name;
    }

    /**
     * Setter for property name.
     *
     * @param name New value of property name.
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * Getter for property address.
     *
     * @return Value of property address.
     */
    public String getAddress() {
        return address;
    }

    /**
     * Setter for property address.
     *
     * @param address New value of property address.
     */
    public void setAddress(String address) {
        this.address = address;
    }

    /**
     * Getter for property city.
     *
     * @return Value of property city.
     */
    public String getCity() {
        return city;
    }

    /**
     * Setter for property city.
     *
     * @param city New value of property city.
     */
    public void setCity(String city) {
        this.city = city;
    }

    /**
     * Getter for property province.
     *
     * @return Value of property province.
     */
    public String getProvince() {
        return province;
    }

    /**
     * Setter for property province.
     *
     * @param province New value of property province.
     */
    public void setProvince(String province) {
        this.province = province;
    }

    /**
     * Getter for property postalCode.
     *
     * @return Value of property postalCode.
     */
    public String getPostalCode() {
        return postalCode;
    }

    /**
     * Setter for property postalCode.
     *
     * @param postalCode New value of property postalCode.
     */
    public void setPostalCode(String postalCode) {
        this.postalCode = postalCode;
    }

    /**
     * Getter for property phone1.
     *
     * @return Value of property phone1.
     */
    public String getPhone1() {
        return phone1;
    }

    /**
     * Setter for property phone1.
     *
     * @param phone1 New value of property phone1.
     */
    public void setPhone1(String phone1) {
        this.phone1 = phone1;
    }

    /**
     * Getter for property phone2.
     *
     * @return Value of property phone2.
     */
    public String getPhone2() {
        return phone2;
    }

    /**
     * Setter for property phone2.
     *
     * @param phone2 New value of property phone2.
     */
    public void setPhone2(String phone2) {
        this.phone2 = phone2;
    }

    /**
     * Getter for property fax.
     *
     * @return Value of property fax.
     */
    public String getFax() {
        return fax;
    }

    /**
     * Setter for property fax.
     *
     * @param fax New value of property fax.
     */
    public void setFax(String fax) {
        this.fax = fax;
    }

    /**
     * Getter for property email.
     *
     * @return Value of property email.
     */
    public String getEmail() {
        return email;
    }

    /**
     * Setter for property email.
     *
     * @param email New value of property email.
     */
    public void setEmail(String email) {
        this.email = email;
    }


    /**
     * Getter for service location identifier.
     *
     * @return Value of service location identifier.
     */
    public String getServiceLocationIdentifier() {
        return serviceLocationIdentifier;
    }

    /**
     * Setter for Service Location Identifier
     *
     * @param serviceLocationIdentifier New value
     */
    public void setServiceLocationIdentifier(String serviceLocationIdentifier) {
        this.serviceLocationIdentifier = serviceLocationIdentifier;
    }

    /**
     * Getter for property notes.
     *
     * @return Value of property notes.
     */
    public String getNotes() {
        return notes;
    }

    /**
     * Setter for property notes.
     *
     * @param notes New value of property notes.
     */
    public void setNotes(String notes) {
        this.notes = notes;
    }

}
