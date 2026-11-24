package com.example.learning.common.util;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChapterOrderComparatorTest {

    @Test
    void sortsChineseChaptersAscendingIncludingDoubleDigits() {
        List<String> titles = new ArrayList<>(List.of(
                "第四章 进程调度",
                "第五章 进程死锁",
                "第十一章 安全机制",
                "第三章 进程同步",
                "第十章 I/O管理",
                "第二十章 综合实验",
                "第二章 进程的描述与控制",
                "第一章 操作系统概述",
                "第二十三章 扩展专题",
                "第零章 课程导学"
        ));

        titles.sort(ChapterOrderComparator::compareTitles);

        assertEquals(List.of(
                "第零章 课程导学",
                "第一章 操作系统概述",
                "第二章 进程的描述与控制",
                "第三章 进程同步",
                "第四章 进程调度",
                "第五章 进程死锁",
                "第十章 I/O管理",
                "第十一章 安全机制",
                "第二十章 综合实验",
                "第二十三章 扩展专题"
        ), titles);
    }

    @Test
    void sortsNestedChaptersEnglishMarkersAndPrefixedTitles() {
        List<String> titles = new ArrayList<>(List.of(
                "Chapter 10 Distributed Systems",
                "第一章 第十节 综合练习",
                "第一章 第二节 系统调用",
                "2025操作系统 第2章 进程管理",
                "Chapter 2 Processes",
                "第一章 操作系统概述",
                "第一章 第一节 发展历程",
                "Chapter 1 Overview",
                "期末复习总纲"
        ));

        titles.sort(ChapterOrderComparator::compareTitles);

        assertEquals(List.of(
                "Chapter 1 Overview",
                "第一章 操作系统概述",
                "第一章 第一节 发展历程",
                "第一章 第二节 系统调用",
                "第一章 第十节 综合练习",
                "2025操作系统 第2章 进程管理",
                "Chapter 2 Processes",
                "Chapter 10 Distributed Systems",
                "期末复习总纲"
        ), titles);
    }

    @Test
    void sortsLeadingStructuredNumbersAndDoesNotMisclassifyOrdinaryWords() {
        List<String> titles = new ArrayList<>(List.of(
                "一致性协议详解",
                "二进制原理入门",
                "1.10 线程模型",
                "1.2 进程控制",
                "408考研真题汇编",
                "（二）内存管理",
                "（一）基础概念",
                "附录10 术语表",
                "附录2 常用命令"
        ));

        titles.sort(ChapterOrderComparator::compareTitles);

        assertEquals(List.of(
                "（一）基础概念",
                "1.2 进程控制",
                "1.10 线程模型",
                "（二）内存管理",
                "408考研真题汇编",
                "二进制原理入门",
                "附录2 常用命令",
                "附录10 术语表",
                "一致性协议详解"
        ), titles);
    }
}
