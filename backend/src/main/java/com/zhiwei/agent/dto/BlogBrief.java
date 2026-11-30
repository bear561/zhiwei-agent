package com.zhiwei.agent.dto;

import com.zhiwei.entity.Blog;

/**
 * 笔记工具视图（干净 DTO，不带 Result 包装）
 *
 * @author xiongjie
 * @since 2026-11-30
 */
public record BlogBrief(Long id, String title, String content, Integer liked, Integer comments,
                        String author, Long shopId) {

    public static BlogBrief from(Blog blog) {
        return new BlogBrief(blog.getId(), blog.getTitle(), blog.getContent(), blog.getLiked(),
                blog.getComments(), blog.getName(), blog.getShopId());
    }
}