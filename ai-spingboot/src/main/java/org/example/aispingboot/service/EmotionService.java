package org.example.aispingboot.service;

import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.example.aispingboot.DTO.command.EmotionCheckinCommandDTO;
import org.example.aispingboot.entity.EmotionCheckin;
import org.example.aispingboot.exception.BusinessException;
import org.example.aispingboot.mapper.EmotionCheckinMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

// 情绪打卡服务
@Service
public class EmotionService {
    @Autowired
    private EmotionCheckinMapper emotionCheckinMapper;

    // 情绪字典
    private static final List<Map<String, Object>> MOODS = List.of(
            Map.of("code", "happy", "emoji", "\uD83D\uDE0A", "label", "开心", "color", "#f2b705"),
            Map.of("code", "calm", "emoji", "\uD83D\uDE0C", "label", "平静", "color", "#5b8c7b"),
            Map.of("code", "anxious", "emoji", "\uD83D\uDE30", "label", "焦虑", "color", "#e0a33f"),
            Map.of("code", "sad", "emoji", "\uD83D\uDE22", "label", "低落", "color", "#6b8fc9"),
            Map.of("code", "angry", "emoji", "\uD83D\uDE24", "label", "烦躁", "color", "#e07a5f"),
            Map.of("code", "tired", "emoji", "\uD83D\uDE2A", "label", "疲惫", "color", "#8b7bd8"));

    private static final List<String> TAGS = List.of(
            "学习压力", "人际关系", "睡眠", "天气", "身体状态", "独处",
            "家庭", "恋爱", "经济", "未来规划", "运动", "饮食");

    // 情绪字典
    public Map<String, Object> meta() {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("moods", MOODS);
        meta.put("tags", TAGS);
        return meta;
    }

    // 新增/更新当日打卡（同一天重复提交按覆盖处理）
    public Map<String, Object> checkIn(Long userId, EmotionCheckinCommandDTO dto) {
        LocalDate checkinDate;
        try {
            checkinDate = LocalDate.parse(dto.getDate());
        } catch (Exception e) {
            throw new BusinessException("日期格式不正确，应为yyyy-MM-dd");
        }
        String tagsJson = dto.getTags() == null ? null : JSONUtil.toJsonStr(dto.getTags());
        if (tagsJson != null && tagsJson.length() > 500) {
            throw new BusinessException("标签内容过长，请精简后重试");
        }

        EmotionCheckin existing = emotionCheckinMapper.selectOne(new LambdaQueryWrapper<EmotionCheckin>()
                .eq(EmotionCheckin::getUserId, userId)
                .eq(EmotionCheckin::getCheckinDate, checkinDate));

        EmotionCheckin saved;
        if (existing != null) {
            existing.setMood(dto.getMood());
            existing.setScore(dto.getScore());
            existing.setTags(tagsJson);
            existing.setNote(dto.getNote());
            emotionCheckinMapper.updateById(existing);
            saved = existing;
        } else {
            EmotionCheckin checkin = new EmotionCheckin();
            checkin.setUserId(userId);
            checkin.setCheckinDate(checkinDate);
            checkin.setMood(dto.getMood());
            checkin.setScore(dto.getScore());
            checkin.setTags(tagsJson);
            checkin.setNote(dto.getNote());
            try {
                emotionCheckinMapper.insert(checkin);
                saved = checkin;
            } catch (org.springframework.dao.DuplicateKeyException e) {
                // 并发双击：另一个请求已插入当天记录，唯一键 uk_user_date 冲突，改为更新该记录
                EmotionCheckin concurrent = emotionCheckinMapper.selectOne(new LambdaQueryWrapper<EmotionCheckin>()
                        .eq(EmotionCheckin::getUserId, userId)
                        .eq(EmotionCheckin::getCheckinDate, checkinDate));
                if (concurrent == null) throw e;
                concurrent.setMood(dto.getMood());
                concurrent.setScore(dto.getScore());
                concurrent.setTags(tagsJson);
                concurrent.setNote(dto.getNote());
                emotionCheckinMapper.updateById(concurrent);
                saved = concurrent;
            }
        }
        return toRecordMap(saved);
    }

