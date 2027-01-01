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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingInvoice2Action.java.
 */

package io.github.carlos_emr.carlos.commn.service;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnInvoiceTotalsService;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.util.ConcatPDF;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Makes the PDF of one invoice or of several. It is whole or there is none: a list in which one of the chosen invoices is
 * missing would look like a complete print.
 *
 * @since 2026-12-31
 */
@Service
public class BillingInvoicePdfService {

    private static final byte[] PDF = "%PDF".getBytes(StandardCharsets.US_ASCII);

    private final BillingONCHeader1Dao billingONCHeader1Dao;
    private final BillingONExtDao billingONExtDao;
    private final ProviderDao providerDao;
    private final ClinicDAO clinicDao;
    private final BillingOnInvoiceTotalsService billingOnInvoiceTotalsService;
    private final EFormValueDao eFormValueDao;

    /**
     * Creates a billing invoice PDF service with the dependencies needed by {@link PdfRecordPrinter}.
     *
     * @param billingONCHeader1Dao BillingONCHeader1Dao invoice header DAO
     * @param billingONExtDao BillingONExtDao invoice extension DAO
     * @param providerDao ProviderDao provider DAO
     * @param clinicDao ClinicDAO clinic DAO
     * @param billingOnInvoiceTotalsService BillingOnInvoiceTotalsService invoice totals service
     * @param eFormValueDao EFormValueDao eForm value DAO
     */
    public BillingInvoicePdfService(BillingONCHeader1Dao billingONCHeader1Dao,
                                    BillingONExtDao billingONExtDao,
                                    ProviderDao providerDao,
                                    ClinicDAO clinicDao,
                                    BillingOnInvoiceTotalsService billingOnInvoiceTotalsService,
                                    EFormValueDao eFormValueDao) {
        this.billingONCHeader1Dao = billingONCHeader1Dao;
        this.billingONExtDao = billingONExtDao;
        this.providerDao = providerDao;
        this.clinicDao = clinicDao;
        this.billingOnInvoiceTotalsService = billingOnInvoiceTotalsService;
        this.eFormValueDao = eFormValueDao;
    }

    /**
     * @throws IllegalStateException if the invoice cannot be printed
     * @throws PdfRecordPrinter.InvoiceNotFoundException if the invoice does not exist
     */
    public byte[] invoice(int number, Locale locale) {
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        // The printer logs a failure of the template and returns, with nothing or something else than a PDF written.
        new PdfRecordPrinter(pdf, billingONCHeader1Dao, billingONExtDao, providerDao, clinicDao,
                billingOnInvoiceTotalsService, eFormValueDao).printBillingInvoice(number, locale);
        return checked(pdf);
    }

    /**
     * Also keeps a copy of each invoice in the directory INVOICE_DIR.
     *
     * @throws IllegalStateException if one of the invoices cannot be printed
     * @throws PdfRecordPrinter.InvoiceNotFoundException if one of the invoices does not exist
     */
    // FindSecBugs PATH_TRAVERSAL_IN: the directory is configured, the name is made of a number and the time.
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "the directory is configured, the name is made of a number and the time")
    public byte[] invoices(List<Integer> numbers, Locale locale) throws IOException {
        List<byte[]> rendered = new ArrayList<>(numbers.size());
        for (int number : numbers) {
            rendered.add(invoice(number, locale));
        }
        String directory = CarlosProperties.getInstance().getProperty("INVOICE_DIR");
        List<Object> copies = new ArrayList<>(numbers.size());
        for (int i = 0; i < numbers.size(); i++) {
            File copy = PathValidationUtils.resolveTrustedPath(
                    new File(directory + "/BillingInvoice" + numbers.get(i) + "_" + now() + ".pdf"));
            Files.write(copy.toPath(), rendered.get(i));
            copies.add(copy.getPath());
        }
        ByteArrayOutputStream merged = new ByteArrayOutputStream();
        ConcatPDF.concatRequired(copies, merged);
        return checked(merged);
    }

    /** @return the time as it stands in the names of the files */
    public static String now() {
        return UtilDateUtilities.getToday("yyyy-MM-dd.hh.mm.ss");
    }

    private static byte[] checked(ByteArrayOutputStream pdf) {
        byte[] bytes = pdf.toByteArray();
        if (bytes.length < PDF.length || !Arrays.equals(bytes, 0, PDF.length, PDF, 0, PDF.length)) {
            throw new IllegalStateException("No PDF was made of an invoice");
        }
        return bytes;
    }
}
