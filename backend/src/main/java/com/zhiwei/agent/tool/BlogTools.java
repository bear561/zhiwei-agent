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

    private static final int HOT_CONTENT_MAX = 200;

    @Tool(description = "获取当前最热门的探店笔记列表（按点赞数降序），含标题、正文摘要（最多 200 字）、点赞数、作者、关联店铺ID；需要全文时再调用 getBlogById")
    public List<BlogBrief> hotBlogs() {
        Result result = blogService.queryHotBlog(1);
        if (!Boolean.TRUE.equals(result.getSuccess()) || !(result.getData() instanceof List<?> list)) {
            return List.of();
        }
        return list.stream().map(b -> (Blog) b).map(b -> {
            BlogBrief brief = BlogBrief.from(b);
            String content = brief.content();
            if (content != null && content.length() > HOT_CONTENT_MAX) {
                content = content.substring(0, HOT_CONTENT_MAX) + "…";
            }
            return new BlogBrief(brief.id(), brief.title(), content, brief.liked(), brief.comments(),
                    brief.author(), brief.shopId());
        }).toList();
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
