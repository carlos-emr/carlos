/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import org.apache.cxf.binding.soap.SOAPBindingUtil;
import org.apache.cxf.binding.soap.wsdl.extensions.SoapHeaderFault;

import javax.wsdl.BindingInput;
import javax.wsdl.extensions.soap.SOAPHeader;
import javax.wsdl.extensions.soap12.SOAP12Header;
import javax.wsdl.factory.WSDLFactory;
import javax.xml.namespace.QName;
import java.io.File;
import java.lang.classfile.ClassFile;
import java.lang.classfile.constantpool.FieldRefEntry;
import java.lang.classfile.constantpool.MemberRefEntry;
import java.lang.classfile.constantpool.Utf8Entry;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarFile;
import java.util.regex.Pattern;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

/** Check the actual WAR consumers, including the SOAP interfaces CXF reaches via reflection. */
public final class ProviderLinkage {
    private static final String API = "javax/wsdl/";
    private static final String ADAPTER = "org/apache/cxf/binding/soap/wsdl/extensions/";
    private static final Pattern TYPE = Pattern.compile("javax[/.]wsdl[/.](?:[a-z0-9_]+[/.])*[A-Z][a-zA-Z0-9_$]*");
    private static final ClassLoader LOADER = ProviderLinkage.class.getClassLoader();
    private final Set<Path> apiProviders = new HashSet<>();
    private final Set<String> ibmClasses = new HashSet<>();
    private final Set<String> types = new TreeSet<>();
    private final Set<String> references = new HashSet<>();
    private final Set<Method> forwarded = new HashSet<>();

