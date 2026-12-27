/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import javax.wsdl.Definition;
import javax.wsdl.extensions.ExtensionRegistry;
import javax.wsdl.factory.WSDLFactory;
import javax.wsdl.xml.WSDLReader;
import javax.wsdl.xml.WSDLWriter;
import javax.xml.namespace.QName;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Selected only in the isolated JVM through the existing JSR 110 factory property. */
public final class EasyWsdlFactory extends WSDLFactory {
    static final Set<QName> loaded = ConcurrentHashMap.newKeySet();
    static final Set<QName> written = ConcurrentHashMap.newKeySet();

    @Override public Definition newDefinition() { return new ContractModel.Contract(SoapExtensions.registry()); }
    @Override public ExtensionRegistry newPopulatedExtensionRegistry() { return SoapExtensions.registry(); }
    @Override public WSDLReader newWSDLReader() { return new EasyWsdlReader(); }
    @Override public WSDLWriter newWSDLWriter() { return new EasyWsdlWriter(); }
}
