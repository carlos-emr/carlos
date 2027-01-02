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
package io.github.carlos_emr.carlos.webserv.rest;


import java.io.IOException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestInternalServerErrorException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestStreamingOutput;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementPrint;
import io.github.carlos_emr.carlos.casemgmt.service.ChartPrintDateRange;
import io.github.carlos_emr.carlos.commn.dao.EncounterTemplateDao;
import io.github.carlos_emr.carlos.commn.model.CdsLegacyProjectionException;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService;
import io.github.carlos_emr.carlos.commn.model.EncounterTemplate;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.PreferenceManager;
import io.github.carlos_emr.carlos.managers.PreferenceManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.carlosrx.RxPageResolver;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.webserv.rest.conversion.EncounterTemplateConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.summary.Summary;
import io.github.carlos_emr.carlos.webserv.rest.to.EncounterTemplateResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.EncounterTemplateTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.MenuItemTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.SummaryTo1;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;


@Component("recordUxService")
@RequestMapping(value = "/recordUX", consumes = MediaType.APPLICATION_JSON_VALUE)
public class RecordUxService extends AbstractServiceImpl {
    private static final Logger logger = MiscUtils.getLogger();
    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private SecurityInfoManager securityInfoManager;

    @Autowired
    private ConsultationManager consultationManager;

    @Autowired
    private EncounterTemplateDao encounterTemplateDao;

    @Autowired
    private PreferenceManager preferenceManager;

    private CdsLegacyProjectionService cdsLegacyProjectionService;

    /** Sets the imported CDS record check the chart print makes before it returns its stream. */
    @Autowired
    public void setCdsLegacyProjectionService(CdsLegacyProjectionService cdsLegacyProjectionService) {
        this.cdsLegacyProjectionService = cdsLegacyProjectionService;
    }

    /**
     * $scope.recordtabs2 = [
     * {id : 0, name : 'Master', url : 'partials/master.html'},
     * {id : 1, name : 'Summary', url : 'partials/summary.html'},
     * {id : 2, name : 'Rx', url : 'partials/prescript.jsp'},
     * {id : 3, name : 'Msg', url : 'partials/summary.html'},
     * {id : 4, name : 'Trackers', url : 'partials/tracker.jsp'},
     * {id : 5, name : 'Consults', url : 'partials/summary.html'},
     * {id : 6, name : 'Forms', url : 'partials/formview.html'},
     * {id : 7, name : 'Prevs/Measurements', url : 'partials/summary.html'},
     * {id : 8, name : 'Ticklers', url : 'partials/summary.html'},
     * {id : 10, name : 'Allergies', url : 'partials/summary.html'},
     * {id : 11, name : 'CPP', url : 'partials/cpp.html'},
     * {id : 12, name : 'Labs/Docs', url : 'partials/labview.html'},
     * {id : 13, name : 'Billing', url : 'partials/billing.jsp'}
     * ];
     * ...
     **/

    @GetMapping(value = "/{demographicNo}/recordMenu", produces = MediaType.APPLICATION_JSON_VALUE)
    public List<MenuItemTo1> getRecordMenu(@PathVariable("demographicNo") Integer demographicNo) {
        io.github.carlos_emr.carlos.webserv.rest.util.PatientApiAccess.requireChart(getLoggedInInfo(), securityInfoManager, demographicNo);
        logger.debug("Getting record menu");
        LoggedInInfo loggedInInfo = getLoggedInInfo();

        int idCounter = 0;

        List<MenuItemTo1> menulist = new ArrayList<MenuItemTo1>();
        if (securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_demographic", "r", demographicNo.toString())) {
            menulist.add(MenuItemTo1.generateStateMenuItem(idCounter, "Details", "record.details"));
        }

        if (securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_eChart", "r", demographicNo.toString())) {
            menulist.add(MenuItemTo1.generateStateMenuItem(idCounter++, "Summary", "record.summary"));
        }

        if (securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.forms", "r", demographicNo.toString()) || securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.eforms", "r", demographicNo.toString())) {
            menulist.add(MenuItemTo1.generateStateMenuItem(idCounter++, "Forms", "record.forms"));
        }

        if (securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.viewTickler", "r", demographicNo.toString())) {
            menulist.add(MenuItemTo1.generateStateMenuItem(idCounter++, "Tickler", "record.tickler"));
        }

