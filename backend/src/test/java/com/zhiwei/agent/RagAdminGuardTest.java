package com.zhiwei.agent;

import com.zhiwei.agent.rag.RagAdminController;
import com.zhiwei.dto.Result;
import com.zhiwei.dto.UserDTO;
import com.zhiwei.utils.UserHolder;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * RAG 管理接口权限测试（2026-12-29）：不在 agent.rag.admin-user-ids 白名单内的登录用户
 * 不能触发付费 embedding 的灌库或检索接口。
 *
 * @author xiongjie
 * @since 2026-12-29
 */
@SpringBootTest
class RagAdminGuardTest {

    @Resource
    private RagAdminController ragAdminController;

    @AfterEach
    void cleanup() {
        UserHolder.removeUser();
    }

    @Test
    void nonAdmin_cannotIngestOrSearch() {
        UserDTO user = new UserDTO();
        user.setId(9_600_001L);
        user.setNickName("not-admin");
        UserHolder.saveUser(user);

        Result ingest = ragAdminController.ingest();
        assertFalse(Boolean.TRUE.equals(ingest.getSuccess()));
        assertTrue(ingest.getErrorMsg().contains("无权限"));

        Result search = ragAdminController.search("咖啡", 4);
        assertFalse(Boolean.TRUE.equals(search.getSuccess()));
        assertTrue(search.getErrorMsg().contains("无权限"));
    }
}
