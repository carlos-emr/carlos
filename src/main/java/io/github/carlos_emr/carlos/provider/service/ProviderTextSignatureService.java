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
package io.github.carlos_emr.carlos.provider.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.casemgmt.model.ProviderExt;
import io.github.carlos_emr.carlos.commn.dao.ProviderExtDao;

/**
 * The text with which a provider signs notes and prescriptions, instead of the name of the login.
 *
 * @since 2026-12-31
 */
@Service
public class ProviderTextSignatureService {

    private final ProviderExtDao texts;

    public ProviderTextSignatureService(ProviderExtDao texts) {
        this.texts = texts;
    }

    /** @return the text, which can be empty on purpose, or {@code null} if the provider has none */
    public String find(String providerNo) {
        ProviderExt stored = texts.find(providerNo);
        return stored == null ? null : stored.getSignature();
    }

    /**
     * Replaces the text.
     *
     * @param signature the new text, {@code null} for none; {@link ProviderExt#signatureFits} says whether it is too long
     */
    @Transactional
    public void save(String providerNo, String signature) {
        if (!ProviderExt.signatureFits(signature)) {
            throw new IllegalArgumentException("The signature is too long");
        }
        ProviderExt stored = texts.find(providerNo);
        if (stored == null) {
            ProviderExt created = new ProviderExt();
            created.setProviderNo(providerNo);
            created.setSignature(signature);
            texts.persist(created);
        } else {
            stored.setSignature(signature);
            texts.merge(stored);
        }
    }
}
