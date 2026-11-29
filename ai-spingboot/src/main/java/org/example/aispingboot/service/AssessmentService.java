package org.example.aispingboot.service;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.example.aispingboot.DTO.command.AssessmentSubmitCommandDTO;
import org.example.aispingboot.entity.AssessmentBand;
import org.example.aispingboot.entity.AssessmentCategory;
import org.example.aispingboot.entity.AssessmentQuestion;
import org.example.aispingboot.entity.AssessmentRecord;
import org.example.aispingboot.entity.AssessmentScale;
import org.example.aispingboot.exception.BusinessException;
import org.example.aispingboot.mapper.AssessmentBandMapper;
import org.example.aispingboot.mapper.AssessmentCategoryMapper;
import org.example.aispingboot.mapper.AssessmentQuestionMapper;
import org.example.aispingboot.mapper.AssessmentRecordMapper;
import org.example.aispingboot.mapper.AssessmentScaleMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

// 心理测评服务
@Service
public class AssessmentService {
    @Autowired
    private AssessmentCategoryMapper categoryMapper;
    @Autowired
    private AssessmentScaleMapper scaleMapper;
    @Autowired
    private AssessmentQuestionMapper questionMapper;
    @Autowired
    private AssessmentBandMapper bandMapper;
    @Autowired
    private AssessmentRecordMapper recordMapper;

    @Autowired
    private CacheService cacheService;

    // 量表分类（Redis 缓存 1 小时）
    public List<Map<String, Object>> categories() {
        return cacheService.getOrLoad(cacheService.assessmentCategoriesKey(), Duration.ofHours(1), List.class, this::loadCategoryList);
    }

    private List<Map<String, Object>> loadCategoryList() {
        List<AssessmentCategory> cats = categoryMapper.selectList(
                new LambdaQueryWrapper<AssessmentCategory>().orderByAsc(AssessmentCategory::getSortOrder));
        return cats.stream().map(c -> {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("code", c.getCode());
            map.put("name", c.getName());
            map.put("icon", c.getIcon());
            return map;
        }).collect(Collectors.toList());
    }

