"""给引擎核心加一个开关：环境变量 NM_DIT_MMAP=1 时，图像类 DiT 也用内存映射加载权重。"""
import sys

path = sys.argv[1] + "/backend/src/PipelineDit.hpp"
text = open(path, encoding="utf-8").read()
anchor = "    ctx_ = api_->create(&params);\n"
if text.count(anchor) != 1:
    sys.exit("mmap.py：找不到插入点，请对照上游新版本更新")
patch = '    if (const char *m = std::getenv("NM_DIT_MMAP"); m != nullptr && std::string(m) == "1") params.enable_mmap = true;\n'
open(path, "w", encoding="utf-8").write(text.replace(anchor, patch + anchor))
