package com.orionkey.config;

import com.orionkey.license.CardLicenseType;
import com.orionkey.repository.ProductCategoryRepository;
import com.orionkey.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 应用启动后的幂等数据初始化和迁移。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataMigrationRunner implements ApplicationRunner {

    private final ProductRepository productRepository;
    private final ProductCategoryRepository categoryRepository;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        categoryRepository.restoreBuiltInCategory(CardLicenseType.CATEGORY_ID, CardLicenseType.CATEGORY_NAME);
        categoryRepository.seedBuiltInCategory(CardLicenseType.CATEGORY_ID, CardLicenseType.CATEGORY_NAME);
        int updated = productRepository.migrateSpecEnabled();
        if (updated > 0) {
            log.info("Migration: set spec_enabled=true for {} products with existing specs", updated);
        }
    }
}