    // 打卡列表（按月份）
    public List<Map<String, Object>> listByMonth(Long userId, String month) {
        YearMonth ym;
        try {
            ym = month == null || month.isBlank() ? YearMonth.now(CacheService.BIZ_ZONE) : YearMonth.parse(month);
        } catch (Exception e) {
            throw new BusinessException("月份格式不正确，应为yyyy-MM");
        }
        List<EmotionCheckin> list = emotionCheckinMapper.selectList(new LambdaQueryWrapper<EmotionCheckin>()
                .eq(EmotionCheckin::getUserId, userId)
                .ge(EmotionCheckin::getCheckinDate, ym.atDay(1))
                .le(EmotionCheckin::getCheckinDate, ym.atEndOfMonth())
                .orderByAsc(EmotionCheckin::getCheckinDate));
        return list.stream().map(this::toRecordMap).collect(Collectors.toList());
    }

    // 情绪趋势（最近 days 天，逐日填充）
    public Map<String, Object> trend(Long userId, Integer days) {
        int range = days == null || days < 1 ? 30 : Math.min(days, 90);
        LocalDate start = LocalDate.now(CacheService.BIZ_ZONE).minusDays(range - 1L);

        List<EmotionCheckin> list = emotionCheckinMapper.selectList(new LambdaQueryWrapper<EmotionCheckin>()
                .eq(EmotionCheckin::getUserId, userId)
                .ge(EmotionCheckin::getCheckinDate, start));
        Map<LocalDate, EmotionCheckin> byDate = new HashMap<>();
        for (EmotionCheckin c : list) {
            byDate.put(c.getCheckinDate(), c);
        }

        List<Map<String, Object>> series = new ArrayList<>();
        for (int i = 0; i < range; i++) {
            LocalDate day = start.plusDays(i);
            Map<String, Object> point = new LinkedHashMap<>();
            point.put("date", day.toString());
            EmotionCheckin c = byDate.get(day);
            point.put("score", c == null ? null : c.getScore());
            point.put("mood", c == null ? null : c.getMood());
            series.add(point);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("series", series);
        return result;
    }

    // 统计：总打卡数、平均分、连续天数、情绪分布
    public Map<String, Object> stats(Long userId) {
        List<EmotionCheckin> all = emotionCheckinMapper.selectList(new LambdaQueryWrapper<EmotionCheckin>()
                .eq(EmotionCheckin::getUserId, userId)
                .orderByDesc(EmotionCheckin::getCheckinDate));
        int total = all.size();

        double avg = 0;
        Map<String, Long> moodCount = new LinkedHashMap<>();
        Map<LocalDate, Boolean> dateSet = new HashMap<>();
        for (EmotionCheckin c : all) {
            avg += c.getScore();
            moodCount.merge(c.getMood(), 1L, Long::sum);
            dateSet.put(c.getCheckinDate(), true);
        }
        double avgScore = total == 0 ? 0 : Math.round(avg / total * 10) / 10.0;

        // 连续打卡天数：今天没有则从昨天开始向前数（使用业务时区避免跨天偏差）
        LocalDate cursor = LocalDate.now(CacheService.BIZ_ZONE);
        if (!dateSet.containsKey(cursor)) {
            cursor = cursor.minusDays(1);
        }
        int streak = 0;
        while (dateSet.containsKey(cursor)) {
            streak++;
            cursor = cursor.minusDays(1);
        }

        List<Map<String, Object>> distribution = moodCount.entrySet().stream()
                .sorted((a, b) -> Long.compare(b.getValue(), a.getValue()))
                .map(e -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("mood", e.getKey());
                    item.put("count", e.getValue());
                    return item;
                })
                .collect(Collectors.toList());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("totalCheckins", total);
        result.put("avgScore", avgScore);
        result.put("streakDays", streak);
        result.put("moodDistribution", distribution);
        return result;
    }

    // 删除打卡记录（校验属主）
    public void delete(Long userId, Long id) {
        EmotionCheckin checkin = emotionCheckinMapper.selectById(id);
        if (checkin == null || !checkin.getUserId().equals(userId)) {
            throw new BusinessException("打卡记录不存在或无权删除");
        }
        emotionCheckinMapper.deleteById(id);
    }

    // 实体转前端结构
    private Map<String, Object> toRecordMap(EmotionCheckin c) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", c.getId());
        map.put("date", c.getCheckinDate() == null ? null : c.getCheckinDate().toString());
        map.put("mood", c.getMood());
        map.put("score", c.getScore());
        map.put("tags", c.getTags() == null ? List.of() : JSONUtil.toList(c.getTags(), String.class));
        map.put("note", c.getNote());
        return map;
    }
}
