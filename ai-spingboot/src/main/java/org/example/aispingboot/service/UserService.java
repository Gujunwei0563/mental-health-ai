package org.example.aispingboot.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import jakarta.annotation.Resource;
import org.example.aispingboot.AiService.PsychologicalSupportService;
import org.example.aispingboot.DTO.command.ProfileUpdateCommandDTO;
import org.example.aispingboot.DTO.command.SettingsUpdateCommandDTO;
import org.example.aispingboot.DTO.command.UserLoginCommandDTO;
import org.example.aispingboot.DTO.command.UserRegisterCommandDTO;
import org.example.aispingboot.DTO.response.UserLoginResponseDTO;
import org.example.aispingboot.common.Result;
import org.example.aispingboot.entity.AssessmentRecord;
import org.example.aispingboot.entity.ConsultationMessage;
import org.example.aispingboot.entity.ConsultationSession;
import org.example.aispingboot.entity.EmotionCheckin;
import org.example.aispingboot.entity.KnowledgeViewHistory;
import org.example.aispingboot.entity.User;
import org.example.aispingboot.entity.UserFavorite;
import org.example.aispingboot.entity.UserSettings;
import org.example.aispingboot.enumClass.UserType;
import org.example.aispingboot.exception.BusinessException;
import org.example.aispingboot.mapper.AssessmentRecordMapper;
import org.example.aispingboot.mapper.ConsultationMessageMapper;
import org.example.aispingboot.mapper.ConsultationSessionMapper;
import org.example.aispingboot.mapper.EmotionCheckinMapper;
import org.example.aispingboot.mapper.KnowledgeViewHistoryMapper;
import org.example.aispingboot.mapper.UserFavoriteMapper;
import org.example.aispingboot.mapper.UserMapper;
import org.example.aispingboot.mapper.UserSettingsMapper;
import org.example.aispingboot.service.CacheService;
import org.example.aispingboot.service.convert.UserConvert;
import org.example.aispingboot.util.JwtTokenUtil;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class UserService {
    @Resource
    private UserMapper userMapper;

    @Resource
    private CacheService cacheService;

    @Resource
    private AuthService authService;

    @Resource
    private org.example.aispingboot.config.JwtConfig jwtConfig;

    @Resource
    private ConsultationSessionMapper consultationSessionMapper;
    @Resource
    private ConsultationMessageMapper consultationMessageMapper;
    @Resource
    private EmotionCheckinMapper emotionCheckinMapper;
    @Resource
    private AssessmentRecordMapper assessmentRecordMapper;
    @Resource
    private UserFavoriteMapper userFavoriteMapper;
    @Resource
    private KnowledgeViewHistoryMapper knowledgeViewHistoryMapper;
    @Resource
    private UserSettingsMapper userSettingsMapper;

    @Resource
    private org.springframework.ai.chat.memory.ChatMemory chatMemory;

    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    public UserLoginResponseDTO login(UserLoginCommandDTO commandDTO) {
        String account = commandDTO.getUsername() == null ? "" : commandDTO.getUsername().trim();
        // 构建查询条件（支持用户名、邮箱或手机号登录）
        LambdaQueryWrapper<User> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(User::getUsername, account)
                .or()
                .eq(User::getEmail, account)
                .or()
                .eq(User::getPhone, account);
        // 登录失败限速：同一账号连续失败 5 次锁定 15 分钟，防止撞库
        if (cacheService.isLoginLocked(account)) {
            throw new BusinessException("登录失败次数过多，请 15 分钟后再试");
        }

        // 调用MP API查询
        List<User> matched = userMapper.selectList(queryWrapper);
        User user = matched.isEmpty() ? null : matched.get(0);

        // 同时按真实用户 ID 限速，防止切换用户名/邮箱/手机号或大小写绕过锁定
        if (user != null && cacheService.isLoginLocked("uid:" + user.getId())) {
            throw new BusinessException("登录失败次数过多，请 15 分钟后再试");
        }

        // 用户不存在与密码错误统一提示，避免账号枚举
        String inputPassword = commandDTO.getPassword() == null ? "" : commandDTO.getPassword().trim();
        if (user == null || !passwordEncoder.matches(inputPassword, user.getPassword())) {
            cacheService.recordLoginFailure(account);
            if (user != null) {
                cacheService.recordLoginFailure("uid:" + user.getId());
            }
            throw new BusinessException("密码或用户名输入有误");
        }

        // 检查用户的状态
        if (!user.isActive()) {
            throw new BusinessException("用户已被禁用，请联系管理员");
        }
        cacheService.clearLoginFailures(account);
        cacheService.clearLoginFailures("uid:" + user.getId());
        if (user.getUsername() != null) cacheService.clearLoginFailures(user.getUsername());
        if (user.getEmail() != null) cacheService.clearLoginFailures(user.getEmail());
        if (user.getPhone() != null) cacheService.clearLoginFailures(user.getPhone());

        // 生成 access token 与 refresh token
        String token = JwtTokenUtil.generateToken(user.getId(), user.getUsername(), user.getUserType());
        cacheService.saveToken(token, user.getId(), jwtConfig.getExpiration());
        String refreshToken = authService.generateAndSaveRefreshToken(user.getId());
        UserLoginResponseDTO.UserDetailResponseDTO userInfo = UserConvert.entityToDetailResponse(user);
        return UserConvert.entityToLoginResponse(token, refreshToken, userInfo);
    }

    // 登出：同时失效 access token 与 refresh token
    public void logout(String token, String refreshToken) {
        if (token != null && !token.isBlank()) {
            cacheService.removeToken(token);
        }
        if (refreshToken != null && !refreshToken.isBlank()) {
            cacheService.removeRefreshToken(refreshToken);
        }
    }

    public UserLoginResponseDTO.UserDetailResponseDTO register(UserRegisterCommandDTO commandDTO) {
        // 验证密码是否一致
        if (!commandDTO.getPassword().equals(commandDTO.getConfirmPassword())) {
            throw new BusinessException("两次输入密码不一致");
        }

        // 检查用户名是否存在
        LambdaQueryWrapper<User> userNameQuery =  new LambdaQueryWrapper<>();
        userNameQuery.eq(User::getUsername, commandDTO.getUsername());
        if (userMapper.selectCount(userNameQuery) > 0) {
            throw new BusinessException("用户名已存在");
        }

        // 检查邮箱是否存在
        LambdaQueryWrapper<User> emailQuery = new LambdaQueryWrapper<>();
        emailQuery.eq(User::getEmail, commandDTO.getEmail());
        if (userMapper.selectCount(emailQuery) > 0) {
            throw new BusinessException("邮箱已存在");
        }

        // 若传入手机号，校验手机号是否已被绑定
        if (commandDTO.getPhone() != null && !commandDTO.getPhone().isBlank()) {
            String phone = commandDTO.getPhone().trim();
            commandDTO.setPhone(phone);
            if (userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getPhone, phone)) > 0) {
                throw new BusinessException("手机号已被注册");
            }
        } else {
            commandDTO.setPhone(null);
        }

        // 角色只能由服务端赋值：注册接口一律创建普通用户，禁止客户端自选管理员
        commandDTO.setUserType(UserType.USER.getCode());

        // 创建用户
        String password = commandDTO.getPassword().trim();
        String encodedPassword = passwordEncoder.encode(password);
        User user = UserConvert.registerCommandToEntity(commandDTO, encodedPassword);

        // 插入数据库（并发注册相同用户名/邮箱/手机号时唯一索引冲突，转为业务提示而非 500）
        try {
            userMapper.insert(user);
        } catch (DuplicateKeyException e) {
            throw new BusinessException("用户名、邮箱或手机号已被注册");
        }

        return UserConvert.entityToDetailResponse(user);
    }

    public UserLoginResponseDTO.UserDetailResponseDTO getUserById(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        return UserConvert.entityToDetailResponse(user);
    }

    // 个人中心仪表盘
    public Map<String, Object> dashboard(Long userId) {
        List<ConsultationSession> sessions = consultationSessionMapper.selectList(
                new LambdaQueryWrapper<ConsultationSession>().eq(ConsultationSession::getUserId, userId));
        List<Long> sessionIds = sessions.stream().map(ConsultationSession::getId).collect(Collectors.toList());
        long messages = 0;
        if (!sessionIds.isEmpty()) {
            LambdaQueryWrapper<ConsultationMessage> msgWrapper = new LambdaQueryWrapper<>();
            if (sessionIds.size() == 1) {
                msgWrapper.eq(ConsultationMessage::getSessionId, sessionIds.get(0));
            } else {
                msgWrapper.in(ConsultationMessage::getSessionId, sessionIds);
            }
            messages = consultationMessageMapper.selectCount(msgWrapper);
        }
        long assessments = assessmentRecordMapper.selectCount(
                new LambdaQueryWrapper<AssessmentRecord>().eq(AssessmentRecord::getUserId, userId));
        long checkins = emotionCheckinMapper.selectCount(
                new LambdaQueryWrapper<EmotionCheckin>().eq(EmotionCheckin::getUserId, userId));
        List<EmotionCheckin> lastCheckins = emotionCheckinMapper.selectList(new LambdaQueryWrapper<EmotionCheckin>()
                .eq(EmotionCheckin::getUserId, userId)
                .orderByDesc(EmotionCheckin::getCheckinDate)
                .last("LIMIT 1"));
        EmotionCheckin lastCheckin = lastCheckins.isEmpty() ? null : lastCheckins.get(0);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sessions", sessionIds.size());
        result.put("messages", messages);
        result.put("assessments", assessments);
        result.put("checkins", checkins);
        // 陪伴时长（分钟）按消息量估算
        result.put("minutes", messages);
        result.put("lastMood", lastCheckin == null ? null : lastCheckin.getMood());
        return result;
    }

    // 更新个人资料
    public UserLoginResponseDTO.UserDetailResponseDTO updateProfile(Long userId, ProfileUpdateCommandDTO dto) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        boolean clearPhone = false;
        boolean clearEmail = false;
        if (dto.getNickname() != null) {
            user.setNickname(dto.getNickname());
        }
        if (dto.getRole() != null) {
            user.setRole(dto.getRole());
        }
        if (dto.getIdentity() != null) {
            user.setIdentity(dto.getIdentity());
        }
        if (dto.getPhone() != null) {
            String phone = dto.getPhone().trim();
            if (phone.isEmpty()) {
                user.setPhone(null);
                clearPhone = true;
            } else {
                Long count = userMapper.selectCount(new LambdaQueryWrapper<User>()
                        .eq(User::getPhone, phone)
                        .ne(User::getId, userId));
                if (count > 0) {
                    throw new BusinessException("该手机号已被其他账号使用");
                }
                user.setPhone(phone);
            }
        }
        if (dto.getEmail() != null) {
            String email = dto.getEmail().trim();
            if (email.isEmpty()) {
                user.setEmail(null);
                clearEmail = true;
            } else {
                Long count = userMapper.selectCount(new LambdaQueryWrapper<User>()
                        .eq(User::getEmail, email)
                        .ne(User::getId, userId));
                if (count > 0) {
                    throw new BusinessException("该邮箱已被其他账号使用");
                }
                user.setEmail(email);
            }
        }
        if (dto.getConsultationMode() != null) {
            user.setConsultationMode(dto.getConsultationMode());
        }
        if (dto.getReminder() != null) {
            user.setReminder(dto.getReminder() ? 1 : 0);
        }
        if (dto.getAnonymous() != null) {
            user.setAnonymous(dto.getAnonymous() ? 1 : 0);
        }
        user.setUpdatedAt(LocalDateTime.now());
        try {
            userMapper.updateById(user);
            // updateById 默认忽略 null 字段：清空手机号/邮箱需显式 set null
            if (clearPhone || clearEmail) {
                LambdaUpdateWrapper<User> wrapper = new LambdaUpdateWrapper<User>().eq(User::getId, userId);
                if (clearPhone) wrapper.set(User::getPhone, null);
                if (clearEmail) wrapper.set(User::getEmail, null);
                userMapper.update(null, wrapper);
            }
        } catch (DuplicateKeyException e) {
            throw new BusinessException("该手机号或邮箱已被其他账号使用");
        }
        return UserConvert.entityToDetailResponse(user);
    }

    // 获取偏好设置（无记录返回默认值）
    public Map<String, Object> getSettings(Long userId) {
        UserSettings settings = userSettingsMapper.selectById(userId);
        return settings == null ? defaultSettings() : toSettingsMap(settings);
    }

    // 更新偏好设置
    public Map<String, Object> updateSettings(Long userId, SettingsUpdateCommandDTO dto) {
        UserSettings settings = userSettingsMapper.selectById(userId);
        boolean memoryWasEnabled = settings == null
                || settings.getMemoryEnabled() == null || settings.getMemoryEnabled() == 1;
        if (settings == null) {
            settings = new UserSettings();
            settings.setUserId(userId);
            settings.setTheme("light");
            settings.setReminderTime("21:30");
            settings.setReminderEnabled(1);
            settings.setCrisisAutoDetect(1);
            settings.setShareForResearch(0);
            settings.setMemoryEnabled(1);
            settings.setUpdatedAt(LocalDateTime.now());
        }
        if (dto.getTheme() != null) {
            settings.setTheme(dto.getTheme());
        }
        if (dto.getReminderTime() != null) {
            settings.setReminderTime(dto.getReminderTime());
        }
        if (dto.getReminderEnabled() != null) {
            settings.setReminderEnabled(dto.getReminderEnabled() ? 1 : 0);
        }
        if (dto.getCrisisAutoDetect() != null) {
            settings.setCrisisAutoDetect(dto.getCrisisAutoDetect() ? 1 : 0);
        }
        if (dto.getShareForResearch() != null) {
            settings.setShareForResearch(dto.getShareForResearch() ? 1 : 0);
        }
        if (dto.getMemoryEnabled() != null) {
            settings.setMemoryEnabled(dto.getMemoryEnabled() ? 1 : 0);
        }
        settings.setUpdatedAt(LocalDateTime.now());
        boolean memoryNowEnabled = settings.getMemoryEnabled() == null || settings.getMemoryEnabled() == 1;
        if (userSettingsMapper.selectById(userId) == null) {
            try {
                userSettingsMapper.insert(settings);
            } catch (org.springframework.dao.DuplicateKeyException e) {
                userSettingsMapper.updateById(settings);
            }
        } else {
            userSettingsMapper.updateById(settings);
        }
        // 关闭长期记忆时立即清空已缓存的会话记忆，避免重新打开开关后旧上下文「复活」
        if (memoryWasEnabled && !memoryNowEnabled) {
            clearUserChatMemory(userId);
        }
        return toSettingsMap(settings);
    }

    // 清空该账号全部对话与记录（保留资料与设置）
    public void clearUserData(Long userId) {
        // 先清内存中的对话记忆，再删库（删除后 sessionId 无法再反查）
        clearUserChatMemory(userId);
        consultationSessionMapper.delete(new LambdaQueryWrapper<ConsultationSession>()
                .eq(ConsultationSession::getUserId, userId));
        emotionCheckinMapper.delete(new LambdaQueryWrapper<EmotionCheckin>()
                .eq(EmotionCheckin::getUserId, userId));
        assessmentRecordMapper.delete(new LambdaQueryWrapper<AssessmentRecord>()
                .eq(AssessmentRecord::getUserId, userId));
        userFavoriteMapper.delete(new LambdaQueryWrapper<UserFavorite>()
                .eq(UserFavorite::getUserId, userId));
        knowledgeViewHistoryMapper.delete(new LambdaQueryWrapper<KnowledgeViewHistory>()
                .eq(KnowledgeViewHistory::getUserId, userId));
    }

    // 清空该用户所有会话的 AI 对话记忆（内存 ChatMemory）
    private void clearUserChatMemory(Long userId) {
        if (chatMemory == null || userId == null) {
            return;
        }
        List<ConsultationSession> sessions = consultationSessionMapper.selectList(
                new LambdaQueryWrapper<ConsultationSession>().eq(ConsultationSession::getUserId, userId));
        for (ConsultationSession session : sessions) {
            chatMemory.clear(PsychologicalSupportService.conversationIdForUser(userId, session.getId()));
        }
    }

    // ---------- 私有工具 ----------

    private Map<String, Object> defaultSettings() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("theme", "light");
        map.put("reminderTime", "21:30");
        map.put("reminderEnabled", true);
        map.put("crisisAutoDetect", true);
        map.put("shareForResearch", false);
        map.put("memoryEnabled", true);
        return map;
    }

    private Map<String, Object> toSettingsMap(UserSettings s) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("theme", s.getTheme());
        map.put("reminderTime", s.getReminderTime());
        map.put("reminderEnabled", s.getReminderEnabled() != null && s.getReminderEnabled() == 1);
        map.put("crisisAutoDetect", s.getCrisisAutoDetect() != null && s.getCrisisAutoDetect() == 1);
        map.put("shareForResearch", s.getShareForResearch() != null && s.getShareForResearch() == 1);
        map.put("memoryEnabled", s.getMemoryEnabled() != null && s.getMemoryEnabled() == 1);
        return map;
    }
}
