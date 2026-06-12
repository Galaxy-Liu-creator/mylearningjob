package com.example.learning.admin.dto;

import cn.idev.excel.annotation.ExcelProperty;
import cn.idev.excel.annotation.write.style.ColumnWidth;
import lombok.Data;

/**
 * Excel 导入导出行模型。
 * 模板列：分类 | 题型(单选/多选/判断/大题) | 题干 | 选项A~F | 答案 | 参考答案 | 解析 | 难度
 */
@Data
@ColumnWidth(20)
public class QuestionExcelRow {

    @ExcelProperty(value = "分类", index = 0)
    private String category;

    @ExcelProperty(value = "题型(单选/多选/判断/大题)", index = 1)
    private String type;

    @ColumnWidth(40)
    @ExcelProperty(value = "题干", index = 2)
    private String content;

    @ExcelProperty(value = "选项A", index = 3)
    private String optionA;

    @ExcelProperty(value = "选项B", index = 4)
    private String optionB;

    @ExcelProperty(value = "选项C", index = 5)
    private String optionC;

    @ExcelProperty(value = "选项D", index = 6)
    private String optionD;

    @ExcelProperty(value = "选项E", index = 7)
    private String optionE;

    @ExcelProperty(value = "选项F", index = 8)
    private String optionF;

    @ExcelProperty(value = "答案", index = 9)
    private String answer;

    @ColumnWidth(40)
    @ExcelProperty(value = "参考答案", index = 10)
    private String referenceAnswer;

    @ColumnWidth(40)
    @ExcelProperty(value = "解析", index = 11)
    private String analysis;

    @ExcelProperty(value = "难度", index = 12)
    private Integer difficulty;
}
