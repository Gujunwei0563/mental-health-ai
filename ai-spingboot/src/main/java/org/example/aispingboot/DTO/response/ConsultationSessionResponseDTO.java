package org.example.aispingboot.DTO.response;

import lombok.Data;
import org.example.aispingboot.entity.ConsultationSession;

import java.time.LocalDateTime;

// 会话列表响应：只暴露前端需要的字段，避免 userId、情绪分析结果等内部数据外泄
@Data
public class ConsultationSessionResponseDTO {
    private Long id;
    private String sessionTitle;
    private LocalDateTime startedAt;
    private Integer pinned;

    public static ConsultationSessionResponseDTO from(ConsultationSession session) {
        ConsultationSessionResponseDTO dto = new ConsultationSessionResponseDTO();
        dto.setId(session.getId());
        dto.setSessionTitle(session.getSessionTitle());
        dto.setStartedAt(session.getStartedAt());
        dto.setPinned(session.getPinned());
        return dto;
    }
}
