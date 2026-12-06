package com.orionkey.license;

import com.orionkey.constant.ErrorCode;
import com.orionkey.exception.BusinessException;
import java.util.UUID;

public enum CardLicenseType {
    T01("体验卡", 60),
    D01("天卡", 24 * 60),
    W07("周卡", 7 * 24 * 60),
    M30("月卡", 30 * 24 * 60),
    Q90("季卡", 90 * 24 * 60),
    Y365("年卡", 365 * 24 * 60),
    PER("永久卡", null),
    CNT("次数卡", null);

    public static final String CATEGORY_NAME = "挂机卡密";
    public static final UUID CATEGORY_ID = UUID.fromString("51cda04f-2af6-40f0-8ff4-0f5808444df2");

    private final String productTitle;
    private final Integer defaultMinutes;

    CardLicenseType(String productTitle, Integer defaultMinutes) {
        this.productTitle = productTitle;
        this.defaultMinutes = defaultMinutes;
    }

    public String productTitle() {
        return productTitle;
    }

    public static CardLicenseType fromProductTitle(String title) {
        String name = title.strip();
        if ("日卡".equals(name)) {
            return D01;
        }
        for (var type : values()) {
            if (type.productTitle.equals(name)) {
                return type;
            }
        }
        return null;
    }

    public Integer durationMinutes(Integer trialMinutes) {
        if (trialMinutes == null) {
            return defaultMinutes;
        }
        if (this != T01 || trialMinutes <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "只有体验卡可自定义有效期，单位为正整数分钟");
        }
        return trialMinutes;
    }

    public static CardLicenseType parse(Object value) {
        if (value instanceof String code) {
            for (var type : values()) {
                if (type.name().equals(code)) {
                    return type;
                }
            }
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "卡密类型无效");
    }
}
