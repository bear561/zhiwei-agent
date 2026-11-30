package com.zhiwei.agent.tool;

import com.zhiwei.dto.Result;
import com.zhiwei.service.IUserService;
import jakarta.annotation.Resource;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Component;

/**
 * 签到工具（用户级写操作）。
 * 铁律 1：userId 只从 ToolContext 取（Controller 在 servlet 线程放入），
 * 绝不读 UserHolder——工具循环跑在 Reactor 线程，ThreadLocal 不传播。
 *
 * @author xiongjie
 * @since 2026-11-30
 */
@Component
public class SignTools {

    @Resource
    private IUserService userService;

    @Tool(description = "为当前用户签到（每天一次），返回签到结果")
    public String signIn(ToolContext toolContext) {
        Result result = userService.sign(userId(toolContext));
        return Boolean.TRUE.equals(result.getSuccess()) ? "签到成功" : result.getErrorMsg();
    }

    @Tool(description = "查询当前用户本月连续签到天数")
    public Integer signCount(ToolContext toolContext) {
        Result result = userService.getSignCount(userId(toolContext));
        if (Boolean.TRUE.equals(result.getSuccess()) && result.getData() instanceof Integer count) {
            return count;
        }
        return 0;
    }

    private Long userId(ToolContext toolContext) {
        Object value = toolContext.getContext().get("userId");
        if (value instanceof Number number) {
            return number.longValue();
        }
        throw new IllegalStateException("工具上下文缺少 userId");
    }
}