/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.form;

import java.sql.SQLException;
import java.util.Properties;

/**
 * JPA-backed form record for the Consultant Letterhead clinical form ({@code formConsult}),
 * retaining the provider and specialist lookup helpers invoked directly by {@code formConsultant.jsp}.
 */
public class FrmConsultantRecord extends ClinicalForm {

    public FrmConsultantRecord() {
        super(ClinicalForms.CONSULTANT);
    }

    FrmConsultantRecord(ClinicalFormService service) {
        super(ClinicalForms.CONSULTANT, service);
    }

    public Properties getDocInfo(Properties props, String billingreferral_no) {
        return service().populateConsultantSpecialist(props, billingreferral_no);
    }

    public String getProvName(int provider_no) throws SQLException {
        return getProvName(Integer.toString(provider_no));
    }

    public String getProvName(String providerNo) {
        return service().findConsultantProviderName(providerNo);
    }

    public Properties getInitRefDoc(Properties props, int demo_no) throws SQLException {
        return service().populateConsultantInitialRefDoc(props, demo_no);
    }
}
