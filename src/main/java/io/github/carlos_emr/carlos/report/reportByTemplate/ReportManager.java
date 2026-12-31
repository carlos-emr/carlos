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
//This is the main utility object that:
//   -Makes all database transactions (except one in GenerateReportController)
//   -Loads/saves all the reports
//   -Saves/loads parameters
//   -Parses/saves all XML

package io.github.carlos_emr.carlos.report.reportByTemplate;

import java.util.ArrayList;
import java.io.IOException;
import java.io.StringReader;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

import com.google.common.base.Utf8;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.xml.sax.SAXException;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlAttribute;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlCdata;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlContent;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlCharacters;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlDocument;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlFormat;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlText;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import io.github.carlos_emr.carlos.commn.dao.RBTGroupDao;
import io.github.carlos_emr.carlos.commn.dao.ReportTemplatesDao;
import io.github.carlos_emr.carlos.commn.model.ReportTemplates;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.UtilXML;

/**
 * Created on December 27, 2006, 10:54 AM
 *
 * @author apavel (Paul)
 */
@Service
public class ReportManager {

    private final ReportTemplatesDao dao;
    private final SecurityInfoManager securityInfoManager;
    private final Supplier<RBTGroupDao> groups;
    private final Supplier<PlatformTransactionManager> transactions;
    private final ReportTemplateQueryService queries;
    private final Supplier<ReportResultBudget.Limits> limits;

    /** For the pages and the reporters, which make their own. */
    public ReportManager() {
        this(new ReportTemplateQueryService(), ReportResultBudget.Limits::configured);
    }

    ReportManager(ReportTemplateQueryService queries, Supplier<ReportResultBudget.Limits> limits) {
        this(SpringUtils.getBean(ReportTemplatesDao.class), SpringUtils.getBean(SecurityInfoManager.class),
                () -> SpringUtils.getBean(RBTGroupDao.class),
                () -> SpringUtils.getBean(PlatformTransactionManager.class), queries, limits);
    }

    @Autowired
    public ReportManager(ReportTemplatesDao dao, RBTGroupDao groups, SecurityInfoManager securityInfoManager,
            PlatformTransactionManager transactions) {
        this(dao, securityInfoManager, () -> groups, () -> transactions, new ReportTemplateQueryService(),
                ReportResultBudget.Limits::configured);
    }

    private ReportManager(ReportTemplatesDao dao, SecurityInfoManager securityInfoManager,
            Supplier<RBTGroupDao> groups, Supplier<PlatformTransactionManager> transactions, ReportTemplateQueryService queries,
            Supplier<ReportResultBudget.Limits> limits) {
        this.dao = dao;
        this.securityInfoManager = securityInfoManager;
        this.groups = groups;
        this.transactions = transactions;
        this.queries = queries;
        this.limits = limits;
    }

    public ArrayList<ReportObjectGeneric> getReportTemplatesNoParam() {
        ArrayList<ReportObjectGeneric> reports = new ArrayList<ReportObjectGeneric>();
        for (ReportTemplates r : dao.findActive()) {
            ReportObjectGeneric curReport = new ReportObjectGeneric(r.getId().toString(), r.getTemplateTitle(), r.getTemplateDescription());
            reports.add(curReport);
        }
        return reports;
    }

    //gets the ReportObject without the parameters (don't always need parameters, no need to parse XML)
    public ReportObject getReportTemplateNoParam(String templateid) {
        ReportTemplates rt = dao.find(ConversionUtils.fromIntString(templateid));

        ReportObjectGeneric curReport = new ReportObjectGeneric();
        if (rt == null) {
            return curReport;
        }

        String templatetitle = rt.getTemplateTitle();
        String templatedescription = rt.getTemplateDescription();
        curReport.setTemplateId(templateid);
        curReport.setTitle(templatetitle);
        curReport.setDescription(templatedescription);
        curReport.setType(rt.getType());
        curReport.setSequence(rt.isSequence());
        curReport.setUuid(rt.getUuid());
        return curReport;
    }

