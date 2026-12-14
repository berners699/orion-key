package com.orionkey.entity;

import com.orionkey.constant.CardKeyStatus;
import com.orionkey.license.CardLicenseType;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "card_keys", indexes = @Index(name = "ux_card_keys_license_digest", columnList = "license_digest", unique = true))
public class CardKey extends BaseEntity {

    @Column(nullable = false)
    private UUID productId;

    private UUID specId;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CardKeyStatus status = CardKeyStatus.AVAILABLE;

    private UUID orderId;

    private UUID orderItemId;

    private UUID importBatchId;

    private LocalDateTime soldAt;

    @Column(length = 64)
    private String licenseDigest;

    @Column(length = 255)
    private String assignedUser;

    @Enumerated(EnumType.STRING)
    @Column(length = 4)
    private CardLicenseType licenseType;

    private Integer licenseDurationMinutes;
    private Integer licenseMaxActivations;
    private Long licenseActivationCount;
    private Instant licenseFirstActivatedAt;
    private Instant licenseExpiresAt;
}
