/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * An archive row keeps the stored text of a value that has not changed since it was read. A value that
 * was changed but not written yet must be archived as it is now, not as the text read earlier.
 */
@Tag("unit")
class ArchivedValueUnitTest {
    @Test
    void shouldArchiveTheNewTicklerStatusAndPriority_beforeTheyAreWritten() {
        var tickler = new Tickler();
        tickler.setStatus(Tickler.STATUS.C);
        tickler.setPriority(Tickler.PRIORITY.High);

        assertThat(tickler.statusForArchive()).isEqualTo("C");
        assertThat(tickler.priorityForArchive()).isEqualTo("High");
    }

    @Test
    void shouldArchiveTheNewBookingSource_beforeItIsWritten() {
        var appointment = new Appointment();
        appointment.setBookingSource(Appointment.BookingSource.OSCAR);

        assertThat(appointment.bookingSourceForArchive()).isEqualTo("OSCAR");
    }

    @Test
    void shouldArchiveTheNewHiddenFlag_beforeItIsWritten() {
        var extension = new DemographicExt();
        extension.setHidden(true);

        assertThat(extension.hiddenForArchive()).isEqualTo("1");
        assertThat(new DemographicExtArchive(extension).isHidden()).isTrue();
    }
}
