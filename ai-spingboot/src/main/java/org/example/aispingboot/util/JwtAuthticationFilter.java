package org.example.aispingboot.util;

import com.auth0.jwt.exceptions.JWTVerificationException;
import lombok.extern.slf4j.Slf4j;
import com.auth0.jwt.exceptions.TokenExpiredException;
import jakarta.annotation.Resource;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.example.aispingboot.DTO.response.UserLoginResponseDTO;
import org.example.aispingboot.common.ResultCode;
import org.example.aispingboot.config.SecurityConfig;
import org.example.aispingboot.enumClass.UserStatus;
import org.example.aispingboot.service.CacheService;
import org.example.aispingboot.service.UserService;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.List;

@Slf4j
public class JwtAuthticationFilter extends OncePerRequestFilter {
    @Resource
    private UserService userService;

    @Resource
    private CacheService cacheService;
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        // 检查是否为公开路径（含 HTTP Method 校验）
        return SecurityConfig.isPublicPATH(request.getMethod(), request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        // 1. 提取 JWT token
        String token = JwtTokenUtil.extractTokenFromRequest(request);
        if (StringUtils.hasText(token)) {
            // 2. 验证token并获取用户信息
            JwtTokenUtil.TokenVerificationResult validationResult;
            try {
                validationResult = JwtTokenUtil.validateToken(token);
            } catch (TokenExpiredException e) {
                // token 已过期：返回 401，前端据此清理凭证并跳转登录页
                clearSecurityContext();
                ResponseUtil.writeError(response, ResultCode.TOKEN_EXPIRED);
                return;
            } catch (JWTVerificationException e) {
                // 签名无效或格式错误
                clearSecurityContext();
                ResponseUtil.writeError(response, ResultCode.TOKEN_INVALID);
                return;
            }
            if (validationResult != null && validationResult.isValid()) {
                // Fail-closed：检查 token 是否仍在 Redis 中（未被登出）。Redis 不可用时拒绝放行，防止已吊销凭证重新生效
                boolean tokenValid;
                try {
                    tokenValid = cacheService.isTokenValid(token);
                } catch (DataAccessException e) {
                    log.error("Redis 不可用，拒绝鉴权放行（fail-closed）", e);
                    clearSecurityContext();
                    ResponseUtil.writeError(response, ResultCode.SYSTEM_ERROR);
                    return;
                }
                if (!tokenValid) {
                    clearSecurityContext();
                    ResponseUtil.writeError(response, ResultCode.TOKEN_INVALID);
                    return;
                }
                // 3. 查询用户信息验证用户的状态（避免用户不存在时抛 BusinessException 导致 500）
                UserLoginResponseDTO.UserDetailResponseDTO user = null;
                try {
                    user = userService.getUserById(validationResult.getUserId());
                } catch (RuntimeException ignored) {
                    user = null;
                }
                if (user != null && UserStatus.NORMAL.getCode().equals(user.getStatus())) {
                    // 4. 创建Spring Security认证对象
                    List<SimpleGrantedAuthority> authorities = Collections.singletonList(
                            new SimpleGrantedAuthority("ROLE_" + validationResult.getRoleType())
                    );

                    // 创建UsernamePasswordAuthenticationToken对象
                     UsernamePasswordAuthenticationToken authcation = new UsernamePasswordAuthenticationToken(
                            validationResult.getUsername(), // 用户名作为主体
                            null,
                            authorities
                    );

                     // 设置认证信息到Spring Securtity上下文
                    SecurityContextHolder.getContext().setAuthentication(authcation);

                    // 将token存储到请求属性中
                    request.setAttribute("jwtToken", token);
                } else {
                    clearSecurityContext();
                    ResponseUtil.writeError(response, ResultCode.TOKEN_ACCESS_FORBIDDEN);
                    return;
                }
            } else {
                clearSecurityContext();
                ResponseUtil.writeError(response, ResultCode.TOKEN_INVALID);
                return;
            }
        } else {
            // 清理上下文
            clearSecurityContext();
            ResponseUtil.writeError(response, ResultCode.ACCESS_UNAUTHORIZED);
            return;
        }
        // 继续过滤器链
        chain.doFilter(request, response);
    }

    // 清理Spring Security上下文
    private void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }
}
