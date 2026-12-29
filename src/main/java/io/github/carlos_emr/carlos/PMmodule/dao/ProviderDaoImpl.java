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
 * Modifications made by CARLOS Contributors in 2026: add exact bounded source-provider lookups.
 */

package io.github.carlos_emr.carlos.PMmodule.dao;

import io.github.carlos_emr.carlos.fax.provider.FaxDestination;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.logging.log4j.Logger;
import org.hibernate.dialect.H2Dialect;
import org.hibernate.dialect.MariaDBDialect;
import org.hibernate.dialect.MySQLDialect;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import io.github.carlos_emr.carlos.commn.NativeSql;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.dao.AbstractJpaDao;
import io.github.carlos_emr.carlos.provider.dto.ProviderSummaryDTO;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.model.security.SecProvider;
import io.github.carlos_emr.carlos.utility.JpqlQueryHelper;

@SuppressWarnings("unchecked")
@Transactional
public class ProviderDaoImpl extends AbstractJpaDao implements ProviderDao {


    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportPublicProviderSchema() {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.schema(entityManager(),
                io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan.PUBLIC_PROVIDERS);
    }
    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportPublicProviders(int patient, java.util.Set<String> categories) {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportProviderReadSupport.count(entityManager(), patient, categories);
    }
    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportProviderRowDto> findCdsExportPublicProvidersAfter(
            int patient, java.util.Set<String> categories, String afterKey, int limit) {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportProviderReadSupport.page(entityManager(), patient, categories, afterKey, limit);
    }

    private static final String SUMMARY_BY_NO_PREFIX = "prov:sum:";

    private static Logger log = MiscUtils.getLogger();

