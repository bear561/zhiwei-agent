package com.zhiwei;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.EnableAspectJAutoProxy;

/**
 * 知味 Agent 启动类
 *
 * @author xiongjie
 * @since 2026-11-30
 */
@EnableAspectJAutoProxy(exposeProxy = true)
@MapperScan("com.zhiwei.mapper")
@SpringBootApplication
public class ZhiWeiApplication {

    public static void main(String[] args) {
        SpringApplication.run(ZhiWeiApplication.class, args);
    }

}
