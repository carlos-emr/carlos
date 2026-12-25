/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * <p>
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.PMmodule.dao;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.logging.log4j.Logger;
import org.hibernate.Hibernate;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramTeam;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.ReferenceDataCacheSupport;
import io.github.carlos_emr.carlos.dao.AbstractJpaDao;
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.utility.JpqlQueryHelper;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.transaction.annotation.Transactional;

@Transactional
public class ProgramProviderDAOImpl extends AbstractJpaDao implements ProgramProviderDAO {

    private static final String BY_PROVIDER_PROGRAM_PREFIX = "pp:";
    private static final String DOMAIN_PREFIX = "domain:";
    private static final String ACTIVE_DOMAIN_PREFIX = "activeDomain:";
    private static final String DOMAIN_BY_FACILITY_PREFIX = "domainFac:";
    private static final String IN_DOMAIN_PREFIX = "inDomain:";

    private Logger log = MiscUtils.getLogger();

    private CacheManager cacheManager;

    private record SecroleSnapshot(Long id, String roleName, String description) {
        static SecroleSnapshot from(Secrole role) {
            if (role == null || !Hibernate.isInitialized(role)) {
                return null;
            }
            Secrole unproxied = Hibernate.unproxy(role, Secrole.class);
            return new SecroleSnapshot(unproxied.getId(), unproxied.getRoleName(), unproxied.getDescription());
        }

        Secrole toDetached() {
            Secrole role = new Secrole();
            role.setId(id);
            role.setRoleName(roleName);
            role.setDescription(description);
            return role;
        }
    }

    private record ProgramTeamSnapshot(Integer id, String name, Integer programId) {
        static ProgramTeamSnapshot from(ProgramTeam team) {
            if (team == null) {
                return null;
            }
            ProgramTeam unproxied = Hibernate.unproxy(team, ProgramTeam.class);
            return new ProgramTeamSnapshot(unproxied.getId(), unproxied.getName(), unproxied.getProgramId());
        }

        ProgramTeam toDetached() {
            ProgramTeam team = new ProgramTeam();
            team.setId(id);
            team.setName(name);
            team.setProgramId(programId);
            return team;
        }
    }

    private record ProgramProviderSnapshot(
            Long id,
            Long programId,
            String providerNo,
            Long roleId,
            String programName,
            SecroleSnapshot role,
            Provider provider,
            Program program,
            List<ProgramTeamSnapshot> teams) {

        static ProgramProviderSnapshot from(ProgramProvider source) {
            ProgramProvider unproxied = Hibernate.unproxy(source, ProgramProvider.class);
            SecroleSnapshot roleSnapshot = SecroleSnapshot.from(unproxied.getRole());
            Provider providerCopy = (unproxied.getProvider() != null && Hibernate.isInitialized(unproxied.getProvider()))
                    ? Provider.copyOf(unproxied.getProvider()) : null;
            Program programCopy = (unproxied.getProgram() != null && Hibernate.isInitialized(unproxied.getProgram()))
                    ? Program.copyOf(unproxied.getProgram()) : null;
            List<ProgramTeamSnapshot> teamSnapshots = null;
            Set<ProgramTeam> sourceTeams = unproxied.getTeams();
            if (sourceTeams != null && Hibernate.isInitialized(sourceTeams)) {
                List<ProgramTeamSnapshot> list = new ArrayList<>(sourceTeams.size());
                for (ProgramTeam team : sourceTeams) {
                    ProgramTeamSnapshot teamSnap = ProgramTeamSnapshot.from(team);
                    if (teamSnap != null) {
                        list.add(teamSnap);
                    }
                }
                teamSnapshots = List.copyOf(list);
            }
            return new ProgramProviderSnapshot(
                    unproxied.getId(),
                    unproxied.getProgramId(),
                    unproxied.getProviderNo(),
                    unproxied.getRoleId(),
                    unproxied.getProgramName(),
                    roleSnapshot,
                    providerCopy,
                    programCopy,
                    teamSnapshots);
        }

        ProgramProvider toDetached() {
            ProgramProvider copy = new ProgramProvider();
            copy.setId(id);
            copy.setProgramId(programId);
            copy.setProviderNo(providerNo);
            copy.setRoleId(roleId);
            copy.setProgramName(programName);
            copy.setRole(role == null ? null : role.toDetached());
            copy.setProvider(Provider.copyOf(provider));
            copy.setProgram(Program.copyOf(program));
            if (teams != null) {
                Set<ProgramTeam> teamSet = new LinkedHashSet<>(teams.size());
                for (ProgramTeamSnapshot team : teams) {
                    teamSet.add(team.toDetached());
                }
                copy.setTeams(teamSet);
            }
            return copy;
        }
    }

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    private Cache cacheForRead() {
        if (!ReferenceDataCacheSupport.isCacheableReadContext()) {
            return null;
        }
        return ReferenceDataCacheSupport.resolveCache(cacheManager, CacheConfig.PROGRAM_PROVIDERS);
    }

