/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
import clients.allergy.AllergyWsService;
import clients.booking.BookingWsService;
import clients.demographic.DemographicWsService;
import clients.document.DocumentWsService;
import clients.labupload.LabUploadWsService;
import clients.login.LoginWsService;
import clients.measurement.MeasurementWsService;
import clients.prescription.PrescriptionWsService;
import clients.prevention.PreventionWsService;
import clients.program.ProgramWsService;
import clients.provider.ProviderWsService;
import clients.schedule.ScheduleWsService;
import clients.systeminfo.SystemInfoWsService;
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
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Supplier;

/** An independent JAX-WS consumer using only the generated ports and the synthetic test account. */
public final class ClientProbe {
    /** Bind each generated accessor at compile time, including both WSDL constructors. */
    private record Contract(Class<?> type, Function<URL, ?> open) {
        static <S, P> Contract of(Class<P> type, Supplier<S> frozen, Function<URL, S> live, Function<S, P> port) {
            return new Contract(type, url -> port.apply(url == null ? frozen.get() : live.apply(url)));
        }
    }

    private static final List<Contract> CONTRACTS = List.of(
            Contract.of(clients.allergy.AllergyWs.class, AllergyWsService::new,
                    AllergyWsService::new, AllergyWsService::getAllergyWsPort),
            Contract.of(clients.booking.BookingWs.class, BookingWsService::new,
                    BookingWsService::new, BookingWsService::getBookingWsPort),
            Contract.of(clients.demographic.DemographicWs.class, DemographicWsService::new,
                    DemographicWsService::new, DemographicWsService::getDemographicWsPort),
            Contract.of(clients.document.DocumentWs.class, DocumentWsService::new,
                    DocumentWsService::new, DocumentWsService::getDocumentWsPort),
            Contract.of(clients.labupload.LabUploadWs.class, LabUploadWsService::new,
                    LabUploadWsService::new, LabUploadWsService::getLabUploadWsPort),
            Contract.of(clients.login.LoginWs.class, LoginWsService::new,
                    LoginWsService::new, LoginWsService::getLoginWsPort),
            Contract.of(clients.measurement.MeasurementWs.class, MeasurementWsService::new,
                    MeasurementWsService::new, MeasurementWsService::getMeasurementWsPort),
            Contract.of(clients.prescription.PrescriptionWs.class, PrescriptionWsService::new,
                    PrescriptionWsService::new, PrescriptionWsService::getPrescriptionWsPort),
            Contract.of(clients.prevention.PreventionWs.class, PreventionWsService::new,
                    PreventionWsService::new, PreventionWsService::getPreventionWsPort),
            Contract.of(clients.program.ProgramWs.class, ProgramWsService::new,
                    ProgramWsService::new, ProgramWsService::getProgramWsPort),
            Contract.of(clients.provider.ProviderWs.class, ProviderWsService::new,
                    ProviderWsService::new, ProviderWsService::getProviderWsPort),
            Contract.of(clients.schedule.ScheduleWs.class, ScheduleWsService::new,
                    ScheduleWsService::new, ScheduleWsService::getScheduleWsPort),
            Contract.of(clients.systeminfo.SystemInfoWs.class, SystemInfoWsService::new,
                    SystemInfoWsService::new, SystemInfoWsService::getSystemInfoWsPort));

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
        int serverPort = Integer.parseInt(System.getenv("METRO_CLIENT_PORT"));
        if (serverPort < 1 || serverPort > 65535) throw new IllegalArgumentException("Invalid loopback port");
        String authority = "http://127.0.0.1:" + serverPort;
        boolean live = switch (System.getenv().getOrDefault("METRO_CLIENT_MODE", "")) {
            case "frozen" -> false;
            case "live" -> true;
            default -> throw new IllegalArgumentException("Expected frozen or live client mode");
        };
        var calls = new TreeMap<String, Call>();
        LoginWs login = null;
        for (Contract contract : CONTRACTS) {
            String name = contract.type().getSimpleName().replaceFirst("Ws$", "");
            String endpoint = authority + "/carlos/ws/" + name + "Service";
            Object port = contract.open().apply(live ? URI.create(endpoint + "?wsdl").toURL() : null);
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
            for (Method method : contract.type().getDeclaredMethods()) {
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