    private org.springframework.cache.CacheManager cacheManager;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCacheManager(org.springframework.cache.CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    private org.springframework.cache.Cache providerCache() {
        return io.github.carlos_emr.carlos.config.DaoCacheSupport.resolveAuthorizationCache(
                cacheManager, CacheConfig.PROVIDERS);
    }

    @Override
    // FindSecBugs IMPROPER_UNICODE: lower-casing a directory search term with Locale.ROOT to match
    // LOWER(name) in the query; not a security or authorization decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive directory name search term; not a security or authorization decision")
    public List<Object[]> searchFaxRecipients(String term, int limit) {
        String literalTerm = term.toLowerCase(java.util.Locale.ROOT)
                .replace("!", "!!").replace("%", "!%").replace("_", "!_");
        // Read every fax property of a provider before applying the result limit. A
        // conflicting or cleared row anywhere in a group must exclude that provider.
        if (limit <= 0) return List.of();
        var query = entityManager().createQuery(
                "SELECT p, u.value FROM Provider p JOIN UserProperty u ON u.providerNo = p.providerNo "
                + "WHERE p.status = '1' AND u.name = 'faxnumber' "
                + "AND (LOWER(p.lastName) LIKE :term ESCAPE '!' OR LOWER(p.firstName) LIKE :term ESCAPE '!') "
                + "ORDER BY p.lastName, p.firstName, p.providerNo, u.id", Object[].class)
                .setParameter("term", "%" + literalTerm + "%")
                .setHint(org.hibernate.jpa.HibernateHints.HINT_FETCH_SIZE, 100);
        List<Object[]> matches = new ArrayList<>();
        try (var stream = query.getResultStream()) {
            var rows = stream.iterator();
            Provider provider = null;
            String base = "";
            String display = "";
            boolean consistent = false;
            while (rows.hasNext()) {
                Object[] row = rows.next();
                Provider next = (Provider) row[0];
                var number = FaxDestination.storedContact((String) row[1]);
                if (provider == null || !provider.getProviderNo().equals(next.getProviderNo())) {
                    if (consistent) matches.add(new Object[]{provider, display});
                    if (matches.size() == limit) return matches;
                    provider = next;
                    // Compare canonical bases only. A ten-digit domestic spelling must
                    // never connect a foreign +CC number to an unrelated +1 number.
                    base = number.e164();
                    display = number.toString();
                    consistent = !base.isEmpty();
                } else {
                    consistent &= base.equals(number.e164());
                }
            }
            if (consistent) matches.add(new Object[]{provider, display});
        }
        return matches;
    }

    public boolean providerExists(String providerNo) {
        return entityManager().find(Provider.class, providerNo) != null;
    }

    @Override
    public Provider getProvider(String providerNo) {
        if (providerNo == null || providerNo.length() <= 0) {
            return null;
        }

        Provider provider = entityManager().find(Provider.class, providerNo);

        if (log.isDebugEnabled()) {
            log.debug("getProvider: providerNo=" + providerNo + ",found=" + (provider != null));
        }

        return provider;
    }

    @Cacheable(value = CacheConfig.PROVIDER_NAMES, key = "'name:' + #providerNo",
               condition = "#providerNo != null && !#providerNo.isEmpty()",
               unless = "#result == null || #result.isEmpty()")
    @Override
    public String getProviderName(String providerNo) {

        String providerName = "";
        Provider provider = getProvider(providerNo);

        if (provider != null) {
            if (provider.getFirstName() != null) {
                providerName = provider.getFirstName() + " ";
            }

            if (provider.getLastName() != null) {
                providerName += provider.getLastName();
            }

            if (log.isDebugEnabled()) {
                log.debug("getProviderName: providerNo=" + providerNo + ",result=" + providerName);
            }
        }

        return providerName;
    }

    @Cacheable(value = CacheConfig.PROVIDER_NAMES, key = "'nameLastFirst:' + #providerNo",
               condition = "#providerNo != null && !#providerNo.isEmpty()",
               unless = "#result == null || #result.isEmpty()")
    @Override
    public String getProviderNameLastFirst(String providerNo) {
        if (providerNo == null || providerNo.length() <= 0) {
            throw new IllegalArgumentException();
        }

        String providerName = "";
        Provider provider = getProvider(providerNo);

        if (provider != null) {
            if (provider.getLastName() != null) {
                providerName = provider.getLastName() + ", ";
            }

            if (provider.getFirstName() != null) {
                providerName += provider.getFirstName();
            }

            if (log.isDebugEnabled()) {
                log.debug("getProviderNameLastFirst: providerNo=" + providerNo + ",result=" + providerName);
            }
        }

        return providerName;
    }

    @Override
    public List<Provider> getProviders() {

        List<Provider> rs = (List<Provider>) JpqlQueryHelper.find(entityManager(),
                "FROM  Provider p ORDER BY p.lastName");

        if (log.isDebugEnabled()) {
            log.debug("getProviders: # of results=" + rs.size());
        }
        return rs;
    }

    @Override
    public List<Provider> getProviders(String[] providers) {
        String sSQL = "FROM Provider p WHERE p.providerNo IN (:providers)";
        Map<String, Object> params = new HashMap<>();
        params.put("providers", Arrays.asList(providers));
        return (List<Provider>) JpqlQueryHelper.find(entityManager(), sSQL, params);
    }

    @Override
    public List<Provider> getProviderFromFirstLastName(String firstname, String lastname) {
        firstname = firstname.trim();
        lastname = lastname.trim();
        String s = "From Provider p where p.firstName=?1 and p.lastName=?2";
        return (List<Provider>) JpqlQueryHelper.find(entityManager(), s, firstname, lastname);
    }

    @Override
    public List<Provider> getProviderLikeFirstLastName(String firstname, String lastname) {
        firstname = firstname.trim();
        lastname = lastname.trim();
        String s = "From Provider p where p.firstName like ?1 and p.lastName like ?2";
        return (List<Provider>) JpqlQueryHelper.find(entityManager(), s, firstname, lastname);
    }

    @Override
    public List<Provider> getActiveProviderLikeFirstLastName(String firstname, String lastname) {
        firstname = firstname.trim();
        lastname = lastname.trim();
        String s = "From Provider p where p.firstName like ?1 and p.lastName like ?2 and p.status='1'";
        return (List<Provider>) JpqlQueryHelper.find(entityManager(), s, firstname, lastname);
    }

    @Override
    public List<SecProvider> getActiveProviders(Integer programId) {
        if (programId == null) {
            return Collections.emptyList();
        }
        String sSQL = "FROM SecProvider p where p.status='1' and p.providerNo in " +
                "(select sr.providerNo from Secuserrole sr, LstOrgcd o " +
                " where o.code = ?1 and sr.activeyn = 1 " +
                " and o.codecsv like concat('%', sr.orgcd, ',%') " +
                " and not (sr.orgcd like 'R%' or sr.orgcd like 'O%'))" +
                " ORDER BY p.lastName";
        return (List<SecProvider>) JpqlQueryHelper.find(entityManager(), sSQL, "P" + programId);
    }

    @Override
    public List<Provider> getActiveProviders(String facilityId, String programId) {
        ArrayList<Object> paramList = new ArrayList<Object>();

        String sSQL;
        List<Provider> rs;
        if (programId != null && "0".equals(programId) == false) {
            sSQL = "FROM  Provider p where p.status='1' and p.providerNo in "
                    + "(select c.providerNo from ProgramProvider c where c.programId =?1) ORDER BY p.lastName";
            try {
                rs = (List<Provider>) JpqlQueryHelper.find(entityManager(), sSQL, Long.valueOf(programId));
            } catch (NumberFormatException e) {
                // Caller asked for providers in a specific program but passed a non-numeric id.
                // Return empty rather than silently widening the result to all active providers.
                log.warn("getActiveProviders: non-numeric programId '{}', returning empty list",
                        LogSafe.sanitize(programId));
                return Collections.emptyList();
            }
        } else if (facilityId != null && "0".equals(facilityId) == false) {
            sSQL = "FROM  Provider p where p.status='1' and p.providerNo in "
                    + "(select c.providerNo from ProgramProvider c where c.programId in "
                    + "(select a.id from Program a where a.facilityId=?1)) ORDER BY p.lastName";
            // JS 2192700 - string facilityId seems to be throwing class cast
            // exception
            Integer intFacilityId = Integer.valueOf(facilityId);
            rs = (List<Provider>) JpqlQueryHelper.find(entityManager(), sSQL, intFacilityId);
        } else {
            sSQL = "FROM  Provider p where p.status='1' ORDER BY p.lastName";
            rs = (List<Provider>) JpqlQueryHelper.find(entityManager(), sSQL);
        }

        return rs;
    }

    @Cacheable(value = CacheConfig.ACTIVE_PROVIDERS, key = "'filter:true'")
    @Override
    public List<Provider> getActiveProviders() {

        List<Provider> rs = (List<Provider>) JpqlQueryHelper.find(entityManager(),
                "FROM  Provider p where p.status='1' AND p.providerNo NOT LIKE '-%'  ORDER BY p.lastName");

        if (log.isDebugEnabled()) {
            log.debug("getProviders: # of results=" + rs.size());
        }
        return Collections.unmodifiableList(new ArrayList<>(rs));
    }

    @Cacheable(value = CacheConfig.ACTIVE_PROVIDERS, key = "'filter:' + #filterOutSystemAndImportedProviders")
    @Override
    public List<Provider> getActiveProviders(boolean filterOutSystemAndImportedProviders) {

        List<Provider> rs = null;

        if (!filterOutSystemAndImportedProviders) {
            rs = (List<Provider>) JpqlQueryHelper.find(entityManager(),
                    "FROM  Provider p where p.status='1' ORDER BY p.lastName");
        } else {
            rs = (List<Provider>) JpqlQueryHelper.find(entityManager(),
                    "FROM  Provider p where p.status='1' AND p.providerNo NOT LIKE '-%' ORDER BY p.lastName");
        }

        if (log.isDebugEnabled()) {
            log.debug("getProviders: # of results=" + rs.size());
        }
        return Collections.unmodifiableList(new ArrayList<>(rs));
    }

    @Override
    public List<Provider> getActiveProvidersByRole(String role) {
        if (role == null) return Collections.emptyList();
        // Uses Secuserrole (model.security) — the identity-PK mapping that matches the actual
        // secUserRole table schema. The PMmodule SecUserRole composite-key mapping is
        // intentionally absent from the test EMF and does not reflect the production DB.
        String sSQL = "select p FROM Provider p, Secuserrole s where p.providerNo = s.providerNo and p.status='1' " +
        "and s.roleName = ?1 order by p.lastName, p.firstName";
        List<Provider> rs = (List<Provider>) JpqlQueryHelper.find(entityManager(), sSQL, role);

        if (log.isDebugEnabled()) {
            log.debug("getActiveProvidersByRole: # of results=" + rs.size());
        }
        return rs;
    }

    @Override
    public List<Provider> getDoctorsWithOhip() {
        return (List<Provider>) JpqlQueryHelper.find(entityManager(),
                "FROM Provider p " +
                        "WHERE p.providerType = 'doctor' " +
                        "AND p.status = '1' " +
                        "AND p.ohipNo IS NOT NULL " +
                        "ORDER BY p.lastName, p.firstName");
    }

    @Override
    public List<Provider> getBillableProviders() {
        List<Provider> rs = (List<Provider>) JpqlQueryHelper.find(entityManager(),
                "FROM Provider p where p.ohipNo != '' and p.status = '1' order by p.lastName");
        return rs;
    }

    /**
     * Returns all billable providers in BC, excluding the currently logged-in provider.
     *
     * <p>Billable providers are those with at least one of: OHIP number, RMA number,
     * billing number, or HSO number, and with active status.</p>
     *
     * @param loggedInInfo LoggedInInfo the session context of the currently logged-in provider to exclude
     * @return List&lt;Provider&gt; list of active billable BC providers excluding the logged-in provider,
     *         ordered by last name
     */
    @Override
    public List<Provider> getBillableProvidersInBC(LoggedInInfo loggedInInfo) {
        String sSQL = "FROM Provider p where (p.ohipNo <> '' or p.rmaNo <> ''  or p.billingNo <> '' or p.hsoNo <> '') " +
                "and p.status = '1' and p.providerNo not like ?1 order by p.lastName";
        return (List<Provider>) JpqlQueryHelper.find(entityManager(), sSQL, loggedInInfo.getLoggedInProviderNo());
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Provider> getBillableProvidersInBC() {
        String sSQL = "FROM Provider p where (p.ohipNo <> '' or p.rmaNo <> ''  or p.billingNo <> '' or p.hsoNo <> '') " +
        "and p.status = '1' order by p.lastName";
        List<Provider> rs = (List<Provider>) JpqlQueryHelper.find(entityManager(), sSQL);
        return rs;
    }

    @Override
    public List<Provider> getProviders(boolean active) {
        String hql = "FROM Provider p where p.status = ?1 order by p.lastName";
        return (List<Provider>) JpqlQueryHelper.find(entityManager(), hql, active ? "1" : "0");
    }

    @Override
    public List<Provider> getActiveProviders(String providerNo, Integer shelterId) {
        String sql;
        ArrayList<Object> paramList = new ArrayList<Object>();
        if (shelterId == null || shelterId.intValue() == 0) {
            sql = "FROM  Provider p where p.status='1'" +
                    " and p.providerNo in (select sr.providerNo from Secuserrole sr " +
                    " where sr.orgcd in (select o.code from LstOrgcd o, Secuserrole srb " +
                    " where o.codecsv  like '%' || srb.orgcd || ',%' and srb.providerNo =?1))" +
                    " ORDER BY p.lastName";
            paramList.add(providerNo);
        } else {
            String shelterPattern = "%S" + shelterId + ",%";
            sql = "FROM  Provider p where p.status='1'" +
                    " and p.providerNo in (select sr.providerNo from Secuserrole sr " +
                    " where sr.orgcd in (select o.code from LstOrgcd o, Secuserrole srb " +
                    " where o.codecsv like ?1 and o.codecsv like '%' || srb.orgcd || ',%' and srb.providerNo =?2))" +
                    " ORDER BY p.lastName";
            paramList.add(shelterPattern);
            paramList.add(providerNo);
        }

        Object params[] = paramList.toArray(new Object[paramList.size()]);
        List<Provider> rs = (List<Provider>) JpqlQueryHelper.find(entityManager(), sql, params);

        if (log.isDebugEnabled()) {
            log.debug("getProviders: # of results=" + rs.size());
        }
        return rs;
    }

    @Override
    public List<Provider> getActiveProvider(String providerNo) {

        String sql = "FROM Provider p where p.status='1' and p.providerNo =?1";
        List<Provider> rs = (List<Provider>) JpqlQueryHelper.find(entityManager(), sql, providerNo);

        if (log.isDebugEnabled()) {
            log.debug("getProvider: # of results=" + rs.size());
        }
        return rs;
    }

    @Override
    public List<Provider> search(String name) {
        String hql = "FROM Provider p WHERE p.firstName LIKE ?1 OR p.lastName LIKE ?2 ORDER BY p.providerNo";
        List<Provider> results = (List<Provider>) JpqlQueryHelper.find(entityManager(), hql, name + "%", name + "%");

        if (log.isDebugEnabled()) {
            log.debug("search: # of results=" + results.size());
        }
        return results;
    }

    @Override
    public List<Provider> getProvidersByTypeWithNonEmptyOhipNo(String type) {
        String sSQL = "from Provider p where p.providerType = ?1 and p.ohipNo <> ''";
        List<Provider> results = (List<Provider>) JpqlQueryHelper.find(entityManager(), sSQL, type);
        return results;
    }

    @Override
    public List<Provider> getProvidersByType(String type) {

        String sSQL = "from Provider p where p.providerType = ?1";
        List<Provider> results = (List<Provider>) JpqlQueryHelper.find(entityManager(), sSQL, type);

        if (log.isDebugEnabled()) {
            log.debug("getProvidersByType: type=" + type + ",# of results="
                    + results.size());
        }

        return results;
    }

    @Override
    public List<Provider> getProvidersByTypePattern(String typePattern) {

        String sSQL = "from Provider p where p.providerType like ?1";
        List<Provider> results = (List<Provider>) JpqlQueryHelper.find(entityManager(), sSQL, typePattern);
        return results;
    }


    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES,             allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS,           allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES,  allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDERS,                  allEntries = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    })
    @Override
    public void updateProvider(Provider provider) {
        entityManager().merge(provider);
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES,             allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS,           allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES,  allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDERS,                  allEntries = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    })
    @Override
    public void saveProvider(Provider provider) {
        entityManager().persist(provider);
    }

    @Override
    public List<Provider> getProvidersByPractitionerNo(String practitionerNo) {
        if (practitionerNo == null || practitionerNo.isBlank()) {
            return List.of();
        }
        String sSQL = "From Provider p where p.practitionerNo=?1 order by p.providerNo";
        return (List<Provider>) JpqlQueryHelper.find(entityManager(), sSQL, practitionerNo);
    }

    @Override
    public Provider getProviderByPractitionerNo(String practitionerNo) {
        return soleOrSoleActive(getProvidersByPractitionerNo(practitionerNo));
    }

    /** The first of several rows would be a guess, and the caller acts on it as if the number had settled it. */
    private static Provider soleOrSoleActive(List<Provider> sameNumber) {
        List<Provider> candidates = sameNumber;
        if (candidates.size() > 1) {
            candidates = candidates.stream().filter(provider -> "1".equals(provider.getStatus())).toList();
            log.warn("Several provider records share one licence number; {} of them are active", candidates.size());
        }
        return candidates.size() == 1 ? candidates.get(0) : null;
    }

    @Override
    public Provider getProviderByPractitionerNo(String practitionerNoType, String practitionerNo) {
        return getProviderByPractitionerNo(new String[]{practitionerNoType}, practitionerNo);
    }

    @Override
    public Provider getProviderByPractitionerNo(String[] practitionerNoTypes, String practitionerNo) {
        if (practitionerNoTypes == null || practitionerNoTypes.length <= 0) {
            throw new IllegalArgumentException();
        }
        if (practitionerNo == null || practitionerNo.length() <= 0) {
            throw new IllegalArgumentException();
        }

        String sSQL = "From Provider p where p.practitionerNoType IN (:types) AND p.practitionerNo = :practNo";
        Map<String, Object> params = new HashMap<>();
        params.put("types", Arrays.asList(practitionerNoTypes));
        params.put("practNo", practitionerNo);
        return soleOrSoleActive((List<Provider>) JpqlQueryHelper.find(entityManager(), sSQL, params));
    }

    @Override
    public List<String> getUniqueTeams() {

        List<String> providerList = (List<String>) JpqlQueryHelper.find(entityManager(),
                "select distinct p.team From Provider p");

        return providerList;
    }

    @Override
    public List<Provider> getBillableProvidersOnTeam(Provider p) {
        String team = p.getTeam();
        if (team == null) return Collections.emptyList();
        String sSQL = "from Provider p where p.status='1' and p.ohipNo!='' and p.team=?1 order by p.lastName, p.firstName";
        List<Provider> providers = (List<Provider>) JpqlQueryHelper.find(entityManager(), sSQL, team);

        return providers;
    }

    @Override
    @NativeSql({"provider"})
    public List<String> findCdsProviderNosByOhip(String ohipNo) {
        var query = cdsUsesMysqlTextSemantics()
                ? entityManager().createNativeQuery("select provider_no from provider where provider_no <> '-1' "
                        + "and ohip_no=:value and CAST(ohip_no AS BINARY) = CAST(:value AS BINARY) order by provider_no", String.class)
                : entityManager().createNativeQuery("select provider_no from provider where provider_no <> '-1' "
                        + "and ohip_no=:value and STRINGTOUTF8(ohip_no)=STRINGTOUTF8(:value) order by provider_no", String.class);
        return query
                .setParameter("value", ohipNo).setMaxResults(2).getResultList();
    }

    @Override
    @NativeSql({"provider"})
    public List<String> findCdsProviderNosByCpso(String cpsoNo) {
        var query = cdsUsesMysqlTextSemantics()
                ? entityManager().createNativeQuery("select provider_no from provider where provider_no <> '-1' "
                        + "and practitionerNoType='CPSO' and practitionerNo=:value "
                        + "and CAST(practitionerNoType AS BINARY) = CAST('CPSO' AS BINARY) and CAST(practitionerNo AS BINARY) = CAST(:value AS BINARY) order by provider_no", String.class)
                : entityManager().createNativeQuery("select provider_no from provider where provider_no <> '-1' "
                        + "and practitionerNoType='CPSO' and practitionerNo=:value "
                        + "and STRINGTOUTF8(practitionerNoType)=STRINGTOUTF8('CPSO') "
                        + "and STRINGTOUTF8(practitionerNo)=STRINGTOUTF8(:value) order by provider_no", String.class);
        return query
                .setParameter("value", cpsoNo).setMaxResults(2).getResultList();
    }

    @Override
    @NativeSql({"provider"})
    @SuppressFBWarnings(value = "SQL_INJECTION_JPA", justification = "Only server-owned charset and collation identifiers validated by cdsNameCharsets enter SQL structure; source names remain bound parameters")
    // Charset and collation identifiers come only from bounded schema metadata validated as [A-Za-z0-9_]{1,64}; names are bound values.
    @SuppressWarnings("java:S2077")
    public List<String> findCdsProviderNosByExactName(String firstName, String lastName) {
        if (!cdsUsesMysqlTextSemantics()) {
            // H2 stores Unicode strings directly; UTF8 bytes retain case, accents and trailing spaces.
            return entityManager().createNativeQuery("select provider_no from provider where provider_no <> '-1' "
                    + "and first_name=:first and last_name=:last "
                    + "and STRINGTOUTF8(first_name)=STRINGTOUTF8(:first) "
                    + "and STRINGTOUTF8(last_name)=STRINGTOUTF8(:last) order by provider_no", String.class)
                    .setParameter("first", firstName).setParameter("last", lastName).setMaxResults(2).getResultList();
        }
        CdsNameCharsets charsets = cdsNameCharsets();
        return entityManager().createNativeQuery("select provider_no from provider where provider_no <> '-1' "
                + "and first_name=CONVERT(:first USING " + charsets.first() + ") COLLATE " + charsets.firstCollation() + " "
                + "and last_name=CONVERT(:last USING " + charsets.last() + ") COLLATE " + charsets.lastCollation() + " "
                + "and CAST(CONVERT(first_name USING utf8mb4) AS BINARY) = CAST(CONVERT(:first USING utf8mb4) AS BINARY) "
                + "and CAST(CONVERT(last_name USING utf8mb4) AS BINARY) = CAST(CONVERT(:last USING utf8mb4) AS BINARY) "
                + "order by provider_no", String.class)
                .setParameter("first", firstName).setParameter("last", lastName).setMaxResults(2).getResultList();
    }

    /** Database semantics come from the real persistence factory, never an import/test option. */
    private boolean cdsUsesMysqlTextSemantics() {
        var dialect = entityManager().getEntityManagerFactory().unwrap(SessionFactoryImplementor.class)
                .getJdbcServices().getDialect();
        if (dialect instanceof MySQLDialect || dialect instanceof MariaDBDialect) return true;
        if (dialect instanceof H2Dialect) return false;
        throw new IllegalStateException("Unsupported database dialect for exact CDS provider matching");
    }

    /**
     * The character set and collation of the two name columns. A converted value has the server's default collation of
     * its character set, which MariaDB 11.4 refuses to compare with the migrated name columns.
     */
    private record CdsNameCharsets(String first, String firstCollation, String last, String lastCollation) { }
    private final AtomicReference<CdsNameCharsets> cdsNameCharsets = new AtomicReference<>();

    /** Deployment schema metadata is bounded and immutable for the lifetime of this DAO. */
    private CdsNameCharsets cdsNameCharsets() {
        CdsNameCharsets result = cdsNameCharsets.get();
        if (result != null) return result;
        synchronized (this) {
            result = cdsNameCharsets.get();
            if (result != null) return result;
            List<?> metadata = entityManager().createNativeQuery("select COLUMN_NAME,CHARACTER_SET_NAME,COLLATION_NAME "
                    + "from information_schema.COLUMNS where TABLE_SCHEMA=DATABASE() and TABLE_NAME='provider' "
                    + "and COLUMN_NAME in ('first_name','last_name')").setMaxResults(3).getResultList();
            String first = null, firstCollation = null, last = null, lastCollation = null;
            for (Object item : metadata) {
                Object[] row = (Object[]) item;
                String name = row[0].toString(), charset = row[1] == null ? "" : row[1].toString();
                String collation = row[2] == null ? "" : row[2].toString();
                // Only server-owned charset and collation identifiers enter SQL structure; source names remain bound values.
                if (!charset.matches("[A-Za-z0-9_]{1,64}") || !collation.matches("[A-Za-z0-9_]{1,64}"))
                    throw new IllegalStateException("Unsupported provider name character set or collation");
                if (name.equals("first_name") && first == null) { first = charset; firstCollation = collation; }
                else if (name.equals("last_name") && last == null) { last = charset; lastCollation = collation; }
                else throw new IllegalStateException("Ambiguous provider name column metadata");
            }
            if (metadata.size() != 2 || first == null || last == null) throw new IllegalStateException("Missing provider name column metadata");
            result = new CdsNameCharsets(first, firstCollation, last, lastCollation);
            cdsNameCharsets.set(result);
            return result;
        }
    }

    @Override
    public List<Provider> getBillableProvidersByOHIPNo(String ohipNo) {
        if (ohipNo == null || ohipNo.length() <= 0) {
            throw new IllegalArgumentException();
        }

        String sSQL = "from Provider p where p.ohipNo like ?1 order by p.lastName, p.firstName";
        List<Provider> providers = (List<Provider>) JpqlQueryHelper.find(entityManager(), sSQL, ohipNo);

        if (providers.size() > 1) {
            log.warn("Found more than 1 providers with the given ohipNo");
        }
        if (providers.isEmpty())
            return null;
        else
            return providers;
    }

    @Override
    public List<Provider> getProvidersWithNonEmptyOhip(LoggedInInfo loggedInInfo) {
        String sSQL = "FROM Provider p WHERE p.ohipNo != '' and p.providerNo not like ?1 order by p.lastName, p.firstName";
        return (List<Provider>) JpqlQueryHelper.find(entityManager(), sSQL, loggedInInfo.getLoggedInProviderNo());
    }

    /**
     * Gets all providers with non-empty OHIP number ordered by last,then first name
     *
     * @return Returns the all found providers
     */
    @Override
    public List<Provider> getProvidersWithNonEmptyOhip() {
        return (List<Provider>) JpqlQueryHelper.find(entityManager(),
                "FROM Provider p WHERE p.ohipNo != '' order by p.lastName, p.firstName");
    }

    @Override
    public List<Provider> getCurrentTeamProviders(String providerNo) {
        String hql = "SELECT p FROM Provider p WHERE p.status='1' and p.ohipNo != '' "
                + "AND (p.providerNo=?1 OR (p.team <> '' AND p.team=(SELECT p2.team FROM Provider p2 WHERE p2.providerNo=?2))) "
                + "ORDER BY p.lastName, p.firstName";

        return (List<Provider>) JpqlQueryHelper.find(entityManager(), hql, providerNo, providerNo);
    }

    @Override
    public List<String> getActiveTeams() {
        List<String> providerList = (List<String>) JpqlQueryHelper.find(entityManager(),
                "select distinct p.team From Provider p where p.status = '1' and p.team != '' order by p.team");
        return providerList;
    }

    @SuppressWarnings("unchecked")
    @NativeSql({"provider", "providersite"})
    @Override
    /**
     * Retrieves a list of active teams associated with a given provider number.
     */
    public List<String> getActiveTeamsViaSites(String providerNo) {
        Query query = entityManager().createNativeQuery(
                "SELECT DISTINCT team FROM provider p INNER JOIN providersite s ON s.provider_no = p.provider_no WHERE s.site_id IN (SELECT site_id FROM providersite WHERE provider_no = :providerNo) ORDER BY team");
        query.setParameter("providerNo", providerNo);
        return (List<String>) query.getResultList();
    }

    @Override
    public List<Provider> getProviderByPatientId(Integer patientId) {
        String hql = "SELECT p FROM Provider p, Demographic d WHERE d.providerNo = p.providerNo AND d.demographicNo = ?1";
        return (List<Provider>) JpqlQueryHelper.find(entityManager(), hql, patientId);
    }

    @Override
    public List<Provider> getDoctorsWithNonEmptyCredentials() {
        String sql = "FROM Provider p WHERE p.providerType = 'doctor' " +
                "AND p.status='1' " +
                "AND p.ohipNo IS NOT NULL " +
                "AND p.ohipNo != '' " +
                "ORDER BY p.lastName, p.firstName";
        return (List<Provider>) JpqlQueryHelper.find(entityManager(), sql);
    }

    @Override
    public List<Provider> getProvidersWithNonEmptyCredentials() {
        String sql = "FROM Provider p WHERE p.status='1' " +
                "AND p.ohipNo IS NOT NULL " +
                "AND p.ohipNo != '' " +
                "ORDER BY p.lastName, p.firstName";
        return (List<Provider>) JpqlQueryHelper.find(entityManager(), sql);
    }

    @Override
    public List<String> getProvidersInTeam(String teamName) {
        if (teamName == null) return Collections.emptyList();
        String sSQL = "select distinct p.providerNo from Provider p  where p.team = ?1";
        List<String> providerList = (List<String>) JpqlQueryHelper.find(entityManager(), sSQL, teamName);
        return providerList;
    }

    @Override
    public List<Object[]> getDistinctProviders() {
        List<Object[]> providerList = (List<Object[]>) JpqlQueryHelper.find(entityManager(),
                "select distinct p.providerNo, p.providerType from Provider p ORDER BY p.lastName");
        return providerList;
    }

    @Override
    public List<String> getRecordsAddedAndUpdatedSinceTime(Date date) {
        String sSQL = "select distinct p.providerNo From Provider p where p.lastUpdateDate > ?1 ";
        @SuppressWarnings("unchecked")
        List<String> providers = (List<String>) JpqlQueryHelper.find(entityManager(), sSQL, date);

        return providers;
    }

    @SuppressWarnings("unchecked")
    @Override
    /**
     * Searches for providers by their names based on the given search string.
     *
     * This method constructs a SQL query to find providers whose last and optionally first names match the
     * specified search string. If the search string contains a comma, it splits the string to extract the last
     * and first names. The method then executes the query with pagination parameters defined by startIndex
     * and itemsToReturn, returning a list of matching providers.
     *
     * @param searchString the string containing the last name and optionally the first name, separated by a comma
     * @param startIndex the index of the first result to return
     * @param itemsToReturn the maximum number of results to return
     */
    public List<Provider> searchProviderByNamesString(String searchString, int startIndex, int itemsToReturn) {
        String sqlCommand = "select x from Provider x";
        if (searchString != null) {
            if (searchString.indexOf(",") != -1 && searchString.split(",").length > 1
                    && searchString.split(",")[1].length() > 0) {
                sqlCommand = sqlCommand + " where x.lastName like :ln AND x.firstName like :fn";
            } else {
                sqlCommand = sqlCommand + " where x.lastName like :ln";
            }

        }

        TypedQuery<Provider> q = entityManager().createQuery(sqlCommand, Provider.class);
        if (searchString != null) {
            q.setParameter("ln", "%" + searchString.split(",")[0] + "%");
            if (searchString.indexOf(",") != -1 && searchString.split(",").length > 1
                    && searchString.split(",")[1].length() > 0) {
                q.setParameter("fn", "%" + searchString.split(",")[1] + "%");
            }
        }
        q.setFirstResult(startIndex);
        q.setMaxResults(itemsToReturn);
        return q.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Override
    /**
     * Searches for active providers based on the given search term.
     *
     * This method constructs a SQL query to retrieve providers whose status matches the specified
     * active state. If a search term is provided, it filters the results based on the last or first
     * name of the providers. The results are ordered by last name and first name, and pagination is
     * applied using the startIndex and itemsToReturn parameters.
     *
     * @param term the search term to filter providers by their last or first name
     * @param active the status of the providers to search for
     * @param startIndex the index of the first result to return
     * @param itemsToReturn the maximum number of results to return
     */
    public List<Provider> search(String term, boolean active, int startIndex, int itemsToReturn) {
        String sqlCommand = "select x from Provider x WHERE x.status = :status ";

        if (term != null && term.length() > 0) {
            sqlCommand += "AND (x.lastName like :term  OR x.firstName like :term) ";
        }

        sqlCommand += " ORDER BY x.lastName,x.firstName";

        TypedQuery<Provider> q = entityManager().createQuery(sqlCommand, Provider.class);
        q.setParameter("status", active ? "1" : "0");
        if (term != null && term.length() > 0) {
            q.setParameter("term", term + "%");
        }
        q.setFirstResult(startIndex);
        q.setMaxResults(itemsToReturn);
        return q.getResultList();
    }

    @SuppressWarnings("unchecked")
    @NativeSql({"provider", "appointment"})
    @Override
    /**
     * Retrieves a list of provider numbers with appointments on the specified date.
     */
    public List<String> getProviderNosWithAppointmentsOnDate(Date appointmentDate) {
        Query query = entityManager().createNativeQuery(
                "SELECT p.provider_no FROM provider p WHERE p.provider_no IN (SELECT DISTINCT a.provider_no FROM appointment a WHERE a.appointment_date = :appointmentDate) AND p.status = '1'");
        query.setParameter("appointmentDate", new java.sql.Date(appointmentDate.getTime()));
        return (List<String>) query.getResultList();
    }

    /**
     * Gets a list of providers numbers based on the provided list of providers
     * numbers
     *
     * @param providerNumbers The list of providers numbers to get the related
     *                        objects for
     * @return A list of providers
     */
    @Override
    public List<Provider> getProvidersByIds(List<String> providerNumbers) {
        TypedQuery<Provider> query = entityManager().createQuery(
                "FROM Provider p WHERE p.providerNo IN (:providerNumbers)", Provider.class);
        query.setParameter("providerNumbers", providerNumbers);
        return query.getResultList();
    }

    /**
     * Gets a map of providers names with the providers number as the map key based on
     * the provided list of providers numbers
     *
     * @param providerNumbers A list of providers numbers to get the name map for
     * @return A map of providers names with their related providers number as the key
     */
    @Override
    public Map<String, String> getProviderNamesByIdsAsMap(List<String> providerNumbers) {
        Map<String, String> providerNameMap = new HashMap<>();
        List<Provider> providers = getProvidersByIds(providerNumbers);

        for (Provider provider : providers) {
            providerNameMap.put(provider.getProviderNo(), provider.getFullName());
        }

        return providerNameMap;
    }

    // --- DTO projection methods ---

    private static final String ACTIVE_PROVIDER_SUMMARIES_HQL =
            "SELECT NEW io.github.carlos_emr.carlos.provider.dto.ProviderSummaryDTO(p.providerNo, p.lastName, p.firstName, p.specialty, p.status, p.team) FROM Provider p WHERE p.status = '1' AND p.providerNo NOT LIKE '-%' ORDER BY p.lastName, p.firstName";

    private static final String PROVIDER_SUMMARY_BY_ID_HQL =
            "SELECT NEW io.github.carlos_emr.carlos.provider.dto.ProviderSummaryDTO(p.providerNo, p.lastName, p.firstName, p.specialty, p.status, p.team) FROM Provider p WHERE p.providerNo = :providerNo";

    private static final String PROVIDER_SUMMARIES_BY_IDS_HQL =
            "SELECT NEW io.github.carlos_emr.carlos.provider.dto.ProviderSummaryDTO(p.providerNo, p.lastName, p.firstName, p.specialty, p.status, p.team) FROM Provider p WHERE p.providerNo IN (:providerNumbers)";

    @Cacheable(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES)
    @Override
    public List<ProviderSummaryDTO> getActiveProviderSummaries() {
        TypedQuery<ProviderSummaryDTO> query = entityManager().createQuery(
                ACTIVE_PROVIDER_SUMMARIES_HQL, ProviderSummaryDTO.class);
        return Collections.unmodifiableList(new ArrayList<>(query.getResultList()));
    }

    @Override
    public ProviderSummaryDTO getProviderSummary(String providerNo) {
        if (providerNo == null || providerNo.isEmpty()) {
            return null;
        }
        org.springframework.cache.Cache cache = providerCache();
        String cacheKey = SUMMARY_BY_NO_PREFIX + providerNo;
        long generation = 0L;
        if (cache != null) {
            generation = io.github.carlos_emr.carlos.config.DaoCacheSupport.captureGeneration(cache);
            org.springframework.cache.Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return ProviderSummaryDTO.copyOf(io.github.carlos_emr.carlos.config.DaoCacheSupport.unwrapNullable(wrapper));
            }
        }
        TypedQuery<ProviderSummaryDTO> query = entityManager().createQuery(
                PROVIDER_SUMMARY_BY_ID_HQL, ProviderSummaryDTO.class);
        query.setParameter("providerNo", providerNo);
        query.setMaxResults(1);
        List<ProviderSummaryDTO> results = query.getResultList();
        ProviderSummaryDTO result = results.isEmpty() ? null : results.get(0);
        if (cache != null) {
            io.github.carlos_emr.carlos.config.DaoCacheSupport.putNullable(
                    cache, cacheKey, ProviderSummaryDTO.copyOf(result), generation);
            return ProviderSummaryDTO.copyOf(result);
        }
        return result;
    }

    @Override
    public Map<String, ProviderSummaryDTO> getProviderSummariesByIds(Collection<String> providerNumbers) {
        Map<String, ProviderSummaryDTO> map = new HashMap<>();
        if (providerNumbers == null || providerNumbers.isEmpty()) {
            return map;
        }
        TypedQuery<ProviderSummaryDTO> query = entityManager().createQuery(
                PROVIDER_SUMMARIES_BY_IDS_HQL, ProviderSummaryDTO.class);
        query.setParameter("providerNumbers", providerNumbers);
        for (ProviderSummaryDTO dto : query.getResultList()) {
            map.put(dto.getProviderNo(), dto);
        }
        return map;
    }
}
