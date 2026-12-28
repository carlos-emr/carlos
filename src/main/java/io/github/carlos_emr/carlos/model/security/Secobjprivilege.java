/**
 * Copyright (c) 2005, 2009 IBM Corporation and others.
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
 * Contributors:
 * <Quatro Group Software Systems inc.>  <OSCAR Team>
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.model.security;

@jakarta.persistence.Entity
@jakarta.persistence.Table(name = "secObjPrivilege")
@org.hibernate.annotations.DynamicInsert
@jakarta.persistence.Access(jakarta.persistence.AccessType.PROPERTY)
@jakarta.persistence.IdClass(Secobjprivilege.JpaId.class)
public class Secobjprivilege implements java.io.Serializable {

    // Fields

    // private SecobjprivilegeId id;
    private String roleusergroup;

    private Integer priority;
    private String providerNo;

    private String privilege_code;
    private String privilege_desc;

    private String objectname_code;
    private String objectname_desc;


    // Constructors

    /**
     * default constructor
     */
    public Secobjprivilege() {
    }

    /**
     * full constructor
     */
    public Secobjprivilege(String roleusergroup, String objectname,
                           String privilege, Integer priority, String providerNo) {
        this.roleusergroup = roleusergroup;
        this.objectname_code = objectname;
        this.privilege_code = privilege;
        setPriority(priority);
        this.providerNo = providerNo;
    }
    @jakarta.persistence.Transient

    public String getPrivilege_desc() {
        return privilege_desc;
    }

    public void setPrivilege_desc(String privilegeDesc) {
        this.privilege_desc = privilegeDesc;
    }
    @jakarta.persistence.Column(name = "priority", columnDefinition = "integer default 0")

    public Integer getPriority() {
        return this.priority;
    }

    public void setPriority(Integer priority) {
        this.priority = priority == null ? 0 : priority;
    }
    @jakarta.persistence.Column(name = "provider_no", length = 6)

    public String getProviderNo() {
        return this.providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }
    @jakarta.persistence.Id

    @jakarta.persistence.Column(name = "objectName", length = 100)

    public String getObjectname_code() {
        return objectname_code;
    }

    public void setObjectname_code(String objectname_code) {
        this.objectname_code = objectname_code;
    }
    @jakarta.persistence.Transient

    public String getObjectname_desc() {
        return objectname_desc;
    }

    public void setObjectname_desc(String objectname_desc) {
        this.objectname_desc = objectname_desc;
    }
    @jakarta.persistence.Column(name = "privilege", length = 100)

    public String getPrivilege_code() {
        return privilege_code;
    }

    public void setPrivilege_code(String privilege_code) {
        this.privilege_code = privilege_code;
    }
    @jakarta.persistence.Id

    @jakarta.persistence.Column(name = "roleUserGroup", length = 30)

    public String getRoleusergroup() {
        return roleusergroup;
    }

    public void setRoleusergroup(String roleusergroup) {
        this.roleusergroup = roleusergroup;
    }

    public boolean equals(Object other) {
        if ((this == other))
            return true;
        if ((other == null))
            return false;
        if (!(other instanceof Secobjprivilege))
            return false;
        Secobjprivilege castOther = (Secobjprivilege) other;

        return ((this.getRoleusergroup() == castOther.getRoleusergroup()) || (this
                .getRoleusergroup() != null
                && castOther.getRoleusergroup() != null && this
                .getRoleusergroup().equals(castOther.getRoleusergroup())))
                && ((this.getObjectname_code() == castOther.getObjectname_code()) || (this
                .getObjectname_code() != null
                && castOther.getObjectname_code() != null && this
                .getObjectname_code().equals(castOther.getObjectname_code())));
    }

    public int hashCode() {
        int result = 17;

        result = 37
                * result
                + (getRoleusergroup() == null ? 0 : this.getRoleusergroup()
                .hashCode());
        result = 37
                * result
                + (getObjectname_code() == null ? 0 : this.getObjectname_code()
                .hashCode());
        return result;
    }

    /**
     * Returns a detached copy of {@code source}, or {@code null} when {@code source} is {@code null}.
     *
     * @param source Secobjprivilege entity to copy, may be {@code null}
     * @return Secobjprivilege detached copy, or {@code null}
     */
    public static Secobjprivilege copyOf(Secobjprivilege source) {
        if (source == null) {
            return null;
        }
        Secobjprivilege copy = new Secobjprivilege();
        copy.roleusergroup = source.roleusergroup;
        copy.priority = source.priority;
        copy.providerNo = source.providerNo;
        copy.privilege_code = source.privilege_code;
        copy.privilege_desc = source.privilege_desc;
        copy.objectname_code = source.objectname_code;
        copy.objectname_desc = source.objectname_desc;
        return copy;
    }

    public static class JpaId implements java.io.Serializable {
        public String roleusergroup;
        public String objectname_code;

        public JpaId() {
        }

        public String getRoleusergroup() {
            return roleusergroup;
        }

        public void setRoleusergroup(String roleusergroup) {
            this.roleusergroup = roleusergroup;
        }

        public String getObjectname_code() {
            return objectname_code;
        }

        public void setObjectname_code(String objectname_code) {
            this.objectname_code = objectname_code;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof JpaId other)) return false;
            return java.util.Objects.equals(roleusergroup, other.roleusergroup) && java.util.Objects.equals(objectname_code, other.objectname_code);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(roleusergroup, objectname_code);
        }
    }
}
