package com.orionkey.controller;

import com.orionkey.common.ApiResponse;
import com.orionkey.common.PageResult;
import com.orionkey.license.CardLicenseGenerator;
import com.orionkey.license.CardLicenseType;
import com.orionkey.service.PublicCardKeyService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/card-key-configurations")
@RequiredArgsConstructor
public class PublicCardKeyController {
    private final PublicCardKeyService cards;

    public record Configuration(@NotNull CardLicenseType cardLicenseType, @Size(max = 4000) String description,
                                @Size(max = 255) String title) {}
    public record Generation(UUID specId, @NotNull CardLicenseType cardType, @Positive Integer trialMinutes,
                             @Positive Integer maxActivations, @Min(1) @Max(500) Integer quantity,
                             @Size(max = 255) String assignedUser) {}

    @PostMapping
    public ApiResponse<Void> create(@Valid @RequestBody Configuration request) {
        cards.create(request.cardLicenseType(), request.description(), request.title());
        return ApiResponse.success();
    }

    @PutMapping("/{id}")
    public ApiResponse<Void> update(@PathVariable UUID id, @Valid @RequestBody Configuration request) {
        cards.update(id, request.cardLicenseType(), request.description(), request.title());
        return ApiResponse.success();
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> deleteConfiguration(@PathVariable UUID id) {
        cards.deleteConfiguration(id);
        return ApiResponse.success();
    }

    @GetMapping("/{id}/specs")
    public ApiResponse<List<PublicCardKeyService.Spec>> specs(@PathVariable UUID id) {
        return ApiResponse.success(cards.listSpecs(id));
    }

    @GetMapping("/{id}/keys")
    public ResponseEntity<ApiResponse<PageResult<?>>> list(
            @PathVariable UUID id, @RequestParam(name = "spec_id", required = false) UUID specId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(name = "page_size", defaultValue = "20") int pageSize) {
        return uncached(cards.listCards(id, specId, page, pageSize));
    }

    @PostMapping("/{id}/keys")
    public ResponseEntity<ApiResponse<List<CardLicenseGenerator.Generated>>> generate(
            @PathVariable UUID id, @Valid @RequestBody Generation request) {
        return uncached(cards.generate(id, request.specId(), request.cardType(), request.trialMinutes(),
                request.maxActivations(), request.quantity(), request.assignedUser()));
    }

    @PostMapping("/{id}/keys/{cardId}/invalidate")
    public ApiResponse<Void> invalidate(@PathVariable UUID id, @PathVariable UUID cardId) {
        cards.invalidate(id, cardId);
        return ApiResponse.success();
    }

    @DeleteMapping("/{id}/keys/{cardId}")
    public ApiResponse<Void> delete(@PathVariable UUID id, @PathVariable UUID cardId) {
        cards.delete(id, cardId);
        return ApiResponse.success();
    }

    private static <T> ResponseEntity<ApiResponse<T>> uncached(T result) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success(result));
    }
}
