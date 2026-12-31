/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.BillingDates;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BatchBillingViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BatchBillingRow;
import io.github.carlos_emr.carlos.billings.ca.on.service.BatchBillingEntryPersister;
import io.github.carlos_emr.carlos.billings.ca.on.service.BatchBillingRemovalService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BatchBillingRemovalService.RemovalRowMissingException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BatchBillingSubmissionService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BatchBillingSubmissionService.BatchRefusedException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Date;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * The batch billing page: a list of patients who are billed for the same service again and again. The user ticks entries
 * of the list to bill them for one service date, or to take them out of it.
 *
 * @since 2026-05-04
 */
@Controller
@RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
public class BatchBillingController {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final DateTimeFormatter ENTRY_CREATED = DateTimeFormatter.ofPattern("uuuu/M/d H:m:s");

    private final BatchBillingViewModelAssembler batchPage;
    private final BatchBillingSubmissionService submission;
    private final BatchBillingRemovalService removal;
    private final BatchBillingEntryPersister entries;

    public BatchBillingController(BatchBillingViewModelAssembler batchPage, BatchBillingSubmissionService submission,
                                  BatchBillingRemovalService removal, BatchBillingEntryPersister entries) {
        this.batchPage = batchPage;
        this.submission = submission;
        this.removal = removal;
        this.entries = entries;
    }

    @GetMapping(value = "/billing/CA/ON/BatchBill", params = "!method")
    public String list(@RequestParam(name = "provider_no", required = false) String provider,
                       @RequestParam(name = "service_code", required = false) String serviceCode, Model model) {
        model.addAttribute("batchModel", batchPage.list(provider, serviceCode));
        return "billing/CA/ON/batchBilling";
    }

    @PostMapping("/billing/CA/ON/BatchBillGenerate")
    public String generate(@ModelAttribute BatchBillingForm form, LoggedInInfo user, PageMessages messages, Model model) {
        List<BatchBillingRow> rows = form.rows();
        Date serviceDate;
        try {
            serviceDate = startOfDay(BillingDates.normalizeIsoDateText(form.BillDate(), "BillDate"));
        } catch (IllegalArgumentException _) {
            messages.addError("billing.batchbilling.badDate");
            return showAgain(form, model);
        }
        try {
            submission.submitAll(rows, form.clinic_view(), serviceDate, user.getLoggedInProviderNo());
        } catch (BatchRefusedException refused) {
            LOGGER.warn("Batch billing refused, {}: rows {} of {}{}", refused.reason(), refused.rowNumbers(), refused.rowCount(),
                    LogSafe.exceptionTrace(refused.getCause()));
            return showAgain(form, refused.rowNumbers(), explain(refused, messages), model);
        } catch (RuntimeException unconfirmed) {
            // The answer to a commit can be lost after the batch was billed, so the message says only that billing was not
            // confirmed. Trying again is safe: a row billed on this date is refused.
            LOGGER.error("Batch billing not confirmed{}", LogSafe.exceptionTrace(unconfirmed));
            messages.addError("billing.batchbilling.notBilled");
            return showAgain(form, model);
        }
        return backToList(form);
    }

    @PostMapping("/billing/CA/ON/BatchBillRemove")
    public String remove(@ModelAttribute BatchBillingForm form, PageMessages messages, Model model) {
        try {
            removal.removeAll(form.rows());
        } catch (RemovalRowMissingException stale) {
            LOGGER.info("Nothing removed: row {} of {} is no longer in the batch billing list", stale.rowNumber(), stale.rowCount());
            messages.addError("billing.batchbilling.rowNotInBatch");
            return showAgain(form, model);
        }
        return backToList(form);
    }

    @PostMapping("/billing/CA/ON/BatchBillAdd")
    public String add(@RequestParam("demographic_no") int demographicNo,
                      @RequestParam(name = "providers", defaultValue = "") String billingProviderNo,
                      @RequestParam(name = "xml_other1", required = false) String serviceCode,
                      @RequestParam(name = "xml_diagnostic_detail", defaultValue = "") String diagnosis,
                      @RequestParam("createdate") String created, LoggedInInfo user) {
        entries.save(demographicNo, StringUtils.trim(serviceCode), StringUtils.substringBefore(diagnosis, "|"),
                billingProviderNo.trim(), entryCreated(created), user.getLoggedInProviderNo());
        return "billing/CA/ON/batchsaved";
    }

    private static Date startOfDay(String isoDate) {
        return Date.from(LocalDate.parse(isoDate).atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    private static LocalDateTime entryCreated(String text) {
        try {
            return LocalDateTime.parse(text, ENTRY_CREATED);
        } catch (DateTimeParseException unreadable) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "createdate", unreadable);
        }
    }

    private static String backToList(BatchBillingForm form) {
        return "redirect:" + LocalAddress.of("/billing/CA/ON/BatchBill")
                .with("provider_no", form.providers()).with("service_code", form.service_code());
    }

    /**
     * Adds the message for a refused batch. It gives the number or the place of the rows, never a patient or a fee code.
     *
     * @return the key of the text beside each of the rows
     */
    private static String explain(BatchRefusedException refused, PageMessages messages) {
        int refusedRows = refused.rowNumbers().size();
        int allRows = refused.rowCount();
        return switch (refused.reason()) {
            case PATIENT_NOT_FOUND -> {
                messages.addError("billing.batchbilling.rowsNotFound", refusedRows, allRows);
                yield "billing.batchbilling.rowNotFound";
            }
            case REMOVED -> {
                messages.addError("billing.batchbilling.rowsRemoved", refusedRows, allRows);
                yield "billing.batchbilling.rowRemoved";
            }
            case ALREADY_BILLED -> {
                messages.addError("billing.batchbilling.alreadyBilled");
                messages.addError("billing.batchbilling.alreadyBilledRows", refusedRows, allRows);
                yield "billing.batchbilling.rowAlreadyBilled";
            }
            case NOT_BILLED -> {
                messages.addError("billing.batchbilling.notBilledRow", refused.rowNumbers().getFirst(), allRows);
                yield "billing.batchbilling.rowNotBilled";
            }
        };
    }

    private String showAgain(BatchBillingForm form, Model model) {
        return showAgain(form, List.of(), "", model);
    }

    /** The page with everything that the user chose, or only the messages when the list cannot be read. */
    private String showAgain(BatchBillingForm form, List<Integer> refusedRows, String refusedRowLabel, Model model) {
        try {
            model.addAttribute("batchModel", batchPage.afterRefusal(form, refusedRows, refusedRowLabel));
            return "billing/CA/ON/batchBilling";
        } catch (RuntimeException unavailable) {
            LOGGER.warn("The batch billing list cannot be shown again{}", LogSafe.exceptionTrace(unavailable));
            return "billing/CA/ON/batcherror";
        }
    }
}
