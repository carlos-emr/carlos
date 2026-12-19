/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;
import java.util.Set;

import io.github.carlos_emr.carlos.commn.model.RaHeader;

public interface RaHeaderDao extends AbstractDao<RaHeader> {
    /** Hold a database-wide import lock per payment date until the current write transaction completes. */
    void lockImportPaymentDates(Set<String> paymentDates);

    List<RaHeader> findCurrentByFilenamePaymentDate(String filename, String paymentDate);

    List<RaHeader> findByFilenamePaymentDate(String filename, String paymentDate);

    /**
     * Current (not deleted, status other than {@code D}) headers of a payment date, from any
     * file, in id order. The RA import compares each against the file it is importing to
     * recognise a copy of an RA already imported under another name.
     *
     * @param paymentDate the payment date as stored, {@code yyyyMMdd}
     * @return the matching headers, oldest first; empty when there are none
     */
    List<RaHeader> findCurrentByPaymentDate(String paymentDate);

    List<RaHeader> findAllExcludeStatus(String status);

    List<RaHeader> findByHeaderDetailsAndProviderMagic(String status, String providerNo);

    List<RaHeader> findByStatusAndProviderMagic(String status, String providerNo);

    List<Object[]> findHeadersAndProvidersById(Integer id);
}
