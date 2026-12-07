package com.orionkey;
import com.orionkey.constant.CardKeyStatus;
import com.orionkey.entity.CardKey;
import com.orionkey.license.*;
import com.orionkey.repository.CardKeyRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import java.util.Optional;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.assertThat;
class CardLicenseStatusUnitTest {
 @Test void lockedIsDistinctFromStockAndNeverValid() {
  var cards=mock(CardKeyRepository.class);
  var activations=mock(CardLicenseActivationRepository.class);
  var secrets=mock(CardLicenseSecret.class);
  var service=new CardLicenseAuthorization(cards,activations,mock(EntityManager.class),secrets);
  when(secrets.digest("fixture")).thenReturn("digest");
  var card=mock(CardKey.class);
  when(cards.findByLicenseDigest("digest")).thenReturn(Optional.of(card));
  when(card.getStatus()).thenReturn(CardKeyStatus.LOCKED);
  assertThat(service.validate("fixture",null).status()).isEqualTo(CardLicenseAuthorization.Status.LOCKED);
  assertThat(service.validate("fixture",null).valid()).isFalse();
  when(card.getStatus()).thenReturn(CardKeyStatus.AVAILABLE);
  assertThat(service.validate("fixture",null).status()).isEqualTo(CardLicenseAuthorization.Status.IN_STOCK);
  when(card.getStatus()).thenReturn(CardKeyStatus.INVALID);
  assertThat(service.validate("fixture",null).status()).isEqualTo(CardLicenseAuthorization.Status.INVALID);
  verifyNoInteractions(activations);
 }
}
