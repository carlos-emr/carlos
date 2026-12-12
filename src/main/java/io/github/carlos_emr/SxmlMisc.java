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


package io.github.carlos_emr;

import java.util.Enumeration;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.logging.log4j.Logger;

import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.phone.PhoneField;
import io.github.carlos_emr.carlos.phone.PhoneFieldKind;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Simple XML manipulation utility class for working with XML-like data structures.
 * 
 * <p>This class provides helper methods for:</p>
 * <ul>
 *   <li>Creating XML strings from HTTP request parameters</li>
 *   <li>Extracting content between XML tags</li>
 *   <li>Replacing or adding XML tag content</li>
 *   <li>HTML entity encoding for XML safety</li>
 *   <li>String replacement operations</li>
 * </ul>
 * 
 * <p><strong>Note:</strong> This is a legacy utility class. For robust XML processing,
 * consider using standard Java XML APIs like DOM, SAX, or StAX, or libraries like
 * JDOM or XOM.</p>
 */
public class SxmlMisc extends Properties {
    private static final Pattern ELEMENT_NAME = Pattern.compile("[a-zA-Z0-9_-]+");
    private static final Logger log = MiscUtils.getLogger();

    /**
     * Creates an XML string from HTTP request parameters that start with a specified prefix.
     * Parameter names must be alphanumeric with underscores or hyphens only.
     * Empty parameter values are skipped.
     * 
     * <p>Example: If request has parameters "field_name=John" and "field_age=25",
     * calling with prefix "field_" produces:</p>
     * <pre>{@code <field_name>John</field_name><field_age>25</field_age>}</pre>
     * 
     * @param req the HTTP servlet request containing parameters
     * @param strPrefix the prefix to filter parameters by
     * @return XML string containing the filtered parameters, with HTML content escaped
     */
    public static String createXmlDataString(HttpServletRequest req, String strPrefix) {
        return createXmlDataString(req, strPrefix, "");
    }

    /**
     * Applies the posted fields to existing XML. Omitted fields and text outside each literal
     * tag pair survive, including text understood only by a clinic's own software.
     */
    public static String createXmlDataString(HttpServletRequest req, String strPrefix, String existing) {
        return createXmlDataString(req, strPrefix, existing, null, false);
    }

    /** Preserve omitted provider XML tags and write only validated changes to contact tags. */
    public static String checkedProviderXml(HttpServletRequest request, String existing,
                                            Map<String, String> changes, boolean asPosted) {
        return createXmlDataString(request, "xml_p", existing, changes, asPosted);
    }

