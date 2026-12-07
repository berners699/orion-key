package com.orionkey.dto;

import com.orionkey.license.CardLicenseType;

import java.util.UUID;

public record CardKeyConfiguration(UUID id, String title, String description, CardLicenseType cardLicenseType) {}
