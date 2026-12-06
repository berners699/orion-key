package com.orionkey.repository;

import com.orionkey.entity.ClientPackage;
import com.orionkey.entity.ClientPackageStatus;
import com.orionkey.entity.ClientPlatform;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ClientPackageRepository extends JpaRepository<ClientPackage, Long>, JpaSpecificationExecutor<ClientPackage> {

    long countByPlatform(ClientPlatform platform);

    Optional<ClientPackage> findFirstByPlatformAndStatusOrderByVersionCodeDescUpdatedAtDescIdDesc(
            ClientPlatform platform, ClientPackageStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM ClientPackage p WHERE p.id = :id")
    Optional<ClientPackage> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT p FROM ClientPackage p WHERE p.id = :id")
    Optional<ClientPackage> findByIdForDownload(@Param("id") Long id);
}
