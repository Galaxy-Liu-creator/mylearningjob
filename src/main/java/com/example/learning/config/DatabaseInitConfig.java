package com.example.learning.config;

import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * 数据库初始化配置
 */
@Configuration
@RequiredArgsConstructor
@Slf4j
public class DatabaseInitConfig {

    private final SubjectRepository subjectRepository;

    @Bean
    public CommandLineRunner initDatabase() {
        return args -> {
            // 检查是否已有学科数据
            long count = subjectRepository.count();
            if (count > 0) {
                log.info("学科数据已存在，跳过初始化");
                return;
            }

            log.info("开始初始化默认学科数据...");

            // 创建默认学科
            Subject network = createSubject("计算机网络原理",
                    "计算机网络原理——物理层、数据链路层、网络层、运输层与应用层", 1);
            network.setCoverUrl("/upload/covers/computer-network-principles.svg");

            List<Subject> defaultSubjects = List.of(
                    network,
                    createSubject("高等数学", "包含微积分、线性代数、概率论等内容", 2),
                    createSubject("大学英语", "英语听说读写综合能力训练", 3),
                    createSubject("计算机基础", "计算机科学与技术基础知识", 4)
            );

            subjectRepository.saveAll(defaultSubjects);
            log.info("默认学科数据初始化完成，共创建 {} 个学科", defaultSubjects.size());
        };
    }

    private Subject createSubject(String name, String description, int sort) {
        Subject subject = new Subject();
        subject.setName(name);
        subject.setDescription(description);
        subject.setSort(sort);
        subject.setStatus(1);
        return subject;
    }
}
