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
package io.github.carlos_emr.carlos.integration.mcedt;

import java.io.Serializable;

import ca.ontario.health.edt.ResourceStatus;
import org.apache.commons.lang3.StringUtils;

/**
 * Which of the files that the Ministry keeps are listed, and which page of the list. An empty field leaves nothing out.
 *
 * @param serviceId the billing number whose files are listed, or {@code null} for that of the clinic
 * @since 2026-12-29
 */
public record ResourceFilterForm(String serviceId, String resourceType, ResourceStatus status, Integer pageNo)
        implements Serializable {

    public ResourceFilterForm {
        serviceId = StringUtils.trimToNull(serviceId);
        resourceType = StringUtils.trimToNull(resourceType);
        pageNo = pageNo == null || pageNo < 1 ? Integer.valueOf(1) : pageNo;
    }

    /**
     * This filter, chosen while the list of another one was shown. The page number counts within that list; a different
     * list starts at its first page.
     */
    public ResourceFilterForm chosenFrom(ResourceFilterForm shown) {
        return firstPage().equals(shown.firstPage()) ? this : firstPage();
    }

    private ResourceFilterForm firstPage() {
        return new ResourceFilterForm(serviceId, resourceType, status, 1);
    }
}
