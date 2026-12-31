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
 * Modifications by CARLOS Contributors, 2026: rewritten from GenTa2Action.java and MSPReconcile.java.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanC12Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS00Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS21Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS22Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS23Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS25Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanC12;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS00;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS21;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS22;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS23;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS25;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Takes in a remittance of MSP: keeps its records and gives the claims of the clinic the state that they say.
 *
 * @since 2026-12-31
 */
@Service
public class TeleplanRemittanceImportService {

    private final TeleplanS21Dao summaries;
    private final TeleplanS00Dao details;
    private final TeleplanS22Dao practitioners;
    private final TeleplanS23Dao adjustments;
    private final TeleplanS25Dao messages;
    private final TeleplanC12Dao refusals;
    private final BillingmasterDAO claims;

    /** @param claims is qualified, because the context has a second one under another name */
    public TeleplanRemittanceImportService(TeleplanS21Dao summaries, TeleplanS00Dao details, TeleplanS22Dao practitioners,
                                           TeleplanS23Dao adjustments, TeleplanS25Dao messages, TeleplanC12Dao refusals,
                                           @Qualifier("billingmasterDAO") BillingmasterDAO claims) {
        this.summaries = summaries;
        this.details = details;
        this.practitioners = practitioners;
        this.adjustments = adjustments;
        this.messages = messages;
        this.refusals = refusals;
        this.claims = claims;
    }

    /**
     * Takes in all records of a file or none: a summary marks its details as known when the file is read again, so a
     * conflict that comes later has to undo the earlier payments and their archives as well.
     *
     * <p>The transaction reads what others have committed in the meantime. A summary can have been looked up before
     * another import of the same payment commits; once the claim is locked, the search for its receipt has to find it,
     * also when the other import did not have to change the state of the claim.
     *
     * @param filename the name of a file in the directory for documents
     * @return whether MSP refused claims before it processed them; these have no remittance to look at
     * @throws IOException if the file cannot be read
     * @throws TeleplanRemittanceFields.IncompleteSplitException if an earlier import stored fewer summaries of a payment
     * @throws TeleplanS23Dao.DuplicateAdjustmentException if another file had the same adjustment
     * @throws TeleplanS00Dao.DuplicateDetailException if another file had the same payment
     * @throws io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanRemittanceLocks.BusyException if another import is running
     * @throws TeleplanC12Dao.UnconfirmedRefusalException if a refusal belongs to no known submission
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    // FindSecBugs PATH_TRAVERSAL_IN: the directory is configured, and PathValidationUtils keeps the name below it.
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "the directory is configured, and PathValidationUtils keeps the name below it")
    public boolean importFile(String filename) throws IOException {
        File directory = new File(CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"));
        File file = PathValidationUtils.validatePath(filename, directory);
        try (var records = new BufferedReader(new InputStreamReader(new FileInputStream(file), Charset.defaultCharset()))) {
            // A file with summaries alone has no claim whose lock would keep a second import away.
            summaries.lockForImport(filename);
            return new Import(filename).read(records);
        }
    }

    /** The import of one file. */
    private final class Import {

        private final String filename;
        private final TeleplanRemittanceFields.Summaries known = new TeleplanRemittanceFields.Summaries();
        /**
         * The latest summary of each payee. A refusal names the payee, but no payment, and it needs its summary also when
         * the details of that one are known already.
         */
        private final Map<String, Integer> summaryOfPayee = new HashMap<>();
        private int summary;
        /** Whether the details after the current summary are new. They are read in any case, so a damaged file is noticed. */
        private boolean detailsAreNew;
        private boolean refused;

        private Import(String filename) {
            this.filename = filename;
        }

        private boolean read(BufferedReader records) throws IOException {
            String line;
            while ((line = records.readLine()) != null) {
                if (!line.isBlank()) {
                    read(line);
                }
            }
            return refused;
        }

