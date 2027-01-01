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
import java.util.Set;
import javax.xml.datatype.DatatypeFactory;

import ca.ontario.health.edt.CommonResult;
import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.DetailData;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.TypeListData;
import ca.ontario.health.edt.TypeListResult;
import ca.ontario.health.edt.UploadData;
import io.github.carlos_emr.carlos.integration.mcedt.mailbox.AutomaticDownloadViewModel;
import io.github.carlos_emr.carlos.integration.mcedt.mailbox.AutomaticUploadViewModel;
import io.github.carlos_emr.carlos.integration.mcedt.mailbox.MailboxViewModel;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Unit tests for the immutable MCEDT and mailbox view models. */
@Tag("unit")
@Tag("mcedt")
class McedtViewModelsUnitTest {

    @Test
    void shouldBuildIndexViewModel_withDefaultsWhenInputsAreNull() {
        McedtIndexViewModel empty = McedtIndexViewModel.of(null, null, null, null);

        assertThat(empty.selectedResourceType()).isNull();
        assertThat(empty.selectedStatus()).isNull();
        assertThat(empty.selectedPageNo()).isEqualTo(1);
        assertThat(empty.resourceTypes()).isEmpty();
        assertThat(empty.statuses()).isEmpty();
        assertThat(empty.pages()).isZero();
        assertThat(empty.files()).isEmpty();
    }

    @Test
    void shouldCopyDefensiveDatesAndFilterValues_forIndexAndInfoViewModels() throws Exception {
        var result = new CommonResult();
        result.setCode("IEDTS0001");
        result.setMsg("FAKE ok");
        var data = new DetailData();
        data.setResourceID(BigInteger.valueOf(77));
        data.setResourceType("CL");
        data.setDescription("FAKE file");
        data.setStatus(ResourceStatus.UPLOADED);
        data.setCreateTimestamp(DatatypeFactory.newInstance().newXMLGregorianCalendar("2026-08-07T16:34:56Z"));
        data.setResult(result);
        var detail = new Detail();
        detail.setResultSize(BigInteger.TWO);
        detail.getData().add(data);

        var type = new TypeListData();
        type.setResourceType("CL");
        type.setDescriptionEn("Claims");
        var types = new TypeListResult();
        types.getData().add(type);

        var filter = new ResourceFilterForm(null, "CL", ResourceStatus.UPLOADED, 2);
        McedtIndexViewModel index = McedtIndexViewModel.of(ResourcePage.of(detail), types, ResourceStatus.values(), filter);
        assertThat(index.selectedResourceType()).isEqualTo("CL");
        assertThat(index.selectedStatus()).isEqualTo("UPLOADED");
        assertThat(index.selectedPageNo()).isEqualTo(2);
        assertThat(index.pages()).isEqualTo(2);
        assertThat(index.files()).singleElement().satisfies(row -> {
            assertThat(row.resourceId()).isEqualTo("77");
            Date first = row.created();
            long original = first.getTime();
            first.setTime(0L);
            assertThat(row.created().getTime()).isEqualTo(original);
        });

        McedtInfoViewModel info = McedtInfoViewModel.of(detail);
        assertThat(info.items()).singleElement().satisfies(item -> {
            assertThat(item.resourceId()).isEqualTo("77");
            assertThat(item.resultCode()).isEqualTo("IEDTS0001");
            assertThat(item.resultMessage()).isEqualTo("FAKE ok");
        });
    }

    @Test
    void shouldMarkWaitingResourcesAndIndexUploads_forUpdateAndUploadViewModels() {
        var first = new DetailData();
        first.setResourceID(BigInteger.ONE);
        var second = new DetailData();
        second.setResourceID(BigInteger.TWO);

        McedtUpdateViewModel update = McedtUpdateViewModel.of(List.of(first, second), Set.of(BigInteger.TWO));
        assertThat(update.items()).extracting(McedtUpdateViewModel.Item::waiting).containsExactly(false, true);

        var uploadData = new UploadData();
        uploadData.setResourceType("CL");
        uploadData.setDescription("FAKE upload");
        McedtUploadsViewModel uploads = McedtUploadsViewModel.of(List.of(uploadData));
        assertThat(uploads.uploads()).singleElement().satisfies(item -> {
            assertThat(item.index()).isZero();
            assertThat(item.resourceType()).isEqualTo("CL");
            assertThat(item.description()).isEqualTo("FAKE upload");
        });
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
