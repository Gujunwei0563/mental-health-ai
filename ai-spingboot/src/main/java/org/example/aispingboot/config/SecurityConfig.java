package org.example.aispingboot.config;

import cn.hutool.core.text.AntPathMatcher;
import org.example.aispingboot.util.JwtAuthticationFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {
    private static final AntPathMatcher antPathMatcher = new AntPathMatcher();

    @Value("${app.cors.allowed-origin-patterns:http://localhost:*,http://127.0.0.1:*}")
    private String allowedOriginPatterns;

    private static final String[] PUBLIC_GET_PATHS = {
            "/",
            "/error",
            "/api/test",
            "/api/psychological-chat/hot-questions",
            "/api/psychological-chat/topics",
            // 游客体验：无需登录，按 guestId + IP 每日限额（见 GuestChat controller）
            "/api/guest/quota"
    };

    private static final String[] PUBLIC_POST_PATHS = {
            "/api/user/login",
            "/api/user/add",
            "/api/auth/refresh",
            "/api/guest/stream"
    };

    /**
     * 游客可浏览的只读接口（仅限 GET）。写接口与个人数据（records/trend/stats/favorites/history）
     * 都不在此列，仍需登录。
     */
    private static final String[] GUEST_READ_PATHS = {
            "/api/assessments/categories",
            "/api/assessments",
            "/api/emotions/meta",
            "/api/knowledge/categories",
            "/api/knowledge/hot-keywords",
            "/api/knowledge/articles",
            "/api/crisis/resources"
    };

    /** 游客可浏览的详情接口：量表详情为数字 id，文章详情为 UUID */
    private static final String GUEST_ASSESSMENT_DETAIL = "/api/assessments/\\d+";
    private static final String GUEST_ARTICLE_DETAIL = "/api/knowledge/articles/[0-9a-fA-F\\-]+";

    public static Boolean isPublicPATH(String requestUri) {
        return isPublicPATH(HttpMethod.GET.name(), requestUri);
    }

    public static Boolean isPublicPATH(String method, String requestUri) {
        if (requestUri == null) {
            return false;
        }
        // /error 需要支持所有 HTTP 方法以便异常处理转发
        if ("/error".equals(requestUri)) {
            return true;
        }
        if (HttpMethod.POST.matches(method)) {
            for (String publicPath : PUBLIC_POST_PATHS) {
                if (antPathMatcher.match(publicPath, requestUri)) {
                    return true;
                }
            }
            return false;
        }
        if (!HttpMethod.GET.matches(method)) {
            return false;
        }
        for (String publicPath : PUBLIC_GET_PATHS) {
            if (antPathMatcher.match(publicPath, requestUri)) {
                return true;
            }
        }
        // 注意：records 路径需精确排除，不能被子串匹配误放行
        if (requestUri.startsWith("/api/assessments/records")) return false;
        if (requestUri.startsWith("/api/knowledge/favorites") || requestUri.startsWith("/api/knowledge/history")) return false;
        for (String readPath : GUEST_READ_PATHS) {
            if (antPathMatcher.match(readPath, requestUri)) {
                return true;
            }
        }
        return requestUri.matches(GUEST_ASSESSMENT_DETAIL) || requestUri.matches(GUEST_ARTICLE_DETAIL);
    }

    @Bean
    public JwtAuthticationFilter jwtAuthticationFilter() {
        return new JwtAuthticationFilter();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        List<String> origins = Arrays.stream(allowedOriginPatterns.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
        configuration.setAllowedOriginPatterns(origins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Guest-Mode"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // 允许前后端分离部署时的跨域预检请求
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                // 禁用CSRF保护 （API服务通常不需要）
                .csrf(AbstractHttpConfigurer::disable)
                // 配置会话管理为无状态（JWT需要）
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // 配置请求的授权规则
                .authorizeHttpRequests(auth -> auth
                        // 公开路径 + 游客只读接口统一由 isPublicPATH(method, uri) 判断，与 JwtFilter 的 shouldNotFilter 保持一致
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(request -> isPublicPATH(request.getMethod(), request.getRequestURI())).permitAll()
                        // 其他请求都需要认证
                        .anyRequest().authenticated()
                )
                // 添加JWT认证过滤器
                .addFilterBefore(jwtAuthticationFilter(), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}