        private void read(String line) {
            switch (line.substring(0, 3)) {
                case "S21" -> take(TeleplanRemittanceParser.summary(line));
                case "S01" -> take(TeleplanRemittanceParser.paid(line), MSPReconcile.SETTLED);
                case "S02" -> take(TeleplanRemittanceParser.explained(line), MSPReconcile.PAIDWITHEXP);
                case "S03" -> take(TeleplanRemittanceParser.explained(line), MSPReconcile.REFUSED);
                case "S04" -> take(TeleplanRemittanceParser.held(line), MSPReconcile.HELD);
                // Its claim number was given by another data centre and can also be that of a claim of the clinic
                // (Teleplan 4.8, 3.2.5).
                case "S00" -> take(TeleplanRemittanceParser.explained(line), null);
                case "S23", "S24" -> take(TeleplanRemittanceParser.adjustment(line));
                case "S25" -> take(TeleplanRemittanceParser.message(line));
                case "S22" -> take(TeleplanRemittanceParser.practitioner(line));
                case "C12" -> take(TeleplanRemittanceParser.refusal(line));
                default -> {
                    // M01 and other records say nothing about payments.
                }
            }
        }

        private void take(TeleplanS21 row) {
            // The database gives summaries of the same day in any order. Their numbers follow the order in which they
            // were stored, so a file that is read again finds the summary under which each refusal was kept.
            Integer earlier = known.nextHeader(row.getPayment(), row.getPayeeNo(),
                    () -> summaries.findByFilenamePaymentPayeeNo(filename, row.getPayment(), row.getPayeeNo())
                            .stream().map(TeleplanS21::getId).sorted().toList());
            detailsAreNew = earlier == null;
            summary = detailsAreNew ? store(row, 'N') : earlier;
            summaryOfPayee.put(row.getPayeeNo(), summary);
        }

        private int store(TeleplanS21 row, char status) {
            row.setFileName(filename);
            row.setStatus(status);
            summaries.persist(row);
            return row.getId();
        }

        /** @param state the state that the claim gets, or {@code null} if the record is about no claim of the clinic */
        private void take(TeleplanS00 row, String state) {
            if (!detailsAreNew) {
                return;
            }
            row.setS21Id(summary);
            row.setFileName(filename);
            details.importDetail(row);
            if (state != null) {
                applyState(Integer.parseInt(row.getOfficeNo()), state, row.getDataSeq());
            }
        }

        private void take(TeleplanS23 row) {
            if (detailsAreNew) {
                row.setS21Id(summary);
                row.setFileName(filename);
                adjustments.importAdjustment(row);
            }
        }

        private void take(TeleplanS25 row) {
            if (detailsAreNew) {
                row.setS21Id(summary);
                row.setFileName(filename);
                messages.persist(row);
            }
        }

        private void take(TeleplanS22 row) {
            if (detailsAreNew) {
                row.setS21Id(summary);
                row.setFileName(filename);
                practitioners.persist(row);
            }
        }

        private void take(TeleplanC12 row) {
            row.setS21Id(summaryOfPayee.computeIfAbsent(row.getPayeeNo(), _ -> summaryOfRefusals(row)));
            row.setFileName(filename);
            refusals.applyRefusal(row);
            refused = true;
        }

        /** A refusal at the start of a file, or in a file of its own, comes without a summary: it gets an empty one. */
        private int summaryOfRefusals(TeleplanC12 refusal) {
            List<TeleplanS21> earlier = summaries.findByFilenamePaymentPayeeNo(filename, "", refusal.getPayeeNo());
            if (!earlier.isEmpty()) {
                return earlier.getFirst().getId();
            }
            TeleplanS21 empty = new TeleplanS21();
            empty.setDataCentre(refusal.getDataCentre());
            empty.setDataSeq(refusal.getDataSeq());
            empty.setPayment("");
            empty.setPayeeNo(refusal.getPayeeNo());
            empty.setMspCtlNo("");
            empty.setPayeeName("");
            empty.setAmountBilled("");
            empty.setAmountPaid("");
            empty.setBalanceForward("");
            empty.setCheque("");
            empty.setNewBalance("");
            empty.setFiller("");
            return store(empty, 'D');
        }
    }

    /** A claim that is settled stays so, whatever comes after it. */
    private void applyState(int number, String state, String sequence) {
        Billingmaster claim = claims.lockForRemittance(number);
        if (claim != null && !MSPReconcile.SETTLED.equals(claim.getBillingstatus())) {
            claim.setBillingstatus(state);
            new BillingHistoryDAO().createBillingHistoryArchive(String.valueOf(number), sequence);
        }
    }
}