    /**
     * Check the selected API against the CXF and WSS4J jars on this JVM's classpath.
     * @param args --control requires the IBM provider and --trial requires its absence
     * @throws Exception if a classpath entry or referenced API member cannot be resolved
     */
    public static void main(String[] args) throws Exception {
        if (args.length != 1 || !Set.of("--trial", "--control").contains(args[0])) {
            throw new IllegalArgumentException("Expected --control or --trial");
        }
        var check = new ProviderLinkage();
        // The launcher has expanded the WAR wildcard. Include test and provided
        // dependencies as well, so neither can silently supply a second API.
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            check.scan(Path.of(entry).toRealPath());
        }
        assertThat(check.apiProviders).as("JSR 110 API providers").hasSize(1);
        if (args[0].equals("--trial")) {
            assertThat(check.ibmClasses).as("IBM provider classes on trial path").isEmpty();
        } else {
            assertThat(check.ibmClasses).as("reference provider").isNotEmpty();
        }
        check.verify();
    }

    private void scan(Path file) throws Exception {
        if (Files.isDirectory(file)) {
            try (var paths = Files.walk(file)) {
                for (var path : paths.filter(p -> p.toString().endsWith(".class")).toList()) {
                    inventory(file, file.relativize(path).toString());
                }
            }
            return;
        }
        try (var jar = new JarFile(file.toFile())) {
            for (var entry : jar.stream().filter(e -> e.getName().endsWith(".class")).toList()) {
                String name = entry.getName();
                inventory(file, name);
                if (!name.startsWith("org/apache/cxf/") && !name.startsWith("org/apache/wss4j/")) continue;
                try (var in = jar.getInputStream(entry)) {
                    var model = ClassFile.of().parse(in.readAllBytes());
                    for (var symbol : model.constantPool()) {
                        if (symbol instanceof Utf8Entry text) {
                            var matcher = TYPE.matcher(text.stringValue());
                            while (matcher.find()) load(matcher.group());
                        }
                        if (symbol instanceof MemberRefEntry member) resolve(member);
                    }
                    for (var parent : model.interfaces()) {
                        if (parent.asInternalName().startsWith(API) && !model.flags().has(java.lang.reflect.AccessFlag.ABSTRACT)) {
                            Class<?> callback = load(model.thisClass().asInternalName());
                            for (var method : load(parent.asInternalName()).getMethods()) {
                                var implementation = callback.getMethod(method.getName(), method.getParameterTypes());
                                assertThat(Modifier.isAbstract(implementation.getModifiers())).as(method.toString()).isFalse();
                            }
                        }
                    }
                }
            }
        }
    }

    private void inventory(Path file, String name) {
        if (name.startsWith("META-INF/versions/")) name = name.replaceFirst("^META-INF/versions/[0-9]+/", "");
        if (name.startsWith("com/ibm/wsdl/")) ibmClasses.add(name);
        if (name.startsWith(API)) {
            apiProviders.add(file);
            types.add(name.substring(0, name.length() - 6));
        }
    }

    private static Class<?> load(String name) throws ClassNotFoundException {
        return Class.forName(name.replace('/', '.'), false, LOADER);
    }

    private void resolve(MemberRefEntry member) throws Exception {
        var owner = member.owner().asInternalName();
        if (!owner.startsWith(API) && !owner.startsWith(ADAPTER)) return;
        var name = member.name().stringValue();
        var descriptor = member.type().stringValue();
        if (!references.add(owner + "." + name + descriptor)) return;
        var type = load(owner);
        if (member instanceof FieldRefEntry) {
            assertThat(type.getField(name).getType().descriptorString()).isEqualTo(descriptor);
        } else {
            var signature = MethodType.fromMethodDescriptorString(descriptor, LOADER);
            if (name.equals("<init>")) {
                type.getConstructor(signature.parameterArray());
                return;
            }
            var method = type.getMethod(name, signature.parameterArray());
            assertThat(method.getReturnType()).as(method.toString()).isEqualTo(signature.returnType());
            if (owner.startsWith(ADAPTER)) forwarded.add(method);
        }
    }

    private void verify() throws Exception {
        var surface = new TreeSet<String>();
        int count = 0;
        for (String type : types) {
            Class<?> api = load(type);
            if (!Modifier.isPublic(api.getModifiers())) continue;
            count++;
            surface.add(type);
            for (var method : api.getDeclaredMethods()) {
                if (Modifier.isPublic(method.getModifiers())) {
                    surface.add(type + "." + method.getName() + MethodType.methodType(
                            method.getReturnType(), method.getParameterTypes()).descriptorString());
                }
            }
            for (var field : api.getDeclaredFields()) {
                if (Modifier.isPublic(field.getModifiers())) surface.add(type + "." + field.getName() + field.getType().descriptorString());
            }
            for (var constructor : api.getConstructors()) {
                surface.add(type + MethodType.methodType(void.class, constructor.getParameterTypes()).descriptorString());
            }
        }
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(String.join("\n", surface).getBytes(UTF_8)));
        System.out.printf("JSR 110 linkage: %d public types, %d member references, %d proxy methods, %s%n",
                count, references.size(), forwarded.size(), digest);
        assertThat(count).isEqualTo(59);
        assertThat(digest).as("public API surface").isEqualTo(
                "a61d6e8a2e1804efc5dd6ba4988b8f62ac0c4d780f453d8ba236a5b648156eab");
        assertThat(references.size()).as("CXF and WSS4J linkage coverage").isGreaterThanOrEqualTo(267);
        assertThat(forwarded.size()).as("reflective SOAP calls").isGreaterThanOrEqualTo(24);
        checkAdapters(false);
        checkAdapters(true);
    }

    private void checkAdapters(boolean soap12) throws Exception {
        var registry = WSDLFactory.newInstance().newPopulatedExtensionRegistry();
        var header = soap12 ? SOAP12Header.class : SOAPHeader.class;
        var name = new QName("http://schemas.xmlsoap.org/wsdl/" + (soap12 ? "soap12/" : "soap/"), "headerfault");
        Object[] proxies = {
                SOAPBindingUtil.createSoapAddress(registry, soap12),
                SOAPBindingUtil.createSoapBinding(registry, soap12),
                SOAPBindingUtil.createSoapBody(registry, BindingInput.class, soap12),
                SOAPBindingUtil.createSoapFault(registry, soap12),
                SOAPBindingUtil.createSoapHeader(registry, BindingInput.class, soap12),
                SOAPBindingUtil.getProxy(SoapHeaderFault.class, registry.createExtension(header, name)),
                SOAPBindingUtil.createSoapOperation(registry, soap12)
        };
        for (var method : forwarded) {
            boolean found = false;
            for (var proxy : proxies) {
                if (!method.getDeclaringClass().isInstance(proxy)) continue;
                method.invoke(proxy, new Object[method.getParameterCount()]);
                found = true;
            }
            assertThat(found).as(method.toString()).isTrue();
        }
    }
}
