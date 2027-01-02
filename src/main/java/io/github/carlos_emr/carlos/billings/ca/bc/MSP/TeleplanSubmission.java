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


package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.LogTeleplanTxDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanSubmissionLinkDao;
import io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchPublisher;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanSequenceDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillActivityDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;

/**
 * Holds Data about a teleplan submission
 *
 * @author jay
 */
public class TeleplanSubmission {

    private String mspFileStr = null;
    private String mspHtmlStr = null;
    private int sequenceNum = 0;
    private ArrayList<String> billingToBeMarkedAsBilled = null;
    private ArrayList billingmasterToBeMarkedAsBilled = null;
    private BigDecimal bigTotal = null;
    private ArrayList logList = null;
    private int totalClaims = 0;
    private final java.util.Set<String> mspPractitioners;
    private final java.util.Set<String> htmlPractitioners;


    /**
     * Creates a new instance of TeleplanSubmission
     */
    public TeleplanSubmission() {
        mspPractitioners = java.util.Set.of();
        htmlPractitioners = java.util.Set.of();
    }

    public TeleplanSubmission(String mspFileStr, String mspHtmlStr, int sequenceNum,
                              ArrayList<String> billingToBeMarkedAsBilled, ArrayList billingmasterToBeMarkedAsBilled, BigDecimal bigTotal, ArrayList logList, int totalClaims) {
        this(mspFileStr, mspHtmlStr, sequenceNum, billingToBeMarkedAsBilled, billingmasterToBeMarkedAsBilled,
                bigTotal, logList, totalClaims, java.util.Set.of(), java.util.Set.of());
    }

    /**
     * Creates a submission that records which practitioners each published file covers.
     *
     * @param mspPractitioners Set the practitioner numbers of the claim lines in the MSP file
     * @param htmlPractitioners Set the practitioner numbers the HTML report shows: the claim lines'
     *                          and each contributing provider section's
     */
    TeleplanSubmission(String mspFileStr, String mspHtmlStr, int sequenceNum,
                       ArrayList<String> billingToBeMarkedAsBilled, ArrayList billingmasterToBeMarkedAsBilled,
                       BigDecimal bigTotal, ArrayList logList, int totalClaims,
                       java.util.Set<String> mspPractitioners, java.util.Set<String> htmlPractitioners) {
        this.mspFileStr = mspFileStr;
        this.mspHtmlStr = mspHtmlStr;
        this.sequenceNum = sequenceNum;
        this.billingToBeMarkedAsBilled = billingToBeMarkedAsBilled;
        this.billingmasterToBeMarkedAsBilled = billingmasterToBeMarkedAsBilled;
        this.bigTotal = bigTotal;
        this.logList = logList;
        this.totalClaims = totalClaims;
        this.mspPractitioners = new java.util.LinkedHashSet<>(mspPractitioners);
        this.htmlPractitioners = new java.util.LinkedHashSet<>(htmlPractitioners);
    }

