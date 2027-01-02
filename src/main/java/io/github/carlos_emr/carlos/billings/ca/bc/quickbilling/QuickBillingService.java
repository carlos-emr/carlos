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
 * Original author: Dennis Warren, Company Colcamex Resources, Jun 4, 2012; revised Jun 6, 2012
 * <p>
 * Modifications by CARLOS Contributors, 2026: rewritten from QuickBillingBCHandler.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.quickbilling;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingBillingManager;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingSessionBean;
import io.github.carlos_emr.carlos.billings.ca.bc.quickbilling.QuickBillingQueue.Entry;
import io.github.carlos_emr.carlos.billings.ca.bc.quickbilling.QuickBillingQueue.Header;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Puts bills on the list of quick billing and saves them. Each bill is stored on its own, so one that cannot be saved does
 * not keep back the others.
 *
 * @since 2012-06-04
 */
@Service
public class QuickBillingService {

    /** What became of a line. */
    public enum Added { ON_THE_LIST, HEADER_INCOMPLETE, PATIENT_NOT_FOUND }

    /** @param unsaved the names of the patients whose bills are still on the list because of an error */
    public record Saved(int count, List<String> unsaved) { }

    private static final Logger LOG = MiscUtils.getLogger();
    private static final DateTimeFormatter TYPED_DAY = DateTimeFormatter.ofPattern("[d-M-uuuu][ddMMuuuu]")
            .withResolverStyle(ResolverStyle.STRICT);

    private final ProviderDataDao providers;
    private final DemographicManager patients;
    private final QuickBillComposer composer;
    private final QuickBillingBCInvoicePersister invoices;

    public QuickBillingService(ProviderDataDao providers, DemographicManager patients, QuickBillComposer composer,
            QuickBillingBCInvoicePersister invoices) {
        this.providers = providers;
        this.patients = patients;
        this.composer = composer;
        this.invoices = invoices;
    }

    /**
     * Makes a bill of the line and puts it on the list.
     *
     * @throws BillingBillingManager.UnreadablePriceException if the fee list has no amount for the service
     */
    public Added add(QuickBillingQueue queue, QuickBillForm line, LoggedInInfo user) {
        Header header = queue.header().or(() -> headerOf(line)).orElse(null);
        ProviderData physician = header == null ? null : providers.findByProviderNo(header.provider());
        if (physician == null) {
            return Added.HEADER_INCOMPLETE;
        }
        Demographic patient = line.ptNumber() == null ? null : patients.getDemographic(user, line.ptNumber().toString());
        if (patient == null) {
            return Added.PATIENT_NOT_FOUND;
        }
        queue.add(header, composer.bill(header, line, patient, physician, user.getLoggedInProviderNo()));
        return Added.ON_THE_LIST;
    }

    private Optional<Header> headerOf(QuickBillForm line) {
        ProviderData physician = StringUtils.isBlank(line.provider()) ? null : providers.findByProviderNo(line.provider());
        LocalDate day = dayOf(line.visitDate());
        if (physician == null || day == null || StringUtils.isBlank(line.visitLocation())) {
            return Optional.empty();
        }
        return Optional.of(new Header(line.provider(), physician.getLastName() + ", " + physician.getFirstName(),
                line.visitLocation(), day));
    }

    private static LocalDate dayOf(String typed) {
        try {
            return LocalDate.parse(StringUtils.trimToEmpty(typed), TYPED_DAY);
        } catch (DateTimeParseException _) {
            return null;
        }
    }

    /** Saves the bills of the list. Nothing is saved while another request is saving them. */
    public Saved save(QuickBillingQueue queue) {
        List<Entry> waiting = queue.startSave().orElse(null);
        if (waiting == null) {
            return new Saved(0, List.of());
        }
        List<Entry> saved = new ArrayList<>();
        try {
            for (Entry entry : waiting) {
                if (save(entry.bill())) {
                    saved.add(entry);
                }
            }
        } finally {
            queue.endSave(saved);
        }
        return new Saved(saved.size(), waiting.stream().filter(entry -> !saved.contains(entry))
                .map(entry -> entry.bill().getPatientName()).toList());
    }

    private boolean save(BillingSessionBean bill) {
        try {
            // Both are made before anything is stored.
            Billing invoice = composer.invoice(bill);
            List<Billingmaster> claims = composer.claims(bill);
            if (claims.isEmpty()) {
                throw new IllegalStateException("The bill has no service");
            }
            invoices.saveInvoice(invoice, claims, bill.getCreator(), bill.getMessageNotes());
            return true;
        } catch (RuntimeException failure) {
            LOG.error("A bill of BC quick billing was not saved: {}", LogSafe.exceptionTrace(failure));
            return false;
        }
    }
}
