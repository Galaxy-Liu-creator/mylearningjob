#!/bin/bash

# 题库与学习资源智能导入系统 - 快速启动脚本

echo "======================================"
echo "智能导入系统 - 启动脚本"
echo "======================================"
echo ""

# 颜色定义
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m' # No Color

# 检查必要的环境变量
check_env() {
    echo "检查环境配置..."

    if [ -z "$AI_API_KEY" ]; then
        echo -e "${YELLOW}警告: AI_API_KEY 未设置${NC}"
        echo "请设置环境变量: export AI_API_KEY=your-api-key"
    else
        echo -e "${GREEN}✓ AI_API_KEY 已配置${NC}"
    fi

    if [ -z "$AI_BASE_URL" ]; then
        echo -e "${YELLOW}提示: 使用默认 AI_BASE_URL: https://muyuan.do/v1${NC}"
        export AI_BASE_URL="https://muyuan.do/v1"
    else
        echo -e "${GREEN}✓ AI_BASE_URL: $AI_BASE_URL${NC}"
    fi

    if [ -z "$AI_MODEL" ]; then
        echo -e "${YELLOW}提示: 使用默认模型: gpt-5.5${NC}"
        export AI_MODEL="gpt-5.5"
    else
        echo -e "${GREEN}✓ AI_MODEL: $AI_MODEL${NC}"
    fi

    echo ""
}

# 启动后端
start_backend() {
    echo "======================================"
    echo "启动后端服务..."
    echo "======================================"

    if [ ! -f "./gradlew" ]; then
        echo -e "${RED}错误: 找不到 gradlew 文件${NC}"
        echo "请确保在项目根目录运行此脚本"
        exit 1
    fi

    # 清理并编译
    echo "正在编译项目..."
    ./gradlew clean compileJava

    if [ $? -ne 0 ]; then
        echo -e "${RED}编译失败！请检查错误信息${NC}"
        exit 1
    fi

    echo -e "${GREEN}✓ 编译成功${NC}"
    echo ""

    # 启动Spring Boot
    echo "正在启动Spring Boot应用..."
    echo "访问地址: http://localhost:8080"
    echo ""

    ./gradlew bootRun
}

# 启动前端 (另一个终端)
start_frontend_info() {
    echo ""
    echo "======================================"
    echo "前端启动说明"
    echo "======================================"
    echo ""
    echo "请在另一个终端运行以下命令启动前端:"
    echo ""
    echo -e "${GREEN}cd frontend${NC}"
    echo -e "${GREEN}npm install${NC}"
    echo -e "${GREEN}npm run dev${NC}"
    echo ""
    echo "前端访问地址: http://localhost:5174"
    echo ""
}

# 显示使用说明
show_usage() {
    echo "======================================"
    echo "使用说明"
    echo "======================================"
    echo ""
    echo "1. 首次使用请先设置环境变量:"
    echo "   export AI_API_KEY=your-api-key"
    echo ""
    echo "2. 后端API地址: http://localhost:8080"
    echo "3. 前端地址: http://localhost:5174"
    echo ""
    echo "4. 默认学科数据会在首次启动时自动创建"
    echo ""
    echo "5. API文档位置: docs/题库与学习资源智能导入改造方案.md"
    echo ""
}

# 主函数
main() {
    check_env

    if [ "$1" == "--help" ] || [ "$1" == "-h" ]; then
        show_usage
        exit 0
    fi

    if [ "$1" == "--frontend-only" ]; then
        start_frontend_info
        exit 0
    fi

    start_backend

    # 后端启动失败或被终止后显示前端启动说明
    start_frontend_info
}

# 运行主函数
main "$@"
