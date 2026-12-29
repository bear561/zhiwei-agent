package com.zhiwei.controller;

import cn.hutool.core.util.StrUtil;
import com.zhiwei.dto.Result;
import com.zhiwei.utils.RedisConstants;
import com.zhiwei.utils.UserHolder;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * 图片上传与删除（2026-12-23 加固，2026-12-29 增加归属校验）：
 * 仅允许 JPG/PNG/WebP/GIF（按 Content-Type）、单张 ≤10MB、落盘路径经 normalize 校验限定在上传根目录；
 * 删除仅接受本系统生成的安全相对路径（防路径穿越），且只有上传者本人（C 端用户或对应商家）才能删除。
 * 鉴权见 UploadAuthInterceptor；归属记录在 Redis upload:owner:<path>（7 天）。
 *
 * @author xiongjie
 * @since 2026-11-30
 */
@Slf4j
@RestController
@RequestMapping("upload")
public class UploadController {

    private static final Map<String, String> CONTENT_TYPE_EXT = Map.of(
            "image/jpeg", "jpg",
            "image/jpg", "jpg",
            "image/png", "png",
            "image/webp", "webp",
            "image/gif", "gif"
    );
    private static final Pattern SAFE_BLOG_PATH = Pattern.compile(
            "^/blogs/\\d{1,2}/\\d{1,2}/[0-9a-fA-F-]{36}\\.(jpg|jpeg|png|webp|gif)$");
    private static final long MAX_FILE_BYTES = 10L * 1024 * 1024;
    private static final long OWNER_TTL_DAYS = 7;

    // 上传落盘目录外置配置（monorepo 下指向 frontend/public/imgs，Vite dev 直接伺服）
    @Value("${zhiwei.upload.image-dir}")
    private String imageUploadDir;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @PostMapping("blog")
    public Result uploadImage(@RequestParam("file") MultipartFile image, HttpServletRequest request) {
        if (image == null || image.isEmpty()) {
            return Result.fail("请选择图片");
        }
        if (image.getSize() > MAX_FILE_BYTES) {
            return Result.fail("单张图片不能超过 10MB");
        }
        String contentType = image.getContentType();
        String ext = contentType == null ? null : CONTENT_TYPE_EXT.get(contentType.toLowerCase(Locale.ROOT));
        if (ext == null) {
            return Result.fail("只支持 JPG/PNG/WebP/GIF 图片");
        }
        try {
            String fileName = createNewFileName(ext);
            Path root = uploadRoot();
            Path target = root.resolve(fileName.replaceFirst("^/+", "")).normalize();
            if (!target.startsWith(root)) {
                return Result.fail("错误的文件路径");
            }
            Files.createDirectories(target.getParent());
            try (InputStream in = image.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
            // 记录归属：删除时只允许上传者本人操作
            String owner = ownerIdentity(request);
            if (owner != null) {
                stringRedisTemplate.opsForValue().set(RedisConstants.UPLOAD_OWNER_KEY + fileName, owner,
                        OWNER_TTL_DAYS, TimeUnit.DAYS);
            }
            log.debug("文件上传成功，{}", fileName);
            return Result.ok(fileName);
        } catch (IOException e) {
            throw new RuntimeException("文件上传失败", e);
        }
    }

    @DeleteMapping("blog")
    public Result deleteBlogImg(@RequestParam("name") String filename, HttpServletRequest request) {
        // 只接受 createNewFileName 生成的格式，阻断 ../ 等路径穿越
        if (StrUtil.isBlank(filename) || !SAFE_BLOG_PATH.matcher(filename).matches()) {
            return Result.fail("错误的文件名称");
        }
        Path root = uploadRoot();
        Path target = root.resolve(filename.replaceFirst("^/+", "")).normalize();
        if (!target.startsWith(root)) {
            return Result.fail("错误的文件名称");
        }
        // 归属校验：没有归属记录（如种子图、记录过期）或归属不符一律拒绝
        String owner = stringRedisTemplate.opsForValue().get(RedisConstants.UPLOAD_OWNER_KEY + filename);
        String current = ownerIdentity(request);
        if (owner == null || current == null || !owner.equals(current)) {
            return Result.fail("无权删除该图片");
        }
        try {
            Files.deleteIfExists(target);
            stringRedisTemplate.delete(RedisConstants.UPLOAD_OWNER_KEY + filename);
            return Result.ok();
        } catch (IOException e) {
            throw new RuntimeException("删除图片失败", e);
        }
    }

    /**
     * 当前操作者标识：C 端用户 u:<userId>，商家 m:<shopId>（商家上传时 MerchantHolder 未写入，按 token 查登录态）
     */
    private String ownerIdentity(HttpServletRequest request) {
        if (UserHolder.getUser() != null) {
            return "u:" + UserHolder.getUser().getId();
        }
        String token = request.getHeader("authorization");
        if (StrUtil.isNotBlank(token)) {
            Object shopId = stringRedisTemplate.opsForHash().get(RedisConstants.LOGIN_MERCHANT_KEY + token, "shopId");
            if (shopId != null) {
                return "m:" + shopId;
            }
        }
        return null;
    }

    private Path uploadRoot() {
        return Paths.get(imageUploadDir).toAbsolutePath().normalize();
    }

    private String createNewFileName(String ext) {
        String name = UUID.randomUUID().toString();
        int hash = name.hashCode();
        int d1 = hash & 0xF;
        int d2 = (hash >> 4) & 0xF;
        return StrUtil.format("/blogs/{}/{}/{}.{}", d1, d2, name, ext);
    }
}
