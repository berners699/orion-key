package com.orionkey.service;

import com.orionkey.common.PageResult;
import com.orionkey.constant.ErrorCode;
import com.orionkey.dto.ClientPackageViews;
import com.orionkey.entity.ClientPackage;
import com.orionkey.entity.ClientPackageStatus;
import com.orionkey.entity.ClientPlatform;
import com.orionkey.exception.BusinessException;
import com.orionkey.repository.ClientPackageRepository;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.query.criteria.JpaExpression;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Service
@Slf4j
@RequiredArgsConstructor
public class ClientPackageService {
    public static final String PRODUCT_NAME = "扶摇挂机助手";
    public static final String PACKAGE_DIRECTORY = "packages";
    private static final long MAX_BYTES = 200L * 1024 * 1024;
    private static final Pattern VERSION_NAME = Pattern.compile("^[0-9]+(\\.[0-9]+){1,3}$");
    private static final Pattern STORED_FILENAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,79}");
    private static final Map<ClientPlatform, Set<String>> EXTENSIONS = Map.of(
            ClientPlatform.WINDOWS, Set.of(".exe", ".zip"),
            ClientPlatform.ANDROID, Set.of(".apk"),
            ClientPlatform.MACOS, Set.of(".dmg", ".zip"),
            ClientPlatform.IOS, Set.of(".ipa", ".mobileconfig")
    );

    private final ClientPackageRepository packages;

    @Value("${upload.path:./uploads}")
    private String uploadPath;

    private Path packageDir;

    @PostConstruct
    public void init() throws IOException {
        Path root = Paths.get(uploadPath);
        if (!root.isAbsolute()) {
            root = Paths.get(System.getProperty("user.dir")).resolve(uploadPath).normalize();
        }
        packageDir = Files.createDirectories(root.resolve(PACKAGE_DIRECTORY).normalize()).toRealPath();
    }

    @Transactional(readOnly = true)
    public ClientPackageViews.AdminPage list(String platform, String query, int page, int pageSize) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(pageSize, 1), 50);
        ClientPlatform selected = parsePlatform(platform, true);
        String keyword = query == null ? "" : query.trim();
        Specification<ClientPackage> spec = (root, cq, cb) -> {
            var predicates = new ArrayList<jakarta.persistence.criteria.Predicate>();
            if (selected != null) {
                predicates.add(cb.equal(root.get("platform"), selected));
            }
            if (!keyword.isEmpty()) {
                String like = "%" + keyword.toLowerCase(Locale.ROOT) + "%";
                var versionCode = (JpaExpression<Integer>) root.<Integer>get("versionCode");
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), like),
                        cb.like(cb.lower(root.get("versionName")), like),
                        cb.like(versionCode.cast(String.class), like)
                ));
            }
            return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
        Page<ClientPackage> result = packages.findAll(spec, PageRequest.of(
                safePage - 1, safeSize, Sort.by(Sort.Direction.DESC, "updatedAt", "id")));
        Map<String, Long> counts = new LinkedHashMap<>();
        long total = packages.count();
        counts.put("all", total);
        for (ClientPlatform item : ClientPlatform.values()) {
            counts.put(item.name().toLowerCase(Locale.ROOT), packages.countByPlatform(item));
        }
        return new ClientPackageViews.AdminPage(
                result.getContent().stream().map(ClientPackageViews::admin).toList(),
                new PageResult.Pagination(safePage, safeSize, result.getTotalElements()),
                counts);
    }

    @Transactional
    public ClientPackageViews.AdminItem create(String name, String platform, String versionName, Integer versionCode,
                                                String changelog, String status, boolean forceUpdate, String minOs,
                                                String internalNote, MultipartFile file) {
        ClientPackage item = new ClientPackage();
        apply(item, name, platform, versionName, versionCode, changelog, status, forceUpdate, minOs);
        item.setInternalNote(limit(internalNote, 2000));
        store(item, file, null);
        return ClientPackageViews.admin(packages.save(item));
    }

    @Transactional
    public ClientPackageViews.AdminItem update(Long id, String name, String platform, String versionName, Integer versionCode,
                                                String changelog, String status, boolean forceUpdate, String minOs,
                                                String internalNote, MultipartFile file) {
        ClientPackage item = packages.findByIdForUpdate(id).orElseThrow(ClientPackageService::missingPackage);
        String previous = item.getStoredFilename();
        apply(item, name, platform, versionName, versionCode, changelog, status, forceUpdate, minOs);
        if (internalNote != null) item.setInternalNote(limit(internalNote, 2000));
        if (file != null) {
            store(item, file, previous);
        } else {
            assertExtension(item.getPlatform(), item.getOriginalFilename());
        }
        return ClientPackageViews.admin(packages.saveAndFlush(item));
    }

    @Transactional(readOnly = true)
    public ClientPackageViews.PublicItem publishedDetail(Long id) {
        return packages.findById(id)
                .filter(item -> item.getStatus() == ClientPackageStatus.PUBLISHED)
                .map(ClientPackageViews::published)
                .orElseThrow(ClientPackageService::missingPackage);
    }

    @Transactional(readOnly = true)
    public ClientPackageViews.Latest latest() {
        List<ClientPackageViews.PublicItem> items = new ArrayList<>();
        for (ClientPlatform platform : ClientPlatform.values()) {
            items.add(packages.findFirstByPlatformAndStatusOrderByVersionCodeDescUpdatedAtDescIdDesc(platform, ClientPackageStatus.PUBLISHED)
                    .map(ClientPackageViews::published)
                    .orElseGet(() -> ClientPackageViews.empty(platform.name())));
        }
        return new ClientPackageViews.Latest(PRODUCT_NAME, items);
    }

    @Transactional(readOnly = true)
    public PageResult<ClientPackageViews.PublicItem> releases(int page, int pageSize) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(pageSize, 1), 50);
        Specification<ClientPackage> published = (root, query, cb) ->
                cb.equal(root.get("status"), ClientPackageStatus.PUBLISHED);
        Page<ClientPackage> result = packages.findAll(published, PageRequest.of(
                safePage - 1, safeSize, Sort.by(Sort.Direction.DESC, "updatedAt", "id")));
        return PageResult.of(result, result.getContent().stream().map(ClientPackageViews::published).toList());
    }

    @Transactional
    public StoredFile openPublicDownload(Long id) {
        ClientPackage item = requireForDownload(id);
        if (item.getStatus() != ClientPackageStatus.PUBLISHED) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "该版本未对外发布", HttpStatus.NOT_FOUND);
        }
        return open(item);
    }

    @Transactional
    public StoredFile openAdminDownload(Long id) {
        return open(requireForDownload(id));
    }

    private StoredFile open(ClientPackage item) {
        Path path = storedPath(item.getStoredFilename());
        if (path == null || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            throw missingFile();
        }
        try {
            String filename = item.getOriginalFilename().replaceAll("[\\p{Cntrl}\\\\/]", "_");
            return new StoredFile(Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS), item.getFileSize(), filename, contentType(filename));
        } catch (NoSuchFileException exception) {
            throw missingFile();
        } catch (IOException exception) {
            log.warn("无法读取安装包 {}", item.getId(), exception);
            throw new BusinessException(ErrorCode.SERVER_ERROR, "安装包读取失败", HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    private void apply(ClientPackage item, String name, String platform, String versionName, Integer versionCode,
                        String changelog, String status, boolean forceUpdate, String minOs) {
        String cleanName = required(name, "请填写脚本名称", 80);
        String cleanVersion = required(versionName, "请填写版本号", 32);
        if (!VERSION_NAME.matcher(cleanVersion).matches()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "版本号格式应为 1.2 或 1.2.0");
        }
        if (versionCode == null || versionCode < 1 || versionCode > 1_000_000) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "版本 Code 需为 1 到 1000000 的整数");
        }
        item.setName(cleanName);
        item.setPlatform(parsePlatform(platform, false));
        item.setVersionName(cleanVersion);
        item.setVersionCode(versionCode);
        item.setChangelog(limit(changelog, 4000));
        item.setStatus(parseStatus(status));
        item.setForceUpdate(forceUpdate);
        item.setMinOs(limit(minOs, 80));
    }

    private void store(ClientPackage item, MultipartFile file, String previous) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请上传安装包文件");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "安装包不能超过 200MB", HttpStatus.PAYLOAD_TOO_LARGE);
        }
        String supplied = file.getOriginalFilename();
        String original = supplied == null ? null : StringUtils.getFilename(supplied.replace('\\', '/'));
        if (!StringUtils.hasText(original) || original.codePointCount(0, original.length()) > 255
                || original.codePoints().anyMatch(Character::isISOControl)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "安装包文件名无效，请使用不超过 255 个字符的文件名");
        }
        assertExtension(item.getPlatform(), original);
        try {
            Path target = Files.createTempFile(packageDir, "client-", extension(original));
            cleanUpAfterTransaction(target, storedPath(previous));
            try (InputStream input = file.getInputStream(); OutputStream output = Files.newOutputStream(target)) {
                item.setFileSize(input.transferTo(output));
            }
            item.setOriginalFilename(original);
            item.setStoredFilename(target.getFileName().toString());
        } catch (IOException exception) {
            log.warn("无法保存安装包", exception);
            throw new BusinessException(ErrorCode.SERVER_ERROR, "安装包保存失败", HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    private static void cleanUpAfterTransaction(Path target, Path previous) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED) {
                    deleteStored(previous);
                } else if (status == STATUS_ROLLED_BACK) {
                    deleteStored(target);
                }
            }
        });
    }

    private Path storedPath(String filename) {
        if (filename == null || !STORED_FILENAME.matcher(filename).matches()) {
            return null;
        }
        return packageDir.resolve(filename);
    }

    private static void deleteStored(Path path) {
        if (path == null) {
            return;
        }
        try {
            Files.deleteIfExists(path);
        } catch (IOException exception) {
            log.warn("无法清理安装包文件 {}", path.getFileName(), exception);
        }
    }

    private ClientPackage requireForDownload(Long id) {
        // 共享行锁与文件替换串行，确保在旧文件清理前打开下载流。
        return packages.findByIdForDownload(id).orElseThrow(ClientPackageService::missingPackage);
    }

    private static BusinessException missingPackage() {
        return new BusinessException(ErrorCode.NOT_FOUND, "安装包不存在", HttpStatus.NOT_FOUND);
    }

    private static BusinessException missingFile() {
        return new BusinessException(ErrorCode.NOT_FOUND, "安装包文件不存在", HttpStatus.NOT_FOUND);
    }

    private static void assertExtension(ClientPlatform platform, String filename) {
        String extension = extension(filename);
        if (!EXTENSIONS.get(platform).contains(extension)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, platformLabel(platform) + "仅支持 " + String.join("、", EXTENSIONS.get(platform)));
        }
    }

    private static String extension(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0) return "";
        return filename.substring(dot).toLowerCase(Locale.ROOT);
    }

    private static ClientPlatform parsePlatform(String value, boolean optional) {
        if (value == null || value.isBlank()) {
            if (optional) return null;
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择平台");
        }
        try {
            return ClientPlatform.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "平台无效");
        }
    }

    private static ClientPackageStatus parseStatus(String value) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择状态");
        }
        try {
            return ClientPackageStatus.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "状态无效");
        }
    }

    private static String required(String value, String message, int max) {
        if (value == null || value.trim().isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, message);
        }
        String trimmed = value.trim();
        if (trimmed.length() > max) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "内容超过 " + max + " 个字符");
        }
        return trimmed;
    }

    private static String limit(String value, int max) {
        if (value == null) return null;
        String trimmed = value.trim();
        if (trimmed.isEmpty()) return null;
        if (trimmed.length() > max) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "内容超过 " + max + " 个字符");
        }
        return trimmed;
    }

    private static String platformLabel(ClientPlatform platform) {
        return switch (platform) {
            case WINDOWS -> "Windows";
            case ANDROID -> "Android";
            case MACOS -> "macOS";
            case IOS -> "iOS";
        };
    }

    private static String contentType(String filename) {
        return switch (extension(filename)) {
            case ".apk" -> "application/vnd.android.package-archive";
            case ".mobileconfig" -> "application/x-apple-aspen-config";
            case ".ipa" -> "application/octet-stream";
            case ".dmg" -> "application/x-apple-diskimage";
            case ".exe" -> "application/vnd.microsoft.portable-executable";
            case ".zip" -> "application/zip";
            default -> "application/octet-stream";
        };
    }

    public record StoredFile(InputStream stream, long size, String filename, String contentType) {}
}
