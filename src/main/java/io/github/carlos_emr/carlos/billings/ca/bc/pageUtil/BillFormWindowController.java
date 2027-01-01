/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 * Modifications by CARLOS Contributors, 2026: rewritten from ViewBillingCalendarPopup2Action.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The windows in which a bill form of British Columbia looks something up: days, codes and the reports for
 * WorkSafeBC of a patient. A choice goes into the form that opened the window.
 *
 * @since 2026-12-31
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
@RequiresPrivilege("_billing")
public class BillFormWindowController {

    /** How the scripts of a page may name a form or a field. */
    private static final String SCRIPT_NAME = "[A-Za-z_][A-Za-z0-9_]*";

    private final BillingmasterDAO claims;
    private final DxReferenceViewModelAssembler dxReferences;
    private final WcbFormsViewModelAssembler wcbFormsAssembler;
    private final SupportPickerViewModelAssembler supportPickers;

    /**
     * Creates the controller for BC billing lookup windows.
     *
     * @param claims            BillingmasterDAO qualified because the context has a second one under another name
     * @param dxReferences      DxReferenceViewModelAssembler used to build the diagnosis reference picker model
     * @param wcbFormsAssembler WcbFormsViewModelAssembler used to build the WorkSafeBC form list model
     * @param supportPickers    SupportPickerViewModelAssembler used to build support lookup popup models
     */
    public BillFormWindowController(@Qualifier("billingmasterDAO") BillingmasterDAO claims,
            DxReferenceViewModelAssembler dxReferences,
            WcbFormsViewModelAssembler wcbFormsAssembler,
            SupportPickerViewModelAssembler supportPickers) {
        this.claims = claims;
        this.dxReferences = dxReferences;
        this.wcbFormsAssembler = wcbFormsAssembler;
        this.supportPickers = supportPickers;
    }

    /** One month; {@code delta} is the number of months from it to the one to show. */
    @GetMapping("/billing/CA/BC/ViewBillingCalendarPopup")
    public String calendar(@RequestParam(defaultValue = "0") int year, @RequestParam(defaultValue = "0") int month,
                           @RequestParam(defaultValue = "0") int delta,
                           @RequestParam(defaultValue = "") String type,
                           @RequestParam(defaultValue = "anyThing") String returnForm,
                           @RequestParam(defaultValue = "anyname") String returnItem, Model model) {
        model.addAttribute("year", year);
        model.addAttribute("month", month);
        model.addAttribute("delta", delta);
        model.addAttribute("calendar", BcBillingCalendarPopupViewModelAssembler.assemble(
                year, month, delta, type, returnForm, returnItem));
        return "billing/CA/BC/billingCalendarPopup";
    }

    /** The diagnoses that the patient has in the chart and had on earlier bills. */
    @GetMapping("/billing/CA/BC/ViewDxReference")
    public String diagnosesOfThePatient(@RequestParam(name = "demographicNo", required = false) String demographicNo,
            Model model) {
        model.addAttribute("page", dxReferences.assemble(demographicNo));
        return "billing/CA/BC/DxReference";
    }

    /** The reports for WorkSafeBC of the patient; the bill form shows the list in itself. */
    @GetMapping("/billing/CA/BC/ViewWcbForms")
    public String wcbForms(
            @RequestParam int demographicNo,
            @RequestParam(name = "wcbid", required = false) String wcbId,
            @RequestParam(name = "billingcode", required = false) String billingCode,
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            Model model) {
        String userProviderNo = loggedInInfo == null ? "" : loggedInInfo.getLoggedInProviderNo();
        model.addAttribute("wcbForms", claims.getWCBForms(demographicNo));
        model.addAttribute("page", wcbFormsAssembler.assemble(
                demographicNo, wcbId, billingCode, userProviderNo, LocaleUtils.resolveBundleLocale(request)));
        return "billing/CA/BC/wcbForms";
    }

    @GetMapping("/billing/CA/BC/support/BillingCodes")
    public String serviceCodes(@RequestParam String form, @RequestParam String field, Model model) {
        if (!form.matches(SCRIPT_NAME) || !field.matches(SCRIPT_NAME)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        model.addAttribute("page", supportPickers.serviceCodes(form, field));
        return "billing/CA/BC/support/billingcodes";
    }

    @GetMapping("/billing/CA/BC/support/BillingFeeItem")
    public String feeItems(
            @RequestParam(required = false) String form,
            @RequestParam(required = false) String field,
            @RequestParam(required = false) String feeField,
            @RequestParam(required = false) String searchStr,
            @RequestParam(required = false) String serviceDate,
            @RequestParam(required = false) String corrections,
            Model model) {
        model.addAttribute("page", supportPickers.feeItems(form, field, feeField, searchStr, serviceDate, corrections));
        return "billing/CA/BC/support/billingfeeitem";
    }

    @GetMapping("/billing/CA/BC/support/BodyPart")
    public String bodyParts(
            @RequestParam(required = false) String form,
            @RequestParam(required = false) String field,
            @RequestParam(required = false) String searchStr,
            Model model) {
        model.addAttribute("page", supportPickers.bodyParts(form, field, searchStr));
        return "billing/CA/BC/support/bodypart";
    }

    @GetMapping("/billing/CA/BC/support/Icd9")
    public String diagnosisCodes(
            @RequestParam(required = false) String form,
            @RequestParam(required = false) String field,
            @RequestParam(required = false) String searchStr,
            Model model) {
        model.addAttribute("page", supportPickers.diagnosisCodes(form, field, searchStr));
        return "billing/CA/BC/support/icd9";
    }

    @GetMapping("/billing/CA/BC/support/NatureInjury")
    public String naturesOfInjury(
            @RequestParam(required = false) String form,
            @RequestParam(required = false) String field,
            @RequestParam(required = false) String searchStr,
            Model model) {
        model.addAttribute("page", supportPickers.naturesOfInjury(form, field, searchStr));
        return "billing/CA/BC/support/natureinjury";
    }
}
