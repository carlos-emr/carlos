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
 * Modifications by CARLOS Contributors, 2026: publish lazily loaded program maps safely across request threads.
 */
package io.github.carlos_emr.carlos.PMmodule.utility;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramAccessDAO;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramAccess;

/**
 * Caches per-program access control maps backed by an injected {@link ProgramAccessDAO}.
 */
@Component
public class ProgramAccessCache {

    private final ProgramAccessDAO programAccessDAO;
    final Map<String, Map<String, ProgramAccess>> accessMaps = new ConcurrentHashMap<>();

    /**
     * Creates a cache backed by the given program access DAO.
     *
     * @param programAccessDAO ProgramAccessDAO used to load program access lists on cache miss or refresh
     */
    @Autowired
    public ProgramAccessCache(@Qualifier("programAccessDAO") ProgramAccessDAO programAccessDAO) {
        this.programAccessDAO = programAccessDAO;
    }

    /**
     * Returns the cached access map for the given program, loading it on cache miss.
     *
     * @param programId long program identifier
     * @return Map of lowercased access type names to {@link ProgramAccess} records
     */
    public Map<String, ProgramAccess> getAccessMap(long programId) {
        Map<String, ProgramAccess> map = accessMaps.get(programId + ":AccessMap");
        if (map == null) {
            setAccessMap(programId);
            map = accessMaps.get(programId + ":AccessMap");
        }
        return map;
    }

    /**
     * Reloads and publishes the access map for the given program.
     *
     * @param programId long program identifier
     */
    public void setAccessMap(long programId) {
        List<ProgramAccess> programAccessList = programAccessDAO.getAccessListByProgramId(programId);
        Map<String, ProgramAccess> programAccessMap = convertProgramAccessListToMap(programAccessList);
        accessMaps.put(programId + ":AccessMap", programAccessMap);
    }

    private static Map<String, ProgramAccess> convertProgramAccessListToMap(List<ProgramAccess> paList) {
        Map<String, ProgramAccess> map = new HashMap<>();
        if (paList == null) {
            return map;
        }
        for (ProgramAccess pa : paList) {
            map.put(pa.getAccessType().getName().toLowerCase(), pa);
        }
        return map;
    }

}
