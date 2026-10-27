# 题库与学习资源智能导入系统 - PowerShell 启动脚本

Write-Host "======================================" -ForegroundColor Cyan
Write-Host "智能导入系统 - 启动脚本" -ForegroundColor Cyan
Write-Host "======================================" -ForegroundColor Cyan
Write-Host ""

# 检查环境变量
Write-Host "检查环境配置..." -ForegroundColor Yellow

if (-not $env:AI_API_KEY) {
    Write-Host "提示: 当前进程未设置 AI_API_KEY，请确认已在 .env 填入 River 新 Key" -ForegroundColor Yellow
    Write-Host "使用配置文件中的默认值" -ForegroundColor Gray
} else {
    Write-Host "✓ AI_API_KEY 已配置" -ForegroundColor Green
}

if (-not $env:AI_BASE_URL) {
    Write-Host "提示: 未设置 AI_BASE_URL，将使用 .env / application.yml 默认值(https://api.river.ai/v1)" -ForegroundColor Gray
} else {
    Write-Host "✓ AI_BASE_URL: $env:AI_BASE_URL" -ForegroundColor Green
}

if (-not $env:AI_MODEL) {
    Write-Host "提示: 未设置 AI_MODEL，将使用 .env / application.yml 默认值(deepseek-ai/DeepSeek-V4.1-Flash-1017)" -ForegroundColor Gray
} else {
    Write-Host "✓ AI_MODEL: $env:AI_MODEL" -ForegroundColor Green
}

Write-Host ""
Write-Host "======================================" -ForegroundColor Cyan
Write-Host "启动后端服务..." -ForegroundColor Cyan
Write-Host "======================================" -ForegroundColor Cyan

# 检查 gradlew.bat 是否存在
if (-not (Test-Path ".\gradlew.bat")) {
    Write-Host "错误: 找不到 gradlew.bat 文件" -ForegroundColor Red
    Write-Host "请确保在项目根目录运行此脚本" -ForegroundColor Red
    exit 1
}

# 清理并编译
Write-Host "正在编译项目..." -ForegroundColor Yellow
& .\gradlew.bat clean compileJava

if ($LASTEXITCODE -ne 0) {
    Write-Host "编译失败！请检查错误信息" -ForegroundColor Red
    exit 1
}

Write-Host "✓ 编译成功" -ForegroundColor Green
Write-Host ""

# 启动Spring Boot
Write-Host "正在启动Spring Boot应用..." -ForegroundColor Yellow
Write-Host "访问地址: http://localhost:8080" -ForegroundColor Cyan
Write-Host ""

Write-Host "======================================" -ForegroundColor Cyan
Write-Host "前端启动说明" -ForegroundColor Cyan
Write-Host "======================================" -ForegroundColor Cyan
Write-Host ""
Write-Host "请在另一个PowerShell窗口运行以下命令启动前端:" -ForegroundColor Yellow
Write-Host ""
Write-Host "cd frontend" -ForegroundColor Green
Write-Host "npm install" -ForegroundColor Green
Write-Host "npm run dev" -ForegroundColor Green
Write-Host ""
Write-Host "前端访问地址: http://localhost:5173" -ForegroundColor Cyan
Write-Host ""

# 启动后端
& .\gradlew.bat bootRun
