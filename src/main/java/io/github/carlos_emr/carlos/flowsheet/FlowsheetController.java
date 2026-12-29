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
package io.github.carlos_emr.carlos.flowsheet;

import io.github.carlos_emr.carlos.utility.ContentDigests;
import io.github.carlos_emr.carlos.utility.LegacyXmlBeans;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.ArrayNode;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.apache.xmlbeans.XmlOptions;
import org.xml.sax.SAXException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetUserCreatedDao;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated;
import io.github.carlos_emr.carlos.commn.model.Icd9;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Header;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Header.Item;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Header.Item.Rules;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Header.Item.Rules.Recommendation;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Header.Item.Rules.Recommendation.Condition;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Header.Item.Ruleset;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Header.Item.Ruleset.Rule;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Indicator;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Measurement;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Measurement.ValidationRule;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlDocument;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlFormat;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlNamespace;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.FlowsheetRuleValidator;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.RecommendationCondition;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.TargetColour;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.TargetCondition;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

@PageController
public class FlowsheetController extends PageSupport {
    public static final Set<String> MUTATING_METHODS = Set.of(
            "addMeasurement", "addPrevention", "addNewFlowsheet", "deleteFlowsheet", "removeItem",
            "removeWarning", "removeTarget", "saveFlowsheetItemWarning", "saveFlowsheetItemTarget",
            "saveFlowsheetItem", "reload");

    private final SecurityInfoManager securityInfoManager;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    private final FlowSheetUserCreatedDao flowsheetUserCreatedDao;
    private final ProviderDao providerDao;
    private final Icd9Dao icd9Dao;
    private final DemographicDao demographicDao;
    private final MeasurementTypeDao measurementTypeDao;
    private final ValidationsDao validationsDao;

    private SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm");

    public FlowsheetController(SecurityInfoManager securityInfoManager, FlowSheetUserCreatedDao flowsheetUserCreatedDao,
            ProviderDao providerDao, Icd9Dao icd9Dao, DemographicDao demographicDao,
            MeasurementTypeDao measurementTypeDao, ValidationsDao validationsDao) {
        this.securityInfoManager = securityInfoManager;
        this.flowsheetUserCreatedDao = flowsheetUserCreatedDao;
        this.providerDao = providerDao;
        this.icd9Dao = icd9Dao;
        this.demographicDao = demographicDao;
        this.measurementTypeDao = measurementTypeDao;
        this.validationsDao = validationsDao;
    }

