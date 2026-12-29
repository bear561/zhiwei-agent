package com.zhiwei.upload;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 上传鉴权与加固测试（2026-12-23）：
 * 匿名 401；C 端用户 / 管理端商家 token 均可上传；类型白名单、10MB 上限、路径穿越删除被拒；
 * 上传文件测试后清理。
 *
 * @author xiongjie
 * @since 2026-12-23
 */
@SpringBootTest
@AutoConfigureMockMvc
class UploadSecurityTest {

    @Resource
    private MockMvc mockMvc;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private ObjectMapper objectMapper;

    @Value("${zhiwei.upload.image-dir}")
    private String uploadDir;

    private String userToken;
    private String merchantToken;
    private String otherUserToken;
    private final List<String> createdPaths = new ArrayList<>();

    @BeforeEach
    void seedTokens() {
        userToken = "upload-user-" + UUID.randomUUID();
        merchantToken = "upload-merchant-" + UUID.randomUUID();
        otherUserToken = "upload-other-" + UUID.randomUUID();
        stringRedisTemplate.opsForHash().putAll("login:token:" + userToken,
                Map.of("id", "1", "nickName", "upload-tester", "icon", ""));
        stringRedisTemplate.expire("login:token:" + userToken, 600, TimeUnit.SECONDS);
        stringRedisTemplate.opsForHash().putAll("login:token:" + otherUserToken,
                Map.of("id", "2", "nickName", "upload-other", "icon", ""));
        stringRedisTemplate.expire("login:token:" + otherUserToken, 600, TimeUnit.SECONDS);
        stringRedisTemplate.opsForHash().putAll("login:merchant:" + merchantToken,
                Map.of("id", "1", "name", "upload-merchant-test", "shopId", "1"));
        stringRedisTemplate.expire("login:merchant:" + merchantToken, 600, TimeUnit.SECONDS);
    }

    @AfterEach
    void cleanup() {
        stringRedisTemplate.delete("login:token:" + userToken);
        stringRedisTemplate.delete("login:token:" + otherUserToken);
        stringRedisTemplate.delete("login:merchant:" + merchantToken);
        Path root = root();
        for (String path : createdPaths) {
            try {
                Files.deleteIfExists(root.resolve(path.replaceFirst("^/+", "")).normalize());
            } catch (Exception ignored) {
            }
        }
        createdPaths.clear();
    }

    @Test
    void anonymousRequests_areRejectedWith401() throws Exception {
        mockMvc.perform(multipart("/upload/blog").file(pngFile("anon.png")))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/upload/blog").param("name", "/blogs/1/2/x.jpg"))
                .andExpect(status().isUnauthorized());
        // 旧的 GET 删除入口已移除（防止预取/CSRF 式误删）
        mockMvc.perform(get("/upload/blog/delete").param("name", "/blogs/1/2/x.jpg").header("authorization", userToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void userToken_canUploadAndDeleteOwnFile() throws Exception {
        JsonNode uploaded = upload(userToken, pngFile("photo.png"));
        assertTrue(uploaded.get("success").asBoolean(), "登录用户应可上传");
        String path = uploaded.get("data").asText();
        assertTrue(path.matches("^/blogs/\\d{1,2}/\\d{1,2}/[0-9a-fA-F-]{36}\\.png$"), "返回受控路径: " + path);
        createdPaths.add(path);
        Path saved = root().resolve(path.replaceFirst("^/+", "")).normalize();
        assertTrue(Files.exists(saved), "文件应落盘");

        // 其他登录用户不能删除本人上传的文件
        MvcResult foreign = mockMvc.perform(delete("/upload/blog")
                        .param("name", path).header("authorization", otherUserToken))
                .andExpect(status().isOk()).andReturn();
        assertFalse(objectMapper.readTree(foreign.getResponse().getContentAsString()).get("success").asBoolean(),
                "他人不得删除本人上传的图片");
        assertTrue(Files.exists(saved), "被拒绝的删除不得影响文件");

        MvcResult deleted = mockMvc.perform(delete("/upload/blog")
                        .param("name", path).header("authorization", userToken))
                .andExpect(status().isOk()).andReturn();
        assertTrue(objectMapper.readTree(deleted.getResponse().getContentAsString()).get("success").asBoolean());
        assertFalse(Files.exists(saved), "删除后文件应不存在");

        // 归属记录随文件删除，再删一次应被拒绝
        MvcResult again = mockMvc.perform(delete("/upload/blog")
                        .param("name", path).header("authorization", userToken))
                .andExpect(status().isOk()).andReturn();
        assertFalse(objectMapper.readTree(again.getResponse().getContentAsString()).get("success").asBoolean());
    }

    @Test
    void merchantToken_canUpload() throws Exception {
        JsonNode uploaded = upload(merchantToken, pngFile("shop.png"));
        assertTrue(uploaded.get("success").asBoolean(), "持商家 token 的管理端图片上传应可用");
        String path = uploaded.get("data").asText();
        createdPaths.add(path);
    }

    @Test
    void invalidType_traversalPath_andOversize_areRejected() throws Exception {
        JsonNode badType = upload(userToken,
                new MockMultipartFile("file", "evil.txt", "text/plain", "hello".getBytes()));
        assertFalse(badType.get("success").asBoolean());
        assertTrue(badType.get("errorMsg").asText().contains("只支持"));

        MvcResult traversal = mockMvc.perform(delete("/upload/blog")
                        .param("name", "../../pom.xml").header("authorization", userToken))
                .andExpect(status().isOk()).andReturn();
        JsonNode traversalBody = objectMapper.readTree(traversal.getResponse().getContentAsString());
        assertFalse(traversalBody.get("success").asBoolean());
        assertTrue(traversalBody.get("errorMsg").asText().contains("错误的文件名称"));

        byte[] oversize = new byte[10 * 1024 * 1024 + 1];
        JsonNode tooBig = upload(userToken, new MockMultipartFile("file", "big.png", "image/png", oversize));
        assertFalse(tooBig.get("success").asBoolean());
        assertTrue(tooBig.get("errorMsg").asText().contains("10MB"));
    }

    private JsonNode upload(String token, MockMultipartFile file) throws Exception {
        MvcResult result = mockMvc.perform(multipart("/upload/blog").file(file)
                        .header("authorization", token))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private MockMultipartFile pngFile(String name) {
        return new MockMultipartFile("file", name, "image/png", new byte[]{(byte) 0x89, 'P', 'N', 'G'});
    }

    private Path root() {
        return Paths.get(uploadDir).toAbsolutePath().normalize();
    }
}
