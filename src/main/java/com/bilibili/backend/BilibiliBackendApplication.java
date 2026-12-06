package com.bilibili.backend;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 仿 bilibili 视频网站后端启动类。
 *
 * <p>仿 bilibili 后端入口：自动扫描 Mapper，注册分页插件，接口统一前缀 /api。</p>
 */
@SpringBootApplication
@MapperScan("com.bilibili.backend.mapper")
@EnableScheduling
public class BilibiliBackendApplication {

    public static void main(String[] args) {
        SpringApplication.run(BilibiliBackendApplication.class, args);
    }

    /** MyBatis Plus 分页插件（MySQL 方言，H2 MySQL 模式同样适用） */
    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
        return interceptor;
    }
}
