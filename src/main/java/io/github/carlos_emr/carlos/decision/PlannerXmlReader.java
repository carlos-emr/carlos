/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026: derived from DesAnnualReviewPlannerRiskHandler.java,
 * DesAnnualReviewPlannerChecklistHandler.java, DesAntenatalPlannerRisksHandler_99_12.java, and
 * DesAntenatalPlannerChecklistHandler_99_12.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.decision;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Pattern;

import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;

import org.apache.logging.log4j.Logger;
import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.DefaultHandler;

import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;

/**
 * Parses annual-review and antenatal planner XML configurations into immutable view-model records
 * so that JSPs draw all markup directly with OWASP encoding and zero raw HTML emitted from Java.
 *
 * @since 2027-01-01
 */
final class PlannerXmlReader {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final Pattern SAFE_COLOR = Pattern.compile("^(?:#[0-9a-fA-F]{3}|#[0-9a-fA-F]{6}|[A-Za-z]{1,20})$");
    private static final Pattern SAFE_FONT_FACE = Pattern.compile("^[A-Za-z0-9 ,'-]{1,64}$");
    private static final DateTimeFormatter WEEK_DATE = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH);

    private PlannerXmlReader() {
    }

    /** Result of reading a planner risk list XML file. */
    record RiskListResult(List<PlannerRiskRow> rows, Properties riskNames, String error) {
    }

    /** Result of reading an annual-review checklist XML file. */
    record AnnualChecklistResult(List<AnnualReviewViewModel.ChecklistSection> sections, String error) {
    }

    /** Result of reading an antenatal checklist XML file. */
    record AntenatalChecklistResult(List<AntenatalPlannerViewModel.ChecklistWeek> weeks, String error) {
    }

    /**
     * Reads a risk configuration XML file into rows and risk-name properties.
     *
     * @param uri          URI string of the XML configuration file
     * @param savedFields  saved {@code risk_*} text values for entry inputs
     * @param errorMessage message returned if reading or parsing fails
     * @return parsed rows, risk names, and optional error message
     */
    static RiskListResult readRisks(String uri, Map<String, String> savedFields, String errorMessage) {
        RiskHandler handler = new RiskHandler(savedFields == null ? Map.of() : savedFields);
        if (!parse(uri, handler)) {
            return new RiskListResult(List.of(), new Properties(), errorMessage);
        }
        return new RiskListResult(List.copyOf(handler.rows), handler.riskNames, null);
    }

    /**
     * Reads the annual-review checklist XML file filtered by the patient's active risks and saved items.
     *
     * @param uri      URI string of the checklist XML file
     * @param selected active risk and saved item properties
     * @return parsed sections and optional error message
     */
    static AnnualChecklistResult readAnnualChecklist(String uri, Properties selected) {
        AnnualChecklistHandler handler = new AnnualChecklistHandler(selected == null ? new Properties() : selected);
        if (!parse(uri, handler)) {
            return new AnnualChecklistResult(List.of(),
                    "Error: unable to find/parse the risks xml file, CHECK if the format is correct");
        }
        return new AnnualChecklistResult(List.copyOf(handler.sections), null);
    }

    /**
     * Reads the antenatal checklist XML file with visit dates computed from {@code finalEdb}.
     *
     * @param uri      URI string of the checklist XML file
     * @param finalEdb ISO-8601 estimated date of birth ({@code yyyy-MM-dd})
     * @param selected active risk properties
     * @return parsed weeks and optional error message
     */
    static AntenatalChecklistResult readAntenatalChecklist(String uri, String finalEdb, Properties selected) {
        LocalDate conceptionDate = LocalDate.parse(finalEdb).minusDays(280);
        AntenatalChecklistHandler handler = new AntenatalChecklistHandler(
                conceptionDate, selected == null ? new Properties() : selected);
        if (!parse(uri, handler)) {
            return new AntenatalChecklistResult(List.of(), "Error: unable to parse the checklist xml file");
        }
        return new AntenatalChecklistResult(List.copyOf(handler.weeks), null);
    }

    private static boolean parse(String uri, DefaultHandler handler) {
        try {
            SAXParserFactory factory = XmlUtils.createSecureSAXParserFactory();
            SAXParser saxParser = factory.newSAXParser();
            XMLReader reader = saxParser.getXMLReader(); // nosemgrep: xmlreader-xxe, xmlreader-xxe-parameter-entities -- XXE protection applied by XmlUtils.createSecureSAXParserFactory()
            reader.setContentHandler(handler);
            reader.parse(uri);
            return true;
        } catch (IOException | SAXException | ParserConfigurationException | RuntimeException e) {
            LOGGER.debug("Failed to parse planner XML: {}", LogSafe.sanitize(e.getClass().getSimpleName()));
            return false;
        }
    }

    private static String safeHref(String href) {
        return AntenatalRiskLink.isSafe(href) ? href : null;
    }

    private static String fontStyle(Attributes attributes) {
        StringBuilder css = new StringBuilder();
        for (int i = 0; i < attributes.getLength(); i++) {
            String name = attributes.getQName(i).toLowerCase(Locale.ROOT);
            String value = attributes.getValue(i);
            if (value == null) {
                continue;
            }
            String trimmed = value.trim();
            if ("color".equals(name) && SAFE_COLOR.matcher(trimmed).matches()) {
                appendCss(css, "color", trimmed);
            } else if ("face".equals(name) && SAFE_FONT_FACE.matcher(trimmed).matches()) {
                appendCss(css, "font-family", trimmed);
            } else if ("size".equals(name)) {
                String mapped = mapFontSize(trimmed);
                if (mapped != null) {
                    appendCss(css, "font-size", mapped);
                }
            }
        }
        return css.length() == 0 ? null : css.toString();
    }

    private static void appendCss(StringBuilder css, String property, String value) {
        if (css.length() > 0) {
            css.append("; ");
        }
        css.append(property).append(": ").append(value);
    }

    private static String mapFontSize(String rawSize) {
        return switch (rawSize) {
            case "1", "-2" -> "x-small";
            case "2", "-1" -> "small";
            case "3" -> "medium";
            case "4", "+1" -> "large";
            case "5", "+2" -> "x-large";
            case "6", "+3" -> "xx-large";
            case "7" -> "xxx-large";
            default -> null;
        };
    }

    private static final class RiskHandler extends DefaultHandler {
        private final Map<String, String> savedFields;
        private final List<PlannerRiskRow> rows = new ArrayList<>();
        private final Properties riskNames = new Properties();
        private PlannerRiskRow.Kind currentKind;
        private String currentName;
        private String currentHref;
        private StringBuilder textBuffer;

        private RiskHandler(Map<String, String> savedFields) {
            this.savedFields = savedFields;
        }

        @Override
        public void startElement(String namespaceURI, String localName, String rawName, Attributes atts) {
            PlannerRiskRow.Kind kind = switch (rawName) {
                case "section_title" -> PlannerRiskRow.Kind.SECTION_TITLE;
                case "subsection_title" -> PlannerRiskRow.Kind.SUBSECTION_TITLE;
                case "heading" -> PlannerRiskRow.Kind.HEADING;
                case "risk" -> PlannerRiskRow.Kind.RISK;
                case "entry" -> PlannerRiskRow.Kind.ENTRY;
                default -> null;
            };
            if (kind == null) {
                return;
            }
            currentKind = kind;
            currentName = atts.getValue("name");
            if (currentName != null) {
                riskNames.setProperty(currentName, "risk_" + currentName);
            }
            currentHref = safeHref(atts.getValue("href"));
            textBuffer = new StringBuilder();
        }

        @Override
        public void characters(char[] ch, int start, int length) {
            if (textBuffer != null) {
                textBuffer.append(ch, start, length);
            }
        }

        @Override
        public void endElement(String namespaceURI, String localName, String rawName) {
            if (currentKind == null || !matches(currentKind, rawName)) {
                return;
            }
            String label = textBuffer == null ? "" : textBuffer.toString();
            String fieldName = (currentKind == PlannerRiskRow.Kind.RISK || currentKind == PlannerRiskRow.Kind.ENTRY)
                    && currentName != null ? "risk_" + currentName : null;
            String value = currentKind == PlannerRiskRow.Kind.ENTRY && fieldName != null
                    ? savedFields.getOrDefault(fieldName, "") : null;
            rows.add(new PlannerRiskRow(currentKind, label, fieldName, value, currentHref));
            currentKind = null;
            currentName = null;
            currentHref = null;
            textBuffer = null;
        }

        private static boolean matches(PlannerRiskRow.Kind kind, String rawName) {
            return switch (kind) {
                case SECTION_TITLE -> "section_title".equals(rawName);
                case SUBSECTION_TITLE -> "subsection_title".equals(rawName);
                case HEADING -> "heading".equals(rawName);
                case RISK -> "risk".equals(rawName);
                case ENTRY -> "entry".equals(rawName);
            };
        }
    }

    private static final class InlineCollector {
        private final List<PlannerInlineSegment> segments = new ArrayList<>();
        private final Deque<String> fontStyles = new ArrayDeque<>();
        private final Deque<String> links = new ArrayDeque<>();
        private int boldDepth;
        private int italicDepth;
        private StringBuilder buffer = new StringBuilder();

        void openTag(String rawName, Attributes atts) {
            String tag = rawName.toLowerCase(Locale.ROOT);
            if ("b".equals(tag)) {
                flush();
                boldDepth++;
            } else if ("i".equals(tag)) {
                flush();
                italicDepth++;
            } else if ("font".equals(tag)) {
                flush();
                String style = fontStyle(atts);
                fontStyles.push(style == null ? "" : style);
            } else if ("a".equals(tag)) {
                flush();
                String href = safeHref(atts.getValue("href"));
                links.push(href == null ? "" : href);
            }
        }

        void closeTag(String rawName) {
            String tag = rawName.toLowerCase(Locale.ROOT);
            if ("b".equals(tag) && boldDepth > 0) {
                flush();
                boldDepth--;
            } else if ("i".equals(tag) && italicDepth > 0) {
                flush();
                italicDepth--;
            } else if ("font".equals(tag) && !fontStyles.isEmpty()) {
                flush();
                fontStyles.pop();
            } else if ("a".equals(tag) && !links.isEmpty()) {
                flush();
                links.pop();
            }
        }

        void append(char[] ch, int start, int length) {
            buffer.append(ch, start, length);
        }

        List<PlannerInlineSegment> finish() {
            flush();
            return List.copyOf(segments);
        }

        private void flush() {
            if (buffer.length() == 0) {
                return;
            }
            String activeStyle = activeNonEmpty(fontStyles);
            String activeHref = activeNonEmpty(links);
            segments.add(new PlannerInlineSegment(
                    buffer.toString(), boldDepth > 0, italicDepth > 0, activeStyle, activeHref));
            buffer = new StringBuilder();
        }

        private static String activeNonEmpty(Deque<String> stack) {
            for (String value : stack) {
                if (!value.isEmpty()) {
                    return value;
                }
            }
            return null;
        }
    }

    private static final class AnnualChecklistHandler extends DefaultHandler {
        private final Properties selected;
        private final List<AnnualReviewViewModel.ChecklistSection> sections = new ArrayList<>();
        private String sectionNumber = "";
        private StringBuilder sectionTitle;
        private String resolvedTitle = "";
        private List<AnnualReviewViewModel.ChecklistItem> currentItems;
        private boolean displayRisk;
        private boolean inItem;
        private boolean displayItem;
        private String currentClName;
        private InlineCollector inline;

        private AnnualChecklistHandler(Properties selected) {
            this.selected = selected;
        }

        @Override
        public void startElement(String namespaceURI, String localName, String rawName, Attributes atts) {
            if ("section".equals(rawName.toLowerCase(Locale.ROOT))) {
                sectionNumber = "";
                for (int i = 0; i < atts.getLength(); i++) {
                    if ("number".equals(atts.getQName(i).toLowerCase(Locale.ROOT))) {
                        sectionNumber = atts.getValue(i);
                    }
                }
                resolvedTitle = sectionNumber + ". ";
                currentItems = new ArrayList<>();
            } else if ("section_title".equals(rawName)) {
                sectionTitle = new StringBuilder();
            } else if ("risk".equals(rawName)) {
                String riskName = atts.getValue("riskname");
                displayRisk = riskName != null && selected.containsKey(riskName);
            } else if ("item".equals(rawName)) {
                inItem = true;
                currentClName = atts.getValue("clname");
                displayItem = displayRisk || PlannerSelections.hasSavedItem(selected, currentClName);
                inline = displayItem ? new InlineCollector() : null;
            } else if (inline != null) {
                inline.openTag(rawName, atts);
            }
        }

        @Override
        public void characters(char[] ch, int start, int length) {
            if (sectionTitle != null) {
                sectionTitle.append(ch, start, length);
            } else if (inline != null) {
                inline.append(ch, start, length);
            }
        }

        @Override
        public void endElement(String namespaceURI, String localName, String rawName) {
            if ("section_title".equals(rawName) && sectionTitle != null) {
                resolvedTitle = sectionNumber + ". " + sectionTitle;
                sectionTitle = null;
            } else if ("item".equals(rawName) && inItem) {
                if (displayItem && currentItems != null && inline != null) {
                    String doneField = currentClName == null ? null : "checklist_" + currentClName + "_done";
                    String naField = currentClName == null ? null : "checklist_" + currentClName + "_na";
                    currentItems.add(new AnnualReviewViewModel.ChecklistItem(doneField, naField, inline.finish()));
                }
                inItem = false;
                displayItem = false;
                currentClName = null;
                inline = null;
            } else if ("risk".equals(rawName)) {
                displayRisk = false;
            } else if ("section".equals(rawName.toLowerCase(Locale.ROOT)) && currentItems != null) {
                sections.add(new AnnualReviewViewModel.ChecklistSection(resolvedTitle, currentItems));
                currentItems = null;
                resolvedTitle = "";
            } else if (inline != null) {
                inline.closeTag(rawName);
            }
        }
    }

    private static final class AntenatalChecklistHandler extends DefaultHandler {
        private final LocalDate conceptionDate;
        private final Properties selected;
        private final List<AntenatalPlannerViewModel.ChecklistWeek> weeks = new ArrayList<>();
        private String currentHeading;
        private List<AntenatalPlannerViewModel.ChecklistItem> currentItems;
        private boolean inItem;
        private boolean displayItem;
        private boolean hasCheckbox;
        private boolean riskHighlighted;
        private String itemName;
        private InlineCollector inline;

        private AntenatalChecklistHandler(LocalDate conceptionDate, Properties selected) {
            this.conceptionDate = conceptionDate;
            this.selected = selected;
        }

        @Override
        public void startElement(String namespaceURI, String localName, String rawName, Attributes atts)
                throws SAXException {
            if ("recommendations".equals(rawName)) {
                currentHeading = null;
                currentItems = new ArrayList<>();
            } else if ("week".equals(rawName)) {
                int weekNumber = 0;
                for (int i = 0; i < atts.getLength(); i++) {
                    if ("number".equals(atts.getQName(i))) {
                        try {
                            weekNumber = Integer.parseInt(atts.getValue(i));
                        } catch (NumberFormatException e) {
                            throw new SAXException("Invalid week number", e);
                        }
                    }
                }
                currentHeading = weekNumber == 0
                        ? "Initial Assessment - Week 0"
                        : conceptionDate.plusDays(weekNumber * 7L).format(WEEK_DATE) + " - Week " + weekNumber;
                currentItems = new ArrayList<>();
            } else if ("item".equals(rawName)) {
                inItem = true;
                itemName = "";
                String riskName = "";
                hasCheckbox = false;
                for (int i = 0; i < atts.getLength(); i++) {
                    if ("name".equals(atts.getQName(i))) {
                        itemName = atts.getValue(i);
                    } else if ("risk".equals(atts.getQName(i))) {
                        riskName = atts.getValue(i);
                    } else if ("checkbox".equals(atts.getQName(i))) {
                        hasCheckbox = true;
                    }
                }
                riskHighlighted = selected.getProperty(riskName) != null;
                displayItem = riskName.isEmpty() || riskHighlighted;
                inline = displayItem ? new InlineCollector() : null;
            } else if (inline != null) {
                inline.openTag(rawName, atts);
            }
        }

        @Override
        public void characters(char[] ch, int start, int length) {
            if (inline != null) {
                inline.append(ch, start, length);
            }
        }

        @Override
        public void endElement(String namespaceURI, String localName, String rawName) {
            if ("item".equals(rawName) && inItem) {
                if (displayItem && currentItems != null && inline != null) {
                    String doneField = hasCheckbox ? "checklist_" + itemName + "d" : null;
                    String naField = hasCheckbox ? "checklist_" + itemName + "na" : null;
                    currentItems.add(new AntenatalPlannerViewModel.ChecklistItem(
                            hasCheckbox, doneField, naField, riskHighlighted, inline.finish()));
                }
                inItem = false;
                displayItem = false;
                hasCheckbox = false;
                riskHighlighted = false;
                itemName = null;
                inline = null;
            } else if (("recommendations".equals(rawName) || "week".equals(rawName)) && currentItems != null) {
                weeks.add(new AntenatalPlannerViewModel.ChecklistWeek(currentHeading, currentItems));
                currentHeading = null;
                currentItems = null;
            } else if (inline != null) {
                inline.closeTag(rawName);
            }
        }
    }
}
