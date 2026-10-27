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
        echo -e "${YELLOW}提示: 当前进程未设置 AI_API_KEY，请确认已在 .env 填入 River 新 Key${NC}"
        echo "请设置环境变量: export AI_API_KEY=your-api-key"
    else
        echo -e "${GREEN}✓ AI_API_KEY 已配置${NC}"
    fi

    if [ -z "$AI_BASE_URL" ]; then
        echo -e "${YELLOW}提示: 未设置 AI_BASE_URL，将使用 .env / application.yml 默认值(https://api.river.ai/v1)${NC}"
    else
        echo -e "${GREEN}✓ AI_BASE_URL: $AI_BASE_URL${NC}"
    fi

    if [ -z "$AI_MODEL" ]; then
        echo -e "${YELLOW}提示: 未设置 AI_MODEL，将使用 .env / application.yml 默认值(deepseek-ai/DeepSeek-V4.1-Flash-1017)${NC}"
    else
        echo -e "${GREEN}✓ AI_MODEL: $AI_MODEL${NC}"
    fi

    echo ""

    if [ "${SPRING_PROFILES_ACTIVE:-}" = "prod" ]; then
        required_vars="DB_HOST DB_PORT DB_NAME DB_USERNAME DB_PASSWORD REDIS_HOST REDIS_PORT REDIS_PASSWORD REDIS_DB JWT_SECRET ADMIN_BOOTSTRAP_ENABLED CLAMAV_HOST CLAMAV_PORT TRUSTED_PROXIES TRUSTED_PROXY_HOPS MAIL_USERNAME MAIL_AUTH_CODE"
        missing=""
        for name in $required_vars; do
            eval "value=\${$name:-}"
            if [ -z "$value" ]; then
                missing="$missing $name"
            fi
        done
        if [ -n "$missing" ]; then
            echo -e "${RED}生产环境缺少必要配置:$missing${NC}"
            exit 1
        fi
        if ! [[ "$TRUSTED_PROXY_HOPS" =~ ^[1-8]$ ]]; then
            echo -e "${RED}TRUSTED_PROXY_HOPS 必须是 1 到 8 的整数${NC}"
            exit 1
        fi
        case "${UPLOAD_CLEANUP_DRY_RUN:-true}" in
            true|false) ;;
            *)
                echo -e "${RED}UPLOAD_CLEANUP_DRY_RUN 只能为 true 或 false${NC}"
                exit 1
                ;;
        esac
    fi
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
    echo "前端访问地址: http://localhost:5173"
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
    echo "3. 前端地址: http://localhost:5173"
    echo ""
    echo "4. 默认学科数据会在首次启动时自动创建"
    echo ""
    echo "5. 项目文档位置: docs/功能实现与技术方案.md"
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
