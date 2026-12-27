/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
import clients.login.LoginWs;
import clients.login.NotAuthorisedException_Exception;
import jakarta.jws.WebMethod;
import jakarta.xml.soap.SOAPException;
import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.ProtocolException;
import jakarta.xml.ws.handler.MessageContext;
import jakarta.xml.ws.handler.soap.SOAPHandler;
import jakarta.xml.ws.handler.soap.SOAPMessageContext;

import javax.xml.namespace.QName;
import java.lang.reflect.Method;
import java.net.URI;
import java.net.URL;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/** An independent JAX-WS consumer using only the generated ports and the synthetic test account. */
public final class ClientProbe {
    private record Call(Object port, Method method) {
        void check(String operation) throws Exception {
            // Populate required primitive arguments. Leave optional fields absent as in the wire fixtures.
            Object[] arguments = Arrays.stream(method.getParameterTypes())
                    .map(type -> type == int.class ? (Object) 1 : type == boolean.class ? Boolean.TRUE : null)
                    .toArray();
            Object actual = method.invoke(port, arguments);
            Object expected = switch (operation) {
                case "SystemInfoService.getMaxListReturnSize", "SystemInfoService.getServerTimeGmtOffset" -> 1;
                case "SystemInfoService.isAlive" -> "alive";
                default -> method.getReturnType() == List.class ? List.of() : null;
            };
            if (!Objects.equals(expected, actual)) throw new AssertionError("Unexpected result for " + operation);
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2 || !args[0].matches("http://127[.]0[.]0[.]1:[1-9][0-9]{0,4}")) throw new IllegalArgumentException("Loopback only");
        boolean live = switch (args[1]) {
            case "frozen" -> false;
            case "live" -> true;
            default -> throw new IllegalArgumentException("Expected frozen or live client mode");
        };
        var calls = new TreeMap<String, Call>();
        LoginWs login = null;
        for (String name : List.of("Allergy", "Booking", "Demographic", "Document", "LabUpload", "Login",
                "Measurement", "Prescription", "Prevention", "Program", "Provider", "Schedule", "SystemInfo")) {
            String stub = "clients." + name.toLowerCase(Locale.ROOT) + "." + name + "Ws";
            String endpoint = args[0] + "/carlos/ws/" + name + "Service";
            var serviceClass = Class.forName(stub + "Service");
            Object service = live
                    ? serviceClass.getConstructor(URL.class).newInstance(URI.create(endpoint + "?wsdl").toURL())
                    : serviceClass.getConstructor().newInstance();
            Object port = service.getClass().getMethod("get" + name + "WsPort").invoke(service);
            var binding = (BindingProvider) port;
            if (live) {
                // A consumer resolving the server's metadata must be able to use its advertised address.
                if (!endpoint.equals(binding.getRequestContext().get(BindingProvider.ENDPOINT_ADDRESS_PROPERTY))) {
                    throw new AssertionError("Wrong endpoint in live WSDL for " + name);
                }
            } else {
                binding.getRequestContext().put(BindingProvider.ENDPOINT_ADDRESS_PROPERTY, endpoint);
            }
            if (port instanceof LoginWs client) login = client;
            else if (!name.equals("SystemInfo")) binding.getBinding().setHandlerChain(List.of(new Token()));
            for (Method method : Class.forName(stub).getDeclaredMethods()) {
                String operation = method.getAnnotation(WebMethod.class).operationName();
                String key = name + "Service." + (operation.isEmpty() ? method.getName() : operation);
                if (calls.put(key, new Call(port, method)) != null) throw new AssertionError("Duplicate " + key);
            }
        }
        if (calls.size() != 76 || login == null) throw new AssertionError("Incomplete generated port coverage");
        for (var entry : calls.entrySet()) entry.getValue().check(entry.getKey());
        for (int version : List.of(1, 2)) {
            try {
                if (version == 1) login.login("declared-fault", null);
                else login.login2("declared-fault", null);
                throw new AssertionError("Missing declared login fault");
            } catch (NotAuthorisedException_Exception fault) {
                if (!"Invalid Username/Password".equals(fault.getMessage()) || fault.getFaultInfo() == null
                        || fault.getFaultInfo().getMessage() != null) {
                    throw new AssertionError("Changed declared login fault " + version, fault);
                }
            }
        }
    }

    private static final class Token implements SOAPHandler<SOAPMessageContext> {
        private static final String BASE = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-";
        @Override public boolean handleMessage(SOAPMessageContext context) {
            if (Boolean.TRUE.equals(context.get(MessageContext.MESSAGE_OUTBOUND_PROPERTY))) {
                try {
                    var envelope = context.getMessage().getSOAPPart().getEnvelope();
                    var header = envelope.getHeader() == null ? envelope.addHeader() : envelope.getHeader();
                    var token = header.addHeaderElement(new QName(BASE + "wssecurity-secext-1.0.xsd", "Security", "w"))
                            .addChildElement("UsernameToken", "w");
                    token.addChildElement("Username", "w").addTextNode("42");
                    token.addChildElement("Password", "w").addAttribute(new QName("Type"),
                            BASE + "username-token-profile-1.0#PasswordText").addTextNode("fixture-only");
                } catch (SOAPException failure) {
                    throw new ProtocolException(failure);
                }
            }
            return true;
        }
        @Override public Set<QName> getHeaders() { return Set.of(); }
        @Override public boolean handleFault(SOAPMessageContext context) { return true; }
        @Override public void close(MessageContext context) { }
    }
}
