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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingNote.java and MSPBillingNote.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.time.Instant;
import java.util.Date;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.Misc;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingNoteDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BillingNotes;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;

/**
 * The notes of a claim in British Columbia. One goes to MSP with the claim, the other stays in the clinic.
 *
 * <p>A changed note is stored as a new one, and the newest one counts.</p>
 *
 * @since 2026-12-31
 */
@Service
public class BcClaimNoteService {

    private static final int TO_MSP = 1;
    private static final int FOR_THE_CLINIC = BillingNotes.DEFAULT_NOTE_TYPE;

    private final BillingNoteDao notes;
    private final BillingmasterDAO claims;

    /** @param claims is qualified, because the context has a second one under another name */
    public BcClaimNoteService(BillingNoteDao notes, @Qualifier("billingmasterDAO") BillingmasterDAO claims) {
        this.notes = notes;
        this.claims = claims;
    }

    /** What the clinic noted for itself; empty for a claim without a note. */
    public String forTheClinic(int claim) {
        return newest(claim, FOR_THE_CLINIC);
    }

    /** What goes to MSP with the claim; empty for a claim without a note. */
    public String toMsp(int claim) {
        return newest(claim, TO_MSP);
    }

    private String newest(int claim, int kind) {
        BillingNotes note = notes.findSingleNote(claim, kind);
        return note == null ? "" : StringUtils.defaultString(note.getNote());
    }

    /** Stores a note of the clinic with every claim of the invoice. */
    @Transactional
    public void addToInvoice(int invoice, String author, String text) {
        claims.getBillingmasterByBillingNo(invoice)
                .forEach(claim -> add(claim.getBillingmasterNo(), FOR_THE_CLINIC, author, text));
    }

    private void add(int claim, int kind, String author, String text) {
        BillingNotes note = new BillingNotes();
        note.setBillingmasterNo(claim);
        note.setProviderNo(author);
        note.setCreatedate(Date.from(Instant.now()));
        note.setNote(Misc.removeNewLine(text));
        note.setNoteType(kind);
        notes.persist(note);
    }
}
