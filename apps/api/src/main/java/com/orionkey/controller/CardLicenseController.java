package com.orionkey.controller;

import com.orionkey.common.ApiResponse;
import com.orionkey.constant.ErrorCode;
import com.orionkey.exception.BusinessException;
import com.orionkey.license.CardLicenseAuthorization;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

@RestController
@RequestMapping("/card-licenses")
public class CardLicenseController {
    private static final String CREDENTIAL_HEADER = "X-Card-License-Key";
    private final CardLicenseAuthorization licenses;
    private final byte[] credential;

    public CardLicenseController(CardLicenseAuthorization licenses, @Value("${card-license.api-key:}") String credential) {
        this.licenses = licenses;
        this.credential = credential.getBytes(StandardCharsets.UTF_8);
    }

    public record Request(@NotBlank @Size(max = 128) String cardKey, UUID activationId) {}

    @PostMapping("/activate")
    public ResponseEntity<ApiResponse<CardLicenseAuthorization.Result>> activate(
            @RequestHeader(value = CREDENTIAL_HEADER, required = false) String key,
            @Valid @RequestBody Request request) {
        authenticate(key);
        if (request.activationId() == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "激活需要提供 activation_id");
        }
        return response(licenses.activate(request.cardKey().trim(), request.activationId()));
    }

    @PostMapping("/validate")
    public ResponseEntity<ApiResponse<CardLicenseAuthorization.Result>> validate(
            @RequestHeader(value = CREDENTIAL_HEADER, required = false) String key,
            @Valid @RequestBody Request request) {
        authenticate(key);
        return response(licenses.validate(request.cardKey().trim(), request.activationId()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> invalidBody() {
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore())
                .body(ApiResponse.error(ErrorCode.BAD_REQUEST, "卡密请求格式错误"));
    }

    private void authenticate(String key) {
        if (credential.length == 0 || key == null
                || !MessageDigest.isEqual(credential, key.getBytes(StandardCharsets.UTF_8))) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "卡密接口凭据无效", HttpStatus.UNAUTHORIZED);
        }
    }

    private static ResponseEntity<ApiResponse<CardLicenseAuthorization.Result>> response(CardLicenseAuthorization.Result result) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success(result));
    }
}
