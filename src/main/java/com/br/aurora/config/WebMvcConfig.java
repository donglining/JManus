package com.br.aurora.config;

import com.br.aurora.component.interceptor.LoginInterceptor;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Slf4j
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    // 通用的url排除，多数拦截器不关注
    private static final String[] EXCLUDE_URL_ARRAY = new String[] { "/favicon.ico", "/doc.html", "/swagger-ui.html",
            "/swagger-resources/**", "/v2/api-docs/**", "/v3/api-docs/**", "/webjars/**", "/ping**",
            "/api/websocket/**", "/api/swagger/**", "api/test/**", "/api/rpc/task/**" };

    // 登录相关排除路径
    private static final String[] LOGIN_EXCLUDE_URL_ARRAY = new String[] { "/api/v1/user/login", // 用户登录接口
            "/api/v1/sse", // SSE连接接口
//			"/api/v1/sendMessage", // 发送消息接口（如需要）
            "/static/**", // 静态资源
            "/error" // 错误页面
    };

    @Resource
    private LoginInterceptor loginInterceptor;

    /**
     * 重写addInterceptors方法 增加拦截/排除路径
     * @param registry
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // if (DevConfig.devMode) {
        // log.info("LoginConfiguration addInterceptors exit,devMode true");
        // return;
        // }
        // 拦截器
        fillLoginRegistration(registry);
    }

    private void fillLoginRegistration(InterceptorRegistry registry) {
        // 登录拦截器
        registry.addInterceptor(loginInterceptor)
                .addPathPatterns("/**")
                .excludePathPatterns(EXCLUDE_URL_ARRAY)
                .excludePathPatterns(LOGIN_EXCLUDE_URL_ARRAY);
        log.info("登录拦截器已配置，排除路径: 通用{}个, 登录相关{}个", EXCLUDE_URL_ARRAY.length, LOGIN_EXCLUDE_URL_ARRAY.length);
    }

    @Bean
    public WebMvcConfigurer corsConfigurer() {
        return new WebMvcConfigurer() {
            @Override
            public void addCorsMappings(CorsRegistry registry) {
                registry.addMapping("/**").allowedMethods("*");
            }
        };
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // swagger访问，需要1个favicon.ico，放在static目录
        registry.addResourceHandler("favicon.ico").addResourceLocations("classpath:/static/");
        registry.addResourceHandler("doc.html").addResourceLocations("classpath:/META-INF/resources/");
        registry.addResourceHandler("/webjars/**").addResourceLocations("classpath:/META-INF/resources/webjars/");
    }

}