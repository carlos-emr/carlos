/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.ExportMeasurementType;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The text a measurement type definition is exported as; it uses nothing the XML tree added, so
 * the same test runs on the tree that came before it.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("measurement")
class ExportMeasurementTypeTextUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldWriteIndentedDefinition_whenTypeAndRuleAreKnown() {
        var validations = createAndRegisterMock(ValidationsDao.class);
        var rule = new Validations();
        rule.setName("FAKE full rule");
        rule.setMaxValue(300.0);
        rule.setMinValue(0.0);
        rule.setMaxLength(12);
        rule.setMinLength(1);
        rule.setRegularExp("^[0-9]+$");
        rule.setNumeric(true);
        rule.setDate(false);
        when(validations.findByName("FAKE full rule")).thenReturn(List.of(rule));
        var type = new EctMeasurementTypesBean();
        type.setType("FAKEM");
        type.setTypeDesc("FAKE measurement & description");
        type.setTypeDisplayName("FAKE <display> name");
        type.setMeasuringInstrc("FAKE instruction");
        type.setValidationName("FAKE full rule");

        assertThat(new ExportMeasurementType(validations).export(type)).isEqualTo(
                "<measurement type=\"FAKEM\" typeDesc=\"FAKE measurement &amp; description\" typeDisplayName=\"FAKE &lt;display&gt; name\" measuringInstrc=\"FAKE instruction\">" + "\r\n"
                + "  <validationRule name=\"FAKE full rule\" maxValue=\"300.0\" minValue=\"0.0\" isDate=\"false\" isNumeric=\"true\" regularExp=\"^[0-9]+$\" maxLength=\"12\" minLength=\"1\" />" + "\r\n"
                + "</measurement>");
    }
}
