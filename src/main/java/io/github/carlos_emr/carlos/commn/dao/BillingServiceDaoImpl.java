/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
package io.github.carlos_emr.carlos.commn.dao;

import java.sql.Connection;
import java.text.DateFormat;
import java.text.ParseException;

import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.LockModeType;

import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.commn.NativeSql;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.SecObjectName;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import org.hibernate.Session;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.interceptor.SimpleKey;
import org.springframework.stereotype.Repository;

import io.github.carlos_emr.carlos.util.UtilDateUtilities;

@Repository
@SuppressWarnings("unchecked")
public class BillingServiceDaoImpl extends AbstractDaoImpl<BillingService> implements BillingServiceDao {

    private static final String SLI_PREFIX = "bs:sli:";
    private static final String BY_CODE_REGION_PREFIX = "bs:cr:";
    private static final String BY_SERVICE_CODE_PREFIX = "bs:sc:";
    private static final String SEARCH_DESC_PREFIX = "bs:desc:";
    private static final String LATEST_FEE_PREFIX = "bs:lf:";
    private static final String MAGIC_PREFIX = "bs:magic:";
    private static final String CODE_DESC_PREFIX = "bs:cdesc:";

    private CacheManager cacheManager;

    private static String legacyText(Object value) {
        return org.apache.commons.lang3.StringUtils.trimToEmpty(io.github.carlos_emr.carlos.util.NativeQueryValues.asString(value));
    }

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    private Cache billingCache() {
        return DaoCacheSupport.resolveCache(cacheManager, CacheConfig.BILLING_SERVICES);
    }

    private static String formatDateKey(Date date) {
        if (date instanceof java.sql.Date sqlDate) {
            return sqlDate.toLocalDate().toString();
        }
        return Instant.ofEpochMilli(date.getTime()).atZone(ZoneId.systemDefault()).toLocalDate().toString();
    }

