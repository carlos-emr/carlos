/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
package io.github.carlos_emr.carlos.scratch;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.ScratchPadDao;
import io.github.carlos_emr.carlos.commn.model.ScratchPad;

/**
 * Stores the versions of a provider's scratch pad.
 *
 * @since 2026-12-31
 */
@Service
public class ScratchPadService {

    private final ScratchPadDao versions;

    public ScratchPadService(ScratchPadDao versions) {
        this.versions = versions;
    }

    /** Stores the text as a new version, but only if {@code current} is still the newest one. */
    @Transactional
    public ScratchPadDao.SaveResult save(String providerNo, int current, String text) {
        return versions.saveIfCurrent(providerNo, current, text);
    }

    /**
     * Takes a version out of the list. Its text stays in the database.
     *
     * @return the version, or null if the provider has none with this number; then nothing is written
     */
    @Transactional
    public ScratchPad hide(String providerNo, int number) {
        ScratchPad version = versions.find(number);
        if (version == null || !providerNo.equals(version.getProviderNo())) {
            return null;
        }
        version.setStatus(false);
        versions.merge(version);
        return version;
    }
}