    @SuppressWarnings("unchecked")
    public ReportObject getReportTemplate(String templateid) {
        ReportTemplates rt = dao.find(ConversionUtils.fromIntString(templateid));
        if (rt == null || rt.getActive() != 1) {
            return new ReportObjectGeneric(templateid, "Template Not Found");
        }

        try {
            String templatetitle = rt.getTemplateTitle();
            String templatedescription = rt.getTemplateDescription();
            String type = rt.getType() == null ? "" : rt.getType();
            String paramXML = rt.getTemplateXml();
            ArrayList<Parameter> params = new ArrayList<Parameter>();

            if (paramXML != null && !paramXML.isBlank()) {
                XmlDocument doc = parseTemplateXml(paramXML);
                XmlElement root = doc.getRootElement();

                ReportResultBudget.Limits configured = limits.get();
                ReportResultBudget budget = new ReportResultBudget(configured);
                try (ReportTemplateQueryService.Run run = queries.open(configured.timeoutSeconds())) {
                    for (XmlElement param : root.getChildren("param")) {
                        String paramid = param.getAttributeValue("id");
                        if (paramid == null) {
                            return new ReportObjectGeneric(templateid, "Error: Param id not found");
                        }
                        String paramtype = param.getAttributeValue("type");
                        if (paramtype == null) {
                            return new ReportObjectGeneric(templateid, "Error: Param type not found on param '" + paramid + "'");
                        }
                        String paramdescription = param.getAttributeValue("description");
                        if (paramdescription == null) {
                            return new ReportObjectGeneric(templateid, "Error: Param description not found on param '" + paramid + "'");
                        }
                        ArrayList<Choice> choices = new ArrayList<>();
                        String paramquery = param.getChildText("param-query");
                        if (paramquery != null) {
                            String refusal = readParameterChoices(run, budget, configured, choices, paramquery, templateid);
                            if (refusal != null) {
                                return new ReportObjectGeneric(templateid,
                                        "Error: The <param-query> of parameter '" + paramid + "'" + refusal);
                            }
                        }
                        List<Choice> staticChoices = new ArrayList<>();
                        for (XmlElement choice : param.getChildren("choice")) {
                            String id = choice.getAttributeValue("id");
                            String label = choice.getTextTrim();
                            staticChoices.add(new Choice(id == null ? label : id, label));
                        }
                        if ("choice".equals(param.getAttributeValue("priority"))) {
                            choices.addAll(0, staticChoices);
                        } else {
                            choices.addAll(staticChoices);
                        }
                        params.add(new Parameter(paramid, paramtype, paramdescription, choices));
                    }
                }
            }
            return new ReportObjectGeneric(templateid, templatetitle, templatedescription, type, params);

        } catch (Exception e) {
            MiscUtils.getLogger().warn("Could not read configuration for report template {} ({})",
                    LogSafe.sanitize(templateid), e.getClass().getSimpleName());
            return new ReportObjectGeneric(templateid, "Error: The stored template cannot be read");
        }
    }

    private static String readParameterChoices(ReportTemplateQueryService.Run run, ReportResultBudget budget,
            ReportResultBudget.Limits limits, List<Choice> choices, String sql, String templateId) {
        try {
            budget.startQuery();
            try (ResultSet rows = run.query(sql, new Object[0], budget.remainingRows() + 1, budget.deadlineNanos())) {
                var metadata = rows.getMetaData();
                int columns = metadata.getColumnCount();
                if (columns < 1 || columns > 2) {
                    return " must return one or two columns";
                }
                if (columns > limits.maxColumns()) {
                    throw new ReportResultBudget.LimitExceededException(ReportResultBudget.Limit.COLUMNS,
                            limits.maxColumns());
                }
                int idType = metadata.getColumnType(1);
                boolean hasLabel = columns == 2;
                int labelType = hasLabel ? metadata.getColumnType(2) : idType;
                while (rows.next()) {
                    if (!budget.takeChoiceRow()) {
                        return " returns more than " + limits.maxRows() + " choices across the template";
                    }
                    String id = budget.readCell(rows, 1, idType);
                    String label = hasLabel ? budget.readCell(rows, 2, labelType) : id;
                    if (hasLabel && rows.wasNull()) {
                        label = id;
                    }
                    budget.countChoiceText(id, label);
                    choices.add(new Choice(id, label));
                }
            }
            budget.checkDeadline();
            return null;
        } catch (ReportResultBudget.LimitExceededException e) {
            return ": " + e.getMessage();
        } catch (SQLTimeoutException e) {
            return ": " + budget.timeLimit().getMessage();
        } catch (SQLException | IOException e) {
            MiscUtils.getLogger().warn("Could not read parameter choices for report template {} ({})",
                    LogSafe.sanitize(templateId), ReportTemplateQueryService.diagnostic(e));
            if (e instanceof SQLException sqlFailure) {
                String refusal = ReportTemplateQueryService.refusalMessage(sqlFailure);
                if (refusal != null) {
                    return ": " + refusal;
                }
            }
            return budget.pastDeadline() ? ": " + budget.timeLimit().getMessage() : " could not be run";
        }
    }