    /**
     * Returns every practitioner number the published files will cover: the MSP file's claim-line
     * practitioners and the HTML report's provider sections. A blank practitioner is kept as
     * {@code null}, so a scope check sees it and refuses it unless the caller is unrestricted.
     *
     * @return {@code Set<String>} an unmodifiable view of the covered practitioner numbers
     * @since 2026-12-07
     */
    public java.util.Set<String> getCoveredPractitioners() {
        java.util.Set<String> covered = new java.util.LinkedHashSet<>(htmlPractitioners);
        covered.addAll(mspPractitioners);
        return java.util.Collections.unmodifiableSet(covered);
    }


    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append("msp file content\n");
        sb.append(this.getMspFile());
        sb.append("\n");
        sb.append("html file content\n");
        sb.append(this.getHtmlFile());
        sb.append("\n");
        sb.append("billing to be marked\n");
        sb.append(billingIdsCsv(this.billingToBeMarkedAsBilled));
        sb.append("\n");
        sb.append("billingmaster");
        sb.append(billingIdsCsv(this.billingmasterToBeMarkedAsBilled));
        sb.append("\n");
        sb.append("Ending Seq: " + sequenceNum + " total Claims: " + this.getNumClaims() + " BigTotal: " + this.getBigTotal() + " # in Log: " + this.logList.size());
        return sb.toString();
    }

    /** Preserves the legacy CSV contract, including null elements and String-only casts. */
    private static String billingIdsCsv(List<?> ids) {
        return ids == null ? "" : String.join(",", ids.stream().map(String.class::cast).toList());
    }

    public String getHtmlFile() {
        return mspHtmlStr;
    }

    public String getMspFile() {
        return mspFileStr;
    }

    public int getNumClaims() {
        return totalClaims;
    }

    public BigDecimal getBigTotal() {
        return bigTotal;
    }


    /**
     * DAOs used to persist a prepared Teleplan batch inside the publisher transaction.
     *
     * @param billActivityDao BillActivityDao persists the batch activity record
     * @param billingmasterDao BillingmasterDAO marks claims and invoices as billed
     * @param logTeleplanTxDao LogTeleplanTxDao persists transmission log entries
     * @param teleplanSubmissionLinkDao TeleplanSubmissionLinkDao persists activity-to-claim links
     * @param propertyDao PropertyDao updates the Teleplan sequence property
     */
    public record BatchDaos(
            BillActivityDao billActivityDao,
            BillingmasterDAO billingmasterDao,
            LogTeleplanTxDao logTeleplanTxDao,
            TeleplanSubmissionLinkDao teleplanSubmissionLinkDao,
            PropertyDao propertyDao) {
    }

    /** Called by the publisher while the source rows are locked. */
    public TeleplanBatchPublisher.Batch prepareBatch(String fileName, String monthCode, String batchCount,
            String providerNo, BatchDaos daos) {
        String name = PathValidationUtils.validateGeneratedFileName(fileName);
        return new TeleplanBatchPublisher.Batch(name, mspFileStr, mspHtmlStr,
                () -> recordBatch(name, monthCode, batchCount, providerNo, daos));
    }

    private int recordBatch(String fileName, String monthCode, String batchCount, String providerNo, BatchDaos daos) {
        BillActivityDAO bActDao = new BillActivityDAO(daos.billActivityDao());

        int bActId = bActDao.saveBillactivity(monthCode, batchCount,
                fileName + ".html",
                fileName,
                providerNo,
                mspPractitioners,
                htmlPractitioners,
                this.getHtmlFile(),
                this.getMspFile(),
                new Date(),
                this.getNumClaims(),
                this.getBigTotal().toString());


        BillingmasterDAO billingmaster = daos.billingmasterDao();
        for (Object id : billingmasterToBeMarkedAsBilled) {
            billingmaster.markBcMasterBilled(Integer.parseInt((String) id));
        }
        for (String id : billingToBeMarkedAsBilled) {
            billingmaster.markBcBillBilled(Integer.parseInt(id));
        }

        TeleplanLogDAO logDAO = new TeleplanLogDAO(daos.logTeleplanTxDao());
        logDAO.save(logList);

        TeleplanSubmissionLinkDAO subLinkDAO = new TeleplanSubmissionLinkDAO(daos.teleplanSubmissionLinkDao());
        subLinkDAO.save(bActId, billingmasterToBeMarkedAsBilled);

        TeleplanSequenceDAO sequenceDAO = new TeleplanSequenceDAO(daos.propertyDao());
        sequenceDAO.saveUpdateSequence(sequenceNum);
        return bActId;
    }

    /**
     * Persists only the transmission log entries collected for this submission.
     *
     * @param logTeleplanTxDao LogTeleplanTxDao used to persist transmission log rows
     */
    public void commitLog(LogTeleplanTxDao logTeleplanTxDao) {
        TeleplanLogDAO logDAO = new TeleplanLogDAO(logTeleplanTxDao);
        logDAO.save(logList);

    }


    public void writeFile(String fileName, File home_dir) throws Exception {
        File file = PathValidationUtils.validateGeneratedChildPath(PathValidationUtils.validateGeneratedFileName(fileName), home_dir);
        write(file, mspFileStr);
    }

    public void writeHtml(String fileName, File home_dir) throws Exception {
        File file = PathValidationUtils.validateGeneratedChildPath(PathValidationUtils.validateGeneratedFileName(fileName), home_dir);
        write(file, mspHtmlStr);
    }

    public void writeFile(File file) throws Exception {
        write(file, mspFileStr);
    }

    public void writeHtml(File file) throws Exception {
        write(file, mspHtmlStr);
    }

    private void write(File file, String fileValue) throws Exception {
        File validatedFile = PathValidationUtils.resolveTrustedPath(file);
        // A failed flush or close must stop commit before the invoices are marked billed.
        try (FileOutputStream out = new FileOutputStream(validatedFile);
                BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(out, java.nio.charset.Charset.defaultCharset()))) {
            writer.write(fileValue);
            // The wire formatter already supplied the final CR. Complete it with exactly one LF.
            writer.write(fileValue.endsWith("\r") ? "\n" : System.lineSeparator());
        }
    }


}
