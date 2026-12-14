package com.orionkey.service;

import com.orionkey.common.PageResult;
import com.orionkey.constant.ErrorCode;
import com.orionkey.entity.Product;
import com.orionkey.exception.BusinessException;
import com.orionkey.license.CardLicenseGenerator;
import com.orionkey.license.CardLicenseStockLock;
import com.orionkey.license.CardLicenseType;
import com.orionkey.repository.CardKeyRepository;
import com.orionkey.repository.ProductCategoryRepository;
import com.orionkey.repository.ProductRepository;
import com.orionkey.repository.ProductSpecRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PublicCardKeyService {
    private final ProductRepository products;
    private final ProductCategoryRepository categories;
    private final ProductSpecRepository specs;
    private final CardKeyRepository cards;
    private final ProductService productService;
    private final AdminCardKeyService cardService;
    private final CardLicenseGenerator generator;
    private final CardLicenseStockLock stockLock;

    public record Spec(UUID id, String name) {}

    @Transactional
    public void create(CardLicenseType type, String description, String title) {
        var category = categories.findFirstByNameAndIsDeletedOrderBySortOrderAscIdAsc(CardLicenseType.CATEGORY_NAME, 0)
                .orElseThrow(PublicCardKeyService::notFound);
        var values = configuration(type, description, title);
        values.put("category_id", category.getId().toString());
        values.put("base_price", 0);
        values.put("is_enabled", false);
        productService.createProduct(values, true);
    }

    @Transactional
    public void update(UUID id, CardLicenseType type, String description, String title) {
        stockLock.lock();
        requireProduct(id);
        productService.updateProduct(id, configuration(type, description, title), true);
    }

    @Transactional
    public void deleteConfiguration(UUID id) {
        stockLock.lock();
        requireProduct(id);
        if (cards.existsByProductId(id)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该配置仍有卡密记录，无法删除", HttpStatus.CONFLICT);
        }
        productService.deleteProduct(id);
    }

    public List<Spec> listSpecs(UUID id) {
        if (!requireProduct(id).isSpecEnabled()) return List.of();
        return specs.findByProductIdAndIsDeletedOrderBySortOrderAsc(id, 0).stream()
                .map(spec -> new Spec(spec.getId(), spec.getName())).toList();
    }

    public PageResult<?> listCards(UUID id, UUID specId, int page, int size) {
        requireProduct(id);
        size = Math.clamp(size, 1, 100);
        return cardService.listCardKeys(id, specId, Math.clamp(page, 1, Integer.MAX_VALUE / size), size);
    }

    @Transactional
    public List<CardLicenseGenerator.Generated> generate(UUID id, UUID specId, CardLicenseType type,
                                                          Integer trialMinutes, Integer limit, Integer quantity, String assignedUser) {
        stockLock.lock();
        requireProduct(id);
        return generator.generate(new CardLicenseGenerator.Request(id, specId, type, trialMinutes, limit,
                type != CardLicenseType.CNT, quantity, true, assignedUser));
    }

    @Transactional
    public void invalidate(UUID productId, UUID cardId) {
        requireCard(productId, cardId);
        cardService.invalidateCardKey(cardId);
    }

    @Transactional
    public void delete(UUID productId, UUID cardId) {
        requireCard(productId, cardId);
        cardService.deleteCardKey(cardId);
    }

    private void requireCard(UUID productId, UUID cardId) {
        stockLock.lock();
        requireProduct(productId);
        cards.findByIdForUpdate(cardId).filter(card -> productId.equals(card.getProductId()))
                .orElseThrow(PublicCardKeyService::notFound);
    }

    private Product requireProduct(UUID id) {
        return products.findById(id)
                .filter(product -> product.getIsDeleted() == 0 && categories.existsByIdAndNameAndIsDeleted(
                        product.getCategoryId(), CardLicenseType.CATEGORY_NAME, 0))
                .orElseThrow(PublicCardKeyService::notFound);
    }

    private static Map<String, Object> configuration(CardLicenseType type, String description, String title) {
        var values = new HashMap<String, Object>();
        if (title != null && title.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请输入卡密名称");
        }
        values.put("title", title == null ? type.productTitle() : title.strip());
        values.put("card_license_type", type.name());
        values.put("description", description);
        return values;
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND, "卡密配置或卡密不存在", HttpStatus.NOT_FOUND);
    }
}
