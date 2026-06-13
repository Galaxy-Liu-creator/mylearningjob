#!/bin/bash

# AI答案解析功能测试脚本

echo "======================================"
echo "AI答案解析功能测试"
echo "======================================"
echo ""

# 颜色定义
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
RED='\033[0;31m'
NC='\033[0m' # No Color

# 检查环境变量
echo "检查环境配置..."
if [ -z "$AI_API_KEY" ]; then
    echo -e "${YELLOW}警告: AI_API_KEY 环境变量未设置${NC}"
    echo "将使用配置文件中的默认值"
else
    echo -e "${GREEN}✓ AI_API_KEY 已配置${NC}"
fi

if [ -z "$AI_BASE_URL" ]; then
    echo -e "${YELLOW}提示: 使用默认 AI_BASE_URL: https://muyuan.do/v1${NC}"
else
    echo -e "${GREEN}✓ AI_BASE_URL: $AI_BASE_URL${NC}"
fi

if [ -z "$AI_MODEL" ]; then
    echo -e "${YELLOW}提示: 使用默认模型: gpt-5.5${NC}"
else
    echo -e "${GREEN}✓ AI_MODEL: $AI_MODEL${NC}"
fi

echo ""
echo "======================================"
echo "开始运行测试"
echo "======================================"
echo ""
echo -e "${YELLOW}注意: 集成测试会实际调用AI API${NC}"
echo -e "${YELLOW}每个测试预计耗时: 60-120秒${NC}"
echo -e "${YELLOW}请耐心等待...${NC}"
echo ""

# 选择测试类型
echo "请选择测试类型:"
echo "1. 单元测试 (快速，Mock API，不消耗额度)"
echo "2. 集成测试 (完整，真实API调用，2分钟超时)"
echo "3. 全部测试"
echo ""
read -p "请输入选择 (1/2/3): " choice

case $choice in
    1)
        echo ""
        echo "运行单元测试..."
        ./gradlew test --tests QuestionAiExplanationServiceTest
        ;;
    2)
        echo ""
        echo -e "${RED}警告: 即将调用真实API，会消耗额度！${NC}"
        read -p "确认继续? (y/n): " confirm
        if [ "$confirm" = "y" ]; then
            echo ""
            echo "运行集成测试（预计5-10分钟）..."
            ./gradlew test --tests QuestionAiExplanationServiceIntegrationTest
        else
            echo "已取消"
            exit 0
        fi
        ;;
    3)
        echo ""
        echo -e "${RED}警告: 即将调用真实API，会消耗额度！${NC}"
        read -p "确认继续? (y/n): " confirm
        if [ "$confirm" = "y" ]; then
            echo ""
            echo "运行所有测试..."
            ./gradlew test --tests QuestionAiExplanationServiceTest
            ./gradlew test --tests QuestionAiExplanationServiceIntegrationTest
        else
            echo "已取消"
            exit 0
        fi
        ;;
    *)
        echo "无效选择"
        exit 1
        ;;
esac

echo ""
echo "======================================"
echo "测试完成"
echo "======================================"