    private static List<ProgramProviderSnapshot> toSnapshots(List<ProgramProvider> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<ProgramProviderSnapshot> snapshots = new ArrayList<>(rows.size());
        for (ProgramProvider row : rows) {
            if (row != null) {
                snapshots.add(ProgramProviderSnapshot.from(row));
            }
        }
        return List.copyOf(snapshots);
    }

    private static List<ProgramProvider> materializeSnapshots(List<ProgramProviderSnapshot> snapshots) {
        List<ProgramProvider> copies = new ArrayList<>(snapshots.size());
        for (ProgramProviderSnapshot snapshot : snapshots) {
            copies.add(snapshot.toDetached());
        }
        return copies;
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true)
    @Override
    public List<ProgramProvider> getProgramProviderByProviderProgramId(String providerNo, Long programId) {
        Cache cache = cacheForRead();
        if (cache != null) {
            String key = BY_PROVIDER_PROGRAM_PREFIX + providerNo + ":" + programId;
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null && wrapper.get() != null) {
                return materializeSnapshots((List<ProgramProviderSnapshot>) wrapper.get());
            }
            long gen = ReferenceDataCacheSupport.captureGeneration(cache);
            String q = "select pp from ProgramProvider pp where pp.programId=?1 and pp.providerNo=?2";
            List<ProgramProvider> results = (List<ProgramProvider>) JpqlQueryHelper.find(entityManager(), q, programId, providerNo);
            if (results != null) {
                List<ProgramProviderSnapshot> snapshots = toSnapshots(results);
                ReferenceDataCacheSupport.putIfUnchanged(cache, key, snapshots, gen);
                return materializeSnapshots(snapshots);
            }
            return results;
        }

