package org.example.aispingboot.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.example.aispingboot.AiService.PsychologicalSupportService;
import org.example.aispingboot.DTO.response.ConsultationMessageResponseDTO;
import org.example.aispingboot.entity.ConsultationMessage;
import org.example.aispingboot.entity.ConsultationSession;
import org.example.aispingboot.exception.BusinessException;
import org.example.aispingboot.mapper.ConsultationMessageMapper;
import org.example.aispingboot.mapper.ConsultationSessionMapper;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class ConsultationMessageService {
    @Autowired
    private ConsultationMessageMapper consultationMessageMapper;

    @Autowired
    private ConsultationSessionMapper consultationSessionMapper;

    @Autowired(required = false)
    private ChatMemory chatMemory;

    public ConsultationMessage saveUserMessage(Long sessionId, String content, String emotion_tag) {
        // 构建用户消息实体
         ConsultationMessage userMessage = ConsultationMessage.builder()
            .sessionId(sessionId)
            .senderType(1)
            .messageType(1)
            .content(content)
            .emotionTag(emotion_tag)
            .createdAt(LocalDateTime.now())
            .build();

        consultationMessageMapper.insert(userMessage);
        return userMessage;
    }

    public ConsultationMessage saveAimessage(Long sessionId, String content, String aiModel) {
        ConsultationMessage message = ConsultationMessage.builder()
                .sessionId(sessionId)
                .senderType(2)
                .messageType(1)
                .content(content)
                .aiModel(aiModel)
                .createdAt(LocalDateTime.now())
                .build();
        // 插入数据库
        consultationMessageMapper.insert(message);
        return message;
    }

    public Integer getMessageCountBySessionId(Long sessionId) {
        LambdaQueryWrapper<ConsultationMessage> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(ConsultationMessage::getSessionId, sessionId);

       Long count = consultationMessageMapper.selectCount(queryWrapper);
       return count.intValue();
    }

    // 获取会话的最后一条消息
    public ConsultationMessageResponseDTO getLastMessageBySessionId(Long sessionId) {
        LambdaQueryWrapper<ConsultationMessage> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(ConsultationMessage::getSessionId, sessionId)
                .orderByDesc(ConsultationMessage::getCreatedAt)
                .orderByDesc(ConsultationMessage::getId) // created_at 为秒级精度，同秒并列时按 id 兜底
                .last("limit 1");

        ConsultationMessage lastMessage = consultationMessageMapper.selectOne(queryWrapper);
        return lastMessage != null ? convertToResponseDTO(lastMessage) : null;

    }

    // 查询会话的全部消息（按创建时间正序，同秒并列时按 id 兜底）
    public List<ConsultationMessageResponseDTO> listMessagesBySession(Long sessionId) {
        LambdaQueryWrapper<ConsultationMessage> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(ConsultationMessage::getSessionId, sessionId)
                .orderByAsc(ConsultationMessage::getCreatedAt)
                .orderByAsc(ConsultationMessage::getId);
        return consultationMessageMapper.selectList(queryWrapper).stream()
                .map(this::convertToResponseDTO)
                .collect(Collectors.toList());
    }

    private ConsultationMessageResponseDTO convertToResponseDTO(ConsultationMessage message) {
        if (message == null) {
            return null;
        }

        // 手动逐字段赋值，确保转换的准确性和可控性
        ConsultationMessageResponseDTO responseDTO = new ConsultationMessageResponseDTO();
        responseDTO.setId(message.getId());
        responseDTO.setSessionId(message.getSessionId());
        responseDTO.setSenderType(message.getSenderType());
        responseDTO.setMessageType(message.getMessageType());
        responseDTO.setContent(message.getContent());
        responseDTO.setEmotionTag(message.getEmotionTag());
        responseDTO.setAiModel(message.getAiModel());
        responseDTO.setFeedback(message.getFeedback());
        responseDTO.setCreatedAt(message.getCreatedAt());

        // 设置描述字段（通过实体方法获取）
        responseDTO.setSenderTypeDesc(message.getSenderTypeDesc());
        responseDTO.setMessageTypeDesc(message.getMessageTypeDesc());

        // 计算消息长度
        responseDTO.calculateContentLength();

        return responseDTO;
    }

    // 消息反馈（up/down/null），校验消息归属当前用户
    public void feedback(Long userId, Long messageId, String feedback) {
        if (feedback != null && !"up".equals(feedback) && !"down".equals(feedback)) {
            throw new BusinessException("反馈值无效");
        }
        ConsultationMessage message = getOwnedMessage(userId, messageId);
        message.setFeedback(feedback);
        consultationMessageMapper.updateById(message);
    }

    // 删除消息（校验消息归属当前用户）
    public void deleteMessage(Long userId, Long messageId) {
        ConsultationMessage message = getOwnedMessage(userId, messageId);
        consultationMessageMapper.deleteById(messageId);
        // 同步重建该会话的 AI 对话记忆，避免已删除的内容继续被带入后续上下文
        rebuildChatMemory(userId, message.getSessionId());
    }

    // 按数据库现存消息重建会话的 ChatMemory（删消息/会话记忆清理后保持上下文与库一致）
    private void rebuildChatMemory(Long userId, Long sessionId) {
        if (chatMemory == null || userId == null || sessionId == null) {
            return;
        }
        String conversationId = PsychologicalSupportService.conversationIdForUser(userId, sessionId);
        try {
            chatMemory.clear(conversationId);
            List<Message> rebuilt = new ArrayList<>();
            for (ConsultationMessageResponseDTO m : listMessagesBySession(sessionId)) {
                if (m.getContent() == null || m.getSenderType() == null) {
                    continue;
                }
                if (m.getSenderType() == 1) {
                    rebuilt.add(new UserMessage(m.getContent()));
                } else if (m.getSenderType() == 2) {
                    rebuilt.add(new AssistantMessage(m.getContent()));
                }
            }
            if (!rebuilt.isEmpty()) {
                chatMemory.add(conversationId, rebuilt);
            }
        } catch (Exception e) {
            // 记忆重建失败不影响消息删除，宁可清空记忆也不保留已删内容
            try {
                chatMemory.clear(conversationId);
            } catch (Exception ignored) {
            }
        }
    }

    // 查询消息并校验其所在会话属于当前用户
    private ConsultationMessage getOwnedMessage(Long userId, Long messageId) {
        ConsultationMessage message = consultationMessageMapper.selectById(messageId);
        if (message == null) {
            throw new BusinessException("消息不存在");
        }
        ConsultationSession session = consultationSessionMapper.selectById(message.getSessionId());
        if (session == null || !session.getUserId().equals(userId)) {
            throw new BusinessException("无权操作该消息");
        }
        return message;
    }
}
