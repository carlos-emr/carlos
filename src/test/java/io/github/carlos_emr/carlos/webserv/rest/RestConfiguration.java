/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.utility.XmlUtils;
import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/** Read the deployed Spring resource, provider and filter registrations without a database. */
public final class RestConfiguration {
    private RestConfiguration() { }

    public static Document load() throws Exception {
        var parser = XmlUtils.createSecureDocumentBuilderFactory();
        parser.setNamespaceAware(true);
        try (var stream = RestConfiguration.class.getResourceAsStream("/applicationContextREST.xml")) {
            return parser.newDocumentBuilder().parse(stream);
        }
    }

    public static Element application(Document document, String id) {
        var beans = document.getElementsByTagName("bean");
        for (int i = 0; i < beans.getLength(); i++) {
            Element bean = (Element) beans.item(i);
            if (id.equals(bean.getAttribute("id")) && RestApplication.class.getName().equals(bean.getAttribute("class"))) return bean;
        }
        throw new AssertionError("Missing REST application " + id);
    }

    public static Element entries(Element application, String list) {
        var arguments = application.getElementsByTagName("constructor-arg");
        for (int i = 0; i < arguments.getLength(); i++) {
            Element arg = (Element) arguments.item(i);
            if (list.equals(arg.getAttribute("name"))) return (Element) arg.getElementsByTagName("list").item(0);
        }
        throw new AssertionError("Missing REST registration list " + list);
    }

    public static List<String> classes(String id, String list) throws Exception {
        var document = load();
        var entries = entries(application(document, id), list);
        var names = new ArrayList<String>();
        for (var child = entries.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (!(child instanceof Element element)) continue;
            if ("ref".equals(element.getTagName())) {
                String ref = element.getAttribute("bean");
                var beans = document.getElementsByTagName("bean");
                for (int j = 0; j < beans.getLength(); j++) {
                    if (ref.equals(((Element) beans.item(j)).getAttribute("id"))) element = (Element) beans.item(j);
                }
            }
            String name = element.getAttribute("class");
            if (name.isBlank()) throw new AssertionError("Unresolved " + list + " registration for " + id);
            names.add(name);
        }
        return names;
    }
}
