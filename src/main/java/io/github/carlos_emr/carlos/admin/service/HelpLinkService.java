/*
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
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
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

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.utility.HelpHtmlSanitizer;

/**
 * Stores what Help opens for the whole clinic: the address of a web site or a text of its own. Saving one removes the
 * other.
 *
 * @since 2026-12-29
 */
@Service
public class HelpLinkService {

    private static final String WEBSITE = "resource_baseurl";
    private static final String DETAILS = "resource_helpHtml";

    private final UserPropertyDAO properties;
    private final TransactionTemplate transaction;

    public HelpLinkService(UserPropertyDAO properties, PlatformTransactionManager transactions) {
        this.properties = properties;
        this.transaction = new TransactionTemplate(transactions);
        this.transaction.setIsolationLevel(TransactionDefinition.ISOLATION_SERIALIZABLE);
    }

    /** The stored address or the one of carlos.properties. */
    public String website() {
        UserProperty stored = properties.getProp(WEBSITE);
        return stored == null ? CarlosProperties.getInstance().getProperty("resource_base_url") : stored.getValue();
    }

    /** The clinic's text, or {@code null} when Help opens a web site. */
    public String details() {
        UserProperty stored = properties.getProp(DETAILS);
        return stored == null || properties.getProp(WEBSITE) != null
                ? null : HelpHtmlSanitizer.sanitizeForStorage(stored.getValue());
    }

    public void saveWebsite(String address) {
        store(WEBSITE, address, DETAILS);
    }

    public void saveDetails(String html) {
        store(DETAILS, html, WEBSITE);
    }

    /** One at a time: with neither of them stored, two transactions could both insert, and both would stay. */
    private synchronized void store(String property, String value, String replacedProperty) {
        transaction.executeWithoutResult(status -> {
            properties.saveProp(property, value);
            properties.delete(properties.getProp(replacedProperty));
        });
    }
}
