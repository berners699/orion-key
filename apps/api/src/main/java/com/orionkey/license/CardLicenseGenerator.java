package com.orionkey.license;

import com.orionkey.constant.CardKeyStatus;
import com.orionkey.constant.ErrorCode;
import com.orionkey.entity.CardKey;
import com.orionkey.entity.Product;
import com.orionkey.exception.BusinessException;
import com.orionkey.repository.CardKeyRepository;
import com.orionkey.repository.ProductCategoryRepository;
import com.orionkey.repository.ProductRepository;
import com.orionkey.repository.ProductSpecRepository;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CardLicenseGenerator {
    private static final int MAX_COLLISION_ATTEMPTS = 32;

    private final ProductRepository products;
    private final ProductCategoryRepository categories;
    private final ProductSpecRepository specs;
    private final CardKeyRepository cards;
    private final CardLicenseStockLock stockLock;
    private final CardLicenseSecret secrets;

    public record Request(@NotNull UUID productId, UUID specId, CardLicenseType cardType,
                          @Positive Integer trialMinutes, @Positive Integer maxActivations,
                          boolean unlimitedActivations, @Min(1) @Max(500) Integer quantity,
                          boolean issueImmediately, @jakarta.validation.constraints.Size(max = 255) String assignedUser) {}

    public record Generated(UUID id, String cardKey, CardLicenseType cardType, Integer durationMinutes,
                            Integer maxActivations, long activationCount, Instant createdAt,
                            Instant firstActivatedAt, Instant expiresAt, CardKeyStatus status) {}

    @Transactional
    public List<Generated> generate(Request request) {
        stockLock.lock();
        var product = products.findById(request.productId())
                .filter(p -> p.getIsDeleted() == 0)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND, "商品不存在"));
        var type = resolveType(product, request.cardType());
        if (request.cardType() != null && type != request.cardType()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择商品当前配置的卡密类型");
        }
        var activeSpecs = specs.findByProductIdAndIsDeletedOrderBySortOrderAsc(product.getId(), 0);
        if (product.isSpecEnabled() && !activeSpecs.isEmpty()) {
            if (activeSpecs.stream().noneMatch(spec -> spec.getId().equals(request.specId()))) {
                throw new BusinessException(ErrorCode.SPEC_NOT_FOUND, "请选择此商品的有效规格");
            }
        } else if (request.specId() != null) {
            throw new BusinessException(ErrorCode.SPEC_NOT_FOUND, "当前商品使用默认库存");
        }

        Integer duration = type.durationMinutes(request.trialMinutes());
        if (type == CardLicenseType.CNT && (request.maxActivations() == null || request.unlimitedActivations())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "次数卡必须设置最大激活次数");
        }
        Integer limit = request.unlimitedActivations() ? null : defaultOne(request.maxActivations());
        int quantity = defaultOne(request.quantity());
        List<Generated> result = new ArrayList<>(quantity);
        for (int i = 0; i < quantity; i++) {
            result.add(createCard(request, type, duration, limit));
        }
        if (product.getCardLicenseType() == null) {
            product.setCardLicenseType(type);
        }
        return result;
    }

    private CardLicenseType resolveType(Product product, CardLicenseType requestedType) {
        if (product.getCardLicenseType() != null) {
            return product.getCardLicenseType();
        }
        if (!categories.existsByIdAndNameAndIsDeleted(product.getCategoryId(), CardLicenseType.CATEGORY_NAME, 0)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "只有挂机卡密商品可以生成卡密");
        }
        var inferredType = CardLicenseType.fromProductTitle(product.getTitle());
        if (inferredType != null) {
            return inferredType;
        }
        if (requestedType == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择要生成的卡密类型");
        }
        return requestedType;
    }

    private Generated createCard(Request request, CardLicenseType type, Integer duration, Integer limit) {
        for (int attempt = 0; attempt < MAX_COLLISION_ATTEMPTS; attempt++) {
            String code = secrets.generate(type);
            String digest = secrets.digest(code);
            if (cards.existsByLicenseDigest(digest) || cards.existsByContent(code)) {
                continue;
            }

            var card = new CardKey();
            card.setProductId(request.productId());
            card.setSpecId(request.specId());
            card.setLicenseDigest(digest);
            String assignedUser = request.assignedUser();
            card.setAssignedUser(assignedUser == null || assignedUser.isBlank() ? null : assignedUser.strip());
            card.setContent(secrets.encrypt(code, digest));
            card.setLicenseType(type);
            card.setLicenseDurationMinutes(duration);
            card.setLicenseMaxActivations(limit);
            card.setLicenseActivationCount(0L);
            // 直接发放沿用已发放的存储状态，激活从客户端首次成功使用开始计算。
            if (request.issueImmediately()) {
                card.setStatus(CardKeyStatus.SOLD);
                card.setSoldAt(LocalDateTime.now());
            }
            cards.saveAndFlush(card);
            Instant createdAt = card.getCreatedAt().atZone(ZoneId.systemDefault()).toInstant();
            return new Generated(card.getId(), code, type, duration, limit, 0, createdAt,
                    null, null, card.getStatus());
        }
        throw new BusinessException(ErrorCode.SERVER_ERROR, "暂时无法生成唯一卡密，请重试");
    }

    private static int defaultOne(Integer value) {
        return value == null ? 1 : value;
    }
}
