package com.zhiwei;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.EnableAspectJAutoProxy;

@EnableAspectJAutoProxy(exposeProxy = true)
@MapperScan("com.zhiwei.mapper")
@SpringBootApplication
public class ZhiWeiApplication {

    public static void main(String[] args) {
        SpringApplication.run(ZhiWeiApplication.class, args);
    }

}
