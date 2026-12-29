package com.zhiwei.agent.dto;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.metadata.Usage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 流式 usage 累加口径测试（2026-12-29 探针实测行为）：
 * 同一轮内重复相同 usage 快照只记一次，工具循环进入下一轮出现新快照时累加；路由/一次性调用单独相加。
 *
 * @author xiongjie
 * @since 2026-12-29
 */
class UsageSinkTest {

    @Test
    void accumulatesEachModelRoundOnce() {
        UsageSink sink = new UsageSink();
        Usage round1 = usage(2497, 23);
        for (int i = 0; i < 9; i++) {
            sink.capture(round1);
        }
        sink.capture(usage(5031, 64));
        sink.capture(usage(5031, 64));
        sink.capture(usage(7600, 97));
        // 无效快照与 null 不计入
        sink.capture(usage(0, 0));
        sink.capture(null);
        assertEquals(2497 + 5031 + 7600, sink.promptTokens());
        assertEquals(23 + 64 + 97, sink.completionTokens());
        assertTrue(sink.hasUsage());
    }

    @Test
    void routerTokensAreAddedToStreamTokens() {
        UsageSink sink = new UsageSink();
        sink.capture(usage(120, 45));
        sink.addTokens(30, 5);
        assertEquals(150, sink.promptTokens());
        assertEquals(50, sink.completionTokens());
        UsageSink empty = new UsageSink();
        assertFalse(empty.hasUsage());
    }

    private static Usage usage(Integer prompt, Integer completion) {
        return new Usage() {
            @Override
            public Integer getPromptTokens() {
                return prompt;
            }

            @Override
            public Integer getCompletionTokens() {
                return completion;
            }

            @Override
            public Object getNativeUsage() {
                return null;
            }
        };
    }
}
