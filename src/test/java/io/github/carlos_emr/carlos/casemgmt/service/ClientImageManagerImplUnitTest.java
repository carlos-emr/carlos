/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.casemgmt.service;

import io.github.carlos_emr.carlos.casemgmt.dao.ClientImageDAO;
import io.github.carlos_emr.carlos.casemgmt.model.ClientImage;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.lang.reflect.Method;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Pins {@link ClientImageManagerImpl}, the thin photo manager over {@link ClientImageDAO}: what the text-id
 * save builds, what each call hands the DAO, what it returns, and what it refuses before the DAO is reached.
 * The DAO is a mock and every image is made-up bytes; nothing is written anywhere.
 *
 * @since 2026-12-07
 */
class ClientImageManagerImplUnitTest extends CarlosUnitTestBase {
    private static final byte[] FAKE_BYTES = {1, 2, 3, 4, 5};

    private ClientImageDAO dao;
    private ClientImageManagerImpl manager;

    @BeforeEach
    void setUp() {
        dao = mock(ClientImageDAO.class);
        manager = new ClientImageManagerImpl();
        manager.setClientImageDAO(dao);
    }

    private ClientImage savedImage() {
        ArgumentCaptor<ClientImage> captor = ArgumentCaptor.forClass(ClientImage.class);
        verify(dao).saveClientImage(captor.capture());
        return captor.getValue();
    }

    @Nested
    @DisplayName("saveClientImage(String id, byte[] data, String type)")
    class SaveByTextId {
        @Test
        @DisplayName("should hand the DAO one image holding the numeric id, the same byte array and the type")
        void shouldSaveOneImage_withTheGivenFields() {
            manager.saveClientImage("12", FAKE_BYTES, "jpeg");

            ClientImage saved = savedImage();
            assertThat(saved.getDemographic_no()).isEqualTo(12);
            assertThat(saved.getImage_data()).isSameAs(FAKE_BYTES);
            assertThat(saved.getImage_type()).isEqualTo("jpeg");
            assertThat(saved.getId()).isNull();
            assertThat(saved.getUpdate_date()).isNotNull();
            verifyNoMoreInteractions(dao);
        }

        @Test
        @DisplayName("should save again, without looking up an existing image, when called twice for one client")
        void shouldSaveTwice_whenCalledTwiceForOneClient() {
            manager.saveClientImage("12", FAKE_BYTES, "jpeg");
            manager.saveClientImage("12", new byte[] {9}, "png");

            verify(dao, org.mockito.Mockito.times(2)).saveClientImage(any(ClientImage.class));
            verify(dao, never()).getClientImage(any());
            verify(dao, never()).deleteClientImage(any());
        }

        @Test
        @DisplayName("should pass an empty array, a null array and a null type through unchanged")
        void shouldPassThrough_emptyAndNullData() {
            byte[] empty = new byte[0];
            manager.saveClientImage("7", empty, null);
            manager.saveClientImage("8", null, "gif");

            ArgumentCaptor<ClientImage> captor = ArgumentCaptor.forClass(ClientImage.class);
            verify(dao, org.mockito.Mockito.times(2)).saveClientImage(captor.capture());
            assertThat(captor.getAllValues().get(0).getImage_data()).isSameAs(empty);
            assertThat(captor.getAllValues().get(0).getImage_type()).isNull();
            assertThat(captor.getAllValues().get(1).getImage_data()).isNull();
            assertThat(captor.getAllValues().get(1).getImage_type()).isEqualTo("gif");
        }

        @ParameterizedTest(name = "[{index}] id \"{0}\" is refused")
        @ValueSource(strings = {"abc", " 12", "12 ", "", "1.5", "2147483648"})
        @DisplayName("should refuse an id that is not a plain 32-bit integer before the DAO is reached")
        void shouldRefuseTheId_whenItIsNotAnInteger(String id) {
            assertThatThrownBy(() -> manager.saveClientImage(id, FAKE_BYTES, "jpeg"))
                    .isInstanceOf(NumberFormatException.class);

            verifyNoInteractions(dao);
        }

        @Test
        @DisplayName("should refuse a null id with a NumberFormatException before the DAO is reached")
        void shouldRefuseTheId_whenItIsNull() {
            assertThatThrownBy(() -> manager.saveClientImage((String) null, FAKE_BYTES, "jpeg"))
                    .isInstanceOf(NumberFormatException.class);

            verifyNoInteractions(dao);
        }

        @Test
        @DisplayName("should accept a signed id, since Integer.parseInt does, and store it as it parses")
        void shouldAcceptSignedIds_asParsed() {
            manager.saveClientImage("+7", FAKE_BYTES, "jpeg");
            manager.saveClientImage("-5", FAKE_BYTES, "jpeg");

            ArgumentCaptor<ClientImage> captor = ArgumentCaptor.forClass(ClientImage.class);
            verify(dao, org.mockito.Mockito.times(2)).saveClientImage(captor.capture());
            assertThat(captor.getAllValues()).extracting(ClientImage::getDemographic_no).containsExactly(7, -5);
        }

        @Test
        @DisplayName("should let a failure of the DAO leave unchanged")
        void shouldRethrowTheSameFailure_whenTheDaoFails() {
            RuntimeException failure = new IllegalStateException("fake save failure");
            org.mockito.Mockito.doThrow(failure).when(dao).saveClientImage(any(ClientImage.class));

            assertThatThrownBy(() -> manager.saveClientImage("12", FAKE_BYTES, "jpeg")).isSameAs(failure);
        }
    }

