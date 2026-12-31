/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.admin.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao;

/**
 * The RMA codes ("clinic NBR") that an Ontario bill can name for the clinic.
 *
 * @since 2026-12-31
 */
@Service
public class ClinicNumberService {

    private final ClinicNbrDao codes;

    public ClinicNumberService(ClinicNbrDao codes) {
        this.codes = codes;
    }

    /** One code as the page lists it. */
    public record ClinicNumber(int id, String value, String description) {
    }

    /** @return the codes in use, in the order of their values */
    @Transactional(readOnly = true)
    public List<ClinicNumber> inUse() {
        return codes.findAll().stream()
                .map(code -> new ClinicNumber(code.getId(), code.getNbrValue(), code.getNbrString()))
                .toList();
    }

    /** @return the number of the new row, or 0 if the code could not be stored */
    @Transactional
    public int add(String value, String description) {
        return codes.addEntry(value, description);
    }

    /**
     * Takes a code out of use. Its row stays, because older bills name the code.
     *
     * @return whether there was such a row
     */
    @Transactional
    public boolean remove(int id) {
        return codes.removeEntry(id) != 0;
    }
}