    private static List<BillingService> copyList(List<BillingService> source) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<>(0);
        }
        List<BillingService> copies = new ArrayList<>(source.size());
        for (BillingService item : source) {
            copies.add(BillingService.copyOf(item));
        }
        return copies;
    }

    @Override
    public List<TimeRule> findTimeRules() {
        // TINYINT(1) otherwise becomes Boolean; billing validation requires the legacy "0"/"1" flags.
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery("SELECT billingservice_no,CAST(timeRange AS SIGNED) FROM billing_msp_servicecode_times", Object[].class).getResultList();
        return rows.stream().map(row -> new TimeRule(legacyText(row[0]), legacyText(row[1]))).toList();
    }

    @Override
    public List<ConditionRule> findConditionRules(String serviceCode) {
        return findConditionRules(serviceCode, true);
    }

    @Override
    public List<ConditionRule> findAllConditionRules() {
        return findConditionRules(null, false);
    }

    private List<ConditionRule> findConditionRules(String serviceCode, boolean filterByCode) {
        Query query = entityManager.createNativeQuery("SELECT serviceCode,conditionCode FROM billing_service_code_conditions"
                + (filterByCode ? " WHERE serviceCode=?1" : ""), Object[].class);
        if (filterByCode) query.setParameter(1, serviceCode);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();
        return rows.stream().map(row -> new ConditionRule(legacyText(row[0]), legacyText(row[1]))).toList();
    }

    @Override
    public List<String> findVisitTypes() {
        @SuppressWarnings("unchecked")
        List<?> rows = entityManager.createNativeQuery("SELECT visittype FROM billingvisit").getResultList();
        return rows.stream().map(BillingServiceDaoImpl::legacyText).toList();
    }

    @Override
    public List<CodeDescription> findCodeDescriptions(String descriptionPrefix) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery("SELECT service_code,description FROM billingservice WHERE description LIKE ?1", Object[].class)
                .setParameter(1, descriptionPrefix + "%").getResultList();
        return rows.stream().map(row -> new CodeDescription(legacyText(row[0]), legacyText(row[1]))).toList();
    }

    @Override
    public String findFirstPrice(String serviceCode) {
        List<?> rows = entityManager.createNativeQuery("SELECT value FROM billingservice WHERE service_code=?1")
                .setParameter(1, serviceCode).setMaxResults(1).getResultList();
        return rows.isEmpty() ? null : legacyText(rows.get(0));
    }
    static public final String BC = "BC";

    public BillingServiceDaoImpl() {
        super(BillingService.class);
    }

    public List<BillingService> getBillingCodeAttr(String serviceCode) {

        String sql = "SELECT b FROM BillingService b where b.serviceCode=?1" +
                " AND b.billingserviceNo = (SELECT MAX(b2.billingserviceNo) from BillingService b2" +
                " where b.serviceCode = b2.serviceCode and b2.billingserviceDate <= ?2)";
        Query q = entityManager.createQuery(sql);
        q.setParameter(1, serviceCode);
        q.setParameter(2, new Date());


        List<BillingService> results = q.getResultList();

        return results;
    }

    public boolean codeRequiresSLI(String code) {
        Cache cache = billingCache();
        String cacheKey = null;
        if (cache != null && code != null) {
            cacheKey = SLI_PREFIX + code;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return Boolean.TRUE.equals(wrapper.get());
            }
        }
        Query query = entityManager.createQuery("select bs  from BillingService bs where bs.serviceCode like (?1) and sliFlag = TRUE");
        query.setParameter(1, code + "%");


        List<BillingService> list = query.getResultList();
        boolean result = !list.isEmpty();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, result);
        }
        return result;
    }

    public List<BillingService> findBillingCodesByCode(String code, String region) {
        Cache cache = billingCache();
        SimpleKey cacheKey = null;
        if (cache != null && code != null && region != null) {
            cacheKey = new SimpleKey(BY_CODE_REGION_PREFIX, code, region);
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return copyList((List<BillingService>) wrapper.get());
            }
        }
        Query query = entityManager.createQuery("select bs  from BillingService bs where bs.serviceCode like (?1) and region = (?2) order by bs.billingserviceDate");
        query.setParameter(1, code + "%");
        query.setParameter(2, region);


        List<BillingService> list = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, Collections.unmodifiableList(copyList(list)));
            return copyList(list);
        }
        return list;
    }

    public List<BillingService> findByServiceCode(String code) {
        Cache cache = billingCache();
        String cacheKey = null;
        if (cache != null && code != null) {
            cacheKey = BY_SERVICE_CODE_PREFIX + code;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return copyList((List<BillingService>) wrapper.get());
            }
        }
        Query query = entityManager.createQuery("select bs  from BillingService bs where bs.serviceCode = ?1 order by bs.billingserviceDate desc");
        query.setParameter(1, code);


        List<BillingService> list = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, Collections.unmodifiableList(copyList(list)));
            return copyList(list);
        }
        return list;
    }

    @CacheEvict(value = {CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}, allEntries = true)
    @Override
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public boolean persistPrivateCodeIfAbsent(BillingService code) {
        if (code.getServiceCode() == null || !code.getServiceCode().startsWith("_")) {
            throw new IllegalArgumentException("A private billing code is required");
        }
        // This seeded object is a stable coordination row even before the first private code exists.
        // Its database lock spans the lookup, insert and commit, including on other application servers.
        lockBillingAdministration("Private billing code coordination row is missing");
        // Use a current locking read. A stale-snapshot refusal propagates for rollback and HTTP 409.
        boolean exists = !entityManager.createQuery(
                        "SELECT b FROM BillingService b WHERE b.serviceCode = :code", BillingService.class)
                .setParameter("code", code.getServiceCode()).setMaxResults(1)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList().isEmpty();
        if (exists) return false;
        persist(code);
        return true;
    }

    @CacheEvict(value = {CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}, allEntries = true)
    @Override
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void lockForDatedFeeWrite() {
        int isolation = entityManager.unwrap(Session.class).doReturningWork(Connection::getTransactionIsolation);
        if (isolation != Connection.TRANSACTION_READ_COMMITTED) {
            throw new BillingValidationException(
                    "The fee change could not obtain a current view of the service code. Nothing was saved.");
        }
        lockBillingAdministration("Dated billing code coordination row is missing");
    }

    private void lockBillingAdministration(String missingMessage) {
        if (entityManager.find(SecObjectName.class, "_admin.billing", LockModeType.PESSIMISTIC_WRITE) == null) {
            throw new IllegalStateException(missingMessage);
        }
    }

    public List<BillingService> findByServiceCodeAndDate(String code, Date date) {
        Query query = entityManager.createQuery("select bs  from BillingService bs where bs.serviceCode = ?1 and bs.billingserviceDate = ?2 order by bs.billingserviceDate desc");
        query.setParameter(1, code);
        query.setParameter(2, date);


        List<BillingService> list = query.getResultList();
        return list;
    }


    public List<BillingService> findByServiceCodes(List<String> codes) {
        Query query = entityManager.createQuery("select bs  from BillingService bs where bs.serviceCode IN (?1) order by bs.billingserviceDate desc");
        query.setParameter(1, codes);


        List<BillingService> list = query.getResultList();
        return list;
    }

    public List<io.github.carlos_emr.carlos.billings.ca.on.dto.PrivateBillingCode> finAllPrivateCodes() {
        // Private codes are prefixed with a literal "_". Explicit ESCAPE '!' avoids dialect
        // ambiguity (MariaDB defaults to '\', H2 has no default escape) while keeping the
        // leading-prefix predicate sargable on billingservice_service_code_index.
        String sql = "select new io.github.carlos_emr.carlos.billings.ca.on.dto.PrivateBillingCode(bs.serviceCode, bs.description) from BillingService bs where bs.serviceCode like '!_%' escape '!'";
        jakarta.persistence.TypedQuery<io.github.carlos_emr.carlos.billings.ca.on.dto.PrivateBillingCode> query =
                entityManager.createQuery(sql, io.github.carlos_emr.carlos.billings.ca.on.dto.PrivateBillingCode.class);
        return query.getResultList();
    }


    public List<BillingService> findBillingCodesByCode(String code, String region, int order) {
        return findBillingCodesByCode(code, region, new Date(), order);
    }

    public List<BillingService> findBillingCodesByCode(String code, String region, Date billingDate, int order) {
        String orderByClause = order == 1 ? "desc" : "";
        Query query = entityManager
                .createQuery("select bs  from BillingService bs where bs.region = (?1) and bs.serviceCode like (?2) and bs.billingserviceDate = (select max(b2.billingserviceDate) from BillingService b2 where b2.serviceCode = bs.serviceCode and b2.billingserviceDate <= (?3))  order by bs.serviceCode "
                        + orderByClause); // (:order) ");
        query.setParameter(1, region);
        query.setParameter(2, code + "%");
        query.setParameter(3, billingDate);
        // query.setParameter("order", orderByClause);


        List<BillingService> list = query.getResultList();

        return list;
    }

    public String searchDescBillingCode(String code, String region) {
        Cache cache = billingCache();
        SimpleKey cacheKey = null;
        if (cache != null && code != null && region != null) {
            cacheKey = new SimpleKey(SEARCH_DESC_PREFIX, code, region, LocalDate.now(ZoneId.systemDefault()));
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return (String) wrapper.get();
            }
        }

        Query query = entityManager.createQuery("select bs  from BillingService bs where bs.description <> '' AND bs.description <> '----' AND bs.region = (?1) and bs.serviceCode like (?2) and bs.billingserviceDate = (select max(b2.billingserviceDate) from BillingService b2 where b2.serviceCode = bs.serviceCode and b2.billingserviceDate <= (?3))  order by bs.billingserviceDate desc");
        query.setParameter(1, region);
        query.setParameter(2, code + "%");
        query.setParameter(3, Calendar.getInstance().getTime());


        List<BillingService> list = query.getResultList();
        String result = list.isEmpty() ? "----" : list.get(0).getDescription();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, result);
        }
        return result;
    }

    public List<BillingService> search(String str, String region, Date billingDate) {

        Query query = entityManager.createQuery("select bs from BillingService bs where bs.region = (?1) and (bs.serviceCode like (?2) or bs.description like (?2)) and bs.billingserviceDate = (select max(b2.billingserviceDate) from BillingService b2 where b2.serviceCode = bs.serviceCode and b2.billingserviceDate <= (?3))");
        query.setParameter(1, region);
        query.setParameter(2, str);
        query.setParameter(3, billingDate);
        // String sql = "select * from billingservice where service_code like '"+str+"' or description like '%"+str+"%' ";


        List<BillingService> list = query.getResultList();
        return list;
    }

    public BillingService searchBillingCode(String str, String region) {
        return searchBillingCode(str, region, new Date());
    }

    public BillingService searchBillingCode(String str, String region, Date billingDate) {
        Query query = entityManager.createQuery("select bs from BillingService bs where bs.region = (?1) and bs.serviceCode like (?2) and bs.billingserviceDate = (select max(b2.billingserviceDate) from BillingService b2 where b2.serviceCode = bs.serviceCode and b2.billingserviceDate <= (?3))");

        query.setParameter(1, region);
        query.setParameter(2, str + "%");
        query.setParameter(3, billingDate);


        List<BillingService> list = query.getResultList();
        if (list == null || list.size() < 1) {
            return null;
        }

        return list.get(list.size() - 1);
    }

    @Override
    public BillingService findLatestFee(String code, String region, Date serviceDate) {
        Cache cache = billingCache();
        SimpleKey cacheKey = null;
        if (cache != null && code != null && region != null && serviceDate != null) {
            cacheKey = new SimpleKey(LATEST_FEE_PREFIX, code, region, formatDateKey(serviceDate));
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return BillingService.copyOf(DaoCacheSupport.unwrapNullable(wrapper));
            }
        }
        BillingService result = entityManager.createQuery("select bs from BillingService bs"
                        + " where bs.serviceCode = :code and bs.region = :region and bs.billingserviceDate <= :day"
                        + " order by bs.billingserviceDate desc, bs.billingserviceNo desc", BillingService.class)
                .setParameter("code", code)
                .setParameter("region", region)
                .setParameter("day", serviceDate)
                .setMaxResults(1)
                .getSingleResultOrNull();
        if (cache != null && cacheKey != null) {
            DaoCacheSupport.putNullable(cache, cacheKey, BillingService.copyOf(result));
            return BillingService.copyOf(result);
        }
        return result;
    }

    public BillingService searchPrivateBillingCode(String privateCode, Date billingDate) {

        Query query = entityManager.createQuery("select bs from BillingService bs where bs.region is null and bs.serviceCode = ?1 and bs.billingserviceDate = (select max(b2.billingserviceDate) from BillingService b2 where b2.serviceCode = bs.serviceCode and b2.billingserviceDate <= (?2))");

        query.setParameter(1, privateCode);
        query.setParameter(2, billingDate);

        return getSingleResultOrNull(query);
    }

    @CacheEvict(value = {CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}, allEntries = true)
    public boolean editBillingCodeDesc(String desc, String val, Integer codeId) {
        boolean retval = true;
        BillingService billingservice = find(codeId);
        billingservice.setValue(val);
        billingservice.setDescription(desc);
        merge(billingservice);
        return retval;
    }

    @CacheEvict(value = {CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}, allEntries = true)
    public boolean editBillingCode(String val, Integer codeId) {
        boolean retval = true;
        BillingService billingservice = find(codeId);
        billingservice.setValue(val);
        merge(billingservice);
        return retval;
    }

    @CacheEvict(value = {CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}, allEntries = true)
    public boolean insertBillingCode(String code, String date, String description, String termDate, String region) {
        boolean retval = true;
        BillingService bs = new BillingService();
        bs.setServiceCode(code);
        bs.setDescription(description);
        bs.setTerminationDate(UtilDateUtilities.StringToDate(termDate));
        bs.setBillingserviceDate(UtilDateUtilities.StringToDate(date));
        bs.setRegion(region);
        bs.setGstFlag(false);
        bs.setSliFlag(false);
        entityManager.persist(bs);
        return retval;
    }

    public Date getLatestServiceDate(Date endDate, String serviceCode) {
        String sql = "select max(bs.billingserviceDate) from BillingService bs where bs.billingserviceDate <= ?1 and bs.serviceCode = ?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, endDate);
        query.setParameter(2, serviceCode);
        Date date = (Date) query.getSingleResult();
        return date;
    }

    public Object[] getUnitPrice(String bcode, Date date) {
        String sql = "select bs from BillingService bs where bs.serviceCode = ?1 and bs.billingserviceDate = ?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, bcode);
        query.setParameter(2, getLatestServiceDate(date, bcode));


        List<BillingService> results = query.getResultList();

        if (results.size() > 0) {
            BillingService bs = results.get(0);
            return new Object[]{bs.getValue(), bs.getGstFlag()};
        } else
            return null;
    }

    public String getUnitPercentage(String bcode, Date date) {
        String sql = "select bs from BillingService bs where bs.serviceCode = ?1 and bs.billingserviceDate = ?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, bcode);
        query.setParameter(2, getLatestServiceDate(date, bcode));


        List<BillingService> results = query.getResultList();

        if (results.size() > 0) {
            return results.get(0).getPercentage();
        } else {
            return null;
        }
    }


    public List<BillingService> findBillingCodesByFontStyle(Integer styleId) {
        String sql = "select bs from BillingService bs where bs.displayStyle = ?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, styleId);

        return query.getResultList();
    }


    public List<BillingService> findByRegionGroupAndType(String billRegion, String serviceGroup, String serviceType) {
        Query query = entityManager.createQuery("SELECT b FROM BillingService b, CtlBillingService c" +
                " WHERE b.serviceCode= c.serviceCode and b.region= ?1 and c.serviceGroup= ?2" +
                " AND c.serviceType = ?3 order by c.serviceOrder");
        query.setParameter(1, billRegion);
        query.setParameter(2, serviceGroup);
        query.setParameter(3, serviceType);
        return query.getResultList();
    }

    public List<BillingService> findByServiceCodeOrDescription(String serviceCode) {
        TypedQuery<BillingService> query = createQuery("bs", "bs.serviceCode like ?1 or bs.description like ?2");
        query.setParameter(1, serviceCode);
        query.setParameter(2, "%" + serviceCode + "%");
        return query.getResultList();
    }

    @NativeSql("billingservice")
    public List<BillingService> findMostRecentByServiceCode(String serviceCode) {
        Query query = entityManager.createNativeQuery("select * from billingservice b where b.service_code like ?1 and b.billingservice_date = " +
                "(select max(b2.billingservice_date) from billingservice b2 where b2.service_code = b.service_code and b2.billingservice_date <= now())", BillingService.class);
        query.setParameter(1, serviceCode + "%");
        return query.getResultList();
    }

    public List<BillingService> findAll() {
        Query query = entityManager.createQuery("FROM BillingService bs ORDER BY TRIM(bs.description)");
        return query.getResultList();
    }


    public List<Object[]> findSomethingByBillingId(Integer billingNo) {
        String sql = "SELECT bs, w, b FROM BillingService bs, Wcb w, Billing b WHERE w.billingNo = b.id AND w.billingNo = ?1 AND w.status = 'O' AND b.status IN ('O', 'W') AND bs.serviceCode = w.feeItem";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, billingNo);
        return query.getResultList();

    }

    public List<BillingService> findGst(String code, Date date) {
        String sql = "FROM BillingService b " +
                "WHERE b.serviceCode = ?1 " +
                "AND b.billingserviceDate = " +
                "(" +
                "SELECT MAX(b2.billingserviceDate) FROM BillingService b2 " +
                "	WHERE b2.serviceCode = ?1 " +
                "	AND b2.billingserviceDate <= ?2" +
                ")";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, code);
        query.setParameter(2, date);
        return query.getResultList();
    }

    public List<BillingService> search_service_code(String code, String code1, String code2, String desc, String desc1, String desc2) {
        String sql = "select b from BillingService b where (b.serviceCode like ?1 or b.serviceCode like ?2 or b.serviceCode like ?3 or b.description like ?4 or b.description like ?5 or b.description like ?6) and b.id = (select max(b2.id) from BillingService b2 where b2.serviceCode = b.serviceCode)";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, code);
        query.setParameter(2, code1);
        query.setParameter(3, code2);
        query.setParameter(4, desc);
        query.setParameter(5, desc1);
        query.setParameter(6, desc2);

        return query.getResultList();
    }

    public List<BillingService> findByServiceCodeAndLatestDate(String serviceCode, Date date) {
        String sql =
                "FROM BillingService bs WHERE bs.serviceCode = ?1" +
                        "AND bs.billingserviceDate = (" +
                        "	SELECT MAX(bss.billingserviceDate) FROM BillingService bss " +
                        "	WHERE bss.billingserviceDate <= ?2" +
                        "	AND bss.serviceCode = ?3" +
                        ")";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, serviceCode);
        query.setParameter(2, date);
        query.setParameter(3, serviceCode);
        return query.getResultList();
    }

    public List<io.github.carlos_emr.carlos.billings.ca.on.dto.ServiceCodeMagicRow> findBillingServiceAndCtlBillingServiceByMagic(String serviceType, String serviceGroup, Date billReferenceDate) {
        Cache cache = billingCache();
        SimpleKey cacheKey = null;
        if (cache != null && serviceType != null && serviceGroup != null && billReferenceDate != null) {
            cacheKey = new SimpleKey(MAGIC_PREFIX, serviceType, serviceGroup, formatDateKey(billReferenceDate));
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return new ArrayList<>((List<io.github.carlos_emr.carlos.billings.ca.on.dto.ServiceCodeMagicRow>) wrapper.get());
            }
        }
        String sql = "SELECT new io.github.carlos_emr.carlos.billings.ca.on.dto.ServiceCodeMagicRow(b.serviceCode, b.description, b.value, b.percentage, b.displayStyle, b.sliFlag, c.serviceType, c.serviceGroupName) FROM BillingService b, CtlBillingService c WHERE c.serviceCode = b.serviceCode AND c.status='A' AND c.serviceType = ?1 AND c.serviceGroup = ?2 AND b.billingserviceDate in (SELECT MAX(b2.billingserviceDate) FROM BillingService b2 WHERE b2.billingserviceDate <= ?3 AND b2.serviceCode = b.serviceCode) AND b.billingserviceNo = (SELECT MAX(b3.billingserviceNo) FROM BillingService b3 WHERE b3.billingserviceDate = b.billingserviceDate AND b3.serviceCode = b.serviceCode) ORDER BY c.serviceOrder";
        jakarta.persistence.TypedQuery<io.github.carlos_emr.carlos.billings.ca.on.dto.ServiceCodeMagicRow> query =
                entityManager.createQuery(sql, io.github.carlos_emr.carlos.billings.ca.on.dto.ServiceCodeMagicRow.class);
        query.setParameter(1, serviceType);
        query.setParameter(2, serviceGroup);
        query.setParameter(3, billReferenceDate);
        List<io.github.carlos_emr.carlos.billings.ca.on.dto.ServiceCodeMagicRow> results = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, List.copyOf(results));
            return new ArrayList<>(results);
        }
        return results;
    }

    public List<Object> findBillingCodesByCodeAndTerminationDate(String serviceCode, Date serviceDate) {
        // Latest-effective-row rule, as findBillingServiceAndCtlBillingServiceByMagic applies it:
        // the row in effect on the service date is the one with the
        // greatest billingserviceDate on or before that date, breaking ties by billingserviceNo.
        // Checking termination on that row only (rather than on any row for the code)
        // also excludes a fee whose first row takes
        // effect after the service date, which the form's date-filtered lookups already hide.
        String sql = "SELECT DISTINCT(bs.serviceCode) FROM BillingService bs"
                + " WHERE bs.serviceCode = ?1"
                + " AND bs.terminationDate > ?2"
                + " AND bs.billingserviceDate = (SELECT MAX(b2.billingserviceDate) FROM BillingService b2"
                + "     WHERE b2.serviceCode = ?1 AND b2.billingserviceDate <= ?2)"
                + " AND bs.billingserviceNo = (SELECT MAX(b3.billingserviceNo) FROM BillingService b3"
                + "     WHERE b3.serviceCode = bs.serviceCode AND b3.billingserviceDate = bs.billingserviceDate)";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, serviceCode);
        query.setParameter(2, serviceDate);
        return query.getResultList();
    }

    public String getCodeDescription(String val, String billReferalDate) {
        Cache cache = billingCache();
        SimpleKey cacheKey = null;
        if (cache != null && val != null && billReferalDate != null) {
            cacheKey = new SimpleKey(CODE_DESC_PREFIX, val, billReferalDate);
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return DaoCacheSupport.unwrapNullable(wrapper);
            }
        }
        DateFormat df = new SimpleDateFormat("yyyy-MM-dd");

        Date serviceDate;
        try {
            serviceDate = df.parse(billReferalDate);
        } catch (ParseException e1) {
            return null;
        }

        String sql = "select x from BillingService x where x.serviceCode=?1 and x.billingserviceDate = (select max(y.billingserviceDate) from BillingService y where y.billingserviceDate <=?2 and y.serviceCode =?3)";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, val);
        query.setParameter(2, serviceDate);
        query.setParameter(3, val);
        String retval = null;

        List<BillingService> billingServices = query.getResultList();
        if (billingServices.size() > 0) {
            BillingService b = billingServices.get(0);
            retval = b.getDescription();

            Date tDate = b.getTerminationDate();
            if (tDate.before(serviceDate)) {
                retval = BillingONItem.DEFUNCT_FEE;
            }
        }

        if (cache != null && cacheKey != null) {
            DaoCacheSupport.putNullable(cache, cacheKey, retval);
        }
        return retval;
    }

    @CacheEvict(value = {CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}, allEntries = true)
    @Override
    public void persist(AbstractModel<?> o) { super.persist(o); }

    @CacheEvict(value = {CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}, allEntries = true)
    @Override
    public void merge(AbstractModel<?> o) { super.merge(o); }

    @CacheEvict(value = {CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}, allEntries = true)
    @Override
    public void remove(AbstractModel<?> o) { super.remove(o); }

    @CacheEvict(value = {CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}, allEntries = true)
    @Override
    public boolean remove(Object id) { return super.remove(id); }

    @CacheEvict(value = {CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}, allEntries = true)
    @Override
    public BillingService saveEntity(BillingService entity) { return super.saveEntity(entity); }

    @CacheEvict(value = {CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<BillingService> oList) { try { super.batchPersist(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG); } }

    @CacheEvict(value = {CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<BillingService> oList, int batchSize) { try { super.batchPersist(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG); } }

    @CacheEvict(value = {CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<BillingService> oList) { try { super.batchRemove(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG); } }

    @CacheEvict(value = {CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<BillingService> oList, int batchSize) { try { super.batchRemove(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG); } }

    @CacheEvict(value = {CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}, allEntries = true)
    @Override public void batchPersistAtomically(List<BillingService> list) { super.batchPersistAtomically(list); }
    @CacheEvict(value = {CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}, allEntries = true)
    @Override public void batchPersistAtomically(List<BillingService> list, int size) { super.batchPersistAtomically(list, size); }
    @CacheEvict(value = {CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}, allEntries = true)
    @Override public void batchRemoveAtomically(List<BillingService> list) { super.batchRemoveAtomically(list); }
    @CacheEvict(value = {CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}, allEntries = true)
    @Override public void batchRemoveAtomically(List<BillingService> list, int size) { super.batchRemoveAtomically(list, size); }
    @CacheEvict(value = {CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<BillingService> list) { try { super.batchPersistWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG); } }
    @CacheEvict(value = {CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<BillingService> list, int size) { try { super.batchPersistWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG); } }
    @CacheEvict(value = {CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<BillingService> list) { try { super.batchRemoveWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG); } }
    @CacheEvict(value = {CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG}, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<BillingService> list, int size) { try { super.batchRemoveWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_SERVICES, CacheConfig.CTL_BILLING_CONFIG); } }
}