    @Nested
    @DisplayName("saveClientImage(ClientImage)")
    class SaveImage {
        @Test
        @DisplayName("should hand the very same image to the DAO and nothing else")
        void shouldPassTheSameImage_toTheDao() {
            ClientImage image = new ClientImage();
            image.setDemographic_no(31);
            image.setImage_data(FAKE_BYTES);
            image.setImage_type("png");

            manager.saveClientImage(image);

            assertThat(savedImage()).isSameAs(image);
            assertThat(image.getDemographic_no()).isEqualTo(31);
            assertThat(image.getImage_data()).isSameAs(FAKE_BYTES);
            verifyNoMoreInteractions(dao);
        }

        @Test
        @DisplayName("should pass a null image on to the DAO without a check of its own")
        void shouldPassNull_toTheDao() {
            manager.saveClientImage((ClientImage) null);

            verify(dao).saveClientImage((ClientImage) null);
        }

        @Test
        @DisplayName("should let a failure of the DAO leave unchanged")
        void shouldRethrowTheSameFailure_whenTheDaoFails() {
            RuntimeException failure = new IllegalStateException("fake save failure");
            ClientImage image = new ClientImage();
            org.mockito.Mockito.doThrow(failure).when(dao).saveClientImage(image);

            assertThatThrownBy(() -> manager.saveClientImage(image)).isSameAs(failure);
        }
    }

    @Nested
    @DisplayName("getClientImage")
    class Get {
        @Test
        @DisplayName("should return the very image the DAO finds for that client id")
        void shouldReturnTheDaoImage_forTheGivenId() {
            ClientImage image = new ClientImage();
            when(dao.getClientImage(42)).thenReturn(image);

            assertThat(manager.getClientImage(42)).isSameAs(image);

            verify(dao).getClientImage(42);
            verifyNoMoreInteractions(dao);
        }

        @Test
        @DisplayName("should return null when the DAO finds no image")
        void shouldReturnNull_whenNoImage() {
            assertThat(manager.getClientImage(43)).isNull();

            verify(dao).getClientImage(43);
        }

        @Test
        @DisplayName("should pass a null id on to the DAO")
        void shouldPassNullId_toTheDao() {
            manager.getClientImage(null);

            verify(dao).getClientImage(null);
        }

        @Test
        @DisplayName("should let a failure of the DAO leave unchanged")
        void shouldRethrowTheSameFailure_whenTheDaoFails() {
            RuntimeException failure = new IllegalStateException("fake read failure");
            when(dao.getClientImage(44)).thenThrow(failure);

            assertThatThrownBy(() -> manager.getClientImage(44)).isSameAs(failure);
        }
    }

    @Nested
    @DisplayName("deleteClientImage")
    class Delete {
        @Test
        @DisplayName("should ask the DAO to delete that client id and do nothing else")
        void shouldDelegateTheDelete_toTheDao() {
            manager.deleteClientImage(55);

            verify(dao).deleteClientImage(55);
            verifyNoMoreInteractions(dao);
        }

        @Test
        @DisplayName("should pass a null id on to the DAO")
        void shouldPassNullId_toTheDao() {
            manager.deleteClientImage(null);

            verify(dao).deleteClientImage(null);
        }

        @Test
        @DisplayName("should let a failure of the DAO leave unchanged")
        void shouldRethrowTheSameFailure_whenTheDaoFails() {
            RuntimeException failure = new IllegalStateException("fake delete failure");
            org.mockito.Mockito.doThrow(failure).when(dao).deleteClientImage(56);

            assertThatThrownBy(() -> manager.deleteClientImage(56)).isSameAs(failure);
        }
    }

    @Nested
    @DisplayName("the DAO setter and the class contract")
    class Wiring {
        @Test
        @DisplayName("should use only the DAO set last")
        void shouldUseTheLastDao_whenSetTwice() {
            ClientImageDAO second = mock(ClientImageDAO.class);
            manager.setClientImageDAO(second);

            manager.getClientImage(1);
            manager.deleteClientImage(2);

            verifyNoInteractions(dao);
            verify(second).getClientImage(1);
            verify(second).deleteClientImage(2);
        }

        @Test
        @DisplayName("should fail with a NullPointerException on every call while no DAO is set")
        void shouldFail_whenNoDaoIsSet() {
            ClientImageManagerImpl bare = new ClientImageManagerImpl();

            assertThatThrownBy(() -> bare.getClientImage(1)).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> bare.deleteClientImage(1)).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> bare.saveClientImage(new ClientImage())).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> bare.saveClientImage("1", FAKE_BYTES, "jpeg")).isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("should be transactional as a class, read-write, and keep the setter Spring wires by name")
        void shouldBeTransactional_andKeepTheSetterName() throws Exception {
            Transactional annotation = ClientImageManagerImpl.class.getAnnotation(Transactional.class);
            assertThat(annotation).isNotNull();
            assertThat(annotation.readOnly()).isFalse();
            Method setter = ClientImageManagerImpl.class.getMethod("setClientImageDAO", ClientImageDAO.class);
            assertThat(setter.getReturnType()).isEqualTo(void.class);
            assertThat(ClientImageManager.class).isAssignableFrom(ClientImageManagerImpl.class);
        }
    }
}
