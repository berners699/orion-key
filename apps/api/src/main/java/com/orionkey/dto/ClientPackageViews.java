package com.orionkey.dto;

import com.orionkey.common.PageResult;
import com.orionkey.entity.ClientPackage;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class ClientPackageViews {
    private ClientPackageViews() {}

    public record AdminItem(
            Long id,
            String name,
            String platform,
            String versionName,
            Integer versionCode,
            String changelog,
            String status,
            Long fileSize,
            String originalFilename,
            boolean forceUpdate,
            String minOs,
            String internalNote,
            LocalDateTime updatedAt,
            String downloadPath
    ) {}

    public record AdminPage(List<AdminItem> list, PageResult.Pagination pagination, Map<String, Long> counts) {}

    public record PublicItem(
            Long id,
            String name,
            String platform,
            String versionName,
            Integer versionCode,
            String changelog,
            Long fileSize,
            String originalFilename,
            boolean forceUpdate,
            String minOs,
            LocalDateTime updatedAt,
            String downloadPath,
            boolean available
    ) {}

    public record Latest(String productName, List<PublicItem> platforms) {}

    public static AdminItem admin(ClientPackage item) {
        return new AdminItem(
                item.getId(),
                item.getName(),
                item.getPlatform().name(),
                item.getVersionName(),
                item.getVersionCode(),
                item.getChangelog(),
                item.getStatus().name(),
                item.getFileSize(),
                item.getOriginalFilename(),
                item.isForceUpdate(),
                item.getMinOs(),
                item.getInternalNote(),
                item.getUpdatedAt(),
                downloadPath(item.getId()));
    }

    public static PublicItem published(ClientPackage item) {
        return new PublicItem(
                item.getId(),
                item.getName(),
                item.getPlatform().name(),
                item.getVersionName(),
                item.getVersionCode(),
                item.getChangelog(),
                item.getFileSize(),
                item.getOriginalFilename(),
                item.isForceUpdate(),
                item.getMinOs(),
                item.getUpdatedAt(),
                downloadPath(item.getId()),
                true);
    }

    public static PublicItem empty(String platform) {
        return new PublicItem(null, null, platform, null, null, null, null, null, false, null, null, null, false);
    }

    public static String downloadPath(Long id) {
        return "/api/client-packages/" + id + "/download";
    }
}
