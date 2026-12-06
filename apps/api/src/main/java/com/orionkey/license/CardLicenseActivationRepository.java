package com.orionkey.license;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CardLicenseActivationRepository extends JpaRepository<CardLicenseActivation, CardLicenseActivation.Id> {
}
