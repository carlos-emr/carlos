/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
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


/*
 * Created on 2005-6-1
 */
package io.github.carlos_emr.carlos.log;

/**
 * @author yilee18
 */
public class LogConst {
    public static final String LOGIN = "log in";
    public static final String LOGOUT = "log out";
    public static final String READ = "read";
    public static final String ADD = "add";
    public static final String SAVE_ATTEMPT = "SAVE_ATTEMPT";
    public static final String UPDATE = "update";
    public static final String DELETE = "delete";
    public static final String DISCONTINUE = "discontinue";
    public static final String ARCHIVE = "archive";
    public static final String REPRINT = "reprint";
    public static final String REVIEWED = "reviewed";
    public static final String ACK = "acknowledge";
    public static final String NORIGHT = "no right";
    public static final String EDIT = "edit";
    public static final String REPRESCRIBE = "represcribe";
    public static final String VERIFY = "verify";
    public static final String REFUSED = "refused";
    public static final String UNLINK = "unlink";
    public static final String REASSIGN_PATIENT = "reassign patient";
    public static final String SENT = "sent";
    public static final String EXPORT = "export";
    /**
     * A CDS import wrote a unit of the patient's chart (see cds_import_event for its outcome), or a
     * user imported an OLIS report ({@link #CON_OLIS}).
     */
    public static final String IMPORT = "import";
    /**
     * A CDS import of the patient's chart was abandoned before it completed and its hold was
     * released; the chart keeps only the units committed before the stop.
     */
    public static final String IMPORT_ABANDONED = "import abandoned";
    // OHIP file generation and simulation (Ontario billing), as OSCAR 19 audited them.
    public static final String SIMULATE = "simulate";
    public static final String GENERATE = "generate";

    public static final String CON_LOGIN_AGREEMENT = "login agreement";
    public static final String CON_OHIP = "ohip file";
    // An invoice (contentId = the invoice number) and a patient's billing history page (contentId = the patient).
    public static final String CON_BILLING = "billing";
    public static final String CON_BILLING_HISTORY = "billing_history";
    public static final String CON_LOGIN = "login";
    public static final String CON_APPT = "appointment";
    /** A schedule view and the patients it showed; contentId is the view and its dates. */
    public static final String CON_SCHEDULE = "schedule";
    public static final String CON_ECHART = "eChart";
    public static final String CON_DEMOGRAPHIC = "demographic";
    public static final String CON_DEMOGRAPHIC_RELATION = "demographic_relations";
    /** A CDS import job as a whole (its submission); contentId is the run id. */
    public static final String CON_CDS_IMPORT = "cds import";
    // A listing of patients produced by the Demographic Report Tool (one row per run, not per patient).
    public static final String CON_DEMOGRAPHIC_REPORT = "demographic_report";
    // One run of Query by Example, whatever its outcome (one row per run; the query hash, never the SQL).
    public static final String CON_QUERY_BY_EXAMPLE = "query_by_example";
    public static final String CON_ROLE = "role";
    public static final String CON_PRIVILEGE = "privilege";
    public static final String CON_FORM = "form";
    public static final String CON_ANNUAL_REVIEW_CONFIG = "annual review configuration";
    public static final String CON_ANTENATAL_CHECKLIST_CONFIG = "antenatal checklist configuration";
    public static final String CON_ANTENATAL_RISK_CONFIG = "antenatal risk configuration";
    public static final String CON_PRESCRIPTION = "prescription";
    public static final String CON_MEDICATION = "medication";
    public static final String CON_DRUGS = "drugs";
    public static final String CON_DRUGREASON = "drugReason";
    /** Ontario's Digital Health Drug Repository: a DHDR page, search or printout for a patient. */
    public static final String CON_DHDR = "dhdr";
    /** Ontario Laboratories Information System: a report printed or imported, or an OLIS log page read. */
    public static final String CON_OLIS = "olis";
    /**
     * An eReferral or eConsult opened, printed or answered, or refused; contentId is its FHIR id. Also a page read of the
     * audit of eReferral, eConsult and SMART applications.
     */
    public static final String CON_EREFERRAL = "ereferral";
    /** One changed eReferral setting; contentId is its name, the data its old and new value. */
    public static final String CON_EREFERRAL_SETTINGS = "ereferral settings";
    /** Access of SMART applications ended by an administrator; contentId says whose, the data how many grants. */
    public static final String CON_SMART_GRANTS = "smart grants";
    public static final String CON_ALLERGY = "allergy";
    public static final String CON_PREVENTION = "prevention";
    public static final String CON_MEASUREMENT = "measurement";
    public static final String CON_JASPERREPORTLETER = "jr_letter";
    public static final String CON_TICKLER = "tickler";
    public static final String CON_CME_NOTE = "CME note";
    public static final String CON_DOCUMENT = "document";
    public static final String CON_HL7_LAB = "lab";
    public static final String CON_HRM = "hrm";
    public static final String CON_CML_LAB = "cml lab";
    public static final String CON_MDS_LAB = "mds lab";
    public static final String CON_PATHNET_LAB = "pathnet lab";
    public static final String CON_FLOWSHEET = "FLWST_";
    public static final String CON_SECURITY = "securityRecord";
    public static final String CON_DOCUMENTDESCRIPTIONTEMPLATE = "documentDescriptionTemplate";
    public static final String CON_DOCUMENTDESCRIPTIONTEMPLATEPREFERENCE = "documentDescriptionTemplatePreference";
    public static final String CON_FAX = "fax";
    public static final String CON_PHARMACY = "pharmacy";
    public static final String CON_PROVIDER_INBOX = "provider_inbox";
    public static final String CON_WORKFLOW = "workflow";

}
