package org.td.message.config.cors;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;
import org.td.message.config.handle.GlobalExceptionHandler;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 配置跨域
 * @since : 2025-08-15
 */
@Configuration
public class CorsConfig {

    @Bean
    public CorsFilter corsFilter() {
        // 1. 配置跨域
        CorsConfiguration config = new CorsConfiguration();
        // 允许前端的源地址
        //config.addAllowedOrigin("http://113.44.157.91:8084");
        // 允许所有源地址
        //config.addAllowedOrigin("*");
        config.addAllowedOriginPattern("*");

        // 允许跨域的请求方法（GET、POST等）
        config.addAllowedMethod("*");
        // 允许跨域的请求头
        config.addAllowedHeader("*");
        // 允许携带cookie（如果需要）
        config.setAllowCredentials(true);

        // 2. 配置映射路径
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config); // 对所有接口生效

        // 3. 返回新的CorsFilter
        return new CorsFilter(source);
    }

    /**
     * 全局异常处理器
     */
    //@Bean
    public GlobalExceptionHandler globalExceptionHandler() {
        return new GlobalExceptionHandler();
    }
}
