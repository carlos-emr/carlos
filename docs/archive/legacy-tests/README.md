# Archived REST web service tests

The `webserv/` directory contains three JUnit 4 test classes and their base class.
The functional tests require a running CARLOS instance and the
`test.webserv.rest.enabled=true` property. They were archived during the JUnit 5
migration and are outside the Maven test suite.

To bring a scenario back into the build, port it to the
[current test framework](../../test/README.md) under `src/test/java/`.
`DemographicConverterTest` is a candidate for a standalone unit test.
