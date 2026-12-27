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
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "secObjPrivilege")
public class SecObjPrivilege extends AbstractModel<SecObjPrivilegePrimaryKey> {

    @EmbeddedId
    private SecObjPrivilegePrimaryKey id;

    private String privilege = "|0|";
    private int priority = 0;
    @Column(name = "provider_no")
    private String providerNo = null;

    public SecObjPrivilegePrimaryKey getId() {
        return id;
    }


    public void setId(SecObjPrivilegePrimaryKey id) {
        this.id = id;
    }


    public String getPrivilege() {
        return privilege;
    }

    public void setPrivilege(String privilege) {
        this.privilege = privilege;
    }

    public int getPriority() {
        return priority;
    }

    public void setPriority(int priority) {
        this.priority = priority;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    /**
     * Returns a detached copy of {@code source} with an independent primary key instance, or
     * {@code null} when {@code source} is {@code null}.
     *
     * @param source SecObjPrivilege entity to copy, may be {@code null}
     * @return SecObjPrivilege detached copy, or {@code null}
     */
    public static SecObjPrivilege copyOf(SecObjPrivilege source) {
        if (source == null) {
            return null;
        }
        SecObjPrivilege copy = new SecObjPrivilege();
        if (source.id != null) {
            copy.id = new SecObjPrivilegePrimaryKey(source.id.getRoleUserGroup(), source.id.getObjectName());
        }
        copy.privilege = source.privilege;
        copy.priority = source.priority;
        copy.providerNo = source.providerNo;
        return copy;
    }

}