        //Remove until available
        //if (securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.documents", "r", demographicNo.toString()) || securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.labResult", "r", demographicNo.toString()) ) {
        //	menulist.add(MenuItemTo1.generateStateMenuItem(idCounter++, "Labs/Docs", "record.labsdocs"));
        //}

        if (securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.prescriptions", "r", demographicNo.toString())) {
            menulist.add(new MenuItemTo1(idCounter++, "Rx", ".." + RxPageResolver.prescribe(loggedInInfo) + "?demographicNo=" + demographicNo));
            menulist.add(MenuItemTo1.generateStateMenuItem(idCounter++, "Rx", "record.prescript"));
        }

        if (securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.consultations", "r", demographicNo.toString())) {

            //add notification if patient has outstanding consultation requests (incomplete requests > 1 month)
            String outstanding = consultationManager.hasOutstandingConsultations(loggedInInfo, demographicNo) ? "outstanding" : null;

            if (!consultationManager.isConsultRequestEnabled() && consultationManager.isConsultResponseEnabled()) {
                menulist.add(new MenuItemTo1(idCounter++, "Consultation Responses", "record.consultResponses." + demographicNo, null));
            } else if (consultationManager.isConsultRequestEnabled() && consultationManager.isConsultResponseEnabled()) {
                MenuItemTo1 consultMenu = new MenuItemTo1(idCounter++, "Consultations", null, outstanding);
                consultMenu.setDropdown(true);

                List<MenuItemTo1> consultList = new ArrayList<MenuItemTo1>();
                consultList.add(new MenuItemTo1(idCounter++, "Consultation Requests", "record.consultRequests." + demographicNo, outstanding));
                consultList.add(new MenuItemTo1(idCounter++, "Consultation Responses", "record.consultResponses." + demographicNo, null));
                consultMenu.setDropdownItems(consultList);

                menulist.add(consultMenu);
            } else {
                menulist.add(new MenuItemTo1(idCounter++, "Consultations", "record.consultRequests." + demographicNo, outstanding));
            }
        }

        MenuItemTo1 moreMenu = new MenuItemTo1(idCounter++, "More", null);
        moreMenu.setDropdown(true);

        List<MenuItemTo1> morelist = new ArrayList<MenuItemTo1>();
		
		/*if (securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.preventions", "r", demographicNo.toString())) {
			morelist.add(new MenuItemTo1(idCounter++, "Preventions", "../prevention/ViewPreventionIndex?demographic_no="+demographicNo));
		}*/
		
		/*if (securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.viewTickler", "r", demographicNo.toString())) {
			if ( org.oscarehr.commons.IsPropertiesOn.isTicklerPlusEnable()) {
				morelist.add(new MenuItemTo1(idCounter++, "Tickler", "../Tickler?filter.demographicNo="+demographicNo));
			}else {
				morelist.add(new MenuItemTo1(idCounter++, "Tickler", "..//tickler/ViewTicklerDemoMain?demoview="+demographicNo));
			}
		}*/

        if (securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.DxRegistry", "r", demographicNo.toString())) {
            morelist.add(new MenuItemTo1(idCounter++, "Disease Registry", "../oscarResearch/dxresearch/setupDxResearch?quickList=&demographicNo=" + demographicNo));
        }

        if (securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.oscarMsg", "r", demographicNo.toString())) {
            morelist.add(new MenuItemTo1(idCounter++, "Messenger", "../messenger/DisplayDemographicMessages?orderby=date&boxType=3&demographic_no=" + demographicNo));
        }

        if (securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.oscarMsg", "r", demographicNo.toString())) {
            morelist.add(new MenuItemTo1(idCounter++, "Create Message", "../messenger/SendDemoMessage?demographic_no=" + demographicNo));
        }
        // Requires EctSession bean to open the window.  I think it's best to just redo measurements in a better interface in the record with angular
        //if (checkPermissions("_newCasemgmt.measurements", roleName)){
        //	morelist.add(new MenuItemTo1(2, "Measurements", "../encounter/oscarMeasurements/SetupHistoryIndex?demographic_no="+demographicNo));
        //}

        if (securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.documents", "r", demographicNo.toString())) {
            morelist.add(new MenuItemTo1(idCounter++, "Documents", "../documentManager/ViewDocumentReport?function=demographic&doctype=lab&functionid=" + SafeEncode.forUriComponent(String.valueOf(demographicNo))));
        }

