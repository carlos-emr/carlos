/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import jakarta.xml.bind.annotation.adapters.CollapsedStringAdapter;
import java.util.Set;
import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.AttributesImpl;
import org.xml.sax.helpers.XMLFilterImpl;

/**
 * Applies the HRM 1.1.2 xs:token whitespace rule to enum values before JAXB looks them up.
 * XJC already adapts string-valued tokens. Only cds:Media is a code, while cds_dt:Media
 * carries the binary report.
 */
public final class HrmTokenFilter extends XMLFilterImpl {

    private static final Set<String> REPORT_CODES = Set.of(
            "Gender", "PreferredPhone", "PreferredOfficialLanguage", "Media", "Format", "Class");
    private static final Set<String> NAME_CODES = Set.of("NamePrefix", "PartType", "PartQualifier");

    private enum State { PASS_THROUGH, LEADING, WORD, GAP }

    private State state = State.PASS_THROUGH;

    /**
     * @param parent namespace-aware, hardened HRM reader, optionally with media spooling
     */
    public HrmTokenFilter(XMLReader parent) {
        super(parent);
    }

    @Override
    public void startElement(String uri, String localName, String qName, Attributes attributes) throws SAXException {
        boolean token = ("cds".equals(uri) && REPORT_CODES.contains(localName))
                || ("cds_dt".equals(uri) && NAME_CODES.contains(localName));
        state = token ? State.LEADING : State.PASS_THROUGH;

        Attributes normalized = attributes;
        if ("cds".equals(uri) && "PhoneNumber".equals(localName)) {
            normalized = collapseAttribute(attributes, "phoneNumberType");
        } else if ("cds_dt".equals(uri) && ("LegalName".equals(localName) || "OtherNames".equals(localName))) {
            normalized = collapseAttribute(attributes, "namePurpose");
        }
        super.startElement(uri, localName, qName, normalized);
    }

    private static Attributes collapseAttribute(Attributes attributes, String name) {
        int index = attributes.getIndex("", name);
        if (index < 0) {
            return attributes;
        }
        AttributesImpl copy = new AttributesImpl(attributes);
        copy.setValue(index, new CollapsedStringAdapter().unmarshal(attributes.getValue(index)));
        return copy;
    }

    @Override
    public void characters(char[] ch, int start, int length) throws SAXException {
        if (state == State.PASS_THROUGH) {
            super.characters(ch, start, length);
            return;
        }

        // SAX may split a word or a whitespace run anywhere. Defer the separating space
        // until the next word, even if it starts in a later callback.
        char[] output = new char[length + 1];
        int count = 0;
        for (int i = start; i < start + length; i++) {
            char c = ch[i];
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n') {
                if (state == State.WORD) {
                    state = State.GAP;
                }
            } else {
                if (state == State.GAP) {
                    output[count++] = ' ';
                }
                output[count++] = c;
                state = State.WORD;
            }
        }
        if (count > 0) {
            super.characters(output, 0, count);
        }
    }

    @Override
    public void endElement(String uri, String localName, String qName) throws SAXException {
        // All token enums have simple content.
        state = State.PASS_THROUGH;
        super.endElement(uri, localName, qName);
    }
}
