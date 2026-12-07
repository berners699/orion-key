package com.orionkey.license;

import com.orionkey.constant.CardKeyStatus;
import com.orionkey.entity.CardKey;
import com.orionkey.repository.CardKeyRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CardLicenseAuthorization {
    private final CardKeyRepository cards;
    private final CardLicenseActivationRepository activations;
    private final EntityManager entityManager;
    private final CardLicenseSecret secrets;

    public enum Status {
        NOT_FOUND, IN_STOCK, LOCKED, INVALID, EXPIRED, ACTIVATABLE, LIMIT_REACHED, ACTIVE
    }

    public record Result(Status status, boolean valid, boolean canActivate, CardLicenseType cardType,
                         Integer durationMinutes, Integer maxActivations, Long activationCount,
                         Instant firstActivatedAt, Instant expiresAt) {}

    @Transactional
    public Result activate(String code, UUID requestId) {
        var card = cards.findLicenseForActivation(secrets.digest(code)).orElse(null);
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Result current = inspect(card, requestId, now, true);
        if (current.status() != Status.ACTIVATABLE) {
            return current;
        }

        if (card.getLicenseFirstActivatedAt() == null) {
            card.setLicenseFirstActivatedAt(now);
            var minutes = card.getLicenseDurationMinutes();
            if (minutes != null) {
                card.setLicenseExpiresAt(now.plus(minutes, ChronoUnit.MINUTES));
            }
        }
        card.setLicenseActivationCount(card.getLicenseActivationCount() + 1);
        entityManager.persist(new CardLicenseActivation(card, requestId));
        return result(card, Status.ACTIVE, true, !isExhausted(card));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Result validate(String code, UUID requestId) {
        var card = cards.findByLicenseDigest(secrets.digest(code)).orElse(null);
        return inspect(card, requestId, Instant.now(), false);
    }

    private Result inspect(CardKey card, UUID requestId, Instant now, boolean activationRetry) {
        if (card == null) {
            return new Result(Status.NOT_FOUND, false, false, null, null, null, null, null, null);
        }
        if (card.getStatus() == CardKeyStatus.INVALID) {
            return result(card, Status.INVALID, false, false);
        }
        if (card.getStatus() == CardKeyStatus.LOCKED) {
            return result(card, Status.LOCKED, false, false);
        }
        if (card.getStatus() != CardKeyStatus.SOLD) {
            return result(card, Status.IN_STOCK, false, false);
        }
        if (isExpired(card, now)) {
            return result(card, Status.EXPIRED, false, false);
        }
        boolean canActivate = !isExhausted(card);
        if ((canActivate || activationRetry) && requestId != null
                && activations.existsById(new CardLicenseActivation.Id(card.getId(), requestId))) {
            return result(card, Status.ACTIVE, true, canActivate);
        }
        return result(card, canActivate ? Status.ACTIVATABLE : Status.LIMIT_REACHED, false, canActivate);
    }

    public static boolean isExpired(CardKey card, Instant now) {
        var expiry = card.getLicenseExpiresAt();
        return expiry != null && !now.isBefore(expiry);
    }

    public static boolean isExhausted(CardKey card) {
        var max = card.getLicenseMaxActivations();
        var used = card.getLicenseActivationCount();
        return max != null && used != null && used >= max;
    }

    private static Result result(CardKey card, Status status, boolean valid, boolean canActivate) {
        return new Result(status, valid, canActivate, card.getLicenseType(), card.getLicenseDurationMinutes(),
                card.getLicenseMaxActivations(), card.getLicenseActivationCount(),
                card.getLicenseFirstActivatedAt(), card.getLicenseExpiresAt());
    }
}
