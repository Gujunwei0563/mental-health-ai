# 验证脚本

本目录存放可复用的验证脚本。

## 文件

| 脚本 | 用途 | 前置条件 |
|---|---|---|
| `skill-tool-calling-poc.py` | 验证 DeepSeek-V3 经硅基流动是否支持 function calling | 环境变量 `AI_API_KEY` |
| `skill-integration-test.py` | Skill 功能端到端集成测试（28 项断言，真实 AI + 真实 DB/Redis） | 后端已启动，日志输出到 `/tmp/backend.log` |

## 运行

### PoC

```bash
cd ai-spingboot
set -a && source .env && set +a
cd ..
python scripts/skill-tool-calling-poc.py
```

约 35 秒，直接请求硅基流动 API，不依赖后端。

### 集成测试

```bash
# 1. 启动后端（日志必须写到 /tmp/backend.log，脚本会从这里读工具调用记录）
cd ai-spingboot
set -a && source .env && set +a
java -jar target/ai-spingboot-0.0.1-SNAPSHOT.jar > /tmp/backend.log 2>&1 &

# 2. 运行测试
cd ..
python scripts/skill-integration-test.py
```

日志路径不同时用环境变量指定：

```bash
BACKEND_LOG=/path/to/backend.log python scripts/skill-integration-test.py
```

测试目标默认 `http://127.0.0.1:8080`。测试公网时改脚本顶部的 `BASE` 常量。

脚本会在当前目录生成 `integration-result.txt`。

## 注意

- 测试会注册临时账号并写入情绪打卡、测评记录，**不会删除**这些数据。
- Windows 下 Python 写文件不要用 `/tmp/...` 路径（Python 看不到 Git Bash 的 `/tmp`），脚本里的日志读取是个例外——它读的是 Git Bash 重定向产生的文件。
- 需求分析与测试结果见 `ai-spingboot/spec/skill-requirement-analysis.md` 和 `skill-test-report.md`。
