package com.example.learning.document.service;

import com.example.learning.ai.dto.LearningResourceExtractionResult;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MarkdownResourceParserTest {

    @Test
    void splitsLeadingH1AndH2SectionsWhileIgnoringCodeBlockHashes() {
        String md = """
                # 第四章 内存管理

                > 本章系统梳理分页、分段与虚拟内存。

                ## 4.1 内存管理基础

                核心目标：
                - **地址重定位**：逻辑地址映射到物理地址
                - **内存保护**：防止越界访问

                ### 示例代码
                ```c
                #include <stdio.h>
                // ## 这行在代码块中，绝不能拆成新板块
                int main() { return 0; }
                ```

                ## 4.2 分页存储管理

                | 概念 | 说明 |
                | --- | --- |
                | 页面 | 逻辑地址等分块 |
                | 页框 | 物理内存等分块 |
                """;

        LearningResourceExtractionResult result = MarkdownResourceParser.parse(md, "ch4.md", "操作系统");

        assertEquals("第四章 内存管理", result.getTitle());
        assertEquals(3, result.getBlocks().size());

        assertEquals("概述", result.getBlocks().get(0).getTitle());
        assertEquals("> 本章系统梳理分页、分段与虚拟内存。", result.getBlocks().get(0).getContentMarkdown());

        assertEquals("4.1 内存管理基础", result.getBlocks().get(1).getTitle());
        assertTrue(result.getBlocks().get(1).getContentMarkdown().contains("#include <stdio.h>"));
        assertTrue(result.getBlocks().get(1).getContentMarkdown().contains("// ## 这行在代码块中"));
        assertTrue(result.getBlocks().get(1).getContentMarkdown().contains("### 示例代码"));
        assertTrue(result.getBlocks().get(1).getKeyPoints().isEmpty());
        assertTrue(result.getBlocks().get(1).getExamples().isEmpty());
        assertNull(result.getBlocks().get(1).getSummary());

        assertEquals("4.2 分页存储管理", result.getBlocks().get(2).getTitle());
        assertTrue(result.getBlocks().get(2).getContentMarkdown().contains("| 页面 | 逻辑地址等分块 |"));
    }

    @Test
    void splitsMultipleH1HeadingsAndUsesFileNameAsDocumentTitle() {
        String md = """
                # 第一部分 概念
                ## 1.1 定义
                进程是动态执行实体。

                # 第二部分 状态
                三态模型：就绪、运行、阻塞。
                """;

        LearningResourceExtractionResult result = MarkdownResourceParser.parse(md, "第二章 进程管理.markdown", "操作系统");

        assertEquals("第二章 进程管理", result.getTitle());
        assertEquals(2, result.getBlocks().size());
        assertEquals("第一部分 概念", result.getBlocks().get(0).getTitle());
        assertTrue(result.getBlocks().get(0).getContentMarkdown().contains("## 1.1 定义"));
        assertEquals("第二部分 状态", result.getBlocks().get(1).getTitle());
    }

    @Test
    void handlesHeadinglessDocumentAndFrontmatterTitle() {
        String plain = "第一段纯文本内容。\n\n- 要点 A\n- 要点 B";
        LearningResourceExtractionResult plainRes = MarkdownResourceParser.parse(plain, "速记笔记.md", null);
        assertEquals("速记笔记", plainRes.getTitle());
        assertEquals(1, plainRes.getBlocks().size());
        assertEquals("正文", plainRes.getBlocks().get(0).getTitle());
        assertEquals(plain, plainRes.getBlocks().get(0).getContentMarkdown());

        String withFm = """
                ---
                title: "第六章 文件系统"
                tags: [OS]
                ---

                ### 6.1 文件逻辑结构
                流式文件与记录式文件。

                ### 6.2 目录结构
                单级目录与树形目录。
                """;
        LearningResourceExtractionResult fmRes = MarkdownResourceParser.parse(withFm, "fs.md", "操作系统");
        assertEquals("第六章 文件系统", fmRes.getTitle());
        assertEquals(2, fmRes.getBlocks().size());
        assertEquals("6.1 文件逻辑结构", fmRes.getBlocks().get(0).getTitle());
        assertEquals("6.2 目录结构", fmRes.getBlocks().get(1).getTitle());
    }

    @Test
    void preservesHorizontalRuleThatIsNotFrontmatterAndRejectsBlankMarkdown() {
        String hrDoc = """
                ---

                普通分割线后的正文

                ---
                """;
        LearningResourceExtractionResult res = MarkdownResourceParser.parse(hrDoc, "hr.md", null);
        assertEquals("hr", res.getTitle());
        assertEquals(1, res.getBlocks().size());
        assertTrue(res.getBlocks().get(0).getContentMarkdown().contains("普通分割线后的正文"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> MarkdownResourceParser.parse("   \n\t  ", "empty.md", null));
        assertEquals(ErrorCode.PARSE_FAILED, ex.getErrorCode());
    }
}
