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


package io.github.carlos_emr.carlos.commn.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "ctl_billingservice")
public class CtlBillingService extends AbstractModel<Integer> {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "servicetype_name")
    private String serviceTypeName;
    @Column(name = "servicetype")
    private String serviceType;
    @Column(name = "service_code")
    private String serviceCode;
    @Column(name = "service_group_name")
    private String serviceGroupName;
    @Column(name = "service_group")
    private String serviceGroup;
    private String status;
    @Column(name = "service_order")
    private int serviceOrder;

    @Override
    public Integer getId() {
        return id;
    }


    public String getServiceTypeName() {
        return serviceTypeName;
    }


    public void setServiceTypeName(String serviceTypeName) {
        this.serviceTypeName = serviceTypeName;
    }


    public String getServiceType() {
        return serviceType;
    }


    public void setServiceType(String serviceType) {
        this.serviceType = serviceType;
    }


    public String getServiceCode() {
        return serviceCode;
    }


    public void setServiceCode(String serviceCode) {
        this.serviceCode = serviceCode;
    }


    public String getServiceGroupName() {
        return serviceGroupName;
    }


    public void setServiceGroupName(String serviceGroupName) {
        this.serviceGroupName = serviceGroupName;
    }


    public String getServiceGroup() {
        return serviceGroup;
    }


    public void setServiceGroup(String serviceGroup) {
        this.serviceGroup = serviceGroup;
    }


    public String getStatus() {
        return status;
    }


    public void setStatus(String status) {
        this.status = status;
    }


    public int getServiceOrder() {
        return serviceOrder;
    }


    public void setServiceOrder(int serviceOrder) {
        this.serviceOrder = serviceOrder;
    }

    /**
     * Returns a detached copy of {@code source}, or {@code null} when {@code source} is {@code null}.
     *
     * @param source CtlBillingService entity to copy, may be {@code null}
     * @return CtlBillingService detached copy, or {@code null}
     */
    public static CtlBillingService copyOf(CtlBillingService source) {
        if (source == null) {
            return null;
        }
        CtlBillingService copy = new CtlBillingService();
        copy.id = source.id;
        copy.serviceTypeName = source.serviceTypeName;
        copy.serviceType = source.serviceType;
        copy.serviceCode = source.serviceCode;
        copy.serviceGroupName = source.serviceGroupName;
        copy.serviceGroup = source.serviceGroup;
        copy.status = source.status;
        copy.serviceOrder = source.serviceOrder;
        return copy;
    }

}