    @GetOrPostMapping("/admin/Flowsheet")
    @RequiresPrivilege({"_admin", "_admin.flowsheet"})
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        String method = request.getParameter("method");
        boolean write = method != null && MUTATING_METHODS.contains(method);
        String privilege = write ? "w" : "r";
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", privilege, null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.flowsheet", privilege, null)) {
            throw new SecurityException("missing required sec object (_admin or _admin.flowsheet)");
        }
        if (write && !"POST".equals(request.getMethod())) {
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            response.setHeader("Allow", "POST");
            return NONE;
        }

        if ("getTemplateDetails".equals(method)) {
            return getTemplateDetails(request, response);
        } else if ("addMeasurement".equals(method)) {
            return addMeasurement(request);
        } else if ("addPrevention".equals(method)) {
            return addPrevention(request);
        } else if ("getValidations".equals(method)) {
            return getValidations(response);
        } else if ("getMeasurementTypes".equals(method)) {
            return getMeasurementTypes(response);
        } else if ("getPreventionTypes".equals(method)) {
            return getPreventionTypes(response);
        } else if ("addNewFlowsheet".equals(method)) {
            return addNewFlowsheet(request, response);
        } else if ("deleteFlowsheet".equals(method)) {
            return deleteFlowsheet(request, response);
        } else if ("removeItem".equals(method)) {
            return removeItem(request, response);
        } else if ("getWarnings".equals(method)) {
            return getWarnings(request, response);
        } else if ("removeWarning".equals(method)) {
            return removeWarning(request, response);
        } else if ("removeTarget".equals(method)) {
            return removeTarget(request, response);
        } else if ("getIndicators".equals(method)) {
            return getIndicators(request, response);
        } else if ("getTargets".equals(method)) {
            return getTargets(request, response);
        } else if ("saveFlowsheetItemWarning".equals(method)) {
            return saveFlowsheetItemWarning(request, response);
        } else if ("saveFlowsheetItemTarget".equals(method)) {
            return saveFlowsheetItemTarget(request, response);
        } else if ("saveFlowsheetItem".equals(method)) {
            return saveFlowsheetItem(request, response);
        } else if ("getFlowsheetItem".equals(method)) {
            return getFlowsheetItem(request, response);
        } else if ("getFlowsheet".equals(method)) {
            return getFlowsheet(request, response);
        } else if ("getTemplateNames".equals(method)) {
            return getTemplateNames(response);
        } else if ("listSystem".equals(method)) {
            return listSystem(response);
        } else if ("list".equals(method)) {
            return list(request, response);
        } else if ("reload".equals(method)) {
            return reload();
        } 
        return list(request, response);
    }

    private void writeJsonResponse(HttpServletResponse response, Object json) throws IOException {
        JsonResponseWriter.write(response, json);
    }

    private FlowSheetUserCreated create(FlowSheetUserCreated fsuc) {

        FlowsheetDocument fd = LegacyXmlBeans.newInstance(FlowsheetDocument.class, FlowsheetDocument.type);
        Flowsheet fs = fd.addNewFlowsheet();
        fs.setName(fsuc.getName());
        fs.setDsRules("");
        fs.setDxcodeTriggers(fsuc.getDxcodeTriggers());
        fs.setDisplayName(fsuc.getDisplayName());
        fs.setWarningColour("#E00000");
        fs.setRecommendationColour("yellow");
        fs.setTopHTML("");

        Indicator i1 = fs.addNewIndicator();
        i1.setKey("HIGH_1");
        i1.setColour("#E00000");

        Indicator i2 = fs.addNewIndicator();
        i2.setKey("HIGH");
        i2.setColour("orange");

        Indicator i3 = fs.addNewIndicator();
        i3.setKey("LOW");
        i3.setColour("#9999FF");

        Header h1 = fs.addNewHeader();
        h1.setDisplayName("General");

        XmlOptions options = new XmlOptions();
        options.setSavePrettyPrint();
        options.setCharacterEncoding("UTF-8");
        options.setUseDefaultNamespace();

        Map<String, String> dnsMap = new java.util.HashMap<String, String>();
        dnsMap.put("", "flowsheets.oscarehr.org");
        options.setSaveImplicitNamespaces(dnsMap);

        String data = null;
        try {
            StringWriter writer = new StringWriter();
            fd.save(writer, options);
            data = writer.toString();
        } catch (IOException e) {
            MiscUtils.getLogger().error("Error", e);
        }

        if (data != null) {
            fsuc.setXmlContent("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" + data.replaceAll("<flowsheet ", "<flowsheet xmlns=\"flowsheets.oscarehr.org\" "));
            flowsheetUserCreatedDao.merge(fsuc);
        }

        return fsuc;
    }

    /**
     * Finds the full definition of a template: the file of a built-in flowsheet, or the loaded
     * definition of an uploaded one or one of the clinic's own.
     *
     * @return the definition, or {@code null} when there is nothing to copy
     */
    private static XmlElement templateDefinition(String template) {
        MeasurementTemplateFlowSheetConfig config = MeasurementTemplateFlowSheetConfig.getInstance();
        File file = config.getFileMap().get(template);
        if (file == null) {
            MeasurementFlowSheet loaded = config.getFlowSheet(template);
            XmlElement definition = loaded == null ? null : config.getExportFlowsheet(loaded);
            return definition == null || definition.getDescendants("item").isEmpty() ? null : definition;
        }
        try (InputStream in = new FileInputStream(file)) {
            XmlElement definition = XmlUtils.createSecureXmlTreeParser().parse(in).getRootElement();
            return "flowsheet".equals(definition.getName()) ? definition : null;
        } catch (SAXException | IOException e) {
            MiscUtils.getLogger().error("Unable to read a flowsheet template file", e);
            return null;
        }
    }

    /**
     * Copies a template under the new flowsheet's own name, title, colours and triggers. Items and
     * rules are taken over as they are, so nothing a template can say is lost on the way.
     *
     * @return the XML to store
     */
    private static String copyOf(XmlElement template, FlowSheetUserCreated fsuc) {
        XmlElement copy = new XmlElement("flowsheet");
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("name", fsuc.getName());
        attributes.put("display_name", fsuc.getDisplayName());
        attributes.put("dxcode_triggers", fsuc.getDxcodeTriggers());
        attributes.put("warning_colour", fsuc.getWarningColour());
        attributes.put("recommendation_colour", fsuc.getRecommendationColour());
        // Whom the template is offered to (is_universal, program_triggers) is not taken over.
        for (String kept : List.of("ds_rules", "top_HTML", "is_medical")) {
            attributes.put(kept, template.getAttributeValue(kept));
        }
        attributes.forEach((name, value) -> {
            if (value != null) {
                copy.setAttribute(name, value);
            }
        });

        template.getChildren("indicator").forEach(indicator -> copy.addContent(indicator.detach()));
        // The item editor reads the first header only, so every item goes there.
        XmlElement header = new XmlElement("header").setAttribute("display_name", "General");
        template.getDescendants("item").forEach(item -> header.addContent(item.detach()));
        copy.addContent(header);
        template.getChildren("measurement").forEach(measurement -> copy.addContent(measurement.detach()));

        XmlNamespace namespace = XmlNamespace.of("flowsheets.oscarehr.org");
        copy.setNamespace(namespace);
        copy.getDescendants(null).forEach(element -> element.setNamespace(namespace));
        return new XmlDocument(copy).toXml(XmlFormat.raw());
    }

    static void applyBounds(ValidationRule rule, Validations validation) {
        rule.setMaxValue(validation.getMaxValue() == null ? "" : validation.getMaxValue().toString());
        rule.setMinValue(validation.getMinValue() == null ? "" : validation.getMinValue().toString());
    }

    /** Writes every part of a validation, so that the rule never carries one's name and another's limits. */
    private static void describeValidation(ValidationRule rule, Validations validation) {
        rule.setName(validation.getName());
        applyBounds(rule, validation);
        rule.setIsDate(validation.isDate() != null && validation.isDate() ? "1" : "");
        rule.setIsNumeric(validation.isNumeric() != null && validation.isNumeric() ? "1" : "");
        rule.setRegularExp(StringUtils.trimToEmpty(validation.getRegularExp()));
        rule.setMaxLength(validation.getMaxLength() != null ? validation.getMaxLength().toString() : "");
        rule.setMinLength(validation.getMinLength() != null ? validation.getMinLength().toString() : "");
    }

    private void addMeasurement(FlowSheetUserCreated fsuc, MeasurementType measurementType) {
        FlowsheetDocument fd = null;
        Flowsheet flowsheet = null;
        try {
            fd = LegacyXmlBeans.parse(FlowsheetDocument.class, FlowsheetDocument.type, new StringReader(fsuc.getXmlContent()));
            flowsheet = fd.getFlowsheet();
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
        }

        if (flowsheet != null) {

            //check that we havn't already added this type
            for (int x = 0; x < flowsheet.getHeaderArray(0).getItemArray().length; x++) {
                Item i = flowsheet.getHeaderArray(0).getItemArray(x);
                if (i.getMeasurementType() != null && i.getMeasurementType().equals(measurementType.getType())) {
                    return;
                }
            }

            Item item = flowsheet.getHeaderArray(0).addNewItem();
            item.setMeasurementType(measurementType.getType());
            item.setDisplayName(measurementType.getTypeDescription());
            item.setGuideline("todo");
            item.setGraphable("yes");
            item.setValueName(measurementType.getTypeDescription());

            //should check measurement not already added
            Measurement m = flowsheet.addNewMeasurement();
            m.setType(measurementType.getType());
            m.setTypeDesc(measurementType.getTypeDescription());
            m.setTypeDisplayName(measurementType.getTypeDisplayName());
            m.setMeasuringInstrc(measurementType.getMeasuringInstruction());
            if (!StringUtils.isEmpty(measurementType.getValidation())) {
                Validations v = validationsDao.find(Integer.parseInt(measurementType.getValidation()));
                if (v != null) {
                    describeValidation(m.addNewValidationRule(), v);
                }
            }


            XmlOptions options = new XmlOptions();
            options.setSavePrettyPrint();
            options.setCharacterEncoding("UTF-8");
            options.setUseDefaultNamespace();

            Map<String, String> dnsMap = new java.util.HashMap<String, String>();
            dnsMap.put("", "flowsheets.oscarehr.org");
            options.setSaveImplicitNamespaces(dnsMap);

            String data = null;
            try {
                StringWriter writer = new StringWriter();
                fd.save(writer, options);
                data = writer.toString();
            } catch (IOException e) {
                MiscUtils.getLogger().error("Error", e);
            }

            if (data != null) {
                fsuc.setXmlContent("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" + data.replaceAll("<flowsheet ", "<flowsheet xmlns=\"flowsheets.oscarehr.org\" "));
                flowsheetUserCreatedDao.merge(fsuc);
            }
        }

    }

    private void addPrevention(FlowSheetUserCreated fsuc, String preventionType) {
        FlowsheetDocument fd = null;
        Flowsheet flowsheet = null;
        try {
            fd = LegacyXmlBeans.parse(FlowsheetDocument.class, FlowsheetDocument.type, new StringReader(fsuc.getXmlContent()));
            flowsheet = fd.getFlowsheet();
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
        }

        if (flowsheet != null) {

            //check that we havn't already added this type
            for (int x = 0; x < flowsheet.getHeaderArray(0).getItemArray().length; x++) {
                Item i = flowsheet.getHeaderArray(0).getItemArray(x);
                if (i.getPreventionType() != null && i.getPreventionType().equals(preventionType)) {
                    return;
                }
            }

            Item item = flowsheet.getHeaderArray(0).addNewItem();
            item.setPreventionType(preventionType);
            item.setDisplayName(preventionType);
            item.setGuideline("");
            item.setGraphable("no");
            item.setValueName("");

            XmlOptions options = new XmlOptions();
            options.setSavePrettyPrint();
            options.setCharacterEncoding("UTF-8");
            options.setUseDefaultNamespace();

            Map<String, String> dnsMap = new java.util.HashMap<String, String>();
            dnsMap.put("", "flowsheets.oscarehr.org");
            options.setSaveImplicitNamespaces(dnsMap);

            String data = null;
            try {
                StringWriter writer = new StringWriter();
                fd.save(writer, options);
                data = writer.toString();
            } catch (IOException e) {
                MiscUtils.getLogger().error("Error", e);
            }

            if (data != null) {
                fsuc.setXmlContent("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" + data.replaceAll("<flowsheet ", "<flowsheet xmlns=\"flowsheets.oscarehr.org\" "));
                flowsheetUserCreatedDao.merge(fsuc);
            }
        }

    }

    public String getTemplateDetails(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String template = request.getParameter("template");

        Hashtable<String, String> systemFlowsheets = MeasurementTemplateFlowSheetConfig.getInstance().getFlowsheetDisplayNames();
        ObjectNode resp = objectMapper.createObjectNode();

        for (String name : systemFlowsheets.keySet()) {
            if (name.equals(template)) {
                MeasurementFlowSheet flowSheet = MeasurementTemplateFlowSheetConfig.getInstance().getFlowSheet(name);
                resp.put("recommendationColour", flowSheet.getRecommendationColour());
                resp.put("warningColour", flowSheet.getWarningColour());
                resp.put("dxTriggers", flowSheet.getDxTriggersString());
            }
        }

        writeJsonResponse(response, resp);
        return NONE;
    }

    public String addMeasurement(HttpServletRequest request) {
        String flowsheetId = request.getParameter("flowsheetId");
        String measurementTypeId = request.getParameter("measurementTypeId");

        FlowSheetUserCreated fsuc = flowsheetUserCreatedDao.find(Integer.parseInt(flowsheetId));
        MeasurementType measurementType = measurementTypeDao.find(Integer.parseInt(measurementTypeId));

        String xmlData = fsuc.getXmlContent();

        if (xmlData == null) {
            fsuc = create(fsuc);
        }

        addMeasurement(fsuc, measurementType);


        return null;
    }

    public String addPrevention(HttpServletRequest request) {
        String flowsheetId = request.getParameter("flowsheetId");
        String preventionType = request.getParameter("preventionType");

        FlowSheetUserCreated fsuc = flowsheetUserCreatedDao.find(Integer.parseInt(flowsheetId));

        String xmlData = fsuc.getXmlContent();

        if (xmlData == null) {
            fsuc = create(fsuc);
        }

        addPrevention(fsuc, preventionType);


        return null;
    }

    public String getValidations(HttpServletResponse response) throws IOException {
        List<Validations> validationList = validationsDao.findAll();

        ObjectNode resp = objectMapper.createObjectNode();
        ArrayNode respArr = objectMapper.createArrayNode();

        for (Validations v : validationList) {
            ObjectNode i = objectMapper.createObjectNode();
            i.put("id", v.getId());
            i.put("maxLength", v.getMaxLength());
            i.put("maxValue", v.getMaxValue());
            i.put("minLength", v.getMinLength());
            i.put("minValue", v.getMinValue());
            i.put("name", v.getName());
            i.put("regularExp", v.getRegularExp());
            respArr.add(i);
        }
        resp.put("results", respArr);

        writeJsonResponse(response, resp);

        return NONE;

    }

    public String getMeasurementTypes(HttpServletResponse response) throws IOException {

        List<MeasurementType> typeList = measurementTypeDao.findAll();

        ObjectNode resp = objectMapper.createObjectNode();
        ArrayNode respArr = objectMapper.createArrayNode();

        for (MeasurementType mt : typeList) {
            ObjectNode i = objectMapper.createObjectNode();
            i.put("id", mt.getId());
            i.put("type", mt.getType());
            i.put("description", mt.getType());
            i.put("displayName", mt.getTypeDisplayName());
            i.put("instruction", mt.getMeasuringInstruction());

            if (!StringUtils.isEmpty(mt.getValidation())) {
                Validations v = validationsDao.find(Integer.parseInt(mt.getValidation()));
                i.put("validation", v.getName());
            }
            respArr.add(i);
        }
        resp.put("results", respArr);

        writeJsonResponse(response, resp);

        return NONE;
    }

    public String getPreventionTypes(HttpServletResponse response) throws IOException {

        PreventionDisplayConfig pdc = PreventionDisplayConfig.getInstance();
        ArrayList<HashMap<String, String>> prevList = pdc.getPreventions();

        ObjectNode resp = objectMapper.createObjectNode();
        ArrayNode respArr = objectMapper.createArrayNode();

        for (HashMap<String, String> item : prevList) {
            ObjectNode i = objectMapper.createObjectNode();
            i.put("id", item.get("name"));
            i.put("displayName", item.get("name"));
            respArr.add(i);
        }
        resp.put("results", respArr);

        writeJsonResponse(response, resp);

        return NONE;
    }

    public String addNewFlowsheet(HttpServletRequest request, HttpServletResponse response) throws IOException {

        String name = request.getParameter("name");
        String template = request.getParameter("template");
        String scope = request.getParameter("scope");
        String providerNo = request.getParameter("providerNo");
        String demographicNo = request.getParameter("demographicNo");
        String triggers = request.getParameter("triggers");
        String recommendationColour = request.getParameter("recommendationColour");
        String warningColour = request.getParameter("warningColour");

        FlowSheetUserCreated fsuc = new FlowSheetUserCreated();
        fsuc.setName(UUID.randomUUID().toString().substring(0, 4));
        fsuc.setDisplayName(name);
        fsuc.setTemplate(template);
        // Either spelling of the provider scope is stored as SCOPE_PROVIDER.
        fsuc.setScope(FlowSheetUserCreated.isProviderScope(scope) ? FlowSheetUserCreated.SCOPE_PROVIDER : scope);
        if ("patient".equals(scope)) {
            fsuc.setScopeDemographicNo(Integer.parseInt(demographicNo));
        }
        if (FlowSheetUserCreated.isProviderScope(scope)) {
            fsuc.setScopeProviderNo(providerNo);
        }
        fsuc.setDxcodeTriggers(triggers);
        fsuc.setRecommendationColour(recommendationColour);
        fsuc.setWarningColour(warningColour);
        fsuc.setArchived(false);
        fsuc.setTopHTML("");
        fsuc.setCreatedDate(new Date());
        fsuc.setCreatedBy(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo());

        if (StringUtils.isNotBlank(template)) {
            XmlElement definition = templateDefinition(template);
            if (definition == null) {
                return ruleSaveFailure(response,
                        HttpServletResponse.SC_BAD_REQUEST, "Unable to copy the flowsheet template");
            }
            fsuc.setXmlContent(copyOf(definition, fsuc));
        }

        flowsheetUserCreatedDao.persist(fsuc);

        ObjectNode obj = objectMapper.createObjectNode();
        obj.put("success", true);
        obj.put("id", fsuc.getId());
        refreshAfterWrite(obj, null);
        writeJsonResponse(response, obj);

        return NONE;
    }

    public String deleteFlowsheet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String id = request.getParameter("id");

        int deletedId = Integer.parseInt(id);
        flowsheetUserCreatedDao.remove(deletedId);

        ObjectNode obj = objectMapper.createObjectNode();
        obj.put("success", true);
        obj.put("id", id);

        refreshAfterWrite(obj, deletedId);
        writeJsonResponse(response, obj);

        return NONE;
    }

    /** The DAO has committed. Keep the successful result and let the registry retry the refresh. */
    private static void refreshAfterWrite(ObjectNode result, Integer deletedId) {
        try {
            var config = MeasurementTemplateFlowSheetConfig.getInstance();
            if (deletedId != null) {
                config.evictDeletedCustomFlowsheet(deletedId);
            }
            config.reloadFlowsheets();
        } catch (RuntimeException failure) {
            MiscUtils.getLogger().warn("Custom flowsheet saved, registry refresh pending ({})",
                    failure.getClass().getSimpleName());
            result.put("refreshPending", true);
        }
    }

    public String removeItem(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String flowsheetId = request.getParameter("flowsheetId");
        String type = request.getParameter("id");

        FlowSheetUserCreated fsuc = flowsheetUserCreatedDao.find(Integer.parseInt(flowsheetId));

        FlowsheetDocument fd = null;
        Flowsheet flowsheet = null;


        if (fsuc != null) {
            try {
                fd = LegacyXmlBeans.parse(FlowsheetDocument.class, FlowsheetDocument.type, new StringReader(fsuc.getXmlContent()));
                flowsheet = fd.getFlowsheet();
            } catch (Exception e) {
                MiscUtils.getLogger().error("Error", e);
            }

            //	Item[] items = new Item[flowsheet.getHeaderArray(0).getItemArray().length - 1];
            List<Item> items = new ArrayList<Item>();

            int y = 0;
            for (int x = 0; x < flowsheet.getHeaderArray(0).getItemArray().length; x++) {
                Item i = flowsheet.getHeaderArray(0).getItemArray(x);
                if (i.getMeasurementType() != null && i.getMeasurementType().equals(type)) {
                    continue;
                }
                if (i.getPreventionType() != null && i.getPreventionType().equals(type)) {
                    continue;
                }
                items.add(i);
            }

            flowsheet.getHeaderArray(0).setItemArray(items.toArray(new Item[flowsheet.getHeaderArray(0).getItemArray().length - 1]));

            XmlOptions options = new XmlOptions();
            options.setSavePrettyPrint();
            options.setCharacterEncoding("UTF-8");
            options.setUseDefaultNamespace();

            Map<String, String> dnsMap = new java.util.HashMap<String, String>();
            dnsMap.put("", "flowsheets.oscarehr.org");
            options.setSaveImplicitNamespaces(dnsMap);

            String data = null;
            try {
                StringWriter writer = new StringWriter();
                fd.save(writer, options);
                data = writer.toString();
            } catch (IOException e) {
                MiscUtils.getLogger().error("Error", e);
            }

            if (data != null) {
                fsuc.setXmlContent("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" + data.replaceAll("<flowsheet ", "<flowsheet xmlns=\"flowsheets.oscarehr.org\" "));
                flowsheetUserCreatedDao.merge(fsuc);
            }
        }

        ObjectNode obj = objectMapper.createObjectNode();
        obj.put("success", true);
        writeJsonResponse(response, obj);
        return NONE;
    }

    public String getWarnings(HttpServletRequest request, HttpServletResponse response) throws IOException {

        String flowsheetId = request.getParameter("flowsheetId");
        String measurementType = request.getParameter("measurementType");

        FlowSheetUserCreated fsuc = flowsheetUserCreatedDao.find(Integer.parseInt(flowsheetId));

        FlowsheetDocument fd = null;
        Flowsheet flowsheet = null;

        ObjectNode obj = objectMapper.createObjectNode();


        if (fsuc != null) {
            try {
                fd = LegacyXmlBeans.parse(FlowsheetDocument.class, FlowsheetDocument.type, new StringReader(fsuc.getXmlContent()));
                flowsheet = fd.getFlowsheet();
            } catch (Exception e) {
                MiscUtils.getLogger().error("Error", e);
            }

            Item item = findItem(flowsheet, measurementType);

            Rules rules = item.getRules();

            if (rules != null) {
                ArrayNode objRules = objectMapper.createArrayNode();

                for (int x = 0; x < rules.getRecommendationArray().length; x++) {
                    Recommendation recommendation = rules.getRecommendationArray(x);
                    Condition condition = recommendation.getCondition();

                    ObjectNode r = objectMapper.createObjectNode();

                    r.put("strength", recommendation.getStrength());
                    r.put("type", condition.getType());
                    r.put("param", condition.getParam());
                    r.put("value", condition.getValue());

                    String sha256hex = ContentDigests.sha256Hex(recommendation.getStrength() + ":" + condition.getType() + ":" + condition.getParam() + ":" + condition.getValue());

                    r.put("hash", sha256hex);

                    objRules.add(r);
                }

                obj.put("rules", objRules);
            }
        }

        writeJsonResponse(response, obj);
        return NONE;

    }

    public String removeWarning(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String flowsheetId = request.getParameter("flowsheetId");
        String measurementType = request.getParameter("type");
        String hash = request.getParameter("hash");

        FlowSheetUserCreated fsuc = flowsheetUserCreatedDao.find(Integer.parseInt(flowsheetId));

        FlowsheetDocument fd = null;
        Flowsheet flowsheet = null;


        if (fsuc != null) {
            try {
                fd = LegacyXmlBeans.parse(FlowsheetDocument.class, FlowsheetDocument.type, new StringReader(fsuc.getXmlContent()));
                flowsheet = fd.getFlowsheet();
            } catch (Exception e) {
                MiscUtils.getLogger().error("Error", e);
            }

            Item item = findItem(flowsheet, measurementType);

            if (item != null) {
                Rules rules = item.getRules();
                if (rules != null) {
                    List<Recommendation> newRecs = new ArrayList<Recommendation>();
                    for (int x = 0; x < rules.getRecommendationArray().length; x++) {
                        Recommendation r = rules.getRecommendationArray(x);
                        Condition condition = r.getCondition();
                        String sha256hex = ContentDigests.sha256Hex(r.getStrength() + ":" + condition.getType() + ":" + condition.getParam() + ":" + condition.getValue());

                        if (!hash.equals(sha256hex)) {
                            newRecs.add(r);
                        }
                    }
                    rules.setRecommendationArray(newRecs.toArray(new Recommendation[newRecs.size()]));
                }
            }

            XmlOptions options = new XmlOptions();
            options.setSavePrettyPrint();
            options.setCharacterEncoding("UTF-8");
            options.setUseDefaultNamespace();

            Map<String, String> dnsMap = new java.util.HashMap<String, String>();
            dnsMap.put("", "flowsheets.oscarehr.org");
            options.setSaveImplicitNamespaces(dnsMap);

            String data = null;
            try {
                StringWriter writer = new StringWriter();
                fd.save(writer, options);
                data = writer.toString();
            } catch (IOException e) {
                MiscUtils.getLogger().error("Error", e);
            }

            if (data != null) {
                fsuc.setXmlContent("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" + data.replaceAll("<flowsheet ", "<flowsheet xmlns=\"flowsheets.oscarehr.org\" "));
                flowsheetUserCreatedDao.merge(fsuc);
            }
        }

        ObjectNode obj = objectMapper.createObjectNode();
        obj.put("success", true);
        writeJsonResponse(response, obj);
        return NONE;
    }

    public String removeTarget(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String flowsheetId = request.getParameter("flowsheetId");
        String measurementType = request.getParameter("type");
        String hash = request.getParameter("hash");

        FlowSheetUserCreated fsuc = flowsheetUserCreatedDao.find(Integer.parseInt(flowsheetId));

        FlowsheetDocument fd = null;
        Flowsheet flowsheet = null;


        if (fsuc != null) {
            try {
                fd = LegacyXmlBeans.parse(FlowsheetDocument.class, FlowsheetDocument.type, new StringReader(fsuc.getXmlContent()));
                flowsheet = fd.getFlowsheet();
            } catch (Exception e) {
                MiscUtils.getLogger().error("Error", e);
            }

            Item item = findItem(flowsheet, measurementType);

            if (item != null) {
                Ruleset ruleSet = item.getRuleset();
                if (ruleSet != null) {
                    //List<Rule> newRules = new ArrayList<Rule>();
                    for (int x = 0; x < ruleSet.getRuleArray().length; x++) {
                        Rule r = ruleSet.getRuleArray(x);

                        for (int y = 0; y < r.getConditionArray().length; y++) {

                            String sha256hex = ContentDigests.sha256Hex(r.getIndicationColor() + ":" + r.getConditionArray()[y].getType() + ":" + r.getConditionArray()[y].getParam() + ":" + r.getConditionArray()[y].getValue());

                            if (hash.equals(sha256hex)) {
                                r.removeCondition(y);
                                //	newRules.add(r);
                            }
                        }
                        if (r.getConditionArray().length == 0) {
                            ruleSet.removeRule(x);
                        }
                    }
                    //	ruleSet.setRuleArray(newRules.toArray(new Rule[newRules.size()]));
                }
            }

            XmlOptions options = new XmlOptions();
            options.setSavePrettyPrint();
            options.setCharacterEncoding("UTF-8");
            options.setUseDefaultNamespace();

            Map<String, String> dnsMap = new java.util.HashMap<String, String>();
            dnsMap.put("", "flowsheets.oscarehr.org");
            options.setSaveImplicitNamespaces(dnsMap);

            String data = null;
            try {
                StringWriter writer = new StringWriter();
                fd.save(writer, options);
                data = writer.toString();
            } catch (IOException e) {
                MiscUtils.getLogger().error("Error", e);
            }

            if (data != null) {
                fsuc.setXmlContent("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" + data.replaceAll("<flowsheet ", "<flowsheet xmlns=\"flowsheets.oscarehr.org\" "));
                flowsheetUserCreatedDao.merge(fsuc);
            }
        }

        ObjectNode obj = objectMapper.createObjectNode();
        obj.put("success", true);
        writeJsonResponse(response, obj);
        return NONE;
    }

    public String getIndicators(HttpServletRequest request, HttpServletResponse response) throws IOException {

        String flowsheetId = request.getParameter("flowsheetId");

        FlowSheetUserCreated fsuc = flowsheetUserCreatedDao.find(Integer.parseInt(flowsheetId));

        FlowsheetDocument fd = null;
        Flowsheet flowsheet = null;

        ObjectNode obj = objectMapper.createObjectNode();


        ArrayNode jIndicators = objectMapper.createArrayNode();


        if (fsuc != null) {
            try {
                fd = LegacyXmlBeans.parse(FlowsheetDocument.class, FlowsheetDocument.type, new StringReader(fsuc.getXmlContent()));
                flowsheet = fd.getFlowsheet();
            } catch (Exception e) {
                MiscUtils.getLogger().error("Error", e);
            }

            Indicator[] indicators = flowsheet.getIndicatorArray();

            for (int x = 0; x < indicators.length; x++) {
                ObjectNode r = objectMapper.createObjectNode();
                r.put("key", indicators[x].getKey());
                r.put("colour", indicators[x].getColour());
                jIndicators.add(r);
            }
        }

        obj.put("indicators", jIndicators);

        writeJsonResponse(response, obj);
        return NONE;

    }

    public String getTargets(HttpServletRequest request, HttpServletResponse response) throws IOException {

        String flowsheetId = request.getParameter("flowsheetId");
        String measurementType = request.getParameter("measurementType");

        FlowSheetUserCreated fsuc = flowsheetUserCreatedDao.find(Integer.parseInt(flowsheetId));

        FlowsheetDocument fd = null;
        Flowsheet flowsheet = null;

        ObjectNode obj = objectMapper.createObjectNode();


        if (fsuc != null) {
            try {
                fd = LegacyXmlBeans.parse(FlowsheetDocument.class, FlowsheetDocument.type, new StringReader(fsuc.getXmlContent()));
                flowsheet = fd.getFlowsheet();
            } catch (Exception e) {
                MiscUtils.getLogger().error("Error", e);
            }

            Item item = findItem(flowsheet, measurementType);

            Ruleset rules = item.getRuleset();

            if (rules != null) {
                ArrayNode objRules = objectMapper.createArrayNode();

                for (int x = 0; x < rules.getRuleArray().length; x++) {
                    Rule rule = rules.getRuleArray(x);


                    for (int y = 0; y < rule.getConditionArray().length; y++) {
                        FlowsheetDocument.Flowsheet.Header.Item.Ruleset.Rule.Condition c = rule.getConditionArray(y);
                        ObjectNode r = objectMapper.createObjectNode();

                        r.put("indicator", rule.getIndicationColor());
                        r.put("type", c.getType());
                        r.put("param", c.getParam());
                        r.put("value", c.getValue());

                        String sha256hex = ContentDigests.sha256Hex(rule.getIndicationColor() + ":" + c.getType() + ":" + c.getParam() + ":" + c.getValue());

                        r.put("hash", sha256hex);


                        objRules.add(r);
                    }

                }

                obj.put("rules", objRules);
            }
        }

        writeJsonResponse(response, obj);
        return NONE;

    }

    public String saveFlowsheetItemWarning(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        String measurement = request.getParameter("measurementType");
        var warning = new io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.Recommendation();
        warning.setStrength(request.getParameter("strength"));
        warning.setText(request.getParameter("message"));
        RecommendationCondition condition = new RecommendationCondition();
        condition.setType(request.getParameter("condition"));
        condition.setParam(request.getParameter("param"));
        condition.setValue(request.getParameter("value"));
        warning.setRecommendationCondition(List.of(condition));

        XmlElement recommendation;
        try {
            FlowsheetRuleValidator.validate(warning, measurement);
            recommendation = warning.getFlowsheetXML();
        } catch (IllegalArgumentException e) {
            return ruleSaveFailure(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid rule definition");
        }
        return saveRule(request, response, measurement, item -> {
            XmlElement rules = getOrAddChild(item, "rules");
            recommendation.setNamespace(rules.getNamespace());
            recommendation.getChildren().forEach(child -> child.setNamespace(rules.getNamespace()));
            rules.addContent(recommendation);
        });
    }

    public String saveFlowsheetItemTarget(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String measurement = request.getParameter("measurementType");
        String value = request.getParameter("value");
        String indicator = request.getParameter("indicator");
        String type = request.getParameter("type");
        TargetCondition condition = new TargetCondition();
        condition.setType(type);
        condition.setParam(request.getParameter("param"));
        condition.setValue(StringUtils.isBlank(value) && ("isMale".equals(type) || "isFemale".equals(type)) ? null : value);
        TargetColour target = new TargetColour();
        target.setIndicationColor(indicator);
        target.setTargetConditions(List.of(condition));

        XmlElement targetCondition;
        try {
            FlowsheetRuleValidator.validate(target);
            targetCondition = condition.getFlowsheetXML();
        } catch (IllegalArgumentException e) {
            return ruleSaveFailure(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid rule definition");
        }
        return saveRule(request, response, measurement, item -> {
            XmlElement rules = getOrAddChild(item, "ruleset");
            XmlElement rule = rules.getChildren("rule", rules.getNamespace()).stream()
                    .filter(candidate -> indicator.equals(candidate.getAttributeValue("indicationColor")))
                    .findFirst().orElseGet(() -> {
                        XmlElement newRule = new XmlElement("rule", rules.getNamespace()).setAttribute("indicationColor", indicator);
                        rules.addContent(newRule);
                        return newRule;
                    });
            rule.addContent(targetCondition.setNamespace(rule.getNamespace()));
            FlowsheetRuleValidator.validate(new TargetColour(rule));
        });
    }

    private String saveRule(HttpServletRequest request, HttpServletResponse response,
            String measurement, Consumer<XmlElement> update) throws IOException {
        int id;
        try {
            id = Integer.parseInt(request.getParameter("flowsheetId"));
        } catch (NumberFormatException e) {
            return ruleSaveFailure(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid flowsheet id");
        }
        FlowSheetUserCreated flowsheet = flowsheetUserCreatedDao.find(id);
        if (flowsheet == null) {
            return ruleSaveFailure(response, HttpServletResponse.SC_NOT_FOUND, "Flowsheet not found");
        }
        if (flowsheet.getXmlContent() == null) {
            return ruleSaveFailure(response, HttpServletResponse.SC_BAD_REQUEST, "Unable to read flowsheet definition");
        }

        XmlDocument document;
        try {
            document = XmlUtils.createSecureXmlTreeParser().parse(new StringReader(flowsheet.getXmlContent()));
        } catch (SAXException | IOException e) {
            return ruleSaveFailure(response, HttpServletResponse.SC_BAD_REQUEST, "Unable to read flowsheet definition");
        }
        XmlElement root = document.getRootElement();
        if (!"flowsheet".equals(root.getName())) {
            return ruleSaveFailure(response, HttpServletResponse.SC_BAD_REQUEST, "Unable to read flowsheet definition");
        }
        for (XmlElement item : root.getDescendants("item", root.getNamespace())) {
            if (measurement != null && measurement.equals(item.getAttributeValue("measurement_type"))) {
                try {
                    update.accept(item);
                } catch (IllegalArgumentException e) {
                    return ruleSaveFailure(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid rule definition");
                }
                flowsheet.setXmlContent(document.toXml(XmlFormat.raw()));
                flowsheetUserCreatedDao.merge(flowsheet);
                ObjectNode json = objectMapper.createObjectNode().put("success", true);
                writeJsonResponse(response, json);
                return NONE;
            }
        }
        return ruleSaveFailure(response, HttpServletResponse.SC_NOT_FOUND, "Flowsheet item not found");
    }

    private static XmlElement getOrAddChild(XmlElement parent, String name) {
        XmlElement child = parent.getChild(name, parent.getNamespace());
        if (child == null) {
            child = new XmlElement(name, parent.getNamespace());
            parent.addContent(child);
        }
        return child;
    }

    private String ruleSaveFailure(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        ObjectNode json = objectMapper.createObjectNode();
        json.put("success", false);
        json.put("error", message);
        writeJsonResponse(response, json);
        return NONE;
    }

    public Rule findRuleInRuleset(Ruleset ruleSet, String indicator) {
        for (int x = 0; x < ruleSet.getRuleArray().length; x++) {
            Rule r = ruleSet.getRuleArray(x);
            if (indicator.equals(r.getIndicationColor())) {
                return r;
            }
        }
        return null;
    }

    public String saveFlowsheetItem(HttpServletRequest request, HttpServletResponse response) throws IOException {

        String measurementType = StringUtils.defaultString(request.getParameter("measurementType"));

        FlowSheetUserCreated fsuc = flowsheetUserCreatedDao.find(NumberUtils.toInt(request.getParameter("flowsheetId")));
        if (fsuc == null) {
            return ruleSaveFailure(response, HttpServletResponse.SC_NOT_FOUND, "Flowsheet not found");
        }

        FlowsheetDocument fd;
        Item i;
        try {
            fd = LegacyXmlBeans.parse(FlowsheetDocument.class, FlowsheetDocument.type,
                    new StringReader(StringUtils.defaultString(fsuc.getXmlContent())));
            i = findItem(fd.getFlowsheet(), measurementType);
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
            return ruleSaveFailure(response, HttpServletResponse.SC_BAD_REQUEST, "Unable to read flowsheet definition");
        }
        if (i == null) {
            return ruleSaveFailure(response, HttpServletResponse.SC_NOT_FOUND, "Flowsheet item not found");
        }

        i.setDisplayName(request.getParameter("displayName"));
        i.setGuideline(request.getParameter("guideline"));
        i.setGraphable(request.getParameter("graphable"));

        // The definition describes most items' measurements, but need not describe every one.
        Measurement m = findMeasurement(fd.getFlowsheet(), measurementType);
        if (m != null) {
            m.setMeasuringInstrc(request.getParameter("measuringInstruction"));

            // Nothing chosen keeps the item's validation: the list has no entry for a rule it does not know.
            Validations v = validationsDao.find(NumberUtils.toInt(StringUtils.trim(request.getParameter("validations"))));
            if (v != null) {
                ValidationRule rule = m.getValidationRule();
                describeValidation(rule != null ? rule : m.addNewValidationRule(), v);
            }
        }

        XmlOptions options = new XmlOptions();
        options.setSavePrettyPrint();
        options.setCharacterEncoding("UTF-8");
        options.setUseDefaultNamespace();

        Map<String, String> dnsMap = new java.util.HashMap<String, String>();
        dnsMap.put("", "flowsheets.oscarehr.org");
        options.setSaveImplicitNamespaces(dnsMap);

        // Writes to memory: a failure here reaches the page as an error status, which it reports.
        StringWriter writer = new StringWriter();
        fd.save(writer, options);
        fsuc.setXmlContent("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" + writer.toString().replaceAll("<flowsheet ", "<flowsheet xmlns=\"flowsheets.oscarehr.org\" "));
        flowsheetUserCreatedDao.merge(fsuc);

        ObjectNode obj = objectMapper.createObjectNode();
        obj.put("success", true);
        writeJsonResponse(response, obj);
        return NONE;
    }

    public String getFlowsheetItem(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String flowsheetId = request.getParameter("flowsheetId");
        String measurementType = request.getParameter("measurementType");

        ObjectNode obj = objectMapper.createObjectNode();

        FlowSheetUserCreated fsuc = flowsheetUserCreatedDao.find(Integer.parseInt(flowsheetId));

        FlowsheetDocument fd = null;
        Flowsheet flowsheet = null;
        try {
            fd = LegacyXmlBeans.parse(FlowsheetDocument.class, FlowsheetDocument.type, new StringReader(fsuc.getXmlContent()));
            flowsheet = fd.getFlowsheet();
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
        }

        Item i = findItem(flowsheet, measurementType);

        obj.put("displayName", i.getDisplayName());
        obj.put("graphable", i.getGraphable());
        obj.put("guideline", i.getGuideline());

        Measurement m = findMeasurement(flowsheet, measurementType);

        obj.put("measuringInstruction", m == null ? null : m.getMeasuringInstrc());
        obj.put("type", measurementType);
        obj.put("typeDesc", m == null ? null : m.getTypeDesc());
        obj.put("typeDisplayName", m == null ? null : m.getTypeDisplayName());

        if (m != null && m.getValidationRule() != null) {
            obj.put("validation", m.getValidationRule().getName());


            List<Validations> vList = validationsDao.findByName(m.getValidationRule().getName());
            if (!vList.isEmpty()) {
                obj.put("validationId", vList.get(0).getId());
            }
        }

        writeJsonResponse(response, obj);
        return NONE;
    }

    public String getFlowsheet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String id = request.getParameter("id");

        FlowSheetUserCreated fsuc = flowsheetUserCreatedDao.find(Integer.parseInt(id));

        ObjectNode obj = objectMapper.createObjectNode();

        obj.put("name", fsuc.getName());
        obj.put("createdBy", providerName(fsuc.getCreatedBy()));
        obj.put("createdDate", formatter.format(fsuc.getCreatedDate()));
        obj.put("displayName", fsuc.getDisplayName());
        String triggers = "";
        for (String trigger : fsuc.getDxcodeTriggers().split(",")) {
            String x = "";
            String[] parts = trigger.split(":");
            if (parts.length == 2 && "icd9".equals(parts[0])) {
                Icd9 item = icd9Dao.findByCode(parts[1]);
                if (item != null) {
                    x = item.getDescription() + "(" + trigger + ")";
                } else {
                    x = trigger;
                }

            } else {
                x = trigger;
            }
            triggers += !triggers.isEmpty() ? "<br/>" + x : x;
        }

        obj.put("dxCodeTriggers", triggers);
        obj.put("id", fsuc.getId());
        obj.put("recommendationColour", fsuc.getRecommendationColour());
        obj.put("scope", fsuc.getScope());
        obj.put("topHTML", fsuc.getTopHTML());
        obj.put("scopeDemographicNo", fsuc.getScopeDemographicNo());
        obj.put("scopeProviderNo", fsuc.getScopeProviderNo());
        obj.put("warningColour", fsuc.getWarningColour());
        obj.put("template", fsuc.getTemplate());


        FlowsheetDocument fd = null;
        Flowsheet flowsheet = null;
        try {
            fd = LegacyXmlBeans.parse(FlowsheetDocument.class, FlowsheetDocument.type, new StringReader(fsuc.getXmlContent()));
            flowsheet = fd.getFlowsheet();
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
        }

        if (flowsheet != null) {
            ArrayNode iArr = objectMapper.createArrayNode();
            for (int x = 0; x < flowsheet.getHeaderArray(0).getItemArray().length; x++) {
                Item item = flowsheet.getHeaderArray(0).getItemArray(x);
                ObjectNode i = objectMapper.createObjectNode();
                i.put("measurementType", item.getMeasurementType());
                i.put("preventionType", item.getPreventionType());
                i.put("displayName", item.getDisplayName());
                i.put("guideline", item.getGuideline());
                i.put("graphable", item.isSetGraphable());

                Measurement m = findMeasurement(flowsheet, item.getMeasurementType());
                if (m != null) {
                    i.put("measuringInstruction", m.getMeasuringInstrc());
                    if (m.getValidationRule() != null) {
                        i.put("validation", m.getValidationRule().getName());
                    }
                }
                iArr.add(i);

            }
            obj.put("items", iArr);
        }

        writeJsonResponse(response, obj);
        return NONE;
    }

    private Measurement findMeasurement(Flowsheet flowsheet, String measurementType) {
        if (measurementType == null) {
            return null;
        }
        for (int x = 0; x < flowsheet.getMeasurementArray().length; x++) {
            Measurement m = flowsheet.getMeasurementArray(x);
            if (measurementType.equals(m.getType())) {
                return m;
            }
        }
        return null;
    }

    private Item findItem(Flowsheet flowsheet, String measurementType) {
        for (int x = 0; x < flowsheet.getHeaderArray(0).getItemArray().length; x++) {
            Item i = flowsheet.getHeaderArray(0).getItemArray(x);
            if (measurementType.equals(i.getMeasurementType())) {
                return i;
            }
        }
        return null;
    }

    public String getTemplateNames(HttpServletResponse response) throws IOException {
        Hashtable<String, String> systemFlowsheets = MeasurementTemplateFlowSheetConfig.getInstance().getFlowsheetDisplayNames();
        ObjectNode resp = objectMapper.createObjectNode();
        ArrayNode fsList = objectMapper.createArrayNode();


        for (String name : systemFlowsheets.keySet()) {
            MeasurementFlowSheet flowSheet = MeasurementTemplateFlowSheetConfig.getInstance().getFlowSheet(name);
            if (flowSheet.isCustom()) {
                continue;
            }
            String displayName = systemFlowsheets.get(name);
            ObjectNode i = objectMapper.createObjectNode();
            i.put("name", name);
            fsList.add(i);
        }

        resp.put("results", fsList);
        writeJsonResponse(response, resp);

        return NONE;
    }

    public String listSystem(HttpServletResponse response) throws IOException {
        Hashtable<String, String> systemFlowsheets = MeasurementTemplateFlowSheetConfig.getInstance().getFlowsheetDisplayNames();
        ObjectNode resp = objectMapper.createObjectNode();
        ArrayNode fsList = objectMapper.createArrayNode();


        for (String name : systemFlowsheets.keySet()) {
            MeasurementFlowSheet flowSheet = MeasurementTemplateFlowSheetConfig.getInstance().getFlowSheet(name);
            if (flowSheet.isCustom()) {
                continue;
            }
            String displayName = systemFlowsheets.get(name);
            ObjectNode i = objectMapper.createObjectNode();
            i.put("name", name);
            i.put("displayName", displayName);
            addTriggerLabels(i.putArray("triggers"), flowSheet.getDxTriggers());
            fsList.add(i);

        }

        resp.put("results", fsList);
        writeJsonResponse(response, resp);

        return NONE;
    }

    public String list(HttpServletRequest request, HttpServletResponse response) throws IOException {

        String scope = request.getParameter("scope");
        List<FlowSheetUserCreated> flowsheets = null;
        if (!StringUtils.isEmpty(scope)) {
            flowsheets = flowsheetUserCreatedDao.findActiveByScope(scope);
        } else {
            flowsheets = flowsheetUserCreatedDao.getAllUserCreatedFlowSheets();
        }


        ObjectNode resp = objectMapper.createObjectNode();
        ArrayNode fsList = objectMapper.createArrayNode();

        for (FlowSheetUserCreated fs : flowsheets) {
            ObjectNode i = objectMapper.createObjectNode();
            i.put("id", fs.getId());
            i.put("name", fs.getName());
            i.put("displayName", fs.getDisplayName());
            i.put("template", fs.getTemplate());
            addTriggerLabels(i.putArray("triggers"), StringUtils.split(fs.getDxcodeTriggers(), ','));
            i.put("dateCreated", formatter.format(fs.getCreatedDate()));
            i.put("createdBy", providerName(fs.getCreatedBy()));
            i.put("scope", fs.getScope());
            if (FlowSheetUserCreated.SCOPE_PATIENT.equals(fs.getScope())) {
                i.put("demographicNo", fs.getScopeDemographicNo());
                i.put("details", demographicDao.getDemographicById(fs.getScopeDemographicNo()).getFormattedName());
            } else if (FlowSheetUserCreated.isProviderScope(fs.getScope())) {
                i.put("providerNo", fs.getScopeProviderNo());
                i.put("details", providerName(fs.getScopeProviderNo()));
            } else {
                i.put("details", "");
            }
            fsList.add(i);

        }
        resp.put("results", fsList);

        writeJsonResponse(response, resp);
        return NONE;
    }

    /** The name to show for a provider number, or an empty text when no such provider is known. */
    private String providerName(String providerNo) {
        Provider provider = StringUtils.isEmpty(providerNo) ? null : providerDao.getProvider(providerNo);
        return provider == null ? "" : provider.getFormattedName();
    }

    private void addTriggerLabels(ArrayNode labels, String[] triggers) {
        if (triggers == null) {
            return;
        }
        for (String trigger : triggers) {
            String[] parts = trigger.split(":");
            Icd9 diagnosis = parts.length == 2 && "icd9".equals(parts[0]) ? icd9Dao.findByCode(parts[1]) : null;
            labels.add(diagnosis == null ? trigger : diagnosis.getDescription() + "(" + trigger + ")");
        }
    }

    public String reload() {
        MeasurementTemplateFlowSheetConfig.getInstance().reloadFlowsheets();
        return NONE;
    }

}
