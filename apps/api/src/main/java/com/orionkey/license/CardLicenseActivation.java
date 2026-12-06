package com.orionkey.license;

import com.orionkey.entity.CardKey;
import jakarta.persistence.*;

import java.io.Serializable;
import java.util.UUID;

@Entity
@Table(name = "card_license_activations")
public class CardLicenseActivation {
    @EmbeddedId
    private Id id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "card_key_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_card_license_activation_card"))
    private CardKey cardKey;

    protected CardLicenseActivation() {
    }

    public CardLicenseActivation(CardKey cardKey, UUID requestId) {
        this.cardKey = cardKey;
        this.id = new Id(cardKey.getId(), requestId);
    }

    @Embeddable
    public record Id(@Column(name = "card_key_id") UUID cardKeyId,
                     @Column(name = "request_id") UUID requestId) implements Serializable {}
}
