package com.example.learning.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * MVC 扩展点。上传目录不得映射为静态资源，文件必须经过受保护下载接口。
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

}
