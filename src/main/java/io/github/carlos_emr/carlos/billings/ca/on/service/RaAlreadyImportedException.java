/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.billings.ca.on.service;

/**
 * Thrown by {@link BillingOnRaService#importRAFile(String)} when the file being imported is a
 * copy, under another name, of a remittance advice CARLOS already holds: one of its payment-date
 * groups has the payment date, payee, total, record count and claim count of a current header
 * stored from a different file. The Ministry's names repeat and {@code DocumentUploadServlet}
 * stores a second upload as {@code name-2}, so the name alone cannot tell a copy from a new RA.
 *
 * <p>Thrown inside the service's transaction ({@code rollbackFor = Exception.class}), so every
 * header and detail the file had written is rolled back. {@code OnRaImportService} turns it into
 * the RA page's "not imported" banner, which names the stored file, the payment date and the total.
 * The message carries none of them: no file name and no patient value.</p>
 *
 * @since 2026-12-10
 */
public class RaAlreadyImportedException extends Exception {

    private static final long serialVersionUID = 1L;

    private final String storedFilename;
    private final String paymentDate;
    private final String total;

    /**
     * @param storedFilename the name the matching remittance advice was imported under
     * @param paymentDate    the matching group's payment date, {@code yyyyMMdd}
     * @param total          the matching group's total as this file states it, e.g. {@code 123.45}
     */
    public RaAlreadyImportedException(String storedFilename, String paymentDate, String total) {
        super("Remittance advice already imported from another file");
        this.storedFilename = storedFilename;
        this.paymentDate = paymentDate;
        this.total = total;
    }

    /** @return the name the matching remittance advice was imported under */
    public String getStoredFilename() {
        return storedFilename;
    }

    /** @return the matching group's payment date, {@code yyyyMMdd} */
    public String getPaymentDate() {
        return paymentDate;
    }

    /** @return the matching group's total as this file states it */
    public String getTotal() {
        return total;
    }
}
