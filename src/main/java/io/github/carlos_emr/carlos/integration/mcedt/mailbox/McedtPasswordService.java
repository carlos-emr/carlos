/**
 * Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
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
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Keeps the password of the clinic's MCEDT account, encrypted. */
@Service
public class McedtPasswordService {

    private final UserPropertyDAO properties;

    public McedtPasswordService(UserPropertyDAO properties) {
        this.properties = properties;
    }

    /** Connections that are open keep the old password until {@code DelegateFactory.refreshDelegates()}. */
    @Transactional
    public void replace(String password) {
        properties.replaceMcedtPassword(UserProperty.MCEDT_PASSWORD_PREFIX + encrypted(password));
    }

    private static String encrypted(String password) {
        try {
            return EncryptionUtils.encrypt(password);
        } catch (Exception failure) {
            throw new IllegalStateException("The MCEDT password could not be encrypted", failure);
        }
    }
}
