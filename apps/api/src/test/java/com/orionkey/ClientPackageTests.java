package com.orionkey;

import com.orionkey.entity.ClientPackage;
import com.orionkey.entity.ClientPackageStatus;
import com.orionkey.entity.ClientPlatform;
import com.orionkey.repository.ClientPackageRepository;
import com.orionkey.service.ClientPackageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class ClientPackageTests {
    @TempDir
    static Path uploads;

    @DynamicPropertySource
    static void testProperties(DynamicPropertyRegistry registry) {
        registry.add("upload.path", () -> uploads.toString());
        registry.add("spring.datasource.url", () -> "jdbc:h2:mem:client-packages;DB_CLOSE_DELAY=-1;MODE=PostgreSQL");
        registry.add("spring.datasource.driver-class-name", () -> "org.h2.Driver");
        registry.add("spring.datasource.username", () -> "sa");
        registry.add("spring.datasource.password", () -> "");
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ClientPackageRepository repository;
    @Autowired
    private ClientPackageService service;
    @Autowired
    private TransactionTemplate transaction;

    @Test
    void anonymousCannotUpload() throws Exception {
        mvc.perform(upload("/api/admin/add-packegs")
                        .file(exe("fuyao.exe"))
                        .param("name", "扶摇挂机助手")
                        .param("platform", "WINDOWS")
                        .param("version_name", "1.2.0")
                        .param("version_code", "120")
                        .param("status", "PUBLISHED"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void uploadRouteFeedsTheAdminListAndPublicLatest() throws Exception {
        mvc.perform(upload("/api/admin/add-packegs")
                        .file(exe("route-smoke.exe"))
                        .param("name", "上传路由验证")
                        .param("platform", "WINDOWS")
                        .param("version_name", "8.8.0")
                        .param("version_code", "880")
                        .param("changelog", "安装包完整性检查")
                        .param("status", "PUBLISHED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.file_size").value(8))
                .andExpect(jsonPath("$.data.updated_at").exists());

        mvc.perform(api(get("/api/admin/client-packages").param("platform", "WINDOWS").param("q", "880")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pagination.total").value(1))
                .andExpect(jsonPath("$.data.list[0].name").value("上传路由验证"));

        mvc.perform(api(get("/api/client-packages/latest")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.platforms[?(@.platform == 'WINDOWS')].version_code").value(hasItem(880)));
    }

    @Test
    void legacyTestingFileCannotBeReadFromStaticUploads() throws Exception {
        String storedName = "478ab258-7c21-4236-8d7a-a41a4ef71138.dmg";
        Files.writeString(uploads.resolve("packages").resolve(storedName), "test-dmg");
        Files.writeString(uploads.resolve("legacy-image.png"), "test-image");
        ClientPackage item = new ClientPackage();
        item.setName("测试包");
        item.setPlatform(ClientPlatform.MACOS);
        item.setStatus(ClientPackageStatus.TESTING);
        item.setVersionName("1.0.0");
        item.setVersionCode(1);
        item.setStoredFilename(storedName);
        item.setOriginalFilename("test.dmg");
        item.setFileSize(8L);
        Long id = repository.save(item).getId();

        mvc.perform(api(get("/api/client-packages/" + id + "/download")))
                .andExpect(status().isNotFound());
        mvc.perform(api(get("/api/uploads/packages/" + storedName)))
                .andExpect(status().isNotFound());
        mvc.perform(api(get("/api/uploads/legacy-image.png")))
                .andExpect(status().isOk())
                .andExpect(content().string("test-image"));

        item.setStatus(ClientPackageStatus.PUBLISHED);
        repository.save(item);
        mvc.perform(api(get("/api/client-packages/" + id + "/download")))
                .andExpect(status().isOk())
                .andExpect(content().string("test-dmg"));
    }

    @Test
    void replacementRollbackPreservesOldFileAndRemovesNewFile() throws Exception {
        Long id = service.create("测试包", "WINDOWS", "1.0.0", 1, null, "TESTING", false, null, null,
                exe("original.exe")).id();
        String original = repository.findById(id).orElseThrow().getStoredFilename();
        Path directory = uploads.resolve("packages");
        AtomicReference<String> replacement = new AtomicReference<>();

        transaction.executeWithoutResult(status -> {
            service.update(id, "测试包", "WINDOWS", "1.0.1", 2, null, "TESTING", false, null, null,
                    new MockMultipartFile("file", "replacement.exe", MediaType.APPLICATION_OCTET_STREAM_VALUE,
                            "MZ-replacement".getBytes()));
            replacement.set(repository.findById(id).orElseThrow().getStoredFilename());
            status.setRollbackOnly();
        });

        assertThat(repository.findById(id).orElseThrow().getStoredFilename()).isEqualTo(original);
        assertThat(directory.resolve(original)).hasContent("MZ-fuyao");
        assertThat(directory.resolve(replacement.get())).doesNotExist();
    }

    @Test
    void replacementCommitRemovesOldFileAndKeepsTheNewFile() throws Exception {
        Long id = service.create("测试包", "WINDOWS", "1.0.0", 1, null, "TESTING", false, null, null,
                exe("original.exe")).id();
        Path directory = uploads.resolve("packages");
        Path original = directory.resolve(repository.findById(id).orElseThrow().getStoredFilename());

        var updated = service.update(id, "测试包", "WINDOWS", "1.0.1", 2, null, "TESTING", false, null, null,
                new MockMultipartFile("file", "C:\\fakepath\\更新*.exe", MediaType.APPLICATION_OCTET_STREAM_VALUE,
                        "MZ-replacement".getBytes()));

        assertThat(updated.originalFilename()).isEqualTo("更新*.exe");
        assertThat(original).doesNotExist();
        assertThat(directory.resolve(repository.findById(id).orElseThrow().getStoredFilename()))
                .hasContent("MZ-replacement");
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void rejectsOversizedPackageWithPayloadTooLarge() throws Exception {
        MockMultipartFile oversized = new MockMultipartFile("file", "oversized.exe", MediaType.APPLICATION_OCTET_STREAM_VALUE,
                new byte[] {1}) {
            @Override
            public long getSize() {
                return 200L * 1024 * 1024 + 1;
            }
        };
        mvc.perform(upload("/api/admin/client-packages")
                        .file(oversized)
                        .param("name", "测试包")
                        .param("platform", "WINDOWS")
                        .param("version_name", "1.0.0")
                        .param("version_code", "1")
                        .param("status", "TESTING"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.message", containsString("200MB")));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void publishDownloadAndHideOffline() throws Exception {
        String body = mvc.perform(upload("/api/admin/client-packages")
                        .file(exe("扶摇挂机助手-1.2.0.exe"))
                        .param("name", "扶摇挂机助手")
                        .param("platform", "WINDOWS")
                        .param("version_name", "1.2.0")
                        .param("version_code", "120")
                        .param("changelog", "修复挂起")
                        .param("status", "PUBLISHED")
                        .param("internal_note", "仅管理员可见的备注")
                        .param("force_update", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.platform").value("WINDOWS"))
                .andExpect(jsonPath("$.data.version_code").value(120))
                .andReturn().getResponse().getContentAsString();
        String id = body.replaceAll("(?s).*\"id\"\\s*:\\s*(\\d+).*", "$1");

        mvc.perform(api(get("/api/client-packages/latest")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.product_name").value("扶摇挂机助手"))
                .andExpect(jsonPath("$.data.platforms[?(@.platform == 'WINDOWS')].available").value(hasItem(true)))
                .andExpect(jsonPath("$.data.platforms[?(@.platform == 'WINDOWS')].internal_note").isEmpty())
                .andExpect(jsonPath("$.data.platforms[?(@.platform == 'ANDROID')].available").value(hasItem(false)));

        mvc.perform(api(get("/api/client-packages/" + id + "/download")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString("filename*=")))
                .andExpect(content().bytes("MZ-fuyao".getBytes()));

        mvc.perform(upload("/api/admin/client-packages/" + id)
                        .param("name", "扶摇挂机助手")
                        .param("platform", "WINDOWS")
                        .param("version_name", "1.2.0")
                        .param("version_code", "120")
                        .param("status", "OFFLINE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("OFFLINE"))
                .andExpect(jsonPath("$.data.internal_note").value("仅管理员可见的备注"));

        mvc.perform(api(get("/api/client-packages/" + id + "/download")))
                .andExpect(status().isNotFound());

        mvc.perform(api(get("/api/admin/client-packages").param("q", "120")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.list[0].version_code").value(120))
                .andExpect(jsonPath("$.data.counts.windows", greaterThanOrEqualTo(1)));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void screenPagesUseTheFourPackageEndpoints() throws Exception {
        mvc.perform(upload("/api/admin/client-packages")
                        .file(ipa("fuyao-1.1.9.ipa"))
                        .param("name", "扶摇挂机助手")
                        .param("platform", "IOS")
                        .param("version_name", "1.1.9")
                        .param("version_code", "219")
                        .param("changelog", "优化兼容性，提升稳定性")
                        .param("status", "PUBLISHED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("扶摇挂机助手"))
                .andExpect(jsonPath("$.data.platform").value("IOS"))
                .andExpect(jsonPath("$.data.version_name").value("1.1.9"))
                .andExpect(jsonPath("$.data.version_code").value(219))
                .andExpect(jsonPath("$.data.file_size").value(8))
                .andExpect(jsonPath("$.data.changelog").value("优化兼容性，提升稳定性"))
                .andExpect(jsonPath("$.data.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.data.original_filename").value("fuyao-1.1.9.ipa"))
                .andExpect(jsonPath("$.data.updated_at").exists());

        mvc.perform(upload("/api/admin/client-packages")
                        .file(ipa("fuyao-test.ipa"))
                        .param("name", "扶摇挂机助手")
                        .param("platform", "IOS")
                        .param("version_name", "1.2.0")
                        .param("version_code", "319")
                        .param("changelog", "内部测试")
                        .param("status", "TESTING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("TESTING"));

        mvc.perform(api(get("/api/admin/client-packages")
                        .param("platform", "IOS")
                        .param("page", "1")
                        .param("page_size", "10")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pagination.page").value(1))
                .andExpect(jsonPath("$.data.pagination.page_size").value(10))
                .andExpect(jsonPath("$.data.list[?(@.platform != 'IOS')]").isEmpty())
                .andExpect(jsonPath("$.data.list[?(@.version_code == 219)].name").value(hasItem("扶摇挂机助手")))
                .andExpect(jsonPath("$.data.list[?(@.version_code == 219)].file_size").value(hasItem(8)))
                .andExpect(jsonPath("$.data.list[?(@.version_code == 219)].changelog").value(hasItem("优化兼容性，提升稳定性")))
                .andExpect(jsonPath("$.data.list[?(@.version_code == 219)].status").value(hasItem("PUBLISHED")))
                .andExpect(jsonPath("$.data.list[?(@.version_code == 319)].status").value(hasItem("TESTING")))
                .andExpect(jsonPath("$.data.counts.ios", greaterThanOrEqualTo(2)));

        mvc.perform(api(get("/api/client-packages/releases")
                        .param("page", "1")
                        .param("page_size", "50")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pagination.page_size").value(50))
                .andExpect(jsonPath("$.data.list[?(@.version_code == 219)].download_path").value(hasItem(containsString("/download"))))
                .andExpect(jsonPath("$.data.list[?(@.version_code == 319)]").isEmpty());

        mvc.perform(api(get("/api/client-packages/latest")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.platforms.length()").value(4))
                .andExpect(jsonPath("$.data.platforms[?(@.platform == 'IOS')].available").value(hasItem(true)))
                .andExpect(jsonPath("$.data.platforms[?(@.platform == 'IOS')].version_name").value(hasItem("1.1.9")))
                .andExpect(jsonPath("$.data.platforms[?(@.platform == 'IOS')].file_size").value(hasItem(8)))
                .andExpect(jsonPath("$.data.platforms[?(@.platform == 'WINDOWS')].platform").value(hasItem("WINDOWS")))
                .andExpect(jsonPath("$.data.platforms[?(@.platform == 'ANDROID')].platform").value(hasItem("ANDROID")))
                .andExpect(jsonPath("$.data.platforms[?(@.platform == 'MACOS')].platform").value(hasItem("MACOS")));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void rejectsWrongExtension() throws Exception {
        mvc.perform(upload("/api/admin/client-packages")
                        .file(exe("fuyao.apk"))
                        .param("name", "扶摇挂机助手")
                        .param("platform", "WINDOWS")
                        .param("version_name", "1.0.0")
                        .param("version_code", "1")
                        .param("status", "TESTING"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Windows")));
    }

    @ParameterizedTest
    @CsvSource({
            "WINDOWS, setup.exe",
            "WINDOWS, windows.zip",
            "ANDROID, android.APK",
            "MACOS, mac.dmg",
            "MACOS, mac.zip",
            "IOS, ios.ipa",
            "IOS, profile.mobileconfig",
            "IOS, profile.MOBILECONFIG"
    })
    @WithMockUser(roles = "ADMIN")
    void acceptsSupportedFormatsFromManagePage(String platform, String filename) throws Exception {
        mvc.perform(upload("/api/admin/add-packegs")
                        .file(new MockMultipartFile("file", filename, MediaType.APPLICATION_OCTET_STREAM_VALUE, new byte[] {1}))
                        .param("name", "格式验证")
                        .param("platform", platform)
                        .param("version_name", "1.0.0")
                        .param("version_code", "441")
                        .param("status", "TESTING")
                        .with(request -> {
                            request.setRemoteAddr("192.0.2.10");
                            return request;
                        }))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.platform").value(platform))
                .andExpect(jsonPath("$.data.original_filename").value(filename));
    }

    private static MockHttpServletRequestBuilder api(MockHttpServletRequestBuilder request) {
        return request.contextPath("/api");
    }

    private static MockMultipartHttpServletRequestBuilder upload(String path) {
        return (MockMultipartHttpServletRequestBuilder) multipart(path).contextPath("/api");
    }

    private static MockMultipartFile exe(String name) {
        return new MockMultipartFile("file", name, "application/octet-stream", "MZ-fuyao".getBytes());
    }

    private static MockMultipartFile ipa(String name) {
        return new MockMultipartFile("file", name, "application/octet-stream", "MZ-fuyao".getBytes());
    }
}
