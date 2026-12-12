/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanSequenceDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillActivityDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;

/**
 * Holds Data about a teleplan submission
 *
 * @author jay
 */
public class TeleplanSubmission {

    private BillingDao billingDao = SpringUtils.getBean(BillingDao.class);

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


    // -commit log
    // +commit billing
    // +commit billingmaster
    // +Save the File
    // +Save the HTML
    // -It would be nice to know what claims went on what submission!
    //
    //Create the file objects, two for the file and the html file
    //If would be nice 
    public void commit(String fileName, String dirToSaveFiles, String monthCode, String batchCount, String providerNo) throws Exception {
        File htmlFile = null;
        File mspFile = null;
        try {
            File directory = PathValidationUtils.validateConfiguredDirectory(dirToSaveFiles, "Teleplan output directory");
            String safeFileName = PathValidationUtils.validateGeneratedFileName(fileName);
            fileName = safeFileName;

            htmlFile = PathValidationUtils.validateGeneratedChildPath(safeFileName + ".html", directory);
            mspFile = PathValidationUtils.validateGeneratedChildPath(safeFileName, directory);
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
            throw new Exception("Could not open file " + dirToSaveFiles + fileName + " does " + dirToSaveFiles + " exist ?", e);
        }

        try {
            writeFile(mspFile);
        } catch (Exception e) {
            throw new Exception("Could not write to file " + mspFile.getAbsolutePath() + " are permissions set correctly to " + dirToSaveFiles + "  ?", e);
        }

        try {
            writeHtml(htmlFile);
        } catch (Exception e) {
            throw new Exception("Could not write to file " + htmlFile.getAbsolutePath() + " are permissions set correctly to " + dirToSaveFiles + "  ?", e);
        }

        BillActivityDAO bActDao = new BillActivityDAO();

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


        BillingmasterDAO billingmaster = SpringUtils.getBean(BillingmasterDAO.class);
        billingmaster.markListAsBilled(billingmasterToBeMarkedAsBilled);

        markListAsBilled(billingToBeMarkedAsBilled);

        TeleplanLogDAO logDAO = new TeleplanLogDAO();
        logDAO.save(logList);

        TeleplanSubmissionLinkDAO subLinkDAO = new TeleplanSubmissionLinkDAO();
        subLinkDAO.save(bActId, billingmasterToBeMarkedAsBilled);

        TeleplanSequenceDAO sequenceDAO = new TeleplanSequenceDAO();
        sequenceDAO.saveUpdateSequence(sequenceNum);
    }

    public void commitLog() {
        TeleplanLogDAO logDAO = new TeleplanLogDAO();
        logDAO.save(logList);

    }


    //NEEDS TO BE MOVED OUT OF HERE    
    private void markListAsBilled(List<String> list) {
        for (Billing b : billingDao.findSet(list)) {
            b.setStatus("B");
            billingDao.merge(b);
        }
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
