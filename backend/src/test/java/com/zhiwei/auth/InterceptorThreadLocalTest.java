package com.zhiwei.auth;

import com.zhiwei.dto.UserDTO;
import com.zhiwei.utils.LoginInterceptor;
import com.zhiwei.utils.RefreshTokenInterceptor;
import com.zhiwei.utils.UserHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 登录拦截器 ThreadLocal 生命周期回归测试（2026-12-29）。
 * 不启动 Spring 容器，直接驱动拦截器，覆盖：
 * <ul>
 *   <li>异步请求（SSE 等）开始后，原始 servlet 线程必须释放用户身份；</li>
 *   <li>无 token 的请求不能继承线程上残留的身份（鉴权绕过的两道防线）。</li>
 * </ul>
 *
 * @author xiongjie
 * @since 2026-12-29
 */
class InterceptorThreadLocalTest {

    private static final String TOKEN = "t-ok";
    private static final String USER_KEY = "login:token:" + TOKEN;

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final HashOperations<String, Object, Object> hashOps = mock(HashOperations.class);
    private final RefreshTokenInterceptor refreshInterceptor = new RefreshTokenInterceptor(redis);
    private final LoginInterceptor loginInterceptor = new LoginInterceptor();

    @BeforeEach
    void setUp() {
        when(redis.opsForHash()).thenReturn(hashOps);
        when(redis.expire(anyString(), anyLong(), any(TimeUnit.class))).thenReturn(true);
        when(hashOps.entries(USER_KEY)).thenReturn(Map.<Object, Object>of("id", "1", "nickName", "u1", "icon", ""));
    }

    @AfterEach
    void tearDown() {
        UserHolder.removeUser();
    }

    @Test
    void asyncHandlingStart_mustReleaseIdentityOnWorkerThread() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("authorization", TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();

        // 1. servlet 线程：token 有效 → 用户上下文写入 ThreadLocal
        assertTrue(refreshInterceptor.preHandle(request, response, null));
        assertTrue(loginInterceptor.preHandle(request, response, null));
        assertNotNull(UserHolder.getUser());

        // 2. Controller 返回 Flux（SSE）后 Spring 调用 afterConcurrentHandlingStarted，
        //    此线程不会再执行 afterCompletion —— 身份必须在此释放
        refreshInterceptor.afterConcurrentHandlingStarted(request, response, null);
        loginInterceptor.afterConcurrentHandlingStarted(request, response, null);
        assertNull(UserHolder.getUser(), "异步开始后原始线程不得残留用户身份");
    }

    @Test
    void anonymousRequest_mustNotInheritStaleIdentity() throws Exception {
        // 模拟任意来源的身份残留（例如历史版本拦截器在异步请求后遗留）
        UserDTO stale = new UserDTO();
        stale.setId(42L);
        UserHolder.saveUser(stale);

        MockHttpServletRequest request = new MockHttpServletRequest(); // 不带 authorization
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertTrue(refreshInterceptor.preHandle(request, response, null));
        assertNull(UserHolder.getUser(), "无 token 请求进入时必须先清掉残留身份");
        assertFalse(loginInterceptor.preHandle(request, response, null));
        assertEquals(401, response.getStatus(), "匿名请求不得以残留身份通过登录校验");
    }

    @Test
    void validToken_stillPopulatesUserContext() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("authorization", TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertTrue(refreshInterceptor.preHandle(request, response, null));
        assertTrue(loginInterceptor.preHandle(request, response, null));
        assertNotNull(UserHolder.getUser());
        assertEquals(1L, UserHolder.getUser().getId());

        refreshInterceptor.afterCompletion(request, response, null, null);
        loginInterceptor.afterCompletion(request, response, null, null);
        assertNull(UserHolder.getUser(), "同步请求结束后清理上下文");
    }
}