        if (securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.decisionSupportAlerts", "r", demographicNo.toString())) {
            morelist.add(new MenuItemTo1(idCounter++, "DS Guidelines", "../encounter/decisionSupport/guidelineAction?method=list&provider_no=" + loggedInInfo.getLoggedInProviderNo() + "&demographic_no=" + demographicNo));
        }

		/*measurements, <a onclick="popupPage(600, 1000,'measurements69','/oscar/encounter/oscarMeasurements/SetupHistoryIndex'); return false;" href="#">Measurements</a>
		 <a onclick="popupPage(500, 900,'episode69','/oscar/Episode?method=list&amp;demographicNo=69'); return false;" href="#">Episodes</a>
		 <a onclick="popupPage(500, 900,'pregnancy69','/oscar/Pregnancy?method=list&amp;demographicNo=69'); return false;" href="#">Pregnancies</a>
		 */
        if (!morelist.isEmpty()) {  // If the more list is empty no sense in displaying it.
            moreMenu.setDropdownItems(morelist);
            menulist.add(moreMenu);
        }

        return menulist;
		/*
		 * ADD A WAY TO CHECK IF THE USER HAS AUTHORIZATION to specific modules.
		 * 		  
	    | _newCasemgmt.allergies                      
		| _newCasemgmt.riskFactors                       
		| _newCasemgmt.calculators           
		| _newCasemgmt.templates             
		| _newCasemgmt.cpp                   
		 */
    }

    //This will be more dynamic in the future but will
    @GetMapping(value = "/{demographicNo}/summary/{summaryName}", produces = MediaType.APPLICATION_JSON_VALUE)
    public List<SummaryTo1> getSummary(@PathVariable("demographicNo") Integer demographicNo,
                                       @PathVariable("summaryName") String summaryName) {
        io.github.carlos_emr.carlos.webserv.rest.util.PatientApiAccess.requireChart(getLoggedInInfo(), securityInfoManager, demographicNo);
        LoggedInInfo loggedInInfo = getLoggedInInfo(); // LoggedInInfo.loggedInInfo.get();
        logger.debug("Getting record summary");
        List<SummaryTo1> summaryList = null;
        int count = 0;

        if ("right".equals(summaryName)) {
            summaryList = new ArrayList<SummaryTo1>();
            if ((securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.documents", "r", demographicNo.toString()) || securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.labResult", "r", demographicNo.toString())) && preferenceManager.displaySummaryItem(loggedInInfo, PreferenceManagerImpl.INCOMING_POS)) {
                summaryList.add(new SummaryTo1("Incoming", count++, SummaryTo1.INCOMING_CODE));
            }

            if (securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.decisionSupportAlerts", "r", demographicNo.toString()) && preferenceManager.displaySummaryItem(loggedInInfo, PreferenceManagerImpl.DS_SUPPORT_POS)) {
                summaryList.add(new SummaryTo1("Decision Support", count++, SummaryTo1.DECISIONSUPPORT_CODE));
            }
        } else if ("left".equals(summaryName)) {
            summaryList = new ArrayList<SummaryTo1>();
            if (securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_prevention", "r", demographicNo.toString()) && preferenceManager.displaySummaryItem(loggedInInfo, PreferenceManagerImpl.PREVENTION_POS)) {
                summaryList.add(new SummaryTo1("Preventions", count++, SummaryTo1.PREVENTIONS));
            }

            if (securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.prescriptions", "r", demographicNo.toString()) && preferenceManager.displaySummaryItem(loggedInInfo, PreferenceManagerImpl.MEDS_POS)) {
                summaryList.add(new SummaryTo1("Medications", count++, SummaryTo1.MEDICATIONS_CODE));
            }

            if (securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.otherMeds", "r", demographicNo.toString()) && preferenceManager.displaySummaryItem(loggedInInfo, PreferenceManagerImpl.OTHER_MEDS_POS)) {
                summaryList.add(new SummaryTo1("Other Meds", count++, SummaryTo1.OTHERMEDS_CODE));
            }

            if (preferenceManager.displaySummaryItem(loggedInInfo, PreferenceManagerImpl.ONGOING_POS)) {
                summaryList.add(new SummaryTo1("Ongoing Concerns", count++, SummaryTo1.ONGOINGCONCERNS_CODE));
            }

            if (securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.medicalHistory", "r", demographicNo.toString()) && preferenceManager.displaySummaryItem(loggedInInfo, PreferenceManagerImpl.MED_HX_POS)) {
                summaryList.add(new SummaryTo1("Medical History", count++, SummaryTo1.MEDICALHISTORY_CODE));
            }

            if (preferenceManager.displaySummaryItem(loggedInInfo, PreferenceManagerImpl.SOC_HX_POS)) {
                //summaryList[2] = new SummaryTo1("Social/Family History", 2,"socfamhx");
                summaryList.add(new SummaryTo1("Social History", count++, SummaryTo1.SOCIALHISTORY_CODE));
            }

            if (securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.familyHistory", "r", demographicNo.toString()) && preferenceManager.displaySummaryItem(loggedInInfo, PreferenceManagerImpl.FAM_HX_POS)) {
                summaryList.add(new SummaryTo1("Family History", count++, SummaryTo1.FAMILYHISTORY_CODE));
            }

            if (preferenceManager.displaySummaryItem(loggedInInfo, PreferenceManagerImpl.REMINDERS_POS)) {
                summaryList.add(new SummaryTo1("Reminders", count++, SummaryTo1.REMINDERS_CODE));
            }

            if (preferenceManager.displaySummaryItem(loggedInInfo, PreferenceManagerImpl.RISK_FACTORS_POS)) {
                summaryList.add(new SummaryTo1("Risk Factors", count++, SummaryTo1.RISK_FACTORS));
            }

            if (preferenceManager.displaySummaryItem(loggedInInfo, PreferenceManagerImpl.ALLERGIES_POS)) {
                summaryList.add(new SummaryTo1("Allergies", count++, SummaryTo1.ALLERGIES));
            }

            if ((securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.forms", "r", demographicNo.toString()) || securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.eforms", "r", demographicNo.toString())) && preferenceManager.displaySummaryItem(loggedInInfo, PreferenceManagerImpl.ASSESSMENTS_POS)) {
                summaryList.add(new SummaryTo1("Assessments", count++, SummaryTo1.ASSESSMENTS_CODE));
            }
            //summaryList[9] = new SummaryTo1("Outgoing", 7,"outgoing");
        } else if ("rxLeft".equals(summaryName)) {
            summaryList = new ArrayList<SummaryTo1>();

            if (preferenceManager.displaySummaryItem(loggedInInfo, PreferenceManagerImpl.ALLERGIES_POS)) {
                summaryList.add(new SummaryTo1("Allergies", count++, SummaryTo1.ALLERGIES));
            }

        } else if ("rxRight".equals(summaryName)) {
            summaryList = new ArrayList<SummaryTo1>();

            if (securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_newCasemgmt.decisionSupportAlerts", "r", demographicNo.toString()) && preferenceManager.displaySummaryItem(loggedInInfo, PreferenceManagerImpl.DS_SUPPORT_POS)) {
                summaryList.add(new SummaryTo1("Decision Support", count++, SummaryTo1.DECISIONSUPPORT_CODE));
            }
        }
        return summaryList;
    }


    private static final Map<String, String> MY_MAP = createMap();

    private static Map<String, String> createMap() {
        Map<String, String> result = new HashMap<String, String>();

        result.put("preventions", "preventionsSummary");
        result.put("meds", "rxSummary");
        result.put("othermeds", "issueNoteSummary");
        result.put("ongoingconcerns", "ongoingConcernDxRegSummary");
        result.put("medhx", "issueNoteSummary");
        result.put("socfamhx", "issueNoteSummary");
        result.put("reminders", "issueNoteSummary");
        result.put("assessments", "formsSummary");
        result.put("outgoing", "formsSummary");
        result.put("sochx", "issueNoteSummary");
        result.put("famhx", "issueNoteSummary");
        result.put("incoming", "labsDocsSummary");
        result.put("dssupport", "decisionSupportSummary");
        result.put("allergies", "allergiesSummary");
        result.put("riskfactors", "issueNoteSummary");

        return Collections.unmodifiableMap(result);
    }


    @GetMapping(value = "/{demographicNo}/fullSummary/{summaryCode}", produces = MediaType.APPLICATION_JSON_VALUE)
    public SummaryTo1 getFullSummmary(@PathVariable("demographicNo") Integer demographicNo,
                                      @PathVariable("summaryCode") String summaryCode) {
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eChart", "r", demographicNo)) {
            throw new SecurityException("missing required sec object (_eChart)");
        }
        io.github.carlos_emr.carlos.webserv.rest.util.PatientApiAccess.requireChart(
                loggedInInfo, securityInfoManager, demographicNo);
        if (summaryCode == null || !MY_MAP.containsKey(summaryCode)) {
            throw new RestBadRequestException("Unknown summary");
        }
        List<String> required = switch (summaryCode) {
            case "allergies" -> List.of("_allergy");
            case "preventions" -> List.of("_prevention");
            case "meds" -> List.of("_rx");
            case "assessments", "outgoing" -> List.of("_eform");
            case "incoming" -> List.of("_lab", "_edoc", "_newCasemgmt.labResult", "_newCasemgmt.documents");
            case "dssupport" -> List.of("_newCasemgmt.decisionSupportAlerts");
            case "ongoingconcerns" -> List.of("_casemgmt.notes", "_newCasemgmt.DxRegistry");
            case "othermeds" -> List.of("_casemgmt.notes", "_newCasemgmt.otherMeds");
            case "medhx" -> List.of("_casemgmt.notes", "_newCasemgmt.medicalHistory");
            case "famhx", "socfamhx" -> List.of("_casemgmt.notes", "_newCasemgmt.familyHistory");
            case "riskfactors" -> List.of("_casemgmt.notes", "_newCasemgmt.riskFactors");
            // The supported security catalogue has no separate social-history or reminder object.
            case "reminders", "sochx" -> List.of("_casemgmt.notes");
            default -> throw new RestBadRequestException("Unknown summary");
        };
        var scopes = switch (summaryCode) {
            case "allergies" -> List.of("allergy.read");
            case "preventions" -> List.of("prevention.read");
            case "meds" -> List.of("rx.read");
            case "assessments", "outgoing" -> List.of("eform.read");
            case "incoming" -> List.of("lab.read", "document.read");
            // No independent decision-support scope is available for delegated clients.
            case "dssupport" -> List.of(io.github.carlos_emr.carlos.webserv.oauth.OAuthScopes.UNMAPPED_ENDPOINT);
            case "ongoingconcerns" -> List.of("note.read", "diseaseregistry.read");
            default -> List.of("note.read");
        };
        requireRecordScopes(RestRequestContext.current(), scopes);
        for (String module : required) {
            if (!securityInfoManager.hasPrivilege(loggedInInfo, module, "r", demographicNo.toString())) {
                throw new SecurityException("missing required sec object (" + module + ")");
            }
        }
        SummaryTo1 summary = null;

        Summary summaryInterface = (Summary) SpringUtils.getBean(MY_MAP.get(summaryCode));
        summary = summaryInterface.getSummary(loggedInInfo, demographicNo, summaryCode);

        logger.debug("Record summary prepared");
        return summary;
    }


    @GetMapping(value = "/{demographicNo}/getFamilyHistory", produces = MediaType.APPLICATION_JSON_VALUE)
    public SummaryTo1 getFamilyHistory(@PathVariable("demographicNo") Integer demographicNo) {
        return getFullSummmary(demographicNo, SummaryTo1.FAMILYHISTORY_CODE);
    }

    @GetMapping(value = "/{demographicNo}/getMedicalHistory", produces = MediaType.APPLICATION_JSON_VALUE)
    public SummaryTo1 getMedicalHistory(@PathVariable("demographicNo") Integer demographicNo) {
        return getFullSummmary(demographicNo, SummaryTo1.MEDICALHISTORY_CODE);
    }

    @GetMapping(value = "/{demographicNo}/getOngoingConcerns", produces = MediaType.APPLICATION_JSON_VALUE)
    public SummaryTo1 getOngoingConcerns(@PathVariable("demographicNo") Integer demographicNo) {
        return getFullSummmary(demographicNo, SummaryTo1.ONGOINGCONCERNS_CODE);
    }

    @GetMapping(value = "/{demographicNo}/getOtherMeds", produces = MediaType.APPLICATION_JSON_VALUE)
    public SummaryTo1 getOtherMeds(@PathVariable("demographicNo") Integer demographicNo) {
        return getFullSummmary(demographicNo, SummaryTo1.OTHERMEDS_CODE);
    }

    @GetMapping(value = "/{demographicNo}/getReminders", produces = MediaType.APPLICATION_JSON_VALUE)
    public SummaryTo1 getReminders(@PathVariable("demographicNo") Integer demographicNo) {
        return getFullSummmary(demographicNo, SummaryTo1.REMINDERS_CODE);
    }

    @GetMapping(value = "/{demographicNo}/getRiskFactors", produces = MediaType.APPLICATION_JSON_VALUE)
    public SummaryTo1 getRiskFactors(@PathVariable("demographicNo") Integer demographicNo) {
        return getFullSummmary(demographicNo, SummaryTo1.RISK_FACTORS);
    }

    @GetMapping(value = "/{demographicNo}/getAllergies", produces = MediaType.APPLICATION_JSON_VALUE)
    public SummaryTo1 getAllergies(@PathVariable("demographicNo") Integer demographicNo) {
        return getFullSummmary(demographicNo, SummaryTo1.ALLERGIES);
    }

    @GetMapping(value = "/{demographicNo}/getPreventions", produces = MediaType.APPLICATION_JSON_VALUE)
    public SummaryTo1 getPreventions(@PathVariable("demographicNo") Integer demographicNo) {
        return getFullSummmary(demographicNo, SummaryTo1.PREVENTIONS);
    }

    boolean getBoolean(ObjectNode jsonobject, String key) {
        if (jsonobject.has(key)) {
            return jsonobject.get(key).asBoolean();
        }
        return false;
    }

    String getString(ObjectNode jsonobject, String key) {
        if (jsonobject.has(key)) {
            return jsonobject.get(key).asText();
        }
        return null;
    }


    /**
     * Streams the selected chart sections as a PDF. Date fields apply only to the dates print
     * mode, which requires both bounds; selected/all modes ignore optional stale date fields.
     *
     * <p>The caller must hold patient-scoped demographic, chart and note read privileges and access
     * to the requested patient's record. The PDF carries notes, CPP, medications, labs, preventions
     * and allergies. These checks run before the print options are parsed. Each printed section also
     * needs the patient-scoped read its chart panel needs ({@link CaseManagementPrint#unreadablePrintedSection}):
     * medications {@code _rx}, labs {@code _lab}, preventions {@code _prevention} and allergies
     * {@code _allergy}, checked before the CDS check below.</p>
     * <p>Inaccessible selected notes, invalid chart contexts and sections the caller may not read are
     * refused with {@link RestForbiddenException} before the stream is returned. The
     * stream applies the note and chart context checks again when it is written; rendering failures
     * there remain HTTP 500.</p>
     * <p>As the encounter's own chart print does, the print is refused with HTTP 409 before the
     * stream is returned when the patient's imported CDS record holds data the legacy print cannot
     * show in a printed category ({@link CaseManagementPrint#printedCdsCategories}), rather than
     * printing without it.</p>
     *
     * @param demographicNo patient identifier
     * @param jsonString JSON print options including printType, selectedList and section flags
     * @param request authenticated servlet request used for chart headers
     * @return RestStreamingOutput whose write generates the PDF; rendering failures produce HTTP 500
     * @throws RestForbiddenException before returning the stream if patient-scoped {@code _eChart},
     *         {@code _demographic} or {@code _casemgmt.notes} read, or patient-record access, is denied,
     *         if a printed section's {@code _rx}, {@code _lab}, {@code _prevention} or {@code _allergy}
     *         read is denied, or if the chart context is invalid
     *         or a selected note is not readable
     * @throws RestHttpException HTTP 409 before returning the stream if a printed category
     *         holds imported CDS data the print cannot show, or HTTP 500 if the read boundary itself fails
     * @throws RestBadRequestException before returning the stream if the patient identifier is not positive,
     *         or dates mode has missing, invalid or reversed bounds
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @GetMapping(value = "/{demographicNo}/print", produces = MediaType.APPLICATION_PDF_VALUE)
    public RestStreamingOutput print(@PathVariable("demographicNo") Integer demographicNo,
                                     @RequestParam(value = "printOps", required = false) String jsonString,
                                     HttpServletRequest request) {
        requirePrintRead(demographicNo);

        ObjectNode jsonobject = null;
        try {
            jsonobject = (ObjectNode) objectMapper.readTree(jsonString);
        } catch (Exception e) {
            logger.error("Unable to parse chart print options ({})", e.getClass().getSimpleName());
        }
        //{"printType":"all","cpp":true,"prescript":true,"selectedList":[]}

        final Integer demographicNof = demographicNo;
        HttpServletRequest activeReq = RestRequestContext.current();
        final HttpServletRequest requestf = activeReq != null ? activeReq : request;
        boolean printAllNotesType = "all".equalsIgnoreCase(getString(jsonobject, "printType"));
        final boolean printDateRangeNotes = "dates".equalsIgnoreCase(getString(jsonobject, "printType"));

        Calendar startCal = null;
        Calendar endCal = null;
        if (printDateRangeNotes) {
            if (!(jsonobject.get("dates") instanceof ObjectNode datesJson)
                    || !datesJson.hasNonNull("start") || !datesJson.hasNonNull("end")) {
                throw new RestBadRequestException("Both print date boundaries are required");
            }
            try {
                startCal = jakarta.xml.bind.DatatypeConverter.parseDateTime(datesJson.get("start").asText());
                endCal = jakarta.xml.bind.DatatypeConverter.parseDateTime(datesJson.get("end").asText());
                ChartPrintDateRange.from(startCal, endCal);
            } catch (IllegalArgumentException _) {
                throw new RestBadRequestException("Invalid print date range");
            }
            printAllNotesType = true;
        }
        final Calendar startCalf = startCal;
        final Calendar endCalf = endCal;

        final boolean printAllNotes = printAllNotesType;

        final LoggedInInfo loggedInInfo = getLoggedInInfo();
        final boolean printCPP = getBoolean(jsonobject, "cpp");
        final boolean printRx = getBoolean(jsonobject, "rx");
        final boolean printLabs = getBoolean(jsonobject, "labs");
        final boolean printPreventions = getBoolean(jsonobject, "preventions");
        final boolean printAllergies = getBoolean(jsonobject, "allergies");
        final boolean useDates = printDateRangeNotes;
        List<String> scopes = new java.util.ArrayList<>(List.of("demographic.read", "note.read"));
        if (printRx) scopes.add("rx.read");
        if (printLabs) scopes.add("lab.read");
        if (printPreventions) scopes.add("prevention.read");
        if (printAllergies) scopes.add("allergy.read");
        requireRecordScopes(requestf, scopes);

        final ArrayNode keyArray = (ArrayNode) jsonobject.get("selectedList");
        final String[] noteIds = new String[keyArray.size()];
        for (int i = 0; i < keyArray.size(); i++) {
            noteIds[i] = keyArray.get(i).asText();
        }


        // Refuse here, not in write(): failures thrown while streaming cannot cleanly change HTTP status.
        // Each printed section's own read boundary comes before anything that reads that section, the CDS
        // check included: its answer would otherwise tell a reader without it that imported data exists.
        String unreadableSection = CaseManagementPrint.unreadablePrintedSection(
                object -> securityInfoManager.hasPrivilege(loggedInInfo, object, SecurityInfoManager.READ,
                        demographicNof),
                printRx, printLabs, printPreventions, printAllergies);
        if (unreadableSection != null) {
            throw new RestForbiddenException("missing required sec object (" + unreadableSection + ")");
        }
        final CaseManagementPrint cmp = new CaseManagementPrint();
        try {
            cmp.requirePrintable(loggedInInfo, demographicNof, printAllNotes, noteIds, requestf);
            requireCdsPrintable(demographicNof, CaseManagementPrint.printedCdsCategories(printAllNotes, noteIds,
                    printCPP, printRx, printLabs, printPreventions, printAllergies));
        } catch (RuntimeException e) {
            throw printFailure(e);
        }

        return new RestStreamingOutput() {
            @Override
            public void write(java.io.OutputStream os) throws IOException {
                try {
                    cmp.doPrint(loggedInInfo, demographicNof, printAllNotes, noteIds, printCPP, printRx, printLabs, printPreventions, printAllergies, useDates, startCalf, endCalf, requestf, os);
                } catch (Exception e) {
                    throw printFailure(e);
                }

            }
        };
    }

    /**
     * Refuses, as the encounter's own print does, when the patient's imported CDS record holds data
     * the legacy print cannot show in one of the printed categories; the PDF would otherwise leave it
     * out without a word. A print that shows no category asks nothing, because the service reads an
     * empty category set as the whole chart.
     *
     * @throws CdsLegacyProjectionException if a printed category cannot show the imported record
     */
    private void requireCdsPrintable(Integer demographicNo, Set<String> categories) {
        if (!categories.isEmpty()) {
            cdsLegacyProjectionService.requireSupported(demographicNo, categories);
        }
    }

    /**
     * Maps a chart print failure to its response: a read-boundary refusal is HTTP 403, an imported
     * CDS record the print cannot show is HTTP 409 with the service's plain-text explanation (as the
     * encounter's own print answers), and anything else is logged by type alone (never its message,
     * which may carry chart details) and is HTTP 500.
     */
    private static RestHttpException printFailure(Exception failure) {
        if (failure instanceof CaseManagementPrint.NoteAccessDeniedException deniedNote) {
            return new RestForbiddenException("Chart print access denied", deniedNote);
        }
        if (failure instanceof CdsLegacyProjectionException unsupported) {
            return new RestHttpException(ResponseEntity.status(HttpStatus.CONFLICT)
                    .contentType(MediaType.TEXT_PLAIN)
                    .header("Cache-Control", "no-store")
                    .body(unsupported.getMessage()), unsupported);
        }
        logger.error("Chart print failed ({})", failure.getClass().getSimpleName());
        return new RestInternalServerErrorException("Unable to generate the chart print", failure);
    }

    /**
     * Requires the same patient-specific module and record access as the web chart print paths.
     *
     * @throws RestBadRequestException when the patient identifier is not positive
     * @throws RestForbiddenException when a print module or patient record is inaccessible
     */
    private void requirePrintRead(Integer demographicNo) {
        if (demographicNo == null || demographicNo <= 0) {
            throw new RestBadRequestException("Invalid demographicNo");
        }
        LoggedInInfo login = getLoggedInInfo();
        for (String module : new String[]{"_eChart", "_demographic", "_casemgmt.notes"}) {
            if (login == null || !securityInfoManager.hasPrivilege(login, module, SecurityInfoManager.READ, demographicNo)) {
                throw new RestForbiddenException("missing required sec object (" + module + ")");
            }
        }
        if (!securityInfoManager.isAllowedAccessToPatientRecord(login, demographicNo)) {
            throw new RestForbiddenException("Patient record access denied");
        }
        CaseManagementManager manager = SpringUtils.getBean(CaseManagementManager.class);
        String provider = login.getLoggedInProviderNo();
        if (!manager.isClientInProgramDomain(provider, demographicNo.toString())) {
            throw new RestForbiddenException("Patient program domain access denied");
        }
    }

    /**
     * Fails closed with HTTP 403 unless the caller may read encounter templates. This is the right
     * the classic encounter's template picker ({@code EctInsertTemplate2Action}) enforces; template
     * administration is separately gated on {@code _newCasemgmt.templates} write (#2798).
     *
     * @throws RestForbiddenException when the privilege is missing
     */
    private void requireTemplateRead() {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_newCasemgmt.templates", SecurityInfoManager.READ, null)) {
            throw new RestForbiddenException("missing required sec object (_newCasemgmt.templates)");
        }
    }

    @PostMapping(value = "/searchTemplates",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public EncounterTemplateResponse getEncounterTemplates(
            @RequestBody(required = false) ObjectNode obj,
            @RequestParam(value = "startIndex", required = false) Integer startIndex,
            @RequestParam(value = "itemsToReturn", required = false) Integer itemsToReturn) {
        requireTemplateRead();

        String name = obj.get("name") != null ? obj.get("name").asText() : null;

        List<EncounterTemplate> et = encounterTemplateDao.findByName(name + "%", startIndex, itemsToReturn);

        List<EncounterTemplateTo1> transfers = new EncounterTemplateConverter().getAllAsTransferObjects(getLoggedInInfo(), et);

        EncounterTemplateResponse response = new EncounterTemplateResponse();
        response.setTemplates(transfers);

        return response;
    }

    @PostMapping(value = "/template",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public EncounterTemplateResponse getEncounterTemplate(@RequestBody(required = false) ObjectNode obj) {
        requireTemplateRead();

        String name = obj.get("name") != null ? obj.get("name").asText() : null;

        List<EncounterTemplate> et = new ArrayList<EncounterTemplate>();

        et.add(encounterTemplateDao.find(name));

        List<EncounterTemplateTo1> transfers = new EncounterTemplateConverter().getAllAsTransferObjects(getLoggedInInfo(), et);

        EncounterTemplateResponse response = new EncounterTemplateResponse();
        response.setTemplates(transfers);

        return response;
    }


    /** Only scoped OAuth requests carry the list supplied by the interceptor. */
    private static void requireRecordScopes(HttpServletRequest request, List<String> scopes) {
        if (request == null || !(request.getAttribute(
                io.github.carlos_emr.carlos.webserv.oauth.OAuthScopes.RECORD_READ_SCOPES) instanceof List<?> grants)) return;
        List<String> granted = grants.stream().map(String.class::cast).toList();
        for (String scope : scopes) {
            if (!io.github.carlos_emr.carlos.webserv.oauth.OAuthScopes.isSatisfiedBy(scope, granted)) {
                throw new RestForbiddenException("insufficient_scope");
            }
        }
    }
}
