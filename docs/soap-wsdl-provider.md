<!-- SPDX-License-Identifier: CC-BY-4.0 -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# SOAP provider and release checks

[CARLOS](soap-metro-comparison.md) uses Spring MVC for SOAP, REST and OAuth. The SOAP servlet publishes the checked-in WSDLs and binds their operations to the existing Spring service beans. The Ontario clients use HTTPS and the existing SOAP and WS-Security contracts.

Maven Enforcer rejects CXF, wsdl4j, the legacy javax.wsdl API, Jersey, HK2, `jakarta.ws.rs`, `jackson-jakarta-rs` and `org.glassfish.ha:*`. The release build checks the dependency lock and trusted Maven checksums. [The WAR check](../scripts/ci/check_service_war.py) looks inside packaged libraries, including renamed JARs and multi-release classes. It requires Spring MVC and rejects Metro JAX-WS, CXF, wsdl4j, GlassFish HA, Jersey, HK2, JAX-RS and Jackson’s Jakarta RS providers. It also rejects the 12 historical Ontario contract files and the [test fixtures for MCEDT and HCV](soap-metro-comparison.md#testing-mcedt-and-hcv) in the WAR or its libraries.

[The provider inventory](../scripts/ci/wsdl/providers.py) checks the test and release classpaths independently. Both must have a single Spring MVC `DispatcherServlet` provider. The test classpath includes one Metro JAX-WS provider for reference clients and for regenerating the annotated service model to compare with the published WSDLs. The WAR and the packaged replay server run without Metro. Only the separate generated-client process uses Metro during replay.

Debian packaging runs this check on the selected WAR before unpacking it, including a prebuilt `CARLOS_WAR` after its build identity has been stamped.

The WAR check also requires one Aalto provider for each StAX factory and one StAX2 API. It rejects Woodstox implementation libraries, repackaged `com/ctc/wstx/` classes and stale service registrations. The [XML provider probe](../scripts/ci/wsdl/io/github/carlos_emr/carlos/ci/XmlProviders.java) runs in separate JVMs for the test and exploded WAR classpaths. It checks the actual factories, native StAX2 raw output and the `java.xml` reader behind the [bounded REST and SOAP input path](cds-xml-providers.md).

Run the full gate with `bash scripts/ci/wsdl/run.sh`. To inspect a built WAR and compiled tests independently, use the following commands from the checkout root.

```bash
war=(target/*.war)
test "${#war[@]}" -eq 1
python3 -B scripts/ci/check_service_war.py "${war[0]}"
mvn -B -ntp dependency:build-classpath -DincludeScope=test -Dmdep.outputFile=target/wsdl-test.cp
python3 -B scripts/ci/wsdl/providers.py target/wsdl-test.cp "${war[0]%.war}/WEB-INF"
```

The installed-package smoke check repeats the provider inventory and XML probe using the deployed CARLOS classes, application libraries and Tomcat libraries. It then fetches all 13 WSDLs directly from the disposable Tomcat instance. It checks the advertised address and compares the XML against the published files. The [compatibility guide](soap-metro-comparison.md) describes HTTP replay, generated clients, schema checks and the limits of offline Ontario testing.