    // 量表分页列表
    public Map<String, Object> page(Integer page, Integer pageSize, String category, String keyword, String sort) {
        LambdaQueryWrapper<AssessmentScale> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(AssessmentScale::getStatus, 1);
        if (category != null && !category.isBlank() && !"all".equals(category)) {
            AssessmentCategory cat = categoryMapper.selectOne(
                    new LambdaQueryWrapper<AssessmentCategory>().eq(AssessmentCategory::getCode, category));
            if (cat == null) {
                Map<String, Object> empty = new LinkedHashMap<>();
                empty.put("list", List.of());
                empty.put("total", 0L);
                return empty;
            }
            wrapper.eq(AssessmentScale::getCategoryId, cat.getId());
        }
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(AssessmentScale::getCode, kw)
                    .or().like(AssessmentScale::getTitle, kw)
                    .or().like(AssessmentScale::getBrief, kw));
        }
        if ("latest".equals(sort)) {
            wrapper.orderByDesc(AssessmentScale::getId);
        } else {
            // popular/默认：按测评热度
            wrapper.orderByDesc(AssessmentScale::getTakeCount).orderByAsc(AssessmentScale::getId);
        }

        Page<AssessmentScale> p = scaleMapper.selectPage(new Page<>(page, pageSize), wrapper);
        Map<Long, AssessmentCategory> catMap = loadCategories();

        List<Map<String, Object>> list = p.getRecords().stream().map(s -> toScaleMap(s, catMap.get(s.getCategoryId())))
                .collect(Collectors.toList());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("list", list);
        result.put("total", p.getTotal());
        return result;
    }

    // 量表详情（含题目与评分区间）
    public Map<String, Object> detail(Long id) {
        AssessmentScale scale = scaleMapper.selectById(id);
        if (scale == null || scale.getStatus() == null || scale.getStatus() != 1) {
            throw new BusinessException("量表不存在或已下架");
        }
        List<AssessmentQuestion> questions = questionMapper.selectList(
                new LambdaQueryWrapper<AssessmentQuestion>()
                        .eq(AssessmentQuestion::getScaleId, id)
                        .orderByAsc(AssessmentQuestion::getSortOrder));
        List<AssessmentBand> bands = bandMapper.selectList(
                new LambdaQueryWrapper<AssessmentBand>()
                        .eq(AssessmentBand::getScaleId, id)
                        .orderByAsc(AssessmentBand::getMinScore));

        List<Map<String, Object>> items = questions.stream().map(q -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", q.getId());
            item.put("text", q.getQuestionText());
            item.put("options", parseOptions(q.getOptions()));
            return item;
        }).collect(Collectors.toList());

        List<Map<String, Object>> bandMaps = bands.stream().map(b -> {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("level", b.getLevel());
            map.put("name", b.getName());
            map.put("min", b.getMinScore());
            map.put("max", b.getMaxScore());
            return map;
        }).collect(Collectors.toList());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", scale.getId());
        result.put("code", scale.getCode());
        result.put("title", scale.getTitle());
        result.put("brief", scale.getBrief());
        result.put("instruction", scale.getInstruction());
        result.put("duration", scale.getDuration());
        result.put("questionCount", scale.getQuestionCount());
        result.put("items", items);
        result.put("bands", bandMaps);
        return result;
    }

    // 提交作答并评分（记录落库与热度自增需在同一事务，避免不一致）
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> submit(Long userId, Long scaleId, AssessmentSubmitCommandDTO dto) {
        AssessmentScale scale = scaleMapper.selectById(scaleId);
        if (scale == null || scale.getStatus() == null || scale.getStatus() != 1) {
            throw new BusinessException("量表不存在或已下架");
        }
        List<AssessmentQuestion> questions = questionMapper.selectList(
                new LambdaQueryWrapper<AssessmentQuestion>().eq(AssessmentQuestion::getScaleId, scaleId));
        Map<Long, AssessmentQuestion> questionMap = new HashMap<>();
        for (AssessmentQuestion q : questions) {
            questionMap.put(q.getId(), q);
        }

        // 答案完整性：必须覆盖全部题目且无重复，否则可只提交部分题目骗取偏低分数
        if (dto.getAnswers() == null || dto.getAnswers().size() != questions.size()) {
            throw new BusinessException("作答数量与题目数不符，请完成全部题目");
        }
        java.util.Set<Long> answeredIds = dto.getAnswers().stream()
                .map(AssessmentSubmitCommandDTO.Answer::getItemId).collect(Collectors.toSet());
        if (answeredIds.size() != dto.getAnswers().size() || !answeredIds.containsAll(questionMap.keySet())) {
            throw new BusinessException("存在重复或遗漏的题目，请检查作答");
        }

        int score = 0;
        List<Map<String, Object>> answerLog = new ArrayList<>();
        for (AssessmentSubmitCommandDTO.Answer answer : dto.getAnswers()) {
            AssessmentQuestion q = questionMap.get(answer.getItemId());
            if (q == null) {
                throw new BusinessException("包含不属于该量表的题目");
            }
            Integer matchedScore = matchOptionScore(q.getOptions(), answer.getOption());
            if (matchedScore == null) {
                throw new BusinessException("题目选项无效");
            }
            score += matchedScore;
            Map<String, Object> log = new LinkedHashMap<>();
            log.put("itemId", answer.getItemId());
            log.put("option", answer.getOption());
            log.put("score", matchedScore);
            answerLog.add(log);
        }

        // 满分 = 每题最高选项分之和
        int maxScore = questions.stream().mapToInt(q -> maxOptionScore(q.getOptions())).sum();

        // 匹配评分区间
        List<AssessmentBand> bands = bandMapper.selectList(
                new LambdaQueryWrapper<AssessmentBand>().eq(AssessmentBand::getScaleId, scaleId));
        final int totalScore = score;
        AssessmentBand band = bands.stream()
                .filter(b -> totalScore >= b.getMinScore() && totalScore <= b.getMaxScore())
                .findFirst()
                .orElseThrow(() -> new BusinessException("评分区间匹配失败，请检查量表配置"));

        // 落库
        AssessmentRecord record = new AssessmentRecord();
        record.setUserId(userId);
        record.setScaleId(scaleId);
        record.setAnswers(JSONUtil.toJsonStr(answerLog));
        record.setScore(score);
        record.setMaxScore(maxScore);
        record.setLevel(band.getLevel());
        record.setLevelName(band.getName());
        record.setAdvice(band.getAdvice());
        record.setRiskFlag(band.getRiskFlag());
        record.setRiskMessage(band.getRiskMessage());
        record.setCreatedAt(LocalDateTime.now());
        recordMapper.insert(record);

        // 测评人次 +1：原子自增，避免并发提交时读-改-写丢失更新
        scaleMapper.update(null, new LambdaUpdateWrapper<AssessmentScale>()
                .eq(AssessmentScale::getId, scaleId)
                .setSql("take_count = IFNULL(take_count, 0) + 1"));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("score", score);
        result.put("maxScore", maxScore);
        result.put("level", band.getLevel());
        result.put("levelName", band.getName());
        result.put("advice", band.getAdvice());
        result.put("riskFlag", band.getRiskFlag() != null && band.getRiskFlag() == 1);
        result.put("riskMessage", band.getRiskMessage());
        return result;
    }

    // 我的测评记录
    public Map<String, Object> records(Long userId, Integer page, Integer pageSize) {
        Page<AssessmentRecord> p = recordMapper.selectPage(new Page<>(page, pageSize),
                new LambdaQueryWrapper<AssessmentRecord>()
                        .eq(AssessmentRecord::getUserId, userId)
                        .orderByDesc(AssessmentRecord::getCreatedAt));
        Map<Long, String> titles = loadScaleTitles(p.getRecords());
        List<Map<String, Object>> list = p.getRecords().stream()
                .map(r -> toRecordMap(r, titles.get(r.getScaleId())))
                .collect(Collectors.toList());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("list", list);
        result.put("total", p.getTotal());
        return result;
    }

    // 单条记录详情
    public Map<String, Object> record(Long userId, Long id) {
        AssessmentRecord r = recordMapper.selectById(id);
        if (r == null || !r.getUserId().equals(userId)) {
            throw new BusinessException("测评记录不存在");
        }
        Map<Long, String> titles = loadScaleTitles(List.of(r));
        return toRecordMap(r, titles.get(r.getScaleId()));
    }

    // 删除记录
    public void deleteRecord(Long userId, Long id) {
        AssessmentRecord r = recordMapper.selectById(id);
        if (r == null || !r.getUserId().equals(userId)) {
            throw new BusinessException("测评记录不存在或无权删除");
        }
        recordMapper.deleteById(id);
    }

    // ---------- 私有工具 ----------

    private Map<Long, AssessmentCategory> loadCategories() {
        Map<Long, AssessmentCategory> map = new HashMap<>();
        for (AssessmentCategory c : categoryMapper.selectList(null)) {
            map.put(c.getId(), c);
        }
        return map;
    }

    private Map<Long, String> loadScaleTitles(List<AssessmentRecord> records) {
        List<Long> scaleIds = records.stream().map(AssessmentRecord::getScaleId).distinct().collect(Collectors.toList());
        Map<Long, String> titles = new HashMap<>();
        if (!scaleIds.isEmpty()) {
            for (AssessmentScale s : scaleMapper.selectBatchIds(scaleIds)) {
                titles.put(s.getId(), s.getTitle());
            }
        }
        return titles;
    }

    private Map<String, Object> toScaleMap(AssessmentScale s, AssessmentCategory cat) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", s.getId());
        map.put("code", s.getCode());
        map.put("title", s.getTitle());
        map.put("brief", s.getBrief());
        map.put("cover", s.getCover());
        map.put("categoryName", cat == null ? "" : cat.getName());
        map.put("category", cat == null ? "" : cat.getCode());
        map.put("duration", s.getDuration());
        map.put("questionCount", s.getQuestionCount());
        map.put("takeCount", s.getTakeCount());
        return map;
    }

    private Map<String, Object> toRecordMap(AssessmentRecord r, String scaleTitle) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", r.getId());
        map.put("scaleId", r.getScaleId());
        map.put("scaleTitle", scaleTitle == null ? "" : scaleTitle);
        map.put("score", r.getScore());
        map.put("maxScore", r.getMaxScore());
        map.put("level", r.getLevel());
        map.put("levelName", r.getLevelName());
        map.put("riskFlag", r.getRiskFlag() != null && r.getRiskFlag() == 1);
        map.put("riskMessage", r.getRiskMessage());
        map.put("advice", r.getAdvice());
        map.put("createdAt", r.getCreatedAt());
        return map;
    }

    private List<Map<String, Object>> parseOptions(String optionsJson) {
        List<Map<String, Object>> list = new ArrayList<>();
        JSONArray array = JSONUtil.parseArray(optionsJson);
        for (Object o : array) {
            JSONObject jo = (JSONObject) o;
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("option", jo.getInt("option"));
            map.put("label", jo.getStr("label"));
            map.put("score", jo.getInt("score"));
            list.add(map);
        }
        return list;
    }

    private Integer matchOptionScore(String optionsJson, Integer option) {
        JSONArray array = JSONUtil.parseArray(optionsJson);
        for (Object o : array) {
            JSONObject jo = (JSONObject) o;
            if (option.equals(jo.getInt("option"))) {
                return jo.getInt("score");
            }
        }
        return null;
    }

    private int maxOptionScore(String optionsJson) {
        int max = 0;
        JSONArray array = JSONUtil.parseArray(optionsJson);
        for (Object o : array) {
            JSONObject jo = (JSONObject) o;
            Integer s = jo.getInt("score");
            if (s != null && s > max) {
                max = s;
            }
        }
        return max;
    }
}
