package org.example.aispingboot.controller;

import org.example.aispingboot.common.CrisisHotlines;
import org.example.aispingboot.common.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

// 心理危机资源接口（静态公益信息）
// 热线数据与 AI 工具 get_crisis_hotlines 共用 CrisisHotlines，避免两处维护
@RestController
@RequestMapping("/api/crisis")
public class CrisisController {

    // 心理援助热线资源
    @GetMapping("/resources")
    public Result<Map<String, Object>> resources() {
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("hotlines", CrisisHotlines.HOTLINES);
        return Result.ok(result);
    }
}
