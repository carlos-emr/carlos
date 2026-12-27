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

package io.github.carlos_emr.carlos.casemgmt.dao;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.dao.AbstractJpaDao;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.cache.interceptor.SimpleKey;

import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.utility.JpqlQueryHelper;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@Transactional
public class IssueDAOImpl extends AbstractJpaDao implements IssueDAO {

    // One authorized read-only patient snapshot owns these finite scalar projections; no managed issue is loaded.
    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns() {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportNativeMetadataReadSupport.read(entityManager(), io.github.carlos_emr.carlos.commn.dao.CdsExportNativeMetadataReadSupport.Table.ISSUE_CATALOGUE);
    }
    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportSourceSchema() {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.schema(entityManager(), io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan.ISSUE_CATALOGUE);
    }
    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRows(int patient) {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.count(entityManager(), io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan.ISSUE_CATALOGUE, patient);
    }
    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportRowsAfter(int patient, Long afterId, int limit) {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.page(entityManager(), io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan.ISSUE_CATALOGUE, patient, afterId, limit);
    }
    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportValueChunk(int patient, long rowId, String column, long offset, int length) {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.chunk(entityManager(), io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan.ISSUE_CATALOGUE, patient, rowId, column, offset, length);
    }

    private static final String ALL_KEY = "issue:all";
    private static final String BY_ID_PREFIX = "issue:id:";
    private static final String BY_CODE_PREFIX = "issue:code:";
    private static final String BY_TYPE_CODE_PREFIX = "issue:tc:";

    private static Logger logger = MiscUtils.getLogger();

    private org.springframework.cache.CacheManager cacheManager;

