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


package io.github.carlos_emr.carlos.billings.ca.bc.data;

import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * @author root
 */
public final class BillingCodeData {
    /** The end date of a code that has no planned end. */
    static final String OPEN_ENDED_TERMINATION_DATE = "9999-12-31";

    /**
     * DAO used for billing service persistence operations.
     */
    private final BillingServiceDao billingServiceDao;

    /**
     * Creates a new instance of BillingCodeData
     */
    public BillingCodeData() {
        this((BillingServiceDao) SpringUtils.getBean(BillingServiceDao.class));
    }

    /**
     * Creates a new instance backed by the supplied DAO. Package-private for testing.
     *
     * @param billingServiceDao BillingServiceDao the DAO to use for billing service persistence operations
     */
    BillingCodeData(BillingServiceDao billingServiceDao) {
        this.billingServiceDao = billingServiceDao;
    }

    public List<BillingService> search(String str, Date date) {
        return billingServiceDao.search(str, "BC", date);
    }

    public boolean addBillingCode(String code, String desc, String val) {
        boolean retval = true;
        BillingService billingService = new BillingService();

        billingService.setServiceCompositecode("");
        billingService.setServiceCode(code);
        billingService.setDescription(desc);
        billingService.setValue(val);
        billingService.setPercentage("");
        billingService.setBillingserviceDate(new Date());
        // Open-ended, as Ontario's add stores it; a NULL end date breaks the code's Edit page.
        billingService.setTerminationDate(ConversionUtils.fromDateString(OPEN_ENDED_TERMINATION_DATE));
        billingService.setRegion("BC");
        billingService.setAnaesthesia("00");
        billingService.setGstFlag(false);
        billingService.setSliFlag(false);
        billingServiceDao.persist(billingService);
        return retval;
    }

    public boolean updateBillingCodePrice(String code, String val) {
        boolean retval = true;
        BillingService billingservice = billingServiceDao.searchBillingCode(code, "BC");
        billingservice.setBillingserviceNo(0);
        billingservice.setBillingserviceDate(new Date());
        billingservice.setValue(val);
        billingServiceDao.merge(billingservice);
        return retval;
    }


    public BillingService getBillingCodeByCode(String code, Date date) {
        List list = billingServiceDao.findBillingCodesByCode(code, BillingServiceDao.BC, date, 1);

        //List list = codeSearch("select * from billingservice where service_code like '" +code + "'" );
        if (list == null || list.size() == 0) {
            return null;
        }
        return (BillingService) list.get(0);

    }


    public BillingService getBillingCodeByCode(String code) {
        List list = billingServiceDao.findBillingCodesByCode(code, "BC");
        //List list = codeSearch("select * from billingservice where service_code like '" +code + "'" );
        if (list == null || list.size() == 0) {
            return null;
        }
        return (BillingService) list.get(0);
    }
}
