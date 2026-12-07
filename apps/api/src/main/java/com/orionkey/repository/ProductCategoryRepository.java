package com.orionkey.repository;

import com.orionkey.entity.ProductCategory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductCategoryRepository extends JpaRepository<ProductCategory, UUID> {

    List<ProductCategory> findByIsDeletedOrderBySortOrderAsc(int isDeleted);

    Optional<ProductCategory> findFirstByNameAndIsDeletedOrderBySortOrderAscIdAsc(String name, int isDeleted);

    boolean existsByNameAndIsDeleted(String name, int isDeleted);

    boolean existsByNameAndIdNotAndIsDeleted(String name, UUID id, int isDeleted);

    boolean existsByIdAndNameAndIsDeleted(UUID id, String name, int isDeleted);

    @Modifying
    @Query(value = """
            UPDATE product_categories SET name = :name, is_deleted = 0, updated_at = CURRENT_TIMESTAMP
            WHERE id = :id AND NOT EXISTS (
                SELECT 1 FROM product_categories WHERE name = :name AND is_deleted = 0
            )
            """, nativeQuery = true)
    void restoreBuiltInCategory(@Param("id") UUID id, @Param("name") String name);

    @Modifying
    @Query(value = """
            INSERT INTO product_categories (id, name, sort_order, is_deleted, created_at, updated_at)
            SELECT CAST(:id AS uuid), :name, 4, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
            WHERE NOT EXISTS (SELECT 1 FROM product_categories WHERE name = :name AND is_deleted = 0)
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    void seedBuiltInCategory(@Param("id") UUID id, @Param("name") String name);
}