    public record RefusedTemplate(String templateId, String title, String refusal) { }

    /** Checks active templates against the current policy without opening a reporting connection. */
    public List<RefusedTemplate> findRefusedTemplates() {
        List<RefusedTemplate> refused = new ArrayList<>();
        for (ReportTemplates template : dao.findActive()) {
            String refusal;
            try {
                String xml = template.getTemplateXml();
                XmlElement report = xml == null || xml.isBlank() ? new XmlElement("report")
                        : parseTemplateXml(xml).getRootElement();
                if (template.getType() != null) {
                    report.removeChildren("type");
                    report.addContent(new XmlElement("type").setText(template.getType()));
                }
                // Runtime reads the SQL and sequence flag from their own columns, including for older rows.
                report.removeChildren("query");
                if (template.getTemplateSql() != null) {
                    report.addContent(new XmlElement("query").setText(template.getTemplateSql()));
                }
                report.setAttribute("sequence", Boolean.toString(template.isSequence()));
                refusal = ReportTemplateSqlValidator.validateReport(report);
            } catch (SAXException | IOException | RuntimeException e) {
                refusal = "Error: The stored template cannot be read";
            }
            if (refusal != null) {
                refused.add(new RefusedTemplate(template.getId().toString(), template.getTemplateTitle(), refusal));
            }
        }
        return refused;
    }

    public String getSQL(String templateId) {
        ReportTemplates rt = dao.find(ConversionUtils.fromIntString(templateId));
        if (rt == null) {
            return "";
        }
        return rt.getTemplateSql();
    }

    public String getTemplateXml(String templateid) {
        ReportTemplates rt = dao.find(ConversionUtils.fromIntString(templateid));
        if (rt == null) {
            return "";
        }
        return rt.getTemplateXml();
    }

    public XmlDocument readXml(String xml) throws Exception {
        XmlDocument doc = parseTemplateXml(xml);
        if (doc.getRootElement().getName().equals("report")) {
            XmlElement newRoot = new XmlElement("report-list");
            XmlElement oldRoot = doc.detachRootElement();
            newRoot.setContent(oldRoot);
            doc.removeContent();
            doc.setRootElement(newRoot);
        }
        return doc;
    }

    // An XML attribute cannot contain a raw <. Keep each match within a single tag,
    // including when a legacy literal leaves an attribute quote open.
    private static final java.util.regex.Pattern EMPTY_PARAMETER = emptyParameterPattern();

    // Compiled in its own method so the REDOS suppression covers only this pattern (SpotBugs
    // reports it at the compile call, which would otherwise be the class initializer).
    // The repeated group and its consuming quantifiers are possessive. The atomic lookahead
    // scans only the whitespace following each slash. Branches have distinct prefixes and
    // cannot consume a tag start ('<'), so a failed match cannot cause overlapping rescans.
    @SuppressFBWarnings(value = "REDOS", justification = "Possessive consuming quantifiers, a local atomic "
            + "whitespace lookahead, and disjoint tag starts bound the matching time to O(n)")
    private static java.util.regex.Pattern emptyParameterPattern() {
        return java.util.regex.Pattern.compile(
                "<param(?=[\\s/])(?:[^<>\"'/]++|/(?!\\s*>)|\"[^<\"]*+\"|'[^<']*+')*+/\\s*+>");
    }

