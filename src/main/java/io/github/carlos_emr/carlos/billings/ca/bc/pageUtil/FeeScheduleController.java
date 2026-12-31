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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingAddCode2Action.java,
 * BillingEditCode2Action.java, DeletePrivateCode2Action.java, ViewBillingAddCode2Action.java,
 * ViewBillingCodeAdjust2Action.java and ViewBillingPrivateCodeAdjust2Action.java.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Date;
import java.util.Locale;
import java.util.Map;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcFeeScheduleService;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The service codes of British Columbia and their fees, for the billing administrator: "Manage Billing Codes" with the
 * codes of MSP, and "Manage Private Bill" with the private codes of the clinic, which begin with an A.
 *
 * <p>The pages need a billing right and a right of the administration. The list of private codes may be read with
 * read access to the administration of billing.</p>
 *
 * @since 2026-12-31
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
public class FeeScheduleController {

    private static final String PRIVATE = "A";
    /** A day as the page shows it; the zeros of month and day may be missing. */
    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("uuuu-M-d", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);
    private static final String LIST = "billing/CA/BC/billingCodeAdjust";
    private static final String PRIVATE_LIST = "billing/CA/BC/billingPrivateCodeAdjust";
    private static final String ADD_PAGE = "billing/CA/BC/billingAddCode";
    private static final String ADD_PRIVATE_PAGE = "billing/CA/BC/billingAddPrivateCode";
    /** Model value: the codes of a list. */
    private static final String CODES = "codes";
    /** Model value: what became of a new code. */
    private static final String MESSAGE = "returnMessage";

    private final BcFeeScheduleService schedule;
    private final SecurityInfoManager rights;

    public FeeScheduleController(BcFeeScheduleService schedule, SecurityInfoManager rights) {
        this.schedule = schedule;
        this.rights = rights;
    }

    /** @param beginning how the codes begin; without it the page shows no list */
    @GetMapping("/billing/CA/BC/ViewBillingCodeAdjust")
    @RequiresPrivilege("_billing")
    public String showCodes(@RequestParam(name = "bCode", required = false) String beginning,
            @RequestParam(defaultValue = "") String sortOrder, LoggedInInfo user, Model model) {
        requireAdministration(user, SecurityInfoManager.WRITE);
        if (beginning != null) {
            model.addAttribute(CODES, schedule.codesBeginningWith(beginning, "desc".equals(sortOrder)));
        }
        return LIST;
    }

    @GetMapping("/billing/CA/BC/ViewBillingPrivateCodeAdjust")
    @RequiresPrivilege("_billing")
    public String showPrivateCodes(LoggedInInfo user, Model model) {
        requireAdministration(user, SecurityInfoManager.READ);
        return privateCodes(model);
    }

    @GetMapping("/billing/CA/BC/ViewBillingAddCode")
    @RequiresPrivilege("_billing")
    public String showNewCode(LoggedInInfo user) {
        requireAdministration(user, SecurityInfoManager.WRITE);
        return ADD_PAGE;
    }

    @GetMapping("/billing/CA/BC/ViewBillingAddPrivateCode")
    @RequiresPrivilege("_billing")
    public String showNewPrivateCode(LoggedInInfo user) {
        requireAdministration(user, SecurityInfoManager.WRITE);
        return ADD_PRIVATE_PAGE;
    }

    /** @param codeId the fee whose code is shown with all its fees */
    @GetMapping("/billing/CA/BC/ViewBillingEditCode")
    @RequiresPrivilege("_billing")
    public String showFees(@RequestParam int codeId, LoggedInInfo user, Model model) {
        requireAdministration(user, SecurityInfoManager.WRITE);
        BillingService fee = schedule.find(codeId).orElseThrow(FeeScheduleController::notFound);
        model.addAttribute("serviceCode", fee);
        model.addAttribute("fees", schedule.feesOf(fee.getServiceCode()));
        return "billing/CA/BC/billingEditCode";
    }

    @PostMapping(value = "/billing/CA/BC/billingAddCode", params = "whereTo!=private")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String add(@ModelAttribute ServiceCodeForm form, PageMessages messages, Model model) {
        return add(form.code(), form, messages, model) ? LIST : ADD_PAGE;
    }

    @PostMapping("/billing/CA/BC/billingAddPrivateCode")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String addPrivate(@ModelAttribute ServiceCodeForm form, PageMessages messages, Model model) {
        return add(PRIVATE + form.code(), form, messages, model) ? privateCodes(model) : ADD_PRIVATE_PAGE;
    }

    /**
     * Saves one row of the page with the fees of a code.
     *
     * @param id          the number of the row on the page, for the answer
     * @param billService the first day of the fee, or empty
     * @param termDate    its last day, or empty
     */
    @PostMapping("/billing/CA/BC/billingEditCodeSave")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public void saveFee(@RequestParam int codeId, @RequestParam int id, @RequestParam(defaultValue = "") String val,
            @RequestParam(defaultValue = "") String billService, @RequestParam(defaultValue = "") String termDate,
            PageMessages messages, HttpServletResponse response) throws IOException {
        String price = val.trim();
        if (!BcFeeScheduleService.isPrice(price)) {
            JsonResponseWriter.write(response, HttpServletResponse.SC_BAD_REQUEST,
                    Map.of("error", messages.text("billing.bc.fee.invalidPrice")));
            return;
        }
        BillingService fee = schedule.change(codeId, price, day(billService), day(termDate))
                .orElseThrow(FeeScheduleController::notFound);
        JsonResponseWriter.write(response,
                new SavedFee(id, fee.getValue(), fee.getBillingserviceDate(), fee.getTerminationDate()));
    }

    /** @param code the number of the fee */
    @PostMapping("/billing/CA/BC/DeletePrivateCode")
    @RequiresPrivilege(value = {"_admin.billing", "_admin"}, level = SecurityInfoManager.WRITE)
    public String remove(@RequestParam int code) {
        schedule.remove(code);
        return "redirect:/billing/CA/BC/ViewBillingPrivateCodeAdjust";
    }

    private boolean add(String code, ServiceCodeForm form, PageMessages messages, Model model) {
        if (form.code().isEmpty()) {
            model.addAttribute(MESSAGE, messages.text("billing.bc.fee.codeMissing"));
            return false;
        }
        if (!BcFeeScheduleService.isPrice(form.value())) {
            model.addAttribute(MESSAGE, messages.text("billing.bc.fee.invalidPrice"));
            return false;
        }
        boolean added = schedule.add(code, form.desc(), form.value());
        model.addAttribute(MESSAGE, added ? "Code Added Successfully" : "Code Already in use");
        return added;
    }

    private String privateCodes(Model model) {
        model.addAttribute(CODES, schedule.codesBeginningWith(PRIVATE, false));
        return PRIVATE_LIST;
    }

    private void requireAdministration(LoggedInInfo user, String level) {
        BcBillingAdminPageAccess.requireAny(rights, user, level, "_admin.billing", "_admin");
    }

    /** @return the day, or {@code null} for an empty field; anything else that is no day is refused */
    private static Date day(String typed) {
        if (typed.isBlank()) {
            return null;
        }
        try {
            return Date.from(LocalDate.parse(typed.trim(), DAY).atStartOfDay(ZoneId.systemDefault()).toInstant());
        } catch (DateTimeParseException _) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    /** A saved row as the script of the page reads it: a day as the milliseconds of its beginning on the server. */
    private record SavedFee(int id, String value, Date billingserviceDate, Date terminationDate) {
    }
}