    private static String createXmlDataString(HttpServletRequest req, String strPrefix, String existing,
                                              Map<String, String> changes, boolean asPosted) {
        String xml = existing;
        for (Enumeration<String> names = req.getParameterNames(); names.hasMoreElements(); ) {
            String name = names.nextElement();
            if (!name.startsWith(strPrefix)) {
                continue;
            }
            String typed = req.getParameter(name);
            if (!ELEMENT_NAME.matcher(name).matches()) {
                if (typed == null || typed.isEmpty()) {
                    continue;
                }
                log.error("Invalid XML element name: {}", LogSafe.sanitize(name)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
                continue;
            }
            if (changes != null && phoneTagKind(name) != null) {
                if (asPosted) {
                    xml = replaceXmlText(xml, name, typed);
                } else if (changes.containsKey(name)) {
                    xml = replaceXmlContent(xml, name, changes.get(name));
                }
            } else {
                xml = replaceXmlContent(xml, name, typed);
            }
        }
        return xml;
    }

    /**
     * A missing element can be appended. A partial tag pair or a pair spanning another element
     * cannot be safely edited by position. Preserve any subsequent complete duplicates.
     */
    public static boolean canReplaceXmlText(String xml, String tag) {
        if (xml == null) return true;
        String opening = "<" + tag + ">";
        int start = xml.indexOf(opening);
        int end = xml.indexOf("</" + tag + ">");
        if (start < 0) return end < 0;
        return end >= start + opening.length() && xml.indexOf('<', start + opening.length()) == end;
    }

    /** Splices the first literal tag pair. Unchanged values retain their original XML spelling. */
    public static String replaceXmlContent(String xml, String tag, String typed) {
        return replaceXmlContent(xml, tag, typed, true);
    }

    /** Splice literal element text for a before-image or history row, escaping it without normalizing it. */
    public static String replaceXmlText(String xml, String tag, String text) {
        return replaceXmlContent(xml, tag, text, false);
    }

    private static String replaceXmlContent(String xml, String tag, String typed, boolean assignPhone) {
        if (tag == null || !ELEMENT_NAME.matcher(tag).matches()) {
            throw new IllegalArgumentException("Invalid XML element name");
        }
        if (!canReplaceXmlText(xml, tag)) {
            // Preserve ambiguous text in snapshots and when editing unrelated fields.
            return xml;
        }
        String opening = "<" + tag + ">";
        String closing = "</" + tag + ">";
        int start = xml == null ? -1 : xml.indexOf(opening);
        int textStart = start + opening.length();
        int end = start < 0 ? -1 : xml.indexOf(closing, textStart);
        String current = end < 0 ? null : xml.substring(textStart, end);
        PhoneFieldKind kind = phoneTagKind(tag);
        String assigned = kind == null || !assignPhone ? typed : PhoneColumn.assign(current, typed, kind);
        if (assigned == null || assigned.isEmpty()) {
            if (end < 0) {
                return xml;
            }
            if (kind == null) {
                // As in a newly built document, an empty ordinary field has no tag.
                return xml.substring(0, start) + xml.substring(end + closing.length());
            }
            assigned = "";
        }
        if (assigned.equals(current)) {
            return xml;
        }
        String escaped = replaceHTMLContent(assigned);
        if (end < 0) {
            return (xml == null ? "" : xml) + opening + escaped + closing;
        }
        return escaped.equals(current) ? xml : xml.substring(0, textStart) + escaped + xml.substring(end);
    }

    private static PhoneFieldKind phoneTagKind(String tag) {
        return PhoneFields.find("provider", tag)
                .filter(field -> field.store() == PhoneField.Store.XML_TAG)
                .map(PhoneField::kind).orElse(null);
    }

    /**
     * Creates a data string from indexed HTTP request parameters.
     * Parameters must have the format: prefix + numeric_index (e.g., "data0", "data1").
     * The result is a string where each character corresponds to the parameter at that index.
     * 
     * @param req the HTTP servlet request containing indexed parameters
     * @param strPrefix the prefix for parameter names (e.g., "data" for "data0", "data1", etc.)
     * @param defaultValue the default character to use for empty or space-only parameters
     * @param maxsize the maximum size of the result array
     * @return a string constructed from the indexed parameter values
     */
    public static String createDataString(HttpServletRequest req, String strPrefix, String defaultValue, int maxsize) {
        String temp = null; //default is not null
        //StringBuilder sbContent=new StringBuilder("");
        byte[] abyte = new byte[maxsize];
        int i = 0, n = 0;
        for (Enumeration e = req.getParameterNames(); e.hasMoreElements(); ) {
            temp = e.nextElement().toString();
            if (temp.startsWith(strPrefix)) {
                i = Integer.parseInt(temp.substring(strPrefix.length()));
                abyte[i] = (byte) ((req.getParameter(temp).equals("") || req.getParameter(temp).equals(" ")) ? defaultValue.charAt(0) : req.getParameter(temp).charAt(0));
                n++;
                //sbContent = sbContent.append(req.getParameter(temp).equals("")?defaultValue:req.getParameter(temp));
            }
        }
        //String content=new String(abyte, 0, n);
        //content=sbContent.toString();
        return new String(abyte, 0, n);
    }

    /**
     * Parses an XML string and stores the tag-value pairs as properties.
     * 
     * <p><strong>Note:</strong> This method appears to be incomplete in the current implementation.</p>
     * 
     * @param strXml the XML string to parse
     */
    public void setXmlStringProp(String strXml) {
        //parse strXml
        String name = "", val = null;
        setProperty(name.toUpperCase(), val);
    }

    /**
     * Extracts the content between specified start and end tags from a string.
     * Returns empty string if either tag is not found.
     * 
     * @param str the string to search in
     * @param sTag the start tag (including angle brackets, e.g., "&lt;name&gt;")
     * @param eTag the end tag (including angle brackets, e.g., "&lt;/name&gt;")
     * @return the content between the tags, or empty string if tags not found or str is null
     */
    public static String getXmlContent(String str, String sTag, String eTag) {
        if (str == null) return null;

        int s = str.indexOf(sTag);
        if (s < 0) return "";
        int start = s + sTag.length();
        int e = str.indexOf(eTag, start);
        return e < 0 ? "" : str.substring(start, e);
    }

    /**
     * Extracts the content for a specified XML tag name.
     * Convenience method that automatically adds angle brackets to the tag name.
     * 
     * @param str the string to search in
     * @param sTagValue the tag name without angle brackets (e.g., "name")
     * @return the content between the tags, or empty string if not found
     */
    public static String getXmlContent(String str, String sTagValue) {
        String text = getXmlContent(str, "<" + sTagValue + ">", "</" + sTagValue + ">");
        return phoneTagKind(sTagValue) == null ? text : PhoneColumn.shown(text);
    }

    /**
     * Converts a potentially null string to an empty string for safe display.
     * 
     * @param str the string to check
     * @return empty string if str is null, otherwise the original string
     */
    public static String getReadableString(String str) {
        String val = str == null ? "" : str;
        return val;
    }

    /**
     * Replaces all occurrences of a substring with a new substring.
     * 
     * @param str the original string
     * @param oldstr the substring to replace
     * @param newstr the replacement substring
     * @return the string with all replacements applied
     */
    public static String replaceString(String str, String oldstr, String newstr) {
        int s = str.indexOf(oldstr);
        int stemp = 0;
        while (s >= 0) {
            s = stemp + s;
            str = str.substring(0, s) + newstr + str.substring(s + oldstr.length());
            stemp = s + newstr.length();

            s = str.substring(stemp).indexOf(oldstr);

        }
        return str;
    }

    /**
     * Escapes HTML special characters for safe inclusion in XML content.
     * Replaces &amp;, &gt;, and &lt; with their corresponding HTML entities.
     * 
     * <p><strong>Note:</strong> For better security, consider using
     * {@link org.owasp.encoder.Encode#forXml(String)} instead.</p>
     * 
     * @param str the string to escape
     * @return the escaped string safe for XML content
     */
    public static String replaceHTMLContent(String str) {
        str = SxmlMisc.replaceString(str, "&", "&amp;");
        str = SxmlMisc.replaceString(str, ">", "&gt;");
        str = SxmlMisc.replaceString(str, "<", "&lt;");
//  	str = SxmlMisc.replaceString(str,"'","&apos;");
//  	str = SxmlMisc.replaceString(str,"\"","&quot;");
        return str;
    }

}
