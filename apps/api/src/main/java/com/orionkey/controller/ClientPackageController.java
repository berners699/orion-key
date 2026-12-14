package com.orionkey.controller;

import com.orionkey.common.ApiResponse;
import com.orionkey.common.PageResult;
import com.orionkey.dto.ClientPackageViews;
import com.orionkey.service.ClientPackageService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/client-packages")
@RequiredArgsConstructor
public class ClientPackageController {
    private final ClientPackageService packages;

    @GetMapping("/latest")
    public ApiResponse<ClientPackageViews.Latest> latest() {
        return ApiResponse.success(packages.latest());
    }

    @GetMapping("/releases")
    public ApiResponse<PageResult<ClientPackageViews.PublicItem>> releases(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(name = "page_size", defaultValue = "20") int pageSize) {
        return ApiResponse.success(packages.releases(page, pageSize));
    }

    @GetMapping("/{id}")
    public ApiResponse<ClientPackageViews.PublicItem> detail(@PathVariable Long id) {
        return ApiResponse.success(packages.publishedDetail(id));
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<InputStreamResource> download(@PathVariable Long id) {
        return AdminClientPackageController.download(packages.openPublicDownload(id));
    }
}
