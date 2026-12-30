/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.dao;

import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;

import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;

public interface Hl7TextMessageDao extends AbstractDao<Hl7TextMessage>, CdsExportPatientTableReadDao {

    public List<Hl7TextMessage> findByFileUploadCheckId(int id);

	public List<Hl7TextMessage> findByIds(List<Integer> ids);

    /** Encoded payload lengths for bounding the memory used to load report dates. */
    Map<Integer, Integer> findEncodedLengths(Collection<Integer> ids);

    public List<Integer> getLabResultsSince(Integer demographicNo, Date updateDate);

    public List<Hl7TextMessage> findByDemographicNo(Integer demographicNo, int offset, int limit);

    /** Only CML and OLIS require the selected message to resolve version history. */
    record VersionSource(String type, Hl7TextMessage message) { }

    /** Read one report's type and, only for a payload-dependent feed, its message in one query. */
    VersionSource findVersionSourceById(Integer id);

    /**
     * @param ids selected HL7 message ids
     * @return stored types keyed by id, omitting missing rows and never loading message payloads
     */
    Map<Integer, String> findTypesByIds(Collection<Integer> ids);
}
