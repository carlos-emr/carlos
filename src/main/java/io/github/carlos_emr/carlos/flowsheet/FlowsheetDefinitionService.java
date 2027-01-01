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

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import org.apache.xmlbeans.XmlException;
import org.apache.xmlbeans.XmlOptions;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.xml.sax.SAXException;

import io.github.carlos_emr.carlos.commn.dao.FlowSheetUserCreatedDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Header;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Header.Item;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Indicator;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Measurement;
import io.github.carlos_emr.carlos.utility.LegacyXmlBeans;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlDocument;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlFormat;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlNamespace;

/**
 * Reads and changes the definitions of the flowsheets that a clinic made. A definition is XML in the row of its
 * flowsheet: the items, their rules, and how each measurement is taken.
 */
@Service
public class FlowsheetDefinitionService {

    private static final String NAMESPACE = "flowsheets.oscarehr.org";
    private static final String WARNING_COLOUR = "#E00000";
    private static final String RECOMMENDATION_COLOUR = "yellow";

    private final FlowSheetUserCreatedDao flowsheets;

    public FlowsheetDefinitionService(FlowSheetUserCreatedDao flowsheets) {
        this.flowsheets = flowsheets;
    }

    /** @throws FlowsheetNotFoundException if the clinic has no such flowsheet */
    public FlowSheetUserCreated find(int id) {
        return existing(id, flowsheets.find(id));
    }

    private FlowSheetUserCreated lock(int id) {
        return existing(id, flowsheets.findForUpdate(id));
    }

    private static FlowSheetUserCreated existing(int id, FlowSheetUserCreated flowsheet) {
        if (flowsheet == null) {
            throw new FlowsheetNotFoundException("no flowsheet " + id);
        }
        return flowsheet;
    }

    public Flowsheet definition(int id) {
        return definition(find(id));
    }

    public Flowsheet definition(FlowSheetUserCreated flowsheet) {
        return read(flowsheet).getFlowsheet();
    }

    /**
     * Changes the definition of a flowsheet and stores it. An exception of the change leaves it as it was. Who changes
     * the same flowsheet at that moment waits, and then changes what is stored here.
     */
    @Transactional
    public void change(int id, Consumer<Flowsheet> change) {
        FlowSheetUserCreated flowsheet = lock(id);
        FlowsheetDocument definition = read(flowsheet);
        change.accept(definition.getFlowsheet());
        store(flowsheet, xml(definition));
    }

    /**
     * Persists a new clinic-created flowsheet in a single transaction.
     *
     * @param flowsheet the flowsheet to store
     * @return the persisted flowsheet
     */
    @Transactional
    public FlowSheetUserCreated add(FlowSheetUserCreated flowsheet) {
        flowsheets.persist(flowsheet);
        return flowsheet;
    }

    /**
     * Removes a clinic-created flowsheet by id in a single transaction.
     *
     * @param id the flowsheet identifier
     */
    @Transactional
    public void delete(int id) {
        flowsheets.remove(id);
    }

    /**
     * Changes the XML of one item and stores it. The rest of the definition keeps its text, also where it holds
     * something that {@link Flowsheet} does not know.
     *
     * @throws FlowsheetNotFoundException if the flowsheet has no such item
     */
    @Transactional
    public void changeItemXml(int id, FlowsheetItemKind kind, String type, Consumer<XmlElement> change) {
        FlowSheetUserCreated flowsheet = lock(id);
        XmlDocument definition = tree(flowsheet);
        XmlElement root = definition.getRootElement();
        change.accept(first(root.getDescendants("item", root.getNamespace()).stream()
                .filter(item -> kind.isShownBy(item, type))));
        store(flowsheet, definition.toXml(XmlFormat.raw()));
    }

    /**
     * @param type the code of a measurement or the name of a prevention, as the kind says
     * @throws FlowsheetNotFoundException if the flowsheet has no such item
     */
    public static Item item(Flowsheet flowsheet, FlowsheetItemKind kind, String type) {
        return first(items(flowsheet).filter(item -> kind.isShownBy(item, type)));
    }

    private static <T> T first(Stream<T> items) {
        return items.findFirst().orElseThrow(() -> new FlowsheetNotFoundException("no such item in the flowsheet"));
    }

    /** The items below the first heading. A definition without a heading has none. */
    public static Stream<Item> items(Flowsheet flowsheet) {
        return flowsheet.sizeOfHeaderArray() == 0 ? Stream.empty()
                : Arrays.stream(flowsheet.getHeaderArray(0).getItemArray());
    }

    /** The heading below which the items stand. A definition without one gets it. */
    public static Header header(Flowsheet flowsheet) {
        return flowsheet.sizeOfHeaderArray() == 0 ? addHeader(flowsheet) : flowsheet.getHeaderArray(0);
    }

    private static Header addHeader(Flowsheet flowsheet) {
        Header header = flowsheet.addNewHeader();
        header.setDisplayName("General");
        return header;
    }

    /** The code of the measurement or the name of the prevention that an item shows. */
    public static String typeOf(Item item) {
        return item.isSetMeasurementType() ? item.getMeasurementType() : item.getPreventionType();
    }

    /** How the measurement of an item is taken. A definition need not say it, and a prevention has none. */
    public static Optional<Measurement> measurement(Flowsheet flowsheet, Item item) {
        return Arrays.stream(flowsheet.getMeasurementArray())
                .filter(measurement -> FlowsheetItemKind.MEASUREMENT.isShownBy(item, measurement.getType())).findFirst();
    }