        String q = "select pp from ProgramProvider pp where pp.programId=?1 and pp.providerNo=?2";
        return (List<ProgramProvider>) JpqlQueryHelper.find(entityManager(), q, programId, providerNo);
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<ProgramProvider> getAllProgramProviders() {
        return (List<ProgramProvider>) JpqlQueryHelper.find(entityManager(), "FROM ProgramProvider");
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<ProgramProvider> getProgramProviderByProviderNo(String providerNo) {
        String q = "select pp from ProgramProvider pp where pp.providerNo=?1";
        return (List<ProgramProvider>) JpqlQueryHelper.find(entityManager(), q, providerNo);
    }

    @Override
    public List<ProgramProvider> getProgramProviders(Long programId) {
        if (programId == null || programId.intValue() < 0) {
            throw new IllegalArgumentException();
        }

        @SuppressWarnings("unchecked")
        List<ProgramProvider> results = (List<ProgramProvider>) JpqlQueryHelper.find(entityManager(),
                "from ProgramProvider pp where pp.programId = ?1", programId);

        if (log.isDebugEnabled()) {
            log.debug("getProgramProviders: programId=" + programId + ",# of results=" + results.size());
        }
        return results;
    }

    @Override
    public List<ProgramProvider> getProgramProvidersByProvider(String providerNo) {
        if (providerNo == null) {
            throw new IllegalArgumentException();
        }

        String sSQL = "from ProgramProvider pp where pp.providerNo = ?1";
        List<ProgramProvider> results = (List<ProgramProvider>) JpqlQueryHelper.find(entityManager(), sSQL, providerNo);

        if (log.isDebugEnabled()) {
            log.debug("getProgramProvidersByProvider: providerNo=" + providerNo + ",# of results=" + results.size());
        }
        return results;
    }

    @Override
    public List getProgramProvidersByProviderAndFacility(String providerNo, Integer facilityId) {
        if (providerNo == null) {
            throw new IllegalArgumentException();
        }

        String hql = "from ProgramProvider pp where pp.providerNo = :providerNo and pp.programId in (select s.id from Program s where s.facilityId = :facilityId or s.facilityId is null)";
        Map<String, Object> params = new HashMap<>();
        params.put("providerNo", providerNo);
        params.put("facilityId", facilityId);
        List results = JpqlQueryHelper.find(entityManager(), hql, params);

        if (log.isDebugEnabled()) {
            log.debug("getProgramProvidersByProviderAndFacility: providerNo=" + providerNo + ",# of results="
                    + results.size());
        }
        return results;
    }

    @Override
    public ProgramProvider getProgramProvider(Long id) {
        if (id == null || id.intValue() < 0) {
            throw new IllegalArgumentException();
        }

        ProgramProvider result = entityManager().find(ProgramProvider.class, id);

        if (log.isDebugEnabled()) {
            log.debug("getProgramProvider: id=" + id + ",found=" + (result != null));
        }

        return result;
    }

    public ProgramProvider getProgramProvider(String providerNo, Long programId, Long roleId) {
        if (providerNo == null) {
            throw new IllegalArgumentException();
        }
        if (programId == null || programId.intValue() <= 0) {
            throw new IllegalArgumentException();
        }

        if (roleId == null || roleId.intValue() < 0) {
            throw new IllegalArgumentException();
        }


        ProgramProvider result = null;
        String queryStr = "from ProgramProvider pp where pp.providerNo = ?1 and pp.programId = ?2 and pp.roleId = ?3";
        List results = JpqlQueryHelper.find(entityManager(), queryStr, providerNo, programId, roleId);

        if (!results.isEmpty()) {
            result = (ProgramProvider) results.get(0);
        }

        if (log.isDebugEnabled()) {
            log.debug("getProgramProvider: providerNo=" + providerNo + ",programId=" + programId + ",roleId=" + roleId + ",found="
                    + (result != null));
        }

        return result;

    }

    @Override
    public ProgramProvider getProgramProvider(String providerNo, Long programId) {
        if (providerNo == null) {
            throw new IllegalArgumentException();
        }
        if (programId == null || programId.intValue() <= 0) {
            throw new IllegalArgumentException();
        }

        ProgramProvider result = null;
        String sSQL = "from ProgramProvider pp where pp.providerNo = ?1 and pp.programId = ?2";
        List results = JpqlQueryHelper.find(entityManager(), sSQL, providerNo, programId);
        if (!results.isEmpty()) {
            result = (ProgramProvider) results.get(0);
        }

        if (log.isDebugEnabled()) {
            log.debug("getProgramProvider: providerNo=" + providerNo + ",programId=" + programId + ",found="
                    + (result != null));
        }

        return result;
    }

    @CacheEvict(value = CacheConfig.PROGRAM_PROVIDERS, allEntries = true)
    @Override
    @Transactional(readOnly = false)
    public void saveProgramProvider(ProgramProvider pp) {
        if (pp == null) {
            throw new IllegalArgumentException();
        }

        entityManager().merge(pp);
        ReferenceDataCacheSupport.clearCaches(cacheManager, CacheConfig.PROGRAM_PROVIDERS);

        if (log.isDebugEnabled()) {
            log.debug("saveProgramProvider: id=" + pp.getId());
        }

    }

    @CacheEvict(value = CacheConfig.PROGRAM_PROVIDERS, allEntries = true)
    @Override
    public void deleteProgramProvider(Long id) {
        if (id == null || id.intValue() < 0) {
            throw new IllegalArgumentException();
        }

        ProgramProvider pp = getProgramProvider(id);
        if (pp != null) {
            entityManager().remove(pp);
            ReferenceDataCacheSupport.clearCaches(cacheManager, CacheConfig.PROGRAM_PROVIDERS);
        }

        if (log.isDebugEnabled()) {
            log.debug("deleteProgramProvider id=" + id);
        }
    }

    @CacheEvict(value = CacheConfig.PROGRAM_PROVIDERS, allEntries = true)
    @Override
    public void deleteProgramProviderByProgramId(Long programId) {
        if (programId == null || programId.intValue() <= 0) {
            throw new IllegalArgumentException();
        }

        List o = getProgramProviders(programId);
        if (o != null) {
            Iterator it = o.iterator();
            while (it.hasNext()) {
                ProgramProvider pp = (ProgramProvider) it.next();
                entityManager().remove(pp);
            }
            ReferenceDataCacheSupport.clearCaches(cacheManager, CacheConfig.PROGRAM_PROVIDERS);
        }

        if (log.isDebugEnabled()) {
            log.debug("deleteProgramProvider programId=" + programId);
        }
    }

    @Override
    public List<ProgramProvider> getProgramProvidersInTeam(Integer programId, Integer teamId) {
        if (programId == null || programId <= 0) {
            throw new IllegalArgumentException();
        }
        if (teamId == null || teamId <= 0) {
            throw new IllegalArgumentException();
        }
        Long pId = programId.longValue();

        String sSQL = "select pp from ProgramProvider pp left join pp.teams as team where pp.programId = ?1 and team.id = ?2";
        List<ProgramProvider> results = (List<ProgramProvider>) JpqlQueryHelper.find(entityManager(), sSQL, pId, teamId);

        if (log.isDebugEnabled()) {
            log.debug("getProgramProvidersInTeam: programId=" + programId + ",teamId=" + teamId + ",# of results="
                    + results.size());
        }

        return results;
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true)
    @Override
    public List<ProgramProvider> getProgramDomain(String providerNo) {
        if (providerNo == null) {
            throw new IllegalArgumentException();
        }

        Cache cache = cacheForRead();
        if (cache != null) {
            String key = DOMAIN_PREFIX + providerNo;
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null && wrapper.get() != null) {
                return materializeSnapshots((List<ProgramProviderSnapshot>) wrapper.get());
            }
            long gen = ReferenceDataCacheSupport.captureGeneration(cache);
            String sSQL = "from ProgramProvider pp where pp.providerNo = ?1";
            List<ProgramProvider> results = (List<ProgramProvider>) JpqlQueryHelper.find(entityManager(), sSQL, providerNo);
            List<ProgramProviderSnapshot> snapshots = toSnapshots(results);
            ReferenceDataCacheSupport.putIfUnchanged(cache, key, snapshots, gen);
            return materializeSnapshots(snapshots);
        }

        String sSQL = "from ProgramProvider pp where pp.providerNo = ?1";
        List results = JpqlQueryHelper.find(entityManager(), sSQL, providerNo);

        if (log.isDebugEnabled()) {
            log.debug("getProgramDomain: providerNo=" + providerNo + ",# of results=" + results.size());
        }
        return results;
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true)
    @Override
    public List<ProgramProvider> getActiveProgramDomain(String providerNo) {
        if (providerNo == null || Long.valueOf(providerNo) == null) {
            throw new IllegalArgumentException();
        }

        Cache cache = cacheForRead();
        if (cache != null) {
            String key = ACTIVE_DOMAIN_PREFIX + providerNo;
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null && wrapper.get() != null) {
                return materializeSnapshots((List<ProgramProviderSnapshot>) wrapper.get());
            }
            long gen = ReferenceDataCacheSupport.captureGeneration(cache);
            String sSQL = "select pp from ProgramProvider pp, Program p where pp.programId=p.id and p.programStatus='active' and pp.providerNo = ?1";
            List<ProgramProvider> results = (List<ProgramProvider>) JpqlQueryHelper.find(entityManager(), sSQL, providerNo);
            List<ProgramProviderSnapshot> snapshots = toSnapshots(results);
            ReferenceDataCacheSupport.putIfUnchanged(cache, key, snapshots, gen);
            return materializeSnapshots(snapshots);
        }

