/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

package io.github.carlos_emr.carlos.eform;

import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.*;
import io.github.carlos_emr.carlos.model.security.Secobjprivilege;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.phone.PhoneColumn;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.apache.commons.lang3.time.DateFormatUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.EFormDao.EFormSortOrder;
import io.github.carlos_emr.carlos.documentManager.DocumentDescription;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.eform.data.EFormBase;
import io.github.carlos_emr.carlos.clinic.ClinicData;
import io.github.carlos_emr.carlos.commn.dao.ClinicalDataRow;
import io.github.carlos_emr.carlos.commn.dao.EFormListingRow;
import io.github.carlos_emr.carlos.messenger.data.MessengerSystemMessage;
import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

import jakarta.persistence.PersistenceException;
import java.io.File;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import io.github.carlos_emr.carlos.eform.EFormInstanceService.EFormInstanceException;
import io.github.carlos_emr.carlos.utility.IsoDates;
import io.github.carlos_emr.carlos.utility.LogSafe;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class EFormUtil {
    private static final Logger logger = MiscUtils.getLogger();
    private static final ObjectMapper objectMapper = new ObjectMapper();

    // for sorting....
    public static final String NAME = "form_name";
    public static final String SUBJECT = "subject";
    public static final String DATE = "form_date DESC, form_time DESC";
    public static final String FILE_NAME = "file_name";
    public static final String PROVIDER = "form_provider";
    // -----------
    public static final String DELETED = "deleted";
    public static final String CURRENT = "current";
    public static final String ALL = "all";

    private static final Set<String> ALLOWED_SORT_COLUMNS = Set.of(NAME, SUBJECT, DATE, FILE_NAME, PROVIDER);

    public static final String FORM_CREATOR_KEY = "formCreator";

    // Collaborator beans are resolved lazily (per call) instead of in static-final field
    // initializers. SpringUtils.getBean returns the cached singleton, so the per-call cost is a
    // map lookup, but - critically - the Spring context is no longer touched when the class is
    // merely loaded. Eager static-init getBean() calls ran at class-load time, which made any
    // caller (including Mockito.mockStatic(EFormUtil.class) in a unit test) fail unless every one
    // of these beans was already registered, producing order-dependent ExceptionInInitializerError.
    private static CaseManagementManager cmm() { return SpringUtils.getBean(CaseManagementManager.class); }
    private static CaseManagementNoteLinkDAO cmDao() { return SpringUtils.getBean(CaseManagementNoteLinkDAO.class); }
    private static EFormDataDao eFormDataDao() { return SpringUtils.getBean(EFormDataDao.class); }
    private static EFormValueDao eFormValueDao() { return SpringUtils.getBean(EFormValueDao.class); }
    private static EFormGroupDao eFormGroupDao() { return SpringUtils.getBean(EFormGroupDao.class); }
    private static ProviderDao providerDao() { return SpringUtils.getBean(ProviderDao.class); }
    private static TicklerDao ticklerDao() { return SpringUtils.getBean(TicklerDao.class); }
    private static PreventionManager preventionManager() { return SpringUtils.getBean(PreventionManager.class); }
    private static ProgramManager2 programManager2() { return SpringUtils.getBean(ProgramManager2.class); }
    private static ConsultationRequestDao consultationRequestDao() { return SpringUtils.getBean(ConsultationRequestDao.class); }
    private static ProfessionalSpecialistDao professionalSpecialistDao() { return SpringUtils.getBean(ProfessionalSpecialistDao.class); }
    private static EFormDao eformDao() { return SpringUtils.getBean(EFormDao.class); }

    private EFormUtil() {
    }

    /**
     * Validates sortBy against the allowed sort column constants to prevent SQL injection.
     * @throws IllegalArgumentException if sortBy is not an allowed value
     */
    private static String validateSortBy(String sortBy) {
        if (sortBy == null || !ALLOWED_SORT_COLUMNS.contains(sortBy)) {
            throw new IllegalArgumentException("Invalid sort column: " + LogSafe.sanitize(sortBy, 100));
        }
        return sortBy;
    }

    public static String saveEForm(EForm eForm) {
        return saveEForm(eForm.getFormName(), eForm.getFormSubject(), eForm.getFormFileName(), eForm.getFormHtml(), eForm.getFormCreator(), eForm.isShowLatestFormOnly(), eForm.isPatientIndependent(), eForm.getRoleType());
    }

    public static String saveEForm(String formName, String formSubject, String fileName, String htmlStr) {
        return saveEForm(formName, formSubject, fileName, htmlStr, false, false, null);
    }

    public static String saveEForm(String formName, String formSubject, String fileName, String htmlStr, boolean showLatestFormOnly, boolean patientIndependent, String roleType) {
        return saveEForm(formName, formSubject, fileName, htmlStr, null, showLatestFormOnly, patientIndependent, roleType);
    }

    public static String saveEForm(String formName, String formSubject, String fileName, String htmlStr, String creator, boolean showLatestFormOnly, boolean patientIndependent, String roleType) {
        // called by the upload action, puts the uploaded form into DB

        io.github.carlos_emr.carlos.commn.model.EForm eform = new io.github.carlos_emr.carlos.commn.model.EForm();
        eform.setFormName(formName);
        eform.setFileName(fileName);
        eform.setSubject(formSubject);
        eform.setCreator(creator);
        eform.setCurrent(true);
        eform.setFormHtml(htmlStr);
        eform.setShowLatestFormOnly(showLatestFormOnly);
        eform.setPatientIndependent(patientIndependent);
        eform.setRoleType(roleType);

        eformDao().persist(eform);

        return eform.getId().toString();
    }

    public static ArrayList<HashMap<String, ? extends Object>> listEForms(String sortBy, String deleted) {
        return buildListing(sortBy, deleted, false);
    }

    /**
     * Lists eForm templates for the eForm Library, adding the editor each one opens in.
     *
     * <p>Same rows and keys as {@link #listEForms(String, String)}, plus {@code "editorKind"}: the
     * {@link EFormEditorResolver.EditorKind} the library's Edit action routes to. It is a separate
     * method so the many other callers of the plain listing do not pay for scanning every template's
     * markup.</p>
     *
     * @param sortBy one of {@link #NAME}, {@link #SUBJECT}, {@link #FILE_NAME} or {@link #DATE}
     * @param deleted {@link #CURRENT}, {@link #DELETED} or "all"
     * @return the listing rows, each with an {@code "editorKind"} value
     * @since 2026-10-22
     */
    public static ArrayList<HashMap<String, ? extends Object>> listEFormsWithEditor(String sortBy, String deleted) {
        return buildListing(sortBy, deleted, true);
    }

    private static ArrayList<HashMap<String, ? extends Object>> buildListing(
            String sortBy, String deleted, boolean includeEditorKind) {

        // sends back a list of forms that were uploaded (those that can be added to the patient)

        List<io.github.carlos_emr.carlos.commn.model.EForm> eforms = null;
        Boolean status = null;
        if (deleted.equals("deleted")) {
            status = false;
        } else if (deleted.equals("current")) {
            status = true;
        } else if (deleted.equals("all")) {
            status = null;
        }

        EFormSortOrder sortOrder = null;
        if (NAME.equals(sortBy)) sortOrder = EFormSortOrder.NAME;
        else if (SUBJECT.equals(sortBy)) sortOrder = EFormSortOrder.SUBJECT;
        else if (FILE_NAME.equals(sortBy)) sortOrder = EFormSortOrder.FILE_NAME;
        else if (DATE.equals(sortBy)) sortOrder = EFormSortOrder.DATE;

        eforms = eformDao().findByStatus(status, sortOrder);

        ArrayList<HashMap<String, ? extends Object>> results = new ArrayList<HashMap<String, ? extends Object>>();
        for (io.github.carlos_emr.carlos.commn.model.EForm eform : eforms) {
            HashMap<String, Object> curht = new HashMap<String, Object>();
            curht.put("fid", eform.getId().toString());
            curht.put("formName", eform.getFormName());
            curht.put("formSubject", eform.getSubject());
            curht.put("formFileName", eform.getFileName());
            curht.put("formDate", ConversionUtils.toDateString(eform.getFormDate()));
            curht.put("formDateAsDate", eform.getFormDate());
            curht.put("formTime", ConversionUtils.toTimeString(eform.getFormTime()));
            curht.put("roleType", eform.getRoleType());
            if (includeEditorKind) {
                curht.put("editorKind", EFormEditorResolver.resolve(eform.getFormHtml()));
            }
            results.add(curht);
        }
        return (results);
    }

    public static ArrayList<HashMap<String, ? extends Object>> listEForms(String sortBy, String deleted, String userRoles) {
        ArrayList<HashMap<String, ? extends Object>> results = new ArrayList<HashMap<String, ? extends Object>>();
        ArrayList<HashMap<String, ? extends Object>> eForms = listEForms(sortBy, deleted);
        if (eForms.size() > 0) {
            for (int i = 0; i < eForms.size(); i++) {
                HashMap<String, ? extends Object> curForm = eForms.get(i);
                // filter eform by role type
                if (curForm.get("roleType") != null && !curForm.get("roleType").equals("")) {
                    // ojectName: "_admin,_admin.eform"
                    // roleName: "doctor,admin"
                    String objectName = "_eform." + curForm.get("roleType");
                    Vector<Object> v = OscarRoleObjectPrivilege.getPrivilegeProp(objectName);
                    if (!OscarRoleObjectPrivilege.checkPrivilege(userRoles, v, SecurityInfoManager.READ)) {
                        continue;
                    }
                }
                results.add(curForm);
            }
        }
        return (results);
    }

    public static ArrayList<String> listSecRole() {
        SecRoleDao dao = (SecRoleDao) SpringUtils.getBean(SecRoleDao.class);
        ArrayList<String> results = new ArrayList<String>();
        for (SecRole role : dao.findAll())
            results.add(role.getName());

        return (results);
    }

    public static ArrayList<String> listImages() {
        String imagePath = CarlosProperties.getInstance().getEformImageDirectory();
        logger.debug("Resolving eForm image");
        File dir;
        try {
            dir = PathValidationUtils.resolveConfiguredDirectory(imagePath, "eform image path");
        } catch (SecurityException e) {
            logger.warn("eForm image path is unavailable: {}", LogSafe.exceptionTrace(e));
            return new ArrayList<String>();
        }
        String[] files = dir.list();
        ArrayList<String> fileList;
        if (files != null) {
            Arrays.sort(files);
            fileList = new ArrayList<String>(Arrays.asList(files));
        } else {
            fileList = new ArrayList<String>();
        }

        return fileList;
    }

    public static List<EFormData> listPatientEformsCurrent(Integer demographicNo, Boolean current, int startIndex, int numToReturn) {
        return eFormDataDao().findByDemographicIdCurrent(demographicNo, current, startIndex, numToReturn);
    }

    public static List<EFormData> listPatientEformsCurrent(Integer demographicNo, Boolean current) {
        return eFormDataDao().findByDemographicIdCurrent(demographicNo, current);
    }

    public static List<EFormData> listPatientEformsCurrentAttachedToConsult(String consultationId) {
        return eFormDataDao().findByDemographicIdCurrentAttachedToConsult(consultationId);
    }

    public static List<EFormData> listPatientEformsCurrentAttachedToEForm(String fdid) {
        return eFormDataDao().findByDemographicIdCurrentAttachedToEForm(fdid);
    }

    public static ArrayList<HashMap<String, ? extends Object>> listPatientEForms(String sortBy, String deleted, String demographic_no, String userRoles, int offset, int itemsToReturn) {

        Boolean current = null;
        if (deleted.equals("deleted")) current = false;
        else if (deleted.equals("current")) current = true;

        List<EFormData> allEformDatas = eFormDataDao().findByDemographicIdCurrent(Integer.parseInt(demographic_no), current, offset, itemsToReturn, sortBy);

        //	if (NAME.equals(sortBy)) Collections.sort(allEformDatas, EFormData.FORM_NAME_COMPARATOR);
        //	else if (SUBJECT.equals(sortBy)) Collections.sort(allEformDatas, EFormData.FORM_SUBJECT_COMPARATOR);
        //	else Collections.sort(allEformDatas, EFormData.FORM_DATE_COMPARATOR);

        ArrayList<HashMap<String, ? extends Object>> results = new ArrayList<HashMap<String, ? extends Object>>();
        try {
            for (EFormData eFormData : allEformDatas) {
                // filter eform by role type
                String tempRole = StringUtils.trimToNull(eFormData.getRoleType());
                if (userRoles != null && tempRole != null) {
                    // ojectName: "_admin,_admin.eform"
                    // roleName: "doctor,admin"
                    String objectName = "_eform." + tempRole;
                    Vector<Object> v = OscarRoleObjectPrivilege.getPrivilegeProp(objectName);
                    if (!OscarRoleObjectPrivilege.checkPrivilege(userRoles, v, SecurityInfoManager.READ)) {
                        continue;
                    }
                }
                HashMap<String, Object> curht = new HashMap<String, Object>();
                curht.put("fdid", eFormData.getId().toString());
                curht.put("fid", eFormData.getFormId().toString());
                curht.put("formName", eFormData.getFormName());
                curht.put("formSubject", eFormData.getSubject());
                curht.put("formDate", eFormData.getFormDate().toString());
                curht.put("formTime", eFormData.getFormTime().toString());
                curht.put("formDateAsDate", eFormData.getFormDate());
                curht.put("roleType", eFormData.getRoleType());
                curht.put("providerNo", eFormData.getProviderNo());
                results.add(curht);
            }
        } catch (Exception sqe) {
            logger.error("Error: {}", LogSafe.exceptionTrace(sqe));
        }
        return (results);
    }

    @Deprecated
    public static ArrayList<HashMap<String, ? extends Object>> listPatientEForms(String sortBy, String deleted, String demographic_no, String userRoles) {
        return listUngroupedPatientEForms(sortBy, deleted, demographic_no, role -> userRoles == null
                || OscarRoleObjectPrivilege.checkPrivilege(userRoles, OscarRoleObjectPrivilege.getPrivilegeProp("_eform." + role),
                        SecurityInfoManager.READ));
    }

    private static ArrayList<HashMap<String, ? extends Object>> listUngroupedPatientEForms(
            String sortBy, String deleted, String demographic_no, Predicate<String> canReadRole) {

        Boolean current = null;
        if (deleted.equals("deleted")) current = false;
        else if (deleted.equals("current")) current = true;

        List<EFormData> allEformDatas = eFormDataDao().findByDemographicIdCurrent(Integer.parseInt(demographic_no), current);

        if (NAME.equals(sortBy)) Collections.sort(allEformDatas, EFormData.FORM_NAME_COMPARATOR);
        else if (SUBJECT.equals(sortBy)) Collections.sort(allEformDatas, EFormData.FORM_SUBJECT_COMPARATOR);
        else Collections.sort(allEformDatas, EFormData.FORM_DATE_COMPARATOR);

        ArrayList<HashMap<String, ? extends Object>> results = new ArrayList<HashMap<String, ? extends Object>>();
        try {
            for (EFormData eFormData : allEformDatas) {
                // filter eform by role type
                String tempRole = StringUtils.trimToNull(eFormData.getRoleType());
                if (tempRole != null && !canReadRole.test(tempRole)) {
                    continue;
                }
                HashMap<String, Object> curht = new HashMap<String, Object>();
                curht.put("fdid", eFormData.getId().toString());
                curht.put("fid", eFormData.getFormId().toString());
                curht.put("formName", eFormData.getFormName());
                curht.put("formSubject", eFormData.getSubject());
                curht.put("formDate", eFormData.getFormDate().toString());
                curht.put("formTime", eFormData.getFormTime().toString());
                curht.put("formDateAsDate", eFormData.getFormDate());
                curht.put("roleType", eFormData.getRoleType());
                curht.put("providerNo", eFormData.getProviderNo());
                results.add(curht);
            }
        } catch (Exception sqe) {
            logger.error("Error: {}", LogSafe.exceptionTrace(sqe));
        }
        return (results);
    }

    public static ArrayList<HashMap<String, ? extends Object>> listPatientIndependentEForms(String sortBy, String deleted) {

        Boolean current = null;
        if (deleted.equals("deleted")) current = false;
        else if (deleted.equals("current")) current = true;

        List<EFormData> allEformDatas = eFormDataDao().findPatientIndependent(current);

        if (NAME.equals(sortBy)) Collections.sort(allEformDatas, EFormData.FORM_NAME_COMPARATOR);
        else if (SUBJECT.equals(sortBy)) Collections.sort(allEformDatas, EFormData.FORM_SUBJECT_COMPARATOR);
        else if (PROVIDER.equals(sortBy)) sortByProviderName(allEformDatas);
        else Collections.sort(allEformDatas, EFormData.FORM_DATE_COMPARATOR);

        ArrayList<HashMap<String, ? extends Object>> results = new ArrayList<HashMap<String, ? extends Object>>();
        try {
            for (EFormData eFormData : allEformDatas) {
                HashMap<String, Object> curht = new HashMap<String, Object>();
                curht.put("fdid", eFormData.getId().toString());
                curht.put("fid", eFormData.getFormId().toString());
                curht.put("formName", eFormData.getFormName());
                curht.put("formSubject", eFormData.getSubject());
                curht.put("formDate", eFormData.getFormDate().toString());
                curht.put("formTime", eFormData.getFormTime().toString());
                curht.put("formDateAsDate", eFormData.getFormDate());
                curht.put("roleType", eFormData.getRoleType());
                curht.put("providerNo", eFormData.getProviderNo());
                results.add(curht);
            }
        } catch (Exception sqe) {
            logger.error("Error: {}", LogSafe.exceptionTrace(sqe));
        }
        return (results);
    }

    public static ArrayList<HashMap<String, ? extends Object>> listPatientEFormsNoData(String demographic_no, String userRoles) {
        return listPatientEFormsNoData(demographic_no, role -> userRoles == null
                || OscarRoleObjectPrivilege.checkPrivilege(userRoles, OscarRoleObjectPrivilege.getPrivilegeProp("_eform." + role),
                        SecurityInfoManager.READ));
    }

    public static ArrayList<HashMap<String, ? extends Object>> listPatientEFormsNoData(LoggedInInfo login, String demographicNo) {
        if (login == null || StringUtils.isBlank(login.getLoggedInProviderNo())) {
            return new ArrayList<>();
        }
        return listPatientEFormsNoData(demographicNo, currentRoleAccess(login));
    }

    private static ArrayList<HashMap<String, ? extends Object>> listPatientEFormsNoData(String demographic_no, Predicate<String> mayReadRole) {

        Boolean current = true;

        List<Map<String, Object>> allEformDatas = eFormDataDao().findByDemographicIdCurrentNoData(Integer.parseInt(demographic_no), current);

        ArrayList<HashMap<String, ? extends Object>> results = new ArrayList<HashMap<String, ? extends Object>>();
        try {
            for (Map<String, Object> eFormData : allEformDatas) {
                // filter eform by role type
                String tempRole = StringUtils.trimToNull((String) eFormData.get("roleType"));
                if (tempRole != null && !mayReadRole.test(tempRole)) {
                    continue;
                }
                HashMap<String, Object> curht = new HashMap<String, Object>();
                curht.put("fdid", String.valueOf(eFormData.get("id")));
                curht.put("fid", String.valueOf(eFormData.get("formId")));
                curht.put("formName", eFormData.get("formName"));
                curht.put("formSubject", eFormData.get("subject"));
                curht.put("formDate", String.valueOf(eFormData.get("formDate")));
                curht.put("formTime", String.valueOf(eFormData.get("formTime")));
                curht.put("formDateAsDate", eFormData.get("formDate"));
                curht.put("roleType", eFormData.get("roleType"));
                curht.put("providerNo", eFormData.get("providerNo"));
                results.add(curht);
            }
        } catch (Exception sqe) {
            logger.error("Error: {}", LogSafe.exceptionTrace(sqe));
        }
        return (results);
    }

    public static ArrayList<HashMap<String, ? extends Object>> loadEformsByFdis(List<Integer> ids) {

        List<EFormData> allEformDatas = eFormDataDao().findByFdids(ids);

        ArrayList<HashMap<String, ? extends Object>> results = new ArrayList<HashMap<String, ? extends Object>>();
        try {
            for (EFormData eFormData : allEformDatas) {
                HashMap<String, Object> curht = new HashMap<String, Object>();
                curht.put("fdid", eFormData.getId().toString());
                curht.put("fid", eFormData.getFormId().toString());
                curht.put("formName", eFormData.getFormName());
                curht.put("formSubject", eFormData.getSubject());
                curht.put("formDate", eFormData.getFormDate().toString());
                curht.put("formTime", eFormData.getFormTime().toString());
                curht.put("formDateAsDate", eFormData.getFormDate());
                curht.put("roleType", eFormData.getRoleType());
                curht.put("providerNo", eFormData.getProviderNo());
                results.add(curht);
            }
        } catch (Exception sqe) {
            logger.error("Error: {}", LogSafe.exceptionTrace(sqe));
        }
        return (results);
    }

    public static HashMap<String, Object> loadEForm(String fid) {

        Integer id = Integer.valueOf(fid);
        io.github.carlos_emr.carlos.commn.model.EForm eform = eformDao().find(id);
        HashMap<String, Object> curht = new HashMap<String, Object>();
        if (eform == null) {
            logger.error("Unable to find EForm with ID = {}", LogSafe.sanitize(fid)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            curht.put("formName", "");
            curht.put("formHtml", "No Such Form in Database");
            return curht;
        }

        // must have FID and form_name otherwise throws null pointer on the hashtable
        curht.put("fid", eform.getId().toString());
        curht.put("formName", eform.getFormName());
        curht.put("formSubject", eform.getSubject());
        curht.put("formFileName", eform.getFileName());
        curht.put("formDate", eform.getFormDate().toString());
        curht.put("formTime", eform.getFormTime().toString());
        curht.put(FORM_CREATOR_KEY, eform.getCreator());
        curht.put("formHtml", eform.getFormHtml());
        curht.put("showLatestFormOnly", eform.isShowLatestFormOnly());
        curht.put("patientIndependent", eform.isPatientIndependent());
        curht.put("roleType", eform.getRoleType());

        return (curht);
    }

    public static void updateEForm(EFormBase updatedForm) {
        // Updates the form - used by editForm


        io.github.carlos_emr.carlos.commn.model.EForm eform = eformDao().find(Integer.parseInt(updatedForm.getFid()));
        if (eform == null) {
            logger.error("Unable to find eform for update: " + updatedForm);
            return;
        }

        eform.setFormName(updatedForm.getFormName());
        eform.setFileName(updatedForm.getFormFileName());
        eform.setSubject(updatedForm.getFormSubject());
        eform.setFormDate(ConversionUtils.fromDateString(updatedForm.getFormDate()));
        eform.setFormTime(ConversionUtils.fromTimeString(updatedForm.getFormTime()));
        eform.setFormHtml(updatedForm.getFormHtml());
        eform.setShowLatestFormOnly(updatedForm.isShowLatestFormOnly());
        eform.setPatientIndependent(updatedForm.isPatientIndependent());
        eform.setRoleType(updatedForm.getRoleType());

        eformDao().merge(eform);
    }

    /*
     * +--------------+--------------+------+-----+---------+----------------+
     * | Field        | Type         | Null | Key | Default | Extra          |
     * +--------------+--------------+------+-----+---------+----------------+
     * | fid          | int(8)       |      | PRI | NULL    | auto_increment |
     * | form_name    | varchar(255) | YES  |     | NULL    |                |
     * | file_name    | varchar(255) | YES  |     | NULL    |                |
     * | subject      | varchar(255) | YES  |     | NULL    |                |
     * | form_date    | date         | YES  |     | NULL    |                |
     * | form_time    | time         | YES  |     | NULL    |                |
     * | form_creator | varchar(255) | YES  |     | NULL    |                |
     * | status       | tinyint(1)   |      |     | 1       |                |
     * | form_html    | text         | YE S |     | NULL    |                |
     * +--------------+--------------+------+-----+---------+----------------+
     */

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static String getEFormParameter(String fid, String fieldName) {

        io.github.carlos_emr.carlos.commn.model.EForm eform = eformDao().find(ConversionUtils.fromIntString(fid));
        if (eform == null) {
            logger.error("Unable to find EForm for ID = " + fid);
            return "";
        }

        if (fieldName.equalsIgnoreCase("formName"))
            return eform.getFormName();
        else if (fieldName.equalsIgnoreCase("formSubject"))
            return eform.getSubject();
        else if (fieldName.equalsIgnoreCase("formFileName"))
            return eform.getFileName();
        else if (fieldName.equalsIgnoreCase("formDate"))
            return ConversionUtils.toDateString(eform.getFormDate());
        else if (fieldName.equalsIgnoreCase("formTime"))
            return ConversionUtils.toTimeString(eform.getFormTime());
        else if (fieldName.equalsIgnoreCase("formStatus"))
            return ConversionUtils.toBoolString(eform.isCurrent());
        else if (fieldName.equalsIgnoreCase("formHtml"))
            return eform.getFormHtml();
        else if (fieldName.equalsIgnoreCase("showLatestFormOnly"))
            return ConversionUtils.toBoolString(eform.isShowLatestFormOnly());
        else if (fieldName.equalsIgnoreCase("patientIndependent"))
            return ConversionUtils.toBoolString(eform.isPatientIndependent());
        else if (fieldName.equalsIgnoreCase("roleType"))
            return eform.getRoleType();

        logger.warn("Invalid field name");

        return null;
    }

    public static String getEFormIdByName(String name) {

        logger.debug("EFORM NAME '" + name + "'");
        Integer maxId = eformDao().findMaxIdForActiveForm(name);

        return (maxId == null ? null : maxId.toString());
    }

    public static void delEForm(String fid) {
        setFormStatus(fid, false);
    }

    public static void restoreEForm(String fid) {
        setFormStatus(fid, true);
    }

    /**
     * @deprecated DatabaseAP SQL must be passed as {@link ParameterizedSql}.
     */
    @Deprecated(since = "2026-05-21", forRemoval = true)
    public static ArrayList<String> getValues(List<String> names, String sql) {
        return getValues(names, new ParameterizedSql(sql, List.of()));
    }

    /**
     * Resolves AP column values, keeping "the query failed" distinguishable from "it matched no rows".
     *
     * <p>{@link #getValues(List, ParameterizedSql)} cannot express that difference: the DAO
     * logs and returns {@code null} for a blocked or failed statement, and {@code getValues} turns
     * that into an empty list — the same value a healthy query over a patient with no matching data
     * returns. Every AP caller then renders an empty clinical field, over HTTP 200, with nothing for
     * the PDF completeness gate to report. A dropped database connection while resolving an allergy
     * list therefore prints a blank allergy field on a faxed document.</p>
     *
     * <p>A column that cannot be read is also treated as failure here, rather than becoming the
     * {@code <(name)NotFound>} placeholder {@code getValues} substitutes — that placeholder is
     * otherwise spliced into the document and delivered to a clinician as if it were content.</p>
     *
     * @return the row's values; an <strong>empty</strong> list when the query ran and matched
     *         nothing; {@code null} when the query could not be executed or read
     */
    public static ArrayList<String> getValuesOrNull(List<String> names, ParameterizedSql sql) {
        return getValuesOrNull(names, sql, null);
    }

    /** Patient-scoped precision refusal happens before SQL can filter unknown dates out. */
    public static ArrayList<String> getValuesOrNull(List<String> names, ParameterizedSql sql, Integer demographicNo) {
        requirePreventionDateSafety(sql, demographicNo);
        return readApValues(names, sql, true);
    }

    public static ArrayList<String> getValues(List<String> names, ParameterizedSql sql) {
        return readApValues(names, sql, false);
    }

    /** A single legacy edge mark can supply a preference only when no setting exists. */
    private static String patientPhone(String raw) {
        String value = raw.strip();
        int mark = value.indexOf('*');
        if (mark >= 0 && mark == value.lastIndexOf('*') && (mark == 0 || mark == value.length() - 1)) {
            return value.replace("*", "").strip();
        }
        return raw;
    }

    private static String preferredPhone(String json) {
        try {
            var row = objectMapper.readTree(json);
            if (!row.isObject()) throw new IllegalArgumentException("Invalid preferred phone result");
            String preference = row.path("preference").asText(null);
            String first = "";
            String marked = "";
            int marks = 0;
            for (String key : List.of("home", "cell", "work")) {
                String raw = row.path(key).asText("");
                String value = patientPhone(raw);
                if (value.isBlank()) continue;
                if (key.equals(preference)) return PhoneColumn.shown(value);
                if (first.isEmpty()) first = value;
                if (!value.equals(raw)) {
                    marked = value;
                    marks++;
                }
            }
            return PhoneColumn.shown(preference == null && marks == 1 ? marked : first);
        } catch (com.fasterxml.jackson.core.JsonProcessingException failure) {
            throw new IllegalArgumentException("Invalid preferred phone result", failure);
        }
    }

    /** Bundled phone projections carry raw values until display formatting. */
    private static String readApValue(ClinicalDataRow row, String name) {
        String text = java.util.Objects.toString(row.raw(name), "");
        if ("carlos_preferred_phone_json".equals(name)) return preferredPhone(text);
        if ("carlos_patient_phone".equals(name) || "carlos_label_home_phone".equals(name)
                || "carlos_label_work_phone".equals(name)) {
            return PhoneColumn.shown(patientPhone(text));
        }
        if ("carlos_contact_phone".equals(name) || "carlos_contact_fax".equals(name)) {
            return PhoneColumn.shown(text);
        }
        if ("carlos_delimited_phone".equals(name) || "carlos_delimited_fax".equals(name)) {
            var values = new java.util.StringJoiner("|");
            for (String value : text.split("\\|", -1)) {
                values.add(PhoneColumn.shown(value));
            }
            return values.toString();
        }
        if (!"carlos_phone_list_json".equals(name) && !"carlos_fax_list_json".equals(name)) return row.text(name);
        if (text.isBlank()) return "";
        try {
            var entries = objectMapper.readTree(text);
            if (entries.isNull()) return "";
            if (!entries.isArray()) throw new IllegalArgumentException("Invalid site phone list");
            var values = new java.util.StringJoiner(";");
            for (var entry : entries) {
                if (entry.isNull()) continue;
                if (!entry.isTextual()) throw new IllegalArgumentException("Invalid site phone");
                values.add(PhoneColumn.shown(entry.asText()).replace(";ext=", " ext. ").replace(";", ""));
            }
            return values.toString();
        } catch (com.fasterxml.jackson.core.JsonProcessingException failure) {
            throw new IllegalArgumentException("Invalid site phone list", failure);
        }
    }

    private static ArrayList<String> readApValues(List<String> names, ParameterizedSql sql, boolean strict) {
        ArrayList<String> values = new ArrayList<>();
        try {
            for (ClinicalDataRow row : eFormValueDao().findDatabaseApValues(sql, names)) {
                values = new ArrayList<>();
                for (String name : names) {
                    try {
                        values.add(readApValue(row, name));
                    } catch (IllegalArgumentException e) {
                        if (strict) return null;
                        values.add("<(" + name + ")NotFound>");
                    }
                }
            }
        } catch (RuntimeException e) {
            logger.error("eForm AP query failed (causeType={})", e.getClass().getName());
            return strict ? null : new ArrayList<>();
        }
        return values;
    }

    /**
     * @deprecated DatabaseAP SQL must be passed as {@link ParameterizedSql}.
     */
    @Deprecated(since = "2026-05-21", forRemoval = true)
    public static ArrayNode getJsonValues(List<String> names, String sql) {
        return getJsonValues(names, new ParameterizedSql(sql, List.of()));
    }

    /**
     * JSON-output twin of {@link #getValuesOrNull}, with the same contract.
     *
     * <p>{@link #getJsonValues(List, ParameterizedSql)} has the defects that method exists to avoid:
     * a blocked or failed query yields an empty array indistinguishable from "no rows", a mid-read
     * {@code SQLException} yields whatever accumulated, and a column that cannot be read is written
     * into the JSON as the literal {@code <(name)NotFound>} — which reaches the clinical field as
     * that text rather than as an absence anything can detect.</p>
     *
     * @return the rows; an <strong>empty</strong> array when the query ran and matched nothing;
     *         {@code null} when it could not be executed or read
     */
    public static ArrayNode getJsonValuesOrNull(List<String> names, ParameterizedSql sql) {
        return getJsonValuesOrNull(names, sql, null);
    }

    public static ArrayNode getJsonValuesOrNull(List<String> names, ParameterizedSql sql, Integer demographicNo) {
        requirePreventionDateSafety(sql, demographicNo);
        return readApJson(names, sql, true);
    }

    public static ArrayNode getJsonValues(List<String> names, ParameterizedSql sql) {
        return readApJson(names, sql, false);
    }

    private static ArrayNode readApJson(List<String> names, ParameterizedSql sql, boolean strict) {
        ArrayNode values = objectMapper.createArrayNode();
        try {
            for (ClinicalDataRow row : eFormValueDao().findDatabaseApValues(sql, names)) {
                ObjectNode value = objectMapper.createObjectNode();
                for (String name : names) {
                    try {
                        value.put(name, readApValue(row, name));
                    } catch (IllegalArgumentException e) {
                        if (strict) return null;
                        value.put(name, "<(" + name + ")NotFound>");
                    }
                }
                values.add(value);
            }
        } catch (RuntimeException e) {
            logger.error("eForm AP JSON query failed (causeType={})", e.getClass().getName());
            return strict ? null : objectMapper.createArrayNode();
        }
        return values;
    }

    public static void addEFormValues(ArrayList<String> names, ArrayList<String> values, Integer fdid, Integer fid, Integer demographic_no) {
        // adds parsed values and names to DB
        // names.size and values.size must equal!
        try {
            for (int i = 0; i < names.size(); i++) {
                EFormValue eFormValue = new EFormValue();
                eFormValue.setFormId(fid);
                eFormValue.setFormDataId(fdid);
                eFormValue.setDemographicId(demographic_no);
                eFormValue.setVarName(names.get(i));
                eFormValue.setVarValue(values.get(i));

                eFormValueDao().persist(eFormValue);
            }
        } catch (PersistenceException ee) {
            logger.error("Unexpected Error: {}", LogSafe.exceptionTrace(ee));
        }
    }

    public static boolean formExistsInDB(String eFormName) {
        return eformDao().findMaxIdForActiveForm(eFormName) != null;
    }

    public static int formExistsInDBn(String formName, String fid) {

        Long result = eformDao().countFormsOtherThanSpecified(formName, ConversionUtils.fromIntString(fid));
        return result.intValue();
    }

    // --------------eform groups---------
    public static ArrayList<HashMap<String, String>> getEFormGroups() {
        return getGroupCounts(null);
    }

    public static ArrayList<HashMap<String, String>> getEFormGroups(String demographicNo) {
        try {
            return getGroupCounts(Integer.valueOf(demographicNo));
        } catch (NumberFormatException e) {
            logger.error("Invalid patient number for eForm group lookup");
            return new ArrayList<>();
        }
    }

    private static ArrayList<HashMap<String, String>> getGroupCounts(Integer demographicNo) {
        var result = new ArrayList<HashMap<String, String>>();
        try {
            for (EFormGroupDao.GroupCount row : eFormGroupDao().findActiveGroupCounts(demographicNo)) {
                var value = new HashMap<String, String>();
                value.put("groupName", StringUtils.trimToEmpty(row.name()));
                value.put("count", Long.toString(row.count()));
                result.add(value);
            }
        } catch (RuntimeException e) {
            logger.error("eForm group lookup failed (causeType={})", e.getClass().getName());
        }
        return result;
    }

    public static void delEFormGroup(String name) {
        EFormGroupDao dao = SpringUtils.getBean(EFormGroupDao.class);
        dao.deleteByName(name);
    }

    public static void addEFormToGroup(String groupName, String fid) {
        eFormGroupDao().addActiveFormIfMissing(groupName, Integer.parseInt(fid));
    }

    public static void remEFormFromGroup(String groupName, String fid) {
        EFormGroupDao dao = SpringUtils.getBean(EFormGroupDao.class);
        dao.deleteByNameAndFormId(groupName, ConversionUtils.fromIntString(fid));
    }

    public static ArrayList<HashMap<String, ? extends Object>> listEForms(String sortBy, String deleted, String group, String userRoles) {
        validateSortBy(sortBy);
        var results = new ArrayList<HashMap<String, ? extends Object>>();
        try {
            for (EFormListingRow row : eformDao().findLibraryInGroup(legacyStatus(deleted), group, sortBy)) {
                if (canListRole(row.roleType(), userRoles, false)) results.add(row.toLegacyMap(false));
            }
        } catch (RuntimeException e) {
            logger.error("eForm library lookup failed (causeType={})", e.getClass().getName());
        }
        return results;
    }

    private static Boolean legacyStatus(String deleted) {
        return switch (deleted) {
            case "current" -> true;
            case "deleted" -> false;
            case "all" -> null;
            default -> throw new IllegalArgumentException("Invalid eForm status");
        };
    }

    private static boolean canListRole(String role, String userRoles, boolean patient) {
        if (role.isEmpty() || (patient && "null".equals(role))) return true;
        Vector<Object> privileges = OscarRoleObjectPrivilege.getPrivilegeProp("_eform." + role);
        return OscarRoleObjectPrivilege.checkPrivilege(userRoles, privileges, SecurityInfoManager.READ);
    }

    public static ArrayList<HashMap<String, ? extends Object>> listPatientEForms(LoggedInInfo loggedInInfo, String sortBy, String deleted, String demographic_no, String groupName, int offset, int numToReturn) {
        SecurityInfoManager secInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
        List<String> privs = new ArrayList<String>();
        for (Secobjprivilege p : secInfoManager.getSecurityObjects(loggedInInfo)) {
            if (p.getObjectname_code().startsWith("_eform.")) {
                privs.add(p.getObjectname_code());
            }
        }

        Boolean current = true;
        if (deleted.equals("deleted")) {
            current = false;
        } else if (deleted.equals("all")) {
            current = null;
        }


        List<EFormData> results1 = eFormDataDao().findInGroups(current, Integer.valueOf(demographic_no), groupName, sortBy, offset, numToReturn, privs);
        ArrayList<HashMap<String, ? extends Object>> results = new ArrayList<HashMap<String, ? extends Object>>();

        for (EFormData x : results1) {
            HashMap<String, String> curht = new HashMap<String, String>();
            curht.put("fdid", String.valueOf(x.getId()));
            curht.put("fid", x.getId().toString());
            curht.put("formName", x.getFormName());
            curht.put("formSubject", x.getSubject());
            curht.put("formDate", DateFormatUtils.ISO_DATE_FORMAT.format(x.getFormDate()));
            curht.put("formTime", DateFormatUtils.ISO_TIME_NO_T_FORMAT.format(x.getFormTime()));
            curht.put("roleType", x.getRoleType());
            results.add(curht);
        }

        return (results);
    }

    @Deprecated
    public static ArrayList<HashMap<String, ? extends Object>> listPatientEForms(String sortBy, String deleted, String demographic_no, String groupName, String userRoles) {
        return listGroupedPatientEForms(sortBy, deleted, demographic_no, groupName,
                role -> canListRole(role, userRoles, true));
    }

    /** Lists a patient's forms using the authenticated provider and the roles currently assigned to them. */
    public static ArrayList<HashMap<String, ? extends Object>> listPatientEForms(
            LoggedInInfo login, String sortBy, String deleted, String demographicNo, String groupName) {
        String providerNo = login == null ? null : login.getLoggedInProviderNo();
        if (StringUtils.isBlank(providerNo)) {
            return new ArrayList<>();
        }
        Predicate<String> mayReadRole = currentRoleAccess(login);
        if (StringUtils.isEmpty(groupName)) {
            return listUngroupedPatientEForms(sortBy, deleted, demographicNo, mayReadRole);
        }
        return listGroupedPatientEForms(sortBy, deleted, demographicNo, groupName,
                role -> StringUtils.isBlank(role) || "null".equals(role) || mayReadRole.test(role));
    }

    private static Predicate<String> currentRoleAccess(LoggedInInfo login) {
        String providerNo = login.getLoggedInProviderNo();
        SecurityInfoManager security = SpringUtils.getBean(SecurityInfoManager.class);
        List<String> roles = OscarRoleObjectPrivilege.resolveActiveRoleNames(security, login);
        return role -> OscarRoleObjectPrivilege.checkPrivilege(
                providerNo, roles, OscarRoleObjectPrivilege.getPrivilegeProp("_eform." + role),
                SecurityInfoManager.READ);
    }

    private static ArrayList<HashMap<String, ? extends Object>> listGroupedPatientEForms(
            String sortBy, String deleted, String demographicNo, String groupName, Predicate<String> canReadRole) {
        validateSortBy(sortBy);
        var results = new ArrayList<HashMap<String, ? extends Object>>();
        try {
            for (EFormListingRow row : eFormDataDao().findLegacyPatientFormsInGroup(
                    legacyStatus(deleted), Integer.parseInt(demographicNo), groupName, sortBy)) {
                if (canReadRole.test(row.roleType())) results.add(row.toLegacyMap(true));
            }
        } catch (RuntimeException e) {
            logger.error("Patient eForm lookup failed (causeType={})", e.getClass().getName());
        }
        return results;
    }

    public static void writeEformTemplate(LoggedInInfo loggedInInfo, ArrayList<String> paramNames, ArrayList<String> paramValues, EForm eForm, String fdid, String programNo, String context_path) {
        writeTemplate(loggedInInfo, paramNames, paramValues, eForm, fdid, programNo, context_path,
                eForm != null ? eForm.getTemplate() : null, false);
    }

    /**
     * Runs the action template captured before REST data was rendered. Only the authored
     * template defines chart actions. Field values and the subject are literal substitutions.
     */
    static void writeInstanceTemplate(LoggedInInfo info, ArrayList<String> names, ArrayList<String> values,
                                      EForm form, String fdid, String programNo, String contextPath, String actions) {
        writeTemplate(info, names, values, form, fdid, programNo, contextPath, actions, true);
    }

    /**
     * For REST, parse each authored action and field before resolving any of its placeholders.
     * Substitutions are never parsed again. Plain fields keep the original clinical text, while
     * HTML bodies encode submitted text and allow the template's own link and form directives.
     * Browser saves have already expanded their legacy template and use the original HTML writer.
     */
    private record ActionFields(EForm form, String fdid, String path, Map<String, String> values) {
        private static final Pattern FIELD_START = Pattern.compile("\\$te?\\{", Pattern.CASE_INSENSITIVE);

        String content(String tag, String template, String fallback) {
            String authored = getContent(tag, template, null);
            return authored == null ? fallback : expand(authored, false);
        }

        // The browser writer historically skips incomplete actions. A REST save must
        // report that it could not file the action and roll back its earlier writes.
        boolean canFile(boolean valid) {
            if (!valid && values != null) {
                throw new EFormInstanceException(EFormInstanceException.Reason.INVALID_CHART_ACTION);
            }
            return valid;
        }

        String html(String authored) {
            return values == null ? putTemplateEformHtml(form.getFormHtml(), authored) : expand(authored, true);
        }

        private String expand(String authored, boolean html) {
            if (values == null || authored == null) return authored;
            Matcher field = FIELD_START.matcher(authored);
            StringBuilder result = new StringBuilder(authored.length());
            int cursor = 0;
            // Consume each directive once. If the closing brace is missing, the remaining
            // text is literal and no later start in the same suffix can be complete.
            while (field.find(cursor)) {
                int end = authored.indexOf('}', field.end());
                if (end < 0) break;
                result.append(authored, cursor, field.start());
                String name = authored.substring(field.end(), end);
                boolean metadata = field.end() - field.start() == "$te{".length();
                result.append(replacement(name, metadata, html));
                cursor = end + 1;
            }
            return result.append(authored, cursor, authored.length()).toString();
        }

        private String replacement(String name, boolean metadata, boolean html) {
            String value;
            if (!metadata) {
                value = values.get(name);
            } else {
                String key = com.google.common.base.Ascii.toLowerCase(name);
                if (html && key.equals("eform.html")) {
                    return removeAction(form.getFormHtml());
                }
                if (html && key.equals("eform.link")) {
                    String url = path + "/eform/efmshowform_data?fdid=" + fdid;
                    return "<a href='" + org.owasp.encoder.Encode.forHtmlAttribute(url)
                            + "' target='_blank'>" + org.owasp.encoder.Encode.forHtmlContent(form.getFormName()) + "</a>";
                }
                value = switch (key) {
                    case "eform.name" -> form.getFormName();
                    case "eform.subject" -> form.getFormSubject();
                    case "eform.patient" -> form.getDemographicNo();
                    case "eform.provider", "eform.providers" -> form.getProviderNo();
                    case "eform.link" -> path + "/eform/efmshowform_data?fdid=" + fdid;
                    default -> "";
                };
            }
            String literal = Objects.toString(value, "");
            return html ? org.owasp.encoder.Encode.forHtml(literal) : literal;
        }
    }

    private static void requireChartWrite(LoggedInInfo caller, EForm form, String object) {
        SecurityInfoManager security = SpringUtils.getBean(SecurityInfoManager.class);
        int patient = Integer.parseInt(form.getDemographicNo());
        if (!security.hasPrivilege(caller, object, SecurityInfoManager.WRITE, patient)
                || !security.isAllowedAccessToPatientRecord(caller, patient)) {
            throw new SecurityException("Patient chart action requires write access to " + object);
        }
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparisons of legacy template keywords.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "Matching legacy chart template keywords")
    private static void writeTemplate(LoggedInInfo loggedInInfo, ArrayList<String> paramNames,
                                      ArrayList<String> paramValues, EForm eForm, String fdid, String programNo,
                                      String context_path, String text, boolean instance) {
        if (StringUtils.isBlank(text)) return;

        Map<String, String> submitted = null;
        if (instance) {
            submitted = new LinkedHashMap<>();
            for (int index = 0; index < paramNames.size(); index++) {
                submitted.putIfAbsent(paramNames.get(index), paramValues.get(index));
            }
        } else {
            text = putTemplateValues(paramNames, paramValues, text);
            text = putTemplateEformValues(eForm, fdid, context_path, text);
        }
        ActionFields fields = new ActionFields(eForm, fdid, context_path, submitted);
        String[] template_echart = {"EncounterNote", "SocialHistory", "FamilyHistory", "MedicalHistory", "OngoingConcerns", "RiskFactors", "Reminders", "OtherMeds"};
        String[] code = {"", "SocHistory", "FamHistory", "MedHistory", "Concerns", "RiskFactors", "Reminders", "OMeds"};
        ArrayList<String> templates = new ArrayList<String>();

        /* write to echart
         * <EncounterNote {or another template_echart}>
         * 		content to write to echart
         * </EncounterNote>
         */
        for (int i = 0; i < template_echart.length; i++) {
            templates = getWithin(template_echart[i], text);
            for (String template : templates) {
                if (StringUtils.isBlank(template)) continue;

                template = fields.html(template);
                saveCMNote(eForm, fdid, programNo, code[i], template);
            }
        }

        /* write to document
         * <document {optional:belong=providers/patient}>
         * 		<docdesc>{optional:documentDescription}</docdesc>
         * 		<docowner>{optional:provider_no/demographic_no}</docowner>
         * 		<content>
         * 			content to write to document
         * 		</content>
         * </document>
         */
        templates = getWhole("document", text);
        for (String template : templates) {
            if (StringUtils.isBlank(template)) continue;

            String belong = getAttribute("belong", getBeginTag("document", template));
            if (!"patient".equalsIgnoreCase(belong)) belong = "providers";
            else belong = "demographic";

            String docOwner = fields.content("docowner", template, null);
            if (docOwner == null) {
                if (belong.equals("demographic")) docOwner = eForm.getDemographicNo();
                else docOwner = eForm.getProviderNo();
            }

            // The template's <docdesc>, field values filled in, is not bounded by anything the eForm
            // author controls, and the eForm is already saved: shortened to document.docdesc rather
            // than cut by the database without a word.
            String docDesc = DocumentDescription.fit(fields.content("docdesc", template, eForm.getFormName()));
            String docText = fields.html(getContent("content", template, ""));

            if (instance) {
                String owner = "demographic".equals(belong) ? eForm.getDemographicNo() : eForm.getProviderNo();
                if (!Objects.equals(owner, docOwner)) {
                    throw new SecurityException("The document must belong to the eForm patient or filing provider");
                }
            }
            if (fields.canFile(NumberUtils.isDigits(docOwner))) {
                EDoc edoc = new EDoc(docDesc, "forms", "html", docText, docOwner, eForm.getProviderNo(), "", 'H', eForm.getFormDate().toString(), "", null, belong, docOwner);
                edoc.setContentType("text/html");
                edoc.setDocPublic("0");
                EDocUtil.addDocumentSQL(edoc);
            }
        }

        /* write to prevention
         * <prevention>
         * 		<type>{preventionType: must be identical to Oscar prevention types}</type>
         * 		<provider>{optional:providerNo}</provider> (or <providers>)
         * 		<date>{optional:preventionDate}</date>
         * 		<status>{optional:completed/refused/ineligible}</status>
         * 		<name>{optional}</name>
         * 		<dose>{optional}</dose>
         * 		<manufacture>{optional}</manufacture>
         * 		<route>{optional}</route>
         * 		<lot>{optional}</lot>
         * 		<location>{optional}</location>
         * 		<comments>{optional}</comments>
         * 		<reason>{optional}</reason>
         * 		<result>{optional:pending/normal/abnormal/other}</result>
         * </prevention>
         */

        templates = getWithin("prevention", text);
        for (String template : templates) {
            if (StringUtils.isBlank(template)) continue;

            String preventionType = getEqualIgnoreCase(preventionManager().getPreventionTypeList(), fields.content("type", template, null));
            if (!fields.canFile(preventionType != null)) continue;

            // <provider> is the tag eForm templates have always used; a 2025 package rename changed the
            // reader to <providers>. Read the old tag first and keep the new one working.
            String preventionProvider = fields.content("provider", template, null);
            if (preventionProvider == null) preventionProvider = fields.content("providers", template, eForm.getProviderNo());
            if (instance) {
                requireChartWrite(loggedInInfo, eForm, "_prevention");
                if (!Objects.equals(loggedInInfo.getLoggedInProviderNo(), preventionProvider)) {
                    throw new SecurityException("A prevention must be filed under the filing provider");
                }
            }
            String preventionDate = fields.content("date", template, eForm.getFormDate());
            String preventionStatus = fields.content("status", template, "completed"); //completed(0)/refused(1)/ineligible(2)

            Prevention prevention = new Prevention();
            prevention.setPreventionType(preventionType);
            prevention.setPreventionDate(UtilDateUtilities.StringToDate(preventionDate, "yyyy-MM-dd"));
            prevention.setProviderNo(preventionProvider);
            prevention.setDemographicId(Integer.valueOf(eForm.getDemographicNo()));
            prevention.setCreatorProviderNo(eForm.getProviderNo());
            if (preventionStatus.equalsIgnoreCase("refused")) prevention.setRefused(true);
            else if (preventionStatus.equalsIgnoreCase("ineligible")) prevention.setIneligible(true);

            HashMap<String, String> extHash = new HashMap<String, String>();
            String extData = null;
            if ((extData = fields.content("name", template, null)) != null) extHash.put("name", extData);
            if ((extData = fields.content("dose", template, null)) != null) extHash.put("dose", extData);
            if ((extData = fields.content("manufacture", template, null)) != null) extHash.put("manufacture", extData);
            if ((extData = fields.content("route", template, null)) != null) extHash.put("route", extData);
            if ((extData = fields.content("lot", template, null)) != null) extHash.put("lot", extData);
            if ((extData = fields.content("location", template, null)) != null) extHash.put("location", extData);
            if ((extData = fields.content("comments", template, null)) != null) extHash.put("comments", extData);
            if ((extData = fields.content("reason", template, null)) != null) extHash.put("reason", extData);
            if ((extData = fields.content("result", template, null)) != null) {
                extData = extData.toLowerCase();
                if (extData.equals("pending") || extData.equals("normal") || extData.equals("abnormal") || extData.equals("other")) {
                    extHash.put("result", extData);
                }
            }
            preventionManager().addPreventionWithExts(prevention, extHash);
        }

        /* write to message
         * <message>
         * 		<subject>{optional}</subject>
         * 		<sendto>{list of providerNo to receive message, separated by comma}</sendto>
         * 		<content>
         * 			content of message
         * 		</content>
         * </message>
         */
        templates = getWithin("message", text);
        for (String template : templates) {
            if (StringUtils.isBlank(template)) continue;

            String subject = fields.content("subject", template, eForm.getFormName());
            String[] sentList = getSentList(fields.content("sendto", template, ""));
            if (instance && (sentList.length == 0 || Arrays.stream(sentList).anyMatch(StringUtils::isBlank))) {
                throw new EFormInstanceException(EFormInstanceException.Reason.INVALID_CHART_ACTION);
            }
            String userNo = eForm.getProviderNo();
            String userName = providerDao().getProviderName(eForm.getProviderNo());
            String message = fields.html(getContent("content", template, ""));

            MessagingManager messagingManager = SpringUtils.getBean(MessagingManager.class);
            MessengerSystemMessage systemMessage = new MessengerSystemMessage(sentList);
            systemMessage.setType(OscarMsgType.GENERAL_TYPE);
            systemMessage.setSentByNo(userNo);
            systemMessage.setSentBy(userName);
            systemMessage.setSubject(subject);
            systemMessage.setMessage(message);

            messagingManager.sendSystemMessage(loggedInInfo, systemMessage);
        }

        /* write to ticklers
         * <tickler>
         * 		<taskAssignedTo>{providerNo}</taskAssignedTo>
         * 		<tickMsg>
         * 			message of the tickler
         * 		</tickMsg>
         * </tickler>
         */
        templates = getWithin("tickler", text);
        for (String template : templates) {
            if (StringUtils.isBlank(template)) continue;

            String taskAssignedTo = StringUtils.trimToNull(fields.content("taskAssignedTo", template, null));
            if (instance && taskAssignedTo != null) requireChartWrite(loggedInInfo, eForm, "_tickler");
            if (!fields.canFile(taskAssignedTo != null && providerDao().getProvider(taskAssignedTo) != null)) {
                continue;
            }

            String message = fields.content("tickMsg", template, "");
            Tickler tickler = new Tickler();
            tickler.setTaskAssignedTo(taskAssignedTo);
            tickler.setMessage(message);
            tickler.setDemographicNo(Integer.valueOf(eForm.getDemographicNo()));
            tickler.setCreator(eForm.getProviderNo());

            ProgramProvider pp = programManager2().getCurrentProgramInDomain(loggedInInfo, loggedInInfo.getLoggedInProviderNo());

            if (pp != null) {
                tickler.setProgramId(pp.getProgramId().intValue());
            }

            ticklerDao().persist(tickler);
        }

        /* write to consult request
         * <consultRequest>
         * 		<referredToService></referredToService>
         * 		<referredToSpecialist></referredToSpecialist>
         * 		<urgency></urgency>
         * 		<referredBy></referredBy>
         * 		<referralDate></referralDate>
         * 		<reason>
         * 			reason
         * 		</reason>
         * 		<clinicalInfo>
         * 			clinicalInfo
         * 		</clinicalInfo>
         * 		<currentMeds>
         * 			currentMeds
         * 		</currentMeds>
         * 		<allergies>
         * 			allergies
         * 		</allergies>
         * 		<concurrentProblems>
         * 			concurrentProblems
         * 		</concurrentProblems>
         *		<patientWillBook></patientWillBook>
         *		<letterheadName></letterheadName>
         *		<letterheadAddresss></letterheadAddresss>
         *		<letterheadPhone></letterheadPhone>
         *		<letterheadFax></letterheadFax>
         *		<status></status>
         *		<source></source>
         * </consultRequest>
         */
        templates = getWithin("consultRequest", text);
        for (String template : templates) {
            if (StringUtils.isBlank(template)) continue;

            String referredToService = fields.content("referredToService", template, null);
            String referredToSpecialist = fields.content("referredToSpecialist", template, null);
            String referredBy = fields.content("referredBy", template, null);
            if (instance) {
                requireChartWrite(loggedInInfo, eForm, "_con");
                if (!Objects.equals(loggedInInfo.getLoggedInProviderNo(), referredBy)) {
                    throw new SecurityException("Consultation requires the filing provider and patient consultation write access");
                }
            }

            String urgency = fields.content("urgency", template, null);
            String referralDate = fields.content("referralDate", template, null);
            String reason = fields.content("reason", template, "");
            String clinicalInfo = fields.content("clinicalInfo", template, "");
            String currentMeds = fields.content("currentMeds", template, "");
            String allergies = fields.content("allergies", template, "");
            String concurrentProblems = fields.content("concurrentProblems", template, "");

            String patientWillBook = fields.content("patientWillBook", template, null);
            String letterheadName = fields.content("letterheadName", template, null);
            String letterheadAddress = fields.content("letterheadAddress", template, null);
            String letterheadPhone = fields.content("letterheadPhone", template, null);
            String letterheadFax = fields.content("letterheadFax", template, null);
            String status = fields.content("status", template, null);
            String source = fields.content("source", template, "");

            ConsultationRequest consult = new ConsultationRequest();

            // A request whose specialist or service id is missing, not a number or too long for an int is
            // skipped like one whose specialist is not found; parsing it would throw and stop the eForm's
            // submission after the eForm and its other outputs were saved. The warning names only the eForm's
            // form id, so a clinic can find the template to correct.
            int specialistId = NumberUtils.toInt(referredToSpecialist, -1);
            int serviceId = NumberUtils.toInt(referredToService, -1);
            if (!fields.canFile(specialistId > 0 && serviceId > 0)) {
                logger.warn("eForm template consultRequest skipped: service or specialist missing or not a number (eForm fid {})",
                        NumberUtils.toInt(eForm.getFid()));
                continue;
            }
            ProfessionalSpecialist ps = professionalSpecialistDao().find(specialistId);
            if (!fields.canFile(ps != null && referredBy != null)) continue;

            consult.setServiceId(serviceId);
            consult.setDemographicId(Integer.parseInt(eForm.getDemographicNo()));
            consult.setProviderNo(referredBy);
            consult.setFdid(Integer.parseInt(fdid));

            if (referralDate != null) {
                try {
                    consult.setReferralDate(instance ? IsoDates.parseStrictDate(referralDate)
                            : new SimpleDateFormat("yyyy-MM-dd").parse(referralDate));
                } catch (ParseException e) {
                    if (instance) throw new EFormInstanceException(EFormInstanceException.Reason.INVALID_CHART_ACTION);
                    // The browser writer leaves an unparseable date unset.
                }
            } else {
                consult.setReferralDate(new Date());
            }

            consult.setReasonForReferral(reason);
            consult.setClinicalInfo(clinicalInfo);
            consult.setCurrentMeds(currentMeds);
            consult.setAllergies(allergies);
            consult.setConcurrentProblems(concurrentProblems);

            consult.setUrgency(urgency != null ? urgency : "2");
            consult.setStatus(status != null ? status : "1");
            consult.setSendTo("-1");
            consult.setPatientWillBook(patientWillBook != null ? Boolean.valueOf(patientWillBook) : false);

            consult.setSource(source);

            ClinicData clinic = new ClinicData();

            consult.setLetterheadName(letterheadName != null ? letterheadName : clinic.getClinicName());
            consult.setLetterheadAddress(letterheadAddress != null ? letterheadAddress : clinic.getClinicAddress() + " " + clinic.getClinicCity() + " " + clinic.getClinicProvince() + " " + clinic.getClinicPostal());
            consult.setLetterheadPhone(letterheadPhone != null ? letterheadPhone : clinic.getClinicPhone());
            consult.setLetterheadFax(letterheadFax != null ? letterheadFax : clinic.getClinicFax());


            consultationRequestDao().persist(consult);

            consult.setProfessionalSpecialist(ps);
            consultationRequestDao().merge(consult);


        }

    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static int findIgnoreCase(String phrase, String text, int start) {
        if (StringUtils.isBlank(phrase) || StringUtils.isBlank(text)) return -1;

        text = com.google.common.base.Ascii.toLowerCase(text);
        phrase = com.google.common.base.Ascii.toLowerCase(phrase);
        return text.indexOf(phrase, start);
    }

    public static String removeQuotes(String s) {
        if (StringUtils.isBlank(s)) return s;

        s = s.trim();
        if (StringUtils.isBlank(s)) return s;

        if (s.charAt(0) == '"' && s.charAt(s.length() - 1) == '"') s = s.substring(1, s.length() - 1);
        if (StringUtils.isBlank(s)) return s;

        if (s.charAt(0) == '\'' && s.charAt(s.length() - 1) == '\'') s = s.substring(1, s.length() - 1);
        return s.trim();
    }

    public static String getAttribute(String key, String htmlTag) {
        return getAttribute(key, htmlTag, false);
    }

    public static String getAttribute(String key, String htmlTag, boolean startsWith) {
        if (StringUtils.isBlank(key) || StringUtils.isBlank(htmlTag)) return null;

        AttributeMatch m = findAttribute(key, htmlTag, startsWith);
        if (m == null) return null;

        // text: the whole attribute, name and optional value; value: just the value, with its quotes
        String value = m.text();
        if (!startsWith && m.value() != null) {
            // Return just the value part without quotes
            value = m.value();
            // Remove quotes if present
            if ((value.startsWith("\"") && value.endsWith("\"")) || 
                (value.startsWith("'") && value.endsWith("'"))) {
                value = value.substring(1, value.length() - 1);
            }
        }

        return value.trim();
    }

    public static int getAttributePos(String key, String htmlTag) {
        int pos = -1;
        if (StringUtils.isBlank(key) || StringUtils.isBlank(htmlTag)) return pos;

        AttributeMatch m = findAttribute(key, htmlTag, false);
        if (m == null) return pos;

        return m.start();
    }

    /**
     * Returns the end position of an attribute in an HTML tag (after the attribute value and closing quote).
     * This is useful for inserting new attributes after an existing attribute.
     *
     * @param key the attribute name to find
     * @param htmlTag the HTML tag content to search in
     * @return the position after the attribute's closing quote, or -1 if not found
     * @since 2025-10-30
     */
    public static int getAttributeEndPos(String key, String htmlTag) {
        int pos = -1;
        if (StringUtils.isBlank(key) || StringUtils.isBlank(htmlTag)) return pos;

        AttributeMatch m = findAttribute(key, htmlTag, false);
        if (m == null) return pos;

        return m.end();
    }

    public static ArrayList<String> listRichTextLetterTemplates() {
        String imagePath = CarlosProperties.getInstance().getEformImageDirectory();
        MiscUtils.getLogger().debug("Img Path: " + imagePath);
        File dir;
        try {
            dir = PathValidationUtils.resolveConfiguredDirectory(imagePath, "eform image path");
        } catch (SecurityException e) {
            MiscUtils.getLogger().warn("eForm image path is unavailable", e);
            return new ArrayList<String>();
        }
        String[] files = getRichTextLetterTemplates(dir);
        ArrayList<String> fileList;
        if (files != null) fileList = new ArrayList<String>(Arrays.asList(files));
        else fileList = new ArrayList<String>();

        return fileList;
    }

    public static String[] getRichTextLetterTemplates(File dir) {
        ArrayList<String> results = getFiles(dir, ".*(rtl)$", null);
        return results.toArray(new String[0]);
    }

    public static ArrayList<String> getFiles(File dir, String ext, ArrayList<String> files) {
        if (files == null) {
            files = new ArrayList<String>();
        }
        if (!dir.isDirectory()) return files;
        String[] names = dir.list();
        if (names == null) {
            logger.warn("Unable to list the eForm template directory");
            return files;
        }
        for (String fileName : names) {
            if (fileName.toLowerCase(Locale.ROOT).matches(ext)) {
                files.add(fileName);
            }
        }
        return files;
    }

    public static ArrayList<HashMap<String, ? extends Object>> getFormsSameFidSamePatient(String fdid, String sortBy, String userRoles) {
        return getFormsSameFidSamePatient(fdid, sortBy, role -> userRoles == null
                || OscarRoleObjectPrivilege.checkPrivilege(userRoles, OscarRoleObjectPrivilege.getPrivilegeProp("_eform." + role),
                        SecurityInfoManager.READ));
    }

    public static ArrayList<HashMap<String, ? extends Object>> getFormsSameFidSamePatient(LoggedInInfo login, String fdid, String sortBy) {
        if (login == null || StringUtils.isBlank(login.getLoggedInProviderNo())) {
            return new ArrayList<>();
        }
        return getFormsSameFidSamePatient(fdid, sortBy, currentRoleAccess(login));
    }

    private static ArrayList<HashMap<String, ? extends Object>> getFormsSameFidSamePatient(String fdid, String sortBy, Predicate<String> mayReadRole) {
        List<EFormData> allEformDatas = eFormDataDao().getFormsSameFidSamePatient(Integer.valueOf(fdid));

        if (SUBJECT.equals(sortBy)) Collections.sort(allEformDatas, EFormData.FORM_SUBJECT_COMPARATOR);
        else Collections.sort(allEformDatas, EFormData.FORM_DATE_COMPARATOR);

        ArrayList<HashMap<String, ? extends Object>> results = new ArrayList<HashMap<String, ? extends Object>>();
        try {
            for (EFormData eFormData : allEformDatas) {
                // filter eform by role type
                String tempRole = StringUtils.trimToNull(eFormData.getRoleType());
                if (tempRole != null && !mayReadRole.test(tempRole)) {
                    continue;
                }
                HashMap<String, Object> curht = new HashMap<String, Object>();
                curht.put("fdid", eFormData.getId().toString());
                curht.put("fid", eFormData.getFormId().toString());
                curht.put("formName", eFormData.getFormName());
                curht.put("formSubject", eFormData.getSubject());
                curht.put("formDate", eFormData.getFormDate().toString());
                curht.put("formTime", eFormData.getFormTime().toString());
                curht.put("formDateAsDate", eFormData.getFormDate());
                curht.put("roleType", eFormData.getRoleType());
                curht.put("providerNo", eFormData.getProviderNo());
                results.add(curht);
            }
        } catch (Exception sqe) {
            logger.error("Error: {}", LogSafe.exceptionTrace(sqe));
        }
        return (results);
    }


    public static List<EFormData> listPatientEFormsShowLatestOnly(String demographicNo) {
        //return all current eforms belonging to patient
        //if eform is showLatestFormOnly, return only the latest one

        List<EFormData> list = new ArrayList<EFormData>();
        List<EFormData> currentEForms = eFormDataDao().findByDemographicIdCurrent(NumberUtils.toInt(demographicNo), true);
        if (currentEForms == null) return list;

        for (EFormData eform : currentEForms) {
            if (eform.isShowLatestFormOnly()) {
                if (EFormUtil.isLatestShowLatestFormOnlyPatientForm(eform.getId())) {
                    list.add(eform);
                }
            } else {
                list.add(eform);
            }
        }
        return list;
    }

    public static boolean isLatestShowLatestFormOnlyPatientForm(Integer fdid) {
        return eFormDataDao().isLatestShowLatestFormOnlyPatientForm(fdid);
    }

    private static void requirePreventionDateSafety(ParameterizedSql sql, Integer demographicNo) {
        if (demographicNo != null && io.github.carlos_emr.carlos.prevention.PreventionReadSafetyService.readsPreventions(sql.getSql())) {
            io.github.carlos_emr.carlos.prevention.PreventionData.requireExactDates(demographicNo);
        }
    }

    private static void setFormStatus(String fid, boolean status) {

        io.github.carlos_emr.carlos.commn.model.EForm eform = eformDao().find(ConversionUtils.fromIntString(fid));
        if (eform == null) {
            logger.error("Unable to find EForm for {}", LogSafe.sanitize(fid)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            return;
        }
        eform.setCurrent(status);
        eformDao().merge(eform);
    }

    /**
     * The name of an HTML attribute in an eForm tag.
     *
     * <p>Names may contain {@code $} because eForm markup uses it for its own attributes
     * ({@code eform$name}, {@code var$value}, {@code ref$<field>} and {@code link$eform}); without it
     * those attributes are never found, and their halves are read as ordinary attributes. The name
     * class must stay disjoint from whitespace and {@code =}, so the end of a name is never ambiguous
     * and matching stays linear (this replaced a ReDoS-prone pattern).</p>
     */
    static final Pattern ATTRIBUTE_NAME_PATTERN = Pattern.compile("[a-zA-Z][a-zA-Z0-9_:$-]*");

    /**
     * The optional value right after an attribute name: group 1 is the value with its quotes. It is
     * applied with {@code lookingAt} to a region that starts at the end of each name, and the {@code ^}
     * says so: it is only ever tried there, never at every position of the tag. Because a name never
     * ends at whitespace or {@code =}, trying the value only after the whole name finds exactly what one
     * combined {@code name(value)?} pattern found; it is kept separate so each pattern stays simple.
     */
    static final Pattern ATTRIBUTE_VALUE_PATTERN = Pattern.compile("^\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)");

    /**
     * One attribute found in a tag.
     *
     * @param name  the attribute name
     * @param text  the whole attribute, name and optional value
     * @param value the value with its quotes, or {@code null} for a name without a value
     * @param start the index of the name in the tag
     * @param end   the index after the attribute
     */
    record AttributeMatch(String name, String text, String value, int start, int end) { }

    /** Every attribute of a tag, in order (see {@link #firstAttribute}). */
    static List<AttributeMatch> scanAttributes(CharSequence htmlTag) {
        List<AttributeMatch> attributes = new ArrayList<>();
        firstAttribute(htmlTag, attribute -> {
            attributes.add(attribute);
            return false;
        });
        return attributes;
    }

    /**
     * Scans a tag's attributes in order, the way one combined attribute pattern's {@code find()} loop
     * did (each name, then its value if one follows, then the next name after it), and stops at the
     * first one {@code wanted} accepts.
     *
     * @return that attribute, or {@code null} if none is accepted
     */
    private static AttributeMatch firstAttribute(CharSequence htmlTag, Predicate<AttributeMatch> wanted) {
        Matcher name = ATTRIBUTE_NAME_PATTERN.matcher(htmlTag);
        Matcher value = ATTRIBUTE_VALUE_PATTERN.matcher(htmlTag);
        int from = 0;
        while (from < htmlTag.length() && name.find(from)) {
            int end = name.end();
            String attributeValue = null;
            value.region(end, htmlTag.length());
            if (value.lookingAt()) {
                end = value.end();
                attributeValue = value.group(1);
            }
            AttributeMatch attribute = new AttributeMatch(name.group(), htmlTag.subSequence(name.start(), end).toString(),
                    attributeValue, name.start(), end);
            if (wanted.test(attribute)) {
                return attribute;
            }
            from = end;
        }
        return null;
    }

    private static AttributeMatch findAttribute(String key, String htmlTag, boolean startsWith) {
        if (StringUtils.isBlank(key) || StringUtils.isBlank(htmlTag)) return null;

        String wanted = lowerCase(key.trim());
        return firstAttribute(htmlTag, attribute -> {
            String keypart = lowerCase(attribute.name());
            return keypart.equals(wanted) || (startsWith && keypart.startsWith(wanted));
        });
    }

    /** Attribute names are ASCII, so lower-casing them must not depend on the server's locale. */
    private static String lowerCase(String attributeName) {
        return attributeName.toLowerCase(Locale.ROOT);
    }

    private static String putTemplateValues(ArrayList<String> paramNames, ArrayList<String> paramValues, String template) {
        if (StringUtils.isBlank(template)) return template;

        String tag = "$t{";
        String nwTemplate = "";
        int pointer = 0;
        ArrayList<Integer> fieldBeginList = getFieldIndices(tag, template);
        for (int fieldBegin : fieldBeginList) {
            nwTemplate += template.substring(pointer, fieldBegin);
            int fieldEnd = template.indexOf("}", fieldBegin);
            pointer = fieldEnd + 1;
            String field = template.substring(fieldBegin + tag.length(), fieldEnd);
            if (paramNames.contains(field)) {
                nwTemplate += paramValues.get(paramNames.indexOf(field));
            } else {
                nwTemplate += "";
                logger.debug("Cannot find input name {" + field + "} in eform");
            }
        }
        nwTemplate += template.substring(pointer, template.length());
        return nwTemplate;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static String putTemplateEformValues(EForm eForm, String fdid, String path, String template) {
        if (eForm == null || StringUtils.isBlank(template)) return template;

        // $te{eform.provider} is the field eForm templates have always used; a 2025 package rename changed it
        // to $te{eform.providers}. Both give the submitting provider.
        String[] efields = {"name", "subject", "patient", "provider", "providers", "link"};
        String[] eValues = {eForm.getFormName(), eForm.getFormSubject(), eForm.getDemographicNo(), eForm.getProviderNo(), eForm.getProviderNo(), "<a href='" + path + "/eform/efmshowform_data?fdid=" + fdid + "' target='_blank'>" + eForm.getFormName() + "</a>"};

        String tag = "$te{";
        String nwTemplate = "";
        int pointer = 0;
        ArrayList<Integer> fieldBeginList = getFieldIndices(tag, template);
        for (int fieldBegin : fieldBeginList) {
            nwTemplate += template.substring(pointer, fieldBegin);
            int fieldEnd = template.indexOf("}", fieldBegin);
            pointer = fieldEnd + 1;
            String field = template.substring(fieldBegin + tag.length(), fieldEnd);
            if (field.equalsIgnoreCase("eform.html")) {
                nwTemplate += "$te{eform.html}";
                continue;
            }
            boolean match = false;
            for (int i = 0; i < efields.length; i++) {
                if (field.equalsIgnoreCase("eform." + efields[i])) {
                    nwTemplate += eValues[i];
                    match = true;
                    break;
                }
            }
            if (!match) {
                nwTemplate += "";
                logger.debug("Cannot find input name {" + field + "} in eform");
            }
        }
        nwTemplate += template.substring(pointer, template.length());
        return nwTemplate;
    }

    private static String putTemplateEformHtml(String html, String template) {
        if (StringUtils.isBlank(html) || StringUtils.isBlank(template)) return "";

        html = removeAction(html);
        String tag = "$te{eform.html}";
        String nwTemplate = "";
        int pointer = 0;
        ArrayList<Integer> fieldBeginList = getFieldIndices(tag, template);
        for (int fieldBegin : fieldBeginList) {
            nwTemplate += template.substring(pointer, fieldBegin);
            nwTemplate += html;
            pointer = fieldBegin + tag.length();
        }
        nwTemplate += template.substring(pointer, template.length());
        return nwTemplate;
    }

    private static String removeAction(String html) {
        if (StringUtils.isBlank(html)) return html;

        Pattern p = Pattern.compile("<form[^<>]*>", Pattern.CASE_INSENSITIVE);
        Matcher m = p.matcher(html);
        String nwHtml = "";
        int pointer = 0;
        while (m.find()) {
            nwHtml += html.substring(pointer, m.start());
            String formTag = m.group();
            pointer += m.start() + formTag.length();
            // Fixed ReDoS vulnerability by using possessive quantifiers and atomic groups
            // This regex removes action and other attributes from form tags
            // Using possessive quantifiers (++) and atomic groups to prevent catastrophic backtracking
            p = Pattern.compile("(?:action\\s*+=\\s*+\"[^>\"]*+\"|action\\s*+=\\s*+'[^>']*+'|action\\s*+=\\s*+[^\\s>]++|[a-zA-Z]++\\s*+=\\s*+\"[^>\"]*+\"|[a-zA-Z]++\\s*+=\\s*+'[^>']*+'|[a-zA-Z]++\\s*+=\\s*+[^\\s>]++)", Pattern.CASE_INSENSITIVE);
            m = p.matcher(formTag);
            nwHtml += m.replaceAll("");
        }
        nwHtml += html.substring(pointer, html.length());
        return nwHtml;
    }

    private static void saveCMNote(EForm eForm, String fdid, String programNo, String code, String note) {
        if (StringUtils.isBlank(note)) return;

        CaseManagementNote cNote = createCMNote(eForm.getDemographicNo(), eForm.getProviderNo(), programNo, note);
        if (!StringUtils.isBlank(code)) {
            Set<CaseManagementIssue> scmi = createCMIssue(eForm.getDemographicNo(), code);
            cNote.setIssues(scmi);
        }
        cmm().saveNoteSimple(cNote);
        CaseManagementNoteLink cmLink = new CaseManagementNoteLink(CaseManagementNoteLink.EFORMDATA, Long.valueOf(fdid), cNote.getId());
        cmDao().save(cmLink);
    }

    private static CaseManagementNote createCMNote(String demographicNo, String providerNo, String programNo, String note) {
        CaseManagementNote cmNote = new CaseManagementNote();
        cmNote.setUpdate_date(new Date());
        cmNote.setObservation_date(new Date());
        cmNote.setDemographic_no(demographicNo);
        cmNote.setProviderNo(providerNo);
        cmNote.setSigning_provider_no(providerNo);
        cmNote.setSigned(true);
        cmNote.setHistory("");

        SecRoleDao secRoleDao = (SecRoleDao) SpringUtils.getBean(SecRoleDao.class);
        SecRole doctorRole = secRoleDao.findByName("doctor");
        cmNote.setReporter_caisi_role(doctorRole.getId().toString());

        cmNote.setReporter_program_team("0");
        cmNote.setProgram_no(programNo);
        cmNote.setUuid(UUID.randomUUID().toString());
        cmNote.setNote(note);

        return cmNote;
    }

    private static Set<CaseManagementIssue> createCMIssue(String demographicNo, String code) {
        Issue isu = cmm().getIssueInfoByCode(code);
        CaseManagementIssue cmIssu = cmm().getIssueById(demographicNo, isu.getId().toString());
        if (cmIssu == null) {
            cmIssu = new CaseManagementIssue();
            cmIssu.setDemographic_no(Integer.valueOf(demographicNo));
            cmIssu.setIssue_id(isu.getId());
            cmIssu.setType(isu.getType());
            cmm().saveCaseIssue(cmIssu);
        }

        Set<CaseManagementIssue> sCmIssu = new HashSet<CaseManagementIssue>();
        sCmIssu.add(cmIssu);
        return sCmIssu;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static ArrayList<Integer> getFieldIndices(String fieldtag, String s) {
        ArrayList<Integer> fieldIndexList = new ArrayList<Integer>();
        if (StringUtils.isBlank(fieldtag) || StringUtils.isBlank(s)) return fieldIndexList;

        fieldtag = com.google.common.base.Ascii.toLowerCase(fieldtag);
        s = com.google.common.base.Ascii.toLowerCase(s);

        int from = 0;
        int fieldAt = s.indexOf(fieldtag, from);
        while (fieldAt >= 0) {
            fieldIndexList.add(fieldAt);
            from = fieldAt + 1;
            fieldAt = s.indexOf(fieldtag, from);
        }
        return fieldIndexList;
    }

    private static String getContent(String tag, String template, String dflt) {
        ArrayList<String> contents = getWithin(tag, template);
        if (contents.isEmpty()) return dflt;

        String content = contents.get(0).trim();

        while (content.length() > 0 && Character.isWhitespace(content.charAt(0))) {
            content = content.substring(1);
            content = content.trim();
        }
        while (content.length() > 0 && Character.isWhitespace(content.charAt(content.length() - 1))) {
            content = content.substring(0, content.length() - 1);
            content = content.trim();
        }
        return content;
    }

    private static ArrayList<String> getWithin(String tag, String s) {
        ArrayList<String> within = new ArrayList<String>();
        if (StringUtils.isBlank(tag) || StringUtils.isBlank(s)) return within;

        ArrayList<String> w = getWhole(tag, s);
        for (String whole : w) {
            int begin = getBeginTag(tag, whole).length();
            int end = whole.length() - ("</" + tag + ">").length();
            within.add(whole.substring(begin, end));
        }
        return within;
    }

    private static ArrayList<String> getWhole(String tag, String s) {
        ArrayList<String> whole = new ArrayList<String>();
        if (StringUtils.isBlank(tag) || StringUtils.isBlank(s)) return whole;

        String sBegin = "<" + tag;
        String sEnd = "</" + tag + ">";
        int begin = -1;
        boolean search = true;
        while (search) {
            begin = findIgnoreCase(sBegin, s, begin + 1);
            if (begin == -1) {
                search = false;
                break;
            }
            int end = findIgnoreCase(sEnd, s, begin);

            // search for middle begin tags; if found, extend end tag to include complete begin-end within
            int mid_begin = findIgnoreCase(sBegin, s, begin + 1);
            int count_mbegin = 0;
            while (mid_begin >= 0 && mid_begin < end) {
                count_mbegin++;
                mid_begin = findIgnoreCase(sBegin, s, mid_begin + 1);
            }
            while (count_mbegin > 0) {
                end = findIgnoreCase(sEnd, s, end + 1);
                if (end >= 0) count_mbegin--;
                else count_mbegin = -1;
            }
            // end search

            if (begin >= 0 && end >= 0) {
                whole.add(s.substring(begin, end + sEnd.length()));
            }
        }
        return whole;
    }

    private static String getBeginTag(String tag, String template) {
        if (StringUtils.isBlank(tag) || StringUtils.isBlank(template)) return "";

        Pattern p = Pattern.compile("<" + tag + "[^<>]*>", Pattern.CASE_INSENSITIVE);
        Matcher m = p.matcher(template);
        return m.find() ? m.group() : "";
    }

    private static String[] getSentList(String sentListTxt) {
        String[] sentList = sentListTxt.split(",");
        for (int i = 0; i < sentList.length; i++) {
            sentList[i] = sentList[i].trim();
        }
        return sentList;
    }

    private static void sortByProviderName(List<EFormData> allEformDatas) {
        if (allEformDatas == null || allEformDatas.isEmpty()) return;

        for (int i = allEformDatas.size() - 1; i > 0; i--) {

            boolean swapped = false;
            for (int j = 0; j < i; j++) {
                String providerName = providerDao().getProviderNameLastFirst(allEformDatas.get(j).getProviderNo());
                String providerNamePlus = providerDao().getProviderNameLastFirst(allEformDatas.get(j + 1).getProviderNo());

                if (providerName.compareToIgnoreCase(providerNamePlus) > 0) {
                    EFormData tmp = allEformDatas.get(j);
                    allEformDatas.set(j, allEformDatas.get(j + 1));
                    allEformDatas.set(j + 1, tmp);
                    swapped = true;
                }
            }
            if (!swapped) break;
        }
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static String getEqualIgnoreCase(ArrayList<String> lst, String str) {
        if (lst == null || lst.isEmpty() || StringUtils.isBlank(str)) return null;

        for (String strLst : lst) {
            if (str.trim().equalsIgnoreCase(strLst.trim())) return strLst.trim();
        }
        return null;
    }

    /**
     * Local EFormData Factory
     */
    public static EFormData toEFormData(EForm eForm) {
        EFormData eFormData = new EFormData();
        eFormData.setFormId(Integer.parseInt(eForm.getFid()));
        eFormData.setFormName(eForm.getFormName());
        eFormData.setSubject(eForm.getFormSubject());
        eFormData.setDemographicId(Integer.parseInt(eForm.getDemographicNo()));
        eFormData.setCurrent(true);
        eFormData.setFormDate(new Date());
        eFormData.setFormTime(eFormData.getFormDate());
        eFormData.setProviderNo(eForm.getProviderNo());
        eFormData.setFormData(eForm.getFormHtml());
        eFormData.setShowLatestFormOnly(eForm.isShowLatestFormOnly());
        eFormData.setPatientIndependent(eForm.isPatientIndependent());
        eFormData.setRoleType(eForm.getRoleType());

        return (eFormData);
    }

    /**
     * Errors found during the eForm runtime are logged into the eForm
     * table and a status of unstable is set.
     * These logs are added in order to track and pre-emptively discourage use of poorly
     * developed eForms that are imported from external sources.
     */
    public static void logError(int formId, String error) {
        io.github.carlos_emr.carlos.commn.model.EForm eform = eformDao().findById(formId);

        /*
         * DEFAULT is always stable = true
         * Reaching this point indicates an error. This form is not stable.
         * This status can be reversed by deleting this entry and then uploading
         * a new stable eform
         */
        eform.setStable(Boolean.FALSE);

//		/*
//		 * Logs are stored and compared with JSON.
//		 */
//		if(error != null && ! error.isEmpty()) {
//			String currentErrors = eform.getErrorLog();
//			JSONArray jsonArray;
//			if(currentErrors == null || currentErrors.isEmpty()) {
//				jsonArray = objectMapper.createArrayNode();
//				jsonArray.add(error);
//			} else {
//				jsonArray = objectMapper.valueToTree(currentErrors);
//				boolean addError = true;
//				for(Object jsonArrayObject : jsonArray) {
//					if(((String)jsonArrayObject).equalsIgnoreCase(error)) {
//						addError = false;
//						break;
//					}
//				}
//				if(addError) {
//					jsonArray.add(error);
//				}
//			}
//			eform.setErrorLog(jsonArray.toString());
//		}

        eformDao().merge(eform);
    }
}