    /**
     * Copies a flowsheet under the name, title, colours and triggers of a new one. Items and rules are taken over as
     * they are, so nothing a template can say is lost on the way.
     *
     * @param template the name of a flowsheet that CARLOS comes with, that was uploaded or that the clinic made
     * @return the XML to store, or nothing if there is no such flowsheet or no item in it
     */
    public Optional<String> copyOf(String template, FlowSheetUserCreated flowsheet) {
        return template(template).map(original -> copy(original, flowsheet));
    }

    private static Optional<XmlElement> template(String name) {
        MeasurementTemplateFlowSheetConfig config = MeasurementTemplateFlowSheetConfig.getInstance();
        File file = config.getFileMap().get(name);
        if (file == null) {
            MeasurementFlowSheet loaded = config.getFlowSheet(name);
            return Optional.ofNullable(loaded == null ? null : config.getExportFlowsheet(loaded))
                    .filter(definition -> !definition.getDescendants("item").isEmpty());
        }
        try (InputStream in = new FileInputStream(file)) {
            return Optional.of(XmlUtils.createSecureXmlTreeParser().parse(in).getRootElement())
                    .filter(definition -> "flowsheet".equals(definition.getName()));
        } catch (SAXException | IOException e) {
            MiscUtils.getLogger().error("Unable to read a flowsheet template file: {}", LogSafe.exceptionTrace(e));
            return Optional.empty();
        }
    }

    private static String copy(XmlElement template, FlowSheetUserCreated flowsheet) {
        XmlElement copy = new XmlElement("flowsheet");
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("name", flowsheet.getName());
        attributes.put("display_name", flowsheet.getDisplayName());
        attributes.put("dxcode_triggers", flowsheet.getDxcodeTriggers());
        attributes.put("warning_colour", flowsheet.getWarningColour());
        attributes.put("recommendation_colour", flowsheet.getRecommendationColour());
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
        // Everything here reads the items of the first heading only, so all of them go there.
        XmlElement header = new XmlElement("header").setAttribute("display_name", "General");
        template.getDescendants("item").forEach(item -> header.addContent(item.detach()));
        copy.addContent(header);
        template.getChildren("measurement").forEach(measurement -> copy.addContent(measurement.detach()));

        XmlNamespace namespace = XmlNamespace.of(NAMESPACE);
        copy.setNamespace(namespace);
        copy.getDescendants(null).forEach(element -> element.setNamespace(namespace));
        return new XmlDocument(copy).toXml(XmlFormat.raw());
    }

    private static FlowsheetDocument read(FlowSheetUserCreated flowsheet) {
        if (flowsheet.getXmlContent() == null) {
            return newDefinition(flowsheet);
        }
        try {
            return LegacyXmlBeans.parse(FlowsheetDocument.class, FlowsheetDocument.type, flowsheet.getXmlContent());
        } catch (XmlException e) {
            throw unreadable(flowsheet, e);
        }
    }

    private static XmlDocument tree(FlowSheetUserCreated flowsheet) {
        String xml = flowsheet.getXmlContent() == null ? xml(newDefinition(flowsheet)) : flowsheet.getXmlContent();
        XmlDocument definition;
        try {
            definition = XmlUtils.createSecureXmlTreeParser().parse(new StringReader(xml));
        } catch (SAXException | IOException e) {
            throw unreadable(flowsheet, e);
        }
        if (!"flowsheet".equals(definition.getRootElement().getName())) {
            throw unreadable(flowsheet, new XmlException("The root element is not a flowsheet"));
        }
        return definition;
    }

    /** The definition is data that a clinic can store without this editor. The editor's pages show that it failed. */
    private static ResponseStatusException unreadable(FlowSheetUserCreated flowsheet, Exception cause) {
        MiscUtils.getLogger().error("The definition of flowsheet {} cannot be read: {}", flowsheet.getId(),
                LogSafe.exceptionTrace(cause));
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "The definition of the flowsheet cannot be read", cause);
    }

    /** What a flowsheet starts with that was made without a template. */
    private static FlowsheetDocument newDefinition(FlowSheetUserCreated flowsheet) {
        FlowsheetDocument definition = LegacyXmlBeans.newInstance(FlowsheetDocument.class, FlowsheetDocument.type);
        Flowsheet root = definition.addNewFlowsheet();
        root.setName(flowsheet.getName());
        root.setDsRules("");
        root.setDxcodeTriggers(flowsheet.getDxcodeTriggers());
        root.setDisplayName(flowsheet.getDisplayName());
        root.setWarningColour(StringUtils.defaultIfBlank(flowsheet.getWarningColour(), WARNING_COLOUR));
        root.setRecommendationColour(
                StringUtils.defaultIfBlank(flowsheet.getRecommendationColour(), RECOMMENDATION_COLOUR));
        root.setTopHTML("");
        addIndicator(root, "HIGH_1", "#E00000");
        addIndicator(root, "HIGH", "orange");
        addIndicator(root, "LOW", "#9999FF");
        addHeader(root);
        return definition;
    }

    private static void addIndicator(Flowsheet flowsheet, String key, String colour) {
        Indicator indicator = flowsheet.addNewIndicator();
        indicator.setKey(key);
        indicator.setColour(colour);
    }

    private static String xml(FlowsheetDocument definition) {
        XmlOptions options = new XmlOptions();
        options.setSavePrettyPrint();
        options.setCharacterEncoding("UTF-8");
        options.setUseDefaultNamespace();
        options.setSaveImplicitNamespaces(Map.of("", NAMESPACE));
        StringWriter text = new StringWriter();
        try {
            definition.save(text, options);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        // The implicit namespace is not written, and those who read the row look for it on the first element.
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + text.toString().replace("<flowsheet ", "<flowsheet xmlns=\"" + NAMESPACE + "\" ");
    }

    private void store(FlowSheetUserCreated flowsheet, String definition) {
        flowsheet.setXmlContent(definition);
        flowsheets.merge(flowsheet);
    }
}
