/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.dxresearch.service;

import io.github.carlos_emr.carlos.commn.dao.DxDao;
import io.github.carlos_emr.carlos.commn.model.DxAssociation;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The list of associations of chart issues with diagnoses, which the whole clinic shares. Taking stored associations
 * away leaves an audit entry, in the transaction of the change.
 *
 * @since 2026-12-29
 */
@Service
public class DxAssociationService {

    /** What the audit log calls the list. */
    private static final String AUDITED = "DxAssociation";

    private final DxDao dxDao;

    public DxAssociationService(@Qualifier("dxDaoImpl") DxDao dxDao) {
        this.dxDao = dxDao;
    }

    /**
     * Reads a line of titles and then one association from each line: the code system and the code of the issue, the
     * code system and the code of the diagnosis. Lines of any other length are left out.
     *
     * @param replace whether the file takes the place of the stored associations; otherwise it is added to them
     * @return how many associations were stored; a file without any changes nothing
     */
    @Transactional
    public int importFrom(LoggedInInfo user, InputStream csv, boolean replace) throws IOException {
        List<CSVRecord> associations;
        try (CSVParser lines = CSVParser.parse(csv, StandardCharsets.UTF_8, CSVFormat.EXCEL)) {
            associations = lines.stream().skip(1).filter(line -> line.size() == 4).toList();
        }
        if (associations.isEmpty()) {
            return 0;
        }
        int removed = replace ? dxDao.removeAssociations() : 0;
        for (CSVRecord line : associations) {
            DxAssociation association = new DxAssociation();
            association.setCodeType(line.get(0));
            association.setCode(line.get(1));
            association.setDxCodeType(line.get(2));
            association.setDxCode(line.get(3));
            dxDao.persist(association);
        }
        if (replace) {
            LogAction.addLogStrict(user, LogConst.UPDATE, AUDITED, null, null,
                    "replace removed=" + removed + " imported=" + associations.size());
        }
        return associations.size();
    }

    /** @return how many associations were removed */
    @Transactional
    public int clear(LoggedInInfo user) {
        int removed = dxDao.removeAssociations();
        LogAction.addLogStrict(user, LogConst.DELETE, AUDITED, null, null, "clear removed=" + removed);
        return removed;
    }
}
