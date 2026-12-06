package com.orionkey.controller;

import com.orionkey.annotation.LogOperation;
import com.orionkey.common.ApiResponse;
import com.orionkey.dto.ClientPackageViews;
import com.orionkey.service.ClientPackageService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
public class AdminClientPackageController {
    private final ClientPackageService packages;

    @GetMapping("/client-packages")
    public ApiResponse<ClientPackageViews.AdminPage> list(
            @RequestParam(required = false) String platform,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(name = "page_size", defaultValue = "10") int pageSize) {
        return ApiResponse.success(packages.list(platform, q, page, pageSize));
    }

    @LogOperation(action = "client-package.create", targetType = "CLIENT_PACKAGE", detail = "'上传安装包'")
    @PostMapping(path = {"/add-packegs", "/client-packages"}, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<ClientPackageViews.AdminItem> create(
            @RequestParam String name,
            @RequestParam String platform,
            @RequestParam("version_name") String versionName,
            @RequestParam("version_code") Integer versionCode,
            @RequestParam(required = false) String changelog,
            @RequestParam String status,
            @RequestParam(name = "force_update", defaultValue = "false") boolean forceUpdate,
            @RequestParam(name = "min_os", required = false) String minOs,
            @RequestParam(name = "internal_note", required = false) String internalNote,
            @RequestParam("file") MultipartFile file) {
        return ApiResponse.success(packages.create(
                name, platform, versionName, versionCode, changelog, status, forceUpdate, minOs, internalNote, file));
    }

    @LogOperation(action = "client-package.update", targetType = "CLIENT_PACKAGE", targetId = "#id", detail = "'编辑安装包'")
    @PostMapping(value = "/client-packages/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<ClientPackageViews.AdminItem> update(
            @PathVariable Long id,
            @RequestParam String name,
            @RequestParam String platform,
            @RequestParam("version_name") String versionName,
            @RequestParam("version_code") Integer versionCode,
            @RequestParam(required = false) String changelog,
            @RequestParam String status,
            @RequestParam(name = "force_update", defaultValue = "false") boolean forceUpdate,
            @RequestParam(name = "min_os", required = false) String minOs,
            @RequestParam(name = "internal_note", required = false) String internalNote,
            @RequestParam(value = "file", required = false) MultipartFile file) {
        return ApiResponse.success(packages.update(
                id, name, platform, versionName, versionCode, changelog, status, forceUpdate, minOs, internalNote, file));
    }

    @GetMapping("/client-packages/{id}/file")
    public ResponseEntity<InputStreamResource> file(@PathVariable Long id) {
        return download(packages.openAdminDownload(id));
    }

    static ResponseEntity<InputStreamResource> download(ClientPackageService.StoredFile file) {
        String encoded = URLEncoder.encode(file.filename(), StandardCharsets.UTF_8).replace("+", "%20").replace("*", "%2A");
        String fallback = file.filename().replaceAll("[^A-Za-z0-9._-]", "_");
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fallback + "\"; filename*=UTF-8''" + encoded)
                .contentType(MediaType.parseMediaType(file.contentType()))
                .contentLength(file.size())
                .body(new InputStreamResource(file.stream()));
    }
}