    /** The opening tag of an element that holds SQL. A self-closing tag holds none. */
    private static final java.util.regex.Pattern SQL_ELEMENT =
            java.util.regex.Pattern.compile("<(query|param-query)(?=[\\s>])[^<>]*+(?<!/)>");

    /**
     * Escapes template text for the XML parser, which would otherwise refuse the raw {@code <} and {@code &}
     * that authors write.
     *
     * <p>SQL is text up to its closing tag. A report may print markup, as in
     * {@code concat('<b>', last_name, '</b>')}; read as elements, those tags and every filter between them
     * would be missing from the statement that runs.</p>
     */
    private static String escapeTemplateXml(String xml) {
        StringBuilder escaped = new StringBuilder(xml.length() + 64);
        int copied = 0;
        var opening = SQL_ELEMENT.matcher(xml);
        while (opening.find()) {
            int sqlEnd = xml.indexOf("</" + opening.group(1) + ">", opening.end());
            if (opening.start() < copied || sqlEnd < 0) {
                continue;
            }
            escaped.append(xml.substring(copied, opening.end()).replace("&", "&amp;"))
                    .append(xml.substring(opening.end(), sqlEnd)
                            .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"));
            copied = sqlEnd;
        }
        escaped.append(xml.substring(copied).replace("&", "&amp;"));
        return UtilXML.escapeUnmatchedTags(escaped.toString());
    }

    /** Restores empty parameter metadata while retaining the established legacy SQL escaping policy. */
    private static XmlDocument parseTemplateXml(String xml) throws SAXException, IOException {
        XmlDocument doc = XmlUtils.createSecureXmlTreeParser().parse(new StringReader(escapeTemplateXml(xml)));
        XmlElement root = doc.getRootElement();
        List<XmlElement> reports = "report".equals(root.getName()) ? List.of(root)
                : root.getChildren().stream().filter(element -> "report".equals(element.getName())).toList();
        for (XmlElement report : reports) {
            for (int index = 0; index < report.getContentSize(); index++) {
                XmlContent content = report.getContent(index);
                if (!(content instanceof XmlText)) {
                    continue;
                }
                String text = content.getValue();
                if (!text.contains("<param")) {
                    continue;
                }
                // Only report-level metadata is repaired; query text keeps its legacy interpretation.
                XmlElement wrapper = new XmlElement("report", report.getNamespace());
                for (var namespace : report.getNamespacesInScope()) {
                    wrapper.addNamespaceDeclaration(namespace);
                }
                String wrapperXml = wrapper.toXml(XmlFormat.raw().withExpandedEmptyElements());
                String closingTag = "</" + wrapper.getQualifiedName() + ">";
                // Recover only complete empty parameter metadata. Other report text may
                // legitimately contain literal or unmatched <param spellings.
                var matcher = EMPTY_PARAMETER.matcher(text);
                List<XmlContent> restored = new ArrayList<>();
                int cursor = 0;
                int commentStart = text.indexOf("<!--");
                int commentEnd = commentStart < 0 ? -1 : text.indexOf("-->", commentStart + 4);
                while (matcher.find()) {
                    // Walk each comment boundary once; commented-out metadata remains literal text.
                    while (commentStart >= 0 && commentEnd >= 0 && matcher.start() >= commentEnd + 3) {
                        commentStart = text.indexOf("<!--", commentEnd + 3);
                        commentEnd = commentStart < 0 ? -1 : text.indexOf("-->", commentStart + 4);
                    }
                    if (commentStart >= 0 && matcher.start() >= commentStart) {
                        continue;
                    }
                    String fragmentXml = wrapperXml.replace(closingTag,
                            matcher.group().replace("&", "&amp;") + closingTag);
                    XmlElement parameter;
                    try {
                        XmlDocument fragment = XmlUtils.createSecureXmlTreeParser().parse(new StringReader(fragmentXml));
                        parameter = fragment.getRootElement().getChildren().getFirst();
                    } catch (SAXException malformedLiteral) {
                        continue;
                    }
                    if (parameter.getAttributeValue("id") == null || parameter.getAttributeValue("type") == null
                            || parameter.getAttributeValue("description") == null) {
                        continue;
                    }
                    if (matcher.start() > cursor) {
                        restored.add(new XmlText(text.substring(cursor, matcher.start())));
                    }
                    restored.add(parameter.detach());
                    cursor = matcher.end();
                }
                if (cursor > 0) {
                    if (cursor < text.length()) {
                        restored.add(new XmlText(text.substring(cursor)));
                    }
                    report.removeContent(index);
                    report.addContent(index, restored);
                    index += restored.size() - 1;
                }
            }
            changeLabels(report, ReportManager::readCharacterCodes);
        }
        return doc;
    }

    /** Changes the title, description, prompts and choices of a report: all its text that is not SQL. */
    private static void changeLabels(XmlElement report, UnaryOperator<String> change) {
        changeAttributes(report, change);
        for (XmlElement param : report.getChildren("param")) {
            changeAttributes(param, change);
            for (XmlElement choice : param.getChildren("choice")) {
                changeAttributes(choice, change);
                for (int index = 0; index < choice.getContentSize(); index++) {
                    if (choice.getContent(index) instanceof XmlText text) {
                        choice.removeContent(index);
                        choice.addContent(index, List.of(new XmlText(change.apply(text.getValue()))));
                    }
                }
            }
        }
    }

    private static void changeAttributes(XmlElement element, UnaryOperator<String> change) {
        for (XmlAttribute attribute : List.copyOf(element.getAttributes())) {
            element.setAttribute(new XmlAttribute(attribute.getName(), change.apply(attribute.getValue()),
                    attribute.getNamespace()));
        }
    }

    private static final java.util.regex.Pattern CHARACTER_CODE = java.util.regex.Pattern.compile(
            "&(?:lt|gt|amp|quot|apos|#[0-9]{1,7}|#x[0-9a-fA-F]{1,6});");

    /**
     * Gives the characters back that a label holds as codes, as XML does. The escaping above keeps every code as
     * text, which is right for SQL only: there {@code &lt;} is text the query may need, but a choice with the
     * value {@code &lt;18} would match nothing.
     */
    private static String readCharacterCodes(String label) {
        return CHARACTER_CODE.matcher(label).replaceAll(match ->
                java.util.regex.Matcher.quoteReplacement(character(match.group())));
    }

    private static String character(String code) {
        return switch (code) {
            case "&lt;" -> "<";
            case "&gt;" -> ">";
            case "&amp;" -> "&";
            case "&quot;" -> "\"";
            case "&apos;" -> "'";
            default -> {
                boolean hexadecimal = code.charAt(2) == 'x';
                int number = Integer.parseInt(code.substring(hexadecimal ? 3 : 2, code.length() - 1),
                        hexadecimal ? 16 : 10);
                yield Character.isValidCodePoint(number) && XmlCharacters.isLegalText(Character.toString(number))
                        ? Character.toString(number) : code;
            }
        };
    }

    // The writer still validates character data and escapes XML metacharacters.
    // Literal UTF-8 avoids feeding numeric character references to the legacy reader.
    private static final XmlFormat STORED_FORMAT = XmlFormat.raw().withLiteralSupplementaryCharacters();

    /**
     * The text that is stored, shown in the editor and read again at every run. It holds {@code <}, {@code >} and
     * {@code &} as they are. Labels get codes instead when the plain text would be read as something else, as with
     * {@code <b>x</b>} in a choice or a label that shows {@code &lt;}.
     */
    private static String storedCopy(XmlElement report) throws SAXException, IOException {
        String written = report.toXml(STORED_FORMAT);
        XmlElement copy = XmlUtils.createSecureXmlTreeParser().parse(new StringReader(written)).getRootElement();
        changeLabels(copy, label -> label.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"));
        String plain = UtilXML.unescapeXML(written).trim();
        String coded = UtilXML.unescapeXML(copy.toXml(STORED_FORMAT)).trim();
        return readAgain(plain).equals(readAgain(coded)) ? plain : coded;
    }

    private static String readAgain(String stored) throws IOException {
        try {
            return parseTemplateXml(stored).getRootElement().toXml(STORED_FORMAT);
        } catch (SAXException unreadable) {
            return "";
        }
    }

    /**
     * Validates and saves all reports in the submitted document as one transaction.
     *
     * @param uuid optional template UUID
     * @param templateId the template being edited, or {@code null} when adding templates
     * @param templateXML the parsed report-list document
     * @param loggedInInfo the acting template author
     * @return a success status or a user-facing refusal
     * @throws SecurityException if the caller cannot author templates
     */
    public String addUpdateTemplate(String uuid, String templateId, XmlDocument templateXML, LoggedInInfo loggedInInfo) {
        ReportTemplateAuthoring.require(securityInfoManager, loggedInInfo);
        try {
            List<XmlElement> reports = templateXML.getRootElement().getChildren();
            String requestedUuid = uuid == null || uuid.trim().isEmpty() ? null : uuid;
            if (reports.isEmpty()) {
                return "Error: The upload contains no report templates";
            }
            if (reports.size() > 1 && (templateId != null || requestedUuid != null)) {
                return "Error: An update must contain exactly one report template";
            }
            if (exceedsCharacterLimit(requestedUuid, ReportTemplates.UUID_MAX_LENGTH)) {
                return "Error: The template UUID must be at most " + ReportTemplates.UUID_MAX_LENGTH + " characters";
            }
            List<PreparedTemplate> prepared = new ArrayList<>(reports.size());
            for (XmlElement report : reports) {
                String title = report.getAttributeValue("title");
                if (title == null) {
                    return "Error: Attribute 'title' missing in <report> tag";
                }
                if (exceedsCharacterLimit(title, ReportTemplates.TITLE_MAX_LENGTH)) {
                    return "Error: The report title must be at most " + ReportTemplates.TITLE_MAX_LENGTH + " characters";
                }
                String description = report.getAttributeValue("description");
                if (description == null) {
                    return "Error: Attribute 'description' missing in <report> tag";
                }
                if (exceedsCharacterLimit(report.getChildTextTrim("type"), ReportTemplates.TYPE_MAX_LENGTH)) {
                    return "Error: The report type must be at most " + ReportTemplates.TYPE_MAX_LENGTH + " characters";
                }
                if (exceedsTextCapacity(description)) {
                    return "Error: The report description is too large to store";
                }
                if (exceedsTextCapacity(report.getChildText("query"))) {
                    return "Error: The report query is too large to store";
                }
                String sqlRefusal = ReportTemplateSqlValidator.validateReport(report);
                if (sqlRefusal != null) {
                    return statements(report).stream().anyMatch(ReportManager::holdsXmlOutsideQuotes)
                            ? sqlRefusal + HOW_TO_WRITE_A_QUERY : sqlRefusal;
                }
                String xml = storedCopy(report);
                if (exceedsTextCapacity(xml)) {
                    return "Error: The report template XML is too large to store";
                }
                prepared.add(new PreparedTemplate(report, xml));
            }
            TransactionTemplate transaction = new TransactionTemplate(transactions.get());
            transaction.executeWithoutResult(status -> {
                for (PreparedTemplate template : prepared) {
                    saveTemplate(requestedUuid, templateId, template, loggedInInfo);
                }
            });
        } catch (Exception e) {
            MiscUtils.getLogger().warn("Could not save report template ({})", e.getClass().getSimpleName());
            return "Error: The report template could not be saved";
        }
        return "Saved Successfully";
    }

    /**
     * Saves the reports of an uploaded file, which may be written as standard XML, with {@code &lt;} or CDATA
     * sections. The editor's text and the stored copy are in the raw form instead and never pass through here:
     * there a code is text the query needs, such as {@code replace(last_name, '&lt;', '<')}.
     *
     * @param templateId the template the file replaces, or {@code null} to add templates
     * @param templateXML the content of the file
     * @param loggedInInfo the acting template author
     * @return a success status, which says so when a code was kept as text, or a user-facing refusal
     * @throws SecurityException if the caller cannot author templates
     */
    public String saveUploadedTemplate(String templateId, String templateXML, LoggedInInfo loggedInInfo) {
        ReportTemplateAuthoring.require(securityInfoManager, loggedInInfo);
        XmlDocument document;
        boolean keptCodes = false;
        try {
            document = readXml(templateXML);
            for (XmlElement report : document.getRootElement().getChildren()) {
                keptCodes |= readStandardXml(report);
            }
        } catch (Exception e) {
            MiscUtils.getLogger().warn("Could not parse report template ({})", e.getClass().getSimpleName());
            return "Error: The report template could not be read";
        }
        String result = addUpdateTemplate(null, templateId, document, loggedInInfo);
        return keptCodes && !result.startsWith("Error") ? result + CODES_KEPT_AS_TEXT : result;
    }

    private static final java.util.regex.Pattern XML_SYNTAX =
            java.util.regex.Pattern.compile("&(?:lt|gt|amp|quot|apos|#[0-9a-fA-Fx]++);|<!\\[CDATA\\[");

    /** A quoted part of a statement. A doubled quote inside it reads as two quoted parts side by side. */
    private static final java.util.regex.Pattern QUOTED_SQL =
            java.util.regex.Pattern.compile("'[^']*+'|\"[^\"]*+\"");

    private static final String HOW_TO_WRITE_A_QUERY =
            ". Write the characters <, > and & as they are in a query, not as &lt;, &gt; and &amp;, and without CDATA.";

    private static final String CODES_KEPT_AS_TEXT =
            ". A query contains a code such as &amp; or &lt; inside quotes. It was saved exactly as written."
                    + " If you meant the character itself, edit the template and write the character.";

    /**
     * Turns an uploaded report written as standard XML into the raw form. In a statement, a code or a CDATA
     * section outside quotes is no SQL, so a statement that is refused with them was written as XML. One that
     * is valid as it stands holds them inside quotes only, where the author may mean the code itself; it is
     * left alone. The codes of titles, prompts and choices are read already, as they are in the editor's text.
     *
     * @return whether a statement was left with a code in it
     */
    private static boolean readStandardXml(XmlElement report) {
        if (ReportTemplateSqlValidator.validateReport(report) == null) {
            return statements(report).stream().anyMatch(sql -> XML_SYNTAX.matcher(sql.getText()).find());
        }
        for (XmlElement statement : statements(report)) {
            if (statement.getChildren().isEmpty()) {
                statement.setText(readText(statement.getText()));
            }
        }
        return false;
    }

    /** The meaning of a text by the rules of XML, or the text as it is when it does not follow them. */
    private static String readText(String raw) {
        try {
            XmlElement element = XmlUtils.createSecureXmlTreeParser()
                    .parse(new StringReader("<text>" + raw + "</text>")).getRootElement();
            boolean onlyText = element.getContent().stream()
                    .allMatch(part -> part instanceof XmlText || part instanceof XmlCdata);
            // The stored copy has no way to write a carriage return.
            return onlyText ? element.getText().replaceAll("\r\n?", "\n") : raw;
        } catch (SAXException | IOException notXml) {
            return raw;
        }
    }

    private static boolean holdsXmlOutsideQuotes(XmlElement statement) {
        return XML_SYNTAX.matcher(QUOTED_SQL.matcher(statement.getText()).replaceAll("''")).find();
    }

    /** The elements of a report whose text is run as SQL. */
    private static List<XmlElement> statements(XmlElement report) {
        List<XmlElement> statements = new ArrayList<>(report.getChildren("query")); // NOSONAR javabugs:S2259 - the callers pass an element of the parsed file
        report.getChildren("param").forEach(param -> statements.addAll(param.getChildren("param-query")));
        return statements;
    }

    private static boolean exceedsCharacterLimit(String value, int limit) {
        // The installed utf8mb4 VARCHAR columns count Unicode code points.
        return value != null && value.codePointCount(0, value.length()) > limit;
    }

    private static boolean exceedsTextCapacity(String value) {
        return value != null && Utf8.encodedLength(value) > ReportTemplates.TEMPLATE_TEXT_MAX_BYTES;
    }

    private record PreparedTemplate(XmlElement report, String xml) { }

    private void saveTemplate(String uuid, String templateId, PreparedTemplate template, LoggedInInfo loggedInInfo) {
        XmlElement report = template.report();
        ReportTemplates row = null;
        if (uuid != null) {
            row = dao.findByUuid(uuid);
        } else if (templateId != null) {
            row = dao.find(Integer.parseInt(templateId));
        }
        boolean newTemplate = row == null;
        if (newTemplate) {
            row = new ReportTemplates();
            row.setUuid(uuid == null ? UUID.randomUUID().toString() : uuid);
        }

        int active;
        try {
            active = Integer.parseInt(report.getAttributeValue("active"));
        } catch (NumberFormatException e) {
            active = 1;
        }
        String type = report.getChildTextTrim("type");
        row.setTemplateTitle(report.getAttributeValue("title"));
        row.setTemplateDescription(report.getAttributeValue("description"));
        row.setTemplateSql(report.getChildText("query"));
        row.setTemplateXml(template.xml());
        row.setActive(active);
        row.setType(type == null ? "" : type);
        row.setSequence(Boolean.parseBoolean(report.getAttributeValue("sequence")));

        if (newTemplate) {
            dao.persist(row);
        } else {
            dao.merge(row);
        }
        LogAction.addLogSynchronous(loggedInInfo, "ReportManager.addUpdateTemplate", "id=" + row.getId());
    }

    /**
     * Deletes one template and takes it out of its groups.
     *
     * @param templateid numeric template id
     * @param loggedInInfo the acting user, who must hold {@code _admin} or {@code _admin.reporting} write
     * @return {@code ""} on success, otherwise an {@code "Error:"} message
     * @throws SecurityException if the user lacks {@code _admin} or {@code _admin.reporting} write
     */
    public String deleteTemplate(String templateid, LoggedInInfo loggedInInfo) {
        ReportTemplateAuthoring.require(securityInfoManager, loggedInInfo);
        int id = ConversionUtils.fromIntString(templateid);
        ReportTemplates template = id > 0 ? dao.find(id) : null;
        if (template == null) {
            return "Error: Template not found";
        }
        new TransactionTemplate(transactions.get()).executeWithoutResult(status -> {
            groups.get().deleteByTemplateId(id);
            dao.remove(template.getId());
        });
        LogAction.addLogSynchronous(loggedInInfo, "ReportManager.deleteTemplate", "id=" + template.getId());
        return "";
    }

    public String addTemplate(String uuid, String templateXML, LoggedInInfo loggedInInfo) {
        ReportTemplateAuthoring.require(securityInfoManager, loggedInInfo);
        try {
            XmlDocument templateXMLdoc = readXml(templateXML);
            return addUpdateTemplate(uuid, null, templateXMLdoc, loggedInInfo);
        } catch (SecurityException e) {
            throw e;
        } catch (Exception e) {
            MiscUtils.getLogger().warn("Could not parse report template ({})", e.getClass().getSimpleName());
            return "Error: The report template could not be read";
        }
    }

    public String updateTemplate(String uuid, String templateId, String templateXML, LoggedInInfo loggedInInfo) {
        ReportTemplateAuthoring.require(securityInfoManager, loggedInInfo);
        try {
            XmlDocument templateXMLdoc = readXml(templateXML);
            return addUpdateTemplate(uuid, templateId, templateXMLdoc, loggedInInfo);
        } catch (SecurityException e) {
            throw e;
        } catch (Exception e) {
            MiscUtils.getLogger().warn("Could not parse report template ({})", e.getClass().getSimpleName());
            return "Error: The report template could not be read";
        }
    }

}
