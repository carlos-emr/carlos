/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.mcedt;

import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import javax.xml.datatype.DatatypeFactory;

import ca.ontario.health.edt.CommonResult;
import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.DetailData;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.TypeListData;
import ca.ontario.health.edt.TypeListResult;
import io.github.carlos_emr.carlos.integration.mcedt.mailbox.AutomaticDownloadViewModel;
import io.github.carlos_emr.carlos.integration.mcedt.mailbox.AutomaticUploadViewModel;
import io.github.carlos_emr.carlos.integration.mcedt.mailbox.MailboxViewModel;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Unit tests for the immutable MCEDT mailbox view models. */
@Tag("unit")
@Tag("mcedt")
class McedtViewModelsUnitTest {

    @Test
    void shouldCopyDefensiveDatesAndBuildTypeOptions_forMailboxNestedRecords() throws Exception {
        var result = new CommonResult();
        result.setCode("IEDTS0001");
        result.setMsg("FAKE ok");
        var data = new DetailData();
        data.setResourceID(BigInteger.valueOf(77));
        data.setResourceType("CL");
        data.setDescription("FAKE file");
        data.setStatus(ResourceStatus.UPLOADED);
        data.setCreateTimestamp(DatatypeFactory.newInstance().newXMLGregorianCalendar("2026-08-07T16:34:56Z"));
        data.setModifyTimestamp(DatatypeFactory.newInstance().newXMLGregorianCalendar("2026-08-08T10:11:12Z"));
        data.setResult(result);
        var detail = new Detail();
        detail.setResultSize(BigInteger.ONE);
        detail.getData().add(null);
        detail.getData().add(data);

        assertThat(MailboxViewModel.DetailItem.itemsOf(null)).isEmpty();
        assertThat(MailboxViewModel.DetailItem.itemsOf(detail)).singleElement().satisfies(item -> {
            assertThat(item.resourceId()).isEqualTo("77");
            assertThat(item.resultCode()).isEqualTo("IEDTS0001");
            assertThat(item.resultMessage()).isEqualTo("FAKE ok");
            Date created = item.created();
            long createdMillis = created.getTime();
            created.setTime(0L);
            assertThat(item.created().getTime()).isEqualTo(createdMillis);
            Date modified = item.modified();
            long modifiedMillis = modified.getTime();
            modified.setTime(0L);
            assertThat(item.modified().getTime()).isEqualTo(modifiedMillis);
        });

        Date createdInput = new Date(1_700_000_000_000L);
        Date modifiedInput = new Date(1_700_000_100_000L);
        var copied = new MailboxViewModel.DetailItem(
                "78", createdInput, "FAKE copied", "CL", modifiedInput, "OK", "FAKE", "UPLOADED");
        createdInput.setTime(0L);
        modifiedInput.setTime(0L);
        assertThat(copied.created().getTime()).isEqualTo(1_700_000_000_000L);
        assertThat(copied.modified().getTime()).isEqualTo(1_700_000_100_000L);

        var type = new TypeListData();
        type.setResourceType("CL");
        type.setDescriptionEn("Claims");
        var types = new TypeListResult();
        types.getData().add(type);
        MailboxViewModel sent = MailboxViewModel.sent(List.of("000123"), null, types, ResourceStatus.values(), detail);
        assertThat(sent.sent().resourceTypes()).containsExactly(
                new MailboxViewModel.TypeOption("CL", "", "Claims"));
        assertThat(sent.sent().details()).hasSize(1);
    }

    @Test
    void shouldClassifyOutboxFilesAndHandleEmptyServiceIds_inMailboxViewModel(@TempDir Path dir) throws Exception {
        Path claim = Files.writeString(dir.resolve("HA1234.001"), "FAKE");
        Path obec = Files.writeString(dir.resolve("OBEC1234.TXT"), "FAKE");

        MailboxViewModel menu = MailboxViewModel.menu(List.of());
        assertThat(menu.tab()).isEqualTo("first");
        assertThat(menu.defaultServiceId()).isEmpty();

        MailboxViewModel upload = MailboxViewModel.upload(List.of("000123", "000456"), List.of(claim.toFile(), obec.toFile()));
        assertThat(upload.tab()).isEqualTo("upload");
        assertThat(upload.defaultServiceId()).isEqualTo("000123");
        assertThat(upload.uploadFiles()).extracting(MailboxViewModel.UploadFileRow::defaultType)
                .containsExactly("CL", "OB");
    }

    @Test
    void shouldReturnEmptySnapshots_whenAutomaticModelsAreNull() {
        AutomaticDownloadViewModel download = AutomaticDownloadViewModel.of(null);
        assertThat(download.files()).isEmpty();
        assertThat(download.fetched()).isZero();
        assertThat(download.remaining()).isZero();
        assertThat(download.inProgress()).isFalse();

        AutomaticUploadViewModel upload = AutomaticUploadViewModel.of(null);
        assertThat(upload.files()).isEmpty();
        assertThat(upload.finished()).isFalse();
        assertThat(upload.nextAction()).isNull();
    }
}
