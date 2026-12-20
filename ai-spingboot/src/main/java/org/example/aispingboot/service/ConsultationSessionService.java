package org.example.aispingboot.service;

import cn.hutool.core.date.DateUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.example.aispingboot.DTO.command.ConsultationSessionCreateDTO;
import org.example.aispingboot.entity.ConsultationSession;
import org.example.aispingboot.entity.User;
import org.example.aispingboot.exception.BusinessException;
import org.example.aispingboot.mapper.ConsultationSessionMapper;
import org.example.aispingboot.mapper.UserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class ConsultationSessionService {
    @Autowired
    private UserMapper userMapper;

    @Autowired
    private ConsultationSessionMapper consultationSessionMapper;

    @Autowired(required = false)
    private org.springframework.ai.chat.memory.ChatMemory chatMemory;

    public ConsultationSession createSession(Long userId, ConsultationSessionCreateDTO createDTO) {
        // 验证用户是否存在
        User user =userMapper.selectById(userId);
        if (user != null) {
            // 创建会话记录
             ConsultationSession session = ConsultationSession.builder()
                    .userId(userId)
                    .sessionTitle(createDTO.getSessionTitle())
                    .startedAt(LocalDateTime.now())
                    .build();
            // 如果未提供标题
            if (StrUtil.isBlank(createDTO.getSessionTitle())) {
                session.setSessionTitle(String.format("宁渡AI助手 - " + DateUtil.format(LocalDateTime.now(), "MM-dd HH:mm")));
            }

            // 插入记录
            consultationSessionMapper.insert(session);
            return session;
        }

        return null;
    }

    // 查询用户的会话列表（置顶优先，按开始时间倒序）
    public List<ConsultationSession> listSessionsByUser(Long userId) {
        LambdaQueryWrapper<ConsultationSession> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(ConsultationSession::getUserId, userId)
                .orderByDesc(ConsultationSession::getPinned)
                .orderByDesc(ConsultationSession::getStartedAt);
        return consultationSessionMapper.selectList(queryWrapper);
    }

    // 校验会话归属当前用户，不存在或不属于当前用户一律拒绝
    public ConsultationSession getOwnedSession(Long userId, Long sessionId) {
        ConsultationSession session = consultationSessionMapper.selectById(sessionId);
        if (session == null || !session.getUserId().equals(userId)) {
            throw new BusinessException("会话不存在或无权访问");
        }
        return session;
    }

    // 更新会话（重命名/置顶，校验属主）
    public void updateSession(Long userId, Long sessionId, String title, Boolean pinned) {
        ConsultationSession session = consultationSessionMapper.selectById(sessionId);
        if (session == null || !session.getUserId().equals(userId)) {
            throw new BusinessException("会话不存在或无权操作");
        }
        if (title != null && !title.isBlank()) {
            session.setSessionTitle(title);
        }
        if (pinned != null) {
            session.setPinned(pinned ? 1 : 0);
        }
        consultationSessionMapper.updateById(session);
    }

    // 删除会话（校验属主，消息随外键级联删除）
    public void deleteSession(Long userId, Long sessionId) {
        ConsultationSession session = consultationSessionMapper.selectById(sessionId);
        if (session == null || !session.getUserId().equals(userId)) {
            throw new BusinessException("会话不存在或无权操作");
        }
        consultationSessionMapper.deleteById(sessionId);
        clearMemory(userId, sessionId);
    }

    // 清空用户全部会话
    public void clearSessions(Long userId) {
        List<ConsultationSession> sessions = consultationSessionMapper.selectList(
                new LambdaQueryWrapper<ConsultationSession>().eq(ConsultationSession::getUserId, userId));
        consultationSessionMapper.delete(new LambdaQueryWrapper<ConsultationSession>()
                .eq(ConsultationSession::getUserId, userId));
        for (ConsultationSession session : sessions) {
            clearMemory(userId, session.getId());
        }
    }

    // 释放已删除会话占用的对话记忆，避免已删会话继续被带入上下文/内存泄漏
    private void clearMemory(Long userId, Long sessionId) {
        if (chatMemory == null || userId == null || sessionId == null) {
            return;
        }
        chatMemory.clear(org.example.aispingboot.AiService.PsychologicalSupportService
                .conversationIdForUser(userId, sessionId));
    }
}