    /**
     * Enables caching for issue lookups when a cache manager is available.
     *
     * @param cacheManager application cache manager
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCacheManager(org.springframework.cache.CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    private org.springframework.cache.Cache issueCache() {
        return io.github.carlos_emr.carlos.config.DaoCacheSupport.resolveCache(
                cacheManager, io.github.carlos_emr.carlos.config.CacheConfig.ISSUES);
    }

    @Override
    public Issue getIssue(Long id) {
        if (id == null) {
            return null;
        }
        org.springframework.cache.Cache cache = issueCache();
        String cacheKey = BY_ID_PREFIX + id;
        if (cache != null) {
            org.springframework.cache.Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return Issue.copyOf(io.github.carlos_emr.carlos.config.DaoCacheSupport.unwrapNullable(wrapper));
            }
        }
        Issue result = entityManager().find(Issue.class, id);
        if (cache != null) {
            io.github.carlos_emr.carlos.config.DaoCacheSupport.putNullable(cache, cacheKey, Issue.copyOf(result));
            return Issue.copyOf(result);
        }
        return result;
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Issue> getIssues() {
        org.springframework.cache.Cache cache = issueCache();
        if (cache != null) {
            org.springframework.cache.Cache.ValueWrapper wrapper = cache.get(ALL_KEY);
            if (wrapper != null) {
                return copyIssueList((List<Issue>) wrapper.get());
            }
        }
        List<Issue> results = (List<Issue>) JpqlQueryHelper.find(entityManager(), "from Issue");
        if (cache != null) {
            cache.put(ALL_KEY, java.util.Collections.unmodifiableList(copyIssueList(results)));
            return copyIssueList(results);
        }
        return results;
    }

    @Override
    public List<Issue> findIssueByCode(String[] codes) {
        if (codes == null || codes.length == 0) {
            return new ArrayList<>();
        }
        String hql = "from Issue i where i.code in (:codes)";
        Map<String, Object> params = new HashMap<>();
        params.put("codes", Arrays.asList(codes));
        return (List<Issue>) JpqlQueryHelper.find(entityManager(), hql, params);
    }

    @Override
    @SuppressWarnings("unchecked")
    public Issue findIssueByCode(String code) {
        org.springframework.cache.Cache cache = issueCache();
        String cacheKey = null;
        if (cache != null && code != null) {
            cacheKey = BY_CODE_PREFIX + code;
            org.springframework.cache.Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return Issue.copyOf(io.github.carlos_emr.carlos.config.DaoCacheSupport.unwrapNullable(wrapper));
            }
        }
        List<Issue> list = (List<Issue>) JpqlQueryHelper.find(entityManager(), "from Issue i where i.code = ?1",
                code);
        Issue result = list.isEmpty() ? null : list.get(0);
        if (cache != null && cacheKey != null) {
            io.github.carlos_emr.carlos.config.DaoCacheSupport.putNullable(cache, cacheKey, Issue.copyOf(result));
            return Issue.copyOf(result);
        }
        return result;
    }

    @Override
    public List<Issue> findCandidatesByCode(String code) {
        return entityManager().createQuery("select i from Issue i where i.code=:code order by i.id", Issue.class)
                .setParameter("code", code).setMaxResults(2).getResultList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public Issue findIssueByTypeAndCode(String type, String code) {
        org.springframework.cache.Cache cache = issueCache();
        SimpleKey cacheKey = null;
        if (cache != null && type != null && code != null) {
            cacheKey = new SimpleKey(BY_TYPE_CODE_PREFIX, type, code);
            org.springframework.cache.Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return Issue.copyOf(io.github.carlos_emr.carlos.config.DaoCacheSupport.unwrapNullable(wrapper));
            }
        }
        List<Issue> list = (List<Issue>) JpqlQueryHelper.find(entityManager(), "from Issue i where i.type=?1 and i.code = ?2",
                type, code);
        Issue result = list.isEmpty() ? null : list.get(0);
        if (cache != null && cacheKey != null) {
            io.github.carlos_emr.carlos.config.DaoCacheSupport.putNullable(cache, cacheKey, Issue.copyOf(result));
            return Issue.copyOf(result);
        }
        return result;
    }

    @org.springframework.cache.annotation.CacheEvict(value = io.github.carlos_emr.carlos.config.CacheConfig.ISSUES, allEntries = true)
    @Override
    public void saveIssue(Issue issue) {
        if (issue.getId() == null) {
            entityManager().persist(issue);
        } else {
            entityManager().merge(issue);
        }
    }

    @org.springframework.cache.annotation.CacheEvict(value = io.github.carlos_emr.carlos.config.CacheConfig.ISSUES, allEntries = true)
    @Deprecated
    @Override
    public void delete(Long issueId) {
        Issue managed = entityManager().find(Issue.class, issueId);
        if (managed != null) {
            entityManager().remove(managed);
        }
    }

    private static List<Issue> copyIssueList(List<Issue> source) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<>(0);
        }
        List<Issue> copies = new ArrayList<>(source.size());
        for (Issue item : source) {
            copies.add(Issue.copyOf(item));
        }
        return copies;
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Issue> findIssueBySearch(String search) {
        search = "%" + search + "%";
        search = search.toLowerCase();
        String sql = "from Issue i where lower(i.code) like ?1 or lower(i.description) like ?2";
        return (List<Issue>) JpqlQueryHelper.find(entityManager(), sql, search, search);
    }

    @Override
    public List<Long> getIssueCodeListByRoles(List<Secrole> roles) {
        if (roles.size() == 0) {
            return new ArrayList<Long>();
        }

        List<String> roleNames = new ArrayList<>();
        for (Secrole role : roles) {
            roleNames.add(role.getName());
        }

        String sql = "select i.id from Issue i where i.role in (:roleNames) order by sortOrderId";
        Map<String, Object> params = new HashMap<>();
        params.put("roleNames", roleNames);
        return (List<Long>) JpqlQueryHelper.find(entityManager(), sql, params);
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Issue> search(String search, List<Secrole> roles, final int startIndex, final int numToReturn) {
        if (roles.size() == 0) {
            return new ArrayList<Issue>();
        }

        List<String> roleNames = new ArrayList<>();
        for (Secrole role : roles) {
            roleNames.add(role.getName());
        }

        search = "%" + search + "%";
        search = search.toLowerCase();
        String hql = "from Issue i where (lower(i.code) like :search or lower(i.description) like :search or lower(i.role) like :search) and i.role in (:roleNames) order by sortOrderId";
        logger.debug(hql);
        Map<String, Object> params = new HashMap<>();
        params.put("search", search);
        params.put("roleNames", roleNames);
        return (List<Issue>) JpqlQueryHelper.findWithPagination(entityManager(), hql, startIndex,
                Math.min(numToReturn, AbstractDaoImpl.MAX_LIST_RETURN_SIZE), params);
    }

    @SuppressWarnings("unchecked")
    @Override
    public Integer searchCount(String search, List<Secrole> roles) {
        if (roles.size() == 0) {
            return 0;
        }

        List<String> roleNames = new ArrayList<String>();
        for (Secrole role : roles) {
            roleNames.add(role.getName());
        }

        search = "%" + search + "%";
        search = search.toLowerCase();

        String hql = "select count(i) from Issue i where (lower(i.code) like :search or lower(i.description) like :search or lower(i.role) like :search) and i.role in (:roleNames)";
        logger.debug(hql);
        Map<String, Object> params = new HashMap<>();
        params.put("search", search);
        params.put("roleNames", roleNames);
        List<Long> result = (List<Long>) JpqlQueryHelper.find(entityManager(), hql, params);

        if (result.size() > 0) {
            return result.get(0).intValue();
        }

        return 0;
    }

    /**
     * Retrieves a list of Issue codes that have a type matching what is configured
     * in carlos.properties as COMMUNITY_ISSUE_CODETYPE,
     * or an empty list if this property is not found.
     *
     * @param type
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @SuppressWarnings("unchecked")
    @Override
    public List<String> getLocalCodesByCommunityType(String type) {
        List<String> codes;
        if (type == null || type.equals("")) {
            codes = new ArrayList<String>();
        } else {
            codes = (List<String>) JpqlQueryHelper.find(entityManager(), "SELECT i.code FROM Issue i WHERE i.type = ?1",
                    type.toLowerCase());
        }
        return codes;
    }
}
