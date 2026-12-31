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

import java.io.Serializable;
import java.math.BigInteger;
import java.util.Date;

import ca.ontario.health.edt.DetailData;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.TypeListData;
import ca.ontario.health.edt.TypeListResult;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.integration.mcedt.Functions;

/**
 * A file that the Ministry keeps, as the lists of the mailbox show it.
 *
 * @param serviceId the billing number whose file it is, or {@code null} for that of the clinic
 * @param type      the name of the file type, or its code if the name is not known
 */
public record MailboxFile(BigInteger id, String serviceId, String name, String type, ResourceStatus status,
        Date created) implements Serializable {

    /** @param types the file types of the Ministry, or {@code null} if it did not send them */
    static MailboxFile of(DetailData file, TypeListResult types, String serviceId) {
        return new MailboxFile(file.getResourceID(), serviceId, file.getDescription(),
                typeName(types, file.getResourceType()), file.getStatus(), Functions.toDate(file.getCreateTimestamp()));
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static String typeName(TypeListResult types, String code) {
        if (types != null && code != null) {
            for (TypeListData type : types.getData()) {
                if (type.getResourceType().trim().equalsIgnoreCase(code.trim())) {
                    return type.getDescriptionEn();
                }
            }
        }
        return code;
    }
}
