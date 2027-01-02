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
 * Modifications by CARLOS Contributors, 2026: rewritten from WcbFormController.java and ViewWCBController.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.wcb;

import java.util.Date;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;

/**
 * The physician's reports to WorkSafeBC. A saved report is never changed here: every save adds one.
 *
 * @since 2026-12-31
 */
@Service
public class WcbReportService {

    private static final Pattern NUMBER = Pattern.compile("[1-9]\\d{0,8}");

    private final OriginalFormTable originals;
    private final BillingmasterDAO reports;

    public WcbReportService(OriginalFormTable originals, @Qualifier("billingmasterDAO") BillingmasterDAO reports) {
        this.originals = originals;
        this.reports = reports;
    }

    /**
     * Adds a report that waits for its bill.
     *
     * @param form   WcbReportForm the submitted report answers
     * @param author String who saves it
     * @param claim  FormSubmissionGuard.Claim optional idempotency claim notified once storage starts
     * @return WCB the saved report
     * @throws io.github.carlos_emr.carlos.form.StaleFormRevisionException if an installed form keeps these reports: a second
     *         one beside its own would be sent to billing
     */
    @Transactional
    public WCB add(WcbReportForm form, String author, FormSubmissionGuard.Claim claim) {
        originals.requireWritable("wcb");
        if (claim != null) {
            claim.storageStarted();
        }
        WCB report = new WCB();
        form.fill(report);
        report.setProvider_no(author);
        report.setFormCreated(new Date());
        report.setFormEdited(new Date());
        report.setStatus("W");
        reports.saveInTransaction(report);
        return report;
    }

    /** @return the report with this number; empty as well if it is one of another patient */
    @Transactional(readOnly = true)
    public Optional<WCB> ofPatient(String number, int demographicNo) {
        return NUMBER.matcher(number).matches()
                ? Optional.ofNullable(reports.getWCBForm(number)).filter(report -> report.getDemographic_no() == demographicNo)
                : Optional.empty();
    }
}
