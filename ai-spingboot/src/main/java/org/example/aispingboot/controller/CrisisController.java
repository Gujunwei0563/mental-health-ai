package org.example.aispingboot.controller;

import org.example.aispingboot.common.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

// 心理危机资源接口（静态公益信息）
@RestController
@RequestMapping("/api/crisis")
public class CrisisController {

    // 心理援助热线资源
    @GetMapping("/resources")
    public Result<Map<String, Object>> resources() {
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("hotlines", List.of(
                Map.of("label", "全国统一心理援助热线", "phone", "12356"),
                Map.of("label", "希望24热线", "phone", "400-161-9995"),
                Map.of("label", "教育部华中师大心理热线", "phone", "4009678920"),
                Map.of("label", "北京心理危机干预中心", "phone", "010-82951332")));
        return Result.ok(result);
    }
}
