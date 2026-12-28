/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.model;

import io.github.carlos_emr.carlos.commn.model.converter.*;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import java.util.Locale;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@Tag("unit")
class ConverterContractUnitTest {
    @Test
    void shouldRecognizeOnlyExactNames_whenReadingLegacyColumns() {
        check(new AppointmentBookingSourceConverter(), Appointment.BookingSource.class, null);
        check(new ClientLinkTypeConverter(), ClientLink.Type.class, null);
        check(new DigitalSignatureModuleTypeConverter(), ModuleType.class, null);
        check(new EmailAttachmentDocumentTypeConverter(), DocumentType.class, null);
        check(new EmailConfigTypeConverter(), EmailConfig.EmailType.class, null);
        check(new EmailConfigProviderConverter(), EmailConfig.EmailProvider.class, null);
        check(new EmailLogStatusConverter(), EmailLog.EmailStatus.class, null);
        check(new EmailLogChartDisplayOptionConverter(), EmailLog.ChartDisplayOption.class, null);
        check(new EmailLogTransactionTypeConverter(), EmailLog.TransactionType.class, null);
        check(new FaxConfigProviderTypeConverter(), FaxConfig.ProviderType.class, FaxConfig.ProviderType.MIDDLEWARE);
        check(new FaxJobStatusConverter(), FaxJob.STATUS.class, null);
        check(new HnrDataValidationTypeConverter(), HnrDataValidation.Type.class, null);
        check(new TicklerPriorityConverter(), Tickler.PRIORITY.class, Tickler.PRIORITY.Normal);
        check(new TicklerStatusConverter(), Tickler.STATUS.class, Tickler.STATUS.A);
    }

    private static <E extends Enum<E>> void check(NullSafeEnumConverter<E> converter, Class<E> type, E fallback) {
        assertNull(converter.convertToDatabaseColumn(null));
        for (String legacy : new String[]{null, "", " \t", "FAKE_UNKNOWN"}) {
            assertEquals(fallback, converter.convertToEntityAttribute(legacy), type.getName());
        }
        for (E value : type.getEnumConstants()) {
            String name = value.name();
            assertEquals(name, converter.convertToDatabaseColumn(value));
            assertEquals(value, converter.convertToEntityAttribute(name));
            assertEquals(fallback, converter.convertToEntityAttribute(" " + name));
            assertEquals(fallback, converter.convertToEntityAttribute(name + " "));
            String lower = name.toLowerCase(Locale.ROOT);
            assertEquals(fallback, converter.convertToEntityAttribute(
                    name.equals(lower) ? name.toUpperCase(Locale.ROOT) : lower));
        }
    }
}