        String sSQL = "select pp from ProgramProvider pp, Program p where pp.programId=p.id and p.programStatus='active' and pp.providerNo = ?1";
        List results = JpqlQueryHelper.find(entityManager(), sSQL, providerNo);

        if (log.isDebugEnabled()) {
            log.debug("getProgramDomain: providerNo=" + providerNo + ",# of results=" + results.size());
        }
        return results;
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true)
    @Override
    public List<ProgramProvider> getProgramDomainByFacility(String providerNo, Integer facilityId) {
        if (providerNo == null || Long.valueOf(providerNo) == null) {
            throw new IllegalArgumentException();
        }

        Cache cache = cacheForRead();
        if (cache != null) {
            String key = DOMAIN_BY_FACILITY_PREFIX + providerNo + ":" + facilityId;
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null && wrapper.get() != null) {
                return materializeSnapshots((List<ProgramProviderSnapshot>) wrapper.get());
            }
            long gen = ReferenceDataCacheSupport.captureGeneration(cache);
            String hql = "from ProgramProvider pp where pp.providerNo = :providerNo and pp.programId in (select s.id from Program s where s.facilityId = :facilityId or s.facilityId is null)";
            Map<String, Object> params = new HashMap<>();
            params.put("providerNo", providerNo);
            params.put("facilityId", facilityId);
            List<ProgramProvider> results = (List<ProgramProvider>) JpqlQueryHelper.find(entityManager(), hql, params);
            List<ProgramProviderSnapshot> snapshots = toSnapshots(results);
            ReferenceDataCacheSupport.putIfUnchanged(cache, key, snapshots, gen);
            return materializeSnapshots(snapshots);
        }

        String hql = "from ProgramProvider pp where pp.providerNo = :providerNo and pp.programId in (select s.id from Program s where s.facilityId = :facilityId or s.facilityId is null)";
        Map<String, Object> params = new HashMap<>();
        params.put("providerNo", providerNo);
        params.put("facilityId", facilityId);
        List results = JpqlQueryHelper.find(entityManager(), hql, params);

        if (log.isDebugEnabled()) {
            log.debug("getProgramDomainByFacility: providerNo=" + providerNo + ",# of results=" + results.size());
        }
        return results;
    }

    @Transactional(readOnly = true)
    @Override
    public boolean isThisProgramInProgramDomain(String providerNo, Integer programId) {
        if (providerNo == null || Long.valueOf(providerNo) == null) {
            throw new IllegalArgumentException();
        }

        Cache cache = cacheForRead();
        if (cache != null && programId != null) {
            String key = IN_DOMAIN_PREFIX + providerNo + ":" + programId;
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null && wrapper.get() != null) {
                return (Boolean) wrapper.get();
            }
            long gen = ReferenceDataCacheSupport.captureGeneration(cache);
            String queryStr = "select count(pp.id) from ProgramProvider pp where pp.providerNo = ?1 and pp.programId = ?2";
            List results = JpqlQueryHelper.find(entityManager(), queryStr,
                    providerNo, Long.valueOf(programId.longValue()));
            boolean inDomain = results != null && !results.isEmpty() && ((Number) results.get(0)).longValue() > 0;
            ReferenceDataCacheSupport.putIfUnchanged(cache, key, Boolean.valueOf(inDomain), gen);
            return inDomain;
        }

        String queryStr = "select count(pp.id) from ProgramProvider pp where pp.providerNo = ?1 and pp.programId = ?2";
        List results = JpqlQueryHelper.find(entityManager(), queryStr,
                providerNo, Long.valueOf(programId.longValue()));
        return results != null && !results.isEmpty() && ((Number) results.get(0)).longValue() > 0;
    }

    @CacheEvict(value = CacheConfig.PROGRAM_PROVIDERS, allEntries = true)
    @Transactional
    @Override
    public void updateProviderRole(ProgramProvider pp, Long roleId) {
        pp.setRoleId(roleId);
        entityManager().merge(pp);
        ReferenceDataCacheSupport.clearCaches(cacheManager, CacheConfig.PROGRAM_PROVIDERS);
    }
}
