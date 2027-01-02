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
package io.github.carlos_emr.carlos.providers.data;

import io.github.carlos_emr.carlos.commn.dao.ProviderExtDao;
import io.github.carlos_emr.carlos.provider.service.ProviderTextSignatureService;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Gives pages that create their own objects the text signature of a provider.
 * Other code takes {@link ProviderTextSignatureService} in its constructor.
 *
 * <p>Callers are responsible for authorization before accessing provider data.</p>
 *
 * @since 2026-09-17
 */
public class ProSignatureData {

    private final ProviderTextSignatureService signatures =
            new ProviderTextSignatureService(SpringUtils.getBean(ProviderExtDao.class));

    /** @return whether the provider has a text signature, also one that is empty on purpose */
    public boolean hasSignature(String providerNo) {
        return signatures.find(providerNo) != null;
    }

    /** @return the stored text, or an empty string if there is none */
    public String getSignature(String providerNo) {
        String signature = signatures.find(providerNo);
        return signature == null ? "" : signature;
    }
}
