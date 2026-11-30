package com.zhiwei.agent.tool;

import com.zhiwei.agent.dto.BlogBrief;
import com.zhiwei.dto.Result;
import com.zhiwei.entity.Blog;
import com.zhiwei.service.IBlogService;
import jakarta.annotation.Resource;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 笔记工具：包装现有 IBlogService。
 * queryHotBlog 内部的 isBlogLiked 对 UserHolder 为 null 已早退（游客安全），
 * Reactor 线程上 ThreadLocal 为空即跳过点赞态，无跨用户泄漏。
 *
 * @author xiongjie
 * @since 2026-11-30
 */
@Component
public class BlogTools {

    @Resource
    private IBlogService blogService;

    @Tool(description = "获取当前最热门的探店笔记列表（按点赞数降序），含标题、正文、点赞数、作者、关联店铺ID")
    public List<BlogBrief> hotBlogs() {
        Result result = blogService.queryHotBlog(1);
        if (!Boolean.TRUE.equals(result.getSuccess()) || !(result.getData() instanceof List<?> list)) {
            return List.of();
        }
        return list.stream().map(b -> BlogBrief.from((Blog) b)).toList();
    }

    @Tool(description = "根据笔记ID查询探店笔记详情：标题、正文、点赞数、评论数、作者、关联店铺ID")
    public BlogBrief getBlogById(@ToolParam(description = "笔记ID") Long id) {
        Result result = blogService.queryById(id);
        if (!Boolean.TRUE.equals(result.getSuccess()) || !(result.getData() instanceof Blog blog)) {
            return null;
        }
        return BlogBrief.from(blog);
    }
}